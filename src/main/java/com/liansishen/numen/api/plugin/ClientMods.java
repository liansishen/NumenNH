package com.liansishen.numen.api.plugin;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import com.liansishen.numen.api.owner.Presence;
import com.liansishen.numen.api.platform.Services;

public final class ClientMods {

    private static final Map<String, String> TARGETS = Collections.synchronizedMap(new LinkedHashMap<>());
    private static volatile Function<UUID, UUID> ownerOf = companion -> null;

    private ClientMods() {}

    public static void declare(String namespace, String targetMod) {
        TARGETS.put(namespace, targetMod);
    }

    public static boolean isClientMod(String namespace) {
        return TARGETS.containsKey(namespace);
    }

    public static String target(String namespace) {
        return TARGETS.get(namespace);
    }

    public static void bindOwners(Function<UUID, UUID> companionToOwner) {
        ownerOf = companionToOwner != null ? companionToOwner : companion -> null;
    }

    public static Set<String> provided() {
        Set<String> out = new LinkedHashSet<>();
        synchronized (TARGETS) {
            TARGETS.keySet().forEach(namespace -> {
                if (present(namespace)) {
                    out.add(namespace);
                }
            });
        }
        return out;
    }

    public static boolean present(String namespace) {
        String target = TARGETS.get(namespace);
        return target == null || Services.platform().modName(target) != null;
    }

    public static boolean offeredToOwner(UUID owner, String namespace) {
        return !isClientMod(namespace) || Presence.provides(owner, namespace);
    }

    public static boolean offered(UUID companion, String namespace) {
        if (!isClientMod(namespace) || companion == null) {
            return true;
        }
        UUID owner = ownerOf.apply(companion);
        return owner != null && offeredToOwner(owner, namespace);
    }
}
