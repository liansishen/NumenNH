package com.liansishen.numen.plugins.minecraft.pathing.plan;

import net.minecraft.block.Block;
import net.minecraft.block.BlockCommandBlock;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockIce;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.BlockSilverfish;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.FluidState17;
import com.liansishen.numen.plugins.minecraft.pathing.world.Bounds;
import com.liansishen.numen.plugins.minecraft.pathing.world.Semantics;
import com.liansishen.numen.plugins.minecraft.pathing.world.Semantics.Kind;

/**
 * 1.7.10 物理挖掘准入规则。
 */
public final class DigRules {

    private DigRules() {}

    public static Reason check(WorldView view, BodySnapshot body, BlockPos pos, BlockState17 state) {
        if (!Bounds.allowsEdit(view.border(), view, pos)) {
            return Reason.OUT_OF_BOUNDS;
        }
        if (!body.mayEdit()) {
            return Reason.EDIT_RESTRICTED;
        }
        Block block = state.getBlock();
        if (block instanceof BlockCommandBlock || (state.getDestroySpeed(view, pos) < 0 && !body.creative())) {
            return Reason.UNBREAKABLE;
        }
        if (!body.creative()) {
            if (block instanceof BlockIce && melts(view, pos)) {
                return Reason.MELTS;
            }
            if (block instanceof BlockSilverfish) {
                return Reason.INFESTED;
            }
        }
        BlockPos.Mutable at = new BlockPos.Mutable();
        at.setWithOffset(pos, Direction.UP);
        if (!state.getFluidState().isEmpty() || !view.getFluidState(at).isEmpty()) {
            return Reason.WOULD_FLOOD;
        }
        if (Semantics.is(view, at.immutable(), Kind.FALLING)) {
            return Reason.WOULD_COLLAPSE;
        }
        for (Direction side : Direction.HORIZONTAL) {
            at.setWithOffset(pos, side);
            if (flowsIn(view, at.immutable())) {
                return Reason.WOULD_FLOOD;
            }
            if (view.getBlockState(at).getBlock() instanceof BlockFalling) {
                at.move(Direction.DOWN);
                if (isFreeForFalling(view.getBlockState(at))) {
                    return Reason.WOULD_COLLAPSE;
                }
            }
        }
        return null;
    }

    private static boolean melts(WorldView view, BlockPos pos) {
        BlockState17 below = view.getBlockState(pos.below());
        return below.blocksMotion() || below.liquid();
    }

    private static boolean isFreeForFalling(BlockState17 state) {
        Block block = state.getBlock();
        if (block == Blocks.air || block == Blocks.fire) {
            return true;
        }
        Material mat = block.getMaterial();
        return mat == Material.water || mat == Material.lava;
    }

    private static boolean flowsIn(WorldView view, BlockPos neighbor) {
        BlockState17 state = view.getBlockState(neighbor);
        FluidState17 fluid = state.getFluidState();
        if (fluid.isEmpty()) {
            return false;
        }
        if (!(state.getBlock() instanceof BlockLiquid) || fluid.isSource()) {
            return true;
        }
        return !(view.getBlockState(neighbor.below()).getBlock() instanceof BlockLiquid);
    }
}
