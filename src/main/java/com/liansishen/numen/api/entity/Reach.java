package com.liansishen.numen.api.entity;

import net.minecraft.util.AxisAlignedBB;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Vec3d;

/**
 * 走到位与交互距离判据（纯几何）。
 */
public final class Reach {

    private Reach() {}

    public static boolean reaches(Vec3d eye, BlockPos target, double range) {
        return distanceToBoxSqr(eye, target.x(), target.y(), target.z(), target.x() + 1.0, target.y() + 1.0,
            target.z() + 1.0) < range * range;
    }

    public static boolean reaches(Vec3d eye, AxisAlignedBB box, double range) {
        return distanceToBoxSqr(eye, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ) < range * range;
    }

    public static double distanceToBoxSqr(Vec3d point, double minX, double minY, double minZ, double maxX,
        double maxY, double maxZ) {
        double dx = axisGap(point.x(), minX, maxX);
        double dy = axisGap(point.y(), minY, maxY);
        double dz = axisGap(point.z(), minZ, maxZ);
        return dx * dx + dy * dy + dz * dz;
    }

    private static double axisGap(double value, double min, double max) {
        if (value < min) {
            return min - value;
        }
        if (value > max) {
            return value - max;
        }
        return 0.0;
    }
}
