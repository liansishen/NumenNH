package com.liansishen.numen.api.client.hud;

import com.liansishen.numen.api.client.ui.mc.NumenSpace;
import com.liansishen.numen.api.compat.client.ClientMc;

/**
 * 快捷输入与按住说话胶囊位置（1.7.10 适配版）：水平居中，底边位于快捷栏上方。
 */
public record WorldPlace(float cx, int bottom) {

    private static final int BOTTOM = 46;

    public static WorldPlace in(NumenSpace space) {
        return new WorldPlace(
            (float) space.virtual(ClientMc.scaledWidth() / 2.0),
            (int) Math.round(space.virtual(ClientMc.scaledHeight() - BOTTOM)));
    }
}
