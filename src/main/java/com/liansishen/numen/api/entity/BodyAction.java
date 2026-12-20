package com.liansishen.numen.api.entity;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/**
 * 身体为移动/交互做的一个状态变更动作。
 */
public sealed interface BodyAction {

    record Held(ItemStack stack, int from, int to) implements BodyAction {

        public Item item() {
            return this.stack == null ? null : this.stack.getItem();
        }
    }

    record Conjured(Item item, int to) implements BodyAction {}
}
