package com.liansishen.numen.api.client.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.FontRenderer;

import com.liansishen.numen.api.client.NumenKeys;
import com.liansishen.numen.api.client.agent.NumenRoster;
import com.liansishen.numen.api.client.data.ClientPrefs;
import com.liansishen.numen.api.client.ui.SafeUi;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.GuiGraphics;
import com.liansishen.numen.api.data.ModLanguageData.Keys;

/**
 * 准星下方快捷对话提示与闪现提醒（1.7.10）。
 */
public final class TalkHint {

    /** 亮黄色（Minecraft 经典提示色），带阴影在明暗背景下均清晰可读。 */
    private static final int HINT_COLOR = 0xFFFFFF55;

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
        SafeUi.run("talk-hint", () -> renderInner(g));
    }

    private static void renderInner(GuiGraphics g) {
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
                if (name == null || name.isBlank()) {
                    name = body.getCommandSenderName();
                }
                if (name != null && !name.isBlank()) {
                    String talkKey = NumenKeys.keyName(NumenKeys.TALK_COMPANION);
                    String voiceKey = NumenKeys.keyName(NumenKeys.QUICK_VOICE);
                    line = ClientMc.i18n(Keys.TALK_HINT, talkKey, name, voiceKey);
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
        g.drawString(font, line, x, y, HINT_COLOR, true);
    }
}
