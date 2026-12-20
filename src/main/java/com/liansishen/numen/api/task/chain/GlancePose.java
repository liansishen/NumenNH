package com.liansishen.numen.api.task.chain;

import java.util.List;

import net.minecraft.util.MathHelper;

import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.Look;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.task.Task;
import com.liansishen.numen.api.task.TaskState;

/**
 * 看一眼——空闲姿态：没指定点时左右张望再转回原位，指定了点就看过去停半秒再转回。
 */
public final class GlancePose implements Task {

    private static final float SIDE_DEGREES = 60.0F;
    private static final int DWELL_TICKS = 10;
    private static final float ARRIVED = 0.01F;

    private record Stop(float yaw, float pitch, int dwell) {}

    private List<Stop> stops;
    private int next;
    private int held;

    public void begin(NumenPlayer companion, Vec3d at) {
        if (this.stops != null) {
            return;
        }
        float yaw = companion.rotationYaw;
        float pitch = companion.rotationPitch;
        if (at == null) {
            this.stops = List.of(
                new Stop(yaw - SIDE_DEGREES, pitch, 0),
                new Stop(yaw + SIDE_DEGREES, pitch, 0),
                new Stop(yaw, pitch, 0));
        } else {
            Vec3d eye = NumenPlayer.eyePosition(companion);
            this.stops = List.of(
                new Stop(
                    Look.yawOf(at.x() - eye.x(), at.z() - eye.z()),
                    Look.pitchOf(at.x() - eye.x(), at.y() - eye.y(), at.z() - eye.z()),
                    DWELL_TICKS),
                new Stop(yaw, pitch, 0));
        }
        this.next = 0;
        this.held = -1;
    }

    public void cancel() {
        this.stops = null;
    }

    @Override
    public boolean canRun(NumenPlayer companion) {
        return this.stops != null;
    }

    @Override
    public TaskState tick(NumenPlayer companion) {
        Stop stop = this.stops.get(this.next);
        companion.look().steer(stop.yaw(), stop.pitch());
        if (this.held >= 0) {
            this.held++;
        } else if (Math.abs(MathHelper.wrapAngleTo180_float(companion.rotationYaw - stop.yaw())) < ARRIVED
            && Math.abs(companion.rotationPitch - stop.pitch()) < ARRIVED) {
            this.held = 0;
        }
        if (this.held >= stop.dwell()) {
            this.next++;
            this.held = -1;
            if (this.next == this.stops.size()) {
                this.stops = null;
                return TaskState.SUCCESS;
            }
        }
        return TaskState.RUNNING;
    }

    @Override
    public void stop(NumenPlayer companion, StopReason why) {}

    @Override
    public String name() {
        return "glance";
    }
}
