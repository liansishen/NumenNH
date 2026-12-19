package com.dwinovo.numen.api.entity;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.world.World;
import net.minecraftforge.common.ForgeHooks;

import com.dwinovo.numen.api.compat.BlockPos;
import com.dwinovo.numen.api.compat.BlockState17;

/**
 * 1.7.10 精确挖掘耗时计算（对齐 {@code EntityPlayer.getBreakSpeed} 与 {@code ForgeHooks.blockStrength}）。
 */
public final class DigTime {

    public record Mining(int haste, int fatigue, boolean aquaAffinity) {

        public static Mining of(EntityPlayerMP body) {
            PotionEffect hasteEff = body.getActivePotionEffect(Potion.digSpeed);
            PotionEffect fatigueEff = body.getActivePotionEffect(Potion.digSlowdown);
            return new Mining(
                hasteEff != null ? hasteEff.getAmplifier() : -1,
                fatigueEff != null ? fatigueEff.getAmplifier() : -1,
                EnchantmentHelper.getAquaAffinityModifier(body));
        }
    }

    private DigTime() {}

    public static int ticks(Mining mining, boolean creative, ItemStack tool, BlockState17 state, boolean eyeInWater,
        boolean grounded) {
        if (creative) {
            return 1;
        }
        float hardness = state.block().getBlockHardness(null, 0, 0, 0);
        return ticksForHardness(mining, tool, state, hardness, eyeInWater, grounded);
    }

    public static int ticks(World world, BlockPos pos, Mining mining, boolean creative, ItemStack tool,
        BlockState17 state, boolean eyeInWater, boolean grounded) {
        if (creative) {
            return 1;
        }
        float hardness = state.hardness(world, pos);
        return ticksForHardness(mining, tool, state, hardness, eyeInWater, grounded);
    }

    static int ticksForHardness(Mining mining, ItemStack tool, BlockState17 state, float hardness, boolean eyeInWater,
        boolean grounded) {
        if (hardness < 0.0F) {
            return Integer.MAX_VALUE;
        }
        if (hardness == 0.0F) {
            return 1;
        }
        float speed = Stacks.isEmpty(tool) ? 1.0F : tool.getItem().getDigSpeed(tool, state.block(), state.meta());
        if (speed > 1.0F && !Stacks.isEmpty(tool)) {
            int eff = EnchantmentHelper.getEnchantmentLevel(Enchantment.efficiency.effectId, tool);
            if (eff > 0) {
                speed += eff * eff + 1;
            }
        }
        if (mining.haste() >= 0) {
            speed *= 1.0F + (mining.haste() + 1) * 0.2F;
        }
        if (mining.fatigue() >= 0) {
            speed *= Math.max(0.0F, 1.0F - (mining.fatigue() + 1) * 0.2F);
        }
        if (eyeInWater && !mining.aquaAffinity()) {
            speed /= 5.0F;
        }
        if (!grounded) {
            speed /= 5.0F;
        }
        boolean canHarvest = state.material().isToolNotRequired()
            || (!Stacks.isEmpty(tool) && ForgeHooks.canToolHarvestBlock(state.block(), state.meta(), tool));
        float progress = speed / hardness / (canHarvest ? 30.0F : 100.0F);
        if (progress <= 0.0F) {
            return Integer.MAX_VALUE;
        }
        return Math.max(1, (int) Math.ceil(1.0F / progress));
    }
}
