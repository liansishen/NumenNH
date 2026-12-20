package com.liansishen.numen.plugins.minecraft.pathing.world;

import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.BlockLadder;
import net.minecraft.block.BlockSoulSand;
import net.minecraft.block.BlockTrapDoor;
import net.minecraft.block.BlockVine;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.util.MathHelper;

import com.liansishen.numen.api.block.Touch;
import com.liansishen.numen.api.block.Touches;
import com.liansishen.numen.api.compat.BlockGetter17;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.FluidState17;

/**
 * 1.7.10 碰撞箱之外的方块语义（水/流水/岩浆/攀爬/门/危险/塌方/易碎/步速/摩擦）。
 */
public final class Semantics {

    public enum Kind {
        WATER,
        FLOWING_WATER,
        LAVA,
        CLIMBABLE,
        DOOR,
        HAZARD,
        FALLING,
        FRAGILE,
        TRAMPLED
    }

    private static final int WATERLOGGED = 1 << 30;
    private static final int TRAPDOOR = 1 << 29;

    private static final StateTable<Integer> STATE_KINDS = new StateTable<>(Semantics::stateKinds, Touches::revision);

    private Semantics() {}

    public static boolean is(BlockGetter17 level, BlockPos pos, Kind kind) {
        return (mask(level, pos) & bit(kind)) != 0;
    }

    public static boolean isAny(BlockGetter17 level, BlockPos pos, Set<Kind> kinds) {
        return (mask(level, pos) & mask(kinds)) != 0;
    }

    public static int mask(BlockGetter17 level, BlockPos pos) {
        BlockState17 state = level.getBlockState(pos);
        if (state.isAir()) {
            return 0;
        }
        int bits = STATE_KINDS.of(state);
        if ((bits & WATERLOGGED) != 0) {
            boolean flowing = state.getFluidState().getFlow(level, pos).lengthSqr() > 0;
            bits |= bit(flowing ? Kind.FLOWING_WATER : Kind.WATER);
        }
        if ((bits & TRAPDOOR) != 0 && ladderTrapdoor(level, pos, state)) {
            bits |= bit(Kind.CLIMBABLE);
        }
        return bits & ~(WATERLOGGED | TRAPDOOR);
    }

    public static int stateMask(BlockState17 state) {
        return state.isAir() ? 0 : STATE_KINDS.of(state) & ~(WATERLOGGED | TRAPDOOR);
    }

    public static boolean wet(BlockState17 state) {
        return !state.isAir() && (STATE_KINDS.of(state) & WATERLOGGED) != 0;
    }

    public static boolean mayClimb(BlockState17 state) {
        return !state.isAir() && (STATE_KINDS.of(state) & (bit(Kind.CLIMBABLE) | TRAPDOOR)) != 0;
    }

    private static int stateKinds(BlockState17 state) {
        Block block = state.getBlock();
        int bits = 0;
        FluidState17 fluid = state.getFluidState();
        if (fluid.isWater()) {
            bits |= WATERLOGGED;
        }
        if (block instanceof BlockTrapDoor) {
            bits |= TRAPDOOR;
        }
        if (fluid.isLava()) {
            bits |= bit(Kind.LAVA);
        }
        if (block instanceof BlockLadder || block instanceof BlockVine) {
            bits |= bit(Kind.CLIMBABLE);
        }
        if (openableByHand(state)) {
            bits |= bit(Kind.DOOR);
        }
        if (block instanceof BlockFalling) {
            bits |= bit(Kind.FALLING);
        }
        for (Touch touch : Touches.of(state)) {
            bits |= bit(kindOf(touch));
        }
        return bits;
    }

    private static Kind kindOf(Touch touch) {
        return switch (touch) {
            case HURTS -> Kind.HAZARD;
            case BREAKS_UNDERFOOT -> Kind.FRAGILE;
            case BREAKS_ON_LANDING -> Kind.TRAMPLED;
        };
    }

    static long revision() {
        return Touches.revision();
    }

    public static int bit(Kind kind) {
        return 1 << kind.ordinal();
    }

    public static int mask(Set<Kind> kinds) {
        int mask = 0;
        for (Kind kind : kinds) {
            mask |= bit(kind);
        }
        return mask;
    }

