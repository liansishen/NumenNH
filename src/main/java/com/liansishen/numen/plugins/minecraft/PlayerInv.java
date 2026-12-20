package com.liansishen.numen.plugins.minecraft;

import java.util.function.Predicate;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.entity.Stacks;

/**
 * 1.7.10 {@link InventoryPlayer} 统一数量统计与添加助手。
 */
public final class PlayerInv {

    /** 建造与背包可用格数：快捷栏 (0..8) + 主背包 (9..35)，不含盔甲槽。 */
    public static final int BUILDABLE_SLOTS = 36;

    private PlayerInv() {}

    public static int count(InventoryPlayer inv, Item item) {
        int n = 0;
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!Stacks.isEmpty(s) && s.getItem() == item) {
                n += s.stackSize;
            }
        }
        return n;
    }

    public static int carriedCount(InventoryPlayer inv, Item item) {
        return carriedCount(inv, s -> s.getItem() == item);
    }

    public static int carriedCount(InventoryPlayer inv, Predicate<ItemStack> which) {
        int n = 0;
        int limit = Math.min(BUILDABLE_SLOTS, inv.mainInventory.length);
        for (int i = 0; i < limit; i++) {
            ItemStack s = inv.mainInventory[i];
            if (!Stacks.isEmpty(s) && which.test(s)) {
                n += s.stackSize;
            }
        }
        return n;
    }

    public static int buildableCount(InventoryPlayer inv, Item item) {
        return carriedCount(inv, item);
    }

    public static ItemStack add(InventoryPlayer inv, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return null;
        }
        inv.addItemStackToInventory(stack);
        return stack.stackSize <= 0 ? null : stack;
    }
}
