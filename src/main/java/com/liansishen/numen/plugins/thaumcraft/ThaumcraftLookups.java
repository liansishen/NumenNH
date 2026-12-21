package com.liansishen.numen.plugins.thaumcraft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.oredict.OreDictionary;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.StackRef;

import thaumcraft.api.IGoggles;
import thaumcraft.api.ThaumcraftApi;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.crafting.CrucibleRecipe;
import thaumcraft.api.crafting.IArcaneRecipe;
import thaumcraft.api.crafting.InfusionRecipe;
import thaumcraft.api.crafting.ShapedArcaneRecipe;
import thaumcraft.api.crafting.ShapelessArcaneRecipe;
import thaumcraft.api.nodes.INode;
import thaumcraft.api.nodes.IRevealer;
import thaumcraft.api.research.ScanResult;
import thaumcraft.common.config.ConfigBlocks;
import thaumcraft.common.items.relics.ItemThaumometer;
import thaumcraft.common.items.wands.ItemWandCasting;
import thaumcraft.common.lib.crafting.ThaumcraftCraftingManager;
import thaumcraft.common.lib.research.ResearchManager;
import thaumcraft.common.lib.research.ScanManager;
import thaumcraft.common.tiles.TileArcaneWorkbench;
import thaumcraft.common.tiles.TileCrucible;

/**
 * 神秘时代（Thaumcraft 4）查询、脱敏快照与配方/扫描辅助。
 */
final class ThaumcraftLookups {

    private ThaumcraftLookups() {}

    // ---- 公共返回结构（严格避免 float，一律使用 double） ----

