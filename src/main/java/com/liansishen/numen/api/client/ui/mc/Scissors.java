package com.liansishen.numen.api.client.ui.mc;

import com.liansishen.numen.api.compat.client.GuiGraphics;

/**
 * 按当前位姿开启裁剪框：先将虚拟单位经位姿矩阵变换为游戏界面像素，再交给 {@link GuiGraphics#enableScissor}。
 */
public final class Scissors {

    private Scissors() {}

    public static void enable(GuiGraphics g, int x0, int y0, int x1, int y1) {
        GuiGraphics.Mat4 m = g.pose().last().pose();
        float sx = m.m00(), sy = m.m11(), tx = m.m30(), ty = m.m31();
        int ax = (int) Math.floor(x0 * sx + tx);
        int ay = (int) Math.floor(y0 * sy + ty);
        int bx = (int) Math.ceil(x1 * sx + tx);
        int by = (int) Math.ceil(y1 * sy + ty);
        g.enableScissor(ax, ay, bx, by);
    }
}
