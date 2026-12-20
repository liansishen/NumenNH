package com.liansishen.numen.plugins.minecraft.tools.inventory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.knowledge.ItemFacts;

/**
 * 1.7.10 物品静态知识（基于 {@link ItemFood} 与 Forge {@link OreDictionary}）。
 */
public final class VanillaKnowledge {

    private VanillaKnowledge() {}

    public static ItemFacts facts(Item item) {
        ItemStack stack = new ItemStack(item);
        Optional<ItemFacts.Food> food = Optional.empty();
        if (item instanceof ItemFood itemFood) {
            int nutrition = itemFood.func_150905_g(stack);
            float satMod = itemFood.func_150906_h(stack);
            food = Optional.of(new ItemFacts.Food(nutrition, Math.round(nutrition * satMod * 200.0) / 100.0, false));
        }
        List<String> tags = new ArrayList<>();
        try {
            for (int id : OreDictionary.getOreIDs(stack)) {
                tags.add("oredict:" + OreDictionary.getOreName(id));
            }
            Collections.sort(tags);
        } catch (RuntimeException ignored) {}
        return new ItemFacts(
            McRegistries.itemId(item),
            item.getItemStackLimit(stack),
            item.isDamageable() ? Optional.of(item.getMaxDamage()) : Optional.empty(),
            food,
            item instanceof ItemBlock block ? Optional.of(McRegistries.blockId(block.field_150939_a)) : Optional.empty(),
            tags);
    }
}
