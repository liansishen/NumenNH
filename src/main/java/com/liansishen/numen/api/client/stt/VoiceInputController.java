package com.liansishen.numen.api.client.stt;

import java.util.function.Consumer;

import com.liansishen.numen.api.compat.client.ClientMc;

/**
 * 语音输入控制器空桩：当前阶段未启用 STT，调用时提示禁用并返回 {@code false}。
 */
public final class VoiceInputController {

    private VoiceInputController() {}

    public static boolean isActive() {
        return false;
    }

    public static void stop() {}

    public static boolean start(Consumer<String> partial, Consumer<String> finalText, Consumer<String> onStatus) {
        if (onStatus != null) {
            onStatus.accept(ClientMc.i18n("numen.voice.disabled"));
        }
        return false;
    }

    public static boolean toggle(Consumer<String> partial, Consumer<String> finalText, Consumer<String> onStatus) {
        return start(partial, finalText, onStatus);
    }
}
