package com.liansishen.numen.api.entity;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.Vec3d;

/**
 * 1.7.10 视线追踪（3D Amanatides-Woo DDA），区分软遮挡与硬遮挡。
 */
public final class Sight {

    private static final double INSET = 0.02;
    private static final double THROUGH = 0.1;

    private Sight() {}

    public record Trace(boolean reached, List<BlockPos> hard, List<BlockPos> soft) {

        public boolean clear() {
            return this.reached && this.hard.isEmpty() && this.soft.isEmpty();
        }
    }

    public static boolean soft(IBlockAccess world, BlockPos pos, BlockState17 state) {
        return Replaceable.displaced(world, pos, state);
    }

    public static Trace trace(World world, Vec3d eye, Vec3d point, BlockPos target) {
        double dx = point.x() - eye.x();
        double dy = point.y() - eye.y();
        double dz = point.z() - eye.z();
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double ux = 0;
        double uy = 0;
        double uz = 0;
        if (length >= 1.0E-5) {
            ux = dx / length;
            uy = dy / length;
            uz = dz / length;
        }
        Vec3d through = new Vec3d(point.x() + ux * THROUGH, point.y() + uy * THROUGH, point.z() + uz * THROUGH);
        return traverse(world, eye, through, target);
    }

    public static List<Vec3d> faces(IBlockAccess world, Vec3d eye, BlockPos target) {
        List<Vec3d> out = new ArrayList<>(3);
        for (Direction side : Direction.VALUES) {
            Vec3d onFace = Faces.point(world, target, side);
            if (facing(eye.x(), eye.y(), eye.z(), onFace.x(), onFace.y(), onFace.z(), side)) {
                out.add(inset(onFace, side));
            }
        }
        return out;
    }

    public static boolean clickable(IBlockAccess world, BlockPos pos) {
        BlockState17 state = BlockState17.of(world, pos);
        return !state.isAir() && !state.isLiquid();
    }

