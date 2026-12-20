package com.liansishen.numen.api.platform;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.Constants;

/**
 * 服务器生命周期钩子注册表：所有持有世界作用域状态的组件都在此处登记启停与存盘回调。
 */
public final class ServerLifecycle {

    private static final List<Runnable> ON_STOPPED = new CopyOnWriteArrayList<>();
    private static final List<Consumer<MinecraftServer>> ON_STARTING = new CopyOnWriteArrayList<>();
    private static final List<Consumer<MinecraftServer>> ON_STARTED = new CopyOnWriteArrayList<>();
    private static final List<Consumer<MinecraftServer>> AFTER_STARTED = new CopyOnWriteArrayList<>();
    private static final List<Consumer<MinecraftServer>> ON_RELOADED = new CopyOnWriteArrayList<>();
    private static final List<Consumer<MinecraftServer>> ON_SAVED = new CopyOnWriteArrayList<>();
    private static final List<Runnable> AFTER_STOPPED = new CopyOnWriteArrayList<>();
    private static volatile MinecraftServer running;

    private ServerLifecycle() {}

    public static MinecraftServer running() {
        return running;
    }

    public static void onStopped(Runnable drop) {
        ON_STOPPED.add(drop);
    }

    public static void onStarting(Consumer<MinecraftServer> start) {
        ON_STARTING.add(start);
    }

    public static void onStarted(Consumer<MinecraftServer> start) {
        ON_STARTED.add(start);
    }

    public static void afterStarted(Consumer<MinecraftServer> start) {
        AFTER_STARTED.add(start);
    }

    public static void onReloaded(Consumer<MinecraftServer> reload) {
        ON_RELOADED.add(reload);
    }

    public static void onSaved(Consumer<MinecraftServer> saved) {
        ON_SAVED.add(saved);
    }

    public static void afterStopped(Runnable drop) {
        AFTER_STOPPED.add(drop);
    }

    public static void fireStarting(MinecraftServer server) {
        for (Consumer<MinecraftServer> start : ON_STARTING) {
            start.accept(server);
        }
    }

    public static void fireSaved(MinecraftServer server) {
        for (Consumer<MinecraftServer> saved : ON_SAVED) {
            try {
                saved.accept(server);
            } catch (RuntimeException e) {
                Constants.LOG.error("[numen] one step failed after the world was saved; the rest go on", e);
            }
        }
    }

    public static void fireStarted(MinecraftServer server) {
        running = server;
        for (Consumer<MinecraftServer> start : ON_STARTED) {
            started(start, server);
        }
        for (Consumer<MinecraftServer> start : AFTER_STARTED) {
            started(start, server);
        }
    }

    private static void started(Consumer<MinecraftServer> start, MinecraftServer server) {
        try {
            start.accept(server);
        } catch (RuntimeException e) {
            Constants.LOG.error("[numen] one step failed while the server was starting; the rest go on", e);
        }
    }

    public static void fireReloaded() {
        MinecraftServer server = running;
        if (server == null) {
            return;
        }
        for (Consumer<MinecraftServer> reload : ON_RELOADED) {
            try {
                reload.accept(server);
            } catch (RuntimeException e) {
                Constants.LOG.error("[numen] one step failed during reload; the rest go on", e);
            }
        }
    }

    public static void fireStopped() {
        running = null;
        for (Runnable drop : ON_STOPPED) {
            try {
                drop.run();
            } catch (RuntimeException e) {
                Constants.LOG.warn("[numen] one cleanup step failed at shutdown; the rest go on", e);
            }
        }
        for (Runnable drop : AFTER_STOPPED) {
            try {
                drop.run();
            } catch (RuntimeException e) {
                Constants.LOG.warn("[numen] one cleanup step failed at shutdown; the rest go on", e);
            }
        }
    }
}
