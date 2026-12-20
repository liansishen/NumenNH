package com.liansishen.numen.api.describe;

import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.entity.Stacks;

/**
 * 可扩展物品真实耐久读取协议：供匠魂、GT5u 等不使用原版 {@code getItemDamage/getMaxDamage} 的模组工具提供真实耐久。
 */
@FunctionalInterface
public interface ItemDurability {

    Reading read(ItemStack stack);

    record Reading(long used, long max, boolean broken) {

        public long remaining() {
            return Math.max(0L, this.max - this.used);
        }
    }

    static Reading readOf(ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return null;
        }
        for (var entry : Questions.ITEM_DURABILITY.answerers().entrySet()) {
            Reading reading;
            try {
                reading = entry.getValue().read(stack);
            } catch (RuntimeException e) {
                Constants.LOG.error(
                    "[numen] item_durability reader '{}' failed; ignored for this stack",
                    entry.getKey(),
                    e);
                continue;
            }
            if (reading != null && reading.max() > 0L) {
                return reading;
            }
        }
        return null;
    }
}
