package com.liansishen.numen.api.task;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import net.minecraft.entity.Entity;

import com.liansishen.numen.api.agent.request.TaskReport;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.event.NumenEvents;
import com.liansishen.numen.api.task.chain.FloatChain;
import com.liansishen.numen.api.task.chain.GlancePose;
import com.liansishen.numen.api.task.chain.SpeakingLookChain;

/**
 * 一具身体的调度器——{@code CompanionTickDispatcher} 按 UUID 存的那个值。
 */
final class CompanionBrain {

    private static volatile BiConsumer<UUID, TaskReport> taskReportSink = (id, msg) -> {};

    private final Deque<TaskRecord<?>> outbox = new ArrayDeque<>();
    final TaskSlot sync = new TaskSlot(this.outbox::addLast, this::letGo);
    final TaskSlot current = new TaskSlot(this.outbox::addLast, this::letGo);
    final Preparing preparing = new Preparing();

    private final List<Task> reflexes;
    private final List<Task> idlePoses;
    private final GlancePose glance = new GlancePose();
    private final FloatChain floating = new FloatChain();

    private NumenPlayer body;
    private Task holder;

    private static final int TASK_PUSH_GAP_TICKS = 20;
    private String pushedTaskId = "";
    private String pushedDescribe = "";
    private int ticksSinceTaskPush;

    private final Task syncProxy = new SlotProxy(() -> this.sync);
    private final Task currentProxy = new SlotProxy(() -> this.current);

    CompanionBrain() {
        this.reflexes = List.copyOf(BrainChains.build());
        this.idlePoses = List.of(this.glance, new SpeakingLookChain());
    }

    static void setTaskReportSink(BiConsumer<UUID, TaskReport> sink) {
        taskReportSink = sink != null ? sink : (id, msg) -> {};
    }

    void glance(NumenPlayer companion, Vec3d at) {
        this.glance.begin(companion, at);
    }

    boolean boundTo(NumenPlayer companion) {
        return this.body == null || this.body == companion;
    }

    private void letGo(NumenPlayer companion) {
        companion.controls().releaseAll();
        companion.mouse().releaseAll();
    }

    boolean boundBodyGone() {
        return this.body == null || this.body.isDead;
    }

    boolean dealingWith(NumenPlayer companion, Entity attacker) {
        return this.holder != null && this.holder.dealingWith(companion, attacker);
    }

    BodyHold hold(NumenPlayer companion) {
        return this.holder == null ? null : this.holder.hold(companion);
    }

    void holderDied(NumenPlayer companion) {
        if (this.holder != null) {
            this.holder.stop(companion, Task.StopReason.BODY_GONE);
            this.holder = null;
        }
    }

    void assign(NumenPlayer companion, TaskRecord<?> record, Task runner) {
        this.current.put(companion, record, runner);
    }

    void tick(NumenPlayer companion) {
        this.body = companion;
        this.preparing.tick();
        this.floating.release(companion);
        Task winner = TaskSelector.select(
            this.reflexes,
            slotTask(this.sync),
            slotTask(this.current),
            this.idlePoses,
            companion);

        if (this.holder != null && this.holder != winner) {
            this.holder.stop(companion, Task.StopReason.PREEMPTED);
            letGo(companion);
        }
        this.holder = winner;
        if (winner != this.glance) {
            this.glance.cancel();
        }

        if (winner != this.syncProxy) {
            this.sync.freeze();
        }
        if (winner != this.currentProxy) {
            this.current.freeze();
        }

        if (winner == this.syncProxy) {
            this.sync.tick(companion);
        } else if (winner == this.currentProxy) {
            this.current.tick(companion);
        } else if (winner != null) {
            winner.tick(companion);
        }

        this.floating.assist(companion);

        this.sync.settleIfTerminal(companion);
        this.current.settleIfTerminal(companion);
        // 先归位状态再发出结果，避免读取到旧的当前任务进度。
        syncCurrentTask(companion);
        shipResults(companion);
    }

