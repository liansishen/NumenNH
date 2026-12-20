package com.liansishen.numen.api.compat;

import net.minecraft.block.Block;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;

/**
 * 1.7.10 流体状态值对象，替代 1.13+ {@code net.minecraft.world.level.material.FluidState}。
 */
public final class FluidState17 {

    public static final FluidState17 EMPTY = new FluidState17(null, 0, false, false);

    private final Block block;
    private final int meta;
    private final boolean water;
    private final boolean lava;

    private FluidState17(Block block, int meta, boolean water, boolean lava) {
        this.block = block;
        this.meta = meta & 15;
        this.water = water;
        this.lava = lava;
    }

    public static FluidState17 of(BlockState17 state) {
        if (state == null || state.isAir()) {
            return EMPTY;
        }
        return of(state.block(), state.meta());
    }

    public static FluidState17 of(Block block, int meta) {
        if (block == null || block == Blocks.air) {
            return EMPTY;
        }
        Material mat = block.getMaterial();
        boolean isWater = mat == Material.water;
        boolean isLava = mat == Material.lava;
        if (!isWater && !isLava) {
            return EMPTY;
        }
        return new FluidState17(block, meta, isWater, isLava);
    }

    public boolean isEmpty() {
        return !this.water && !this.lava;
    }

    public boolean isWater() {
        return this.water;
    }

    public boolean isLava() {
        return this.lava;
    }

    public boolean isSameKind(FluidState17 other) {
        if (other == null || other.isEmpty() || isEmpty()) {
            return false;
        }
        return this.water == other.water && this.lava == other.lava;
    }

    public boolean isSource() {
        return !isEmpty() && this.meta == 0;
    }

    public boolean isFalling() {
        return !isEmpty() && (this.meta & 8) != 0;
    }

    public int getAmount() {
        if (isEmpty()) {
            return 0;
        }
        if (isFalling()) {
            return 8;
        }
        return Math.max(1, 8 - (this.meta & 7));
    }

    public float getOwnHeight() {
        if (isEmpty()) {
            return 0.0F;
        }
        return 1.0F - BlockLiquid.getLiquidHeightPercent(this.meta);
    }

    public float getHeight(BlockGetter17 level, BlockPos pos) {
        if (isEmpty()) {
            return 0.0F;
        }
        if (level != null && isSameKind(level.getFluidState(pos.x(), pos.y() + 1, pos.z()))) {
            return 1.0F;
        }
        return getOwnHeight();
    }

    /**
     * 纯只读复刻 1.7.10 {@code BlockLiquid.getFlowVector}，不依赖 {@code World} 实例。
     */
    public Vec3d getFlow(BlockGetter17 level, BlockPos pos) {
        if (isEmpty() || level == null) {
            return Vec3d.ZERO;
        }
        int x = pos.x();
        int y = pos.y();
        int z = pos.z();
        double fx = 0.0D;
        double fy = 0.0D;
        double fz = 0.0D;
        int decay = effectiveDecay(level, x, y, z);
        for (Direction side : Direction.HORIZONTAL) {
            int nx = x + side.stepX();
            int nz = z + side.stepZ();
            int neighborDecay = effectiveDecay(level, nx, y, nz);
            if (neighborDecay < 0) {
                if (!level.getBlockState(nx, y, nz).blocksMotion()) {
                    neighborDecay = effectiveDecay(level, nx, y - 1, nz);
                    if (neighborDecay >= 0) {
                        int diff = neighborDecay - (decay - 8);
                        fx += side.stepX() * diff;
                        fz += side.stepZ() * diff;
                    }
                }
            } else {
                int diff = neighborDecay - decay;
                fx += side.stepX() * diff;
                fz += side.stepZ() * diff;
            }
        }
        if (this.meta >= 8) {
            boolean againstWall = false;
            for (Direction side : Direction.HORIZONTAL) {
                int nx = x + side.stepX();
                int nz = z + side.stepZ();
                if (isSolidFace(level, nx, y, nz) || isSolidFace(level, nx, y + 1, nz)) {
                    againstWall = true;
                    break;
                }
            }
            if (againstWall) {
                Vec3d flat = new Vec3d(fx, 0.0D, fz).normalize();
                fx = flat.x();
                fz = flat.z();
                fy = -6.0D;
            }
        }
        return new Vec3d(fx, fy, fz).normalize();
    }

    private int effectiveDecay(BlockGetter17 level, int x, int y, int z) {
        FluidState17 other = level.getFluidState(x, y, z);
        if (!isSameKind(other)) {
            return -1;
        }
        return other.meta >= 8 ? 0 : other.meta;
    }

    private boolean isSolidFace(BlockGetter17 level, int x, int y, int z) {
        BlockState17 st = level.getBlockState(x, y, z);
        if (this.isSameKind(st.getFluidState())) {
            return false;
        }
        if (st.material() == Material.ice) {
            return false;
        }
        return st.material().isSolid();
    }

    public BlockState17 createLegacyBlock() {
        if (isEmpty()) {
            return BlockState17.AIR;
        }
        return BlockState17.of(this.block, this.meta);
    }

    public Block block() {
        return this.block;
    }

    public int meta() {
        return this.meta;
    }
}
