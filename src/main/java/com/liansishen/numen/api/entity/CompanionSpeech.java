package com.liansishen.numen.api.entity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.liansishen.numen.api.platform.ServerLifecycle;

/**
 * 服务端“谁在说话”名单。
 */
public final class CompanionSpeech {

    private static final Map<UUID, Boolean> SPEAKING = new ConcurrentHashMap<>();

    static {
        ServerLifecycle.onStopped(SPEAKING::clear);
    }

    private CompanionSpeech() {}

    public static void setSpeaking(UUID companionUuid, boolean speaking) {
        if (speaking) {
            SPEAKING.put(companionUuid, Boolean.TRUE);
        } else {
            SPEAKING.remove(companionUuid);
        }
    }

    public static boolean isSpeaking(UUID companionUuid) {
        return SPEAKING.getOrDefault(companionUuid, Boolean.FALSE);
    }
}
