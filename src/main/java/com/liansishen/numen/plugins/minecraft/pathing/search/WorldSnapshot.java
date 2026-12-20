package com.liansishen.numen.plugins.minecraft.pathing.search;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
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
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.NibbleArray;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import com.liansishen.numen.api.compat.BlockGetter17;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.SectionPos17;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.compat.WorldBorder17;
import com.liansishen.numen.plugins.minecraft.pathing.world.CellFlags;

/**
 * 1.7.10 线程安全只读世界快照（兼容 GTNH EndlessIDs 与纯原版 1.7.10）：
 * 主线程仅克隆底层原始字节数组（零三重循环、零 HashMap 调色板重建），
 * 方块状态解码与 {@link CellFlags} 计算延迟到后台工作线程按访问层执行。
 */
public final class WorldSnapshot implements SearchView {

    public static final int SEARCH_RADIUS = 9;
    public static final int MIN_SEARCH_RADIUS = 4;
    private static final int SECTION_COUNT = 16;
    private static final int CELLS_PER_SECTION = 4096;

    private static final BlockState17 AIR = BlockState17.AIR;
    private static final BlockState17[] AIR_LAYER = airLayer();
    private static final byte[] AIR_FLAGS = airFlags();
    private static final VarHandle LAYER = MethodHandles.arrayElementVarHandle(BlockState17[][].class);
    private static final VarHandle FLAG_LAYER = MethodHandles.arrayElementVarHandle(byte[][].class);

    // 软探测 GTNH EndlessIDs 的 SubChunkBlockHook，避免生产环境强依赖 devOnly 包，
    // 也避开 ExtendedBlockStorageMixin 对原版 getter 的 UnsupportedOperationException 拦截。
    private static final Class<?> EID_HOOK_CLASS;
    private static final MethodHandle EID_GET_B1;
    private static final MethodHandle EID_GET_B2_LOW;
    private static final MethodHandle EID_GET_B2_HIGH;
    private static final MethodHandle EID_GET_B3;
    private static final MethodHandle EID_GET_M1_LOW;

    static {
        Class<?> hook = null;
        MethodHandle b1 = null;
        MethodHandle b2Low = null;
        MethodHandle b2High = null;
        MethodHandle b3 = null;
        MethodHandle m1Low = null;
        try {
            hook = Class.forName("com.falsepattern.endlessids.mixin.helpers.SubChunkBlockHook");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodType bytesType = MethodType.methodType(byte[].class);
            MethodType nibbleType = MethodType.methodType(NibbleArray.class);
            b1 = lookup.findVirtual(hook, "eid$getB1", bytesType);
            b2Low = lookup.findVirtual(hook, "eid$getB2Low", nibbleType);
            b2High = lookup.findVirtual(hook, "eid$getB2High", nibbleType);
            b3 = lookup.findVirtual(hook, "eid$getB3", bytesType);
            m1Low = lookup.findVirtual(hook, "eid$getM1Low", nibbleType);
        } catch (Throwable ignored) {
            hook = null;
            b1 = null;
            b2Low = null;
            b2High = null;
            b3 = null;
            m1Low = null;
        }
        EID_HOOK_CLASS = hook;
        EID_GET_B1 = b1;
        EID_GET_B2_LOW = b2Low;
        EID_GET_B2_HIGH = b2High;
        EID_GET_B3 = b3;
        EID_GET_M1_LOW = m1Low;
    }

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

    /** 不可变区段拷贝，支持原始字节快拷贝与兼容兜底两种实现。 */
    private interface SectionCopy {
        BlockState17[] decode(int y);

        void forEachBlock(int yStart, int yEnd, int bottom, Predicate<BlockState17> wanted,
            ObjIntConsumer<BlockState17> visitor);
    }

    private static SectionCopy captureSection(ExtendedBlockStorage storage) {
        if (storage == null || storage.isEmpty()) {
            return null;
        }
        SectionCopy raw = RawSectionCopy.tryCopy(storage);
        return raw != null ? raw : FallbackSectionCopy.fromStorage(storage);
    }

    static int nibble(byte[] data, int idx) {
        int b = data[idx >> 1];
        return (idx & 1) == 0 ? (b & 15) : ((b >> 4) & 15);
    }

    private static byte[] cloneNibbleData(NibbleArray array) {
        return array != null && array.data != null ? array.data.clone() : null;
    }

