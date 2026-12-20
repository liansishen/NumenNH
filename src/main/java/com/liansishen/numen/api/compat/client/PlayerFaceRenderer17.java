package com.liansishen.numen.api.compat.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

/**
 * 1.7.10 玩家头像绘制器：兼容 64×32 旧格式与 64×64 新格式（及等比高清）皮肤贴图（脸部 + 帽子层）。
 */
public final class PlayerFaceRenderer17 {

    private PlayerFaceRenderer17() {}

    /** 判断当前绑定的 2D 纹理是否为 2:1 旧版皮肤布局（如 64×32、128×64）。 */
    public static boolean isBoundLegacySkin() {
        int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        return w > 0 && h > 0 && w >= h * 2;
    }

    public static void draw(GuiGraphics g, PlayerSkin17 skin, int x, int y, int size) {
        draw(g, (skin == null ? PlayerSkin17.STEVE : skin).texture(), x, y, size);
    }

    public static void draw(GuiGraphics g, ResourceLocation texture, int x, int y, int size) {
        Minecraft mc = ClientMc.mc();
        if (mc == null || texture == null || size <= 0) {
            return;
        }
        mc.getTextureManager().bindTexture(texture);
        int texW = 64;
        int texH = isBoundLegacySkin() ? 32 : 64;
        g.blit(texture, x, y, size, size, 8f, 8f, 8, 8, texW, texH);
        g.blit(texture, x, y, size, size, 40f, 8f, 8, 8, texW, texH);
    }
}
