package com.dwinovo.numen.api.client.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.FontRenderer;

import com.dwinovo.numen.api.client.agent.NumenRoster;
import com.dwinovo.numen.api.client.data.ClientPrefs;
import com.dwinovo.numen.api.client.screen.UiTheme;
import com.dwinovo.numen.api.compat.client.ClientMc;
import com.dwinovo.numen.api.compat.client.GuiGraphics;
import com.dwinovo.numen.api.data.ModLanguageData.Keys;

/**
 * 准星下方快捷对话提示与闪现提醒（1.7.10）。
 */
public final class TalkHint {

    private static String flashText;
    private static long flashUntilMs;

    private TalkHint() {}

    public static void flash(String text, long durationMs) {
        if (text == null || text.isBlank()) {
            return;
        }
        flashText = text;
        flashUntilMs = System.currentTimeMillis() + Math.max(500L, durationMs);
    }

    public static void render(GuiGraphics g) {
        Minecraft mc = ClientMc.mc();
        if (mc == null || mc.gameSettings == null || mc.gameSettings.hideGUI || mc.currentScreen != null) {
            return;
        }
        long now = System.currentTimeMillis();
        String line = null;
        if (flashText != null) {
            if (now < flashUntilMs) {
                line = flashText;
            } else {
                flashText = null;
            }
        }
        if (line == null && ClientPrefs.talkHint()) {
            AbstractClientPlayer body = ClientMc.crosshairCompanion();
            if (body != null) {
                String name = NumenRoster.instance().name(body.getUniqueID());
                if (name != null && !name.isBlank()) {
                    line = ClientMc.i18n(Keys.TALK_HINT, "Y", name, "V");
                }
            }
        }
        if (line == null || line.isEmpty()) {
            return;
        }
        FontRenderer font = mc.fontRenderer;
        if (font == null) {
            return;
        }
        int sw = ClientMc.scaledWidth();
        int sh = ClientMc.scaledHeight();
        int x = (sw - font.getStringWidth(line)) / 2;
        int y = sh / 2 + 16;
        g.drawString(font, line, x, y, UiTheme.current().text(), true);
    }
}
