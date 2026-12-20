package com.liansishen.numen.api.client.hud;

import net.minecraft.client.Minecraft;

import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.GuiGraphics;

/**
 * Numen 客户端 HUD 总入口。
 */
public final class NumenHud {

    private NumenHud() {}

    public static void render(GuiGraphics g) {
        TalkHint.render(g);
        Minecraft mc = ClientMc.mc();
        if (mc != null && mc.gameSettings != null && !mc.gameSettings.hideGUI) {
            VoicePill.render(g);
        }
        NumenHudToasts.render(g);
    }
}
