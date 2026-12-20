package com.liansishen.numen.api.client.hud;

import com.liansishen.numen.api.client.chat.QuickVoice;
import com.liansishen.numen.api.compat.client.GuiGraphics;

/**
 * 快捷语音胶囊 HUD 渲染（当前阶段语音禁用，{@link QuickVoice#view} 恒为 {@code null}）。
 */
public final class VoicePill {

    private VoicePill() {}

    public static void render(GuiGraphics g) {
        QuickVoice.View v = QuickVoice.view(System.currentTimeMillis());
        if (v == null) {
            return;
        }
    }
}
