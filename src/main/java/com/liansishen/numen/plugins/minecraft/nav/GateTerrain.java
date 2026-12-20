package com.liansishen.numen.plugins.minecraft.nav;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;

import com.liansishen.numen.api.compat.BlockGetter17;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.permission.Action;
import com.liansishen.numen.api.permission.Gate;
import com.liansishen.numen.api.permission.Verdict;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Permit;
import com.liansishen.numen.plugins.minecraft.pathing.plan.TerrainPolicy;

/**
 * 寻路 {@link TerrainPolicy} 端口的权限层实现。
 */
record GateTerrain(Gate gate) implements TerrainPolicy {

    @Override
    public Permit judge(Change change, BlockPos pos, BlockState17 state, BlockGetter17 view) {
        Action action = action(change, pos, state);
        Verdict verdict = this.gate.judge(action, view);
        return switch (verdict.tier()) {
            case ALLOW -> Permit.ALLOW;
            case ASK -> Permit.ask(this.gate.consentItem(action, verdict));
            case DENY -> Permit.deny(verdict);
        };
    }

    static Action action(Change change, BlockPos pos, BlockState17 state) {
        return switch (change) {
            case Change.Dig ignored -> Action.breakBlock(pos, state);
            case Change.Place place -> Action.place(pos, state, itemOf(place));
        };
    }

    private static Item itemOf(Change.Place place) {
        return place.block() == Blocks.water || place.block() == Blocks.flowing_water
            ? Items.water_bucket
            : Item.getItemFromBlock(place.block());
    }
}
