package com.liansishen.numen.api.task;

/**
 * 主人给她定的一条定时：一句话加一个间隔。
 */
public record Schedule(String id, String words, long every, long due) {

    public static final int MAX = 8;
    public static final long MIN_EVERY_TICKS = 1000L;
    public static final long DAY_TICKS = 24000L;
    public static final long MAX_EVERY_TICKS = 100 * DAY_TICKS;
    public static final int MAX_TEXT = 500;
}