    public record NodeSnapshot(
        @Doc("Block position of the aura node.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("Aura node id string.") String nodeId,
        @Doc("Node type: NORMAL, UNSTABLE, DARK, TAINTED, HUNGRY, or PURE.") String nodeType,
        @Doc("Optional modifier: BRIGHT, PALE, or FADING.") Optional<String> modifier,
        @Doc("True if you have already scanned this node.") boolean scanned,
        @Doc("True when aspect values are hidden because you are not wearing Goggles of Revealing.") boolean detailsHidden,
        @Doc("Current Vis amounts by aspect tag (Goggles of Revealing required).") Optional<Map<String, Integer>> aspects,
        @Doc("Base maximum Vis amounts by aspect tag (Goggles of Revealing required).") Optional<Map<String, Integer>> baseAspects) {}

    public record WorkbenchSlotInfo(
        @Doc("Slot index (0-8 crafting grid, 10 wand slot).") int slot,
        @Doc("Item id[:meta].") String item,
        @Doc("Display name.") String name,
        @Doc("Stack count.") int count) {}

    public record ArcaneWorkbenchSnapshot(
        @Doc("Workbench block position.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("True when a wand is present in slot 10.") boolean hasWand,
        @Doc("Wand item id[:meta] in slot 10, if present.") Optional<String> wandItem,
        @Doc("Current Vis per aspect stored in the workbench wand.") Optional<Map<String, Double>> wandVis,
        @Doc("Maximum Vis per aspect stored in the workbench wand.") Optional<Double> wandVisMax,
        @Doc("Occupied crafting grid slots (0-8).") List<WorkbenchSlotInfo> grid,
        @Doc("Matched arcane recipe output item key, if current grid forms a valid unlocked recipe.") Optional<String> matchedOutput,
        @Doc("Matched arcane recipe Vis cost per primal aspect.") Optional<Map<String, Integer>> visCost) {}

    public record CrucibleSnapshot(
        @Doc("Crucible block position.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("Water currently stored in mB.") int waterMb,
        @Doc("Maximum water capacity in mB.") int waterCapacityMb,
        @Doc("Current crucible heat (boils at 151+).") int heat,
        @Doc("True if a valid heat source sits directly underneath.") boolean hasHeatSource,
        @Doc("Heat source block id beneath the crucible.") Optional<String> heatSourceBlock,
        @Doc("True when boiling (heat >= 151 and water > 0).") boolean boiling,
        @Doc("Maximum total aspect tags before overflow/flux.") int maxTags,
        @Doc("True when crucible aspects are hidden because you are not wearing Goggles of Revealing.") boolean detailsHidden,
        @Doc("Total aspect tags currently dissolved (Goggles required).") Optional<Integer> tagTotal,
        @Doc("Aspects currently dissolved inside the crucible (Goggles required).") Optional<Map<String, Integer>> aspects) {}

    // ---- 视野与装备判定 ----

    static boolean hasGogglesEquipped(EntityPlayer player) {
        if (player == null || player.inventory == null) {
            return false;
        }
        ItemStack helm = player.inventory.armorInventory[3];
        if (Stacks.isEmpty(helm)) {
            return false;
        }
        return helm.getItem() instanceof IGoggles g && g.showIngamePopups(helm, player);
    }

    static boolean canReadAuraDetails(EntityPlayer player) {
        return hasGogglesEquipped(player);
    }

    static boolean canSeeNodes(EntityPlayer player) {
        if (player == null || player.inventory == null) {
            return false;
        }
        ItemStack helm = player.inventory.armorInventory[3];
        if (!Stacks.isEmpty(helm) && helm.getItem() instanceof IRevealer r && r.showNodes(helm, player)) {
            return true;
        }
        ItemStack held = player.getHeldItem();
        return !Stacks.isEmpty(held) && held.getItem() instanceof ItemThaumometer;
    }

    static int findThaumometerSlot(InventoryPlayer inv) {
        for (int i = 0; i < inv.mainInventory.length; i++) {
            ItemStack s = inv.mainInventory[i];
            if (!Stacks.isEmpty(s) && s.getItem() instanceof ItemThaumometer) {
                return i;
            }
        }
        return -1;
    }

    static int findWandSlot(InventoryPlayer inv, Optional<String> query) {
        String q = query.orElse("").trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < inv.mainInventory.length; i++) {
            ItemStack s = inv.mainInventory[i];
            if (Stacks.isEmpty(s) || !(s.getItem() instanceof ItemWandCasting)) {
                continue;
            }
            if (q.isEmpty()) {
                return i;
            }
            String key = itemKey(s).toLowerCase(Locale.ROOT);
            String name = ThaumcraftLogic.stripFormatting(s.getDisplayName()).toLowerCase(Locale.ROOT);
            if (key.contains(q) || name.contains(q)) {
                return i;
            }
        }
        return -1;
    }

    private static String wandRodTag(ItemWandCasting wand, ItemStack stack) {
        return wand.getRod(stack) != null ? wand.getRod(stack).getTag() : null;
    }

    private static String wandCapTag(ItemWandCasting wand, ItemStack stack) {
        return wand.getCap(stack) != null ? wand.getCap(stack).getTag() : null;
    }

    static boolean sameWandIdentity(ItemStack a, ItemStack b) {
        if (Stacks.isEmpty(a) || Stacks.isEmpty(b)) {
            return false;
        }
        if (!(a.getItem() instanceof ItemWandCasting wand) || a.getItem() != b.getItem()
            || a.getItemDamage() != b.getItemDamage()) {
            return false;
        }
        return wand.isSceptre(a) == wand.isSceptre(b)
            && wand.isStaff(a) == wand.isStaff(b)
            && Objects.equals(wandRodTag(wand, a), wandRodTag(wand, b))
            && Objects.equals(wandCapTag(wand, a), wandCapTag(wand, b));
    }

    static Stacks.Which resolveWandFilter(InventoryPlayer inv, StackRef ref) {
        if (ref.kind() != null) {
            Optional<ItemStack> carried = Stacks.carried(inv, ref.item(), ref.kind());
            if (carried.isPresent()) {
                return Stacks.Which.exactly(carried.get());
            }
            if (ref.item() instanceof ItemWandCasting) {
                return ref.toWhich();
            }
            return ref.in(inv);
        }
        return ref.toWhich();
    }

    static int findWandSlot(InventoryPlayer inv, Optional<Stacks.Which> filter, Optional<String> query) {
        if (filter != null && filter.isPresent()) {
            Stacks.Which which = filter.get();
            for (int i = 0; i < inv.mainInventory.length; i++) {
                ItemStack s = inv.mainInventory[i];
                if (!Stacks.isEmpty(s) && s.getItem() instanceof ItemWandCasting && which.matches(s)) {
                    return i;
                }
            }
            if (which.exact() != null && which.exact().getItem() instanceof ItemWandCasting) {
                for (int i = 0; i < inv.mainInventory.length; i++) {
                    ItemStack s = inv.mainInventory[i];
                    if (sameWandIdentity(which.exact(), s)) {
                        return i;
                    }
                }
            }
            return -1;
        }
        return findWandSlot(inv, query);
    }

    // ---- 要素映射与工具 ----

    static Map<String, Integer> aspectMapFromList(AspectList list) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (list == null || list.size() <= 0) {
            return out;
        }
        for (Aspect a : list.getAspectsSorted()) {
            if (a == null) {
                continue;
            }
            int amt = list.getAmount(a);
            if (amt > 0) {
                out.put(a.getTag(), amt);
            }
        }
        return out;
    }

    static Map<String, Double> aspectVisMapFromCentivis(AspectList list) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (list == null || list.size() <= 0) {
            return out;
        }
        for (Aspect a : list.getAspectsSorted()) {
            if (a == null) {
                continue;
            }
            int amt = list.getAmount(a);
            if (amt >= 0) {
                out.put(a.getTag(), ThaumcraftLogic.centivisToVis(amt));
            }
        }
        return out;
    }

