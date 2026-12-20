package com.liansishen.numen.plugins.minecraft.build;

import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.BlockLiquid;
import net.minecraft.init.Blocks;

import com.liansishen.numen.api.compat.BlockState17;

/**
 * 1.7.10 建造状态对账规则。
 */
public final class BuildValidity {

    private BuildValidity() {}

    public static boolean valid(BlockState17 current, BlockState17 desired) {
        if (desired == null) {
            return true;
        }
        BuildSettings settings = BuildSettings.get();
        Block cur = current.getBlock();
        Block want = desired.getBlock();
        if (cur instanceof BlockLiquid && settings.okIfWater) {
            return true;
        }
        if (cur == Blocks.air && want == Blocks.air) {
            return true;
        }
        if (cur == Blocks.air && settings.okIfAir().contains(want)) {
            return true;
        }
        if (want == Blocks.air && settings.buildIgnoreBlocks().contains(cur)) {
            return true;
        }
        if (cur != Blocks.air && settings.buildIgnoreExisting) {
            return true;
        }
        if (settings.buildValidSubstitutes().getOrDefault(want, List.of()).contains(cur)) {
            return true;
        }
        if (current.equals(desired)) {
            return true;
        }
        return sameBlockState(current, desired);
    }

    public static boolean sameBlockState(BlockState17 first, BlockState17 second) {
        if (first.getBlock() != second.getBlock()) {
            return false;
        }
        BuildSettings settings = BuildSettings.get();
        if (settings.buildIgnoreDirection || first.getBlock() instanceof BlockFenceGate) {
            return true;
        }
        return first.meta() == second.meta();
    }
}
