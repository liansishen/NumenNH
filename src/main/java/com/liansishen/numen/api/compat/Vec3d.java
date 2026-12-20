package com.liansishen.numen.api.compat;

import net.minecraft.util.Vec3;

/**
 * 不可变三维浮点向量，替代 1.8+ {@code net.minecraft.world.phys.Vec3}。
 */
public record Vec3d(double x, double y, double z) {

    public static final Vec3d ZERO = new Vec3d(0.0D, 0.0D, 0.0D);

    public static Vec3d ofCenter(BlockPos pos) {
        return new Vec3d(pos.x() + 0.5D, pos.y() + 0.5D, pos.z() + 0.5D);
    }

    public static Vec3d atCenterOf(BlockPos pos) {
        return ofCenter(pos);
    }

    public static Vec3d atBottomCenterOf(BlockPos pos) {
        return new Vec3d(pos.x() + 0.5D, pos.y(), pos.z() + 0.5D);
    }

    public static Vec3d fromMc(Vec3 vec) {
        return new Vec3d(vec.xCoord, vec.yCoord, vec.zCoord);
    }

    public Vec3 toMc() {
        return Vec3.createVectorHelper(this.x, this.y, this.z);
    }

    public Vec3d add(double dx, double dy, double dz) {
        return new Vec3d(this.x + dx, this.y + dy, this.z + dz);
    }

    public Vec3d add(Vec3d other) {
        return add(other.x, other.y, other.z);
    }

    public Vec3d subtract(double dx, double dy, double dz) {
        return add(-dx, -dy, -dz);
    }

    public Vec3d subtract(Vec3d other) {
        return subtract(other.x, other.y, other.z);
    }

    public Vec3d scale(double factor) {
        return new Vec3d(this.x * factor, this.y * factor, this.z * factor);
    }

    public Vec3d multiply(double mx, double my, double mz) {
        return new Vec3d(this.x * mx, this.y * my, this.z * mz);
    }

    public double horizontalDistanceSqr() {
        return this.x * this.x + this.z * this.z;
    }

    public double horizontalDistance() {
        return Math.sqrt(horizontalDistanceSqr());
    }

    public Vec3d lerp(Vec3d to, double delta) {
        return new Vec3d(
            this.x + (to.x - this.x) * delta,
            this.y + (to.y - this.y) * delta,
            this.z + (to.z - this.z) * delta);
    }

    public double lengthSqr() {
        return this.x * this.x + this.y * this.y + this.z * this.z;
    }

    public double length() {
        return Math.sqrt(lengthSqr());
    }

    public Vec3d normalize() {
        double len = length();
        return len < 1.0E-4D ? ZERO : new Vec3d(this.x / len, this.y / len, this.z / len);
    }

    public double dot(Vec3d other) {
        return this.x * other.x + this.y * other.y + this.z * other.z;
    }

    public Vec3d cross(Vec3d other) {
        return new Vec3d(
            this.y * other.z - this.z * other.y,
            this.z * other.x - this.x * other.z,
            this.x * other.y - this.y * other.x);
    }

    public double distanceToSqr(Vec3d other) {
        return distanceToSqr(other.x, other.y, other.z);
    }

    public double distanceToSqr(double ox, double oy, double oz) {
        double dx = this.x - ox;
        double dy = this.y - oy;
        double dz = this.z - oz;
        return dx * dx + dy * dy + dz * dz;
    }

    public double distanceTo(Vec3d other) {
        return Math.sqrt(distanceToSqr(other));
    }
}
