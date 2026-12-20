package com.liansishen.numen.api;

import java.util.UUID;

import net.minecraft.util.DamageSource;

import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 同伴身上会发生的事，插件用 {@code numen.on(事件, 处理器)} 订阅。
 */
public final class CompanionEvent<T> {

    public static final CompanionEvent<NumenPlayer> SPAWN = new CompanionEvent<>("companion_spawn");
    public static final CompanionEvent<NumenPlayer> REMOVE = new CompanionEvent<>("companion_remove");
    public static final CompanionEvent<NumenPlayer> DEATH = new CompanionEvent<>("companion_death");
    public static final CompanionEvent<UUID> ABORT = new CompanionEvent<>("companion_abort");
    public static final CompanionEvent<Hurt> HURT = new CompanionEvent<>("companion_hurt");
    public static final CompanionEvent<RunStarted> RUN_STARTED = new CompanionEvent<>("run_started");
    public static final CompanionEvent<RunEnded> RUN_ENDED = new CompanionEvent<>("run_ended");
    public static final CompanionEvent<TaskFinished> TASK_FINISHED = new CompanionEvent<>("task_finished");

    public record Hurt(NumenPlayer companion, DamageSource source, float amount) {}

    public record RunStarted(UUID companion, long runId) {}

    public record RunEnded(UUID companion, long runId, Outcome outcome, String reason) {}

    public enum Outcome {
        DONE,
        FAILED,
        HALTED
    }

    public record TaskFinished(NumenPlayer companion, String taskId, String task, String status, String result) {}

    private final String name;

    private CompanionEvent(String name) {
        this.name = name;
    }

    public String eventName() {
        return this.name;
    }

    @Override
    public String toString() {
        return this.name;
    }
}
