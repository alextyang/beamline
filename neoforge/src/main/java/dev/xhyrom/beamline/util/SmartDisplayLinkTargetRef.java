package dev.xhyrom.beamline.util;

import com.simibubi.create.api.behaviour.display.DisplayTarget;
import com.simibubi.create.api.registry.CreateBuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

public final class SmartDisplayLinkTargetRef {
    public static final String TAG = "TargetRef";
    private static final int SCHEMA = 1;

    private SmartDisplayLinkTargetRef() {
    }

    public static void write(CompoundTag connectionTag, @Nullable ResourceLocation dimension, BlockPos targetPos, @Nullable DisplayTarget target) {
        write(connectionTag, null, dimension, targetPos, target);
    }

    public static void write(CompoundTag connectionTag, @Nullable Level level, @Nullable ResourceLocation dimension, BlockPos targetPos, @Nullable DisplayTarget target) {
        CompoundTag ref = new CompoundTag();
        ref.putInt("Schema", SCHEMA);
        ref.putString("Kind", "block_pos");
        ref.put("TargetPos", NbtUtils.writeBlockPos(targetPos));

        if (dimension != null)
            ref.putString("TargetDimension", dimension.toString());

        if (target != null) {
            ResourceLocation targetType = CreateBuiltInRegistries.DISPLAY_TARGET.getKey(target);
            if (targetType != null)
                ref.putString("TargetType", targetType.toString());
        }

        if (level != null) {
            writeVec3(ref, "GlobalTargetCenter", BeamlinePositioning.projectOutOfSubLevel(level, Vec3.atCenterOf(targetPos)));
            Optional<UUID> subLevelId = BeamlinePositioning.getContainingSubLevelId(level, targetPos);
            subLevelId.ifPresent(uuid -> ref.putUUID("TargetSubLevel", uuid));
        }

        connectionTag.put(TAG, ref);
    }

    public static boolean hasExplicitDimension(CompoundTag connectionTag) {
        return connectionTag.contains("TargetDimension")
                || connectionTag.contains(TAG) && connectionTag.getCompound(TAG).contains("TargetDimension");
    }

    public static Optional<BlockPos> readTargetPos(CompoundTag connectionTag) {
        if (connectionTag.contains(TAG)) {
            Optional<BlockPos> targetPos = NbtUtils.readBlockPos(connectionTag.getCompound(TAG), "TargetPos");
            if (targetPos.isPresent())
                return targetPos;
        }

        return NbtUtils.readBlockPos(connectionTag, "TargetPos");
    }

    public static Optional<BlockPos> readGlobalTargetBlockPos(CompoundTag connectionTag) {
        Optional<Vec3> center = readVec3(connectionTag, "GlobalTargetCenter");
        return center.map(BlockPos::containing);
    }

    public static Optional<ResourceLocation> readDimension(CompoundTag connectionTag) {
        if (connectionTag.contains(TAG)) {
            ResourceLocation parsed = ResourceLocation.tryParse(connectionTag.getCompound(TAG).getString("TargetDimension"));
            if (parsed != null)
                return Optional.of(parsed);
        }

        if (connectionTag.contains("TargetDimension")) {
            ResourceLocation parsed = ResourceLocation.tryParse(connectionTag.getString("TargetDimension"));
            if (parsed != null)
                return Optional.of(parsed);
        }

        return Optional.empty();
    }

    public static Optional<ResourceLocation> readTargetType(CompoundTag connectionTag) {
        if (connectionTag.contains(TAG)) {
            ResourceLocation parsed = ResourceLocation.tryParse(connectionTag.getCompound(TAG).getString("TargetType"));
            if (parsed != null)
                return Optional.of(parsed);
        }

        if (connectionTag.contains("TargetType")) {
            ResourceLocation parsed = ResourceLocation.tryParse(connectionTag.getString("TargetType"));
            if (parsed != null)
                return Optional.of(parsed);
        }

        return Optional.empty();
    }

    private static void writeVec3(CompoundTag tag, String key, Vec3 vec) {
        CompoundTag vecTag = new CompoundTag();
        vecTag.putDouble("X", vec.x);
        vecTag.putDouble("Y", vec.y);
        vecTag.putDouble("Z", vec.z);
        tag.put(key, vecTag);
    }

    private static Optional<Vec3> readVec3(CompoundTag connectionTag, String key) {
        CompoundTag ref = connectionTag.contains(TAG) ? connectionTag.getCompound(TAG) : connectionTag;
        if (!ref.contains(key))
            return Optional.empty();

        CompoundTag vecTag = ref.getCompound(key);
        return Optional.of(new Vec3(vecTag.getDouble("X"), vecTag.getDouble("Y"), vecTag.getDouble("Z")));
    }
}
