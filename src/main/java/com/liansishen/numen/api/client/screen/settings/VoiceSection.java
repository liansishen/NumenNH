package com.liansishen.numen.api.client.screen.settings;

import com.liansishen.numen.api.client.ui.NumenTheme;
import com.liansishen.numen.api.client.ui.frame.Frame;
import com.liansishen.numen.api.client.ui.part.PageKit;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.data.ModLanguageData;

/**
 * 声线设置页（当前阶段未启用 TTS/STT，仅展示禁用说明）。
 */
final class VoiceSection extends SectionPage {

    VoiceSection(Host host) {
        super(host);
    }

    @Override
    String title() {
        return ClientMc.i18n(ModLanguageData.Keys.VOICE_TITLE);
    }

    @Override
    protected void build() {}

    @Override
    protected void drawContent(Frame f, NumenTheme.Colors c, int mouseX, int mouseY) {
        int gx = bodyX();
        int gw = bodyW();
        int gy = contentTop();
        int h = 34;
        PageKit.groupFrame(f, gx, gy, gw, h);
        PageKit.paragraph(f, gx + PageKit.ROW_PAD_X, gy + 10, gw - 2 * PageKit.ROW_PAD_X,
            ClientMc.i18n("numen.voice.disabled"), f.pal().text2());
    }
}