    private void syncCurrentTask(NumenPlayer companion) {
        TaskRecord<?> rec = this.current.record();
        String id = rec == null ? "" : rec.publicId();
        String desc = rec == null ? "" : rec.describe();
        this.ticksSinceTaskPush++;
        boolean swapped = !id.equals(this.pushedTaskId);
        if (!swapped && (desc.equals(this.pushedDescribe) || this.ticksSinceTaskPush < TASK_PUSH_GAP_TICKS)) {
            return;
        }
        this.pushedTaskId = id;
        this.pushedDescribe = desc;
        this.ticksSinceTaskPush = 0;
        TaskReport msg;
        if (rec == null) {
            msg = TaskReport.none();
        } else {
            long startedTick = Math.max(0, rec.getStartedGameTime());
            long elapsedMs = Math.max(0, companion.worldObj.getTotalWorldTime() - startedTick) * 50L;
            msg = new TaskReport(
                id,
                rec.getToolName(),
                desc,
                rec.activity(),
                rec.getDeadlineGameTime() >= TaskRecord.NO_DEADLINE,
                elapsedMs);
        }
        taskReportSink.accept(companion.getUniqueID(), msg);
    }

    void dropActiveNoResult(NumenPlayer companion) {
        this.preparing.drop();
        this.sync.dropNoResult(companion);
        this.current.dropNoResult(companion);
        this.holder = null;
        syncCurrentTask(companion);
    }

    void finalizeActive(NumenPlayer companion) {
        this.preparing.withdraw(TaskRecord.StopCause.BODY_LEFT.words());
        this.sync.finalizeInline(companion);
        this.current.finalizeInline(companion);
        this.holder = null;
        letGo(companion);
        syncCurrentTask(companion);
        shipResults(companion);
    }

    private Task slotTask(TaskSlot slot) {
        if (slot.isEmpty()) {
            return null;
        }
        return slot == this.sync ? this.syncProxy : this.currentProxy;
    }

    private static final class SlotProxy implements Task {

        private final Supplier<TaskSlot> slot;

        SlotProxy(Supplier<TaskSlot> slot) {
            this.slot = slot;
        }

        @Override
        public boolean canRun(NumenPlayer companion) {
            return this.slot.get().canRun(companion);
        }

        @Override
        public TaskState tick(NumenPlayer companion) {
            this.slot.get().tick(companion);
            return TaskState.RUNNING;
        }

        @Override
        public boolean dealingWith(NumenPlayer companion, Entity attacker) {
            return this.slot.get().dealingWith(companion, attacker);
        }

        @Override
        public void stop(NumenPlayer companion, StopReason why) {
            this.slot.get().loseBody(companion);
        }

        @Override
        public String name() {
            return "slot";
        }
    }

    TaskRecord<?> recordOf(String toolCallId) {
        for (TaskRecord<?> r : new TaskRecord<?>[] { this.sync.record(), this.current.record() }) {
            if (r != null && toolCallId.equals(r.getToolCallId())) {
                return r;
            }
        }
        for (TaskRecord<?> r : this.outbox) {
            if (toolCallId.equals(r.getToolCallId())) {
                return r;
            }
        }
        return null;
    }

    private void shipResults(NumenPlayer companion) {
        while (!this.outbox.isEmpty()) {
            TaskRecord<?> rec = this.outbox.pollFirst();
            TaskResult result = rec.getResult();
            if (rec.isAsync()) {
                String status = switch (rec.getState()) {
                    case SUCCESS -> "done";
                    case TIMEOUT -> "timeout";
                    case CANCELLED -> "stopped";
                    default -> "failed";
                };
                NumenEvents.taskFinished(companion, rec.publicId(), rec.getToolName(), status, result, rec.function());
                continue;
            }
            rec.reply().accept(result);
        }
    }
}
