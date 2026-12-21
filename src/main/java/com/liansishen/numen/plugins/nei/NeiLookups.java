package com.liansishen.numen.plugins.nei;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.knowledge.InfoPage;
import com.liansishen.numen.api.knowledge.Recipe;
import com.liansishen.numen.api.knowledge.RecipePage;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import codechicken.nei.ItemList;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.PositionedStack;
import codechicken.nei.item.ItemFluidDisplay;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiUsageRecipe;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.InformationHandler;
import codechicken.nei.recipe.RecipeCatalysts;
import codechicken.nei.recipe.StackInfo;
import codechicken.nei.recipe.TemplateRecipeHandler;
import cpw.mods.fml.common.registry.GameData;

/**
 * 1.7.10 GTNH NEI 无头查询实现：全部 {@code codechicken.nei.*} 与客户端引用均隔离在本类内。
 * 仅在客户端主线程调用，不打开任何 GUI 界面。
 */
final class NeiLookups {

    private static final int MAX_RECIPES = 40;
    private static final int MAX_LISTED = 12;
    private static final int MAX_CATALYSTS = 16;
    private static final int MAX_NOTE_CHARS = 1500;
    private static final int MAX_NOTES = 10;
    private static final int DEFAULT_SEARCH_LIMIT = 20;
    private static final int MAX_SEARCH_LIMIT = 50;

    private static final Map<Class<?>, Method> GET_LINES_CACHE = new ConcurrentHashMap<>();
    // GTNH 2.9.3 (NEI 2.8.178) 仅提供 int getAmount(ItemStack)，新版提供 long getAmountLong(ItemStack)。
    private static final Method STACK_INFO_GET_AMOUNT_LONG = findStackInfoMethod("getAmountLong");
    private static final Method STACK_INFO_GET_AMOUNT = findStackInfoMethod("getAmount");

