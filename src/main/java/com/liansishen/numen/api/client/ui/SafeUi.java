package com.liansishen.numen.api.client.ui;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

import com.liansishen.numen.api.Constants;

/**
 * 用户面的崩溃护栏：渲染/点击/tick 里的任何异常都不带走游戏，按区域限频记录日志。
 */
public final class SafeUi {

    private static final long LOG_INTERVAL_MS = 5000;
    private static final Map<String, Long> LAST_LOG = new HashMap<>();

    private SafeUi() {}

    public static boolean run(String zone, Runnable body) {
        try {
            body.run();
            return true;
        } catch (Throwable t) {
            note(zone, t);
            return false;
        }
    }

    public static boolean click(String zone, BooleanSupplier body) {
        try {
            return body.getAsBoolean();
        } catch (Throwable t) {
            note(zone, t);
            return false;
        }
    }

    private static void note(String zone, Throwable t) {
        long now = System.currentTimeMillis();
        Long last = LAST_LOG.get(zone);
        if (last == null || now - last > LOG_INTERVAL_MS) {
            LAST_LOG.put(zone, now);
            Constants.LOG.error("[numen-ui] {} crashed — swallowed to keep the game alive", zone, t);
        }
    }
}
