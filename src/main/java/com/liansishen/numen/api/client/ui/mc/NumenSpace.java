package com.liansishen.numen.api.client.ui.mc;

import com.liansishen.numen.api.client.ui.PanelFrame;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.GuiGraphics;

/**
 * Numen 虚拟缩放空间（1.7.10 适配）：进入后坐标按虚拟单位绘制，贴图按 {@code frame.scale()} 烘烤。
 */
public record NumenSpace(PanelFrame frame, float k) {

    public static NumenSpace now() {
        float gameScale = ClientMc.guiScale();
        PanelFrame frame = PanelFrame.of(ClientMc.displayWidth(), ClientMc.displayHeight(), gameScale);
        return new NumenSpace(frame, frame.scale() / gameScale);
    }

    public void enter(GuiGraphics g) {
        g.pose().pushPose();
        g.pose().scale(k, k, 1f);
        VectorTextures.scope(frame.scale());
    }

    public void exit(GuiGraphics g) {
        VectorTextures.unscope();
        g.pose().popPose();
    }

    public double virtual(double screenPx) {
        return screenPx / k;
    }
}
