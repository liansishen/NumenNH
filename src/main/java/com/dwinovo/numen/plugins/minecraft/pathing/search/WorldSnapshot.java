package com.dwinovo.numen.plugins.minecraft.pathing.search;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import com.dwinovo.numen.api.compat.BlockGetter17;
import com.dwinovo.numen.api.compat.BlockPos;
import com.dwinovo.numen.api.compat.BlockState17;
import com.dwinovo.numen.api.compat.SectionPos17;
import com.dwinovo.numen.api.compat.WorldBorder17;
import com.dwinovo.numen.plugins.minecraft.pathing.world.CellFlags;

/**
 * 1.7.10 线程安全只读世界快照（兼容 GTNH EndlessIDs）：
 * 在主线程通过 {@link ExtendedBlockStorage#getBlockByExtId} 与 {@link ExtendedBlockStorage#getExtBlockMetadata}
 * 生成区段调色板（{@code BlockState17[] palette + short[4096] indices}），工作线程只读并发访问零竞态。
 */
public final class WorldSnapshot implements SearchView {

    public static final int SEARCH_RADIUS = 9;
    private static final int SECTION_COUNT = 16;
    private static final int CELLS_PER_SECTION = 4096;

    private static final BlockState17 AIR = BlockState17.AIR;
    private static final BlockState17[] AIR_LAYER = airLayer();
    private static final byte[] AIR_FLAGS = airFlags();
    private static final VarHandle LAYER = MethodHandles.arrayElementVarHandle(BlockState17[][].class);
    private static final VarHandle FLAG_LAYER = MethodHandles.arrayElementVarHandle(byte[][].class);

    private static BlockState17[] airLayer() {
        BlockState17[] layer = new BlockState17[256];
        Arrays.fill(layer, AIR);
        return layer;
    }

    private static byte[] airFlags() {
        byte[] layer = new byte[256];
        Arrays.fill(layer, (byte) CellFlags.AIR);
        return layer;
    }

    @FunctionalInterface
    public interface Sections {
        ExtendedBlockStorage[] of(int chunkX, int chunkZ);
    }

    /** 不可变区段调色板拷贝，行优先 {@code (y << 8) | (z << 4) | x}。 */
    private static final class SectionCopy {

        final BlockState17[] palette;
        final int[] indices;

        SectionCopy(BlockState17[] palette, int[] indices) {
            this.palette = palette;
            this.indices = indices;
        }

        static SectionCopy fromStorage(ExtendedBlockStorage storage) {
            if (storage == null || storage.isEmpty()) {
                return null;
            }
            List<BlockState17> pal = new ArrayList<>(16);
            Map<BlockState17, Integer> map = new HashMap<>(32);
            pal.add(AIR);
            map.put(AIR, 0);
            int[] idx = new int[CELLS_PER_SECTION];
            boolean anyNonAir = false;
            for (int y = 0; y < 16; y++) {
                int yOff = y << 8;
                for (int z = 0; z < 16; z++) {
                    int yzOff = yOff | (z << 4);
                    for (int x = 0; x < 16; x++) {
                        Block block = storage.getBlockByExtId(x, y, z);
                        if (block == null || block == Blocks.air) {
                            continue;
                        }
                        anyNonAir = true;
                        BlockState17 st = BlockState17.of(block, storage.getExtBlockMetadata(x, y, z));
                        Integer id = map.get(st);
                        if (id == null) {
                            id = pal.size();
                            pal.add(st);
                            map.put(st, id);
                        }
                        idx[yzOff | x] = id;
                    }
                }
            }
            return anyNonAir ? new SectionCopy(pal.toArray(new BlockState17[0]), idx) : null;
        }

        BlockState17 get(int x, int y, int z) {
            return this.palette[this.indices[(y << 8) | (z << 4) | x]];
        }
    }

    private final int minChunkX;
    private final int minChunkZ;
    private final int side;
    private final SectionCopy[][] chunks;
    private final BlockState17[][][] layers;
    private final byte[][][] flagLayers;
    private final int minBuildHeight;
    private final int height;
    private final int minSection;
    private final WorldBorder17 border;
    private final boolean ultraWarm;

