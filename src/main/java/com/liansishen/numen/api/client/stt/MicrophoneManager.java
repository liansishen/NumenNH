package com.liansishen.numen.api.client.stt;

import java.util.List;

/**
 * 麦克风管理空桩：当前阶段未启用 STT。
 */
public final class MicrophoneManager {

    private MicrophoneManager() {}

    public static float level() {
        return 0f;
    }

    public static List<String> devices() {
        return List.of();
    }
}
