package com.liansishen.numen.plugins.minecraft.pathing.drive;

import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.SectionPos17;
import com.liansishen.numen.api.compat.WorldBorder17;

/**
 * 1.7.10 活世界视图：只读取已加载区块，不触发区块加载或生成。
 */
public final class LiveWorld implements Terrain {

    private static final BlockState17 VOID = BlockState17.of(Blocks.air);

    private final WorldServer level;

    public LiveWorld(WorldServer level) {
        this.level = level;
    }

    public WorldServer level() {
        return level;
    }

    @Override
    public World rawWorld() {
        return level;
    }

    @Override
    public boolean isLoaded(int x, int z) {
        return chunk(x, z) != null;
    }

    @Override
    public int top(int x, int z) {
        Chunk chunk = chunk(x, z);
        if (chunk == null) {
            return getMinBuildHeight();
        }
        int lx = x & 15;
        int lz = z & 15;
        int startY = Math.min(getMaxBuildHeight() - 1, chunk.getTopFilledSegment() + 15);
        for (int y = startY; y >= getMinBuildHeight(); y--) {
            BlockState17 st = BlockState17.of(chunk.getBlock(lx, y, lz), chunk.getBlockMetadata(lx, y, lz));
            if (!st.isAir() && (st.blocksMotion() || st.liquid())) {
                return y + 1;
            }
        }
        return getMinBuildHeight();
    }

    private Chunk chunk(int x, int z) {
        int cx = SectionPos17.blockToSectionCoord(x);
        int cz = SectionPos17.blockToSectionCoord(z);
        if (!level.getChunkProvider().chunkExists(cx, cz)) {
            return null;
        }
        return level.getChunkFromChunkCoords(cx, cz);
    }

    @Override
    public BlockState17 getBlockState(int x, int y, int z) {
        if (isOutsideBuildHeight(y)) {
            return VOID;
        }
        Chunk chunk = chunk(x, z);
        if (chunk == null) {
            return VOID;
        }
        int lx = x & 15;
        int lz = z & 15;
        return BlockState17.of(chunk.getBlock(lx, y, lz), chunk.getBlockMetadata(lx, y, lz));
    }

    @Override
    public boolean airSection(int x, int y, int z) {
        if (isOutsideBuildHeight(y)) {
            return true;
        }
        Chunk chunk = chunk(x, z);
        if (chunk == null) {
            return true;
        }
        ExtendedBlockStorage[] storage = chunk.getBlockStorageArray();
        int idx = y >> 4;
        return idx < 0 || idx >= storage.length || storage[idx] == null || storage[idx].isEmpty();
    }

    @Override
    public TileEntity getBlockEntity(int x, int y, int z) {
        if (isOutsideBuildHeight(y)) {
            return null;
        }
        Chunk chunk = chunk(x, z);
        if (chunk == null) {
            return null;
        }
        return chunk.chunkTileEntityMap.get(new ChunkPosition(x & 15, y, z & 15));
    }

    @Override
    public WorldBorder17 border() {
        return WorldBorder17.DEFAULT;
    }

    @Override
    public boolean ultraWarm() {
        return level.provider != null && level.provider.isHellWorld;
    }
}
