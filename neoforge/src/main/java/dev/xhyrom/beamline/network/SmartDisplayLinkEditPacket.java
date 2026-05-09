package dev.xhyrom.beamline.network;

import com.simibubi.create.foundation.networking.BlockEntityConfigurationPacket;
import com.simibubi.create.foundation.utility.AdventureUtil;
import dev.xhyrom.beamline.block.entity.SmartDisplayLinkBlockEntity;
import dev.xhyrom.beamline.registry.Packets;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

public class SmartDisplayLinkEditPacket extends BlockEntityConfigurationPacket<SmartDisplayLinkBlockEntity> {
    public static final String ADD_TARGET = "add_target";
    public static final String DELETE = "delete";
    public static final String RESTORE_LAST = "restore_last";

    public static final StreamCodec<ByteBuf, SmartDisplayLinkEditPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC,
            packet -> packet.pos,
            ByteBufCodecs.STRING_UTF8,
            packet -> packet.action,
            ByteBufCodecs.VAR_INT,
            packet -> packet.linkIndex,
            ByteBufCodecs.COMPOUND_TAG,
            packet -> packet.payload,
            SmartDisplayLinkEditPacket::new
    );

    private final String action;
    private final int linkIndex;
    private final CompoundTag payload;

    public SmartDisplayLinkEditPacket(BlockPos pos, String action, int linkIndex, CompoundTag payload) {
        super(pos);
        this.action = action;
        this.linkIndex = linkIndex;
        this.payload = payload;
    }

    public static SmartDisplayLinkEditPacket addTarget(BlockPos linkPos, BlockPos targetPos, ResourceLocation targetDimension) {
        CompoundTag payload = new CompoundTag();
        payload.put("TargetPos", NbtUtils.writeBlockPos(targetPos));
        payload.putString("TargetDimension", targetDimension.toString());
        return new SmartDisplayLinkEditPacket(linkPos, ADD_TARGET, -1, payload);
    }

    public static SmartDisplayLinkEditPacket delete(BlockPos linkPos, int linkIndex) {
        return new SmartDisplayLinkEditPacket(linkPos, DELETE, linkIndex, new CompoundTag());
    }

    public static SmartDisplayLinkEditPacket restoreLast(BlockPos linkPos) {
        return new SmartDisplayLinkEditPacket(linkPos, RESTORE_LAST, -1, new CompoundTag());
    }

    @Override
    public void handle(ServerPlayer player) {
        if (player == null || player.isSpectator() || AdventureUtil.isAdventure(player))
            return;

        Level world = player.level();
        if (!world.isLoaded(this.pos))
            return;

        if (!this.pos.closerThan(player.blockPosition(), maxRange()))
            return;

        BlockEntity blockEntity = world.getBlockEntity(this.pos);
        if (!(blockEntity instanceof SmartDisplayLinkBlockEntity smartDisplayLink))
            return;

        applySettings(player, smartDisplayLink);
        if (!causeUpdate())
            return;

        smartDisplayLink.sendData();
        smartDisplayLink.setChanged();
    }

    @Override
    protected void applySettings(ServerPlayer player, SmartDisplayLinkBlockEntity be) {
        switch (action) {
            case ADD_TARGET -> {
                BlockPos targetPos = NbtUtils.readBlockPos(payload, "TargetPos").orElse(null);
                ResourceLocation targetDimension = ResourceLocation.tryParse(payload.getString("TargetDimension"));
                if (targetPos == null || targetDimension == null)
                    return;
                be.addTarget(targetPos, targetDimension);
            }
            case DELETE -> be.deleteConnection(linkIndex);
            case RESTORE_LAST -> be.restoreLastHistory();
            default -> {}
        }
    }

    @Override
    public PacketTypeProvider getTypeProvider() {
        return Packets.EDIT_SMART_DATA_GATHERER;
    }
}
