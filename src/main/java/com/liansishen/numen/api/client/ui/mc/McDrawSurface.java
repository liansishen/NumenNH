package com.liansishen.numen.api.client.ui.mc;

import java.util.Arrays;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.client.ui.CubeHead;
import com.liansishen.numen.api.client.ui.HeadPose;
import com.liansishen.numen.api.client.ui.HeadSkin;
import com.liansishen.numen.api.client.ui.IDrawSurface;
import com.liansishen.numen.api.client.ui.svg.PixelGrid;
import com.liansishen.numen.api.client.ui.svg.RingRaster;
import com.liansishen.numen.api.client.ui.svg.RoundRectRaster;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.GuiGraphics;
import com.liansishen.numen.api.compat.client.PlayerFaceRenderer17;

/**
 * {@link IDrawSurface} 的 Minecraft 1.7.10 实现。
 */
public final class McDrawSurface implements IDrawSurface {

    private final GuiGraphics g;
    private final FontRenderer font;
    private final float unit;
    private final float gamePx;
    private final PixelGrid grid = new PixelGrid();
    private final float[] faces = new float[CubeHead.MAX_FACES * CubeHead.FLOATS_PER_FACE];
    private final Quads quads = new Quads();
    private final int[] radii = new int[4];
    private float[] alphaStack = new float[4];
    private int alphaDepth;

    public GuiGraphics graphics() {
        return g;
    }

    public static GuiGraphics unwrap(IDrawSurface s) {
        return ((McDrawSurface) s).g;
    }

    public McDrawSurface(GuiGraphics g, FontRenderer font) {
        this.g = g;
        this.font = font;
        this.unit = VectorTextures.unit();
        this.gamePx = ClientMc.guiScale();
    }

    private boolean onGrid() {
        GuiGraphics.Mat4 m = g.pose().last().pose();
        grid.pose(
            (double) m.m00() * gamePx,
            (double) m.m11() * gamePx,
            (double) m.m30() * gamePx,
            (double) m.m31() * gamePx,
            m.m01() == 0f && m.m10() == 0f,
            unit);
        return grid.aligned();
    }

