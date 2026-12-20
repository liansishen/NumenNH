package com.liansishen.numen.plugins.minecraft.pathing.api;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.world.WorldSettings;

import com.liansishen.numen.api.entity.DigTime;
import com.liansishen.numen.plugins.minecraft.pathing.plan.BodySnapshot;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Breath;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Mobility;
import com.liansishen.numen.plugins.minecraft.pathing.util.Entities17;
import com.liansishen.numen.plugins.minecraft.pathing.world.BodyStats;
import com.liansishen.numen.plugins.minecraft.pathing.world.Kinematics;

/**
 * 1.7.10 身体快照采集（无鞘翅/海龟壳/细雪/冰霜行者/水下移动效率附魔）。
 */
public final class Snapshots {

    private static final double DEFAULT_SAFE_FALL = 3.0D;
    private static final double DEFAULT_FALL_MULT = 1.0D;
    private static final int MAX_AIR_SUPPLY = 300;

    private Snapshots() {}

    public static BodySnapshot of(EntityPlayerMP body) {
        BodyStats stats = stats(body);
        DigTime.Mining mining = DigTime.Mining.of(body);
        List<ItemStack> inventory = copyInventory(body);
        WorldSettings.GameType gameMode = body.theItemInWorldManager != null
            ? body.theItemInWorldManager.getGameType()
            : WorldSettings.GameType.SURVIVAL;
        return new BodySnapshot(
            stats,
            gameMode,
            body.getHealth(),
            DEFAULT_SAFE_FALL,
            DEFAULT_FALL_MULT,
            body.getFoodStats().getFoodLevel(),
            0.0D,
            inventory,
            mining,
            breath(body),
            mobility(body));
    }

    private static List<ItemStack> copyInventory(EntityPlayerMP body) {
        ItemStack[] main = body.inventory.mainInventory;
        List<ItemStack> out = new ArrayList<>(main.length);
        for (ItemStack stack : main) {
            out.add(stack == null ? null : stack.copy());
        }
        return out;
    }

    public static Breath breath(EntityPlayerMP body) {
        double shield = body.capabilities.disableDamage ? Double.POSITIVE_INFINITY
            : remaining(body, Potion.waterBreathing);
        int respiration = EnchantmentHelper.getRespiration(body);
        return new Breath(body.getAir(), MAX_AIR_SUPPLY, respiration, shield, false);
    }

    public static Mobility mobility(EntityPlayerMP body) {
        return new Mobility(
            body.capabilities.allowFlying,
            flying(body),
            body.capabilities.getFlySpeed(),
            0,
            0,
            0);
    }

    public static boolean flying(EntityPlayerMP body) {
        return body.capabilities.isFlying;
    }

    public static double swimTicksPerBlock(EntityPlayerMP body) {
        return Kinematics.wadeTicksPerBlock(stats(body), 0.0D);
    }

    private static double remaining(EntityPlayerMP body, Potion effect) {
        PotionEffect instance = body.getActivePotionEffect(effect);
        return instance == null ? 0.0D : instance.getDuration();
    }

    public static BodyStats stats(EntityPlayerMP body) {
        PotionEffect jumpBoost = body.getActivePotionEffect(Potion.jump);
        double jumpStrength = 0.42D + (jumpBoost != null ? (jumpBoost.getAmplifier() + 1) * 0.1D : 0.0D);
        double reach = body.theItemInWorldManager != null ? body.theItemInWorldManager.getBlockReachDistance() : 4.5D;
        double stepHeight = body.stepHeight > 0.0F ? body.stepHeight : 0.5D;
        BodyStats.Dims dims = new BodyStats.Dims(
            body.width > 0.0F ? body.width : 0.6D,
            body.height > 0.0F ? body.height : 1.8D,
            body.getEyeHeight() > 0.0F ? body.getEyeHeight() : 1.62D);
        return new BodyStats(
            dims,
            stepHeight,
            jumpStrength,
            Entities17.DEFAULT_GRAVITY,
            walkingSpeed(body),
            reach,
            false,
            false);
    }

    private static double walkingSpeed(EntityPlayerMP body) {
        double value = Entities17.moveSpeed(body);
        return body.isSprinting() ? value / Kinematics.SPRINT_MULTIPLIER : value;
    }
}
