package com.liansishen.numen.plugins.minecraft.pathing.api;

import java.util.EnumSet;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFarmland;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;

import com.liansishen.numen.api.block.BlockTouch;
import com.liansishen.numen.api.block.Touch;
import com.liansishen.numen.api.compat.BlockState17;

/**
 * 1.7.10 原版方块触碰语义回答者（无 {@code NodeEvaluator} / 海龟蛋 / 甜浆果 / 凋零玫瑰 / 细雪 / 营火 / 岩浆块）。
 */
public final class VanillaTouch implements BlockTouch {

    @Override
    public Set<Touch> touches(BlockState17 state) {
        Block block = state.getBlock();
        EnumSet<Touch> said = EnumSet.noneOf(Touch.class);
        if (block == Blocks.fire
            || block == Blocks.lava
            || block == Blocks.flowing_lava
            || block.getMaterial() == Material.lava
            || block == Blocks.cactus
            || block == Blocks.web
            || block == Blocks.end_portal) {
            said.add(Touch.HURTS);
        }
        if (block instanceof BlockFarmland) {
            said.add(Touch.BREAKS_ON_LANDING);
        }
        return said;
    }
}
