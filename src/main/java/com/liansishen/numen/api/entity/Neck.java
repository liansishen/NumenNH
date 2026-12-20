package com.liansishen.numen.api.entity;

import net.minecraft.util.MathHelper;

/**
 * 颈部二阶跟踪模型（纯值）。
 */
public record Neck(float yaw, float pitch, float yawSpeed, float pitchSpeed) {

    public static final double MAX_SPEED = 16.0;
    public static final double MAX_ACCEL = 4.0;
    private static final double BRAKE = 0.5;

    public static Neck at(float yaw, float pitch) {
        return new Neck(yaw, pitch, 0, 0);
    }

    public Neck toward(float targetYaw, float targetPitch) {
        double errorYaw = MathHelper.wrapAngleTo180_double(targetYaw - this.yaw);
        double errorPitch = targetPitch - this.pitch;
        double error = Math.hypot(errorYaw, errorPitch);
        double speed = Math.hypot(this.yawSpeed, this.pitchSpeed);
        if (error <= MAX_ACCEL && speed <= MAX_ACCEL) {
            return new Neck((float) (this.yaw + errorYaw), MathHelper.clamp_float(targetPitch, -90.0F, 90.0F), 0, 0);
        }
        double want = Math.min(MAX_SPEED, BRAKE * Math.sqrt(2 * MAX_ACCEL * error));
        double wantYaw = error == 0 ? 0 : errorYaw / error * want;
        double wantPitch = error == 0 ? 0 : errorPitch / error * want;
        double changeYaw = wantYaw - this.yawSpeed;
        double changePitch = wantPitch - this.pitchSpeed;
        double change = Math.hypot(changeYaw, changePitch);
        if (change > MAX_ACCEL) {
            changeYaw *= MAX_ACCEL / change;
            changePitch *= MAX_ACCEL / change;
        }
        float nextYawSpeed = (float) (this.yawSpeed + changeYaw);
        float nextPitchSpeed = (float) (this.pitchSpeed + changePitch);
        return new Neck(
            this.yaw + nextYawSpeed,
            MathHelper.clamp_float(this.pitch + nextPitchSpeed, -90.0F, 90.0F),
            nextYawSpeed,
            nextPitchSpeed);
    }
}
