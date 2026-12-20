package com.liansishen.numen.api.task;

import java.util.List;

import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 谁拿身体——每 tick 从上往下问"你能跑吗"，第一个说能的赢。
 */
public final class TaskSelector {

    private TaskSelector() {}

    public static Task select(List<Task> reflexes, Task sync, Task current,
        List<Task> idle, NumenPlayer companion) {
        if (reflexes != null) {
            for (Task reflex : reflexes) {
                if (reflex != null && reflex.canRun(companion)) {
                    return reflex;
                }
            }
        }
        if (sync != null && sync.canRun(companion)) {
            return sync;
        }
        if (current != null && current.canRun(companion)) {
            return current;
        }
        if (idle != null) {
            for (Task pose : idle) {
                if (pose != null && pose.canRun(companion)) {
                    return pose;
                }
            }
        }
        return null;
    }
}
