package com.liansishen.numen.plugins.minecraft.debug.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.liansishen.numen.plugins.minecraft.debug.PathDebugPayload;

/**
 * 客户端寻路调试快照仓。
 */
public final class PathDebugState {

    private static final long STALE_MILLIS = 3000L;

    private record Snapshot(PathDebugPayload data, long receivedMillis) {}

    private static final Map<UUID, Snapshot> LATEST = new ConcurrentHashMap<>();

    private PathDebugState() {}

    public static void accept(PathDebugPayload payload) {
        if (payload != null && payload.companionId() != null) {
            LATEST.put(payload.companionId(), new Snapshot(payload, System.currentTimeMillis()));
        }
    }

    public static List<PathDebugPayload> live() {
        long now = System.currentTimeMillis();
        LATEST.values().removeIf(s -> now - s.receivedMillis > STALE_MILLIS);
        List<PathDebugPayload> out = new ArrayList<>(LATEST.size());
        for (Snapshot s : LATEST.values()) {
            out.add(s.data());
        }
        return out;
    }

    public static void clear() {
        LATEST.clear();
    }

    public static void install() {
        PathDebugPayload.onClient = PathDebugState::accept;
    }
}
