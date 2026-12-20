package com.liansishen.numen.api.task;

import com.liansishen.numen.script.ErrorKind;

/**
 * 一件身体活交回的结果。
 */
public record TaskResult(boolean success, String message, Object value, ErrorKind kind, String hint) {

    public TaskResult {
        if (success == (kind != null)) {
            throw new IllegalArgumentException("a failed result names its kind, a successful one has none");
        }
    }

    public static TaskResult ok(String message, Object value) {
        return new TaskResult(true, message, value, null, null);
    }

    public static TaskResult ok(String message) {
        return ok(message, null);
    }

    public static TaskResult fail(String message) {
        return fail(ErrorKind.FAILED, message, null, null);
    }

    public static TaskResult fail(ErrorKind kind, String message, String hint) {
        return fail(kind, message, hint, null);
    }

    public static TaskResult fail(ErrorKind kind, String message, String hint, Object data) {
        return new TaskResult(false, message, data, kind, hint);
    }

    public static TaskResult timeout(String message, Object data) {
        return new TaskResult(false, message, data, ErrorKind.TIMEOUT, null);
    }

    public static TaskResult timeout(String message) {
        return timeout(message, null);
    }

    public static TaskResult cancelled(String message, Object data) {
        return new TaskResult(false, message, data, ErrorKind.INTERRUPTED, null);
    }

    public static TaskResult cancelled(String message) {
        return cancelled(message, null);
    }

    public boolean timedOut() {
        return this.kind == ErrorKind.TIMEOUT;
    }

    public boolean interrupted() {
        return this.kind == ErrorKind.INTERRUPTED;
    }

    public TaskResult stoppedBy(TaskRecord.StopCause cause) {
        return new TaskResult(this.success, cause.words() + " — " + this.message, this.value, this.kind, this.hint);
    }
}
