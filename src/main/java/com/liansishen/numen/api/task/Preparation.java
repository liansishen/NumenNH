package com.liansishen.numen.api.task;

/**
 * 受理之前的准备:这件活此刻真能开始吗。
 */
public interface Preparation {

    Readiness poll();

    default void cancel() {}

    Preparation READY = () -> Readiness.READY;

    static Preparation refused(TaskResult why) {
        Readiness readiness = Readiness.refused(why);
        return () -> readiness;
    }

    record Readiness(TaskResult refusal) {

        public static final Readiness READY = new Readiness(null);

        public static Readiness refused(TaskResult why) {
            return new Readiness(why);
        }

        public boolean ready() {
            return this.refusal == null;
        }
    }
}
