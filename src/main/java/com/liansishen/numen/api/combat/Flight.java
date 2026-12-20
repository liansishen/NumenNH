package com.liansishen.numen.api.combat;

/**
 * 远程武器的弹道描述。
 */
public sealed interface Flight {

    record Arc(double velocity, double gravity, double drag, double hitboxRadius, boolean copiesShooterVelocity)
        implements Flight {}

    record Hitscan() implements Flight {}
}