    private boolean fillPose(int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) {
            return false;
        }
        if (!onGrid()) {
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            return true;
        }
        if (!grid.rect(x, y, w, h)) {
            return false;
        }
        g.pose().pushPose();
        g.pose().translate(grid.left(), grid.top(), 0);
        g.pose().scale((grid.right() - grid.left()) / w, (grid.bottom() - grid.top()) / h, 1f);
        return true;
    }

    @Override
    public void fillRect(int x, int y, int w, int h, int argb) {
        if (!fillPose(x, y, w, h)) {
            return;
        }
        g.fill(0, 0, w, h, UiAlpha.apply(argb));
        g.pose().popPose();
    }

    @Override
    public void fillGradient(int x, int y, int w, int h, int topArgb, int bottomArgb) {
        if (!fillPose(x, y, w, h)) {
            return;
        }
        g.fillGradient(0, 0, w, h, UiAlpha.apply(topArgb), UiAlpha.apply(bottomArgb));
        g.pose().popPose();
    }

    @Override
    public void roundRect(float x, float y, float w, float h, float topLeft, float topRight, float bottomRight,
        float bottomLeft, int fillArgb, int strokeArgb, float strokeWidth) {
        if (w <= 0 || h <= 0) {
            return;
        }
        if (onGrid()) {
            if (!grid.rect(x, y, w, h)) {
                return;
            }
            x = grid.left();
            y = grid.top();
            w = grid.right() - x;
            h = grid.bottom() - y;
            RoundRectRaster.cornerPixels(
                grid.widthPx(),
                grid.heightPx(),
                topLeft * unit,
                topRight * unit,
                bottomRight * unit,
                bottomLeft * unit,
                radii);
        } else {
            RoundRectRaster.cornerPixels(
                w * unit,
                h * unit,
                topLeft * unit,
                topRight * unit,
                bottomRight * unit,
                bottomLeft * unit,
                radii);
        }
        g.flush();
        if ((fillArgb >>> 24) != 0) {
            shape(false, x, y, w, h, 0, fillArgb);
        }
        if ((strokeArgb >>> 24) != 0 && strokeWidth > 0) {
            shape(true, x, y, w, h, Math.max(1, Math.round(strokeWidth * unit)), strokeArgb);
        }
    }

    private void shape(boolean ring, float x, float y, float w, float h, int strokePx, int argb) {
        boolean first = true;
        for (int i = 0; i < 4; i++) {
            int r = radii[i];
            if (r == 0 || seenBefore(i)) {
                continue;
            }
            VectorTextures.Baked baked = VectorTextures.slice(r, ring ? strokePx : 0);
            quads.begin(g, baked.texture(), argb);
            for (int j = i; j < 4; j++) {
                if (radii[j] == r) {
                    corner(baked, j, r, x, y, w, h);
                }
            }
            if (first) {
                solid(baked, r, ring, x, y, w, h, strokePx);
            }
            quads.end();
            first = false;
        }
        if (first) {
            VectorTextures.Baked baked = VectorTextures.slice(1, ring ? strokePx : 0);
            quads.begin(g, baked.texture(), argb);
            solid(baked, 1, ring, x, y, w, h, strokePx);
            quads.end();
        }
    }

    private boolean seenBefore(int i) {
        for (int k = 0; k < i; k++) {
            if (radii[k] == radii[i]) {
                return true;
            }
        }
        return false;
    }

    private void corner(VectorTextures.Baked baked, int corner, int r, float x, float y, float w, float h) {
        float side = baked.side();
        float pad = RoundRectRaster.PAD;
        float lo0 = pad / side, lo1 = (pad + r) / side, hi0 = (pad + r + 1) / side, hi1 = (pad + 2 * r + 1) / side;
        float c = r / unit;
        switch (corner) {
            case 0 -> quads.rect(x, y, x + c, y + c, lo0, lo0, lo1, lo1);
            case 1 -> quads.rect(x + w - c, y, x + w, y + c, hi0, lo0, hi1, lo1);
            case 2 -> quads.rect(x + w - c, y + h - c, x + w, y + h, hi0, hi0, hi1, hi1);
            default -> quads.rect(x, y + h - c, x + c, y + h, lo0, hi0, lo1, hi1);
        }
    }

    private void solid(VectorTextures.Baked baked, int r, boolean ring, float x, float y, float w, float h,
        int strokePx) {
        float side = baked.side();
        float cTl = radii[0] / unit, cTr = radii[1] / unit, cBr = radii[2] / unit, cBl = radii[3] / unit;
        if (!ring) {
            float u = (RoundRectRaster.PAD + r + 0.5f) / side;
            float[] ys = { y, y + cTl, y + cTr, y + h - cBl, y + h - cBr, y + h };
            Arrays.sort(ys);
            for (int k = 0; k < ys.length - 1; k++) {
                float ya = ys[k], yb = ys[k + 1];
                if (yb - ya < 1e-4f) {
                    continue;
                }
                float mid = (ya + yb) / 2f;
                float left = mid < y + cTl ? cTl : mid >= y + h - cBl ? cBl : 0f;
                float right = mid < y + cTr ? cTr : mid >= y + h - cBr ? cBr : 0f;
                if (x + w - right - (x + left) > 1e-4f) {
                    quads.rect(x + left, ya, x + w - right, yb, u, u, u, u);
                }
            }
            return;
        }
        float u = (RoundRectRaster.PAD + r + 0.5f) / side, v = (RoundRectRaster.PAD + 0.5f) / side;
        float t = Math.min(strokePx / unit, Math.min(w, h) / 2f);
        if (x + w - cTr - (x + cTl) > 1e-4f) {
            quads.rect(x + cTl, y, x + w - cTr, y + t, u, v, u, v);
        }
        if (x + w - cBr - (x + cBl) > 1e-4f) {
            quads.rect(x + cBl, y + h - t, x + w - cBr, y + h, u, v, u, v);
        }
        side(x, x + t, x, x + cTl, x, x + cBl, y, h, cTl, cBl, t, u, v);
        side(x + w - t, x + w, x + w - cTr, x + w, x + w - cBr, x + w, y, h, cTr, cBr, t, u, v);
    }

    private void side(float x0, float x1, float tx0, float tx1, float bx0, float bx1, float y, float h, float cTop,
        float cBottom, float t, float u, float v) {
        float ya = y + Math.max(cTop, t), yb = y + h - Math.max(cBottom, t);
        if (yb - ya > 1e-4f) {
            quads.rect(x0, ya, x1, yb, u, v, u, v);
        }
        if (cTop < t && tx1 - tx0 > 1e-4f) {
            quads.rect(tx0, y + cTop, tx1, Math.min(y + t, y + h - cBottom), u, v, u, v);
        }
        if (cBottom < t && bx1 - bx0 > 1e-4f) {
            quads.rect(bx0, Math.max(y + h - t, y + cTop), bx1, y + h - cBottom, u, v, u, v);
        }
    }

    @Override
    public void ring(float cx, float cy, float inner, float outer, float startDeg, float sweepDeg, int argb) {
        if (outer <= 0f || sweepDeg <= 0f || (argb >>> 24) == 0) {
            return;
        }
        int outerPx = Math.max(1, PixelGrid.span(outer * unit));
        int innerPx = Math.max(0, Math.min(outerPx - 1, PixelGrid.span(inner * unit)));
        boolean full = sweepDeg >= 360f;
        float half = (outerPx + RingRaster.PAD) / unit;
        float x0 = cx - half, y0 = cy - half, x1 = cx + half, y1 = cy + half;
        boolean turned = !full;
        if (turned) {
            g.pose().pushPose();
            g.pose().translate(cx, cy, 0);
            g.pose().rotateZ(startDeg);
            x0 = -half;
            y0 = -half;
            x1 = half;
            y1 = half;
        } else if (onGrid()) {
            int side = RingRaster.side(outerPx);
            grid.square(cx - half, cy - half, half * 2f, side);
            x0 = grid.left();
            y0 = grid.top();
            x1 = grid.right();
            y1 = grid.bottom();
        }
        g.flush();
        VectorTextures.Baked baked = VectorTextures.ring(
            innerPx,
            outerPx,
            full ? 3600 : Math.max(1, Math.round(sweepDeg * 10f)));
        quads.begin(g, baked.texture(), argb);
        quads.rect(x0, y0, x1, y1, 0f, 0f, 1f, 1f);
        quads.end();
        if (turned) {
            g.pose().popPose();
        }
    }

    @Override
    public void drawIcon(String icon, float x, float y, float size, int argb, float degrees) {
        int px = Math.max(1, PixelGrid.span(size * unit));
        float x0 = x, y0 = y, x1 = x + size, y1 = y + size;
        if (onGrid()) {
            grid.square(x, y, size, px);
            x0 = grid.left();
            y0 = grid.top();
            x1 = grid.right();
            y1 = grid.bottom();
        }
        if (degrees != 0f) {
            float hw = (x1 - x0) / 2f, hh = (y1 - y0) / 2f;
            g.pose().pushPose();
            g.pose().translate(x0 + hw, y0 + hh, 0);
            g.pose().rotateZ(degrees);
            x0 = -hw;
            y0 = -hh;
            x1 = hw;
            y1 = hh;
        }
        g.flush();
        VectorTextures.Baked baked = VectorTextures.icon(icon, px);
        quads.begin(g, baked.texture(), argb);
        quads.rect(x0, y0, x1, y1, 0f, 0f, 1f, 1f);
        quads.end();
        if (degrees != 0f) {
            g.pose().popPose();
        }
    }

    @Override
    public void drawHead(HeadSkin skin, float x, float y, float size, HeadPose pose, int argb) {
        g.flush();
        ResourceLocation texture = ((McHeadSkin) skin).texture();
        layer(texture, pose, x, y, size, false, argb);
        layer(texture, pose, x, y, size, true, argb);
    }

    private void layer(ResourceLocation texture, HeadPose pose, float x, float y, float size, boolean hat, int argb) {
        int n = CubeHead.faces(pose, x, y, size, hat, faces);
        if (n == 0) {
            return;
        }
        quads.begin(g, texture, argb);
        boolean legacy = PlayerFaceRenderer17.isBoundLegacySkin();
        for (int i = 0; i < n; i++) {
            int at = i * CubeHead.FLOATS_PER_FACE;
            if (legacy) {
                for (int c = 0; c < 4; c++) {
                    faces[at + 8 + c * 2 + 1] *= 2f;
                }
            }
            quads.quad(faces, at, faces, at + 8);
        }
        quads.end();
    }

    @Override
    public void drawText(String text, int x, int y, int argb, boolean shadow) {
        int color = UiAlpha.apply(argb);
        if (!UiAlpha.textVisible(color)) {
            return;
        }
        g.drawString(font, text, x, y, color, shadow);
    }

    @Override
    public int textWidth(String text) {
        return font == null || text == null ? 0 : font.getStringWidth(text);
    }

    @Override
    public int lineHeight() {
        return (font == null ? 9 : font.FONT_HEIGHT) + 2;
    }

    @Override
    public void pushPose() {
        g.pose().pushPose();
    }

    @Override
    public void translate(float dx, float dy) {
        g.pose().translate(dx, dy, 0);
    }

    @Override
    public void scale(float k) {
        g.pose().scale(k, k, 1f);
    }

    @Override
    public void popPose() {
        g.pose().popPose();
    }

    @Override
    public void pushAlpha(float factor) {
        if (alphaDepth == alphaStack.length) {
            alphaStack = Arrays.copyOf(alphaStack, alphaDepth * 2);
        }
        alphaStack[alphaDepth++] = UiAlpha.push(factor);
    }

    @Override
    public void popAlpha() {
        UiAlpha.pop(alphaStack[--alphaDepth]);
    }

    @Override
    public float hairline() {
        return 1f / unit;
    }

    @Override
    public void pushScissor(int x, int y, int w, int h) {
        Scissors.enable(g, x, y, x + w, y + h);
    }

    @Override
    public void popScissor() {
        g.disableScissor();
    }
}
