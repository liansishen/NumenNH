package com.liansishen.numen.plugins.minecraft.scan;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.SectionPos17;
import com.liansishen.numen.api.compat.ServerMainThread;
import com.liansishen.numen.plugins.minecraft.pathing.util.Long2ObjectOpenHashMap;

/**
 * 1.7.10 {@link BlockSearch} 倒排目标索引（零 fastutil 依赖，使用 {@link ExtendedBlockStorage#getBlockByExtId}）。
 */
final class TargetIndex {

    private static final int SATURATION = 256;
    private static final short[] SATURATED = { -1 };

    private static volatile boolean anyActive;
    private static final Map<Integer, LevelIndex> INDEXES = new HashMap<>();

    private TargetIndex() {}

    private static final class LevelIndex {

        final IdentityHashMap<Block, Integer> refs = new IdentityHashMap<>();
        final IdentityHashMap<Block, Long> since = new IdentityHashMap<>();
        final Long2ObjectOpenHashMap<SectionEntry> sections = new Long2ObjectOpenHashMap<>();
        long stamp;

        boolean fresh(SectionEntry e, Collection<Block> targets) {
            for (Block b : targets) {
                Long s = this.since.get(b);
                if (!this.refs.containsKey(b) || s == null || s > e.builtAt) {
                    return false;
                }
            }
            return true;
        }
    }

    static final class SectionEntry {

        final long builtAt;
        final IdentityHashMap<Block, short[]> hits = new IdentityHashMap<>();

        SectionEntry(long builtAt) {
            this.builtAt = builtAt;
        }

        void add(Block b, short packed) {
            short[] arr = this.hits.get(b);
            if (arr == SATURATED) {
                return;
            }
            if (arr == null) {
                this.hits.put(b, new short[] { packed });
                return;
            }
            for (short s : arr) {
                if (s == packed) {
                    return;
                }
            }
            if (arr.length + 1 > SATURATION) {
                this.hits.put(b, SATURATED);
                return;
            }
            short[] grown = new short[arr.length + 1];
            System.arraycopy(arr, 0, grown, 0, arr.length);
            grown[arr.length] = packed;
            this.hits.put(b, grown);
        }

        void remove(Block b, short packed) {
            short[] arr = this.hits.get(b);
            if (arr == null || arr == SATURATED) {
                return;
            }
            for (int i = 0; i < arr.length; i++) {
                if (arr[i] == packed) {
                    if (arr.length == 1) {
                        this.hits.remove(b);
                    } else {
                        short[] shrunk = new short[arr.length - 1];
                        System.arraycopy(arr, 0, shrunk, 0, i);
                        System.arraycopy(arr, i + 1, shrunk, i, arr.length - 1 - i);
                        this.hits.put(b, shrunk);
                    }
                    return;
                }
            }
        }

        boolean saturatedAny(Collection<Block> targets) {
            for (Block b : targets) {
                if (this.hits.get(b) == SATURATED) {
                    return true;
                }
            }
            return false;
        }
    }

    static void register(int dimension, Collection<Block> blocks) {
        LevelIndex idx = INDEXES.computeIfAbsent(dimension, k -> new LevelIndex());
        for (Block b : blocks) {
            Integer prev = idx.refs.get(b);
            int next = prev == null ? 1 : prev + 1;
            idx.refs.put(b, next);
            if (prev == null || prev == 0) {
                idx.since.put(b, ++idx.stamp);
            }
        }
        anyActive = !INDEXES.isEmpty();
    }

    static void unregister(int dimension, Collection<Block> blocks) {
        LevelIndex idx = INDEXES.get(dimension);
        if (idx == null) {
            return;
        }
        for (Block b : blocks) {
            Integer prev = idx.refs.get(b);
            if (prev == null || prev <= 1) {
                idx.refs.remove(b);
                idx.since.remove(b);
            } else {
                idx.refs.put(b, prev - 1);
            }
        }
        if (idx.refs.isEmpty()) {
            INDEXES.remove(dimension);
        }
        anyActive = !INDEXES.isEmpty();
    }

    static void onBlockChange(WorldServer level, BlockPos pos, BlockState17 oldState, BlockState17 newState) {
        if (!anyActive || level == null || !ServerMainThread.isSameThread(level.func_73046_m())) {
            return;
        }
        LevelIndex idx = INDEXES.get(level.provider.dimensionId);
        if (idx == null) {
            return;
        }
        Block ob = oldState.getBlock();
        Block nb = newState.getBlock();
        boolean oldT = idx.refs.containsKey(ob);
        boolean newT = idx.refs.containsKey(nb);
        if ((!oldT && !newT) || ob == nb) {
            return;
        }
        long key = SectionPos17.asLong(
            SectionPos17.blockToSectionCoord(pos.x()),
            SectionPos17.blockToSectionCoord(pos.y()),
            SectionPos17.blockToSectionCoord(pos.z()));
        SectionEntry e = idx.sections.get(key);
        if (e == null) {
            return;
        }
        short packed = pack(pos);
        if (oldT) {
            e.remove(ob, packed);
        }
        if (newT) {
            e.add(nb, packed);
        }
    }

