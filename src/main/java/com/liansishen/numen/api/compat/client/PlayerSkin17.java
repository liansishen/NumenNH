package com.liansishen.numen.api.compat.client;

import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.util.ResourceLocation;

/**
 * 1.7.10 皮肤位置封装（替代 1.21 {@code PlayerSkin}）。
 */
public record PlayerSkin17(ResourceLocation texture) {

    public static final PlayerSkin17 STEVE = new PlayerSkin17(AbstractClientPlayer.locationStevePng);

    public PlayerSkin17 {
        if (texture == null) {
            texture = AbstractClientPlayer.locationStevePng;
        }
    }
}
