package com.liansishen.numen.plugins.minecraft.pathing.util;

import java.util.Set;

/**
 * 原始 {@code long -> double} 映射接口，替代 {@code it.unimi.dsi.fastutil.longs.Long2DoubleMap}。
 */
public interface Long2DoubleMap {

    interface Entry {

        long getLongKey();

        double getDoubleValue();
    }

    double get(long k);

    default double getOrDefault(long k, double defaultValue) {
        return containsKey(k) ? get(k) : defaultValue;
    }

    double put(long k, double v);

    double remove(long k);

    boolean containsKey(long k);

    default double defaultReturnValue() {
        return 0.0D;
    }

    default void defaultReturnValue(double rv) {}

    int size();

    boolean isEmpty();

    void clear();

    Set<Entry> long2DoubleEntrySet();

    default LongSet keySet() {
        LongOpenHashSet keys = new LongOpenHashSet(Math.max(1, size()));
        for (Entry e : long2DoubleEntrySet()) {
            keys.add(e.getLongKey());
        }
        return keys;
    }
}
