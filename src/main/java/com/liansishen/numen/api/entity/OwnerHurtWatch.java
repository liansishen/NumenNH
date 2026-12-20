package com.liansishen.numen.api.entity;

import java.util.UUID;

/**
 * 主人血量看护逻辑（纯 JVM）。
 */
public final class OwnerHurtWatch {

    public static final float DANGER_HP = 6.0f;
    public static final float RECOVER_HP = 14.0f;
    public static final long QUIET_TICKS = 100;

    public enum Verdict {
        NONE,
        HURT,
        DANGER
    }

    private UUID watched;
    private float lastHp = -1;
    private long quietUntil;
    private boolean dangerReported;

    public Verdict poll(UUID ownerId, float hp, boolean attackedByEntity, long now) {
        if (!ownerId.equals(this.watched) || this.lastHp < 0) {
            this.watched = ownerId;
            this.lastHp = hp;
            return Verdict.NONE;
        }
        float before = this.lastHp;
        this.lastHp = hp;
        if (hp >= RECOVER_HP) {
            this.dangerReported = false;
        }
        if (hp >= before || !attackedByEntity) {
            return Verdict.NONE;
        }
        if (hp <= DANGER_HP) {
            if (this.dangerReported) {
                return Verdict.NONE;
            }
            this.dangerReported = true;
            this.quietUntil = now + QUIET_TICKS;
            return Verdict.DANGER;
        }
        if (now < this.quietUntil) {
            return Verdict.NONE;
        }
        this.quietUntil = now + QUIET_TICKS;
        return Verdict.HURT;
    }

    public void reset() {
        this.watched = null;
        this.lastHp = -1;
    }
}
