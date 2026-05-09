package dev.xhyrom.beamline.block.entity;

import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.api.behaviour.display.DisplayTarget;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.registry.CreateBuiltInRegistries;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelPosition;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelSupportBehaviour;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.LinkWithBulbBlockEntity;
import com.simibubi.create.foundation.advancement.AllAdvancements;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.xhyrom.beamline.block.SmartDisplayLinkBlock;
import dev.xhyrom.beamline.util.BeamlinePositioning;
import dev.xhyrom.beamline.util.SmartDisplayLinkContext;
import dev.xhyrom.beamline.util.SmartDisplayLinkTargetRef;
import lombok.Getter;
import lombok.Setter;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class SmartDisplayLinkBlockEntity extends LinkWithBulbBlockEntity implements TransformableBlockEntity, ClipboardCloneable {
    private static final int MAX_HISTORY = 8;

    public List<LinkConnection> connections = new ArrayList<>();
    private final List<ListTag> history = new ArrayList<>();

    public FactoryPanelSupportBehaviour factoryPanelSupport;

    public SmartDisplayLinkBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        behaviours.add(factoryPanelSupport = new FactoryPanelSupportBehaviour(this, () -> false, () -> false, () -> {
            for (LinkConnection conn : connections) {
                updateGatheredData(conn);
            }
        }));

        registerAwardables(behaviours, AllAdvancements.DISPLAY_LINK, AllAdvancements.DISPLAY_BOARD);
    }

    @Override
    public void tick() {
        super.tick();

        if (isVirtual())
            return;

        if (level.isClientSide)
            return;

        for (LinkConnection conn : connections) {
            if (conn.source == null)
                continue;

            conn.refreshTicks++;
            if (conn.refreshTicks < conn.source.getPassiveRefreshTicks() || !conn.source.shouldPassiveReset())
                continue;

            tickSource(conn);
        }
    }

    public void tickSources() {
        for (LinkConnection conn : connections) {
            tickSource(conn);
        }
    }

    private void tickSource(LinkConnection conn) {
        conn.refreshTicks = 0;
        if (getBlockState().getOptionalValue(SmartDisplayLinkBlock.POWERED)
                .orElse(true))
            return;

        if (!level.isClientSide)
            updateGatheredData(conn);
    }

    public void onNoLongerPowered() {
        for (LinkConnection conn : connections) {
            if (conn.source() == null)
                return;

            conn.refreshTicks(0);
            conn.source.onSignalReset(new SmartDisplayLinkContext(level, this, conn));
            updateGatheredData(conn);
        }
    }

    public void updateGatheredData(LinkConnection connection) {
        BlockPos sourcePosition = sourcePosition();
        BlockPos targetPosition = resolveTargetPosition(connection);

        if (!level.isLoaded(sourcePosition))
            return;

        Optional<BeamlinePositioning.ResolvedDisplayTarget> resolvedTarget = BeamlinePositioning.resolveDisplayTarget(level, targetPosition);
        if (resolvedTarget.isEmpty() || !level.isLoaded(resolvedTarget.get().pos()))
            return;

        if (!resolvedTarget.get().pos().equals(targetPosition)) {
            connection.targetOffset(resolvedTarget.get().pos().subtract(worldPosition));
            targetPosition = resolvedTarget.get().pos();
        }

        DisplayTarget target = resolvedTarget.get().target();
        List<DisplaySource> sources = DisplaySource.getAll(level, sourcePosition);
        boolean notify = false;

        if (connection.target != target) {
            connection.target = target;
            notify = true;
        }

        if (connection.source != null && !sources.contains(connection.source)) {
            connection.source = null;
            connection.sourceConfig = new CompoundTag();
            notify = true;
        }

        if (notify)
            notifyUpdate();

        if (connection.source == null || connection.target == null)
            return;

        DisplayLinkContext context = new SmartDisplayLinkContext(level, this, connection);
        connection.source.transferData(context, connection.target, connection.targetLine);
        sendPulseNextSync();
        sendData();

        award(AllAdvancements.DISPLAY_LINK);
    }

    public Direction direction() {
        return getBlockState().getOptionalValue(SmartDisplayLinkBlock.FACING)
                .orElse(Direction.UP)
                .getOpposite();
    }

    public BlockPos sourcePosition() {
        for (FactoryPanelPosition position : factoryPanelSupport.getLinkedPanels())
            return position.pos();

        return worldPosition.relative(direction());
    }


    public BlockPos targetPosition(final LinkConnection connection) {
        return resolveTargetPosition(connection);
    }

    public BlockPos resolveTargetPosition(final LinkConnection connection) {
        return worldPosition.offset(connection.targetOffset);
    }

    private boolean isSameTarget(BlockPos first, BlockPos second) {
        if (level == null)
            return first.equals(second);

        if (first.equals(second))
            return true;

        Optional<BeamlinePositioning.ResolvedDisplayTarget> firstResolved = BeamlinePositioning.resolveDisplayTarget(level, first);
        Optional<BeamlinePositioning.ResolvedDisplayTarget> secondResolved = BeamlinePositioning.resolveDisplayTarget(level, second);
        if (firstResolved.isEmpty() || secondResolved.isEmpty())
            return false;

        return firstResolved.get().target().getMultiblockBounds(level, firstResolved.get().pos())
                .intersects(secondResolved.get().target().getMultiblockBounds(level, secondResolved.get().pos()));
    }

    public boolean deleteConnection(int index) {
        if (index < 0 || index >= connections.size())
            return false;

        pushHistory();
        connections.remove(index);
        notifyUpdate();
        return true;
    }

    public void recordHistory() {
        pushHistory();
    }

    public boolean restoreLastHistory() {
        if (history.isEmpty())
            return false;

        ListTag snapshot = history.removeLast();
        connections.clear();
        readConnections(snapshot, false);
        notifyUpdate();
        return true;
    }

    public boolean addTarget(BlockPos targetPos, ResourceLocation targetDimension) {
        if (level == null || !targetDimension.equals(level.dimension().location()))
            return false;

        Optional<BeamlinePositioning.ResolvedDisplayTarget> resolvedTarget = resolveValidDisplayTarget(targetPos);
        if (resolvedTarget.isEmpty())
            return false;

        BlockPos resolvedTargetPos = resolvedTarget.get().pos();

        if (connections.stream().anyMatch(conn -> targetDimension.equals(readConnectionDimension(conn)) && isSameTarget(resolveTargetPosition(conn), resolvedTargetPos)))
            return false;

        pushHistory();
        connections.add(new LinkConnection(
                null,
                resolvedTargetPos.subtract(worldPosition),
                targetDimension,
                null,
                null,
                new CompoundTag(),
                0
        ));
        notifyUpdate();
        return true;
    }

    public int addConnectionsFromClipboard(ListTag copiedConnections) {
        if (level == null || copiedConnections.isEmpty())
            return 0;

        List<LinkConnection> additions = new ArrayList<>();
        List<DisplaySource> availableSources = DisplaySource.getAll(level, sourcePosition());
        ResourceLocation currentDimension = level.dimension().location();

        for (Tag tag : copiedConnections) {
            if (!(tag instanceof CompoundTag connectionTag))
                continue;

            ResourceLocation targetDimension = readTargetDimension(connectionTag);
            Optional<BlockPos> resolvedTarget = resolveClipboardTarget(connectionTag, targetDimension, currentDimension);
            if (resolvedTarget.isEmpty())
                continue;

            BlockPos targetPos = resolvedTarget.get();
            DisplayTarget target = BeamlinePositioning.resolveDisplayTarget(level, targetPos)
                    .map(BeamlinePositioning.ResolvedDisplayTarget::target)
                    .orElse(null);
            if (target == null || !targetTypeMatches(connectionTag, target))
                continue;

            boolean duplicate = connections.stream().anyMatch(conn -> currentDimension.equals(readConnectionDimension(conn)) && isSameTarget(resolveTargetPosition(conn), targetPos))
                    || additions.stream().anyMatch(conn -> currentDimension.equals(readConnectionDimension(conn)) && isSameTarget(resolveTargetPosition(conn), targetPos));
            if (duplicate)
                continue;

            DisplaySource source = null;
            CompoundTag sourceConfig = new CompoundTag();
            if (connectionTag.contains("Source")) {
                CompoundTag sourceTag = connectionTag.getCompound("Source");
                source = DisplaySource.get(ResourceLocation.tryParse(sourceTag.getString("Id")));
                if (source != null && availableSources.contains(source))
                    sourceConfig = sourceTag.copy();
                else
                    source = null;
            }

            additions.add(new LinkConnection(
                    connectionTag.contains("Name") ? connectionTag.getString("Name") : null,
                    targetPos.subtract(worldPosition),
                    currentDimension,
                    target,
                    source,
                    sourceConfig,
                    connectionTag.getInt("TargetLine")
            ));
        }

        if (additions.isEmpty())
            return 0;

        pushHistory();
        connections.addAll(additions);
        notifyUpdate();
        return additions.size();
    }

    @Override
    public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
        super.writeSafe(tag, registries);
        writeGatheredData(tag, false);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        writeGatheredData(tag, clientPacket);
    }

    private void writeGatheredData(CompoundTag tag, boolean clientPacket) {
        tag.put("LinkedSources", writeConnections(clientPacket, false));
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);

        connections.clear();

        if (tag.contains("LinkedSources"))
            readConnections(tag.getList("LinkedSources", Tag.TAG_COMPOUND), clientPacket);
    }

    private ListTag writeConnections(boolean clientPacket, boolean includeAbsoluteTargets) {
        ListTag list = new ListTag();

        for (LinkConnection conn : connections) {
            CompoundTag connectionTag = new CompoundTag();

            connectionTag.put("TargetOffset", NbtUtils.writeBlockPos(conn.targetOffset));
            ResourceLocation targetDimension = readConnectionDimension(conn);
            BlockPos targetPos = resolveTargetPosition(conn);
            if (includeAbsoluteTargets) {
                connectionTag.put("TargetPos", NbtUtils.writeBlockPos(targetPos));
                SmartDisplayLinkTargetRef.write(connectionTag, level, targetDimension, targetPos, getTargetAt(targetPos, conn.target));
            }
            if (targetDimension != null)
                connectionTag.putString("TargetDimension", targetDimension.toString());
            connectionTag.putInt("TargetLine", conn.targetLine);

            if (clientPacket && conn.target != null) {
                ResourceLocation id = CreateBuiltInRegistries.DISPLAY_TARGET.getKey(conn.target);
                if (id != null)
                    connectionTag.putString("TargetType", id.toString());
            }

            if (conn.source != null) {
                CompoundTag sourceData = conn.sourceConfig.copy();
                ResourceLocation id = CreateBuiltInRegistries.DISPLAY_SOURCE.getKey(conn.source);
                if (id != null)
                    sourceData.putString("Id", id.toString());
                connectionTag.put("Source", sourceData);
            }

            if (conn.name != null)
                connectionTag.putString("Name", conn.name);

            list.add(connectionTag);
        }

        return list;
    }

    private void readConnections(ListTag list, boolean clientPacket) {
        for (Tag t : list) {
            if (!(t instanceof CompoundTag connectionTag))
                continue;

            BlockPos offset = NbtUtils.readBlockPos(connectionTag, "TargetOffset").orElse(BlockPos.ZERO);
            ResourceLocation targetDimension = readTargetDimension(connectionTag);

            DisplayTarget target = null;
            if (clientPacket && connectionTag.contains("TargetType"))
                target = DisplayTarget.get(ResourceLocation.tryParse(connectionTag.getString("TargetType")));

            DisplaySource source = null;
            CompoundTag sourceConfig = new CompoundTag();
            if (connectionTag.contains("Source")) {
                CompoundTag sourceTag = connectionTag.getCompound("Source");
                source = DisplaySource.get(ResourceLocation.tryParse(sourceTag.getString("Id")));

                if (source != null)
                    sourceConfig = sourceTag.copy();
            }

            connections.add(new LinkConnection(
                    connectionTag.contains("Name") ? connectionTag.getString("Name") : null,
                    offset,
                    targetDimension,
                    target,
                    source,
                    sourceConfig,
                    connectionTag.getInt("TargetLine")
            ));
        }
    }

    private static @Nullable ResourceLocation readTargetDimension(CompoundTag tag) {
        return SmartDisplayLinkTargetRef.readDimension(tag).orElse(null);
    }

    private Optional<BlockPos> resolveClipboardTarget(CompoundTag tag, @Nullable ResourceLocation targetDimension, ResourceLocation currentDimension) {
        if (SmartDisplayLinkTargetRef.hasExplicitDimension(tag)) {
            if (!currentDimension.equals(targetDimension))
                return Optional.empty();

            Optional<BlockPos> absoluteTarget = SmartDisplayLinkTargetRef.readTargetPos(tag);
            Optional<BlockPos> validAbsoluteTarget = resolveClipboardTargetPos(absoluteTarget);
            if (validAbsoluteTarget.isPresent())
                return validAbsoluteTarget;

            Optional<BlockPos> globalTarget = resolveClipboardTargetPos(SmartDisplayLinkTargetRef.readGlobalTargetBlockPos(tag));
            if (globalTarget.isPresent())
                return globalTarget;

            return Optional.empty();
        }

        Optional<BlockPos> legacyOffset = NbtUtils.readBlockPos(tag, "TargetOffset");
        if (legacyOffset.isPresent()) {
            BlockPos relativeTarget = worldPosition.offset(legacyOffset.get());
            Optional<BlockPos> validRelativeTarget = resolveClipboardTargetPos(Optional.of(relativeTarget));
            if (validRelativeTarget.isPresent())
                return validRelativeTarget;
        }

        Optional<BlockPos> absoluteTarget = resolveClipboardTargetPos(SmartDisplayLinkTargetRef.readTargetPos(tag));
        if (absoluteTarget.isPresent())
            return absoluteTarget;

        return Optional.empty();
    }

    private Optional<BlockPos> resolveClipboardTargetPos(Optional<BlockPos> targetPos) {
        if (targetPos.isEmpty())
            return Optional.empty();

        return resolveValidDisplayTarget(targetPos.get())
                .map(BeamlinePositioning.ResolvedDisplayTarget::pos);
    }

    private @Nullable ResourceLocation readConnectionDimension(LinkConnection connection) {
        if (connection.targetDimension != null)
            return connection.targetDimension;
        return level == null ? null : level.dimension().location();
    }

    private Optional<BeamlinePositioning.ResolvedDisplayTarget> resolveValidDisplayTarget(BlockPos targetPos) {
        if (level == null || !BeamlinePositioning.isWithinDisplayLinkRange(level, worldPosition, targetPos))
            return Optional.empty();

        Optional<BeamlinePositioning.ResolvedDisplayTarget> resolved = BeamlinePositioning.resolveDisplayTarget(level, targetPos);
        if (resolved.isEmpty())
            return Optional.empty();

        BlockPos resolvedPos = resolved.get().pos();
        if (!level.isLoaded(resolvedPos))
            return Optional.empty();

        return Optional.of(resolved.get());
    }

    private boolean targetTypeMatches(CompoundTag tag, DisplayTarget target) {
        Optional<ResourceLocation> copiedTargetType = SmartDisplayLinkTargetRef.readTargetType(tag);
        if (copiedTargetType.isEmpty())
            return true;

        ResourceLocation targetType = CreateBuiltInRegistries.DISPLAY_TARGET.getKey(target);
        return copiedTargetType.get().equals(targetType);
    }

    private @Nullable DisplayTarget getTargetAt(BlockPos targetPos, @Nullable DisplayTarget fallback) {
        if (level == null || !level.isLoaded(targetPos))
            return fallback;

        DisplayTarget target = BeamlinePositioning.resolveDisplayTarget(level, targetPos)
                .map(BeamlinePositioning.ResolvedDisplayTarget::target)
                .orElse(null);
        return target == null ? fallback : target;
    }

    public void retargetFromSableAssembly(SmartDisplayLinkBlockEntity origin, @Nullable ResourceLocation resultingDimension) {
        int count = Math.min(connections.size(), origin.connections.size());
        for (int i = 0; i < count; i++) {
            LinkConnection originConnection = origin.connections.get(i);
            LinkConnection movedConnection = connections.get(i);
            movedConnection.targetOffset(origin.resolveTargetPosition(originConnection).subtract(worldPosition));
            ResourceLocation originDimension = origin.readConnectionDimension(originConnection);
            movedConnection.targetDimension(originDimension != null ? originDimension : resultingDimension);
            movedConnection.target(null);
            movedConnection.refreshTicks(0);
        }

        notifyUpdate();
    }

    private void pushHistory() {
        history.add(writeConnections(false, true));
        while (history.size() > MAX_HISTORY)
            history.removeFirst();
    }

    @Override
    public String getClipboardKey() {
        return "SmartDisplayLink";
    }

    @Override
    public boolean writeToClipboard(@NotNull HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        if (connections.isEmpty())
            return false;

        tag.put("LinkedSources", writeConnections(false, true));
        return true;
    }

    @Override
    public boolean readFromClipboard(@NotNull HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side, boolean simulate) {
        if (!tag.contains("LinkedSources"))
            return false;

        if (simulate)
            return !tag.getList("LinkedSources", Tag.TAG_COMPOUND).isEmpty();

        int added = addConnectionsFromClipboard(tag.getList("LinkedSources", Tag.TAG_COMPOUND));
        return added > 0;
    }

    private static final Vec3 bulbOffset = VecHelper.voxelSpace(11, 7, 5);
    private static final Vec3 bulbOffsetVertical = VecHelper.voxelSpace(5, 7, 11);
    @Override
    public Vec3 getBulbOffset(BlockState state) {
        if (state.getOptionalValue(SmartDisplayLinkBlock.FACING).orElse(Direction.UP).getAxis().isVertical())
            return bulbOffsetVertical;

        return bulbOffset;
    }

    @Override
    public Direction getBulbFacing(BlockState state) {
        return state.getValue(SmartDisplayLinkBlock.FACING);
    }

    @Override
    public void transform(BlockEntity blockEntity, StructureTransform transform) {
        for (LinkConnection conn : connections) {
            conn.targetOffset(transform.applyWithoutOffset(conn.targetOffset));
        }

        notifyUpdate();
    }

    @Setter
    @Getter
    public static class LinkConnection {
        private @Nullable String name;
        private @NotNull BlockPos targetOffset;
        private @Nullable ResourceLocation targetDimension;
        private @Nullable DisplayTarget target;
        private @Nullable DisplaySource source;
        private @NotNull CompoundTag sourceConfig;
        private int targetLine;
        private int refreshTicks;

        public LinkConnection(@Nullable String name, @NotNull BlockPos targetOffset, @Nullable DisplayTarget target, @Nullable DisplaySource source, @NotNull CompoundTag sourceConfig, int targetLine) {
            this(name, targetOffset, null, target, source, sourceConfig, targetLine);
        }

        public LinkConnection(@Nullable String name, @NotNull BlockPos targetOffset, @Nullable ResourceLocation targetDimension, @Nullable DisplayTarget target, @Nullable DisplaySource source, @NotNull CompoundTag sourceConfig, int targetLine) {
            this.name = name;
            this.targetOffset = targetOffset;
            this.targetDimension = targetDimension;
            this.target = target;
            this.source = source;
            this.sourceConfig = sourceConfig;
            this.targetLine = targetLine;
            this.refreshTicks = 0;
        }
    }
}
