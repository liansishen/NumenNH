package com.liansishen.numen.api.task;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import net.minecraft.entity.Entity;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.permission.ConsentDesk;
import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.ServerCall;

/**
 * Mutable descriptor of an in-flight task.
 */
public abstract class TaskRecord<V> {

    private static final AtomicLong ID_SOURCE = new AtomicLong();

    public static final long NO_DEADLINE = Long.MAX_VALUE / 2;

    private final long id;
    private final String toolName;
    private final String toolCallId;
    private long deadlineGameTime;

    private TaskState state = TaskState.PENDING;
    private TaskResult result;
    private StopCause stopCause;
    private boolean async;
    private long startedGameTime = -1;
    private Consumer<TaskResult> reply;
    private ApiFunction function;
    private UUID engaged;

    protected TaskRecord(String toolName, String toolCallId, long deadlineGameTime) {
        this.id = ID_SOURCE.incrementAndGet();
        this.toolName = toolName;
        this.toolCallId = toolCallId;
        this.deadlineGameTime = deadlineGameTime;
    }

    protected TaskRecord(ServerCall call, long deadlineGameTime) {
        this(call.fn(), call.callId(), deadlineGameTime);
    }

    public final long getId() {
        return this.id;
    }

    public final String getToolName() {
        return this.toolName;
    }

    public final String getToolCallId() {
        return this.toolCallId;
    }

    public final long getDeadlineGameTime() {
        return this.deadlineGameTime;
    }

    public final TaskState getState() {
        return this.state;
    }

    public final TaskResult getResult() {
        return this.result;
    }

    @SuppressWarnings("unchecked")
    public final V valueOf(TaskResult done) {
        return (V) done.value();
    }

    public final void extendDeadlineTo(long gameTime) {
        if (gameTime > this.deadlineGameTime) {
            this.deadlineGameTime = gameTime;
        }
    }

    public final String publicId() {
        return "t" + this.id;
    }

    public final void markAsync() {
        this.async = true;
    }

    void replyTo(Consumer<TaskResult> reply) {
        this.reply = reply;
    }

    Consumer<TaskResult> reply() {
        return this.reply;
    }

    public final void calledAs(ApiFunction fn) {
        this.function = fn;
    }

    public final ApiFunction function() {
        return this.function;
    }

    public final boolean isAsync() {
        return this.async;
    }

    public final void engage(Entity entity) {
        this.engaged = entity == null ? null : entity.getUniqueID();
    }

    public final Entity engaged(WorldServer level) {
        if (this.engaged == null || level == null) {
            return null;
        }
        for (int i = 0; i < level.loadedEntityList.size(); i++) {
            Object obj = level.loadedEntityList.get(i);
            if (obj instanceof Entity entity && !entity.isDead && this.engaged.equals(entity.getUniqueID())) {
                return entity;
            }
        }
        return null;
    }

    public final void markStarted(long gameTime) {
        if (this.startedGameTime < 0) {
            this.startedGameTime = gameTime;
        }
    }

    public final long getStartedGameTime() {
        return this.startedGameTime;
    }

    public final void setState(TaskState state) {
        this.state = state;
    }

    public final void setResult(TaskResult result) {
        this.result = result;
    }

    public final void stop(StopCause cause) {
        if (!this.state.isTerminal()) {
            this.state = TaskState.CANCELLED;
            this.stopCause = cause;
        }
    }

    public final StopCause getStopCause() {
        return this.stopCause;
    }

    public enum StopCause {
        OWNER("the owner pressed Stop", ConsentDesk.Withdrawal.OWNER_STOPPED),
        TASK_STOP("you stopped it with numen.stop", ConsentDesk.Withdrawal.TASK_ENDED),
        COMMAND("stopped by a /numen command", ConsentDesk.Withdrawal.TASK_ENDED),
        REPLACED("a newer body action replaced it", ConsentDesk.Withdrawal.TASK_ENDED),
        BODY_LEFT("the body left the world", ConsentDesk.Withdrawal.BODY_LEFT),
        PLUGIN_WITHDRAWN("the plugin that runs it was switched off or reloaded", ConsentDesk.Withdrawal.TASK_ENDED);

        private final String words;
        private final ConsentDesk.Withdrawal withdrawal;

        StopCause(String words, ConsentDesk.Withdrawal withdrawal) {
            this.words = words;
            this.withdrawal = withdrawal;
        }

        public String words() {
            return this.words;
        }

        public ConsentDesk.Withdrawal withdrawal() {
            return this.withdrawal;
        }
    }

    public String describe() {
        return this.toolName;
    }

    public Activity activity() {
        return Activity.of(Activity.DEFAULT_KEY, this.toolName);
    }
}
