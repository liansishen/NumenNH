package com.liansishen.numen.api.permission;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.owner.Replies;
import com.liansishen.numen.api.platform.ServerLifecycle;

public final class PermissionFeed {

    static final int EVERY_TICKS = 10;

    private static final Set<UUID> CHANGED = ConcurrentHashMap.newKeySet();

    static {
        ServerLifecycle.onStopped(CHANGED::clear);
    }

    private PermissionFeed() {}

    static void changed(UUID owner) {
        CHANGED.add(owner);
    }

    public static void tick(MinecraftServer server) {
        for (UUID owner : due(server.getTickCounter())) {
            Replies.permission(server, owner);
        }
    }

    static List<UUID> due(int tickCount) {
        if (CHANGED.isEmpty() || tickCount % EVERY_TICKS != 0) {
            return List.of();
        }
        List<UUID> owners = new ArrayList<>(CHANGED);
        owners.forEach(CHANGED::remove);
        return owners;
    }
}
