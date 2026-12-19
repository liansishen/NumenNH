package com.dwinovo.numen.api.compat;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/**
 * 1.7.10 不可变 {@code (Block, metadata)} 值对象，替代 1.8+ {@code BlockState}。
 */
public record BlockState17(Block block, int meta) {

    public static final BlockState17 AIR = new BlockState17(Blocks.air, 0);

    public BlockState17 {
        block = block == null ? Blocks.air : block;
        meta = meta & 15;
    }

    public static BlockState17 of(Block block, int meta) {
        if (block == null || block == Blocks.air) {
            return AIR;
        }
        return new BlockState17(block, meta);
    }

    public static BlockState17 of(Block block) {
        return of(block, 0);
    }

    public static BlockState17 of(IBlockAccess world, int x, int y, int z) {
        if (world == null) {
            return AIR;
        }
        Block block = world.getBlock(x, y, z);
        if (block == null || block == Blocks.air) {
            return AIR;
        }
        return new BlockState17(block, world.getBlockMetadata(x, y, z));
    }

    public static BlockState17 of(IBlockAccess world, BlockPos pos) {
        return of(world, pos.x(), pos.y(), pos.z());
    }

    public boolean isAir() {
        return this.block == Blocks.air || this.block.getMaterial() == Material.air;
    }

    public boolean is(Block other) {
        return this.block == other;
    }

    public Material material() {
        return this.block.getMaterial();
    }

    public boolean isSolid() {
        return this.block.getMaterial().isSolid();
    }

    public boolean isLiquid() {
        return this.block.getMaterial().isLiquid();
    }

    public boolean isReplaceable(IBlockAccess world, BlockPos pos) {
        return this.block.isReplaceable(world, pos.x(), pos.y(), pos.z());
    }

    public float hardness(World world, BlockPos pos) {
        return this.block.getBlockHardness(world, pos.x(), pos.y(), pos.z());
    }

    public String key() {
        return McRegistries.blockKey(this.block, this.meta);
    }
}
