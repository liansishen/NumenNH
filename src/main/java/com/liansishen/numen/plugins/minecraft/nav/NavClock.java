package com.liansishen.numen.plugins.minecraft.nav;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.plugins.minecraft.pathing.search.SearchClock;

/**
 * 同伴寻路使用的时钟（随服务器实例生命周期管理，不落盘）。
 */
public final class NavClock {

    private static final Map<MinecraftServer, SearchClock> CLOCKS = new WeakHashMap<>();

    private NavClock() {}

    static synchronized SearchClock of(MinecraftServer server) {
        return server == null ? SearchClock.WALL : CLOCKS.getOrDefault(server, SearchClock.WALL);
    }

    public static synchronized void use(MinecraftServer server, SearchClock clock) {
        if (server != null) {
            CLOCKS.put(server, clock == null ? SearchClock.WALL : clock);
        }
    }
}
