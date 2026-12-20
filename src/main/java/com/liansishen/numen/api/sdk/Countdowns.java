package com.liansishen.numen.api.sdk;

public final class Countdowns {

    private static final int TICKS_PER_SECOND = 20;

    private Countdowns() {}

    public static int seconds(int ticks) {
        return Math.max(0, ticks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND;
    }
}