    private WorldSnapshot(BlockGetter17 heights, WorldBorder17 border, boolean ultraWarm, Sections source,
        int centerX, int centerZ, int radius) {
        this.minChunkX = centerX - radius;
        this.minChunkZ = centerZ - radius;
        this.side = 2 * radius + 1;
        this.chunks = new SectionCopy[this.side * this.side][];
        this.layers = new BlockState17[this.side * this.side][][];
        this.flagLayers = new byte[this.side * this.side][][];
        this.minBuildHeight = heights != null ? heights.getMinBuildHeight() : 0;
        this.height = heights != null ? heights.getHeight() : 256;
        this.minSection = heights != null ? heights.getMinSection() : 0;
        this.border = border != null ? border : WorldBorder17.DEFAULT;
        this.ultraWarm = ultraWarm;
        for (int i = 0; i < this.side; i++) {
            for (int j = 0; j < this.side; j++) {
                ExtendedBlockStorage[] sections = source.of(this.minChunkX + i, this.minChunkZ + j);
                if (sections == null) {
                    continue;
                }
                int len = Math.max(SECTION_COUNT, sections.length);
                SectionCopy[] copies = new SectionCopy[len];
                for (int s = 0; s < sections.length; s++) {
                    copies[s] = SectionCopy.fromStorage(sections[s]);
                }
                int cIdx = i * this.side + j;
                this.chunks[cIdx] = copies;
                this.layers[cIdx] = new BlockState17[len * 16][];
                this.flagLayers[cIdx] = new byte[len * 16][];
            }
        }
    }

    public static WorldSnapshot around(World level, BlockPos start, int radius) {
        return capture(level, SectionPos17.blockToSectionCoord(start.getX()),
            SectionPos17.blockToSectionCoord(start.getZ()), radius);
    }

    public static WorldSnapshot capture(World level, int centerX, int centerZ, int radius) {
        boolean hell = level.provider != null && level.provider.isHellWorld;
        return capture(null, WorldBorder17.DEFAULT, hell, (cx, cz) -> {
            if (!level.getChunkProvider().chunkExists(cx, cz)) {
                return null;
            }
            Chunk chunk = level.getChunkFromChunkCoords(cx, cz);
            return chunk == null ? null : chunk.getBlockStorageArray();
        }, centerX, centerZ, radius);
    }

    public static WorldSnapshot capture(BlockGetter17 heights, WorldBorder17 border, boolean ultraWarm,
        Sections source, int centerX, int centerZ, int radius) {
        if (radius < 0) {
            throw new IllegalArgumentException("the radius must not be negative: " + radius);
        }
        return new WorldSnapshot(heights, border, ultraWarm, source, centerX, centerZ, radius);
    }

    private SectionCopy[] chunk(int x, int z) {
        int i = SectionPos17.blockToSectionCoord(x) - this.minChunkX;
        int j = SectionPos17.blockToSectionCoord(z) - this.minChunkZ;
        if (i < 0 || j < 0 || i >= this.side || j >= this.side) {
            return null;
        }
        return this.chunks[i * this.side + j];
    }

    @Override
    public boolean isLoaded(int x, int z) {
        return chunk(x, z) != null;
    }

    @Override
    public void forEachBlock(int fromY, int toY, Predicate<BlockState17> wanted, ObjIntConsumer<BlockState17> visitor) {
        int firstSection = Math.max(0, (fromY >> 4) - this.minSection);
        for (int c = 0; c < this.chunks.length; c++) {
            SectionCopy[] sections = this.chunks[c];
            if (sections == null) {
                continue;
            }
            int lastSection = Math.min(sections.length - 1, ((toY - 1) >> 4) - this.minSection);
            for (int s = firstSection; s <= lastSection; s++) {
                SectionCopy section = sections[s];
                if (section == null) {
                    continue;
                }
                boolean[] match = new boolean[section.palette.length];
                boolean any = false;
                for (int p = 0; p < section.palette.length; p++) {
                    if (wanted.test(section.palette[p])) {
                        match[p] = true;
                        any = true;
                    }
                }
                if (!any) {
                    continue;
                }
                int bottom = (this.minSection + s) << 4;
                int yStart = Math.max(0, fromY - bottom);
                int yEnd = Math.min(16, toY - bottom);
                for (int y = yStart; y < yEnd; y++) {
                    int yOff = y << 8;
                    for (int k = 0; k < 256; k++) {
                        int pid = section.indices[yOff | k];
                        if (match[pid]) {
                            visitor.accept(section.palette[pid], bottom + y);
                        }
                    }
                }
            }
        }
    }

    @Override
    public BlockState17 getBlockState(int x, int y, int z) {
        BlockState17 st = loadedBlockState(x, y, z);
        return st != null ? st : AIR;
    }

    @Override
    public BlockState17 getBlockState(BlockPos pos) {
        BlockState17 st = loadedBlockState(pos.getX(), pos.getY(), pos.getZ());
        return st != null ? st : AIR;
    }

