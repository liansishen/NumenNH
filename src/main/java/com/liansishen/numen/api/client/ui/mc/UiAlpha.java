package com.liansishen.numen.api.client.ui.mc;

/**
 * 一整块东西一起淡入淡出。
 */
public final class UiAlpha {

    private static float current = 1f;

    private UiAlpha() {}

    public static float push(float factor) {
        float before = current;
        current = before * Math.max(0f, Math.min(1f, factor));
        return before;
    }

    public static void pop(float before) {
        current = before;
    }

    public static float get() {
        return current;
    }

    public static boolean textVisible(int argb) {
        return (argb >>> 24) >= 4;
    }

    public static int apply(int argb) {
        if (current >= 0.999f) {
            return argb;
        }
        int a = Math.round((argb >>> 24) * current);
        return (argb & 0xFFFFFF) | (a << 24);
    }
}
