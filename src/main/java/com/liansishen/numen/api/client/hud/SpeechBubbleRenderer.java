package com.liansishen.numen.api.client.hud;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.EntityLivingBase;

import org.lwjgl.opengl.GL11;

import com.liansishen.numen.api.client.screen.UiTheme;
import com.liansishen.numen.api.client.ui.Anim;
import com.liansishen.numen.api.client.ui.SafeUi;
import com.liansishen.numen.api.compat.client.ClientMc;

/**
 * 1.7.10 头顶气泡渲染器（通过 {@code RenderWorldLastEvent} + GL11/Tessellator 实现，无需玩家渲染 Mixin）。
 */
public final class SpeechBubbleRenderer {

    private static final float SCALE = 0.025f;
    private static final int MAX_WIDTH = 130;
    private static final int MAX_LINES = 6;
    private static final int LINE_H = 10;
    private static final int PAD_X = 5;
    private static final int PAD_Y = 4;
    private static final int TAIL_H = 5;
    private static final double VIEW_RANGE_SQ = 48.0 * 48.0;
    private static final float FADE_MS = 150f;
    private static final float SIZE_RATE = 16f;
    private static final long STALE_NS = 250_000_000L;

    private static final class Shown {
        float w, h;
        float appear, leaving;
        float talking;
        SpeechBubbles.View last;
        long lastNanos;
    }

    private static final Map<UUID, Shown> SHOWN = new HashMap<>();

    private SpeechBubbleRenderer() {}

    public static void renderAll(float partialTicks) {
        Minecraft mc = ClientMc.mc();
        if (mc == null || mc.theWorld == null || mc.fontRenderer == null || mc.renderViewEntity == null) {
            return;
        }
        EntityLivingBase camera = mc.renderViewEntity;
        double camX = camera.lastTickPosX + (camera.posX - camera.lastTickPosX) * partialTicks;
        double camY = camera.lastTickPosY + (camera.posY - camera.lastTickPosY) * partialTicks;
        double camZ = camera.lastTickPosZ + (camera.posZ - camera.lastTickPosZ) * partialTicks;
        for (Object obj : ClientMc.onlinePlayers()) {
            if (obj instanceof AbstractClientPlayer body) {
                UUID uuid = body.getUniqueID();
                if (SpeechBubbles.view(uuid) == null && !SHOWN.containsKey(uuid)) {
                    continue;
                }
                SafeUi.run("speech-bubble", () -> renderOne(mc, body, camX, camY, camZ, partialTicks));
            }
        }
    }

    private static void renderOne(Minecraft mc, AbstractClientPlayer body, double camX, double camY, double camZ,
        float partialTicks) {
        UUID uuid = body.getUniqueID();
        SpeechBubbles.View view = SpeechBubbles.view(uuid);
        double dx = body.posX - camX;
        double dy = body.posY - camY;
        double dz = body.posZ - camZ;
        if (body.isInvisible() || (dx * dx + dy * dy + dz * dz) > VIEW_RANGE_SQ) {
            SHOWN.remove(uuid);
            return;
        }
        long nowNs = System.nanoTime();
        Shown st = SHOWN.get(uuid);
        if (st != null && nowNs - st.lastNanos > STALE_NS) {
            SHOWN.remove(uuid);
            st = null;
        }
        if (view == null && st == null) {
            return;
        }
        if (st == null) {
            st = new Shown();
            st.lastNanos = nowNs;
            SHOWN.put(uuid, st);
        }
        float dtMs = (nowNs - st.lastNanos) / 1.0e6f;
        st.lastNanos = nowNs;
        if (view != null) {
            st.last = view;
            st.leaving = 0f;
            st.appear = Math.min(1f, st.appear + dtMs / FADE_MS);
        } else {
            st.leaving = Math.min(1f, st.leaving + dtMs / FADE_MS);
            if (st.leaving >= 1f) {
                SHOWN.remove(uuid);
                return;
            }
        }
        double ex = body.lastTickPosX + (body.posX - body.lastTickPosX) * partialTicks - camX;
        double ey = body.lastTickPosY + (body.posY - body.lastTickPosY) * partialTicks - camY + body.height + 0.95;
        double ez = body.lastTickPosZ + (body.posZ - body.lastTickPosZ) * partialTicks - camZ;

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glPushMatrix();
        GL11.glTranslated(ex, ey, ez);
        GL11.glRotatef(-RenderManager.instance.playerViewY, 0.0f, 1.0f, 0.0f);
        GL11.glRotatef(RenderManager.instance.playerViewX, 1.0f, 0.0f, 0.0f);
        GL11.glScalef(-SCALE, -SCALE, SCALE);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GL11.glDepthMask(false);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240f, 240f);

        drawBubble(mc.fontRenderer, st, dtMs / 1000f);

