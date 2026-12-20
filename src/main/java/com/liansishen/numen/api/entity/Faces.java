package com.liansishen.numen.api.entity;

import net.minecraft.block.Block;
import net.minecraft.world.IBlockAccess;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.Vec3d;

/**
 * 1.7.10 纯几何面选择与点击点计算。
 */
public final class Faces {

    private Faces() {}

    public record Face(BlockPos clicked, Direction side) {}

    public static Direction toward(IBlockAccess world, Vec3d eye, BlockPos pos) {
        Direction best = null;
        boolean bestOpen = false;
        double bestBeyond = Double.NEGATIVE_INFINITY;
        BlockPos.Mutable front = new BlockPos.Mutable();
        for (Direction side : Direction.VALUES) {
            double beyond = (eye.x() - pos.x() - 0.5) * side.stepX() + (eye.y() - pos.y() - 0.5) * side.stepY()
                + (eye.z() - pos.z() - 0.5) * side.stepZ() - 0.5;
            front.setWithOffset(pos, side);
            BlockState17 neighbor = BlockState17.of(world, front.x(), front.y(), front.z());
            boolean open = beyond > 0 && !neighbor.block().isOpaqueCube();
            if (best == null || (open && !bestOpen) || (open == bestOpen && beyond > bestBeyond)) {
                best = side;
                bestOpen = open;
                bestBeyond = beyond;
            }
        }
        return best;
    }

    public static Face against(IBlockAccess world, BlockPos target, Block placing) {
        Direction dir = neighbor(world, target, placing);
        return dir == null ? null : new Face(target.relative(dir), dir.opposite());
    }

    public static boolean anyAgainst(IBlockAccess world, BlockPos target, Block placing) {
        return neighbor(world, target, placing) != null;
    }

    private static Direction neighbor(IBlockAccess world, BlockPos target, Block placing) {
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (Direction dir : Direction.VALUES) {
            pos.setWithOffset(target, dir);
            BlockState17 state = BlockState17.of(world, pos.x(), pos.y(), pos.z());
            if (!state.isAir() && !state.isLiquid() && !Replaceable.replaceableBy(world, pos.immutable(), state, placing)) {
                return dir;
            }
        }
        return null;
    }

    public static Vec3d point(IBlockAccess world, BlockPos blockPos, Direction face) {
        BlockState17 state = BlockState17.of(world, blockPos);
        Block block = state.block();
        if (state.isAir() || state.isLiquid() || block.isOpaqueCube()) {
            return unitFaceCenter(blockPos, face);
        }
        block.setBlockBoundsBasedOnState(world, blockPos.x(), blockPos.y(), blockPos.z());
        double minX = block.getBlockBoundsMinX();
        double minY = block.getBlockBoundsMinY();
        double minZ = block.getBlockBoundsMinZ();
        double maxX = block.getBlockBoundsMaxX();
        double maxY = block.getBlockBoundsMaxY();
        double maxZ = block.getBlockBoundsMaxZ();
        if (minX >= maxX || minY >= maxY || minZ >= maxZ) {
            return unitFaceCenter(blockPos, face);
        }
        double cx = (minX + maxX) * 0.5;
        double cy = (minY + maxY) * 0.5;
        double cz = (minZ + maxZ) * 0.5;
        double x = face == Direction.WEST ? minX : face == Direction.EAST ? maxX : cx;
        double y = face == Direction.DOWN ? minY : face == Direction.UP ? maxY : cy;
        double z = face == Direction.NORTH ? minZ : face == Direction.SOUTH ? maxZ : cz;
        return new Vec3d(blockPos.x() + x, blockPos.y() + y, blockPos.z() + z);
    }

    private static Vec3d unitFaceCenter(BlockPos blockPos, Direction face) {
        boolean positive = face.axisDirection() == Direction.AxisDirection.POSITIVE;
        double flat = positive ? 1.0 : 0.0;
        return switch (face.axis()) {
            case X -> new Vec3d(blockPos.x() + flat, blockPos.y() + 0.5, blockPos.z() + 0.5);
            case Y -> new Vec3d(blockPos.x() + 0.5, blockPos.y() + flat, blockPos.z() + 0.5);
            case Z -> new Vec3d(blockPos.x() + 0.5, blockPos.y() + 0.5, blockPos.z() + flat);
        };
    }
}
