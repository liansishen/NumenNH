package com.liansishen.numen.api.task;

import java.util.function.Consumer;

import com.liansishen.numen.api.agent.tool.api.ToolContext;
import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 身体活进槽的两条路：{@link #runSync} 回合挂着等，{@link #setTask} 换掉她当前在做的事。
 */
public final class TaskDispatch {

    private TaskDispatch() {}

    public static ToolContext ctx(String toolCallId, NumenPlayer companion) {
        return new ToolContext(toolCallId, companion.worldObj.getTotalWorldTime());
    }

    public static void runSync(NumenPlayer companion, TaskRecord<?> record, Consumer<TaskResult> reply) {
        record.replyTo(reply);
        CompanionTickDispatcher.syncSlotFor(companion.getUniqueID()).put(
            companion,
            record,
            TaskFactory.create(companion, record));
    }

    public static void setTask(NumenPlayer companion, TaskRecord<?> record, Consumer<TaskResult> refused,
        Runnable accepted) {
        Task runner = TaskFactory.create(companion, record);
        long asked = companion.worldObj.getTotalWorldTime();
        CompanionTickDispatcher.prepare(companion, new Preparing.Call(runner.prepare(companion), readiness -> {
            if (readiness.ready()) {
                record.markAsync();
                record.extendDeadlineTo(
                    record.getDeadlineGameTime() + (companion.worldObj.getTotalWorldTime() - asked));
                CompanionTickDispatcher.assign(companion, record, runner);
                accepted.run();
            } else {
                refused.accept(readiness.refusal());
            }
        }));
    }

    public static void setTask(NumenPlayer companion, TaskRecord<?> record) {
        setTask(companion, record, refused -> {}, () -> {});
    }
}