        GL11.glPopMatrix();
        GL11.glPopAttrib();
    }

    private static void drawBubble(FontRenderer font, Shown st, float dt) {
        SpeechBubbles.View bubble = st.last;
        if (bubble == null) {
            return;
        }
        UiTheme th = UiTheme.current();
        List<String> lines = new ArrayList<>();
        if (bubble.hasText()) {
            lines.addAll(wrapToWidth(font, bubble.text(), MAX_WIDTH, MAX_LINES));
        }
        int statusFrom = lines.size();
        if (bubble.asking()) {
            lines.add(ClientMc.i18n("numen.bubble.asking"));
        } else if (bubble.hasStatus()) {
            lines.add(bubble.activity() != null
                ? ClientMc.i18n("numen.bubble.doing", bubble.activity())
                : ClientMc.i18n("numen.bubble.thinking") + thinkingDots());
        }
        if (lines.isEmpty()) {
            return;
        }
        int textW = 0;
        for (String line : lines) {
            textW = Math.max(textW, font.getStringWidth(line));
        }
        float targetW = textW + PAD_X * 2;
        float targetH = lines.size() * LINE_H + PAD_Y * 2;
        if (st.w == 0f) {
            st.w = targetW;
            st.h = targetH;
            st.talking = bubble.hasText() ? 1f : 0f;
        } else if (st.leaving == 0f) {
            st.w = Anim.approach(st.w, targetW, SIZE_RATE, dt);
            st.h = Anim.approach(st.h, targetH, SIZE_RATE, dt);
        }
        float base = st.appear * (1f - st.leaving);
        float alpha = base * (bubble.hasStatus() ? 1f : bubble.textOut());
        if (alpha < 0.05f) {
            return;
        }
        float x0 = -Math.round(st.w) / 2.0f;
        float x1 = Math.round(st.w) / 2.0f;
        float y0 = -Math.round(st.h);
        float y1 = 0f;

        if (st.leaving == 0f) {
            st.talking = Math.max(0f, Math.min(1f, st.talking + (bubble.hasText() ? dt : -dt) * 1000f / FADE_MS));
        }
        int fill = fade(UiTheme.mix(th.surface(), th.aiFill(), st.talking), alpha);
        int shadow = fade(th.border(), alpha);

        GL11.glDisable(GL11.GL_TEXTURE_2D);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        quad(t, x0, y1, x1, y1 + 1f, 0.0f, shadow);
        diamond(t, 0f, y1, 4f, TAIL_H, 0.0f, shadow);
        quad(t, x0, y0, x1, y1, -0.02f, fill);
        diamond(t, 0f, y1 - 1f, 4f, TAIL_H, -0.02f, fill);
        t.draw();
        GL11.glEnable(GL11.GL_TEXTURE_2D);

        GL11.glPushMatrix();
        GL11.glTranslatef(0f, 0f, -0.04f);
        float ty = y0 + PAD_Y + 1;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int color = i < statusFrom
                ? fade(th.text(), base * bubble.textIn() * bubble.textOut())
                : fade(bubble.asking() || bubble.activity() != null ? th.accent() : th.inMeta(), alpha);
            int tx = Math.round(-font.getStringWidth(line) / 2.0f);
            font.drawString(line, tx, Math.round(ty), color);
            ty += LINE_H;
        }
        GL11.glPopMatrix();
    }

    private static int fade(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) == 0 ? 255 : (argb >>> 24)) * Math.max(0.05f, Math.min(1f, alpha)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    private static String thinkingDots() {
        return switch ((int) (System.currentTimeMillis() / 400 % 3)) {
            case 0 -> "·";
            case 1 -> "· ·";
            default -> "· · ·";
        };
    }

    private static void quad(Tessellator t, float x0, float y0, float x1, float y1, float z, int argb) {
        t.setColorRGBA((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF);
        t.addVertex(x0, y0, z);
        t.addVertex(x0, y1, z);
        t.addVertex(x1, y1, z);
        t.addVertex(x1, y0, z);
    }

    private static void diamond(Tessellator t, float cx, float top, float halfW, float h, float z, int argb) {
        t.setColorRGBA((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF);
        t.addVertex(cx - halfW, top, z);
        t.addVertex(cx, top + h, z);
        t.addVertex(cx + halfW, top, z);
        t.addVertex(cx, top - 1f, z);
    }

    @SuppressWarnings("unchecked")
    private static List<String> wrapToWidth(FontRenderer font, String text, int maxW, int maxLines) {
        String normalized = text.replaceAll("\\s+", " ").trim();
        List<String> split = (List<String>) font.listFormattedStringToWidth(normalized, maxW);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(split.size(), maxLines); i++) {
            out.add(split.get(i).trim());
        }
        if (split.size() > maxLines && !out.isEmpty()) {
            String last = out.get(out.size() - 1);
            while (!last.isEmpty() && font.getStringWidth(last + "…") > maxW) {
                last = last.substring(0, last.length() - 1);
            }
            out.set(out.size() - 1, last + "…");
        }
        return out;
    }
}
