package com.liansishen.numen.plugins.minecraft.tools;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

import net.minecraft.inventory.Container;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCraftResult;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.inventory.SlotCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.WorldServer;
import net.minecraftforge.oredict.OreDictionary;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.knowledge.Recipe;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.plugins.minecraft.PlayerInv;
import com.liansishen.numen.plugins.minecraft.platform.IVanillaAccess;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 1.7.10 真实合成执行器（基于 {@link Container#slotClick} 与 {@code CraftingManager.findMatchingRecipe}）。
 */
public final class CraftOps {

    private static final int MAX_BATCH = 64;

    record ItemKey(Item item, int meta) {}

    private record Grid(int w, int h, int[] cells, int result) {}

    @Doc("What one craft made.")
    public record Crafted(
        int crafted,
        int carrying,
        List<String> used,
        List<String> gotBack,
        boolean more) {}

    private CraftOps() {}

    public static Crafted craft(ResourceLocation id, int want, NumenPlayer self, Container menu) {
        return craft(id == null ? null : id.toString(), want, self, menu);
    }

    public static Crafted craft(String id, int want, NumenPlayer self, Container menu) {
        WorldServer level = self.getServerForPlayer();
        RecipeBook.IndexedCrafting ic = named(id);
        Item target = ic.output().getItem();
        String name = RecipeBook.pathOf(McRegistries.itemId(target));

        Grid grid = findGrid(menu);
        if (grid == null) {
            throw new ApiError(ErrorKind.FAILED, "no crafting grid to craft " + name + " in: craft at a crafting table", null);
        }
        sweepGrid(menu, self, grid);
        List<List<ItemStack>> nonEmpty = nonEmpty(ic.slots());
        enough(nonEmpty, name, poolOf(menu, self));
        if (!fits(ic, grid.w(), grid.h())) {
            throw new ApiError(
                ErrorKind.FAILED,
                name + " needs a " + gridOf(ic) + "x" + gridOf(ic) + " grid; this one is " + grid.w() + "x" + grid.h(),
                null);
        }
        if (!settleCarried(menu, self)) {
            throw new ApiError(ErrorKind.FAILED, "cursor is holding items and no inventory slot is free", null);
        }

        Map<ItemKey, Integer> before = poolOf(menu, self);
        int outputCount = Math.max(1, ic.output().stackSize);
        int batch = feasibleBatch(nonEmpty, before, Math.min((want + outputCount - 1) / outputCount, MAX_BATCH));
        Map<ItemKey, Integer> sim = new HashMap<>(before);
        int w = ic.width() > 0 ? ic.width() : grid.w();
        int h = ic.height() > 0 ? ic.height() : grid.h();
        if (ic.width() > 0 && ic.height() > 0) {
            for (int r = 0; r < h; r++) {
                for (int c = 0; c < w; c++) {
                    int idx = r * w + c;
                    if (idx >= ic.slots().size()) {
                        continue;
                    }
                    List<ItemStack> alts = ic.slots().get(idx);
                    if (alts.isEmpty()) {
                        continue;
                    }
                    ItemKey pick = pickKey(alts, sim);
                    int cellIdx = grid.cells()[r * grid.w() + c];
                    if (pick == null || placeIntoCell(menu, self, cellIdx, pick, alts, batch) < batch) {
                        sweepGrid(menu, self, grid);
                        throw new ApiError(ErrorKind.FAILED, "couldn't lay " + name + " out in the grid", null);
                    }
                    sim.merge(pick, -batch, Integer::sum);
                }
            }
        } else {
            int pos = 0;
            for (List<ItemStack> alts : nonEmpty) {
                ItemKey pick = pickKey(alts, sim);
                int cellIdx = grid.cells()[pos++];
                if (pick == null || placeIntoCell(menu, self, cellIdx, pick, alts, batch) < batch) {
                    sweepGrid(menu, self, grid);
                    throw new ApiError(ErrorKind.FAILED, "couldn't lay " + name + " out in the grid", null);
                }
                sim.merge(pick, -batch, Integer::sum);
            }
        }

        recompute(menu, grid, self, level);
        ItemStack resStack = menu.getSlot(grid.result()).getStack();
        if (Stacks.isEmpty(resStack) || !RecipeBook.matchesStack(ic.output(), resStack)) {
            String got = Stacks.isEmpty(resStack)
                ? "nothing"
                : RecipeBook.pathOf(McRegistries.itemId(resStack.getItem()));
            sweepGrid(menu, self, grid);
            throw new ApiError(ErrorKind.FAILED, "the laid-out grid formed " + got + " instead of " + name, null);
        }

        int have0 = countMatching(self.inventory, ic.output());
        menu.slotClick(grid.result(), 0, 1, self);
        self.swingItem();
        sweepGrid(menu, self, grid);
        int crafted = countMatching(self.inventory, ic.output()) - have0;
        if (crafted <= 0) {
            throw new ApiError(ErrorKind.FAILED, "crafted nothing — inventory may be full", null);
        }
        Map<Item, Integer> beforeItems = byItem(before);
        Map<Item, Integer> afterItems = byItem(poolOf(menu, self));
        List<String> used = new ArrayList<>();
        List<String> back = new ArrayList<>();
        TreeSet<Item> all = new TreeSet<>((a, b) -> McRegistries.itemId(a).compareTo(McRegistries.itemId(b)));
        all.addAll(beforeItems.keySet());
        all.addAll(afterItems.keySet());
        for (Item item : all) {
            int delta = afterItems.getOrDefault(item, 0) - beforeItems.getOrDefault(item, 0);
            String path = RecipeBook.pathOf(McRegistries.itemId(item));
            if (delta < 0) {
                used.add((-delta) + "x " + path);
            } else if (delta > 0 && item != target) {
                back.add(delta + "x " + path);
            }
        }
        return new Crafted(
            crafted,
            PlayerInv.count(self.inventory, target),
            used,
            back,
            feasibleBatch(nonEmpty, poolOf(menu, self), 1) > 0);
    }

    public static void ready(ResourceLocation id, NumenPlayer self) {
        ready(id == null ? null : id.toString(), self);
    }

    public static void ready(String id, NumenPlayer self) {
        RecipeBook.IndexedCrafting ic = named(id);
        enough(
            nonEmpty(ic.slots()),
            RecipeBook.pathOf(McRegistries.itemId(ic.output().getItem())),
            poolOf(self.inventoryContainer, self));
    }

    public static List<Recipe> craftable(NumenPlayer self) {
        Map<ItemKey, Integer> pool = poolOf(self.inventoryContainer, self);
        List<Recipe> out = new ArrayList<>();
        for (RecipeBook.IndexedCrafting ic : RecipeBook.allCrafting()) {
            List<List<ItemStack>> nonEmpty = nonEmpty(ic.slots());
            if (!nonEmpty.isEmpty() && gridOf(ic) > 0 && feasibleBatch(nonEmpty, pool, 1) > 0) {
                out.add(toRecipe(ic, pool));
            }
        }
        return out;
    }

    static Recipe toRecipe(RecipeBook.IndexedCrafting ic, Map<ItemKey, Integer> pool) {
        List<List<ItemStack>> nonEmpty = nonEmpty(ic.slots());
        List<String> ingText = nonEmpty.stream().map(RecipeBook::describeAlternatives).toList();
        List<String> missing = feasibleBatch(nonEmpty, pool, 1) == 0 ? missingFor(nonEmpty, pool) : null;
        return new Recipe(
            Optional.of(ic.id()),
            "minecraft:crafting",
            Optional.empty(),
            McRegistries.itemId(ic.output().getItem()),
            ic.output().stackSize,
            List.of(),
            ingText,
            List.of(),
            Optional.of(gridOf(ic)),
            Optional.ofNullable(missing),
            Optional.empty());
    }

    static Map<ItemKey, Integer> poolOf(Container menu, NumenPlayer self) {
        Map<ItemKey, Integer> pool = new HashMap<>();
        if (menu == null) {
            return pool;
        }
        for (Object obj : menu.inventorySlots) {
            Slot slot = (Slot) obj;
            if (slot.inventory != self.inventory || slot.getSlotIndex() >= 36) {
                continue;
            }
            ItemStack s = slot.getStack();
            if (!Stacks.isEmpty(s)) {
                pool.merge(new ItemKey(s.getItem(), s.getItemDamage()), s.stackSize, Integer::sum);
            }
        }
        return pool;
    }

    static boolean matchesKey(List<ItemStack> alts, ItemKey key) {
        if (alts == null || key == null) {
            return false;
        }
        for (ItemStack alt : alts) {
            if (!Stacks.isEmpty(alt)
                && alt.getItem() == key.item()
                && (alt.getItemDamage() == OreDictionary.WILDCARD_VALUE || alt.getItemDamage() == key.meta())) {
                return true;
            }
        }
        return false;
    }

    private static Map<Item, Integer> byItem(Map<ItemKey, Integer> pool) {
        Map<Item, Integer> out = new HashMap<>();
        for (Map.Entry<ItemKey, Integer> e : pool.entrySet()) {
            out.merge(e.getKey().item(), e.getValue(), Integer::sum);
        }
        return out;
    }

    private static int countMatching(IInventory inv, ItemStack wanted) {
        int total = 0;
        for (int i = 0; i < 36 && i < inv.getSizeInventory(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (RecipeBook.matchesStack(wanted, s)) {
                total += s.stackSize;
            }
        }
        return total;
    }

    private static RecipeBook.IndexedCrafting named(String id) {
        RecipeBook.IndexedCrafting found = RecipeBook.findCraftingById(id);
        if (found == null || nonEmpty(found.slots()).isEmpty()) {
            throw new ApiError(
                ErrorKind.NOT_FOUND,
                "no crafting recipe " + id,
                "minecraft.recipes(item) lists every recipe that makes an item, each with its id");
        }
        return found;
    }

    private static void enough(List<List<ItemStack>> ings, String name, Map<ItemKey, Integer> pool) {
        if (feasibleBatch(ings, pool, 1) == 0) {
            List<String> missing = missingFor(ings, pool);
            throw new ApiError(
                ErrorKind.NO_MATERIAL,
                "not enough materials for " + name + " — missing: " + String.join(", ", missing),
                null,
                Map.of("missing", missing));
        }
    }

    private static List<List<ItemStack>> nonEmpty(List<List<ItemStack>> slots) {
        return slots.stream().filter(s -> s != null && !s.isEmpty()).toList();
    }

    private static boolean fits(RecipeBook.IndexedCrafting ic, int w, int h) {
        if (ic.width() > 0 && ic.height() > 0) {
            return ic.width() <= w && ic.height() <= h;
        }
        return nonEmpty(ic.slots()).size() <= w * h;
    }

    private static int gridOf(RecipeBook.IndexedCrafting ic) {
        return fits(ic, 2, 2) ? 2 : fits(ic, 3, 3) ? 3 : 0;
    }

    private static void recompute(Container menu, Grid grid, NumenPlayer self, WorldServer level) {
        Slot first = menu.getSlot(grid.cells()[0]);
        Slot outSlot = menu.getSlot(grid.result());
        if (first.inventory instanceof InventoryCrafting craft && outSlot.inventory instanceof InventoryCraftResult result) {
            ItemStack matched = IVanillaAccess.INSTANCE.findMatchingRecipe(craft, level, self);
            result.setInventorySlotContents(0, matched);
            menu.detectAndSendChanges();
        }
    }

    private static ItemKey pickKey(List<ItemStack> alts, Map<ItemKey, Integer> pool) {
        ItemKey best = null;
        int bestN = 0;
        for (Map.Entry<ItemKey, Integer> e : pool.entrySet()) {
            int n = e.getValue();
            if (n > bestN && matchesKey(alts, e.getKey())) {
                best = e.getKey();
                bestN = n;
            }
        }
        return best;
    }

    private static int feasibleBatch(List<List<ItemStack>> ings, Map<ItemKey, Integer> pool0, int wantBatch) {
        int n = Math.max(0, wantBatch);
        while (n > 0) {
            Map<ItemKey, Integer> pool = new HashMap<>(pool0);
            int cap = n;
            boolean ok = true;
            for (List<ItemStack> alts : ings) {
                ItemKey pick = pickKey(alts, pool);
                int have = pick == null ? 0 : pool.getOrDefault(pick, 0);
                int usable = pick == null ? 0 : Math.min(have, new ItemStack(pick.item(), 1, pick.meta()).getMaxStackSize());
                if (usable < n) {
                    cap = usable;
                    ok = false;
                    break;
                }
                pool.merge(pick, -n, Integer::sum);
            }
            if (ok) {
                return n;
            }
            n = cap;
        }
        return 0;
    }

    private static List<String> missingFor(List<List<ItemStack>> ings, Map<ItemKey, Integer> pool) {
        Map<String, int[]> tally = new LinkedHashMap<>();
        Map<String, List<ItemStack>> rep = new LinkedHashMap<>();
        for (List<ItemStack> alts : ings) {
            String desc = RecipeBook.describeAlternatives(alts);
            tally.computeIfAbsent(desc, k -> new int[1])[0]++;
            rep.putIfAbsent(desc, alts);
        }
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, int[]> e : tally.entrySet()) {
            int need = e.getValue()[0];
            List<ItemStack> alts = rep.get(e.getKey());
            int have = 0;
            for (Map.Entry<ItemKey, Integer> pe : pool.entrySet()) {
                if (matchesKey(alts, pe.getKey())) {
                    have += pe.getValue();
                }
            }
            if (have < need) {
                out.add(need + "x " + e.getKey() + " (have " + have + ")");
            }
        }
        return out;
    }

    private static Grid findGrid(Container menu) {
        if (menu == null) {
            return null;
        }
        int w = 0;
        int h = 0;
        int result = -1;
        int[] cells = null;
        for (Object obj : menu.inventorySlots) {
            Slot slot = (Slot) obj;
            if (slot instanceof SlotCrafting) {
                result = slot.slotNumber;
                continue;
            }
            if (slot.inventory instanceof InventoryCrafting cc) {
                if (cells == null) {
                    int total = cc.getSizeInventory();
                    w = total <= 4 ? 2 : 3;
                    h = total / w;
                    cells = new int[total];
                    Arrays.fill(cells, -1);
                }
                int pos = slot.getSlotIndex();
                if (pos >= 0 && pos < cells.length) {
                    cells[pos] = slot.slotNumber;
                }
            }
        }
        return (cells == null || result < 0) ? null : new Grid(w, h, cells, result);
    }

    private static int placeIntoCell(Container menu, NumenPlayer self, int cellIdx, ItemKey key,
        List<ItemStack> alts, int n) {
        int placed = 0;
        int guard = 0;
        while (placed < n && guard++ < 40) {
            int src = -1;
            for (Object obj : menu.inventorySlots) {
                Slot slot = (Slot) obj;
                if (slot.inventory != self.inventory || slot.getSlotIndex() >= 36) {
                    continue;
                }
                ItemStack s = slot.getStack();
                if (!Stacks.isEmpty(s)
                    && s.getItem() == key.item()
                    && s.getItemDamage() == key.meta()
                    && RecipeBook.matchesAny(alts, s)) {
                    src = slot.slotNumber;
                    break;
                }
            }
            if (src < 0) {
                break;
            }
            int before = placed;
            MenuOps.dripInto(menu, self, src, cellIdx, n - placed);
            ItemStack now = menu.getSlot(cellIdx).getStack();
            placed = Stacks.isEmpty(now) ? 0 : now.stackSize;
            if (placed <= before) {
                break;
            }
        }
        return placed;
    }

    private static void sweepGrid(Container menu, NumenPlayer self, Grid grid) {
        if (menu == null || grid == null) {
            return;
        }
        for (int idx : grid.cells()) {
            if (idx >= 0 && idx < menu.inventorySlots.size() && !Stacks.isEmpty(menu.getSlot(idx).getStack())) {
                menu.slotClick(idx, 0, 1, self);
            }
        }
    }

    private static boolean settleCarried(Container menu, NumenPlayer self) {
        if (Stacks.isEmpty(self.inventory.getItemStack())) {
            return true;
        }
        for (Object obj : menu.inventorySlots) {
            Slot slot = (Slot) obj;
            if (slot.inventory != self.inventory || slot.getSlotIndex() >= 36) {
                continue;
            }
            if (Stacks.isEmpty(slot.getStack())) {
                menu.slotClick(slot.slotNumber, 0, 0, self);
                return Stacks.isEmpty(self.inventory.getItemStack());
            }
        }
        return false;
    }
}
