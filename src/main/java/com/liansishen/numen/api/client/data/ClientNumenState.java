package com.liansishen.numen.api.client.data;

import com.liansishen.numen.api.agent.request.BodySnapshot;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Client-side cache of a companion's backpack, fed by {@code NumenStatePayload}
 * and read by the Items tab. Other players' inventories aren't synced to clients,
 * so this only holds what an explicit request fetched. Client main thread only.
 */
public final class ClientNumenState {

    private static final Map<UUID, BodySnapshot> CACHE = new HashMap<>();

    private ClientNumenState() {}

    public static void update(UUID uuid, BodySnapshot snapshot) {
        CACHE.put(uuid, snapshot);
    }

    public static Optional<BodySnapshot> get(UUID uuid) {
        return Optional.ofNullable(CACHE.get(uuid));
    }

    /** 此刻独占着她身体的本能;没有、或还没收到过她的状态是 null。 */
    public static com.liansishen.numen.api.task.BodyHold hold(UUID uuid) {
        BodySnapshot snapshot = CACHE.get(uuid);
        return snapshot == null ? null : snapshot.hold();
    }

    /** 这件事已经独占着她的身体多久(毫秒):按这一侧世界的游戏时间离它开始过了几刻算。 */
    public static long heldMs(com.liansishen.numen.api.task.BodyHold held) {
        var mc = com.liansishen.numen.api.compat.client.ClientMc.mc();
        var level = mc == null ? null : mc.theWorld;
        return level == null ? 0L : Math.max(0L, level.getTotalWorldTime() - held.since()) * 50L;
    }

    public static void clear() {
        CACHE.clear();
    }
}
