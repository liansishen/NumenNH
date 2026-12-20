package com.liansishen.numen.api.client.screen;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.client.ui.TextClip;
import com.liansishen.numen.api.client.ui.mc.UiAlpha;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.compat.client.GuiGraphics;

/**
 * 1.7.10 平面文本与矩形边框绘制助手（无投影、直接应用 ARGB 颜色与 {@link UiAlpha} 透明度系数）。
 */
public final class Nb {

    private Nb() {}

    public static IChatComponent colored(String s, int color) {
        return McText.literal(s == null ? "" : s);
    }

    public static void text(GuiGraphics g, FontRenderer font, String s, int x, int y, int color) {
        if (font == null || s == null || s.isEmpty()) {
            return;
        }
        int a = (color >>> 24) == 0 ? 0xFF000000 : (color & 0xFF000000);
        int argb = UiAlpha.apply(a | (color & 0xFFFFFF));
        if (!UiAlpha.textVisible(argb)) {
            return;
        }
        g.drawString(font, s, x, y, argb, false);
    }

    public static void text(GuiGraphics g, FontRenderer font, IChatComponent c, int x, int y, int color) {
        if (c == null) {
            return;
        }
        text(g, font, c.getUnformattedText(), x, y, color);
    }

    public static String clip(FontRenderer font, String s, int maxW) {
        if (font == null) {
            return s == null ? "" : s;
        }
        return TextClip.fit(font::getStringWidth, s, maxW);
    }

    public static void border(GuiGraphics g, int x, int y, int w, int h, int t, int color) {
        g.fill(x, y, x + w, y + t, color);
        g.fill(x, y + h - t, x + w, y + h, color);
        g.fill(x, y, x + t, y + h, color);
        g.fill(x + w - t, y, x + w, y + h, color);
    }
}