    private static boolean ladderTrapdoor(BlockGetter17 level, BlockPos pos, BlockState17 trapdoor) {
        int tMeta = trapdoor.meta();
        if (!BlockTrapDoor.func_150118_d(tMeta)) {
            return false;
        }
        BlockState17 below = level.getBlockState(pos.below());
        if (!below.is(Blocks.ladder)) {
            return false;
        }
        int lMeta = below.meta();
        return switch (tMeta & 3) {
            case 0 -> lMeta == 2;
            case 1 -> lMeta == 3;
            case 2 -> lMeta == 4;
            default -> lMeta == 5;
        };
    }

    // ==================== 门 ====================

    public static boolean openableByHand(BlockState17 state) {
        Block block = state.getBlock();
        if (block instanceof BlockDoor) {
            return block.getMaterial() != Material.iron;
        }
        if (block instanceof BlockTrapDoor) {
            return block.getMaterial() != Material.iron;
        }
        return block instanceof BlockFenceGate;
    }

    public static boolean isOpen(BlockGetter17 level, BlockPos pos, BlockState17 state) {
        Block block = state.getBlock();
        if (block instanceof BlockDoor) {
            return (Boxes.doorFullMeta(level, pos.x(), pos.y(), pos.z(), state.meta()) & 4) != 0;
        }
        if (block instanceof BlockTrapDoor) {
            return BlockTrapDoor.func_150118_d(state.meta());
        }
        if (block instanceof BlockFenceGate) {
            return BlockFenceGate.isFenceGateOpen(state.meta());
        }
        return false;
    }

    public static boolean isOpenMeta(BlockState17 state) {
        Block block = state.getBlock();
        if (block instanceof BlockDoor) {
            return (state.meta() & 4) != 0;
        }
        if (block instanceof BlockTrapDoor) {
            return BlockTrapDoor.func_150118_d(state.meta());
        }
        if (block instanceof BlockFenceGate) {
            return BlockFenceGate.isFenceGateOpen(state.meta());
        }
        return false;
    }

    public static BlockState17 toggled(BlockState17 state) {
        if (!openableByHand(state)) {
            throw new IllegalArgumentException("the body cannot operate " + state);
        }
        return BlockState17.of(state.block(), state.meta() ^ 4);
    }

    // ==================== 动态碰撞 ====================

    public static boolean dynamicCollision(BlockState17 state) {
        Block block = state.getBlock();
        return block instanceof BlockDoor || block == Blocks.fence || block == Blocks.nether_brick_fence
            || block == Blocks.cobblestone_wall || block == Blocks.glass_pane || block == Blocks.iron_bars
            || block == Blocks.stained_glass_pane;
    }

    // ==================== 起跳与步速 ====================

    public static float speedFactor(BlockState17 state) {
        return state.getBlock() instanceof BlockSoulSand ? 0.4F : 1.0F;
    }

    public static float jumpFactor(BlockState17 state) {
        return 1.0F;
    }

    public static double jumpFactor(BlockGetter17 level, int x, double feetY, int z) {
        return 1.0D;
    }

    public static double speedFactor(BlockGetter17 level, int x, double feetY, int z) {
        int fy = MathHelper.floor_double(feetY);
        BlockState17 here = level.getBlockState(x, fy, z);
        float factor = speedFactor(here);
        if (here.getFluidState().isWater() || factor != 1.0F) {
            return factor;
        }
        return speedFactor(level.getBlockState(x, MathHelper.floor_double(feetY - 0.500001), z));
    }

    public static float friction(BlockState17 state) {
        float slip = state.getBlock().slipperiness;
        return slip > 0.0F ? slip : (float) Kinematics.DEFAULT_FRICTION;
    }

    // ==================== 眼睛 ====================

    public static boolean eyeInWater(BlockGetter17 level, double x, double eyeY, double z) {
        BlockPos pos = BlockPos.containing(x, eyeY, z);
        FluidState17 fluid = level.getFluidState(pos);
        return fluid.isWater() && pos.getY() + fluid.getHeight(level, pos) > eyeY;
    }

    public static boolean breathless(BlockGetter17 level, double x, double eyeY, double z) {
        return eyeInWater(level, x, eyeY, z);
    }
}
