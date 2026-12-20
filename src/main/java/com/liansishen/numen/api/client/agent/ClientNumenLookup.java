package com.liansishen.numen.api.client.agent;

import java.util.UUID;

import net.minecraft.client.entity.AbstractClientPlayer;

import com.liansishen.numen.api.compat.client.ClientMc;

/**
 * 按 UUID 解析客户端已加载的同伴实体（1.7.10）。
 */
public final class ClientNumenLookup {

    private ClientNumenLookup() {}

    public static AbstractClientPlayer resolve(UUID uuid) {
        return ClientMc.findClientPlayer(uuid);
    }
}
