package com.liansishen.numen.api.compat;

/**
 * 1.7.10 方块点选/射线结果值对象，替代 1.8+ {@code BlockHitResult}。
 */
public record BlockHit(BlockPos pos, Direction face, Vec3d location, boolean miss) {

    public static BlockHit hit(BlockPos pos, Direction face, Vec3d location) {
        return new BlockHit(pos.immutable(), face, location, false);
    }

    public static BlockHit missed(Vec3d location, Direction face, BlockPos pos) {
        return new BlockHit(pos.immutable(), face, location, true);
    }

    public boolean isHit() {
        return !this.miss;
    }
}