    /** 按原始字节数组零循环拷贝，工作线程按需解码 16×16 水平层。 */
    private static final class RawSectionCopy implements SectionCopy {

        private static final int FILTER_CACHE_SIZE = 64;
        private static final int FILTER_CACHE_MASK = FILTER_CACHE_SIZE - 1;

        final byte[] b1;
        final byte[] b2Low;
        final byte[] b2High;
        final byte[] b3;
        final byte[] m1Low;

        private RawSectionCopy(byte[] b1, byte[] b2Low, byte[] b2High, byte[] b3, byte[] m1Low) {
            this.b1 = b1;
            this.b2Low = b2Low;
            this.b2High = b2High;
            this.b3 = b3;
            this.m1Low = m1Low;
        }

        static RawSectionCopy tryCopy(ExtendedBlockStorage storage) {
            try {
                byte[] b1;
                byte[] b2Low;
                byte[] b2High = null;
                byte[] b3 = null;
                byte[] m1Low;
                if (EID_HOOK_CLASS != null && EID_HOOK_CLASS.isInstance(storage)) {
                    byte[] srcB1 = (byte[]) EID_GET_B1.invoke(storage);
                    if (srcB1 == null) {
                        return null;
                    }
                    b1 = srcB1.clone();
                    b2Low = cloneNibbleData((NibbleArray) EID_GET_B2_LOW.invoke(storage));
                    if (b2Low != null) {
                        b2High = cloneNibbleData((NibbleArray) EID_GET_B2_HIGH.invoke(storage));
                        if (b2High != null) {
                            byte[] srcB3 = (byte[]) EID_GET_B3.invoke(storage);
                            b3 = srcB3 != null ? srcB3.clone() : null;
                        }
                    }
                    m1Low = cloneNibbleData((NibbleArray) EID_GET_M1_LOW.invoke(storage));
                } else {
                    byte[] srcLsb = storage.getBlockLSBArray();
                    if (srcLsb == null) {
                        return null;
                    }
                    b1 = srcLsb.clone();
                    b2Low = cloneNibbleData(storage.getBlockMSBArray());
                    m1Low = cloneNibbleData(storage.getMetadataArray());
                }
                return new RawSectionCopy(b1, b2Low, b2High, b3, m1Low);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private int readId(int idx) {
            int id = this.b1[idx] & 0xFF;
            if (this.b2Low != null) {
                id |= nibble(this.b2Low, idx) << 8;
                if (this.b2High != null) {
                    id |= nibble(this.b2High, idx) << 12;
                    if (this.b3 != null) {
                        id |= (this.b3[idx] & 0xFF) << 16;
                    }
                }
            }
            return id;
        }

        @Override
        public BlockState17[] decode(int y) {
            BlockState17[] out = new BlockState17[256];
            int yOff = y << 8;
            int lastKey = 0;
            BlockState17 lastState = AIR;
            boolean hasAny = false;
            for (int k = 0; k < 256; k++) {
                int idx = yOff | k;
                int id = readId(idx);
                if (id == 0) {
                    out[k] = AIR;
                    continue;
                }
                int meta = this.m1Low != null ? nibble(this.m1Low, idx) : 0;
                int key = (id << 4) | meta;
                BlockState17 state;
                if (key == lastKey) {
                    state = lastState;
                } else {
                    state = BlockState17.of(Block.getBlockById(id), meta);
                    lastKey = key;
                    lastState = state;
                }
                out[k] = state;
                if (state != AIR) {
                    hasAny = true;
                }
            }
            return hasAny ? out : AIR_LAYER;
        }

        @Override
        public void forEachBlock(int yStart, int yEnd, int bottom, Predicate<BlockState17> wanted,
            ObjIntConsumer<BlockState17> visitor) {
            int[] cacheKeys = new int[FILTER_CACHE_SIZE];
            BlockState17[] cacheStates = new BlockState17[FILTER_CACHE_SIZE];
            byte[] cacheMatch = new byte[FILTER_CACHE_SIZE];
            for (int y = yStart; y < yEnd; y++) {
                int yOff = y << 8;
                int worldY = bottom + y;
                for (int k = 0; k < 256; k++) {
                    int idx = yOff | k;
                    int id = readId(idx);
                    if (id == 0) {
                        continue;
                    }
                    int meta = this.m1Low != null ? nibble(this.m1Low, idx) : 0;
                    int key = (id << 4) | meta;
                    int slot = (key ^ (key >>> 6)) & FILTER_CACHE_MASK;
                    byte hit = cacheMatch[slot];
                    BlockState17 state;
                    boolean match;
                    if (hit != 0 && cacheKeys[slot] == key) {
                        state = cacheStates[slot];
                        match = hit > 0;
                    } else {
                        state = BlockState17.of(Block.getBlockById(id), meta);
                        match = state != AIR && wanted.test(state);
                        cacheKeys[slot] = key;
                        cacheStates[slot] = state;
                        cacheMatch[slot] = (byte) (match ? 1 : -1);
                    }
                    if (match) {
                        visitor.accept(state, worldY);
                    }
                }
            }
        }
    }

    /** 兜底实现：仅在未知第三方 Mod 魔改存储导致原始字节读取不可用时启用。 */
    private static final class FallbackSectionCopy implements SectionCopy {

        final BlockState17[] palette;
        final short[] indices;

        private FallbackSectionCopy(BlockState17[] palette, short[] indices) {
            this.palette = palette;
            this.indices = indices;
        }

        static FallbackSectionCopy fromStorage(ExtendedBlockStorage storage) {
            List<BlockState17> pal = new ArrayList<>(16);
            Map<BlockState17, Integer> map = new HashMap<>(32);
            pal.add(AIR);
            map.put(AIR, 0);
            short[] idx = new short[CELLS_PER_SECTION];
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
                        idx[yzOff | x] = (short) id.intValue();
                    }
                }
            }
            return anyNonAir ? new FallbackSectionCopy(pal.toArray(new BlockState17[0]), idx) : null;
        }

