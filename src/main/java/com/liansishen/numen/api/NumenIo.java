package com.liansishen.numen.api;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.api.store.Io;
import com.liansishen.numen.api.store.Lanes;

/**
 * 服务端存储异步写车道（Java 21 虚拟线程）与停机排空入口。
 */
public final class NumenIo {

    public static final long DRAIN_SECONDS = 10;

    private static final Executor EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();
    private static final Lanes LANES = new Lanes(EXECUTOR, e -> Constants.LOG.warn("[numen-io] {}", e.getMessage()));

    static {
        ServerLifecycle.onStopped(NumenIo::drain);
    }

    private NumenIo() {}

    public static Lanes lanes() {
        return LANES;
    }

    public static Executor executor() {
        return EXECUTOR;
    }

    public static Io inline(String tag) {
        return Io.direct(e -> Constants.LOG.warn("[{}] {}", tag, e.getMessage()));
    }

    private static void drain() {
        try {
            if (!LANES.drain(DRAIN_SECONDS, TimeUnit.SECONDS)) {
                Constants.LOG.warn(
                    "[numen-io] the write lanes did not drain within {} seconds; the last few writes may not have landed",
                    DRAIN_SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Constants.LOG.warn(
                "[numen-io] waiting for writes at shutdown was interrupted; the last few writes may not have landed");
        }
    }
}
