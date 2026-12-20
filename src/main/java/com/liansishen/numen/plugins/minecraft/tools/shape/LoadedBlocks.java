package com.liansishen.numen.plugins.minecraft.tools.shape;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.sdk.Call;
import com.liansishen.numen.plugins.minecraft.scan.BlockScanner;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 形状要读的世界:只读已加载区块({@link BlockScanner#loadedChunk})，读不到的格直接失败而不触发区块加载。
 */
class LoadedBlocks {

    /** 一次调用读的水平范围上限(列数):1024 见方。 */
    static final long MAX_COLUMNS = 1024L * 1024L;

    private final WorldServer level;
    private final BlockPos her;
    private Chunk chunk;
    private int chunkX = Integer.MIN_VALUE;
    private int chunkZ = Integer.MIN_VALUE;

    LoadedBlocks(WorldServer level, BlockPos her) {
        this.level = level;
        this.her = her;
    }

    int minY() {
        return 0;
    }

    /** 世界里最高的一格。 */
    int maxY() {
        return level.getHeight() - 1;
    }

    WorldServer level() {
        return level;
    }

    BlockState17 at(int x, int y, int z) {
        if (y < minY() || y > maxY()) {
            return BlockState17.of(Blocks.air, 0);
        }
        Chunk c = chunkAt(x, z);
        int lx = x & 15;
        int lz = z & 15;
        Block b = c.getBlock(lx, y, lz);
        int meta = c.getBlockMetadata(lx, y, lz);
        return BlockState17.of(b == null ? Blocks.air : b, meta);
    }

    BlockState17 at(BlockPos pos) {
        return at(pos.x(), pos.y(), pos.z());
    }

    private Chunk chunkAt(int x, int z) {
        return chunk(x >> 4, z >> 4);
    }

    /** 已加载的这个区块;没加载就整个调用失败。 */
    Chunk chunk(int cx, int cz) {
        if (chunk == null || cx != chunkX || cz != chunkZ) {
            Chunk loaded = BlockScanner.loadedChunk(level, cx, cz);
            if (loaded == null) {
                throw unloaded(List.of(new int[] {cx, cz}), 1);
            }
            chunk = loaded;
            chunkX = cx;
            chunkZ = cz;
        }
        return chunk;
    }

    /** 这一格所在的区块已加载。 */
    void requireLoaded(BlockPos pos) {
        chunkAt(pos.x(), pos.z());
    }

    /** 这一格的群系,读已加载的区块。 */
    BiomeGenBase biome(BlockPos pos) {
        Chunk c = chunkAt(pos.x(), pos.z());
        return c.getBiomeGenForWorldCoords(pos.x() & 15, pos.z() & 15, level.getWorldChunkManager());
    }

    /** 这个方框(含边界)盖到的区块都已加载,否则整个调用失败。 */
    void require(int minX, int minZ, int maxX, int maxZ) {
        long columns = ((long) maxX - minX + 1) * ((long) maxZ - minZ + 1);
        if (columns > MAX_COLUMNS) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "that reads " + columns + " columns of the world, more than the "
                + MAX_COLUMNS + " one call reads; ask for a smaller area (or a part of it at a time)", null);
        }
        Set<Long> chunks = new LinkedHashSet<>();
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                chunks.add(chunkKey(cx, cz));
            }
        }
        requireChunks(chunks);
    }

    /** 这些区块({@link #chunkKey})都已加载,否则整个调用失败。 */
    void requireChunks(Set<Long> chunks) {
        List<int[]> missing = new ArrayList<>();
        int count = 0;
        for (long key : chunks) {
            int cx = (int) (key >> 32);
            int cz = (int) key;
            if (BlockScanner.loadedChunk(level, cx, cz) == null) {
                count++;
                if (missing.size() < 3) {
                    missing.add(new int[] {cx, cz});
                }
            }
        }
        if (count > 0) {
            throw unloaded(missing, count);
        }
    }

    static long chunkKey(int cx, int cz) {
        return (((long) cx) << 32) | (cz & 0xffffffffL);
    }

    private ApiError unloaded(List<int[]> chunks, int count) {
        StringBuilder where = new StringBuilder();
        for (int[] c : chunks) {
            where.append(where.isEmpty() ? "" : "; ").append("x ").append(c[0] * 16).append(" to ").append(c[0] * 16 + 15)
                .append(", z ").append(c[1] * 16).append(" to ").append(c[1] * 16 + 15);
        }
        int[] first = chunks.get(0);
        BlockPos middle = new BlockPos(first[0] * 16 + 8, her.y(), first[1] * 16 + 8);
        return new ApiError(ErrorKind.NOT_FOUND, "the world there is not loaded, so it cannot be read: " + where
            + (count > chunks.size() ? " and " + (count - chunks.size()) + " more chunk(s)" : ""),
            Call.of("minecraft.walk", middle));
    }
}
