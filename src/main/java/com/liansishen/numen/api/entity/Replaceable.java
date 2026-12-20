package com.liansishen.numen.api.entity;

import net.minecraft.block.Block;
import net.minecraft.block.BlockSnow;
import net.minecraft.block.BlockVine;
import net.minecraft.world.IBlockAccess;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Direction;

/**
 * 1.7.10 放置替换与落点判定。
 */
public final class Replaceable {

    private Replaceable() {}

    public static boolean replaceableBy(IBlockAccess world, BlockPos pos, BlockState17 state, Block placing) {
        return state.block() != placing && displaced(world, pos, state);
    }

    public static boolean displaced(BlockState17 state) {
        if (state.isAir() || state.isLiquid()) {
            return true;
        }
        Block block = state.block();
        if (block instanceof BlockSnow) {
            return (state.meta() & 7) == 0;
        }
        if (block instanceof BlockVine) {
            return (state.meta() & 15) != 15;
        }
        return state.material().isReplaceable();
    }

    public static boolean displaced(IBlockAccess world, BlockPos pos, BlockState17 state) {
        if (state.isAir() || state.isLiquid()) {
            return true;
        }
        Block block = state.block();
        if (block instanceof BlockSnow) {
            return (state.meta() & 7) == 0;
        }
        if (block instanceof BlockVine) {
            return (state.meta() & 15) != 15;
        }
        return block.isReplaceable(world, pos.x(), pos.y(), pos.z());
    }

    public static BlockPos landing(IBlockAccess world, BlockPos clicked, Direction face, Block placing) {
        BlockState17 atClicked = BlockState17.of(world, clicked);
        if (replaceableBy(world, clicked, atClicked, placing)) {
            return clicked;
        }
        BlockPos front = clicked.relative(face);
        BlockState17 atFront = BlockState17.of(world, front);
        return replaceableBy(world, front, atFront, placing) ? front : null;
    }
}
