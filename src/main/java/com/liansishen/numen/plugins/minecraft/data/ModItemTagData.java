package com.liansishen.numen.plugins.minecraft.data;

import java.util.List;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;

/**
 * 1.7.10 默认食物与寻路垫路方块清单（无重力方块，排除沙/砂砾）。
 */
public final class ModItemTagData {

    private ModItemTagData() {}

    public static List<Item> defaultTameFoods() {
        return List.of(
            Items.apple,
            Items.baked_potato,
            Items.bread,
            Items.carrot,
            Items.cooked_beef,
            Items.cooked_chicken,
            Items.cooked_fished,
            Items.cooked_porkchop,
            Items.cookie,
            Items.golden_apple,
            Items.golden_carrot,
            Items.melon,
            Items.mushroom_stew,
            Items.pumpkin_pie,
            Items.potato);
    }

    public static List<Item> defaultThrowawayItems() {
        return List.of(
            Item.getItemFromBlock(Blocks.cobblestone),
            Item.getItemFromBlock(Blocks.dirt),
            Item.getItemFromBlock(Blocks.stone),
            Item.getItemFromBlock(Blocks.netherrack),
            Item.getItemFromBlock(Blocks.mossy_cobblestone),
            Item.getItemFromBlock(Blocks.grass),
            Item.getItemFromBlock(Blocks.mycelium),
            Item.getItemFromBlock(Blocks.end_stone),
            Item.getItemFromBlock(Blocks.snow),
            Item.getItemFromBlock(Blocks.planks));
    }
}
