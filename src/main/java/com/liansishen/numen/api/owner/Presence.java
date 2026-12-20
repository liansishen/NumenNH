package com.liansishen.numen.api.owner;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.liansishen.numen.api.platform.ServerLifecycle;

/**
 * 哪些在线玩家的客户端报到齐了（协议版本握手三步：announce -> reported -> ready）。
 */
public final class Presence {

    public static final int PROTOCOL = 17;

    private static final Set<UUID> ANNOUNCED = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> REPORTED = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Set<String>> CLIENTS = new ConcurrentHashMap<>();

    static {
        ServerLifecycle.onStopped(() -> {
            ANNOUNCED.clear();
            REPORTED.clear();
            CLIENTS.clear();
        });
    }

    private Presence() {}

    public static boolean announce(UUID player) {
        return ANNOUNCED.add(player);
    }

    public static boolean reported(UUID player, int protocol) {
        boolean usable = protocol == PROTOCOL;
        CLIENTS.remove(player);
        if (usable) {
            REPORTED.add(player);
        } else {
            REPORTED.remove(player);
        }
        return usable;
    }

    public static boolean ready(UUID player, Set<String> provided) {
        if (!REPORTED.remove(player)) {
            return false;
        }
        CLIENTS.put(player, Set.copyOf(provided));
        return true;
    }

    public static boolean hasClient(UUID player) {
        return CLIENTS.containsKey(player);
    }

    public static boolean provides(UUID player, String namespace) {
        return CLIENTS.getOrDefault(player, Set.of()).contains(namespace);
    }

    public static void left(UUID player) {
        ANNOUNCED.remove(player);
        REPORTED.remove(player);
        CLIENTS.remove(player);
    }
}
