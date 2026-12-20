package com.liansishen.numen.api.client.ui.mc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;

import com.liansishen.numen.api.client.ui.svg.PixelGrid;
import com.liansishen.numen.api.client.ui.svg.RoundRectRaster;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.GuiGraphics;

import org.lwjgl.opengl.GL11;

/**
 * 1.7.10 离屏画布层：优先使用 {@link Framebuffer} 实现圆角裁切与整块透明淡入淡出，
 * 在不支持 FBO 的环境中自动退化为 {@link Scissors} 矩形裁切直接绘制。
 */
public final class Layer {

    private Framebuffer target;
    private final Quads quads = new Quads();
    private final PixelGrid grid = new PixelGrid();
    private final int[] radii = new int[4];
    private boolean open;
    private boolean fallbackScissor;

    public void begin(GuiGraphics g) {
        Minecraft mc = ClientMc.mc();
        if (mc == null || mc.displayWidth <= 0 || mc.displayHeight <= 0) {
            return;
        }
        if (!OpenGlHelper.isFramebufferEnabled()) {
            fallbackScissor = true;
            open = false;
            return;
        }
        fallbackScissor = false;
        Framebuffer main = mc.getFramebuffer();
        if (main == null || main.framebufferWidth <= 0 || main.framebufferHeight <= 0) {
            return;
        }
        g.flush();
        if (target == null) {
            target = new Framebuffer(main.framebufferWidth, main.framebufferHeight, true);
        } else if (target.framebufferWidth != main.framebufferWidth
            || target.framebufferHeight != main.framebufferHeight) {
            target.createBindFramebuffer(main.framebufferWidth, main.framebufferHeight);
        }
        target.setFramebufferColor(0f, 0f, 0f, 0f);
        target.framebufferClear();
        target.bindFramebuffer(false);
        open = true;
    }

    public void end(GuiGraphics g, float x, float y, float w, float h, float radius, float alpha) {
        if (fallbackScissor) {
            fallbackScissor = false;
            return;
        }
        if (!open) {
            return;
        }
        g.flush();
        GuiGraphics.Mat4 pose = g.pose().last().pose();
        float unit = VectorTextures.unit();
        float k = ClientMc.guiScale();
        grid.pose(
            (double) pose.m00() * k,
            (double) pose.m11() * k,
            (double) pose.m30() * k,
            (double) pose.m31() * k,
            pose.m01() == 0f && pose.m10() == 0f,
            unit);
        float wPx = w * unit, hPx = h * unit;
        if (grid.aligned() && grid.rect(x, y, w, h)) {
            x = grid.left();
            y = grid.top();
            w = grid.right() - x;
            h = grid.bottom() - y;
            wPx = grid.widthPx();
            hPx = grid.heightPx();
        }
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        // 矩形内 alpha 写入 1，防止内部半透明层破坏离屏 alpha 通道
        VectorTextures.Baked solid = VectorTextures.slice(1, 0);
        float mid = (RoundRectRaster.PAD + 1 + 0.5f) / solid.side();
        GL11.glColorMask(false, false, false, true);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE, GL11.GL_ZERO);
        quads.begin(g, solid.texture(), 0xFFFFFFFF);
        OpenGlHelper.glBlendFunc(GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE, GL11.GL_ZERO);
        quads.rect(x, y, x + w, y + h, mid, mid, mid, mid);
        quads.end();
        GL11.glColorMask(true, true, true, true);
        RoundRectRaster.cornerPixels(wPx, hPx, radius * unit, radius * unit, radius * unit, radius * unit, radii);
        int r = radii[0];
        if (r >= 1) {
            VectorTextures.Baked cut = VectorTextures.cutout(r);
            float side = cut.side(), pad = RoundRectRaster.PAD, c = r / unit;
            float lo0 = pad / side, lo1 = (pad + r) / side, hi0 = (pad + r + 1) / side, hi1 = (pad + 2 * r + 1) / side;
            quads.begin(g, cut.texture(), 0xFFFFFFFF);
            OpenGlHelper.glBlendFunc(
                GL11.GL_ZERO,
                GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ZERO,
                GL11.GL_ONE_MINUS_SRC_ALPHA);
            quads.rect(x, y, x + c, y + c, lo0, lo0, lo1, lo1);
            quads.rect(x + w - c, y, x + w, y + c, hi0, lo0, hi1, lo1);
            quads.rect(x + w - c, y + h - c, x + w, y + h, hi0, hi0, hi1, hi1);
            quads.rect(x, y + h - c, x + c, y + h, lo0, hi0, lo1, hi1);
            quads.end();
        }
        Minecraft mc = ClientMc.mc();
        mc.getFramebuffer().bindFramebuffer(false);
        open = false;
        float sx = pose.m00() * k / target.framebufferWidth;
        float tx = pose.m30() * k / target.framebufferWidth;
        float sy = pose.m11() * k / target.framebufferHeight;
        float ty = pose.m31() * k / target.framebufferHeight;
        float u0 = x * sx + tx, u1 = (x + w) * sx + tx;
        float v0 = 1f - (y * sy + ty), v1 = 1f - ((y + h) * sy + ty);
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        quads.begin(g, target.framebufferTexture, (a << 24) | (a << 16) | (a << 8) | a);
        OpenGlHelper.glBlendFunc(
            GL11.GL_ONE,
            GL11.GL_ONE_MINUS_SRC_ALPHA,
            GL11.GL_ONE,
            GL11.GL_ONE_MINUS_SRC_ALPHA);
        quads.rect(x, y, x + w, y + h, u0, v0, u1, v1);
        quads.end();
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
    }

    public void cancel(GuiGraphics g) {
        if (fallbackScissor) {
            fallbackScissor = false;
            return;
        }
        if (!open) {
            return;
        }
        g.flush();
        Minecraft mc = ClientMc.mc();
        if (mc != null && mc.getFramebuffer() != null) {
            mc.getFramebuffer().bindFramebuffer(false);
        }
        open = false;
    }

    public void release() {
        if (target != null) {
            target.deleteFramebuffer();
            target = null;
        }
    }
}
