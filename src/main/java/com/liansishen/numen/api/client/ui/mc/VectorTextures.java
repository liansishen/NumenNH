package com.liansishen.numen.api.client.ui.mc;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.catalog.ProviderLogos;
import com.liansishen.numen.api.client.ui.svg.RingRaster;
import com.liansishen.numen.api.client.ui.svg.RoundRectRaster;
import com.liansishen.numen.api.client.ui.svg.SvgIcon;
import com.liansishen.numen.api.client.ui.svg.SvgRaster;
import com.liansishen.numen.api.compat.client.ClientMc;

import org.lwjgl.opengl.GL11;

/**
 * 矢量图标、圆角矩形与圆环的 1.7.10 贴图仓：使用原生 ARGB {@link DynamicTexture} 与线性夹边采样。
 */
public final class VectorTextures {

    public record Baked(ResourceLocation texture, int side) {}

    private record Entry(Baked baked, DynamicTexture texture) {}

    private static final int MAX_ENTRIES = 768;
    private static final String PROVIDER_PREFIX = "provider/";
    private static final int GL_CLAMP_TO_EDGE = 0x812F;

    private static final Map<String, SvgIcon> ICONS = new HashMap<>();
    private static final Map<String, Entry> BAKED = new HashMap<>();
    private static float gameUnit, numenUnit;
    private static float scoped;
    private static int serial;

    private VectorTextures() {}

    public static float unit() {
        float game = ClientMc.guiScale();
        float numen = scoped != 0f ? scoped : numenUnit;
        if (game != gameUnit || numen != numenUnit) {
            gameUnit = game;
            numenUnit = numen;
            releaseAll();
        }
        return scoped != 0f ? scoped : game;
    }

    public static void scope(float pxPerUnit) {
        scoped = pxPerUnit;
    }

    public static void unscope() {
        scoped = 0f;
    }

    public static boolean has(String icon) {
        if (icon.startsWith(PROVIDER_PREFIX)) {
            return ProviderLogos.of(icon.substring(PROVIDER_PREFIX.length())) != null;
        }
        Minecraft mc = ClientMc.mc();
        if (mc == null || mc.getResourceManager() == null) {
            return false;
        }
        try {
            return mc.getResourceManager().getResource(location(icon)) != null;
        } catch (IOException missing) {
            return false;
        }
    }

    public static Baked icon(String name, int px) {
        return bake("i:" + name + ":" + px, () -> {
            int[] argb = SvgRaster.rasterize(svg(name), px);
            return new Raster(argb, px, px);
        });
    }

    public static Baked slice(int radius, int stroke) {
        return bake("r:" + radius + ":" + stroke, () -> {
            int side = RoundRectRaster.side(radius);
            return new Raster(RoundRectRaster.bake(radius, stroke), side, side);
        });
    }

    public static Baked cutout(int radius) {
        return bake("c:" + radius, () -> {
            int side = RoundRectRaster.side(radius);
            return new Raster(RoundRectRaster.bakeCutout(radius), side, side);
        });
    }

    public static Baked ring(int inner, int outer, int sweepTenths) {
        return bake("g:" + inner + ":" + outer + ":" + sweepTenths, () -> {
            int side = RingRaster.side(outer);
            return new Raster(RingRaster.bake(inner, outer, sweepTenths / 10f), side, side);
        });
    }

    private record Raster(int[] argb, int w, int h) {}

    private interface Baker {

        Raster bake();
    }

    private static Baked bake(String key, Baker baker) {
        Minecraft mc = ClientMc.mc();
        TextureManager tm = mc.getTextureManager();
        Entry existing = BAKED.get(key);
        if (existing != null && tm.getTexture(existing.baked().texture()) == existing.texture()) {
            return existing.baked();
        }
        BAKED.remove(key);
        if (BAKED.size() >= MAX_ENTRIES) {
            releaseAll();
        }
        Raster r = baker.bake();
        DynamicTexture texture = new DynamicTexture(r.w(), r.h());
        System.arraycopy(r.argb(), 0, texture.getTextureData(), 0, r.w() * r.h());
        texture.updateDynamicTexture();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture.getGlTextureId());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        ResourceLocation id = new ResourceLocation(Constants.MOD_ID, "vector/" + (serial++));
        tm.loadTexture(id, texture);
        Entry entry = new Entry(new Baked(id, r.w()), texture);
        BAKED.put(key, entry);
        return entry.baked();
    }

    private static void releaseAll() {
        Minecraft mc = ClientMc.mc();
        if (mc == null || mc.getTextureManager() == null) {
            BAKED.clear();
            return;
        }
        TextureManager tm = mc.getTextureManager();
        for (Entry e : BAKED.values()) {
            tm.deleteTexture(e.baked().texture());
        }
        BAKED.clear();
    }

    private static SvgIcon svg(String name) {
        SvgIcon icon = ICONS.get(name);
        if (icon != null) {
            return icon;
        }
        if (name.startsWith(PROVIDER_PREFIX)) {
            String logo = ProviderLogos.of(name.substring(PROVIDER_PREFIX.length()));
            if (logo == null) {
                throw new IllegalArgumentException("no logo for " + name);
            }
            icon = SvgIcon.parse(logo);
        } else {
            try (InputStream in = ClientMc.mc().getResourceManager().getResource(location(name)).getInputStream()) {
                icon = SvgIcon.parse(in);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        ICONS.put(name, icon);
        return icon;
    }

    private static ResourceLocation location(String name) {
        return new ResourceLocation(Constants.MOD_ID, "icons/" + name + ".svg");
    }
}
