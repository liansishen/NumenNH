package com.liansishen.numen.api.program;

/**
 * 服务端跑玩家程序的上限。
 */
public final class ProgramLimits {

    private ProgramLimits() {}

    public static final int PER_OWNER = 8;
    public static final int SERVER_WIDE = 64;
    public static final long TICK_NANOS_ALL = 10_000_000L;
    public static final long TICK_NANOS_PER_PROGRAM = 5_000_000L;
    public static final int CLIENT_ANSWER_TICKS = 30 * 20;
}
