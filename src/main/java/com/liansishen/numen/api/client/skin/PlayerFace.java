package com.liansishen.numen.api.client.skin;

import com.liansishen.numen.api.client.ui.HeadMotion;
import com.liansishen.numen.api.client.ui.IDrawSurface;
import com.liansishen.numen.api.client.ui.mc.McDrawSurface;
import com.liansishen.numen.api.client.ui.part.Avatar;
import com.liansishen.numen.api.compat.client.PlayerFaceRenderer17;
import com.liansishen.numen.api.compat.client.PlayerSkin17;

/**
 * 玩家皮肤平面头像（1.7.10）。
 */
public final class PlayerFace {

    private PlayerFace() {}

    public static Avatar.Face of(PlayerSkin17 skin) {
        return new Avatar.Face() {

            @Override
            public void head(IDrawSurface s, String place, boolean busy, HeadMotion.Look look, long nowMs, float x,
                float y, float size, int tint) {
                flat(s, Math.round(x), Math.round(y), Math.round(size));
            }

            @Override
            public void flat(IDrawSurface s, int x, int y, int size) {
                PlayerFaceRenderer17.draw(McDrawSurface.unwrap(s), skin, x, y, size);
            }
        };
    }
}
