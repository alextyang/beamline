package dev.xhyrom.beamline.item;

import com.simibubi.create.api.behaviour.display.DisplayTarget;
import com.simibubi.create.infrastructure.config.AllConfigs;
import dev.xhyrom.beamline.block.entity.SmartDisplayLinkBlockEntity;
import dev.xhyrom.beamline.util.BeamlinePositioning;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.List;

public class SmartDisplayLinkBlockItem extends MultipleClickToLinkBlockItem {
    public SmartDisplayLinkBlockItem(Block pBlock, Properties pProperties) {
        super(pBlock, pProperties);
    }

    @OnlyIn(Dist.CLIENT)
    public AABB getSelectionBounds(BlockPos pos) {
        final Level world = Minecraft.getInstance().level;
        assert world != null;

        return BeamlinePositioning.resolveDisplayTarget(world, pos)
                .map(resolved -> resolved.target().getMultiblockBounds(world, resolved.pos()))
                .orElseGet(() -> super.getSelectionBounds(pos));
    }

    @Override
    public int getMaxDistanceFromSelection() {
        return AllConfigs.server().logistics.displayLinkRange.get();
    }

    @Override
    public String getMessageTranslationKey() {
        return "smart_display_link";
    }

    protected boolean arePositionsEquivalent(BlockPos posA, BlockPos posB, Level level) {
        if (posA.equals(posB)) return true;

        var targetA = BeamlinePositioning.resolveDisplayTarget(level, posA);
        var targetB = BeamlinePositioning.resolveDisplayTarget(level, posB);

        if (targetA.isEmpty() || targetB.isEmpty()) return false;

        AABB boundsA = targetA.get().target().getMultiblockBounds(level, targetA.get().pos());
        AABB boundsB = targetB.get().target().getMultiblockBounds(level, targetB.get().pos());

        return boundsA.intersects(boundsB);
    }

    @Override
    protected BlockPos resolveSelectionTarget(Level level, BlockPos pos) {
        return BeamlinePositioning.resolveDisplayTarget(level, pos)
                .map(BeamlinePositioning.ResolvedDisplayTarget::pos)
                .orElse(pos);
    }

    @Override
    protected boolean isPositionSelected(ItemStack stack, BlockPos pos, Level level) {
        return getSelections(stack).stream()
                .anyMatch(data -> arePositionsEquivalent(pos, data.pos(), level));
    }

    @Override
    protected int addLinksToExisting(BlockEntity be, List<LinkData> selections, Level level) {
        if (!(be instanceof SmartDisplayLinkBlockEntity linkBe)) return 0;

        int count = 0;
        BlockPos bePos = linkBe.getBlockPos();

        for (LinkData sel : selections) {
            if (!sel.dim().equals(level.dimension().location()))
                continue;

            BlockPos newTargetPos = sel.pos();
            if (!BeamlinePositioning.isWithinDisplayLinkRange(level, bePos, newTargetPos))
                continue;

            boolean alreadyExists = linkBe.connections.stream().anyMatch(conn -> {
                if (conn.targetDimension() != null && !sel.dim().equals(conn.targetDimension()))
                    return false;
                BlockPos existingTargetPos = linkBe.resolveTargetPosition(conn);
                return arePositionsEquivalent(newTargetPos, existingTargetPos, level);
            });

            if (alreadyExists)
                continue;

            if (count == 0)
                linkBe.recordHistory();

            linkBe.connections.add(new SmartDisplayLinkBlockEntity.LinkConnection(
                    null,
                    newTargetPos.subtract(bePos),
                    sel.dim(),
                    null,
                    null,
                    new CompoundTag(),
                    0
            ));
            count++;
        }

        return count;
    }

    @Override
    public boolean isValidTarget(LevelAccessor level, BlockPos pos) {
        return BeamlinePositioning.resolveDisplayTarget(level, pos).isPresent();
    }
}
