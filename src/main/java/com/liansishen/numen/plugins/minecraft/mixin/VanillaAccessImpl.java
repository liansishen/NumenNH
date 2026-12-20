package com.liansishen.numen.plugins.minecraft.mixin;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.world.World;

import com.liansishen.numen.mixin.FishingHookAccessor;
import com.liansishen.numen.plugins.minecraft.platform.IVanillaAccess;

/**
 * 1.7.10 原版私有/公开成员统一实现。
 */
public final class VanillaAccessImpl implements IVanillaAccess {

    @Override
    public int biteCountdown(EntityFishHook hook) {
        return hook == null ? 0 : ((FishingHookAccessor) (Object) hook).numen$getNibble();
    }

    @Override
    public int pickupDelay(EntityItem item) {
        return item == null ? 0 : item.delayBeforeCanPickup;
    }

    @Override
    public ItemStack findMatchingRecipe(InventoryCrafting grid, World world, EntityPlayer player) {
        return CraftingManager.getInstance().findMatchingRecipe(grid, world);
    }
}