    static Aspect parseAspect(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        Aspect direct = Aspect.getAspect(key);
        if (direct != null) {
            return direct;
        }
        for (Aspect a : Aspect.aspects.values()) {
            if (a.getTag().equalsIgnoreCase(key) || a.getName().equalsIgnoreCase(key)) {
                return a;
            }
        }
        return null;
    }

    static AspectList readItemAspects(ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return new AspectList();
        }
        ItemStack one = stack.copy();
        one.stackSize = 1;
        AspectList tags = ThaumcraftCraftingManager.getObjectTags(one);
        tags = ThaumcraftCraftingManager.getBonusTags(one, tags);
        return tags == null ? new AspectList() : tags;
    }

    static String itemKey(ItemStack stack) {
        return Stacks.isEmpty(stack) ? "" : McRegistries.itemKeyAlwaysMeta(stack);
    }

    static String stackDisplayName(ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return "";
        }
        String n = ThaumcraftLogic.stripFormatting(stack.getDisplayName());
        return n.isEmpty() ? itemKey(stack) : n;
    }

    // ---- 扫描判定 ----

    static ScanResult itemScanResult(ItemStack stack) {
        return new ScanResult((byte) 1, Item.getIdFromItem(stack.getItem()), stack.getItemDamage(), null, "");
    }

    static ScanResult entityScanResult(Entity entity) {
        return new ScanResult((byte) 2, 0, 0, entity, "");
    }

    static ScanResult blockScanResult(World world, BlockPos pos) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (te instanceof INode node) {
            return new ScanResult((byte) 3, 0, 0, null, "NODE" + node.getId());
        }
        Block block = world.getBlock(pos.x(), pos.y(), pos.z());
        int meta = world.getBlockMetadata(pos.x(), pos.y(), pos.z());
        Item item = Item.getItemFromBlock(block);
        if (item == null) {
            ItemStack picked = block.getPickBlock(null, world, pos.x(), pos.y(), pos.z());
            if (!Stacks.isEmpty(picked)) {
                return new ScanResult((byte) 1, Item.getIdFromItem(picked.getItem()), picked.getItemDamage(), null, "");
            }
        }
        return new ScanResult((byte) 1, Block.getIdFromBlock(block), meta, null, "");
    }

    static boolean isItemScanned(EntityPlayer player, ItemStack stack) {
        if (player == null || Stacks.isEmpty(stack)) {
            return false;
        }
        return ScanManager.hasBeenScanned(player, itemScanResult(stack));
    }

    static boolean isNodeScanned(EntityPlayer player, INode node) {
        if (player == null || node == null) {
            return false;
        }
        return ScanManager.hasBeenScanned(player, new ScanResult((byte) 3, 0, 0, null, "NODE" + node.getId()));
    }

    static boolean isEntityScanned(EntityPlayer player, Entity entity) {
        if (player == null || entity == null) {
            return false;
        }
        return ScanManager.hasBeenScanned(player, entityScanResult(entity));
    }

    // ---- 研究解锁判定 ----

    static boolean isResearchUnlocked(EntityPlayer player, String researchKey) {
        if (researchKey == null || researchKey.isBlank()) {
            return true;
        }
        return ResearchManager.isResearchComplete(player.getCommandSenderName(), researchKey);
    }

    // ---- 节点 / 奥术工作台 / 坩埚快照 ----

    static NodeSnapshot snapshotNode(EntityPlayer player, BlockPos pos, INode node) {
        double dist = ThaumcraftLogic.round2(Math.sqrt(player.getDistanceSq(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5)));
        boolean seeDetails = canReadAuraDetails(player);
        boolean scanned = isNodeScanned(player, node);
        String type = node.getNodeType() != null ? node.getNodeType().name() : "NORMAL";
        Optional<String> modifier = node.getNodeModifier() != null ? Optional.of(node.getNodeModifier().name()) : Optional.empty();
        Optional<Map<String, Integer>> cur = seeDetails
            ? Optional.of(aspectMapFromList(node.getAspects()))
            : Optional.empty();
        Optional<Map<String, Integer>> base = seeDetails
            ? Optional.of(aspectMapFromList(node.getAspectsBase()))
            : Optional.empty();
        return new NodeSnapshot(pos.immutable(), dist, node.getId(), type, modifier, scanned, !seeDetails, cur, base);
    }

    static ArcaneWorkbenchSnapshot snapshotWorkbench(WorldServer world, EntityPlayer player, BlockPos pos, TileArcaneWorkbench wb) {
        double dist = ThaumcraftLogic.round2(Math.sqrt(player.getDistanceSq(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5)));
        ItemStack wand = wb.getStackInSlot(10);
        boolean hasWand = !Stacks.isEmpty(wand) && wand.getItem() instanceof ItemWandCasting;
        Optional<String> wandItem = hasWand ? Optional.of(itemKey(wand)) : Optional.empty();
        Optional<Map<String, Double>> wandVis = Optional.empty();
        Optional<Double> wandVisMax = Optional.empty();
        if (hasWand) {
            ItemWandCasting w = (ItemWandCasting) wand.getItem();
            wandVis = Optional.of(aspectVisMapFromCentivis(w.getAllVis(wand)));
            wandVisMax = Optional.of(ThaumcraftLogic.centivisToVis(w.getMaxVis(wand)));
        }
        List<WorkbenchSlotInfo> grid = new ArrayList<>();
        for (int s = 0; s < 9; s++) {
            ItemStack st = wb.getStackInSlot(s);
            if (!Stacks.isEmpty(st)) {
                grid.add(new WorkbenchSlotInfo(s, itemKey(st), stackDisplayName(st), st.stackSize));
            }
        }
        ItemStack matched = ThaumcraftCraftingManager.findMatchingArcaneRecipe(wb, player);
        Optional<String> matchedOutput = !Stacks.isEmpty(matched) ? Optional.of(itemKey(matched)) : Optional.empty();
        Optional<Map<String, Integer>> visCost = Optional.empty();
        if (!Stacks.isEmpty(matched)) {
            AspectList cost = ThaumcraftCraftingManager.findMatchingArcaneRecipeAspects(wb, player);
            if (cost != null && cost.size() > 0) {
                visCost = Optional.of(aspectMapFromList(cost));
            }
        }
        return new ArcaneWorkbenchSnapshot(pos.immutable(), dist, hasWand, wandItem, wandVis, wandVisMax, grid, matchedOutput, visCost);
    }

    static boolean hasCrucibleHeatSource(World world, BlockPos pos) {
        Block below = world.getBlock(pos.x(), pos.y() - 1, pos.z());
        int meta = world.getBlockMetadata(pos.x(), pos.y() - 1, pos.z());
        Material mat = below.getMaterial();
        return mat == Material.lava || mat == Material.fire || (below == ConfigBlocks.blockAiry && meta == 1);
    }

    static boolean isCrucibleBoiling(TileCrucible crucible) {
        return crucible.heat >= ThaumcraftLogic.CRUCIBLE_BOIL_HEAT
            && crucible.tank != null
            && crucible.tank.getFluidAmount() > 0;
    }

    static CrucibleSnapshot snapshotCrucible(WorldServer world, EntityPlayer player, BlockPos pos, TileCrucible crucible) {
        double dist = ThaumcraftLogic.round2(Math.sqrt(player.getDistanceSq(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5)));
        int water = crucible.tank != null ? crucible.tank.getFluidAmount() : 0;
        int cap = crucible.tank != null ? crucible.tank.getCapacity() : 1000;
        int heat = crucible.heat;
        boolean hasHeat = hasCrucibleHeatSource(world, pos);
        Block below = world.getBlock(pos.x(), pos.y() - 1, pos.z());
        Optional<String> heatBlock = hasHeat ? Optional.of(McRegistries.blockId(below)) : Optional.empty();
        boolean boiling = isCrucibleBoiling(crucible);
        boolean seeDetails = canReadAuraDetails(player);
        Optional<Integer> tagTotal = seeDetails ? Optional.of(crucible.tagAmount()) : Optional.empty();
        Optional<Map<String, Integer>> aspects = seeDetails
            ? Optional.of(aspectMapFromList(crucible.aspects))
            : Optional.empty();
        return new CrucibleSnapshot(
            pos.immutable(), dist, water, cap, heat, hasHeat, heatBlock, boiling,
            crucible.maxTags, !seeDetails, tagTotal, aspects);
    }

    // ---- 配方匹配与描述 ----

    static boolean matchesItemQuery(ItemStack stack, String query) {
        if (Stacks.isEmpty(stack)) {
            return false;
        }
        if (query == null || query.isBlank()) {
            return true;
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        String keyWithMeta = itemKey(stack).toLowerCase(Locale.ROOT);
        String idOnly = McRegistries.itemId(stack.getItem()).toLowerCase(Locale.ROOT);
        String colonMeta = idOnly + ":" + stack.getItemDamage();
        String name = stackDisplayName(stack).toLowerCase(Locale.ROOT);
        return keyWithMeta.equals(q) || colonMeta.equals(q) || idOnly.equals(q)
            || keyWithMeta.contains(q) || colonMeta.contains(q) || name.contains(q);
    }

    static boolean matchesIngredient(Object spec, ItemStack candidate) {
        if (spec == null || Stacks.isEmpty(candidate)) {
            return false;
        }
        if (spec instanceof ItemStack target) {
            if (target.getItem() != candidate.getItem()) {
                return false;
            }
            int meta = target.getItemDamage();
            return meta == OreDictionary.WILDCARD_VALUE || meta == candidate.getItemDamage();
        }
        if (spec instanceof String oreName) {
            int oreId = OreDictionary.getOreID(oreName);
            for (int id : OreDictionary.getOreIDs(candidate)) {
                if (id == oreId) {
                    return true;
                }
            }
            return false;
        }
        if (spec instanceof List<?> list) {
            for (Object entry : list) {
                if (matchesIngredient(entry, candidate)) {
                    return true;
                }
            }
        }
        return false;
    }

    static String describeIngredient(Object spec) {
        if (spec == null) {
            return "empty";
        }
        if (spec instanceof ItemStack st) {
            return itemKey(st);
        }
        if (spec instanceof String oreName) {
            return "ore:" + oreName;
        }
        if (spec instanceof List<?> list && !list.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (Object o : list) {
                parts.add(describeIngredient(o));
                if (parts.size() >= 3) {
                    break;
                }
            }
            return String.join("|", parts);
        }
        return spec.toString();
    }

    static List<String> describeArcaneInputs(IArcaneRecipe recipe) {
        List<String> out = new ArrayList<>();
        if (recipe instanceof ShapedArcaneRecipe shaped && shaped.input != null) {
            for (Object obj : shaped.input) {
                if (obj != null) {
                    out.add(describeIngredient(obj));
                }
            }
        } else if (recipe instanceof ShapelessArcaneRecipe shapeless && shapeless.getInput() != null) {
            for (Object obj : shapeless.getInput()) {
                if (obj != null) {
                    out.add(describeIngredient(obj));
                }
            }
        }
        return out;
    }

    static List<CrucibleRecipe> findCrucibleRecipes(String outputQuery) {
        List<CrucibleRecipe> out = new ArrayList<>();
        for (Object raw : ThaumcraftApi.getCraftingRecipes()) {
            if (raw instanceof CrucibleRecipe cr && matchesItemQuery(cr.getRecipeOutput(), outputQuery)) {
                out.add(cr);
            }
        }
        return out;
    }

    static List<IArcaneRecipe> findArcaneRecipes(String outputQuery) {
        List<IArcaneRecipe> out = new ArrayList<>();
        for (Object raw : ThaumcraftApi.getCraftingRecipes()) {
            if (raw instanceof IArcaneRecipe ar && matchesItemQuery(ar.getRecipeOutput(), outputQuery)) {
                out.add(ar);
            }
        }
        return out;
    }

    static List<InfusionRecipe> findInfusionRecipes(String outputQuery) {
        List<InfusionRecipe> out = new ArrayList<>();
        for (Object raw : ThaumcraftApi.getCraftingRecipes()) {
            if (raw instanceof InfusionRecipe ir) {
                Object res = ir.getRecipeOutput();
                if (res instanceof ItemStack st && matchesItemQuery(st, outputQuery)) {
                    out.add(ir);
                }
            }
        }
        return out;
    }
}
