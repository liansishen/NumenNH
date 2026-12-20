package com.liansishen.numen.api.compat.client;

import java.util.ArrayDeque;
import java.util.Deque;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

/**
 * 1.7.10 轻量 {@code GuiGraphics}：维护与 OpenGL 矩阵栈同步的 {@link PoseStack}、
 * 可嵌套求交集的 {@link Scissor} 栈、整体着色系数及常用 2D 绘制原语。
 */
public final class GuiGraphics {

    private static final RenderItem ITEM_RENDERER = new RenderItem();

    public static final class Mat4 {

        private final float[] m = new float[16];

        public Mat4() {
            identity();
        }

        public Mat4(Mat4 other) {
            System.arraycopy(other.m, 0, m, 0, 16);
        }

        public void identity() {
            java.util.Arrays.fill(m, 0f);
            m[0] = 1f;
            m[5] = 1f;
            m[10] = 1f;
            m[15] = 1f;
        }

        public float m00() {
            return m[0];
        }

        public float m10() {
            return m[1];
        }

        public float m01() {
            return m[4];
        }

        public float m11() {
            return m[5];
        }

        public float m30() {
            return m[12];
        }

        public float m31() {
            return m[13];
        }

        public void translate(float x, float y, float z) {
            m[12] += m[0] * x + m[4] * y + m[8] * z;
            m[13] += m[1] * x + m[5] * y + m[9] * z;
            m[14] += m[2] * x + m[6] * y + m[10] * z;
            m[15] += m[3] * x + m[7] * y + m[11] * z;
        }

        public void scale(float x, float y, float z) {
            m[0] *= x;
            m[1] *= x;
            m[2] *= x;
            m[3] *= x;
            m[4] *= y;
            m[5] *= y;
            m[6] *= y;
            m[7] *= y;
            m[8] *= z;
            m[9] *= z;
            m[10] *= z;
            m[11] *= z;
        }

        public void rotateZ(float degrees) {
            double rad = Math.toRadians(degrees);
            float c = (float) Math.cos(rad);
            float s = (float) Math.sin(rad);
            float m0 = m[0], m1 = m[1], m2 = m[2], m3 = m[3];
            float m4 = m[4], m5 = m[5], m6 = m[6], m7 = m[7];
            m[0] = m0 * c + m4 * s;
            m[1] = m1 * c + m5 * s;
            m[2] = m2 * c + m6 * s;
            m[3] = m3 * c + m7 * s;
            m[4] = m4 * c - m0 * s;
            m[5] = m5 * c - m1 * s;
            m[6] = m6 * c - m2 * s;
            m[7] = m7 * c - m3 * s;
        }
    }

    public static final class Pose {

        private final Mat4 mat;

        Pose(Mat4 mat) {
            this.mat = mat;
        }

        public Mat4 pose() {
            return mat;
        }
    }

    public static final class PoseStack {

        private final Deque<Pose> stack = new ArrayDeque<>();

        PoseStack() {
            stack.push(new Pose(new Mat4()));
        }

        public void pushPose() {
            stack.push(new Pose(new Mat4(stack.peek().mat)));
            GL11.glPushMatrix();
        }

        public void popPose() {
            if (stack.size() > 1) {
                stack.pop();
            }
            GL11.glPopMatrix();
        }

        public void translate(double x, double y, double z) {
            translate((float) x, (float) y, (float) z);
        }

        public void translate(float x, float y, float z) {
            stack.peek().mat.translate(x, y, z);
            GL11.glTranslatef(x, y, z);
        }

        public void scale(float x, float y, float z) {
            stack.peek().mat.scale(x, y, z);
            GL11.glScalef(x, y, z);
        }

        public void rotateZ(float degrees) {
            stack.peek().mat.rotateZ(degrees);
            GL11.glRotatef(degrees, 0f, 0f, 1f);
        }

        public Pose last() {
            return stack.peek();
        }
    }

    private record ScissorBox(int x, int y, int w, int h) {}

    private final PoseStack pose = new PoseStack();
    private final Deque<ScissorBox> scissors = new ArrayDeque<>();
    private final float[] color = { 1f, 1f, 1f, 1f };

    public PoseStack pose() {
        return pose;
    }

    public float[] color() {
        return color;
    }

    public void setColor(float r, float g, float b, float a) {
        color[0] = r;
        color[1] = g;
        color[2] = b;
        color[3] = a;
        GL11.glColor4f(r, g, b, a);
    }

    public void flush() {
        // 1.7.10 立即模式绘制，无需显式 flush
    }

    public void fill(int x0, int y0, int x1, int y1, int argb) {
        if (x0 > x1) {
            int t = x0;
            x0 = x1;
            x1 = t;
        }
        if (y0 > y1) {
            int t = y0;
            y0 = y1;
            y1 = t;
        }
        if (x1 <= x0 || y1 <= y0) {
            return;
        }
        float a = ((argb >>> 24) & 0xFF) / 255f * color[3];
        float r = ((argb >>> 16) & 0xFF) / 255f * color[0];
        float g = ((argb >>> 8) & 0xFF) / 255f * color[1];
        float b = (argb & 0xFF) / 255f * color[2];
        if (a <= 0f) {
            return;
        }
        boolean texWas = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        boolean blendWas = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean alphaWas = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GL11.glColor4f(r, g, b, a);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.addVertex(x0, y1, 0);
        t.addVertex(x1, y1, 0);
        t.addVertex(x1, y0, 0);
        t.addVertex(x0, y0, 0);
        t.draw();
        GL11.glColor4f(color[0], color[1], color[2], color[3]);
        if (texWas) {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
        }
        if (alphaWas) {
            GL11.glEnable(GL11.GL_ALPHA_TEST);
        }
        if (!blendWas) {
            GL11.glDisable(GL11.GL_BLEND);
        }
    }

