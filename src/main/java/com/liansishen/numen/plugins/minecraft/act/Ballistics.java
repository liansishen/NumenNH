package com.liansishen.numen.plugins.minecraft.act;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import com.liansishen.numen.api.combat.Aim;
import com.liansishen.numen.api.combat.Flight;
import com.liansishen.numen.api.compat.Vec3d;

/**
 * 1.7.10 弹道瞄准求解器（弓箭抛物线与命中扫描）。
 */
public final class Ballistics {

    private record SimulationHit(double ticks, double centerDistance) {}

    private static final int MAX_SIMULATION_TICKS = 80;
    private static final double PROJECTILE_EYE_OFFSET = 0.10000000149011612;
    private static final double EPS = 1.0e-6;

    private Ballistics() {}

    public static Aim findShot(World level, Entity shooter, Entity target, Flight flight, double maxRange) {
        return switch (flight) {
            case Flight.Arc arc -> findArrowShot(
                level, shooter, target, arc.velocity(), arc.gravity(), arc.drag(),
                arc.hitboxRadius(), maxRange, arc.copiesShooterVelocity());
            case Flight.Hitscan ignored -> findHitscan(level, shooter, target, maxRange);
        };
    }

    public static Aim findHitscan(World level, Entity shooter, Entity target, double maxRange) {
        if (target == null || target.isDead || target.boundingBox == null) {
            return null;
        }
        Vec3d eye = new Vec3d(shooter.posX, shooter.posY + shooter.getEyeHeight(), shooter.posZ);
        AxisAlignedBB box = target.boundingBox;
        Vec3d center = boxCenter(box);
        if (eye.distanceToSqr(center) > maxRange * maxRange) {
            return null;
        }
        for (Vec3d point : List.of(
            center,
            new Vec3d(center.x(), box.maxY - 0.1, center.z()),
            new Vec3d(center.x(), box.minY + 0.1, center.z()))) {
            MovingObjectPosition hit = level.rayTraceBlocks(
                Vec3.createVectorHelper(eye.x(), eye.y(), eye.z()),
                Vec3.createVectorHelper(point.x(), point.y(), point.z()),
                false);
            if (hit == null || Vec3d.fromMc(hit.hitVec).distanceToSqr(eye) >= point.distanceToSqr(eye) - EPS) {
                return new Aim(point, point.subtract(eye).normalize(), 0.0);
            }
        }
        return null;
    }

    public static Aim findArrowShot(World level, Entity shooter, Entity target,
        double velocity, double gravity, double drag, double hitboxRadius,
        double maxRange, boolean copiesShooterVelocity) {
        if (velocity <= EPS || gravity < 0.0 || drag <= 0.0 || target == null || target.isDead
            || target.boundingBox == null) {
            return null;
        }
        Vec3d eye = new Vec3d(shooter.posX, shooter.posY + shooter.getEyeHeight() - PROJECTILE_EYE_OFFSET, shooter.posZ);
        Vec3d lookOrigin = new Vec3d(shooter.posX, shooter.posY + shooter.getEyeHeight(), shooter.posZ);
        AxisAlignedBB box = target.boundingBox;
        Vec3d center = boxCenter(box);
        if (eye.distanceToSqr(center) > maxRange * maxRange) {
            return null;
        }
        Vec3 view = shooter instanceof net.minecraft.entity.EntityLivingBase living
            ? living.getLook(1.0F) : shooter.getLookVec();
        Vec3d currentLook = Vec3d.fromMc(view).normalize();
        Vec3d targetVelocity = new Vec3d(target.motionX, target.motionY, target.motionZ);
        Vec3d shooterVelocity = inheritedVelocity(
            new Vec3d(shooter.motionX, shooter.motionY, shooter.motionZ),
            shooter.onGround,
            copiesShooterVelocity);

        List<Vec3d> candidates = new ArrayList<>();
        addDragAwareCandidates(candidates, eye, box, targetVelocity, velocity, gravity, drag, hitboxRadius);
        double est = clamp(eye.distanceTo(center) / velocity, 0.0, 30.0);
        AxisAlignedBB pred = offsetBox(box, targetVelocity.scale(est));
        for (Vec3d pt : sampleBox(pred)) {
            addCandidate(candidates, solveDirection(eye, pt, velocity, gravity));
        }
        candidates.sort(Comparator.comparingDouble(dir -> angleDegrees(currentLook, dir)));

        Aim best = null;
        double bestScore = Double.MAX_VALUE;
        for (Vec3d dir : candidates) {
            if (dir == null || dir.lengthSqr() < EPS) {
                continue;
            }
            dir = dir.normalize();
            SimulationHit hit = simulate(
                level, shooter, target, targetVelocity, eye,
                dir.scale(velocity).add(shooterVelocity), gravity, drag, hitboxRadius);
            if (hit == null) {
                continue;
            }
            double score = hit.centerDistance + angleDegrees(currentLook, dir) * 0.03 + hit.ticks * 0.01;
            if (score < bestScore) {
                bestScore = score;
                best = new Aim(lookOrigin.add(dir.scale(64.0)), dir, hit.ticks);
            }
        }
        return best;
    }

