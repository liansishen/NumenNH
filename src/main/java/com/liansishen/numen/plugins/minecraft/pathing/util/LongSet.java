package com.liansishen.numen.plugins.minecraft.pathing.util;

import java.util.function.LongConsumer;

/**
 * 原始 {@code long} 集合接口，替代 {@code it.unimi.dsi.fastutil.longs.LongSet}。
 */
public interface LongSet {

    static LongSet of(long element) {
        return LongSets.singleton(element);
    }

    boolean contains(long k);

    boolean add(long k);

    boolean remove(long k);

    int size();

    boolean isEmpty();

    void clear();

    long[] toLongArray();

    void forEach(LongConsumer action);

    default boolean addAll(LongSet other) {
        boolean[] changed = { false };
        other.forEach(k -> {
            if (add(k)) {
                changed[0] = true;
            }
        });
        return changed[0];
    }

    default boolean retainAll(LongSet other) {
        long[] snapshot = toLongArray();
        boolean changed = false;
        for (long k : snapshot) {
            if (!other.contains(k) && remove(k)) {
                changed = true;
            }
        }
        return changed;
    }

    default LongIterator iterator() {
        long[] snapshot = toLongArray();
        return new LongIterator() {
            private int idx;

            @Override
            public boolean hasNext() {
                return this.idx < snapshot.length;
            }

            @Override
            public long nextLong() {
                return snapshot[this.idx++];
            }
        };
    }

    interface LongIterator {

        boolean hasNext();

        long nextLong();
    }
}