    @Override
    public BlockState17 loadedBlockState(BlockPos pos) {
        return loadedBlockState(pos.getX(), pos.getY(), pos.getZ());
    }

    public BlockState17 loadedBlockState(int x, int y, int z) {
        int i = (x >> 4) - this.minChunkX;
        int j = (z >> 4) - this.minChunkZ;
        if (i < 0 || j < 0 || i >= this.side || j >= this.side) {
            return null;
        }
        BlockState17[][] rows = this.layers[i * this.side + j];
        if (rows == null) {
            return null;
        }
        int row = ((y >> 4) - this.minSection) << 4 | (y & 15);
        if (row < 0 || row >= rows.length) {
            return AIR;
        }
        return layer(i * this.side + j, row)[(z & 15) << 4 | (x & 15)];
    }

    @Override
    public int cellFlags(int x, int y, int z) {
        int i = (x >> 4) - this.minChunkX;
        int j = (z >> 4) - this.minChunkZ;
        if (i < 0 || j < 0 || i >= this.side || j >= this.side) {
            return CellFlags.UNLOADED;
        }
        byte[][] rows = this.flagLayers[i * this.side + j];
        if (rows == null) {
            return CellFlags.UNLOADED;
        }
        int row = ((y >> 4) - this.minSection) << 4 | (y & 15);
        if (row < 0 || row >= rows.length) {
            return CellFlags.AIR;
        }
        return flagLayer(i * this.side + j, rows, row)[(z & 15) << 4 | (x & 15)] & 0xFF;
    }

    @Override
    public int cellFlags(int x, int y, int z, int n, byte[] into, int at) {
        int i = (x >> 4) - this.minChunkX;
        int j = (z >> 4) - this.minChunkZ;
        byte[][] rows = i < 0 || j < 0 || i >= this.side || j >= this.side ? null : this.flagLayers[i * this.side + j];
        if (rows == null) {
            Arrays.fill(into, at, at + n, (byte) CellFlags.UNLOADED);
            return CellFlags.UNLOADED;
        }
        int cell = (z & 15) << 4 | (x & 15);
        int all = 0;
        int cIdx = i * this.side + j;
        for (int k = 0; k < n; k++) {
            int row = (((y + k) >> 4) - this.minSection) << 4 | ((y + k) & 15);
            int flags = row < 0 || row >= rows.length ? CellFlags.AIR : flagLayer(cIdx, rows, row)[cell] & 0xFF;
            into[at + k] = (byte) flags;
            all |= flags;
        }
        return all;
    }

    private byte[] flagLayer(int chunkIdx, byte[][] rows, int row) {
        byte[] layer = (byte[]) FLAG_LAYER.getAcquire(rows, row);
        if (layer == null) {
            layer = flags(layer(chunkIdx, row));
            FLAG_LAYER.setRelease(rows, row, layer);
        }
        return layer;
    }

    private static byte[] flags(BlockState17[] states) {
        if (states == AIR_LAYER) {
            return AIR_FLAGS;
        }
        byte[] out = new byte[256];
        for (int k = 0; k < 256; k++) {
            out[k] = (byte) CellFlags.of(states[k]);
        }
        return out;
    }

    private BlockState17[] layer(int chunkIdx, int row) {
        BlockState17[][] rows = this.layers[chunkIdx];
        BlockState17[] layer = (BlockState17[]) LAYER.getAcquire(rows, row);
        if (layer == null) {
            SectionCopy section = this.chunks[chunkIdx][row >> 4];
            layer = section == null ? AIR_LAYER : decode(section, row & 15);
            LAYER.setRelease(rows, row, layer);
        }
        return layer;
    }

    private static BlockState17[] decode(SectionCopy section, int y) {
        BlockState17[] out = new BlockState17[256];
        int yOff = y << 8;
        for (int k = 0; k < 256; k++) {
            out[k] = section.palette[section.indices[yOff | k]];
        }
        return out;
    }

    @Override
    public boolean airSection(int x, int y, int z) {
        SectionCopy[] sections = chunk(x, z);
        if (sections == null) {
            return true;
        }
        int index = SectionPos17.blockToSectionCoord(y) - this.minSection;
        return index < 0 || index >= sections.length || sections[index] == null;
    }

    @Override
    public TileEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public int getHeight() {
        return this.height;
    }

    @Override
    public int getMinBuildHeight() {
        return this.minBuildHeight;
    }

    @Override
    public WorldBorder17 border() {
        return this.border;
    }

    @Override
    public boolean ultraWarm() {
        return this.ultraWarm;
    }
}
