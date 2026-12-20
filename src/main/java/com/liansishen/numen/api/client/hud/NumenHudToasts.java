package com.liansishen.numen.api.client.hud;

import net.minecraft.client.Minecraft;

import com.liansishen.numen.api.client.ui.NumenTheme;
import com.liansishen.numen.api.client.ui.NumenToasts;
import com.liansishen.numen.api.client.ui.mc.McDrawSurface;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.GuiGraphics;

/**
 * 游戏内 HUD Toast 宿主（1.7.10，无 Mixin）。
 */
public final class NumenHudToasts {

    private static final String NUMEN_SCREEN_CLASS = "com.liansishen.numen.api.client.screen.NumenScreen";
    private static final NumenToasts TOASTS = new NumenToasts(() -> 1.0);

    private NumenHudToasts() {}

    public static void push(NumenToasts.Severity severity, String message) {
        TOASTS.push(severity, message);
    }

    public static void render(GuiGraphics g) {
        if (TOASTS.isIdle()) {
            return;
        }
        Minecraft mc = ClientMc.mc();
        if (mc == null || mc.gameSettings == null || mc.gameSettings.hideGUI) {
            return;
        }
        if (mc.currentScreen != null && NUMEN_SCREEN_CLASS.equals(mc.currentScreen.getClass().getName())) {
            return;
        }
        TOASTS.render(
            new McDrawSurface(g, mc.fontRenderer),
            ClientMc.scaledWidth(),
            0,
            NumenTheme.DARK.colors(),
            System.currentTimeMillis());
    }
}
