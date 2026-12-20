package com.liansishen.numen.plugins.minecraft.combat;

import java.util.Collection;

import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.entity.Stacks;
import com.google.common.collect.Multimap;

/**
 * 1.7.10 武器相对伤害评分（基于 {@link ItemStack#getAttributeModifiers()} 与 {@link EnchantmentHelper#func_152377_a}）。
 */
public final class WeaponDamage {

    private WeaponDamage() {}

    public static double against(EntityPlayer attacker, Entity target, ItemStack weapon) {
        if (Stacks.isEmpty(weapon)) {
            return 0.0;
        }
        double base = flatAttackDamage(weapon);
        if (base <= 0.0) {
            return 0.0;
        }
        float bonus = 0.0F;
        if (target instanceof EntityLivingBase living) {
            bonus = EnchantmentHelper.func_152377_a(weapon, living.getCreatureAttribute());
        }
        return base + bonus;
    }

    @SuppressWarnings("unchecked")
    public static double flatAttackDamage(ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return 0.0;
        }
        Multimap<String, AttributeModifier> map = stack.getAttributeModifiers();
        if (map == null) {
            return 0.0;
        }
        String key = SharedMonsterAttributes.attackDamage.getAttributeUnlocalizedName();
        Collection<AttributeModifier> mods = map.get(key);
        double damage = 0.0;
        if (mods != null) {
            for (AttributeModifier mod : mods) {
                if (mod.getOperation() == 0) {
                    damage += mod.getAmount();
                }
            }
        }
        return damage;
    }
}
