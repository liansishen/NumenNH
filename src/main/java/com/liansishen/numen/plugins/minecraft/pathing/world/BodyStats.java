package com.liansishen.numen.plugins.minecraft.pathing.world;

import com.liansishen.numen.api.compat.Vec3d;

/**
 * 身体的物理量（1.7.10 轻量尺寸定义，零 1.21 {@code EntityDimensions} 依赖）。
 */
public record BodyStats(Dims standing, double stepHeight,
                        double jumpStrength, double gravity, double movementSpeed, double blockReach,
                        boolean walksOnPowderSnow, boolean frostWalker) {

    public record Dims(double width, double height, double eyeHeight) {

        public static final Dims PLAYER = new Dims(0.6D, 1.8D, 1.62D);
    }

    public double width() {
        return standing.width();
    }

    public double height() {
        return standing.height();
    }

    public double eyeHeight() {
        return standing.eyeHeight();
    }

    public Vec3d eye(int x, double feetY, int z) {
        return new Vec3d(x + 0.5, feetY + eyeHeight(), z + 0.5);
    }
}
