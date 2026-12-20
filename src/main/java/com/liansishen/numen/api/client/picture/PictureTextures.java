package com.liansishen.numen.api.client.picture;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.provider.Picture;
import com.liansishen.numen.api.compat.client.ClientMc;

/**
 * 对话图片与缩略图动态纹理缓存（1.7.10：{@link ImageIO} 后台解码缩放，主线程注册 {@link DynamicTexture}）。
 */
public final class PictureTextures {

    public static final int THUMB_SIZE = 96;
    public static final int FULL_EDGE = 1000;
    private static final int CACHE_LIMIT = 128;

    public record Loaded(ResourceLocation texture, int width, int height) {}

    private static final Map<String, Loaded> CACHE = new HashMap<>();
    private static final Set<String> PENDING = new HashSet<>();
    private static final Set<String> FAILED = new HashSet<>();

    private PictureTextures() {}

    public static Loaded thumbnail(String key, Picture picture) {
        return load("t:" + key, picture, THUMB_SIZE, THUMB_SIZE, true);
    }

    public static Loaded full(String key, Picture picture) {
        return load("f:" + key, picture, FULL_EDGE, FULL_EDGE, false);
    }

    public static boolean failed(String key) {
        return FAILED.contains("t:" + key);
    }

    private static Loaded load(String cacheKey, Picture picture, int maxW, int maxH, boolean cover) {
        Loaded ready = CACHE.get(cacheKey);
        if (ready != null || FAILED.contains(cacheKey) || !PENDING.add(cacheKey)) {
            return ready;
        }
        CompletableFuture.runAsync(() -> {
            BufferedImage source = decode(picture);
            if (source == null) {
                FAILED.add(cacheKey);
                PENDING.remove(cacheKey);
                Constants.LOG.warn("[numen-picture] could not decode a picture for the screen");
                return;
            }
            BufferedImage scaled = cover ? cover(source, maxW) : fit(source, maxW, maxH);
            ClientMc.execute(() -> {
                try {
                    Minecraft mc = ClientMc.mc();
                    if (mc == null || mc.getTextureManager() == null) {
                        return;
                    }
                    ResourceLocation texture = new ResourceLocation(
                        Constants.MOD_ID,
                        "picture/" + cacheKey.replaceAll("[^a-zA-Z0-9_-]", "_"));
                    mc.getTextureManager().loadTexture(texture, new DynamicTexture(scaled));
                    if (CACHE.size() >= CACHE_LIMIT) {
                        releaseAll();
                    }
                    CACHE.put(cacheKey, new Loaded(texture, scaled.getWidth(), scaled.getHeight()));
                } finally {
                    PENDING.remove(cacheKey);
                }
            });
        });
        return null;
    }

    private static BufferedImage decode(Picture picture) {
        try {
            return ImageIO.read(new ByteArrayInputStream(picture.data()));
        } catch (Exception unreadable) {
            return null;
        }
    }

    private static BufferedImage cover(BufferedImage source, int side) {
        BufferedImage out = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            double scale = Math.max(side / (double) source.getWidth(), side / (double) source.getHeight());
            int w = (int) Math.round(source.getWidth() * scale);
            int h = (int) Math.round(source.getHeight() * scale);
            g.drawImage(source, (side - w) / 2, (side - h) / 2, w, h, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static BufferedImage fit(BufferedImage source, int maxW, int maxH) {
        double scale = Math.min(1.0, Math.min(maxW / (double) source.getWidth(), maxH / (double) source.getHeight()));
        int w = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int h = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static void releaseAll() {
        Minecraft mc = ClientMc.mc();
        if (mc == null || mc.getTextureManager() == null) {
            CACHE.clear();
            return;
        }
        for (Loaded loaded : CACHE.values()) {
            mc.getTextureManager().deleteTexture(loaded.texture());
        }
        CACHE.clear();
    }

    public static void clear() {
        releaseAll();
        PENDING.clear();
        FAILED.clear();
    }
}
