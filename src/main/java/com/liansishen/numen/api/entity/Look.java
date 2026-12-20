package com.liansishen.numen.api.entity;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;

import com.liansishen.numen.api.compat.Vec3d;

/**
 * 服务端假人的视角控制器。
 */
public final class Look {

    private final EntityPlayerMP body;
    private Neck lastNeck;

    public Look(EntityPlayerMP body) {
        this.body = body;
    }

    public void at(Vec3d point) {
        Vec3d eye = NumenPlayer.eyePosition(this.body);
        double dx = point.x() - eye.x();
        double dy = point.y() - eye.y();
        double dz = point.z() - eye.z();
        turn(yawOf(dx, dz), pitchOf(dx, dy, dz));
    }

    public void atNearest(AxisAlignedBB box) {
        Vec3d eye = NumenPlayer.eyePosition(this.body);
        at(new Vec3d(
            MathHelper.clamp_double(eye.x(), box.minX, box.maxX),
            MathHelper.clamp_double(eye.y(), box.minY, box.maxY),
            MathHelper.clamp_double(eye.z(), box.minZ, box.maxZ)));
    }

    public void turn(float yaw, float pitch) {
        rotate(yaw, MathHelper.clamp_float(pitch, -90.0F, 90.0F));
    }

    public void faceToward(double x, double z) {
        turn(yawOf(x - this.body.posX, z - this.body.posZ), 0.0F);
    }

    public void steer(float yaw, float pitch) {
        Neck next = neck().toward(yaw, pitch);
        this.lastNeck = next;
        rotate(next.yaw(), next.pitch());
    }

    public Neck neck() {
        if (this.lastNeck != null && this.lastNeck.yaw() == this.body.rotationYaw
            && this.lastNeck.pitch() == this.body.rotationPitch) {
            return this.lastNeck;
        }
        return Neck.at(this.body.rotationYaw, this.body.rotationPitch);
    }

    public static float yawOf(double dx, double dz) {
        return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
    }

    public static float pitchOf(double dx, double dy, double dz) {
        return (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
    }

    private void rotate(float yaw, float pitch) {
        this.body.prevRotationYaw = this.body.rotationYaw;
        this.body.prevRotationYawHead = this.body.rotationYawHead;
        this.body.prevRotationPitch = this.body.rotationPitch;
        this.body.rotationYaw = yaw;
        this.body.rotationYawHead = yaw;
        this.body.renderYawOffset = yaw;
        this.body.rotationPitch = pitch;
    }
}
