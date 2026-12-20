package com.liansishen.numen.api.entity;

/**
 * 同伴自己挨打的看护逻辑（纯 JVM）。
 */
public final class CompanionHurtWatch {

    public static final long QUIET_TICKS = 100;

    public record Report(String attacker, float amount, float hp, float maxHp) {}

    private final QuietWindows<Boolean> quiet = new QuietWindows<>(QUIET_TICKS);

    public Report poll(String attacker, float amount, float hp, float maxHp, boolean dealtWith, long now) {
        if (attacker == null || dealtWith || !this.quiet.admit(true, now)) {
            return null;
        }
        return new Report(attacker, amount, hp, maxHp);
    }
}