        @Override
        public BlockState17[] decode(int y) {
            BlockState17[] out = new BlockState17[256];
            int yOff = y << 8;
            for (int k = 0; k < 256; k++) {
                out[k] = this.palette[this.indices[yOff | k] & 0xFFFF];
            }
            return out;
        }

        @Override
        public void forEachBlock(int yStart, int yEnd, int bottom, Predicate<BlockState17> wanted,
            ObjIntConsumer<BlockState17> visitor) {
            boolean[] match = new boolean[this.palette.length];
            boolean any = false;
            for (int p = 0; p < this.palette.length; p++) {
                if (wanted.test(this.palette[p])) {
                    match[p] = true;
                    any = true;
                }
            }
            if (!any) {
                return;
            }
            for (int y = yStart; y < yEnd; y++) {
                int yOff = y << 8;
                int worldY = bottom + y;
                for (int k = 0; k < 256; k++) {
                    int pid = this.indices[yOff | k] & 0xFFFF;
                    if (match[pid]) {
                        visitor.accept(this.palette[pid], worldY);
                    }
                }
            }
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
                    copies[s] = captureSection(sections[s]);
                }
                int cIdx = i * this.side + j;
                this.chunks[cIdx] = copies;
                this.layers[cIdx] = new BlockState17[len * 16][];
                this.flagLayers[cIdx] = new byte[len * 16][];
            }
        }
    }

    /** 按起点到目标锚点的区块距离动态收缩快照半径，避免近距寻路无谓拷贝大范围区块。 */
    public static int radiusFor(BlockPos from, Goal goal) {
        if (from == null || goal == null) {
            return SEARCH_RADIUS;
        }
        Goal.Anchor anchor = goal.anchor(new Vec3d(from.getX() + 0.5, from.getY(), from.getZ() + 0.5));
        if (anchor == null) {
            return SEARCH_RADIUS;
        }
        int distChunks = Math.max(
            Math.abs((MathHelper.floor_double(anchor.x()) >> 4) - (from.getX() >> 4)),
            Math.abs((MathHelper.floor_double(anchor.z()) >> 4) - (from.getZ() >> 4)));
        return Math.max(MIN_SEARCH_RADIUS, Math.min(SEARCH_RADIUS, distChunks + 3));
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
                int bottom = (this.minSection + s) << 4;
                int yStart = Math.max(0, fromY - bottom);
                int yEnd = Math.min(16, toY - bottom);
                section.forEachBlock(yStart, yEnd, bottom, wanted, visitor);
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
            layer = section == null ? AIR_LAYER : section.decode(row & 15);
            LAYER.setRelease(rows, row, layer);
        }
        return layer;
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
