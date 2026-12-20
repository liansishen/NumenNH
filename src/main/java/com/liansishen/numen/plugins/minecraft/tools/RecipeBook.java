package com.liansishen.numen.plugins.minecraft.tools;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.FurnaceRecipes;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.ShapedRecipes;
import net.minecraft.item.crafting.ShapelessRecipes;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.oredict.ShapelessOreRecipe;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.knowledge.Recipe;
import com.liansishen.numen.api.knowledge.RecipePage;

/**
 * 1.7.10 配方书（{@link CraftingManager} + {@link FurnaceRecipes} + Forge OreDict 配方）。
 */
public final class RecipeBook {

    public static final int MAX_RECIPES = 40;
    private static final int MAX_LISTED_ITEMS = 8;
    private static final Field ORE_WIDTH = findField(ShapedOreRecipe.class, "width");
    private static final Field ORE_HEIGHT = findField(ShapedOreRecipe.class, "height");

    record IndexedCrafting(String id, IRecipe recipe, ItemStack output, int width, int height,
        List<List<ItemStack>> slots) {}

    private RecipeBook() {}

    public static RecipePage recipesFor(Item target, NumenPlayer self) {
        return collect(self, r -> r.output.getItem() == target, out -> out.getItem() == target, (in, out) -> out.getItem() == target);
    }

    public static RecipePage usesOf(Item input, NumenPlayer self) {
        ItemStack probe = new ItemStack(input);
        return collect(
            self,
            r -> r.slots.stream().anyMatch(alts -> matchesAny(alts, probe)),
            out -> false,
            (in, out) -> matchesStack(in, probe));
    }

    static List<IndexedCrafting> allCrafting() {
        List<IndexedCrafting> out = new ArrayList<>();
        @SuppressWarnings("unchecked")
        List<IRecipe> list = CraftingManager.getInstance().getRecipeList();
        int idx = 0;
        for (IRecipe raw : list) {
            idx++;
            if (raw == null) {
                continue;
            }
            ItemStack result = raw.getRecipeOutput();
            if (Stacks.isEmpty(result)) {
                continue;
            }
            IndexedCrafting parsed = parse(raw, result, idx);
            if (parsed != null) {
                out.add(parsed);
            }
        }
        return out;
    }

    static IndexedCrafting findCraftingById(String id) {
        if (id == null) {
            return null;
        }
        for (IndexedCrafting ic : allCrafting()) {
            if (ic.id.equals(id)) {
                return ic;
            }
        }
        return null;
    }

    private static IndexedCrafting parse(IRecipe raw, ItemStack result, int idx) {
        String outId = pathOf(McRegistries.itemId(result.getItem()));
        String id = "minecraft:craft/" + outId + "/" + idx;
        if (raw instanceof ShapedRecipes s) {
            List<List<ItemStack>> slots = new ArrayList<>(s.recipeItems.length);
            for (ItemStack it : s.recipeItems) {
                slots.add(Stacks.isEmpty(it) ? List.of() : List.of(it));
            }
            return new IndexedCrafting(id, raw, result, s.recipeWidth, s.recipeHeight, slots);
        }
        if (raw instanceof ShapelessRecipes sl) {
            List<List<ItemStack>> slots = new ArrayList<>();
            for (Object obj : sl.recipeItems) {
                if (obj instanceof ItemStack it && !Stacks.isEmpty(it)) {
                    slots.add(List.of(it));
                }
            }
            return new IndexedCrafting(id, raw, result, 0, 0, slots);
        }
        if (raw instanceof ShapedOreRecipe so) {
            Object[] inputs = so.getInput();
            List<List<ItemStack>> slots = new ArrayList<>(inputs.length);
            for (Object obj : inputs) {
                slots.add(expandInput(obj));
            }
            int[] dims = shapedOreDimensions(so);
            return new IndexedCrafting(id, raw, result, dims[0], dims[1], slots);
        }
        if (raw instanceof ShapelessOreRecipe slo) {
            List<List<ItemStack>> slots = new ArrayList<>();
            for (Object obj : slo.getInput()) {
                List<ItemStack> expanded = expandInput(obj);
                if (!expanded.isEmpty()) {
                    slots.add(expanded);
                }
            }
            return new IndexedCrafting(id, raw, result, 0, 0, slots);
        }
        return null;
    }