    public static Vec3d aimPoint(Vec3d eye, Vec3d target, double v, double g) {
        Vec3d dir = solveDirection(eye, target, v, g);
        return dir == null ? target : eye.add(dir.scale(64.0));
    }

    static Vec3d inheritedVelocity(Vec3d movement, boolean onGround, boolean copiesShooterVelocity) {
        return copiesShooterVelocity ? new Vec3d(movement.x(), onGround ? 0.0 : movement.y(), movement.z()) : Vec3d.ZERO;
    }

    static Vec3d solveDirection(Vec3d eye, Vec3d target, double velocity, double gravity) {
        double dx = target.x() - eye.x();
        double dz = target.z() - eye.z();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        if (horizontal < EPS) {
            return target.subtract(eye).normalize();
        }
        double y = target.y() - eye.y();
        double v2 = velocity * velocity;
        double root = v2 * v2 - gravity * (gravity * horizontal * horizontal + 2.0 * y * v2);
        if (root < 0.0) {
            return null;
        }
        double tanTheta = (v2 - Math.sqrt(root)) / (gravity * horizontal);
        Vec3d look = new Vec3d(target.x(), eye.y() + tanTheta * horizontal, target.z());
        Vec3d dir = look.subtract(eye);
        return dir.lengthSqr() < EPS ? null : dir.normalize();
    }

    static Vec3d directionByTime(Vec3d eye, Vec3d target, double ticks, double velocity, double gravity, double drag) {
        if (ticks <= EPS || velocity <= EPS || drag <= 0.0) {
            return null;
        }
        double rPow = Math.pow(drag, ticks);
        double resistance = drag - 1.0;
        double distTerm = rPow - 1.0;
        if (Math.abs(resistance) < EPS || Math.abs(distTerm) < EPS) {
            return null;
        }
        double hFactor = resistance / (velocity * distTerm);
        double vGrav = gravity * (rPow - drag * ticks + ticks - 1.0) / (velocity * resistance * distTerm);
        Vec3d dir = new Vec3d(
            (target.x() - eye.x()) * hFactor,
            (target.y() - eye.y()) * hFactor + vGrav,
            (target.z() - eye.z()) * hFactor);
        return allFinite(dir) ? dir : null;
    }

    public static double angleDegrees(Vec3d a, Vec3d b) {
        return Aim.angleDegrees(a, b);
    }

    private static void addDragAwareCandidates(List<Vec3d> out, Vec3d eye, AxisAlignedBB box, Vec3d targetVel,
        double velocity, double gravity, double drag, double hitboxRadius) {
        Vec3d center = boxCenter(box);
        double maxT = clamp(eye.distanceTo(center) / velocity * 1.75, 1.0, MAX_SIMULATION_TICKS);
        double lo = 0.05;
        double hi = maxT;
        DoubleUnaryOperator fn = t -> {
            Vec3d d = directionByTime(eye, center.add(targetVel.scale(t)), t, velocity, gravity, drag);
            return d == null ? Double.MAX_VALUE : Math.abs(d.length() - 1.0);
        };
        while (hi - lo > 1.0e-4) {
            double mid = (lo + hi) * 0.5;
            if (fn.applyAsDouble((lo + mid) * 0.5) < fn.applyAsDouble((mid + hi) * 0.5)) {
                hi = mid;
            } else {
                lo = mid;
            }
        }
        double t = (lo + hi) * 0.5;
        if (fn.applyAsDouble(t) > 0.1) {
            return;
        }
        double rt = Math.max(1.0, Math.rint(t));
        AxisAlignedBB pred = offsetBox(box, targetVel.scale(t)).expand(hitboxRadius, hitboxRadius, hitboxRadius);
        for (Vec3d pt : sampleBox(pred)) {
            addDirection(out, eye, pt, t, velocity, gravity, drag);
            addDirection(out, eye, pt, rt, velocity, gravity, drag);
        }
    }

    private static void addDirection(List<Vec3d> out, Vec3d eye, Vec3d pt, double t, double v, double g, double drag) {
        Vec3d d = directionByTime(eye, pt, t, v, g, drag);
        if (d != null && d.length() >= EPS && Math.abs(d.length() - 1.0) <= 0.15) {
            addCandidate(out, d.normalize());
        }
    }

    private static void addCandidate(List<Vec3d> out, Vec3d dir) {
        if (dir == null || dir.lengthSqr() < EPS || !allFinite(dir)) {
            return;
        }
        Vec3d norm = dir.normalize();
        for (Vec3d e : out) {
            if (angleDegrees(e, norm) < 0.05) {
                return;
            }
        }
        out.add(norm);
    }

