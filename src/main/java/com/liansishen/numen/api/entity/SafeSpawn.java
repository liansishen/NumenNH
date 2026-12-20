package com.liansishen.numen.api.entity;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Vec3d;

/**
 * 为新召唤的同伴身体在锚点附近寻找安全站立点。
 */
@com.liansishen.numen.api.Internal
final class SafeSpawn {

    private static final int RANDOM_ATTEMPTS = 10;
    private static final int HORIZONTAL_RANGE = 3;
    private static final int UPWARD_SWEEP = 8;
    private static final double HALF_WIDTH = 0.3;
    private static final double HEIGHT = 1.8;

    private SafeSpawn() {}

    static Vec3d findNear(WorldServer level, Vec3d center) {
        BlockPos origin = BlockPos.of(center);
        Random random = level.rand;
        for (int i = 0; i < RANDOM_ATTEMPTS; i++) {
            int dx = random.nextInt(HORIZONTAL_RANGE * 2 + 1) - HORIZONTAL_RANGE;
            int dy = random.nextInt(3) - 1;
            int dz = random.nextInt(HORIZONTAL_RANGE * 2 + 1) - HORIZONTAL_RANGE;
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) {
                continue;
            }
            BlockPos pos = origin.offset(dx, dy, dz);
            if (isSafe(level, pos)) {
                return Vec3d.atBottomCenterOf(pos);
            }
        }
        for (int dy = -1; dy <= UPWARD_SWEEP; dy++) {
            for (int r = 0; r <= HORIZONTAL_RANGE; r++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                            continue;
                        }
                        BlockPos pos = origin.offset(dx, dy, dz);
                        if (isSafe(level, pos)) {
                            return Vec3d.atBottomCenterOf(pos);
                        }
                    }
                }
            }
        }
        return null;
    }

    private static boolean isSafe(WorldServer level, BlockPos pos) {
        if (pos.y() <= 1 || pos.y() >= level.getHeight() - 2) {
            return false;
        }
        BlockPos below = pos.below();
        if (!level.isSideSolid(below.x(), below.y(), below.z(), ForgeDirection.UP)) {
            return false;
        }
        Block footing = level.getBlock(below.x(), below.y(), below.z());
        if (footing == Blocks.cactus) {
            return false;
        }
        BlockState17 feet = BlockState17.of(level, pos);
        BlockState17 head = BlockState17.of(level, pos.above());
        if (feet.is(Blocks.fire) || head.is(Blocks.fire)) {
            return false;
        }
        if (feet.is(Blocks.lava) || feet.is(Blocks.flowing_lava)) {
            return false;
        }
        if (head.isLiquid()) {
            return false;
        }
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(
            pos.x() + 0.5 - HALF_WIDTH,
            pos.y(),
            pos.z() + 0.5 - HALF_WIDTH,
            pos.x() + 0.5 + HALF_WIDTH,
            pos.y() + HEIGHT,
            pos.z() + 0.5 + HALF_WIDTH);
        return level.func_147461_a(box).isEmpty();
    }
}