    static int[] shapedOreDimensions(ShapedOreRecipe so) {
        Object[] inputs = so.getInput();
        int size = inputs == null ? 0 : inputs.length;
        if (ORE_WIDTH != null && ORE_HEIGHT != null) {
            try {
                int w = ORE_WIDTH.getInt(so);
                int h = ORE_HEIGHT.getInt(so);
                if (w > 0 && h > 0 && w * h == size) {
                    return new int[] { w, h };
                }
            } catch (IllegalAccessException ignored) {
            }
        }
        int w = size <= 4 ? 2 : 3;
        int h = size == 0 ? 0 : (size + w - 1) / w;
        return new int[] { w, h };
    }

    private static Field findField(Class<?> type, String name) {
        try {
            Field f = type.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (NoSuchFieldException | SecurityException ignored) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<ItemStack> expandInput(Object obj) {
        if (obj == null) {
            return List.of();
        }
        if (obj instanceof ItemStack st) {
            return Stacks.isEmpty(st) ? List.of() : List.of(st);
        }
        if (obj instanceof List<?> list) {
            List<ItemStack> out = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof ItemStack st && !Stacks.isEmpty(st)) {
                    out.add(st);
                }
            }
            return out;
        }
        return List.of();
    }

    static boolean matchesAny(List<ItemStack> alts, ItemStack candidate) {
        for (ItemStack alt : alts) {
            if (matchesStack(alt, candidate)) {
                return true;
            }
        }
        return false;
    }

    static boolean matchesStack(ItemStack req, ItemStack candidate) {
        if (Stacks.isEmpty(req) || Stacks.isEmpty(candidate)) {
            return false;
        }
        if (req.getItem() != candidate.getItem()) {
            return false;
        }
        int reqMeta = req.getItemDamage();
        return reqMeta == OreDictionary.WILDCARD_VALUE || reqMeta == candidate.getItemDamage();
    }

    static String describeAlternatives(List<ItemStack> alts) {
        if (alts == null || alts.isEmpty()) {
            return "empty";
        }
        if (alts.size() == 1) {
            ItemStack only = alts.get(0);
            String base = McRegistries.itemId(only.getItem());
            int meta = only.getItemDamage();
            return (meta > 0 && meta != OreDictionary.WILDCARD_VALUE) ? base + "@" + meta : base;
        }
        List<String> names = new ArrayList<>();
        int shown = Math.min(MAX_LISTED_ITEMS, alts.size());
        for (int i = 0; i < shown; i++) {
            String n = pathOf(McRegistries.itemId(alts.get(i).getItem()));
            if (!names.contains(n)) {
                names.add(n);
            }
        }
        String suffix = alts.size() > MAX_LISTED_ITEMS ? ", +" + (alts.size() - MAX_LISTED_ITEMS) : "";
        return "any[" + String.join(", ", names) + suffix + "]";
    }

    private static RecipePage collect(NumenPlayer self, Predicate<IndexedCrafting> craftPred,
        Predicate<ItemStack> ignoredOut, java.util.function.BiPredicate<ItemStack, ItemStack> smeltPred) {
        List<Recipe> out = new ArrayList<>();
        int omitted = 0;
        Map<CraftOps.ItemKey, Integer> pool = CraftOps.poolOf(self.inventoryContainer, self);
        for (IndexedCrafting ic : allCrafting()) {
            if (!craftPred.test(ic)) {
                continue;
            }
            if (out.size() >= MAX_RECIPES) {
                omitted++;
                continue;
            }
            out.add(CraftOps.toRecipe(ic, pool));
        }
        @SuppressWarnings("unchecked")
        Map<ItemStack, ItemStack> smelting = FurnaceRecipes.smelting().getSmeltingList();
        for (Map.Entry<ItemStack, ItemStack> e : smelting.entrySet()) {
            ItemStack in = e.getKey();
            ItemStack res = e.getValue();
            if (Stacks.isEmpty(in) || Stacks.isEmpty(res) || !smeltPred.test(in, res)) {
                continue;
            }
            if (out.size() >= MAX_RECIPES) {
                omitted++;
                continue;
            }
            String inId = McRegistries.itemId(in.getItem());
            String resId = McRegistries.itemId(res.getItem());
            out.add(
                new Recipe(
                    Optional.of("minecraft:smelt/" + pathOf(inId)),
                    "minecraft:smelting",
                    Optional.empty(),
                    resId,
                    res.stackSize,
                    List.of(),
                    List.of(inId),
                    List.of("minecraft:furnace"),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(200)));
        }
        return new RecipePage(out, omitted > 0 ? Optional.of(omitted) : Optional.empty());
    }

    static String pathOf(String id) {
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }
}
