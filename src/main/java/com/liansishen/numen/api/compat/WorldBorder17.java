package com.liansishen.numen.api.compat;

import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;

/**
 * 1.7.10 无原版 {@code WorldBorder}，提供不可变边界值对象供寻路与边界检查复用。
 */
public final class WorldBorder17 {

    public static final double DEFAULT_HALF_SIZE = 30_000_000.0D;
    public static final WorldBorder17 DEFAULT = new WorldBorder17(0.0D, 0.0D, DEFAULT_HALF_SIZE);

    private final double centerX;
    private final double centerZ;
    private final double halfSize;

    private WorldBorder17(double centerX, double centerZ, double halfSize) {
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.halfSize = Math.max(0.0D, halfSize);
    }

    public static WorldBorder17 of(double centerX, double centerZ, double halfSize) {
        return new WorldBorder17(centerX, centerZ, halfSize);
    }

    public double getMinX() {
        return this.centerX - this.halfSize;
    }

    public double getMaxX() {
        return this.centerX + this.halfSize;
    }

    public double getMinZ() {
        return this.centerZ - this.halfSize;
    }

    public double getMaxZ() {
        return this.centerZ + this.halfSize;
    }

    public boolean isWithinBounds(BlockPos pos) {
        return isWithinBounds(pos.x(), pos.z());
    }

    public boolean isWithinBounds(int x, int z) {
        return (double) (x + 1) > getMinX() && (double) x < getMaxX()
            && (double) (z + 1) > getMinZ() && (double) z < getMaxZ();
    }

    public boolean isWithinBounds(double x, double z) {
        return x >= getMinX() && x < getMaxX() && z >= getMinZ() && z < getMaxZ();
    }

    public boolean isWithinBounds(AxisAlignedBB box) {
        return box.maxX > getMinX() && box.minX < getMaxX() && box.maxZ > getMinZ() && box.minZ < getMaxZ();
    }

    public double getDistanceToBorder(double x, double z) {
        double dx = Math.min(x - getMinX(), getMaxX() - x);
        double dz = Math.min(z - getMinZ(), getMaxZ() - z);
        return Math.min(dx, dz);
    }

    public BlockPos clampToBounds(double x, double y, double z) {
        double cx = MathHelper.clamp_double(x, getMinX(), getMaxX());
        double cz = MathHelper.clamp_double(z, getMinZ(), getMaxZ());
        return BlockPos.of(cx, y, cz);
    }
}