    private static Trace traverse(World world, Vec3d eye, Vec3d through, BlockPos target) {
        int x = MathHelper.floor_double(eye.x());
        int y = MathHelper.floor_double(eye.y());
        int z = MathHelper.floor_double(eye.z());
        int endX = MathHelper.floor_double(through.x());
        int endY = MathHelper.floor_double(through.y());
        int endZ = MathHelper.floor_double(through.z());

        double dirX = through.x() - eye.x();
        double dirY = through.y() - eye.y();
        double dirZ = through.z() - eye.z();

        int stepX = dirX > 0 ? 1 : (dirX < 0 ? -1 : 0);
        int stepY = dirY > 0 ? 1 : (dirY < 0 ? -1 : 0);
        int stepZ = dirZ > 0 ? 1 : (dirZ < 0 ? -1 : 0);

        double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dirX);
        double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dirY);
        double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dirZ);

        double tMaxX = initialTMax(eye.x(), x, dirX, stepX);
        double tMaxY = initialTMax(eye.y(), y, dirY, stepY);
        double tMaxZ = initialTMax(eye.z(), z, dirZ, stepZ);

        List<BlockPos> hard = new ArrayList<>();
        List<BlockPos> soft = new ArrayList<>();
        boolean reached = false;

        int guard = 0;
        while (guard++ < 1024) {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState17 state = BlockState17.of(world, x, y, z);
            boolean isTarget = pos.equals(target);
            if (!state.isAir() && !state.isLiquid()) {
                Direction hitFace = hitBlock(world, pos, state, eye, through);
                if (hitFace != null) {
                    if (isTarget) {
                        reached = true;
                        break;
                    }
                    if (soft(world, pos, state)) {
                        soft.add(pos);
                    } else {
                        hard.add(pos);
                    }
                }
            }
            if (x == endX && y == endY && z == endZ) {
                break;
            }
            if (tMaxX <= tMaxY && tMaxX <= tMaxZ) {
                x += stepX;
                tMaxX += tDeltaX;
            } else if (tMaxY <= tMaxZ) {
                y += stepY;
                tMaxY += tDeltaY;
            } else {
                z += stepZ;
                tMaxZ += tDeltaZ;
            }
        }
        return new Trace(reached, List.copyOf(hard), List.copyOf(soft));
    }

    private static double initialTMax(double start, int cell, double dir, int step) {
        if (step == 0) {
            return Double.POSITIVE_INFINITY;
        }
        double nextBoundary = step > 0 ? cell + 1.0 : cell;
        return (nextBoundary - start) / dir;
    }

    private static Direction hitBlock(World world, BlockPos pos, BlockState17 state, Vec3d eye, Vec3d through) {
        Block block = state.block();
        if (block.isOpaqueCube()) {
            return clipUnit(pos.x(), pos.y(), pos.z(), eye, through);
        }
        MovingObjectPosition mop = block.collisionRayTrace(world, pos.x(), pos.y(), pos.z(), eye.toMc(),
            through.toMc());
        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            return null;
        }
        return Direction.fromIndex(mop.sideHit);
    }

    private static Direction clipUnit(int px, int py, int pz, Vec3d eye, Vec3d through) {
        double dx = through.x() - eye.x();
        double dy = through.y() - eye.y();
        double dz = through.z() - eye.z();
        if (dx * dx + dy * dy + dz * dz < 1.0E-7) {
            return null;
        }
        if (within(eye.x() + dx * 0.001 - px) && within(eye.y() + dy * 0.001 - py)
            && within(eye.z() + dz * 0.001 - pz)) {
            return Direction.getNearest(dx, dy, dz).opposite();
        }
        Direction face = null;
        double nearest = 1.0;
        if (dx > 1.0E-7) {
            double t = along(px, eye.x(), dx, eye.y(), dy, py, eye.z(), dz, pz, nearest);
            if (t < nearest) {
                nearest = t;
                face = Direction.WEST;
            }
        } else if (dx < -1.0E-7) {
            double t = along(px + 1.0, eye.x(), dx, eye.y(), dy, py, eye.z(), dz, pz, nearest);
            if (t < nearest) {
                nearest = t;
                face = Direction.EAST;
            }
        }
        if (dy > 1.0E-7) {
            double t = along(py, eye.y(), dy, eye.z(), dz, pz, eye.x(), dx, px, nearest);
            if (t < nearest) {
                nearest = t;
                face = Direction.DOWN;
            }
        } else if (dy < -1.0E-7) {
            double t = along(py + 1.0, eye.y(), dy, eye.z(), dz, pz, eye.x(), dx, px, nearest);
            if (t < nearest) {
                nearest = t;
                face = Direction.UP;
            }
        }
        if (dz > 1.0E-7) {
            double t = along(pz, eye.z(), dz, eye.x(), dx, px, eye.y(), dy, py, nearest);
            if (t < nearest) {
                face = Direction.NORTH;
            }
        } else if (dz < -1.0E-7) {
            double t = along(pz + 1.0, eye.z(), dz, eye.x(), dx, px, eye.y(), dy, py, nearest);
            if (t < nearest) {
                face = Direction.SOUTH;
            }
        }
        return face;
    }

    private static boolean within(double local) {
        return MathHelper.floor_double(local) == 0;
    }

    private static double along(double plane, double start, double delta, double startA, double deltaA, double minA,
        double startB, double deltaB, double minB, double nearest) {
        double t = (plane - start) / delta;
        double a = startA + t * deltaA;
        double b = startB + t * deltaB;
        return 0.0 < t && t < nearest && minA - 1.0E-7 < a && a < minA + 1.0 + 1.0E-7 && minB - 1.0E-7 < b
            && b < minB + 1.0 + 1.0E-7 ? t : nearest;
    }

    private static Vec3d inset(Vec3d onFace, Direction side) {
        return new Vec3d(
            onFace.x() - side.stepX() * INSET,
            onFace.y() - side.stepY() * INSET,
            onFace.z() - side.stepZ() * INSET);
    }

    private static boolean facing(double ex, double ey, double ez, double px, double py, double pz, Direction side) {
        return (ex - px) * side.stepX() + (ey - py) * side.stepY() + (ez - pz) * side.stepZ() > 1.0E-4;
    }
}
