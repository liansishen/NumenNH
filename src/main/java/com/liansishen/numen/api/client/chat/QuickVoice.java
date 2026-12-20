package com.liansishen.numen.api.client.chat;

import com.liansishen.numen.api.agent.conversation.Conversation;
import com.liansishen.numen.api.client.hud.TalkHint;
import com.liansishen.numen.api.client.ui.part.TalkPill;
import com.liansishen.numen.api.compat.client.ClientMc;

/**
 * 快捷语音禁用态实现：按用户要求本阶段不启用语音（TTS/STT）。
 */
public final class QuickVoice {

    private static final long NOTICE_MS = 3000L;

    public record View(Object take, Conversation target, TalkPill.Stage stage, float level, String heard,
        long elapsedMs) {}

    private QuickVoice() {}

    public static void press() {
        TalkHint.flash(ClientMc.i18n("numen.voice.disabled"), NOTICE_MS);
    }

    public static void release() {}

    public static View view(long nowMs) {
        return null;
    }

    public static void clear() {}
}
