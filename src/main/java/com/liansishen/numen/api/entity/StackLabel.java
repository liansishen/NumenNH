package com.liansishen.numen.api.entity;

import java.util.Map;

import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.describe.AnswerText;
import com.liansishen.numen.api.describe.Descriptions;

/**
 * 一叠物品给模型看的短话：{@code modid:name[@meta]{...}}。
 */
public final class StackLabel {

    private StackLabel() {}

    public static Map<String, Object> answers(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return Map.of();
        }
        return Descriptions.of(Questions.ITEM, her, stack);
    }

    public static String of(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return McRegistries.AIR_ID;
        }
        return AnswerText.of(McRegistries.itemKey(stack), answers(her, stack));
    }

    public static String brief(NumenPlayer her, ItemStack stack) {
        return brief(stack, answers(her, stack));
    }

    public static String brief(ItemStack stack, Map<String, Object> answers) {
        if (Stacks.isEmpty(stack)) {
            return "air";
        }
        String key = McRegistries.itemKey(stack);
        int colon = key.indexOf(':');
        return AnswerText.of(colon >= 0 ? key.substring(colon + 1) : key, answers);
    }
}
