package com.liansishen.numen.plugins.minecraft.tools;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.ShapedOreRecipe;

import org.junit.Test;

/**
 * 纯 JUnit 4 单元测试：验证 {@link RecipeBook#shapedOreDimensions} 读取 {@link ShapedOreRecipe}
 * 真实宽高（防止 1x2 木棍等配方被误摆为 2x1）以及 {@link CraftOps#matchesKey} 对 metadata 的精确匹配。
 */
public class RecipeBookTest {

    @Test
    public void shapedOreDimensionsReadsActualWidthAndHeight() {
        Item a = new Item();
        Item b = new Item();
        ItemStack out = new ItemStack(b);

        assertArrayEquals(
            new int[] { 1, 2 },
            RecipeBook.shapedOreDimensions(new ShapedOreRecipe(out, "x", "x", 'x', new ItemStack(a))));
        assertArrayEquals(
            new int[] { 2, 1 },
            RecipeBook.shapedOreDimensions(new ShapedOreRecipe(out, "xx", 'x', new ItemStack(a))));
        assertArrayEquals(
            new int[] { 2, 2 },
            RecipeBook.shapedOreDimensions(new ShapedOreRecipe(out, "xx", "xx", 'x', new ItemStack(a))));
        assertArrayEquals(
            new int[] { 2, 3 },
            RecipeBook.shapedOreDimensions(new ShapedOreRecipe(out, "xx", "x ", "x ", 'x', new ItemStack(a))));
        assertArrayEquals(
            new int[] { 3, 3 },
            RecipeBook.shapedOreDimensions(new ShapedOreRecipe(out, "xxx", " x ", " x ", 'x', new ItemStack(a))));
        assertArrayEquals(
            new int[] { 1, 3 },
            RecipeBook.shapedOreDimensions(new ShapedOreRecipe(out, "x", "x", "x", 'x', new ItemStack(a))));
    }

    @Test
    public void matchesKeyRespectsItemMetadataAndWildcard() {
        Item log = new Item();
        Item other = new Item();

        List<ItemStack> oakOnly = List.of(new ItemStack(log, 1, 0));
        List<ItemStack> spruceOnly = List.of(new ItemStack(log, 1, 1));
        List<ItemStack> anyLog = List.of(new ItemStack(log, 1, OreDictionary.WILDCARD_VALUE));

        assertTrue(CraftOps.matchesKey(oakOnly, new CraftOps.ItemKey(log, 0)));
        assertFalse(CraftOps.matchesKey(oakOnly, new CraftOps.ItemKey(log, 1)));
        assertFalse(CraftOps.matchesKey(spruceOnly, new CraftOps.ItemKey(log, 0)));
        assertTrue(CraftOps.matchesKey(spruceOnly, new CraftOps.ItemKey(log, 1)));
        assertTrue(CraftOps.matchesKey(anyLog, new CraftOps.ItemKey(log, 0)));
        assertTrue(CraftOps.matchesKey(anyLog, new CraftOps.ItemKey(log, 1)));
        assertFalse(CraftOps.matchesKey(anyLog, new CraftOps.ItemKey(other, 0)));
    }
}
