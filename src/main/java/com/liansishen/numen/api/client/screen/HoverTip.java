package com.liansishen.numen.api.client.screen;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.client.ui.IDrawSurface;
import com.liansishen.numen.api.client.ui.NumenStyle;
import com.liansishen.numen.api.client.ui.NumenTheme;
import com.liansishen.numen.api.compat.client.GuiGraphics;

/**
 * 悬停提示框（1.7.10 适配版）：自动折行并限制在屏幕范围内。
 */
public final class HoverTip {

    private static final int MAX_W = 170;
    private static final int PAD_X = 7;
    private static final int PAD_TOP = 4;
    private static final int PAD_BOTTOM = 5;
    private static final int LINE_H = 10;
    private static final int DX = 8;
    private static final int DY = 10;

    private HoverTip() {}

    @SuppressWarnings("unchecked")
    public static void draw(GuiGraphics g, IDrawSurface s, NumenTheme.Colors c, FontRenderer font,
        List<IChatComponent> lines, int mouseX, int mouseY, int screenW, int screenH) {
        if (font == null || lines == null || lines.isEmpty()) {
            return;
        }
        List<String> rows = new ArrayList<>();
        int titleRows = 0;
        for (int i = 0; i < lines.size(); i++) {
            IChatComponent line = lines.get(i);
            String raw = line == null ? "" : line.getUnformattedText();
            List<String> split = (List<String>) font.listFormattedStringToWidth(raw, MAX_W);
            if (i == 0) {
                titleRows = split.size();
            }
            rows.addAll(split);
        }
        if (rows.isEmpty()) {
            return;
        }
        int textW = 0;
        for (String row : rows) {
            textW = Math.max(textW, font.getStringWidth(row));
        }
        int w = textW + PAD_X * 2;
        int h = PAD_TOP + rows.size() * LINE_H + PAD_BOTTOM - 2;
        int x = Math.max(4, Math.min(mouseX + DX, screenW - w - 4));
        int y = mouseY + DY;
        if (y + h > screenH - 4) {
            y = Math.max(4, mouseY - h - 6);
        }
        NumenStyle.box(s, x, y, w, h, c.panelBg(), c.divider());
        for (int i = 0; i < rows.size(); i++) {
            g.drawString(font, rows.get(i), x + PAD_X, y + PAD_TOP + i * LINE_H,
                i < titleRows ? c.textPrimary() : c.textSecondary(), false);
        }
    }
}
