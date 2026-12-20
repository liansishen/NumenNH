package com.liansishen.numen.api.task;

import net.minecraft.entity.Entity;

import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 一件想占用身体的事：反射、同步动作、指令、常驻行为共用这一个接口。
 */
public interface Task {

    default boolean canRun(NumenPlayer companion) {
        return true;
    }

    default Preparation prepare(NumenPlayer companion) {
        return Preparation.READY;
    }

    default void start(NumenPlayer companion) {}

    TaskState tick(NumenPlayer companion);

    void stop(NumenPlayer companion, StopReason why);

    default TaskResult result(TaskState terminal) {
        return null;
    }

    default boolean dealingWith(NumenPlayer companion, Entity attacker) {
        return false;
    }

    default BodyHold hold(NumenPlayer companion) {
        return null;
    }

    String name();

    enum StopReason {
        PREEMPTED,
        REPLACED,
        BODY_GONE
    }
}
