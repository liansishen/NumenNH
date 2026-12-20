package com.liansishen.numen.api.client.voice;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * 流式语音管线空桩：当前阶段未启用 TTS，全部操作为空操作。
 */
public final class VoicePipeline {

    private static final Consumer<String> NOOP = s -> {};

    public VoicePipeline(UUID entityUuid) {}

    public void tick() {}

    public void interrupt() {}

    public int beginTurn(SpokenVoice voice, boolean ownerBargeIn) {
        return 0;
    }

    public Consumer<String> deltaSink(int generation) {
        return NOOP;
    }

    public void endTurn(int generation) {}

    public boolean isPlaying() {
        return false;
    }

    public boolean isSpeaking() {
        return false;
    }

    public void sayAppend(SpokenVoice voice, String text) {}
}
