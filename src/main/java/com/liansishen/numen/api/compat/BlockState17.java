package com.liansishen.numen.api.compat;

import java.lang.reflect.Field;
import java.util.concurrent.ConcurrentHashMap;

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

    // 以 Block 实例为键缓存 16 个 meta 变体，避免跨存档 ID 重映射失效，并消除高频重复装箱分配。
    private static final ConcurrentHashMap<Block, BlockState17[]> CACHE = new ConcurrentHashMap<>(512);

    private static volatile Field blockHardnessField;
    private static volatile boolean blockHardnessResolved;

    public BlockState17 {
        block = block == null ? Blocks.air : block;
        meta = meta & 15;
    }

    public static BlockState17 of(Block block, int meta) {
        if (block == null || block == Blocks.air) {
            return AIR;
        }
        int m = meta & 15;
        BlockState17[] variants = CACHE.get(block);
        if (variants == null) {
            variants = CACHE.computeIfAbsent(block, b -> new BlockState17[16]);
        }
        BlockState17 cached = variants[m];
        if (cached == null) {
            cached = new BlockState17(block, m);
            variants[m] = cached;
        }
        return cached;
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
        return of(block, world.getBlockMetadata(x, y, z));
    }

    public static BlockState17 of(IBlockAccess world, BlockPos pos) {
        return of(world, pos.x(), pos.y(), pos.z());
    }

    public boolean isAir() {
        return this.block == null || this.block == Blocks.air || this.block.getMaterial() == Material.air;
    }

    public boolean is(Block other) {
        return this.block == other;
    }

    public Material material() {
        return this.block == null ? Material.air : this.block.getMaterial();
    }

    public boolean isSolid() {
        return material().isSolid();
    }

    public boolean isLiquid() {
        return material().isLiquid();
    }

    public boolean isReplaceable(IBlockAccess world, BlockPos pos) {
        return this.block.isReplaceable(world, pos.x(), pos.y(), pos.z());
    }

    public float hardness(World world, BlockPos pos) {
        return safeHardness(world, pos);
    }

    public float safeHardness(World world, BlockPos pos) {
        if (world != null && pos != null) {
            try {
                return this.block.getBlockHardness(world, pos.x(), pos.y(), pos.z());
            } catch (RuntimeException ignored) {}
        }
        return safeHardness();
    }

    public float safeHardness() {
        try {
            return this.block.getBlockHardness(null, 0, 0, 0);
        } catch (RuntimeException ignored) {}
        float raw = reflectBlockHardness(this.block);
        if (!Float.isNaN(raw) && raw != 0.0F) {
            return raw;
        }
        return this.block.getMaterial().isToolNotRequired() ? 0.0F : 3.0F;
    }

    private static float reflectBlockHardness(Block block) {
        if (!blockHardnessResolved) {
            Field found = null;
            for (String name : new String[] { "blockHardness", "field_149782_v" }) {
                try {
                    Field f = Block.class.getDeclaredField(name);
                    f.setAccessible(true);
                    found = f;
                    break;
                } catch (NoSuchFieldException | SecurityException ignored) {}
            }
            blockHardnessField = found;
            blockHardnessResolved = true;
        }
        Field field = blockHardnessField;
        if (field == null || block == null) {
            return Float.NaN;
        }
        try {
            return field.getFloat(block);
        } catch (IllegalAccessException | IllegalArgumentException ignored) {
            return Float.NaN;
        }
    }

    public float getDestroySpeed(World world, BlockPos pos) {
        return hardness(world, pos);
    }

    public boolean canSurvive(World world, BlockPos pos) {
        return this.block.canBlockStay(world, pos.x(), pos.y(), pos.z());
    }

    public boolean canBeReplaced() {
        return this.block.getMaterial().isReplaceable();
    }

    public boolean requiresCorrectToolForDrops() {
        return !material().isToolNotRequired();
    }

    public Block getBlock() {
        return this.block;
    }

    public boolean blocksMotion() {
        return material().blocksMovement();
    }

    public boolean liquid() {
        return material().isLiquid();
    }

    public FluidState17 getFluidState() {
        return FluidState17.of(this);
    }

    public float getDestroySpeed(BlockGetter17 level, BlockPos pos) {
        World raw = level != null ? level.rawWorld() : null;
        return safeHardness(raw, pos);
    }

    public String key() {
        return McRegistries.blockKey(this.block, this.meta);
    }
}
