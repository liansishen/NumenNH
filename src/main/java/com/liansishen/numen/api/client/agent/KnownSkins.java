package com.liansishen.numen.api.client.agent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.client.entity.AbstractClientPlayer;

import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.PlayerSkin17;

/**
 * 同伴皮肤查找与缓存（1.7.10）。
 */
public final class KnownSkins {

    private static final Map<UUID, PlayerSkin17> LAST = new ConcurrentHashMap<>();

    private KnownSkins() {}

    public static PlayerSkin17 of(UUID uuid) {
        if (uuid == null) {
            return PlayerSkin17.STEVE;
        }
        AbstractClientPlayer player = ClientMc.findClientPlayer(uuid);
        if (player != null && player.getLocationSkin() != null) {
            PlayerSkin17 skin = new PlayerSkin17(player.getLocationSkin());
            LAST.put(uuid, skin);
            return skin;
        }
        PlayerSkin17 cached = LAST.get(uuid);
        return cached != null ? cached : PlayerSkin17.STEVE;
    }

    public static void clear() {
        LAST.clear();
    }
}
