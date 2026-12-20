package com.liansishen.numen.api.client.skin;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.client.ClientMc;

/**
 * 皮肤库条目预览纹理缓存（1.7.10：{@link ImageIO} + {@link DynamicTexture}）。
 */
public final class SkinTextures {

    private record Cached(int hash, ResourceLocation texture) {}

    private static final Map<String, Cached> CACHE = new HashMap<>();

    private SkinTextures() {}

    public static ResourceLocation faceOf(String key, byte[] png) {
        if (png == null || png.length == 0) {
            return null;
        }
        Minecraft mc = ClientMc.mc();
        if (mc == null || mc.getTextureManager() == null) {
            return null;
        }
        int hash = Arrays.hashCode(png);
        Cached cached = CACHE.get(key);
        if (cached != null && cached.hash() == hash) {
            return cached.texture();
        }
        if (cached != null && cached.texture() != null) {
            mc.getTextureManager().deleteTexture(cached.texture());
        }
        ResourceLocation rl = null;
        try (ByteArrayInputStream in = new ByteArrayInputStream(png)) {
            BufferedImage img = ImageIO.read(in);
            if (img != null) {
                rl = new ResourceLocation(
                    Constants.MOD_ID,
                    "skin_preview/" + Integer.toHexString(key.toLowerCase(Locale.ROOT).hashCode()) + "_"
                        + Integer.toHexString(hash));
                mc.getTextureManager().loadTexture(rl, new DynamicTexture(img));
            }
        } catch (IOException | RuntimeException e) {
            Constants.LOG.warn("[numen-skin] loading the preview texture failed {}: {}", key, e.toString());
        }
        CACHE.put(key, new Cached(hash, rl));
        return rl;
    }
}
