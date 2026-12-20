package com.liansishen.numen.plugins.minecraft.pathing.drive;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.MathHelper;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.Controls;
import com.liansishen.numen.api.entity.Controls.Key;
import com.liansishen.numen.plugins.minecraft.pathing.util.Entities17;
import com.liansishen.numen.plugins.minecraft.pathing.world.Kinematics;
import com.liansishen.numen.plugins.minecraft.pathing.world.Semantics;

/**
 * 1.7.10 水平转向与速度收脚控制器。
 */
final class Steering {

    private static final double NEAR = 0.05;
    private static final double EXACT = 0.005;
    private static final float TURN = 10.0F;

    private Steering() {}

    static boolean supported(EntityPlayerMP body) {
        return body.onGround || body.isInWater() || body.isOnLadder();
    }

    static void pass(Rig rig, double x, double z) {
        EntityPlayerMP body = rig.entity;
        Vec3d motion = Entities17.velocity(body);
        Vec3d kept = motion;
        if (supported(body) && Math.hypot(x - body.posX, z - body.posZ) >= NEAR) {
            kept = face(rig, x, z, motion);
        }
        rig.keys.press(Key.FORWARD);
        rig.keys.release(Key.BACK);
        steer(rig.keys, motion, kept.x(), kept.z());
    }

    static double nextStride(EntityPlayerMP body) {
        double yaw = Math.toRadians(body.rotationYaw);
        Vec3d motion = Entities17.velocity(body);
        double along = motion.x() * -Math.sin(yaw) + motion.z() * Math.cos(yaw);
        return along + (body.onGround ? groundAcceleration(body) : Kinematics.airAcceleration(body.isSprinting()));
    }

    static boolean stop(Rig rig, double x, double z) {
        EntityPlayerMP body = rig.entity;
        Controls keys = rig.keys;
        double dx = x - body.posX;
        double dz = z - body.posZ;
        double distance = Math.sqrt(dx * dx + dz * dz);
        Vec3d motion = Entities17.velocity(body);
        keys.release(Key.FORWARD);
        keys.release(Key.BACK);
        if (distance < EXACT) {
            steer(keys, motion, 0, 0);
            return Math.hypot(motion.x(), motion.z()) < Kinematics.REST;
        }
        Vec3d kept = supported(body) ? face(rig, x, z, motion) : motion;
        double yaw = Math.toRadians(body.rotationYaw);
        double fx = -Math.sin(yaw);
        double fz = Math.cos(yaw);
        double acceleration = acceleration(body);
        if (dx * fx + dz * fz > kept.x() * fx + kept.z() * fz + acceleration) {
            keys.press(Key.FORWARD);
            steer(keys, motion, kept.x(), kept.z());
            return false;
        }
        double reach = Math.hypot(kept.x(), kept.z()) + acceleration;
        double scale = distance <= reach ? 1 : reach / distance;
        steer(keys, motion, dx * scale, dz * scale);
        return false;
    }

    private static Vec3d face(Rig rig, double x, double z, Vec3d motion) {
        EntityPlayerMP body = rig.entity;
        float before = body.rotationYaw;
        rig.look.faceToward(x, z);
        if (Math.abs(MathHelper.wrapAngleTo180_float(body.rotationYaw - before)) < TURN) {
            return motion;
        }
        double yaw = Math.toRadians(body.rotationYaw);
        double fx = -Math.sin(yaw);
        double fz = Math.cos(yaw);
        double along = Math.max(0, motion.x() * fx + motion.z() * fz);
        return new Vec3d(along * fx, motion.y(), along * fz);
    }

    private static void steer(Controls keys, Vec3d motion, double x, double z) {
        keys.impulse(x - motion.x(), z - motion.z());
    }

    private static double acceleration(EntityPlayerMP body) {
        if (body.isInWater()) {
            return Kinematics.waterAcceleration(Entities17.moveSpeed(body), 0.0D);
        }
        return body.onGround ? groundAcceleration(body) : Kinematics.airAcceleration(body.isSprinting());
    }

    private static double groundAcceleration(EntityPlayerMP body) {
        return Kinematics.groundAcceleration(Entities17.moveSpeed(body), friction(body));
    }

    private static double friction(EntityPlayerMP body) {
        BlockPos below = BlockPos.containing(body.posX, Entities17.feetY(body) - 0.5000001, body.posZ);
        return Semantics.friction(BlockState17.of(body.worldObj, below));
    }
}
