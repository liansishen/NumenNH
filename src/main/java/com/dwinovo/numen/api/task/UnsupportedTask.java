package com.dwinovo.numen.api.task;

import com.dwinovo.numen.api.entity.NumenPlayer;

/**
 * Placeholder for a tool whose executor hasn't been ported yet.
 */
@com.dwinovo.numen.api.Internal
public final class UnsupportedTask implements Task {

    private final String toolName;

    public UnsupportedTask(TaskRecord<?> record) {
        this.toolName = record.getToolName();
    }

    @Override
    public void start(NumenPlayer companion) {}

    @Override
    public TaskState tick(NumenPlayer companion) {
        return TaskState.FAILED;
    }

    @Override
    public TaskResult result(TaskState finalState) {
        return TaskResult.fail(
            this.toolName + " is not available on the companion yet "
                + "(it's mid-migration to the new player body)");
    }

    @Override
    public void stop(NumenPlayer companion, StopReason why) {}

    @Override
    public String name() {
        return "unsupported";
    }
}
