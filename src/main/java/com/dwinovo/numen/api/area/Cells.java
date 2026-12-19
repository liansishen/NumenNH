package com.dwinovo.numen.api.area;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.dwinovo.numen.api.compat.BlockPos;
import com.dwinovo.numen.api.compat.BlockState17;
import com.dwinovo.numen.api.compat.McRegistries;

import cpw.mods.fml.common.registry.GameData;

/**
 * 一堆不可变三维格子集合（不带维度），按 16×16×16 小节存位图，可选附带 {@link Seen} 方块状态快照。
 */
public final class Cells {

    public record Seen(BlockState17 state, long tick) {

        public boolean holds(BlockState17 now) {
            return now != null && now.block() == this.state.block();
        }
    }

    public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {}

    @FunctionalInterface
    public interface Visitor {

        void visit(int x, int y, int z, Seen seen);
    }

    public static final Cells EMPTY = new Cells(new HashMap<>());

    private static final int LONGS = 64;
    private static final int CELLS = 4096;
    private static final int LANES = 256;

    private static final class Section {

        final long[] bits;
        final Seen[] palette;
        final short[] seen;
        final int count;

        Section(long[] bits, Seen[] palette, short[] seen, int count) {
            this.bits = bits;
            this.palette = palette;
            this.seen = seen;
            this.count = count;
        }

        boolean has(int i) {
            return (this.bits[i >>> 6] >>> (i & 63) & 1L) != 0;
        }

        Seen seenAt(int i) {
            if (this.seen == null) {
                return null;
            }
            int n = this.seen[i];
            return n == 0 ? null : this.palette[n - 1];
        }

        int lane(int lane) {
            return (int) (this.bits[lane >>> 2] >>> ((lane & 3) << 4)) & 0xFFFF;
        }
    }

    private final Map<Long, Section> sections;
    private final long[] keys;
    private final long size;

    private Cells(Map<Long, Section> sections) {
        this.sections = sections;
        this.keys = new long[sections.size()];
        int idx = 0;
        long n = 0;
        for (Map.Entry<Long, Section> e : sections.entrySet()) {
            this.keys[idx++] = e.getKey();
            n += e.getValue().count;
        }
        Arrays.sort(this.keys);
        this.size = n;
    }

    public static Cells box(BlockPos a, BlockPos b) {
        int x0 = Math.min(a.x(), b.x());
        int x1 = Math.max(a.x(), b.x());
        Builder out = new Builder();
        for (int y = Math.min(a.y(), b.y()); y <= Math.max(a.y(), b.y()); y++) {
            for (int z = Math.min(a.z(), b.z()); z <= Math.max(a.z(), b.z()); z++) {
                out.row(y, z, x0, x1);
            }
        }
        return out.build();
    }

    public static Cells point(BlockPos pos) {
        Builder out = new Builder();
        out.add(pos.x(), pos.y(), pos.z(), null);
        return out.build();
    }

    public static Cells sphere(BlockPos center, int radius) {
        if (radius < 0) {
            throw new IllegalArgumentException("a sphere's radius is 0 or more, got " + radius);
        }
        Builder out = new Builder();
        long r2 = (long) radius * radius;
        for (int dy = -radius; dy <= radius; dy++) {
            for (int dz = -radius; dz <= radius; dz++) {
                long rest = r2 - (long) dy * dy - (long) dz * dz;
                if (rest < 0) {
                    continue;
                }
                int w = (int) Math.floor(Math.sqrt((double) rest));
                out.row(center.y() + dy, center.z() + dz, center.x() - w, center.x() + w);
            }
        }
        return out.build();
    }

    public static Cells of(Iterable<BlockPos> cells) {
        Builder out = new Builder();
        for (BlockPos p : cells) {
            out.add(p.x(), p.y(), p.z(), null);
        }
        return out.build();
    }

    public static Cells seen(Map<BlockPos, BlockState17> blocks, long tick) {
        Builder out = new Builder();
        Map<BlockState17, Seen> shared = new HashMap<>();
        blocks.forEach((p, state) -> out.add(
            p.x(),
            p.y(),
            p.z(),
            shared.computeIfAbsent(state, s -> new Seen(s, tick))));
        return out.build();
    }

    public boolean contains(BlockPos pos) {
        return contains(pos.x(), pos.y(), pos.z());
    }

