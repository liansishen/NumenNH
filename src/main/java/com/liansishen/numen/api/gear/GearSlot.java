package com.liansishen.numen.api.gear;

import java.util.Optional;

import net.minecraft.item.ItemStack;

/**
 * 身上的一个穿戴槽位（1.7.10 空栈为 {@code null}）。
 */
public interface GearSlot {

    String name();

    ItemStack worn();

    Optional<String> refuseWear(ItemStack one);

    Optional<String> refuseRemove();

    ItemStack swap(ItemStack in);
}
