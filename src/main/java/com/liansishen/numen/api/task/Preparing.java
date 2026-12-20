package com.liansishen.numen.api.task;

import java.util.function.Consumer;

/**
 * 一具身体受理之前在准备的那一次调用，最多一件。
 */
final class Preparing {

    record Call(Preparation preparation, Consumer<Preparation.Readiness> conclude) {}

    private Call call;

    void begin(Call next) {
        withdraw("a newer body action came in before it was ready");
        this.call = next;
        tick();
    }

    void tick() {
        if (this.call == null) {
            return;
        }
        Preparation.Readiness readiness = this.call.preparation().poll();
        if (readiness == null) {
            return;
        }
        Call done = this.call;
        this.call = null;
        done.conclude().accept(readiness);
    }

    void withdraw(String why) {
        if (this.call == null) {
            return;
        }
        Call dropped = this.call;
        this.call = null;
        dropped.preparation().cancel();
        dropped.conclude().accept(Preparation.Readiness.refused(TaskResult.cancelled("not started: " + why)));
    }

    void drop() {
        if (this.call != null) {
            this.call.preparation().cancel();
            this.call = null;
        }
    }
}
