package com.liansishen.numen.plugins.minecraft.pathing.plan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBed;
import net.minecraft.block.BlockHay;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MathHelper;
import net.minecraft.world.WorldSettings.GameType;

import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.entity.DigTime;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.plugins.minecraft.pathing.world.BodyStats;

/**
 * 1.7.10 身体快照：保留完整方法契约；背包槽位允许 {@code null}（代替 {@code ItemStack.EMPTY}）。
 */
public record BodySnapshot(BodyStats stats, GameType gameMode, float health, double safeFallDistance,
                           double fallDamageMultiplier, int foodLevel, double waterMovementEfficiency,
                           List<ItemStack> inventory, DigTime.Mining mining, Breath breath, Mobility mobility) {

    static final float HEALTH_RESERVE = 6.0F;

    public BodySnapshot {
        Objects.requireNonNull(stats, "stats");
        Objects.requireNonNull(gameMode, "gameMode");
        Objects.requireNonNull(mining, "mining");
        Objects.requireNonNull(breath, "breath");
        Objects.requireNonNull(mobility, "mobility");
        List<ItemStack> copied = new ArrayList<>(inventory.size());
        for (ItemStack stack : inventory) {
            copied.add(Stacks.isEmpty(stack) ? null : stack.copy());
        }
        inventory = Collections.unmodifiableList(copied);
    }

    public BodySnapshot afoot() {
        return new BodySnapshot(stats, gameMode, health, safeFallDistance, fallDamageMultiplier, foodLevel,
            waterMovementEfficiency, inventory, mining, breath, mobility.afoot());
    }

    public boolean creative() {
        return gameMode.isCreative();
    }

    public boolean carriesWaterBucket() {
        for (ItemStack stack : inventory) {
            if (!Stacks.isEmpty(stack) && stack.getItem() == Items.water_bucket) {
                return true;
            }
        }
        return false;
    }

    public boolean mayEdit() {
        return gameMode != GameType.ADVENTURE;
    }

    public boolean canSprint() {
        return foodLevel > 6 || creative();
    }

    public int fallDamage(double height, BlockState17 onto) {
        if (creative()) {
            return 0;
        }
        float distance = (float) height;
        float multiplier = 1.0F;
        Block block = onto.getBlock();
        if (block instanceof BlockHay) {
            multiplier = 0.2F;
        } else if (block instanceof BlockBed) {
            distance *= 0.5F;
        }
        float over = distance - (float) safeFallDistance;
        return Math.max(0, MathHelper.ceiling_double_int((double) (over * multiplier) * fallDamageMultiplier));
    }

    public boolean bears(int damage) {
        return damage <= 0 || health - damage >= HEALTH_RESERVE;
    }

    public double maxDrop(int accepted) {
        if (creative() || fallDamageMultiplier <= 0) {
            return Double.POSITIVE_INFINITY;
        }
        int damage = Math.max(0, Math.min(accepted, (int) Math.floor(health - HEALTH_RESERVE)));
        return safeFallDistance + damage / fallDamageMultiplier;
    }
}