    private static Method findStackInfoMethod(String name) {
        try {
            return StackInfo.class.getMethod(name, ItemStack.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static long readFluidDisplayAmount(ItemStack rep, FluidStack fs) {
        long amount = 0L;
        if (STACK_INFO_GET_AMOUNT_LONG != null) {
            try {
                Object v = STACK_INFO_GET_AMOUNT_LONG.invoke(null, rep);
                if (v instanceof Number n) {
                    amount = n.longValue();
                }
            } catch (Throwable ignored) {}
        } else if (STACK_INFO_GET_AMOUNT != null) {
            try {
                Object v = STACK_INFO_GET_AMOUNT.invoke(null, rep);
                if (v instanceof Number n) {
                    amount = n.longValue();
                }
            } catch (Throwable ignored) {}
        }
        if (amount <= 0L && fs != null) {
            amount = fs.amount;
        }
        return amount;
    }

    private NeiLookups() {}

    static boolean isReady() {
        return ClientMc.mc() != null
            && ClientMc.mc().theWorld != null
            && NEIClientConfig.isLoaded()
            && GuiCraftingRecipe.craftinghandlers != null
            && !GuiCraftingRecipe.craftinghandlers.isEmpty();
    }

    static boolean isItemListReady() {
        List<ItemStack> items = ItemList.items;
        return ItemList.loadFinished && items != null && !items.isEmpty();
    }

    static RecipePage recipes(String rawItem, Optional<Integer> meta, Optional<String> categoryFilter) {
        requireReady();
        NeiSpec.ParsedSpec spec = NeiSpec.parse(rawItem, meta);
        ItemStack query = resolveQueryStack(spec);
        List<? extends IRecipeHandler> handlers = GuiCraftingRecipe.getCraftingHandlers("item", query);
        RecipePage page = collectHandlers(handlers, categoryFilter);
        if (!spec.fluid() && spec.explicitMeta() && !page.recipes().isEmpty()) {
            String exact = NeiSpec.formatItemId(spec.registryId(), spec.meta());
            List<Recipe> exactMatches = new ArrayList<>();
            for (Recipe r : page.recipes()) {
                if (exact.equalsIgnoreCase(r.item())) {
                    exactMatches.add(r);
                }
            }
            if (!exactMatches.isEmpty()) {
                return new RecipePage(exactMatches, Optional.empty());
            }
        }
        return page;
    }

    static RecipePage uses(String rawItem, Optional<Integer> meta, Optional<String> categoryFilter) {
        requireReady();
        ItemStack query = resolveQueryStack(NeiSpec.parse(rawItem, meta));
        List<? extends IRecipeHandler> handlers = GuiUsageRecipe.getUsageHandlers("item", query);
        return collectHandlers(handlers, categoryFilter);
    }

    static InfoPage info(String rawItem, Optional<Integer> meta) {
        requireReady();
        ItemStack query = resolveQueryStack(NeiSpec.parse(rawItem, meta));
        InformationHandler handler = new InformationHandler();
        handler.loadCraftingRecipes(query);
        Set<String> dedup = new LinkedHashSet<>();
        if (handler.arecipes != null) {
            for (TemplateRecipeHandler.CachedRecipe cached : handler.arecipes) {
                if (dedup.size() >= MAX_NOTES) {
                    break;
                }
                String text = extractInfoLines(cached);
                if (!text.isEmpty()) {
                    if (text.length() > MAX_NOTE_CHARS) {
                        text = text.substring(0, MAX_NOTE_CHARS) + "…";
                    }
                    dedup.add(text);
                }
            }
        }
        return new InfoPage(Optional.empty(), new ArrayList<>(dedup));
    }

    static NeiSearchResult search(String query, Optional<Integer> limit, Optional<String> modFilter) {
        requireReady();
        String wanted = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        if (wanted.isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "query must not be blank", null);
        }
        List<ItemStack> live = ItemList.items;
        if ((live == null || live.isEmpty()) && !ItemList.loadFinished) {
            throw new ApiError(
                ErrorKind.FAILED,
                "NEI is still indexing items on your owner's client",
                "ask again in a moment");
        }
        List<ItemStack> snapshot = live == null ? List.of() : new ArrayList<>(live);
        int max = Math.max(1, Math.min(limit.orElse(DEFAULT_SEARCH_LIMIT), MAX_SEARCH_LIMIT));
        String wantedMod = modFilter
            .map(s -> s.strip().toLowerCase(Locale.ROOT))
            .filter(s -> !s.isEmpty())
            .orElse(null);

        record Ranked(int rank, NeiSearchResult.Entry entry) {}
        List<Ranked> matched = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (ItemStack stack : snapshot) {
            if (stack == null || stack.getItem() == null) {
                continue;
            }
            NeiSearchResult.Entry entry;
            if (StackInfo.isFluidDisplayItem(stack)) {
                FluidStack fs = StackInfo.getFluid(stack);
                if (fs == null || fs.getFluid() == null || fs.getFluid().getName() == null) {
                    continue;
                }
                String fluidName = fs.getFluid().getName();
                String item = "fluid:" + fluidName;
                if (!seen.add(item)) {
                    continue;
                }
                String display = safeDisplayName(stack);
                if (display.isEmpty()) {
                    display = fluidName;
                }
                entry = new NeiSearchResult.Entry(item, 0, display, "fluid");
            } else {
                String regId = McRegistries.itemId(stack.getItem());
                if (regId == null || regId.isEmpty()) {
                    continue;
                }
                int dmg = Math.max(0, stack.getItemDamage());
                String mod = NeiSpec.modOf(regId);
                String item = NeiSpec.formatItemId(regId, dmg);
                if (!seen.add(item)) {
                    continue;
                }
                String display = safeDisplayName(stack);
                if (display.isEmpty()) {
                    display = item;
                }
                entry = new NeiSearchResult.Entry(item, dmg, display, mod);
            }
            if (wantedMod != null && !entry.mod().toLowerCase(Locale.ROOT).equals(wantedMod)) {
                continue;
            }
            int rank = NeiSpec.rankSearch(
                wanted,
                entry.name().toLowerCase(Locale.ROOT),
                entry.item().toLowerCase(Locale.ROOT));
            if (rank >= 0) {
                matched.add(new Ranked(rank, entry));
            }
        }

        matched.sort(Comparator.comparingInt(Ranked::rank)
            .thenComparing(r -> r.entry().name())
            .thenComparing(r -> r.entry().item()));
        int omitted = Math.max(0, matched.size() - max);
        List<NeiSearchResult.Entry> items = new ArrayList<>(matched.size() - omitted);
        for (int i = 0; i < matched.size() - omitted; i++) {
            items.add(matched.get(i).entry());
        }
        return new NeiSearchResult(items, omitted == 0 ? Optional.empty() : Optional.of(omitted));
    }

    private static void requireReady() {
        if (!isReady()) {
            throw new ApiError(
                ErrorKind.FAILED,
                "NEI is installed on your owner's client but has not finished loading its recipes yet, or no world is open there",
                "ask again in a moment");
        }
    }

    private static ItemStack resolveQueryStack(NeiSpec.ParsedSpec spec) {
        ItemStack raw;
        if (spec.fluid()) {
            Fluid fluid = findFluid(spec.fluidName());
            if (fluid == null) {
                throw new ApiError(
                    ErrorKind.NOT_FOUND,
                    "there is no fluid " + spec.fluidName(),
                    "use nei.search to find the fluid or item name");
            }
            raw = ItemFluidDisplay.createStack(fluid, 1000L);
        } else {
            Item item = findItem(spec.registryId());
            if (item == null) {
                throw new ApiError(
                    ErrorKind.NOT_FOUND,
                    "there is no item " + spec.registryId(),
                    "use nei.search to find the exact item id and meta");
            }
            raw = new ItemStack(item, 1, spec.meta());
        }
        ItemStack normalized = StackInfo.normalizeRecipeQueryStack(raw.copy());
        return normalized != null ? normalized : raw;
    }

    private static Fluid findFluid(String name) {
        Fluid exact = FluidRegistry.getFluid(name);
        if (exact != null) {
            return exact;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, Fluid> entry : FluidRegistry.getRegisteredFluids().entrySet()) {
            if (entry.getKey() != null && entry.getKey().toLowerCase(Locale.ROOT).equals(lower)) {
                return entry.getValue();
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Item findItem(String registryId) {
        Item exact = GameData.getItemRegistry().getObject(registryId);
        if (exact != null) {
            return exact;
        }
        String lower = registryId.toLowerCase(Locale.ROOT);
        for (Object keyObj : GameData.getItemRegistry().getKeys()) {
            if (keyObj instanceof String key && key.toLowerCase(Locale.ROOT).equals(lower)) {
                return GameData.getItemRegistry().getObject(key);
            }
        }
        return null;
    }

    private static RecipePage collectHandlers(List<? extends IRecipeHandler> handlers, Optional<String> categoryFilter) {
        String filter = categoryFilter
            .map(s -> s.strip().toLowerCase(Locale.ROOT))
            .filter(s -> !s.isEmpty())
            .orElse(null);

        List<Recipe> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int omitted = 0;

        if (handlers == null) {
            return new RecipePage(out, Optional.empty());
        }

        for (IRecipeHandler handler : handlers) {
            if (handler == null || handler instanceof InformationHandler) {
                continue;
            }
            String categoryId = categoryId(handler);
            String categoryName = NeiSpec.stripFormatting(handler.getRecipeName());
            if (categoryName.isEmpty()) {
                categoryName = categoryId;
            }
            if (filter != null
                && !categoryId.toLowerCase(Locale.ROOT).contains(filter)
                && !categoryName.toLowerCase(Locale.ROOT).contains(filter)) {
                continue;
            }

            List<String> catalysts = readCatalysts(handler);
            int total;
            try {
                total = handler.numRecipes();
            } catch (RuntimeException broken) {
                Constants.LOG.debug("[numen-nei] numRecipes failed for {}: {}", categoryId, broken.toString());
                continue;
            }

            for (int i = 0; i < total; i++) {
                try {
                    Recipe row = readRecipeRow(handler, i, categoryId, categoryName, catalysts);
                    if (row == null) {
                        continue;
                    }
                    String dedupKey = categoryName + "|" + row.item() + "|" + row.makes()
                        + "|" + row.alsoMakes() + "|" + row.ingredients();
                    if (!seen.add(dedupKey)) {
                        continue;
                    }
                    if (out.size() >= MAX_RECIPES) {
                        omitted++;
                        continue;
                    }
                    out.add(row);
                } catch (RuntimeException broken) {
                    Constants.LOG.debug(
                        "[numen-nei] skipped unreadable recipe #{} in {}: {}",
                        i,
                        categoryId,
                        broken.toString());
                }
            }
        }
        return new RecipePage(out, omitted == 0 ? Optional.empty() : Optional.of(omitted));
    }

    private static String categoryId(IRecipeHandler handler) {
        String overlay = handler.getOverlayIdentifier();
        if (overlay != null && !overlay.isBlank()) {
            return overlay.strip();
        }
        String handlerId = handler.getHandlerId();
        if (handlerId != null && !handlerId.isBlank()) {
            return handlerId.strip();
        }
        return handler.getClass().getSimpleName();
    }

    private static List<String> readCatalysts(IRecipeHandler handler) {
        List<PositionedStack> raw;
        try {
            raw = RecipeCatalysts.getRecipeCatalysts(handler);
        } catch (RuntimeException ignored) {
            return List.of();
        }
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (PositionedStack ps : raw) {
            ItemStack rep = representative(ps);
            if (rep == null || rep.getItem() == null) {
                continue;
            }
            String regId = McRegistries.itemId(rep.getItem());
            int meta = rep.getItemDamage();
            String label = NeiSpec.formatItemText(
                regId,
                meta,
                1,
                safeDisplayName(rep),
                true,
                PositionedStack.CHANCE_FULL,
                PositionedStack.CHANCE_FULL);
            unique.add(label);
        }
        return NeiSpec.listed(new ArrayList<>(unique), MAX_CATALYSTS);
    }

    private static Recipe readRecipeRow(IRecipeHandler handler, int index, String categoryId, String categoryName,
        List<String> catalysts) {
        List<SlotEntry> outputs = convertStacks(handler.getResultStacks(index));
        List<SlotEntry> rawInputs = convertStacks(handler.getIngredientStacks(index));
        List<SlotEntry> inputs = aggregateInputs(rawInputs);

        SlotEntry main = outputs.stream()
            .filter(e -> !e.fluid)
            .findFirst()
            .orElse(outputs.isEmpty() ? null : outputs.get(0));

        String mainItem;
        int mainMakes;
        if (main == null) {
            mainItem = "nothing listed";
            mainMakes = 0;
        } else if (main.fluid) {
            mainItem = "fluid:" + main.fluidName;
            mainMakes = (int) Math.min(Math.max(main.amount, 0L), Integer.MAX_VALUE);
        } else {
            mainItem = main.meta == NeiSpec.WILDCARD_META
                ? main.registryId + "(any)"
                : NeiSpec.formatItemId(main.registryId, main.meta);
            mainMakes = (int) Math.min(Math.max(main.amount, 1L), Integer.MAX_VALUE);
        }

        List<String> alsoMakes = new ArrayList<>();
        for (SlotEntry entry : outputs) {
            if (entry != main) {
                alsoMakes.add(entry.format(true));
            }
        }

        List<String> ingredients = new ArrayList<>(inputs.size());
        for (SlotEntry entry : inputs) {
            ingredients.add(entry.format(true));
        }

        return new Recipe(
            Optional.empty(),
            categoryId,
            Optional.of(categoryName),
            mainItem,
            mainMakes,
            NeiSpec.listed(alsoMakes, MAX_LISTED),
            NeiSpec.listed(ingredients, MAX_LISTED),
            catalysts,
            Optional.empty(),
            Optional.empty(),
            Optional.empty());
    }

    private static List<SlotEntry> convertStacks(List<PositionedStack> stacks) {
        if (stacks == null || stacks.isEmpty()) {
            return List.of();
        }
        List<SlotEntry> out = new ArrayList<>(stacks.size());
        for (PositionedStack ps : stacks) {
            SlotEntry entry = toSlotEntry(ps);
            if (entry != null) {
                out.add(entry);
            }
        }
        return out;
    }

    private static SlotEntry toSlotEntry(PositionedStack ps) {
        ItemStack rep = representative(ps);
        if (rep == null || rep.getItem() == null) {
            return null;
        }
        int chance = ps.getChance();
        if (StackInfo.isFluidDisplayItem(rep)) {
            FluidStack fs = StackInfo.getFluid(rep);
            String fluidName = (fs != null && fs.getFluid() != null && fs.getFluid().getName() != null)
                ? fs.getFluid().getName()
                : "unknown";
            long amount = readFluidDisplayAmount(rep, fs);
            return new SlotEntry(true, "", 0, fluidName, Math.max(0L, amount), "", chance, 0);
        }

        String regId = McRegistries.itemId(rep.getItem());
        int meta = rep.getItemDamage();
        long amount = Math.max(1, rep.stackSize);
        int extraAlts = 0;

        if (ps.items != null && ps.items.length > 1) {
            Item firstItem = rep.getItem();
            boolean sameItemOnly = true;
            Set<String> distinctAlts = new HashSet<>();
            for (ItemStack alt : ps.items) {
                if (alt == null || alt.getItem() == null) {
                    continue;
                }
                if (alt.getItem() != firstItem) {
                    sameItemOnly = false;
                }
                distinctAlts.add(McRegistries.itemId(alt.getItem()) + ":" + alt.getItemDamage());
            }
            if (distinctAlts.size() > 1) {
                if (sameItemOnly) {
                    meta = NeiSpec.WILDCARD_META;
                } else {
                    extraAlts = distinctAlts.size() - 1;
                }
            }
        }

        String displayName = safeDisplayName(rep);
        return new SlotEntry(false, regId, meta, "", amount, displayName, chance, extraAlts);
    }

    private static List<SlotEntry> aggregateInputs(List<SlotEntry> rawInputs) {
        Map<String, SlotEntry> merged = new LinkedHashMap<>();
        for (SlotEntry entry : rawInputs) {
            String key = entry.mergeKey();
            SlotEntry prev = merged.get(key);
            if (prev == null) {
                merged.put(key, entry);
            } else {
                merged.put(key, prev.withAddedAmount(entry.amount));
            }
        }
        return new ArrayList<>(merged.values());
    }

    private static ItemStack representative(PositionedStack ps) {
        if (ps == null) {
            return null;
        }
        if (ps.item != null && ps.item.getItem() != null) {
            return ps.item;
        }
        if (ps.items != null) {
            for (ItemStack candidate : ps.items) {
                if (candidate != null && candidate.getItem() != null) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static String safeDisplayName(ItemStack stack) {
        try {
            return NeiSpec.stripFormatting(stack.getDisplayName());
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    @SuppressWarnings("unchecked")
    private static String extractInfoLines(TemplateRecipeHandler.CachedRecipe cached) {
        if (cached == null) {
            return "";
        }
        try {
            Method m = GET_LINES_CACHE.computeIfAbsent(cached.getClass(), cls -> {
                try {
                    Method found = cls.getDeclaredMethod("getLines");
                    found.setAccessible(true);
                    return found;
                } catch (NoSuchMethodException | SecurityException ignored) {
                    return null;
                }
            });
            if (m == null) {
                return "";
            }
            Object result = m.invoke(cached);
            if (!(result instanceof List<?> lines)) {
                return "";
            }
            StringBuilder sb = new StringBuilder();
            for (Object lineObj : lines) {
                if (lineObj == null) {
                    continue;
                }
                String clean = NeiSpec.stripFormatting(String.valueOf(lineObj));
                if (clean.isEmpty()) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(clean);
            }
            return sb.toString();
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return "";
        }
    }

    private record SlotEntry(boolean fluid, String registryId, int meta, String fluidName, long amount,
        String displayName, int chance, int extraAlts) {

        String mergeKey() {
            return fluid
                ? "F|" + fluidName + "|" + chance
                : "I|" + registryId + "|" + meta + "|" + chance + "|" + extraAlts;
        }

        SlotEntry withAddedAmount(long delta) {
            return new SlotEntry(fluid, registryId, meta, fluidName, amount + delta, displayName, chance, extraAlts);
        }

        String format(boolean includeNameForMeta) {
            if (fluid) {
                return NeiSpec.formatFluid(fluidName, amount)
                    + NeiSpec.formatChance(chance, PositionedStack.CHANCE_FULL);
            }
            String text = NeiSpec.formatItemText(
                registryId,
                meta,
                (int) Math.min(amount, Integer.MAX_VALUE),
                displayName,
                includeNameForMeta,
                chance,
                PositionedStack.CHANCE_FULL);
            return extraAlts > 0 ? text + " (+" + extraAlts + " alts)" : text;
        }
    }
}
