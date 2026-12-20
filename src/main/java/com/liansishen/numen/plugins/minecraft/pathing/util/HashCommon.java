package com.liansishen.numen.plugins.minecraft.pathing.util;

/**
 * 极简 64/32 位哈希混合与容量计算工具，替代 {@code it.unimi.dsi.fastutil.HashCommon}。
 */
public final class HashCommon {

    private static final long LONG_PHI = 0x9E3779B97F4A7C15L;
    private static final int INT_PHI = 0x9E3779B9;

    private HashCommon() {}

    public static long mix(long x) {
        long h = x * LONG_PHI;
        h ^= h >>> 32;
        return h ^ (h >>> 16);
    }

    public static int mix(int x) {
        int h = x * INT_PHI;
        return h ^ (h >>> 16);
    }

    public static int nextPowerOfTwo(int x) {
        if (x <= 1) {
            return 1;
        }
        return 1 << (32 - Integer.numberOfLeadingZeros(x - 1));
    }

    public static int arraySize(int expected, float f) {
        long s = Math.max(2L, nextPowerOfTwo((int) Math.ceil(expected / f)));
        if (s > (1 << 30)) {
            throw new IllegalArgumentException("Too large (" + expected + " expected elements with load factor " + f + ")");
        }
        return (int) s;
    }

    public static int maxFill(int n, float f) {
        return Math.min((int) Math.ceil(n * f), n - 1);
    }
}
