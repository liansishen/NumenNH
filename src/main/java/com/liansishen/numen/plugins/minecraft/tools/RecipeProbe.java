package com.liansishen.numen.plugins.minecraft.tools;

import java.util.function.Supplier;

import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;

import com.liansishen.numen.api.entity.Stacks;

/**
 * 读 1.7.10 配方表的安全口。整合包配方可能返回 null 或抛异常，统一折成 null。
 */
public final class RecipeProbe {

    private RecipeProbe() {}

    /** 展示产出。 */
    public static ItemStack resultOf(IRecipe recipe) {
        return probe(recipe::getRecipeOutput);
    }

    /** 探一次产出:null 与异常一律折成 null,调用方只看 {@link Stacks#isEmpty(ItemStack)}。 */
    public static ItemStack probe(Supplier<ItemStack> supplier) {
        try {
            ItemStack result = supplier.get();
            return Stacks.isEmpty(result) ? null : result;
        } catch (RuntimeException broken) {
            return null;
        }
    }

    /** 检查配方产出是否可读。 */
    public static boolean usableIngredients(IRecipe recipe) {
        try {
            return recipe != null && recipe.getRecipeOutput() != null;
        } catch (RuntimeException broken) {
            return false;
        }
    }
}
