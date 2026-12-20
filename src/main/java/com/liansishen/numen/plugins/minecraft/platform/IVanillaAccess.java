package com.liansishen.numen.plugins.minecraft.platform;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

/**
 * 1.7.10 原版成员访问接口，替代上游按平台分离的 ServiceLoader 访问器。
 */
public interface IVanillaAccess {

    IVanillaAccess INSTANCE = new com.liansishen.numen.plugins.minecraft.mixin.VanillaAccessImpl();

    int biteCountdown(EntityFishHook hook);

    int pickupDelay(EntityItem item);

    ItemStack findMatchingRecipe(InventoryCrafting grid, World world, EntityPlayer player);
}