    public boolean contains(int x, int y, int z) {
        Section s = this.sections.get(key(x, y, z));
        return s != null && s.has(index(x, y, z));
    }

    public Seen seenAt(BlockPos pos) {
        Section s = this.sections.get(key(pos.x(), pos.y(), pos.z()));
        int i = index(pos.x(), pos.y(), pos.z());
        return s == null || !s.has(i) ? null : s.seenAt(i);
    }

    public long size() {
        return this.size;
    }

    public boolean isEmpty() {
        return this.size == 0;
    }

    public Box bounds() {
        if (isEmpty()) {
            return null;
        }
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (long key : this.keys) {
            Section s = this.sections.get(key);
            int ox = sectionX(key) << 4;
            int oy = sectionY(key) << 4;
            int oz = sectionZ(key) << 4;
            for (int lane = 0; lane < LANES; lane++) {
                int row = s.lane(lane);
                if (row == 0) {
                    continue;
                }
                int y = oy + (lane >>> 4);
                int z = oz + (lane & 15);
                minX = Math.min(minX, ox + Integer.numberOfTrailingZeros(row));
                maxX = Math.max(maxX, ox + 31 - Integer.numberOfLeadingZeros(row));
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
            }
        }
        return new Box(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public void forEach(Visitor visitor) {
        for (long key : this.keys) {
            visitSection(key, this.sections.get(key), visitor);
        }
    }

    public BlockPos nearest(BlockPos from) {
        return nearest(from.x(), from.y(), from.z());
    }

    public BlockPos nearest(double px, double py, double pz) {
        if (isEmpty()) {
            return null;
        }
        double[] bound = new double[this.keys.length];
        Integer[] order = new Integer[this.keys.length];
        for (int k = 0; k < this.keys.length; k++) {
            order[k] = k;
            bound[k] = boxDistSqr(this.keys[k], px, py, pz);
        }
        Arrays.sort(order, (a, b) -> Double.compare(bound[a], bound[b]));
        double[] best = { Double.MAX_VALUE };
        int[] found = new int[3];
        for (int k : order) {
            if (bound[k] > best[0]) {
                break;
            }
            visitSection(this.keys[k], this.sections.get(this.keys[k]), (x, y, z, seen) -> {
                double dx = x - px;
                double dy = y - py;
                double dz = z - pz;
                double d = dx * dx + dy * dy + dz * dz;
                if (d < best[0]) {
                    best[0] = d;
                    found[0] = x;
                    found[1] = y;
                    found[2] = z;
                }
            });
        }
        return new BlockPos(found[0], found[1], found[2]);
    }

    public List<BlockPos> nearest(BlockPos from, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("ask for 1 or more cells, got " + limit);
        }
        if (isEmpty()) {
            return List.of();
        }
        double px = from.x();
        double py = from.y();
        double pz = from.z();
        double[] bound = new double[this.keys.length];
        Integer[] order = new Integer[this.keys.length];
        for (int k = 0; k < this.keys.length; k++) {
            order[k] = k;
            bound[k] = boxDistSqr(this.keys[k], px, py, pz);
        }
        Arrays.sort(order, (a, b) -> Double.compare(bound[a], bound[b]));
        PriorityQueue<long[]> kept = new PriorityQueue<>(
            limit,
            (a, b) -> a[0] != b[0] ? Long.compare(b[0], a[0]) : Long.compare(b[2], a[2]));
        long[] seq = { 0 };
        for (int k : order) {
            if (kept.size() == limit && bound[k] > kept.peek()[0]) {
                break;
            }
            visitSection(this.keys[k], this.sections.get(this.keys[k]), (x, y, z, seen) -> {
                long dx = x - from.x();
                long dy = y - from.y();
                long dz = z - from.z();
                long d = dx * dx + dy * dy + dz * dz;
                long packed = new BlockPos(x, y, z).asLong();
                if (kept.size() < limit) {
                    kept.add(new long[] { d, packed, seq[0]++ });
                } else if (d < kept.peek()[0]) {
                    kept.poll();
                    kept.add(new long[] { d, packed, seq[0]++ });
                }
            });
        }
        List<long[]> sorted = new ArrayList<>(kept);
        sorted.sort((a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[2], b[2]));
        List<BlockPos> out = new ArrayList<>(sorted.size());
        for (long[] e : sorted) {
            out.add(BlockPos.of(e[1]));
        }
        return out;
    }

    public BlockPos center() {
        if (isEmpty()) {
            return null;
        }
        double[] sum = new double[3];
        forEach((x, y, z, seen) -> {
            sum[0] += x;
            sum[1] += y;
            sum[2] += z;
        });
        return nearest(sum[0] / this.size, sum[1] / this.size, sum[2] / this.size);
    }

    public Cells union(Cells other) {
        Map<Long, Section> out = new HashMap<>(this.sections);
        for (Map.Entry<Long, Section> e : other.sections.entrySet()) {
            Section a = this.sections.get(e.getKey());
            Section b = e.getValue();
            out.put(e.getKey(), a == null ? b : merge(or(a.bits, b.bits), a, b));
        }
        return new Cells(out);
    }

    public Cells minus(Cells other) {
        Map<Long, Section> out = new HashMap<>();
        for (Map.Entry<Long, Section> e : this.sections.entrySet()) {
            Section a = e.getValue();
            Section b = other.sections.get(e.getKey());
            put(out, e.getKey(), b == null ? a : merge(andNot(a.bits, b.bits), a, null));
        }
        return new Cells(out);
    }

    public Cells intersect(Cells other) {
        Map<Long, Section> out = new HashMap<>();
        for (Map.Entry<Long, Section> e : this.sections.entrySet()) {
            Section b = other.sections.get(e.getKey());
            if (b != null) {
                Section a = e.getValue();
                put(out, e.getKey(), merge(and(a.bits, b.bits), a, b));
            }
        }
        return new Cells(out);
    }

    public Cells filter(Predicate<BlockState17> test) {
        Map<Long, Section> out = new HashMap<>();
        for (Map.Entry<Long, Section> e : this.sections.entrySet()) {
            Section a = e.getValue();
            if (a.seen == null) {
                continue;
            }
            boolean[] keep = new boolean[a.palette.length];
            for (int n = 0; n < keep.length; n++) {
                keep[n] = test.test(a.palette[n].state());
            }
            long[] bits = new long[LONGS];
            for (int i = 0; i < CELLS; i++) {
                int n = a.seen[i];
                if (n != 0 && keep[n - 1] && a.has(i)) {
                    bits[i >>> 6] |= 1L << (i & 63);
                }
            }
            put(out, e.getKey(), merge(bits, a, null));
        }
        return new Cells(out);
    }

    public Cells translate(int dx, int dy, int dz) {
        if ((dx == 0 && dy == 0 && dz == 0) || isEmpty()) {
            return this;
        }
        Map<Long, long[]> bits = new HashMap<>(this.sections.size());
        for (Map.Entry<Long, Section> e : this.sections.entrySet()) {
            bits.put(e.getKey(), e.getValue().bits);
        }
        Map<Long, long[]> moved = shifted(bits, dx, dy, dz);
        Map<Long, Section> out = new HashMap<>();
        for (Map.Entry<Long, long[]> e : moved.entrySet()) {
            put(out, e.getKey(), merge(e.getValue(), null, null));
        }
        return new Cells(out);
    }

    public Cells grow(int n) {
        if (n < 0) {
            throw new IllegalArgumentException("grow by 0 or more cells, got " + n);
        }
        if (n == 0 || isEmpty()) {
            return this;
        }
        Map<Long, long[]> bits = new HashMap<>(this.sections.size());
        for (Map.Entry<Long, Section> e : this.sections.entrySet()) {
            bits.put(e.getKey(), e.getValue().bits);
        }
        for (int axis = 0; axis < 3; axis++) {
            int reach = 0;
            while (reach < n) {
                int step = Math.min(reach + 1, n - reach);
                Map<Long, long[]> next = copy(bits);
                orInto(next, shifted(bits, axis == 0 ? step : 0, axis == 1 ? step : 0, axis == 2 ? step : 0));
                orInto(next, shifted(bits, axis == 0 ? -step : 0, axis == 1 ? -step : 0, axis == 2 ? -step : 0));
                bits = next;
                reach += step;
            }
        }
        Map<Long, Section> out = new HashMap<>();
        for (Map.Entry<Long, long[]> e : bits.entrySet()) {
            put(out, e.getKey(), merge(e.getValue(), this.sections.get(e.getKey()), null));
        }
        return new Cells(out);
    }

    public NBTTagCompound save() {
        NBTTagList list = new NBTTagList();
        for (long key : this.keys) {
            Section s = this.sections.get(key);
            NBTTagCompound t = new NBTTagCompound();
            t.setLong("pos", key);
            t.setByteArray("bits", longsToBytes(s.bits));
            if (s.seen != null) {
                NBTTagList palette = new NBTTagList();
                for (Seen seen : s.palette) {
                    NBTTagCompound p = new NBTTagCompound();
                    p.setString("id", McRegistries.blockId(seen.state().block()));
                    p.setByte("meta", (byte) seen.state().meta());
                    p.setLong("tick", seen.tick());
                    palette.appendTag(p);
                }
                t.setTag("palette", palette);
                int[] seenIdx = new int[s.count];
                int j = 0;
                for (int i = 0; i < CELLS; i++) {
                    if (s.has(i)) {
                        seenIdx[j++] = s.seen[i];
                    }
                }
                t.setIntArray("seen", seenIdx);
            }
            list.appendTag(t);
        }
        NBTTagCompound out = new NBTTagCompound();
        out.setTag("sections", list);
        return out;
    }

    public static Cells load(NBTTagCompound tag) {
        Map<Long, Section> out = new HashMap<>();
        NBTTagList list = tag.getTagList("sections", 10);
        for (int k = 0; k < list.tagCount(); k++) {
            NBTTagCompound t = list.getCompoundTagAt(k);
            byte[] rawBits = t.getByteArray("bits");
            if (rawBits.length != LONGS * 8) {
                throw new IllegalArgumentException("a section holds " + (LONGS * 8) + " bytes, this one " + rawBits.length);
            }
            long[] bits = bytesToLongs(rawBits);
            Seen[] palette = null;
            short[] seen = null;
            int count = count(bits);
            if (t.hasKey("palette", 9)) {
                NBTTagList p = t.getTagList("palette", 10);
                palette = new Seen[p.tagCount()];
                for (int n = 0; n < palette.length; n++) {
                    NBTTagCompound e = p.getCompoundTagAt(n);
                    Block block = GameData.getBlockRegistry().getObject(e.getString("id"));
                    if (block == null) {
                        block = Blocks.air;
                    }
                    palette[n] = new Seen(BlockState17.of(block, e.getByte("meta") & 15), e.getLong("tick"));
                }
                int[] seenIdx = t.getIntArray("seen");
                if (seenIdx.length != count) {
                    throw new IllegalArgumentException(
                        "a section has " + count + " cells but " + seenIdx.length + " palette entries");
                }
                seen = new short[CELLS];
                int j = 0;
                for (int i = 0; i < CELLS; i++) {
                    if ((bits[i >>> 6] >>> (i & 63) & 1L) != 0) {
                        int n = seenIdx[j++];
                        if (n < 0 || n > palette.length) {
                            throw new IllegalArgumentException("palette index " + n + " out of " + palette.length);
                        }
                        seen[i] = (short) n;
                    }
                }
            }
            if (count > 0) {
                out.put(t.getLong("pos"), new Section(bits, palette, seen, count));
            }
        }
        return new Cells(out);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Cells other) || other.size != this.size || !Arrays.equals(other.keys, this.keys)) {
            return false;
        }
        for (long key : this.keys) {
            Section a = this.sections.get(key);
            Section b = other.sections.get(key);
            if (!Arrays.equals(a.bits, b.bits)) {
                return false;
            }
            if (a.seen == null && b.seen == null) {
                continue;
            }
            for (int i = 0; i < CELLS; i++) {
                if (a.has(i) && !Objects.equals(a.seenAt(i), b.seenAt(i))) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(this.size) * 31 + Arrays.hashCode(this.keys);
    }

    @Override
    public String toString() {
        return this.size + " cells";
    }

    private static long sectionKey(int sx, int sy, int sz) {
        long r = 0L;
        r |= ((long) sx & 0x3FFFFFL) << 42;
        r |= ((long) sz & 0x3FFFFFL) << 20;
        r |= (long) sy & 0xFFFFFL;
        return r;
    }

    private static int sectionX(long key) {
        return (int) (key >> 42);
    }

    private static int sectionY(long key) {
        return (int) (key << 44 >> 44);
    }

    private static int sectionZ(long key) {
        return (int) (key << 22 >> 42);
    }

    private static long key(int x, int y, int z) {
        return sectionKey(x >> 4, y >> 4, z >> 4);
    }

    private static int index(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | (x & 15);
    }

    private static int count(long[] bits) {
        int n = 0;
        for (long w : bits) {
            n += Long.bitCount(w);
        }
        return n;
    }

    private static byte[] longsToBytes(long[] bits) {
        byte[] out = new byte[bits.length * 8];
        for (int i = 0; i < bits.length; i++) {
            long v = bits[i];
            int o = i * 8;
            out[o] = (byte) (v >>> 56);
            out[o + 1] = (byte) (v >>> 48);
            out[o + 2] = (byte) (v >>> 40);
            out[o + 3] = (byte) (v >>> 32);
            out[o + 4] = (byte) (v >>> 24);
            out[o + 5] = (byte) (v >>> 16);
            out[o + 6] = (byte) (v >>> 8);
            out[o + 7] = (byte) v;
        }
        return out;
    }

    private static long[] bytesToLongs(byte[] raw) {
        long[] out = new long[raw.length / 8];
        for (int i = 0; i < out.length; i++) {
            int o = i * 8;
            out[i] = ((long) raw[o] << 56) | ((raw[o + 1] & 0xFFL) << 48) | ((raw[o + 2] & 0xFFL) << 40)
                | ((raw[o + 3] & 0xFFL) << 32) | ((raw[o + 4] & 0xFFL) << 24) | ((raw[o + 5] & 0xFFL) << 16)
                | ((raw[o + 6] & 0xFFL) << 8) | (raw[o + 7] & 0xFFL);
        }
        return out;
    }

    private static void visitSection(long key, Section s, Visitor visitor) {
        int ox = sectionX(key) << 4;
        int oy = sectionY(key) << 4;
        int oz = sectionZ(key) << 4;
        for (int w = 0; w < LONGS; w++) {
            long word = s.bits[w];
            while (word != 0) {
                int i = (w << 6) | Long.numberOfTrailingZeros(word);
                visitor.visit(ox + (i & 15), oy + (i >>> 8), oz + (i >>> 4 & 15), s.seenAt(i));
                word &= word - 1;
            }
        }
    }

    private static double boxDistSqr(long key, double px, double py, double pz) {
        double dx = gap(sectionX(key) << 4, px);
        double dy = gap(sectionY(key) << 4, py);
        double dz = gap(sectionZ(key) << 4, pz);
        return dx * dx + dy * dy + dz * dz;
    }

    private static double gap(int lo, double p) {
        return Math.max(0, Math.max(lo - p, p - (lo + 15)));
    }

    private static Section merge(long[] bits, Section a, Section b) {
        int count = count(bits);
        if (count == 0) {
            return null;
        }
        boolean aSeen = a != null && a.seen != null;
        boolean bSeen = b != null && b.seen != null;
        if (a != null && (b == null || !bSeen) && Arrays.equals(bits, a.bits)) {
            return a;
        }
        if (!aSeen && !bSeen) {
            return new Section(bits, null, null, count);
        }
        List<Seen> palette = new ArrayList<>();
        Map<Seen, Integer> slot = new HashMap<>();
        short[] seen = new short[CELLS];
        for (int w = 0; w < LONGS; w++) {
            long word = bits[w];
            while (word != 0) {
                int i = (w << 6) | Long.numberOfTrailingZeros(word);
                Seen x = aSeen ? a.seenAt(i) : null;
                Seen y = bSeen ? b.seenAt(i) : null;
                Seen keep = x == null ? y : y == null || y.tick() <= x.tick() ? x : y;
                if (keep != null) {
                    seen[i] = (short) (int) slot.computeIfAbsent(keep, k -> {
                        palette.add(k);
                        return palette.size();
                    });
                }
                word &= word - 1;
            }
        }
        return palette.isEmpty() ? new Section(bits, null, null, count)
            : new Section(bits, palette.toArray(Seen[]::new), seen, count);
    }

    private static void put(Map<Long, Section> out, long key, Section s) {
        if (s != null) {
            out.put(key, s);
        }
    }

    private static long[] or(long[] a, long[] b) {
        long[] out = new long[LONGS];
        for (int w = 0; w < LONGS; w++) {
            out[w] = a[w] | b[w];
        }
        return out;
    }

    private static long[] and(long[] a, long[] b) {
        long[] out = new long[LONGS];
        for (int w = 0; w < LONGS; w++) {
            out[w] = a[w] & b[w];
        }
        return out;
    }

    private static long[] andNot(long[] a, long[] b) {
        long[] out = new long[LONGS];
        for (int w = 0; w < LONGS; w++) {
            out[w] = a[w] & ~b[w];
        }
        return out;
    }

    private static Map<Long, long[]> copy(Map<Long, long[]> bits) {
        Map<Long, long[]> out = new HashMap<>(bits.size());
        for (Map.Entry<Long, long[]> e : bits.entrySet()) {
            out.put(e.getKey(), e.getValue().clone());
        }
        return out;
    }

    private static void orInto(Map<Long, long[]> into, Map<Long, long[]> from) {
        for (Map.Entry<Long, long[]> e : from.entrySet()) {
            long[] dst = into.computeIfAbsent(e.getKey(), k -> new long[LONGS]);
            long[] src = e.getValue();
            for (int w = 0; w < LONGS; w++) {
                dst[w] |= src[w];
            }
        }
    }

    private static void orLane(Map<Long, long[]> into, long key, int lane, int row) {
        into.computeIfAbsent(key, k -> new long[LONGS])[lane >>> 2] |= (long) row << ((lane & 3) << 4);
    }

    private static Map<Long, long[]> shifted(Map<Long, long[]> bits, int dx, int dy, int dz) {
        Map<Long, long[]> out = new HashMap<>();
        int qx = Math.floorDiv(dx, 16);
        int rx = Math.floorMod(dx, 16);
        for (Map.Entry<Long, long[]> e : bits.entrySet()) {
            long key = e.getKey();
            long[] src = e.getValue();
            int sx = sectionX(key);
            int sy = sectionY(key);
            int sz = sectionZ(key);
            for (int lane = 0; lane < LANES; lane++) {
                int row = (int) (src[lane >>> 2] >>> ((lane & 3) << 4)) & 0xFFFF;
                if (row == 0) {
                    continue;
                }
                int gy = (lane >>> 4) + dy;
                int gz = (lane & 15) + dz;
                int ty = sy + Math.floorDiv(gy, 16);
                int tz = sz + Math.floorDiv(gz, 16);
                int toLane = Math.floorMod(gy, 16) << 4 | Math.floorMod(gz, 16);
                int stay = (row << rx) & 0xFFFF;
                if (stay != 0) {
                    orLane(out, sectionKey(sx + qx, ty, tz), toLane, stay);
                }
                int over = rx == 0 ? 0 : row >>> (16 - rx);
                if (over != 0) {
                    orLane(out, sectionKey(sx + qx + 1, ty, tz), toLane, over);
                }
            }
        }
        return out;
    }

    private static final class Builder {

        private final Map<Long, long[]> bits = new HashMap<>();
        private final Map<Long, Seen[]> seen = new HashMap<>();

        void add(int x, int y, int z, Seen s) {
            long key = key(x, y, z);
            int i = index(x, y, z);
            this.bits.computeIfAbsent(key, k -> new long[LONGS])[i >>> 6] |= 1L << (i & 63);
            if (s != null) {
                this.seen.computeIfAbsent(key, k -> new Seen[CELLS])[i] = s;
            }
        }

        void row(int y, int z, int x0, int x1) {
            int lane = (y & 15) << 4 | (z & 15);
            for (int sx = x0 >> 4; sx <= x1 >> 4; sx++) {
                int lo = Math.max(x0, sx << 4) & 15;
                int hi = Math.min(x1, (sx << 4) + 15) & 15;
                orLane(this.bits, sectionKey(sx, y >> 4, z >> 4), lane, ((1 << (hi - lo + 1)) - 1) << lo);
            }
        }

        Cells build() {
            Map<Long, Section> out = new HashMap<>(this.bits.size());
            for (Map.Entry<Long, long[]> e : this.bits.entrySet()) {
                long[] b = e.getValue();
                Seen[] cells = this.seen.get(e.getKey());
                Section s = new Section(b, null, null, count(b));
                if (cells != null) {
                    List<Seen> palette = new ArrayList<>();
                    Map<Seen, Integer> slot = new HashMap<>();
                    short[] idx = new short[CELLS];
                    for (int i = 0; i < CELLS; i++) {
                        if (cells[i] != null) {
                            idx[i] = (short) (int) slot.computeIfAbsent(cells[i], k -> {
                                palette.add(k);
                                return palette.size();
                            });
                        }
                    }
                    s = new Section(b, palette.toArray(Seen[]::new), idx, s.count);
                }
                out.put(e.getKey(), s);
            }
            return new Cells(out);
        }
    }
}