    public void fillGradient(int x0, int y0, int x1, int y1, int topArgb, int bottomArgb) {
        if (x1 <= x0 || y1 <= y0) {
            return;
        }
        float ta = ((topArgb >>> 24) & 0xFF) / 255f * color[3];
        float tr = ((topArgb >>> 16) & 0xFF) / 255f * color[0];
        float tg = ((topArgb >>> 8) & 0xFF) / 255f * color[1];
        float tb = (topArgb & 0xFF) / 255f * color[2];
        float ba = ((bottomArgb >>> 24) & 0xFF) / 255f * color[3];
        float br = ((bottomArgb >>> 16) & 0xFF) / 255f * color[0];
        float bg = ((bottomArgb >>> 8) & 0xFF) / 255f * color[1];
        float bb = (bottomArgb & 0xFF) / 255f * color[2];
        boolean texWas = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        boolean blendWas = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean alphaWas = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        int shadeWas = GL11.glGetInteger(GL11.GL_SHADE_MODEL);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.setColorRGBA_F(tr, tg, tb, ta);
        t.addVertex(x1, y0, 0);
        t.addVertex(x0, y0, 0);
        t.setColorRGBA_F(br, bg, bb, ba);
        t.addVertex(x0, y1, 0);
        t.addVertex(x1, y1, 0);
        t.draw();
        GL11.glShadeModel(shadeWas);
        GL11.glColor4f(color[0], color[1], color[2], color[3]);
        if (texWas) {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
        }
        if (alphaWas) {
            GL11.glEnable(GL11.GL_ALPHA_TEST);
        }
        if (!blendWas) {
            GL11.glDisable(GL11.GL_BLEND);
        }
    }

    public void drawString(FontRenderer font, String text, int x, int y, int argb, boolean shadow) {
        if (font == null || text == null || text.isEmpty()) {
            return;
        }
        font.drawString(text, x, y, argb, shadow);
        GL11.glColor4f(color[0], color[1], color[2], color[3]);
    }

    public void blit(ResourceLocation tex, int x, int y, int w, int h, float u, float v, int regionW, int regionH,
        int texW, int texH) {
        Minecraft mc = ClientMc.mc();
        if (mc == null || tex == null || w <= 0 || h <= 0) {
            return;
        }
        mc.getTextureManager().bindTexture(tex);
        boolean blendWas = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean alphaWas = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glColor4f(color[0], color[1], color[2], color[3]);
        float u0 = u / texW;
        float v0 = v / texH;
        float u1 = (u + regionW) / texW;
        float v1 = (v + regionH) / texH;
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.addVertexWithUV(x, y + h, 0, u0, v1);
        t.addVertexWithUV(x + w, y + h, 0, u1, v1);
        t.addVertexWithUV(x + w, y, 0, u1, v0);
        t.addVertexWithUV(x, y, 0, u0, v0);
        t.draw();
        if (alphaWas) {
            GL11.glEnable(GL11.GL_ALPHA_TEST);
        }
        if (!blendWas) {
            GL11.glDisable(GL11.GL_BLEND);
        }
    }

    public void renderItem(ItemStack stack, int x, int y) {
        Minecraft mc = ClientMc.mc();
        if (mc == null || stack == null) {
            return;
        }
        RenderHelper.enableGUIStandardItemLighting();
        ITEM_RENDERER.renderItemAndEffectIntoGUI(mc.fontRenderer, mc.getTextureManager(), stack, x, y);
        ITEM_RENDERER.renderItemOverlayIntoGUI(mc.fontRenderer, mc.getTextureManager(), stack, x, y, null);
        RenderHelper.disableStandardItemLighting();
        GL11.glColor4f(color[0], color[1], color[2], color[3]);
    }

    /**
     * 在游戏界面像素坐标系中启用嵌套裁剪框（与栈顶取交集）。
     */
    public void enableScissor(int x0, int y0, int x1, int y1) {
        int scale = ClientMc.guiScale();
        int displayH = ClientMc.displayHeight();
        int px0 = x0 * scale;
        int py0 = displayH - y1 * scale;
        int px1 = x1 * scale;
        int py1 = displayH - y0 * scale;
        if (!scissors.isEmpty()) {
            ScissorBox parent = scissors.peek();
            px0 = Math.max(px0, parent.x);
            py0 = Math.max(py0, parent.y);
            px1 = Math.min(px1, parent.x + parent.w);
            py1 = Math.min(py1, parent.y + parent.h);
        }
        int pw = Math.max(0, px1 - px0);
        int ph = Math.max(0, py1 - py0);
        ScissorBox box = new ScissorBox(px0, py0, pw, ph);
        scissors.push(box);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(box.x, box.y, box.w, box.h);
    }

    public void disableScissor() {
        if (!scissors.isEmpty()) {
            scissors.pop();
        }
        if (scissors.isEmpty()) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        } else {
            ScissorBox parent = scissors.peek();
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(parent.x, parent.y, parent.w, parent.h);
        }
    }
}
