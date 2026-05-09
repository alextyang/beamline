package dev.xhyrom.beamline.util;

import com.simibubi.create.api.behaviour.display.DisplayTarget;
import com.simibubi.create.infrastructure.config.AllConfigs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

public final class BeamlinePositioning {
    private static boolean lookedUpSable;
    private static Object sableHelper;
    private static Method sableDistanceSquared;
    private static Method sableGetContaining;
    private static Method sableProjectOutOfSubLevel;
    private static Method sableRunIncludingSubLevels;
    private static Method sableSubLevelId;

    private BeamlinePositioning() {
    }

    public record ResolvedDisplayTarget(BlockPos pos, DisplayTarget target) {}

    public static boolean isWithinDisplayLinkRange(Level level, BlockPos source, BlockPos target) {
        int range = AllConfigs.server().logistics.displayLinkRange.get();
        return isWithinRange(level, source, target, range);
    }

    public static boolean isWithinRange(Level level, BlockPos source, BlockPos target, int range) {
        if (range == -1)
            return true;
        return distanceSquared(level, source, target) < range * range;
    }

    public static double distanceSquared(Level level, BlockPos source, BlockPos target) {
        Method sableMethod = getSableDistanceSquared();
        if (sableMethod != null) {
            try {
                return (double) sableMethod.invoke(
                        sableHelper,
                        level,
                        source.getX() + 0.5D,
                        source.getY() + 0.5D,
                        source.getZ() + 0.5D,
                        target.getX() + 0.5D,
                        target.getY() + 0.5D,
                        target.getZ() + 0.5D
                );
            } catch (ReflectiveOperationException | LinkageError ignored) {
                sableDistanceSquared = null;
                sableHelper = null;
            }
        }

        return source.distSqr(target);
    }

    public static Optional<ResolvedDisplayTarget> resolveDisplayTarget(LevelAccessor level, BlockPos pos) {
        if (!(level instanceof Level concreteLevel)) {
            DisplayTarget target = DisplayTarget.get(level, pos);
            return target == null ? Optional.empty() : Optional.of(new ResolvedDisplayTarget(pos, target));
        }

        DisplayTarget directTarget = DisplayTarget.get(concreteLevel, pos);
        if (directTarget != null)
            return Optional.of(new ResolvedDisplayTarget(pos, directTarget));

        Object helper = getSableHelper();
        if (helper == null || sableRunIncludingSubLevels == null)
            return Optional.empty();

        try {
            Object containingSubLevel = getContainingSubLevel(concreteLevel, pos);
            BiFunction<Object, BlockPos, ResolvedDisplayTarget> converter = (subLevel, candidatePos) -> {
                DisplayTarget target = DisplayTarget.get(concreteLevel, candidatePos);
                return target == null ? null : new ResolvedDisplayTarget(candidatePos, target);
            };
            Object resolved = sableRunIncludingSubLevels.invoke(
                    helper,
                    concreteLevel,
                    Vec3.atCenterOf(pos),
                    true,
                    containingSubLevel,
                    converter
            );
            if (resolved instanceof ResolvedDisplayTarget target)
                return Optional.of(target);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            clearSableLookup();
        }

        return Optional.empty();
    }

    public static Vec3 projectOutOfSubLevel(Level level, Vec3 pos) {
        Object helper = getSableHelper();
        if (helper != null && sableProjectOutOfSubLevel != null) {
            try {
                Object projected = sableProjectOutOfSubLevel.invoke(helper, level, pos);
                if (projected instanceof Vec3 vec3)
                    return vec3;
            } catch (ReflectiveOperationException | LinkageError ignored) {
                clearSableLookup();
            }
        }

        return pos;
    }

    public static Optional<UUID> getContainingSubLevelId(Level level, BlockPos pos) {
        Object subLevel = getContainingSubLevel(level, pos);
        if (subLevel == null || sableSubLevelId == null)
            return Optional.empty();

        try {
            Object uuid = sableSubLevelId.invoke(subLevel);
            return uuid instanceof UUID id ? Optional.of(id) : Optional.empty();
        } catch (ReflectiveOperationException | LinkageError ignored) {
            clearSableLookup();
            return Optional.empty();
        }
    }

    private static @Nullable Object getContainingSubLevel(Level level, BlockPos pos) {
        Object helper = getSableHelper();
        if (helper == null || sableGetContaining == null)
            return null;

        try {
            return sableGetContaining.invoke(helper, level, pos);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            clearSableLookup();
            return null;
        }
    }

    private static Method getSableDistanceSquared() {
        getSableHelper();
        return sableDistanceSquared;
    }

    private static @Nullable Object getSableHelper() {
        if (lookedUpSable)
            return sableHelper;

        lookedUpSable = true;
        try {
            Class<?> sableCompanion = Class.forName("dev.ryanhcode.sable.companion.SableCompanion");
            Class<?> subLevelAccess = Class.forName("dev.ryanhcode.sable.companion.SubLevelAccess");
            Field helperField = sableCompanion.getField("INSTANCE");
            sableHelper = helperField.get(null);
            sableDistanceSquared = sableHelper.getClass().getMethod(
                    "distanceSquaredWithSubLevels",
                    Level.class,
                    double.class,
                    double.class,
                    double.class,
                    double.class,
                    double.class,
                    double.class
            );
            sableGetContaining = sableHelper.getClass().getMethod("getContaining", Level.class, Vec3i.class);
            sableProjectOutOfSubLevel = sableHelper.getClass().getMethod("projectOutOfSubLevel", Level.class, Position.class);
            sableRunIncludingSubLevels = sableHelper.getClass().getMethod(
                    "runIncludingSubLevels",
                    Level.class,
                    Position.class,
                    boolean.class,
                    subLevelAccess,
                    BiFunction.class
            );
            sableSubLevelId = subLevelAccess.getMethod("getUniqueId");
        } catch (ReflectiveOperationException | LinkageError ignored) {
            clearSableLookup();
        }

        return sableHelper;
    }

    private static void clearSableLookup() {
        sableHelper = null;
        sableDistanceSquared = null;
        sableGetContaining = null;
        sableProjectOutOfSubLevel = null;
        sableRunIncludingSubLevels = null;
        sableSubLevelId = null;
    }
}
