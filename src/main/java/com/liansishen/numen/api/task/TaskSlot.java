package com.liansishen.numen.api.task;

import java.util.function.Consumer;

import net.minecraft.entity.Entity;

import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.event.NumenEvents;
import com.liansishen.numen.api.permission.ConsentDesk;

/**
 * 一个装着任务的位置——身体只有两个：同步动作一个，当前任务一个。
 */
final class TaskSlot {

    private final Consumer<TaskRecord<?>> outbox;
    private final Consumer<NumenPlayer> letGo;

    private Task task;
    private TaskRecord<?> record;

    TaskSlot(Consumer<TaskRecord<?>> outbox, Consumer<NumenPlayer> letGo) {
        this.outbox = outbox;
        this.letGo = letGo;
    }

    boolean isEmpty() {
        return this.record == null;
    }

    TaskRecord<?> record() {
        return this.record;
    }

    boolean canRun(NumenPlayer companion) {
        return this.record != null && this.record.getState() == TaskState.RUNNING && this.task.canRun(companion);
    }

    boolean dealingWith(NumenPlayer companion, Entity attacker) {
        return this.task != null && this.task.dealingWith(companion, attacker);
    }

    void put(NumenPlayer companion, TaskRecord<?> rec, Task runner) {
        if (this.record != null) {
            this.task.stop(companion, Task.StopReason.REPLACED);
            this.letGo.accept(companion);
            this.record.stop(TaskRecord.StopCause.REPLACED);
            settle(companion);
        }
        rec.setState(TaskState.RUNNING);
        rec.markStarted(worldTick(companion));
        this.task = runner;
        this.record = rec;
        this.task.start(companion);
        settleIfTerminal(companion);
    }

    void tick(NumenPlayer companion) {
        if (this.record == null) {
            return;
        }
        if (this.record.getState() == TaskState.RUNNING) {
            if (worldTick(companion) >= this.record.getDeadlineGameTime()) {
                this.record.setState(TaskState.TIMEOUT);
            } else {
                this.record.setState(this.task.tick(companion));
            }
        }
        settleIfTerminal(companion);
    }

    void loseBody(NumenPlayer companion) {
        if (this.task != null) {
            this.task.stop(companion, Task.StopReason.PREEMPTED);
        }
    }

    void freeze() {
        if (this.record != null && this.record.getState() == TaskState.RUNNING) {
            this.record.extendDeadlineTo(this.record.getDeadlineGameTime() + 1);
        }
    }

    void settleIfTerminal(NumenPlayer companion) {
        if (this.record != null && this.record.getState().isTerminal()) {
            settle(companion);
        }
    }

    void cancel(TaskRecord.StopCause cause) {
        if (this.record != null && this.record.getState() == TaskState.RUNNING) {
            this.record.stop(cause);
        }
    }

    void finalizeInline(NumenPlayer companion) {
        if (this.record == null) {
            return;
        }
        this.record.stop(TaskRecord.StopCause.BODY_LEFT);
        settle(companion);
    }

    void dropNoResult(NumenPlayer companion) {
        if (this.record != null && this.record.isAsync()) {
            NumenEvents.taskFinished(
                companion,
                this.record.publicId(),
                this.record.getToolName(),
                "interrupted",
                TaskResult.cancelled("the task was interrupted by her death"),
                this.record.function());
        }
        if (this.record != null && companion != null) {
            ConsentDesk.of(companion).release(this.record, ConsentDesk.Withdrawal.DIED);
        }
        this.task = null;
        this.record = null;
    }

    private void settle(NumenPlayer companion) {
        TaskResult result = this.task.result(this.record.getState());
        TaskRecord.StopCause cause = this.record.getStopCause();
        this.record.setResult(cause == null ? result : result.stoppedBy(cause));
        if (companion != null) {
            ConsentDesk.of(companion).release(
                this.record,
                cause == null ? ConsentDesk.Withdrawal.TASK_ENDED : cause.withdrawal());
        }
        this.outbox.accept(this.record);
        this.task = null;
        this.record = null;
    }

    private static long worldTick(NumenPlayer companion) {
        return companion != null && companion.worldObj != null ? companion.worldObj.getTotalWorldTime() : 0L;
    }
}
