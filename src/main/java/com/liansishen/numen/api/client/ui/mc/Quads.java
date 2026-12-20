package com.liansishen.numen.api.client.ui.mc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.GuiGraphics;

import org.lwjgl.opengl.GL11;

/**
 * 1.7.10 带贴图着色四边形批处理：依赖已同步 OpenGL 矩阵栈的 {@link GuiGraphics.PoseStack}，
 * 绘制期间临时关闭 {@code GL_ALPHA_TEST} 以避免低透明度发丝线和抗锯齿边缘被吞掉。
 */
final class Quads {

    private Tessellator tess;
    private boolean alphaWas;
    private boolean blendWas;
    private boolean texWas;
    private final float[] outer = new float[4];

    void begin(GuiGraphics g, ResourceLocation texture, int argb) {
        Minecraft mc = ClientMc.mc();
        if (mc != null) {
            mc.getTextureManager().bindTexture(texture);
        }
        beginState(g.color(), argb);
    }

    void begin(GuiGraphics g, int glTexture, int argb) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, glTexture);
        beginState(g.color(), argb);
    }

    private void beginState(float[] currentColor, int argb) {
        System.arraycopy(currentColor, 0, outer, 0, 4);
        texWas = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        blendWas = GL11.glIsEnabled(GL11.GL_BLEND);
        alphaWas = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        float r = outer[0] * ((argb >> 16) & 0xFF) / 255f;
        float gr = outer[1] * ((argb >> 8) & 0xFF) / 255f;
        float b = outer[2] * (argb & 0xFF) / 255f;
        float a = outer[3] * ((argb >>> 24) & 0xFF) / 255f * UiAlpha.get();
        GL11.glColor4f(r, gr, b, a);
        tess = Tessellator.instance;
        tess.startDrawingQuads();
    }

    void rect(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1) {
        tess.addVertexWithUV(x0, y1, 0d, u0, v1);
        tess.addVertexWithUV(x1, y1, 0d, u1, v1);
        tess.addVertexWithUV(x1, y0, 0d, u1, v0);
        tess.addVertexWithUV(x0, y0, 0d, u0, v0);
    }

    void quad(float[] xy, int xyAt, float[] uv, int uvAt) {
        for (int c = 0; c < 4; c++) {
            tess.addVertexWithUV(
                xy[xyAt + c * 2],
                xy[xyAt + c * 2 + 1],
                0d,
                uv[uvAt + c * 2],
                uv[uvAt + c * 2 + 1]);
        }
    }

    void end() {
        tess.draw();
        GL11.glColor4f(outer[0], outer[1], outer[2], outer[3]);
        if (alphaWas) {
            GL11.glEnable(GL11.GL_ALPHA_TEST);
        }
        if (!blendWas) {
            GL11.glDisable(GL11.GL_BLEND);
        }
        if (!texWas) {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
        }
        tess = null;
    }
}
