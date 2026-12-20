package com.liansishen.numen.api.client.skin;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.liansishen.numen.api.CompanionPortrait;
import com.liansishen.numen.api.client.data.ClientPrefs;
import com.liansishen.numen.api.client.ui.HeadMotion;
import com.liansishen.numen.api.client.ui.HeadMotions;
import com.liansishen.numen.api.client.ui.HeadPainter;
import com.liansishen.numen.api.client.ui.IDrawSurface;
import com.liansishen.numen.api.client.ui.mc.McDrawSurface;
import com.liansishen.numen.api.client.ui.mc.McHeadSkin;
import com.liansishen.numen.api.client.ui.part.Avatar;
import com.liansishen.numen.api.compat.client.GuiGraphics;
import com.liansishen.numen.api.compat.client.PlayerFaceRenderer17;
import com.liansishen.numen.api.compat.client.PlayerSkin17;

/**
 * 同伴头像绘制唯一入口（1.7.10）。
 */
public final class CompanionFace {

    private static final HeadMotions HEADS = new HeadMotions();
    private static final List<CompanionPortrait> PROVIDERS = new CopyOnWriteArrayList<>();

    private CompanionFace() {}

    public static void register(CompanionPortrait provider) {
        if (provider != null) {
            PROVIDERS.add(provider);
        }
    }

    public static void draw(GuiGraphics g, UUID companion, PlayerSkin17 skin, int x, int y, int size) {
        if (drawnByPlugin(g, companion, x, y, size)) {
            return;
        }
        PlayerFaceRenderer17.draw(g, skin, x, y, size);
    }

    public static HeadMotion motion(Object key, boolean busy, HeadMotion.Look look, long nowMs) {
        return HEADS.step(key, busy, look, nowMs, ClientPrefs.reducedMotion());
    }

    public static void drawHead(GuiGraphics g, IDrawSurface s, UUID companion, PlayerSkin17 skin, HeadMotion motion,
        float x, float y, float size, int tint) {
        if (drawnByPlugin(g, companion, Math.round(x), Math.round(y), Math.round(size))) {
            return;
        }
        HeadPainter.draw(s, new McHeadSkin((skin == null ? PlayerSkin17.STEVE : skin).texture()), motion, x, y, size,
            tint);
    }

    public static Avatar.Face face(UUID companion, PlayerSkin17 skin) {
        return new Avatar.Face() {

            @Override
            public void head(IDrawSurface s, String place, boolean busy, HeadMotion.Look look, long nowMs, float x,
                float y, float size, int tint) {
                drawHead(
                    McDrawSurface.unwrap(s),
                    s,
                    companion,
                    skin,
                    motion(place, busy, look, nowMs),
                    x,
                    y,
                    size,
                    tint);
            }

            @Override
            public void flat(IDrawSurface s, int x, int y, int size) {
                draw(McDrawSurface.unwrap(s), companion, skin, x, y, size);
            }
        };
    }

    private static boolean drawnByPlugin(GuiGraphics g, UUID companion, int x, int y, int size) {
        for (CompanionPortrait p : PROVIDERS) {
            try {
                if (p.draw(g, companion, x, y, size)) {
                    return true;
                }
            } catch (RuntimeException ignored) {
            }
        }
        return false;
    }
}
