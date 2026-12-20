package com.liansishen.numen.api.entity;

import java.util.HashMap;
import java.util.Map;

/**
 * 按对象去抖：同一个对象在一个窗口（游戏刻）里至多放行一次。
 */
final class QuietWindows<K> {

    private final long ticks;
    private final Map<K, Long> until = new HashMap<>();

    QuietWindows(long ticks) {
        this.ticks = ticks;
    }

    boolean admit(K key, long now) {
        this.until.values().removeIf(end -> end <= now);
        if (this.until.containsKey(key)) {
            return false;
        }
        this.until.put(key, now + this.ticks);
        return true;
    }
}