    static SectionEntry cached(int dimension, ExtendedBlockStorage section, long key, Collection<Block> targets) {
        LevelIndex idx = INDEXES.get(dimension);
        if (idx == null) {
            return null;
        }
        SectionEntry e = idx.sections.get(key);
        if (e != null && idx.fresh(e, targets)) {
            return e;
        }
        if (section == null || section.isEmpty()) {
            e = new SectionEntry(idx.stamp);
            idx.sections.put(key, e);
            return e;
        }
        return null;
    }

    static SectionEntry build(int dimension, ExtendedBlockStorage section, long key) {
        LevelIndex idx = INDEXES.get(dimension);
        SectionEntry e = new SectionEntry(idx.stamp);
        idx.sections.put(key, e);
        if (section == null || section.isEmpty()) {
            return e;
        }
        Set<Block> targets = idx.refs.keySet();
        IdentityHashMap<Block, List<Short>> collecting = new IdentityHashMap<>();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    Block b = section.getBlockByExtId(x, y, z);
                    if (b == null || b == Blocks.air || !targets.contains(b)) {
                        continue;
                    }
                    short[] existing = e.hits.get(b);
                    if (existing == SATURATED) {
                        continue;
                    }
                    List<Short> list = collecting.get(b);
                    if (list == null) {
                        list = new ArrayList<>();
                        collecting.put(b, list);
                    }
                    if (list.size() >= SATURATION) {
                        e.hits.put(b, SATURATED);
                        collecting.remove(b);
                    } else {
                        list.add((short) ((y << 8) | (z << 4) | x));
                    }
                }
            }
        }
        for (Map.Entry<Block, List<Short>> en : collecting.entrySet()) {
            List<Short> list = en.getValue();
            short[] arr = new short[list.size()];
            for (int i = 0; i < arr.length; i++) {
                arr[i] = list.get(i);
            }
            e.hits.put(en.getKey(), arr);
        }
        return e;
    }

    static void collect(SectionEntry e, ExtendedBlockStorage section, int cx, int sy, int cz,
        Set<Block> targets, BlockPos center, int radius, double radiusSq, List<BlockScanner.Hit> out) {
        if (e.hits.isEmpty() || section == null || section.isEmpty()) {
            return;
        }
        int baseX = SectionPos17.sectionToBlockCoord(cx);
        int baseY = SectionPos17.sectionToBlockCoord(sy);
        int baseZ = SectionPos17.sectionToBlockCoord(cz);
        for (Block b : targets) {
            short[] arr = e.hits.get(b);
            if (arr == null) {
                continue;
            }
            if (arr == SATURATED) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            Block at = section.getBlockByExtId(x, y, z);
                            if (at == b) {
                                offer(at, section.getExtBlockMetadata(x, y, z), b,
                                    baseX + x, baseY + y, baseZ + z, center, radius, radiusSq, out);
                            }
                        }
                    }
                }
                continue;
            }
            for (short p : arr) {
                int x = p & 15;
                int y = (p >> 8) & 15;
                int z = (p >> 4) & 15;
                Block at = section.getBlockByExtId(x, y, z);
                offer(at, section.getExtBlockMetadata(x, y, z), b,
                    baseX + x, baseY + y, baseZ + z, center, radius, radiusSq, out);
            }
        }
    }

    private static void offer(Block at, int meta, Block wanted, int x, int y, int z,
        BlockPos center, int radius, double radiusSq, List<BlockScanner.Hit> out) {
        if (at != wanted) {
            return;
        }
        int dx = x - center.x();
        int dy = y - center.y();
        int dz = z - center.z();
        if (dx < -radius || dx > radius || dy < -radius || dy > radius || dz < -radius || dz > radius) {
            return;
        }
        double distSq = (double) dx * dx + (double) dy * dy + (double) dz * dz;
        if (distSq > radiusSq) {
            return;
        }
        out.add(new BlockScanner.Hit(new BlockPos(x, y, z), BlockState17.of(at, meta), Math.sqrt(distSq)));
    }

    static void sweep(MinecraftServer server) {
        for (Map.Entry<Integer, LevelIndex> le : INDEXES.entrySet()) {
            LevelIndex idx = le.getValue();
            WorldServer level = server.worldServerForDimension(le.getKey());
            if (level == null) {
                idx.sections.clear();
                continue;
            }
            List<Long> dropKeys = new ArrayList<>();
            idx.sections.forEach((key, entry) -> {
                int cx = SectionPos17.x(key);
                int cz = SectionPos17.z(key);
                if (BlockScanner.loadedChunk(level, cx, cz) == null) {
                    dropKeys.add(key);
                } else if (!entry.hits.isEmpty()) {
                    entry.hits.keySet().removeIf(b -> !idx.refs.containsKey(b));
                }
            });
            for (long k : dropKeys) {
                idx.sections.remove(k);
            }
        }
    }

    static boolean isEmpty() {
        return INDEXES.isEmpty();
    }

    static void dropAll() {
        INDEXES.clear();
        anyActive = false;
    }

    private static short pack(BlockPos pos) {
        return (short) (((pos.y() & 15) << 8) | ((pos.z() & 15) << 4) | (pos.x() & 15));
    }
}