    @SuppressWarnings("unchecked")
    private static SimulationHit simulate(World level, Entity shooter, Entity target, Vec3d targetVel,
        Vec3d start, Vec3d initVel, double gravity, double drag, double hitboxRadius) {
        Vec3d pos = start;
        Vec3d vel = initVel;
        for (int tick = 1; tick <= MAX_SIMULATION_TICKS; tick++) {
            Vec3d next = pos.add(vel);
            AxisAlignedBB base = offsetBox(target.boundingBox, targetVel.scale(tick));
            AxisAlignedBB tBox = base.expand(hitboxRadius, hitboxRadius, hitboxRadius);
            Vec3 a = Vec3.createVectorHelper(pos.x(), pos.y(), pos.z());
            Vec3 b = Vec3.createVectorHelper(next.x(), next.y(), next.z());
            MovingObjectPosition tHit = tBox.calculateIntercept(a, b);
            double tDist = tHit != null && tHit.hitVec != null ? Vec3d.fromMc(tHit.hitVec).distanceToSqr(pos) : Double.MAX_VALUE;
            MovingObjectPosition bHit = level.rayTraceBlocks(a, b, false);
            double bDist = bHit != null && bHit.hitVec != null ? Vec3d.fromMc(bHit.hitVec).distanceToSqr(pos) : Double.MAX_VALUE;

            double oDist = Double.MAX_VALUE;
            AxisAlignedBB sweep = AxisAlignedBB.getBoundingBox(
                Math.min(pos.x(), next.x()) - hitboxRadius - 0.5,
                Math.min(pos.y(), next.y()) - hitboxRadius - 0.5,
                Math.min(pos.z(), next.z()) - hitboxRadius - 0.5,
                Math.max(pos.x(), next.x()) + hitboxRadius + 0.5,
                Math.max(pos.y(), next.y()) + hitboxRadius + 0.5,
                Math.max(pos.z(), next.z()) + hitboxRadius + 0.5);
            List<Entity> others = level.getEntitiesWithinAABBExcludingEntity(shooter, sweep);
            for (Entity other : others) {
                if (other == target || other.isDead || !other.canBeCollidedWith() || other.boundingBox == null) {
                    continue;
                }
                MovingObjectPosition oHit = other.boundingBox.expand(0.3, 0.3, 0.3).calculateIntercept(a, b);
                if (oHit != null && oHit.hitVec != null) {
                    oDist = Math.min(oDist, Vec3d.fromMc(oHit.hitVec).distanceToSqr(pos));
                }
            }
            if (tHit != null && tDist <= bDist + EPS && tDist <= oDist + EPS) {
                return new SimulationHit(tick, distToSeg(boxCenter(base), pos, next));
            }
            if (bDist < Double.MAX_VALUE || oDist < Double.MAX_VALUE) {
                return null;
            }
            pos = next;
            vel = vel.scale(drag).add(0.0, -gravity, 0.0);
        }
        return null;
    }

    private static double distToSeg(Vec3d p, Vec3d a, Vec3d b) {
        Vec3d seg = b.subtract(a);
        double len2 = seg.lengthSqr();
        if (len2 < EPS) {
            return p.distanceTo(a);
        }
        double t = clamp(p.subtract(a).dot(seg) / len2, 0.0, 1.0);
        return p.distanceTo(a.add(seg.scale(t)));
    }

    private static List<Vec3d> sampleBox(AxisAlignedBB box) {
        double[] xs = axisSamples(box.minX, box.maxX);
        double[] ys = axisSamples(box.minY, box.maxY);
        double[] zs = axisSamples(box.minZ, box.maxZ);
        List<Vec3d> out = new ArrayList<>(xs.length * ys.length * zs.length);
        for (double x : xs) {
            for (double y : ys) {
                for (double z : zs) {
                    out.add(new Vec3d(x, y, z));
                }
            }
        }
        return out;
    }

    private static double[] axisSamples(double min, double max) {
        double size = max - min;
        if (size <= 0.2) {
            return new double[] { (min + max) * 0.5 };
        }
        double inset = Math.min(0.15, size * 0.25);
        return new double[] { (min + max) * 0.5, min + inset, max - inset };
    }

    private static AxisAlignedBB offsetBox(AxisAlignedBB box, Vec3d delta) {
        return box.getOffsetBoundingBox(delta.x(), delta.y(), delta.z());
    }

    private static Vec3d boxCenter(AxisAlignedBB box) {
        return new Vec3d((box.minX + box.maxX) * 0.5, (box.minY + box.maxY) * 0.5, (box.minZ + box.maxZ) * 0.5);
    }

    private static boolean allFinite(Vec3d v) {
        return Double.isFinite(v.x()) && Double.isFinite(v.y()) && Double.isFinite(v.z());
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
