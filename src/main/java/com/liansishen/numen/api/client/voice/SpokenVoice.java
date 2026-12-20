package com.liansishen.numen.api.client.voice;

import java.util.UUID;

/**
 * 语音配置空桩：当前阶段未启用 TTS/STT，始终返回 {@code null}。
 */
public final class SpokenVoice {

    private SpokenVoice() {}

    public static SpokenVoice of(UUID companion) {
        return null;
    }
}
