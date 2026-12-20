package com.liansishen.numen.api.compat;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.Constants;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * 1.7.10 {@code MinecraftServer} 缺少 {@code server.execute(Runnable)}，通过服务端 tick 队列统一调度主线程任务。
 */
public final class ServerMainThread {

    private static final ConcurrentLinkedQueue<Runnable> QUEUE = new ConcurrentLinkedQueue<>();
    private static final AtomicReference<Thread> SERVER_THREAD = new AtomicReference<>();

    public static void execute(MinecraftServer server, Runnable task) {
        if (task == null) {
            return;
        }
        if (isSameThread(server)) {
            task.run();
        } else {
            enqueue(task);
        }
    }

    public static void enqueue(Runnable task) {
        if (task != null) {
            QUEUE.add(task);
        }
    }

    public static boolean isSameThread(MinecraftServer server) {
        Thread current = Thread.currentThread();
        Thread recorded = SERVER_THREAD.get();
        if (recorded != null) {
            return current == recorded;
        }
        return server != null && "Server thread".equals(current.getName());
    }

    public static void drain() {
        Runnable task;
        while ((task = QUEUE.poll()) != null) {
            try {
                task.run();
            } catch (RuntimeException e) {
                Constants.LOG.error("[numen] task scheduled on server main thread threw; continuing", e);
            }
        }
    }

    public static void clear() {
        QUEUE.clear();
        SERVER_THREAD.set(null);
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START || event.phase == TickEvent.Phase.END) {
            SERVER_THREAD.set(Thread.currentThread());
            drain();
        }
    }
}
