package com.dwinovo.numen.api.compat.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

/**
 * 1.7.10 玩家头像绘制器：兼容 64×32 旧格式与 64×64 新格式皮肤贴图（脸部 + 帽子层）。
 */
public final class PlayerFaceRenderer17 {

    private PlayerFaceRenderer17() {}

    public static void draw(GuiGraphics g, PlayerSkin17 skin, int x, int y, int size) {
        draw(g, (skin == null ? PlayerSkin17.STEVE : skin).texture(), x, y, size);
    }

    public static void draw(GuiGraphics g, ResourceLocation texture, int x, int y, int size) {
        Minecraft mc = ClientMc.mc();
        if (mc == null || texture == null || size <= 0) {
            return;
        }
        mc.getTextureManager().bindTexture(texture);
        int texH = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (texH <= 0) {
            texH = 64;
        }
        int texW = 64;
        g.blit(texture, x, y, size, size, 8f, 8f, 8, 8, texW, texH);
        g.blit(texture, x, y, size, size, 40f, 8f, 8, 8, texW, texH);
    }
}
