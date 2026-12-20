package com.liansishen.numen.api.combat;

import com.liansishen.numen.api.compat.Vec3d;

/**
 * 一次远程瞄准结果。
 */
public record Aim(Vec3d lookPoint, Vec3d direction, double travelTicks) {

    public static final double THRESHOLD_DEGREES = 1.5;

    public static double angleDegrees(Vec3d a, Vec3d b) {
        if (a == null || b == null || a.lengthSqr() < 1.0e-6 || b.lengthSqr() < 1.0e-6) {
            return Double.MAX_VALUE;
        }
        double dot = Math.max(-1.0, Math.min(1.0, a.normalize().dot(b.normalize())));
        return Math.toDegrees(Math.acos(dot));
    }

    public boolean aligned(Vec3d view) {
        return angleDegrees(view, this.direction) <= THRESHOLD_DEGREES;
    }
}
