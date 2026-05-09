package dev.xhyrom.beamline.util;

import com.simibubi.create.infrastructure.config.AllConfigs;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class BeamlinePositioning {
    private static boolean lookedUpSable;
    private static Object sableHelper;
    private static Method sableDistanceSquared;

    private BeamlinePositioning() {
    }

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

    private static Method getSableDistanceSquared() {
        if (lookedUpSable)
            return sableDistanceSquared;

        lookedUpSable = true;
        try {
            Class<?> sableCompanion = Class.forName("dev.ryanhcode.sable.companion.SableCompanion");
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
        } catch (ReflectiveOperationException | LinkageError ignored) {
            sableHelper = null;
            sableDistanceSquared = null;
        }

        return sableDistanceSquared;
    }
}
