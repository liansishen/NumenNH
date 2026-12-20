package com.liansishen.numen.api.task.reflex;

/**
 * The onboarding contract of an autonomous mechanism.
 */
public interface Reflex {

    /** Stable id (snake_case). */
    String id();

    /** One-line self-description joined into the instincts overview. */
    String describe();
}
