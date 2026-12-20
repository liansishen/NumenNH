package com.liansishen.numen.api.sdk;

import com.liansishen.numen.api.task.TaskRecord;

public final class Job<R> {

    private final TaskRecord<? extends R> record;
    private final R done;

    private Job(TaskRecord<? extends R> record, R done) {
        this.record = record;
        this.done = done;
    }

    public static <R> Job<R> of(TaskRecord<? extends R> record) {
        return new Job<>(record, null);
    }

    public static <R> Job<R> done(R value) {
        return new Job<>(null, value);
    }

    TaskRecord<? extends R> record() {
        return this.record;
    }

    R done() {
        return this.done;
    }
}
