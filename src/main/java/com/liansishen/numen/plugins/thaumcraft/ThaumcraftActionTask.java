package com.liansishen.numen.plugins.thaumcraft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerDestroyItemEvent;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.permission.Action;
import com.liansishen.numen.api.permission.GatedAct.Permit;
import com.liansishen.numen.api.permission.GatedAct.PermitState;
import com.liansishen.numen.api.task.TaskState;
import com.liansishen.numen.plugins.minecraft.FailureType;
import com.liansishen.numen.plugins.minecraft.task.base.InReachTask;
import com.liansishen.numen.plugins.minecraft.task.base.Precondition;
import com.liansishen.numen.plugins.minecraft.task.move.Arrival;
import com.liansishen.numen.plugins.thaumcraft.NumenThaumcraftApi.ActionResult;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftActionTaskRecord.ActionKind;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftLogic.CruciblePlanEstimate;

import cpw.mods.fml.common.FMLCommonHandler;
import thaumcraft.api.ThaumcraftApi;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.crafting.CrucibleRecipe;
import thaumcraft.api.crafting.IArcaneRecipe;
import thaumcraft.api.crafting.ShapedArcaneRecipe;
import thaumcraft.api.crafting.ShapelessArcaneRecipe;
import thaumcraft.api.research.ScanResult;
import thaumcraft.common.items.wands.ItemWandCasting;
import thaumcraft.common.lib.crafting.ThaumcraftCraftingManager;
import thaumcraft.common.lib.research.ResearchManager;
import thaumcraft.common.lib.research.ScanManager;
import thaumcraft.common.tiles.TileArcaneWorkbench;
import thaumcraft.common.tiles.TileCrucible;
import thaumcraft.common.tiles.TileNode;

/**
 * 神秘时代（Thaumcraft 4）Phase 1 真实执行器：
 * 扫描（方块/节点/实体/物品）、节点安全充魔（严守 {@code min_keep}）、奥术工作台合成、坩埚灌水与防 Flux 炼金。
 */
final class ThaumcraftActionTask extends InReachTask<ThaumcraftActionTaskRecord, ActionResult> {

    private static final int CHARGE_INTERVAL_TICKS = 5;
    private static final int CRUCIBLE_HEAT_MAX_WAIT_TICKS = 240;
    private static final int CRUCIBLE_PICKUP_WAIT_TICKS = 3;

    private int chargeTick;
    private final Map<String, Integer> chargedByAspect = new LinkedHashMap<>();
    private int heatWaitTicks;
    private boolean crucibleCrafted;
    private int pickupWaitTicks;
    private String crucibleOutputKey;
    private CruciblePlanEstimate crucibleEstimate;
    private ActionResult result;
    private String successMsg = "done";

    ThaumcraftActionTask(NumenPlayer player, ThaumcraftActionTaskRecord record) {
        super(player, record);
    }

    @Override
    protected List<Precondition> preconditions() {
        WorldServer world = player.getServerForPlayer();
        return switch (r.kind) {
            case SCAN_BLOCK -> List.of(
                () -> ThaumcraftLookups.findThaumometerSlot(player.inventory) >= 0
                    ? null
                    : new Precondition.Failure("you do not carry a Thaumometer (Thaumcraft:ItemThaumometer)", FailureType.NO_MATERIAL));
            case SCAN_ENTITY -> List.of(
                () -> ThaumcraftLookups.findThaumometerSlot(player.inventory) >= 0
                    ? null
                    : new Precondition.Failure("you do not carry a Thaumometer (Thaumcraft:ItemThaumometer)", FailureType.NO_MATERIAL),
                () -> findEntityByUuid(world) != null
                    ? null
                    : new Precondition.Failure("target entity not found in current world", FailureType.TARGET_LOST));
            case SCAN_ITEM -> List.of(
                () -> ThaumcraftLookups.findThaumometerSlot(player.inventory) >= 0
                    ? null
                    : new Precondition.Failure("you do not carry a Thaumometer (Thaumcraft:ItemThaumometer)", FailureType.NO_MATERIAL),
                () -> Stacks.pick(player.inventory, r.itemFilter).isPresent()
                    ? null
                    : new Precondition.Failure("you carry no matching " + McRegistries.itemId(r.itemFilter.item()), FailureType.NO_MATERIAL));
            case CHARGE_WAND -> List.of(
                () -> world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof TileNode
                    ? null
                    : new Precondition.Failure("no Thaumcraft aura node at " + posText(r.pos), FailureType.UNSUPPORTED),
                () -> ThaumcraftLookups.findWandSlot(player.inventory, r.wandFilter, r.wandQuery) >= 0
                    ? null
                    : new Precondition.Failure("you carry no matching Thaumcraft wand", FailureType.NO_MATERIAL));
            case ARCANE_CRAFT -> List.of(
                () -> world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof TileArcaneWorkbench
                    ? null
                    : new Precondition.Failure("no arcane workbench at " + posText(r.pos), FailureType.UNSUPPORTED));
            case CRUCIBLE_FILL_WATER -> List.of(
                () -> world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof TileCrucible
                    ? null
                    : new Precondition.Failure("no Thaumcraft crucible at " + posText(r.pos), FailureType.UNSUPPORTED),
                () -> Stacks.pick(player.inventory, r.itemFilter).isPresent()
                    ? null
                    : new Precondition.Failure("you carry no matching " + McRegistries.itemId(r.itemFilter.item()), FailureType.NO_MATERIAL));
            case CRUCIBLE_CRAFT -> List.of(
                () -> world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof TileCrucible
                    ? null
                    : new Precondition.Failure("no Thaumcraft crucible at " + posText(r.pos), FailureType.UNSUPPORTED));
        };
    }

    @Override
    protected Arrival approach() {
        BlockPos selfPos = new BlockPos(
            (int) Math.floor(player.posX),
            (int) Math.floor(player.posY),
            (int) Math.floor(player.posZ));
        if (r.kind == ActionKind.SCAN_ITEM) {
            return Arrival.use(selfPos);
        }
        if (r.kind == ActionKind.SCAN_ENTITY) {
            Entity target = findEntityByUuid(player.getServerForPlayer());
            if (target != null) {
                return Arrival.use(new BlockPos((int) Math.floor(target.posX), (int) Math.floor(target.posY), (int) Math.floor(target.posZ)));
            }
            return Arrival.use(selfPos);
        }
        return Arrival.use(r.pos);
    }

    @Override
    protected boolean reached() {
        if (r.kind == ActionKind.SCAN_ITEM) {
            return true;
        }
        if (r.kind == ActionKind.SCAN_ENTITY) {
            Entity target = findEntityByUuid(player.getServerForPlayer());
            return target != null && player.getDistanceSqToEntity(target) <= 25.0;
        }
        if (crucibleCrafted || heatWaitTicks > 0 || chargeTick > 0) {
            return true;
        }
        return bodySettled() && r.pos != null && player.mouse().reaches(r.pos);
    }

    @Override
    protected TaskState act() {
        return switch (r.kind) {
            case SCAN_BLOCK -> actScanBlock();
            case SCAN_ENTITY -> actScanEntity();
            case SCAN_ITEM -> actScanItem();
            case CHARGE_WAND -> actChargeWand();
            case ARCANE_CRAFT -> actArcaneCraft();
            case CRUCIBLE_FILL_WATER -> actCrucibleFillWater();
            case CRUCIBLE_CRAFT -> actCrucibleCraft();
        };
    }

    @Override
    protected ActionResult value() {
        return result;
    }

    @Override
    protected String successMessage() {
        return successMsg;
    }

    private TaskState checkPerm(BlockPos target, boolean includeHeldItem) {
        WorldServer world = player.getServerForPlayer();
        List<Action> proposed = new ArrayList<>();
        if (target != null) {
            proposed.add(Action.useBlock(target, BlockState17.of(world, target)));
        }
        if (includeHeldItem) {
            ItemStack held = player.getHeldItem();
            if (!Stacks.isEmpty(held)) {
                proposed.add(Action.useItem(held.getItem()));
            }
        }
        if (proposed.isEmpty()) {
            return null;
        }
        List<Permit> permits = gate().permitAll(proposed);
        for (int i = 0; i < permits.size(); i++) {
            if (permits.get(i).state() == PermitState.REFUSED) {
                fail("cannot " + proposed.get(i).describe() + ": " + permits.get(i).refusal(), FailureType.REFUSED);
                return TaskState.FAILED;
            }
        }
        if (permits.stream().anyMatch(p -> p.state() == PermitState.WAITING)) {
            player.controls().stop();
            return TaskState.RUNNING;
        }
        return null;
    }

    // ---- SCAN ----

    private TaskState actScanBlock() {
        WorldServer world = player.getServerForPlayer();
        int thSlot = ThaumcraftLookups.findThaumometerSlot(player.inventory);
        if (thSlot < 0) {
            fail("you do not carry a Thaumometer", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        moveToMainHand(thSlot);
        TaskState perm = checkPerm(r.pos, true);
        if (perm != null) {
            return perm;
        }
        ScanResult sr = ThaumcraftLookups.blockScanResult(world, r.pos);
        String label = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof TileNode
            ? "aura node at " + posText(r.pos)
            : McRegistries.blockId(world.getBlock(r.pos.x(), r.pos.y(), r.pos.z())) + " at " + posText(r.pos);
        return executeScan(world, sr, label);
    }

    private TaskState actScanEntity() {
        WorldServer world = player.getServerForPlayer();
        Entity target = findEntityByUuid(world);
        if (target == null) {
            fail("target entity not found", FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        int thSlot = ThaumcraftLookups.findThaumometerSlot(player.inventory);
        if (thSlot < 0) {
            fail("you do not carry a Thaumometer", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        moveToMainHand(thSlot);
        TaskState perm = checkPerm(null, true);
        if (perm != null) {
            return perm;
        }
        ScanResult sr = ThaumcraftLookups.entityScanResult(target);
        return executeScan(world, sr, "entity " + target.getCommandSenderName());
    }

    private TaskState actScanItem() {
        WorldServer world = player.getServerForPlayer();
        int thSlot = ThaumcraftLookups.findThaumometerSlot(player.inventory);
        if (thSlot < 0) {
            fail("you do not carry a Thaumometer", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        Optional<Stacks.Pick> pickOpt = Stacks.pick(player.inventory, r.itemFilter);
        if (pickOpt.isEmpty()) {
            fail("you carry no matching " + McRegistries.itemId(r.itemFilter.item()), FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        ItemStack stack = player.inventory.mainInventory[pickOpt.get().slot()].copy();
        stack.stackSize = 1;
        moveToMainHand(thSlot);
        TaskState perm = checkPerm(null, true);
        if (perm != null) {
            return perm;
        }
        ScanResult sr = ThaumcraftLookups.itemScanResult(stack);
        return executeScan(world, sr, ThaumcraftLookups.itemKey(stack));
    }

    private TaskState executeScan(WorldServer world, ScanResult sr, String label) {
        if (ScanManager.hasBeenScanned(player, sr)) {
            AspectList existing = ScanManager.getScanAspects(sr, world);
            result = new ActionResult(
                true, "already_scanned", List.of(),
                Optional.of(ThaumcraftLookups.aspectMapFromList(existing)),
                Optional.empty(), Optional.empty(), Optional.empty(), 0);
            successMsg = label + " has already been scanned";
            return TaskState.SUCCESS;
        }
        AspectList aspects = ScanManager.getScanAspects(sr, world);
        if (aspects == null || aspects.size() <= 0) {
            fail("nothing to scan on " + label + " (no Thaumcraft aspects)", FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        if (!ScanManager.validScan(aspects, player)) {
            fail("cannot scan " + label + ": contains undiscovered compound aspects; scan simpler primal sources or combine aspects first", FailureType.REFUSED);
            return TaskState.FAILED;
        }
        boolean completed = ScanManager.completeScan(player, sr, "@");
        if (!completed) {
            fail("Thaumcraft declined scan for " + label, FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        ResearchManager.scheduleSave(player);
        Map<String, Integer> map = ThaumcraftLookups.aspectMapFromList(aspects);
        result = new ActionResult(
            true, "scanned", List.of(),
            Optional.of(map),
            Optional.empty(), Optional.empty(), Optional.empty(),
            aspects.visSize());
        successMsg = "scanned " + label + " and gained research aspects: " + map;
        return TaskState.SUCCESS;
    }

    // ---- CHARGE_WAND ----

    private TaskState actChargeWand() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!(te instanceof TileNode node)) {
            fail("no aura node at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        int wandSlot = ThaumcraftLookups.findWandSlot(player.inventory, r.wandFilter, r.wandQuery);
        if (wandSlot < 0) {
            fail("you carry no matching Thaumcraft wand", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        moveToMainHand(wandSlot);
        if (chargeTick == 0) {
            TaskState perm = checkPerm(r.pos, true);
            if (perm != null) {
                return perm;
            }
        }

        ItemStack wandStack = player.getHeldItem();
        if (Stacks.isEmpty(wandStack) || !(wandStack.getItem() instanceof ItemWandCasting wand)) {
            fail("wand disappeared from hand", FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }

        player.controls().stop();
        chargeTick++;
        if (chargeTick % CHARGE_INTERVAL_TICKS != 0) {
            return TaskState.RUNNING;
        }

        int rate = 1;
        if (ResearchManager.isResearchComplete(player.getCommandSenderName(), "NODETAPPER1")) {
            rate++;
        }
        if (ResearchManager.isResearchComplete(player.getCommandSenderName(), "NODETAPPER2")) {
            rate++;
        }

        AspectList room = wand.getAspectsWithRoom(wandStack);
        Aspect filter = r.aspectFilter.map(ThaumcraftLookups::parseAspect).orElse(null);
        boolean drainedAny = false;
        AspectList nodeAspects = node.getAspects();
        if (room != null && nodeAspects != null) {
            for (Aspect a : room.getAspects()) {
                if (a == null || (filter != null && a != filter)) {
                    continue;
                }
                int roomCentivis = room.getAmount(a);
                if (roomCentivis <= 0) {
                    continue;
                }
                int nodeAmt = nodeAspects.getAmount(a);
                int available = nodeAmt - r.minKeep;
                if (available <= 0) {
                    continue;
                }
                int want = Math.min(rate, available);
                int overflow = wand.addVis(wandStack, a, want, true);
                int actuallyAdded = want - overflow;
                if (actuallyAdded > 0) {
                    node.takeFromContainer(a, actuallyAdded);
                    chargedByAspect.merge(a.getTag(), actuallyAdded, Integer::sum);
                    drainedAny = true;
                }
            }
        }

        if (drainedAny) {
            node.markDirty();
            world.markBlockForUpdate(r.pos.x(), r.pos.y(), r.pos.z());
            player.inventoryContainer.detectAndSendChanges();
            player.inventory.markDirty();
            return TaskState.RUNNING;
        }

        int total = chargedByAspect.values().stream().mapToInt(Integer::intValue).sum();
        Map<String, Double> finalVis = ThaumcraftLookups.aspectVisMapFromCentivis(wand.getAllVis(wandStack));
        result = new ActionResult(
            true,
            total > 0 ? "charged" : "no_transfer",
            List.of(),
            Optional.of(new LinkedHashMap<>(chargedByAspect)),
            Optional.of(finalVis),
            Optional.empty(),
            Optional.empty(),
            total);
        successMsg = total > 0
            ? "charged wand by " + total + " Vis while keeping node >= " + r.minKeep
            : "no Vis transferred (wand full or node aspects at/below min_keep=" + r.minKeep + ")";
        return TaskState.SUCCESS;
    }

    // ---- ARCANE_CRAFT ----

    private TaskState actArcaneCraft() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!(te instanceof TileArcaneWorkbench wb)) {
            fail("no arcane workbench at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        TaskState perm = checkPerm(r.pos, false);
        if (perm != null) {
            return perm;
        }

        for (int s = 0; s < 9; s++) {
            if (!Stacks.isEmpty(wb.getStackInSlot(s))) {
                fail("arcane workbench grid slot " + s + " is not empty; clear it first", FailureType.UNKNOWN);
                return TaskState.FAILED;
            }
        }

        boolean borrowedWand = false;
        ItemStack existingWand = wb.getStackInSlot(10);
        if (Stacks.isEmpty(existingWand) || !(existingWand.getItem() instanceof ItemWandCasting)) {
            int wandSlot = ThaumcraftLookups.findWandSlot(player.inventory, r.wandFilter, r.wandQuery);
            if (wandSlot < 0) {
                fail("arcane workbench has no wand and you carry no matching wand", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            ItemStack moved = player.inventory.mainInventory[wandSlot];
            player.inventory.mainInventory[wandSlot] = null;
            wb.setInventorySlotContents(10, moved);
            borrowedWand = true;
        }

        List<Integer> placedSlots = new ArrayList<>();
        try {
            for (Map.Entry<Integer, Stacks.Which> e : r.gridSlots.entrySet()) {
                int slotIdx = e.getKey();
                Optional<Stacks.Pick> pickOpt = Stacks.pick(player.inventory, e.getValue());
                if (pickOpt.isEmpty()) {
                    throw new IllegalStateException("missing ingredient for grid slot " + slotIdx + ": " + McRegistries.itemId(e.getValue().item()));
                }
                int invSlot = pickOpt.get().slot();
                ItemStack src = player.inventory.mainInventory[invSlot];
                ItemStack one = src.copy();
                one.stackSize = 1;
                if (src.stackSize <= 1) {
                    player.inventory.mainInventory[invSlot] = null;
                } else {
                    src.stackSize--;
                }
                wb.setInventorySlotContents(slotIdx, one);
                placedSlots.add(slotIdx);
            }

            ItemStack matched = ThaumcraftCraftingManager.findMatchingArcaneRecipe(wb, player);
            if (Stacks.isEmpty(matched)) {
                String lockedResearch = findLockedArcaneResearch(wb, world);
                if (lockedResearch != null) {
                    throw new IllegalStateException("arcane recipe requires locked research: " + lockedResearch);
                }
                throw new IllegalStateException("items placed in arcane workbench do not match any arcane recipe");
            }

            AspectList cost = ThaumcraftCraftingManager.findMatchingArcaneRecipeAspects(wb, player);
            ItemStack wandStack = wb.getStackInSlot(10);
            if (cost != null && cost.size() > 0) {
                if (Stacks.isEmpty(wandStack) || !(wandStack.getItem() instanceof ItemWandCasting wand)) {
                    throw new IllegalStateException("missing wand in arcane workbench slot 10");
                }
                if (!wand.consumeAllVisCrafting(wandStack, player, cost, false)) {
                    throw new IllegalStateException("insufficient Vis in wand for arcane craft; needs " + ThaumcraftLookups.aspectMapFromList(cost));
                }
                wand.consumeAllVisCrafting(wandStack, player, cost, true);
            }

            ItemStack output = matched.copy();
            FMLCommonHandler.instance().firePlayerCraftingEvent(player, output, wb);

            List<String> returnedContainers = new ArrayList<>();
            for (int s = 0; s < 9; s++) {
                ItemStack ing = wb.getStackInSlot(s);
                if (Stacks.isEmpty(ing)) {
                    continue;
                }
                wb.decrStackSize(s, 1);
                if (ing.getItem().hasContainerItem(ing)) {
                    ItemStack cont = ing.getItem().getContainerItem(ing);
                    if (cont != null && cont.isItemStackDamageable() && cont.getItemDamage() > cont.getMaxDamage()) {
                        MinecraftForge.EVENT_BUS.post(new PlayerDestroyItemEvent(player, cont));
                    } else if (!Stacks.isEmpty(cont)) {
                        returnedContainers.add(ThaumcraftLookups.itemKey(cont));
                        giveOrDrop(cont);
                    }
                }
            }
            placedSlots.clear();
            String outKey = ThaumcraftLookups.itemKey(output);
            int outCount = output.stackSize;
            giveOrDrop(output);
            if (borrowedWand) {
                ItemStack wBack = wb.getStackInSlot(10);
                wb.setInventorySlotContents(10, null);
                giveOrDrop(wBack);
                borrowedWand = false;
            }
            wb.markDirty();
            world.markBlockForUpdate(r.pos.x(), r.pos.y(), r.pos.z());
            player.inventoryContainer.detectAndSendChanges();
            player.inventory.markDirty();

            List<String> itemsOut = new ArrayList<>();
            itemsOut.add(outKey + " x" + outCount);
            itemsOut.addAll(returnedContainers);
            result = new ActionResult(
                true, "crafted", itemsOut,
                cost != null && cost.size() > 0 ? Optional.of(ThaumcraftLookups.aspectMapFromList(cost)) : Optional.empty(),
                Optional.empty(),
                Optional.of(ThaumcraftLookups.snapshotWorkbench(world, player, r.pos, wb)),
                Optional.empty(),
                outCount);
            successMsg = "crafted " + outKey + " x" + outCount + " at arcane workbench";
            return TaskState.SUCCESS;
        } catch (IllegalStateException err) {
            restoreWorkbench(wb, placedSlots, borrowedWand);
            wb.markDirty();
            world.markBlockForUpdate(r.pos.x(), r.pos.y(), r.pos.z());
            player.inventoryContainer.detectAndSendChanges();
            player.inventory.markDirty();
            fail(err.getMessage(), err.getMessage().contains("locked research") ? FailureType.REFUSED : FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
    }

    private String findLockedArcaneResearch(TileArcaneWorkbench wb, WorldServer world) {
        ItemStack[] grid = new ItemStack[9];
        int nonEmptyCount = 0;
        for (int i = 0; i < 9; i++) {
            grid[i] = wb.getStackInSlot(i);
            if (!Stacks.isEmpty(grid[i])) {
                nonEmptyCount++;
            }
        }
        if (nonEmptyCount == 0) {
            return null;
        }
        for (Object raw : ThaumcraftApi.getCraftingRecipes()) {
            if (!(raw instanceof IArcaneRecipe ar)) {
                continue;
            }
            String res = ar.getResearch();
            if (res == null || res.isBlank() || ThaumcraftLookups.isResearchUnlocked(player, res)) {
                continue;
            }
            if (ar instanceof ShapedArcaneRecipe shaped && matchesShapedIgnoreResearch(shaped, grid)) {
                return res;
            }
            if (ar instanceof ShapelessArcaneRecipe shapeless && matchesShapelessIgnoreResearch(shapeless, grid, nonEmptyCount)) {
                return res;
            }
        }
        return null;
    }

    private static boolean matchesShapedIgnoreResearch(ShapedArcaneRecipe recipe, ItemStack[] grid) {
        if (recipe.input == null || recipe.width <= 0 || recipe.height <= 0
            || recipe.width > 3 || recipe.height > 3) {
            return false;
        }
        for (int ox = 0; ox <= 3 - recipe.width; ox++) {
            for (int oy = 0; oy <= 3 - recipe.height; oy++) {
                if (checkShapedOffset(recipe, grid, ox, oy, false)
                    || checkShapedOffset(recipe, grid, ox, oy, true)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean checkShapedOffset(
        ShapedArcaneRecipe recipe, ItemStack[] grid, int ox, int oy, boolean mirror) {
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 3; y++) {
                int rx = x - ox;
                int ry = y - oy;
                Object spec = null;
                if (rx >= 0 && ry >= 0 && rx < recipe.width && ry < recipe.height) {
                    int idx = mirror
                        ? (recipe.width - rx - 1) + ry * recipe.width
                        : rx + ry * recipe.width;
                    if (idx >= 0 && idx < recipe.input.length) {
                        spec = recipe.input[idx];
                    }
                }
                ItemStack slot = grid[x + y * 3];
                if (spec == null) {
                    if (!Stacks.isEmpty(slot)) {
                        return false;
                    }
                } else if (!ThaumcraftLookups.matchesIngredient(spec, slot)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean matchesShapelessIgnoreResearch(
        ShapelessArcaneRecipe recipe, ItemStack[] grid, int nonEmptyCount) {
        List<?> inputs = recipe.getInput();
        if (inputs == null || inputs.size() != nonEmptyCount) {
            return false;
        }
        List<Object> remaining = new ArrayList<>(inputs);
        for (ItemStack slot : grid) {
            if (Stacks.isEmpty(slot)) {
                continue;
            }
            boolean matched = false;
            for (int i = 0; i < remaining.size(); i++) {
                if (ThaumcraftLookups.matchesIngredient(remaining.get(i), slot)) {
                    remaining.remove(i);
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
        }
        return remaining.isEmpty();
    }

    private void restoreWorkbench(TileArcaneWorkbench wb, List<Integer> placedSlots, boolean borrowedWand) {
        for (int s : placedSlots) {
            ItemStack st = wb.getStackInSlot(s);
            if (!Stacks.isEmpty(st)) {
                wb.setInventorySlotContents(s, null);
                giveOrDrop(st);
            }
        }
        if (borrowedWand) {
            ItemStack w = wb.getStackInSlot(10);
            if (!Stacks.isEmpty(w)) {
                wb.setInventorySlotContents(10, null);
                giveOrDrop(w);
            }
        }
    }

    // ---- CRUCIBLE_FILL_WATER ----

    private TaskState actCrucibleFillWater() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!(te instanceof TileCrucible crucible)) {
            fail("no crucible at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        TaskState perm = checkPerm(r.pos, false);
        if (perm != null) {
            return perm;
        }

        int filledTotal = 0;
        List<String> returned = new ArrayList<>();
        for (int i = 0; i < r.count; i++) {
            int curAmt = crucible.tank != null ? crucible.tank.getFluidAmount() : 0;
            int cap = crucible.tank != null ? crucible.tank.getCapacity() : 1000;
            if (curAmt >= cap) {
                break;
            }
            Optional<Stacks.Pick> pickOpt = Stacks.pick(player.inventory, r.itemFilter);
            if (pickOpt.isEmpty()) {
                break;
            }
            int slot = pickOpt.get().slot();
            ItemStack stack = player.inventory.mainInventory[slot];
            ItemStack one = stack.copy();
            one.stackSize = 1;

            if (one.getItem() instanceof IFluidContainerItem fci) {
                FluidStack inside = fci.getFluid(one);
                if (inside == null || inside.getFluid() != FluidRegistry.WATER || inside.amount <= 0) {
                    fail("item " + ThaumcraftLookups.itemKey(one) + " does not contain water", FailureType.UNSUPPORTED);
                    return TaskState.FAILED;
                }
                int canFill = crucible.fill(ForgeDirection.UP, inside, false);
                if (canFill <= 0) {
                    break;
                }
                FluidStack drained = fci.drain(one, canFill, true);
                if (drained == null || drained.amount <= 0) {
                    break;
                }
                crucible.fill(ForgeDirection.UP, drained, true);
                replaceSlot(slot, stack, one, returned);
                filledTotal += drained.amount;
            } else {
                FluidStack inside = FluidContainerRegistry.getFluidForFilledItem(one);
                if (inside == null || inside.getFluid() != FluidRegistry.WATER || inside.amount <= 0) {
                    fail("item " + ThaumcraftLookups.itemKey(one) + " is not a valid water container", FailureType.UNSUPPORTED);
                    return TaskState.FAILED;
                }
                int canFill = crucible.fill(ForgeDirection.UP, inside, false);
                if (canFill < inside.amount) {
                    break;
                }
                crucible.fill(ForgeDirection.UP, inside, true);
                ItemStack empty = FluidContainerRegistry.drainFluidContainer(one);
                replaceSlot(slot, stack, empty, returned);
                filledTotal += inside.amount;
            }
        }

        if (filledTotal <= 0) {
            fail("crucible is already full or no compatible water container was consumed", FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        crucible.markDirty();
        world.markBlockForUpdate(r.pos.x(), r.pos.y(), r.pos.z());
        player.inventoryContainer.detectAndSendChanges();
        player.inventory.markDirty();
        result = new ActionResult(
            true, "filled_water", returned,
            Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.of(ThaumcraftLookups.snapshotCrucible(world, player, r.pos, crucible)),
            filledTotal);
        successMsg = "filled " + filledTotal + " mB water into crucible at " + posText(r.pos);
        return TaskState.SUCCESS;
    }

    // ---- CRUCIBLE_CRAFT ----

    private TaskState actCrucibleCraft() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!(te instanceof TileCrucible crucible)) {
            fail("no crucible at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }

        if (crucibleCrafted) {
            pickupWaitTicks++;
            if (pickupWaitTicks < CRUCIBLE_PICKUP_WAIT_TICKS) {
                return TaskState.RUNNING;
            }
            List<String> picked = pickupNearbyOutputs(world);
            result = new ActionResult(
                true, "crafted", picked,
                crucibleEstimate != null ? Optional.of(crucibleEstimate.leftoverByAspect()) : Optional.empty(),
                Optional.empty(), Optional.empty(),
                Optional.of(ThaumcraftLookups.snapshotCrucible(world, player, r.pos, crucible)),
                picked.size());
            successMsg = "crucible alchemy produced " + crucibleOutputKey
                + (picked.isEmpty() ? " (dropped near crucible)" : " -> picked up " + picked);
            return TaskState.SUCCESS;
        }

        if (heatWaitTicks == 0) {
            TaskState perm = checkPerm(r.pos, false);
            if (perm != null) {
                return perm;
            }
        }

        List<CrucibleRecipe> matches = ThaumcraftLookups.findCrucibleRecipes(r.recipeQuery);
        if (matches.isEmpty()) {
            fail("no crucible recipe found matching \"" + r.recipeQuery + "\"", FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        CrucibleRecipe recipe = null;
        for (CrucibleRecipe cr : matches) {
            if (ThaumcraftLookups.isResearchUnlocked(player, cr.key)) {
                recipe = cr;
                break;
            }
        }
        if (recipe == null) {
            fail("crucible recipe \"" + r.recipeQuery + "\" requires locked research: " + matches.get(0).key, FailureType.REFUSED);
            return TaskState.FAILED;
        }

        if (!ThaumcraftLookups.hasCrucibleHeatSource(world, r.pos)) {
            fail("crucible at " + posText(r.pos) + " has no valid heat source directly beneath (lava, fire, or Nitor)", FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        int waterMb = crucible.tank != null ? crucible.tank.getFluidAmount() : 0;
        if (waterMb < ThaumcraftLogic.CRUCIBLE_WATER_PER_CRAFT_MB) {
            fail("crucible has only " + waterMb + " mB water; call thaumcraft.crucible_fill_water first", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        if (crucible.heat < ThaumcraftLogic.CRUCIBLE_BOIL_HEAT) {
            player.controls().stop();
            heatWaitTicks++;
            if (heatWaitTicks > CRUCIBLE_HEAT_MAX_WAIT_TICKS) {
                fail("crucible did not reach boiling heat (151+) within " + CRUCIBLE_HEAT_MAX_WAIT_TICKS + " ticks (heat=" + crucible.heat + ")", FailureType.UNKNOWN);
                return TaskState.FAILED;
            }
            return TaskState.RUNNING;
        }

        // 校验并解析投入源质物与触媒槽位（使用虚拟副本避免改背包）
        ItemStack[] simInv = new ItemStack[player.inventory.mainInventory.length];
        for (int i = 0; i < simInv.length; i++) {
            ItemStack st = player.inventory.mainInventory[i];
            simInv[i] = Stacks.isEmpty(st) ? null : st.copy();
        }
        List<ItemStack> toDissolve = new ArrayList<>();
        List<Integer> dissolveSlots = new ArrayList<>();
        Map<String, Integer> addedAspects = new LinkedHashMap<>();
        for (Stacks.Which which : r.crucibleInputs) {
            int slot = pickFromArray(simInv, which);
            if (slot < 0) {
                fail("missing crucible input item: " + McRegistries.itemId(which.item()), FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            ItemStack one = simInv[slot].copy();
            one.stackSize = 1;
            consumeOneFromArray(simInv, slot);
            AspectList objTags = ThaumcraftLookups.readItemAspects(one);
            if (objTags == null || objTags.size() <= 0) {
                fail("crucible input item " + ThaumcraftLookups.itemKey(one) + " has no Thaumcraft aspects", FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            toDissolve.add(one);
            dissolveSlots.add(slot);
            for (Aspect a : objTags.getAspects()) {
                if (a != null) {
                    addedAspects.merge(a.getTag(), objTags.getAmount(a), Integer::sum);
                }
            }
        }

        int catalystSlot = -1;
        ItemStack catalystOne = null;
        if (r.catalystFilter.isPresent()) {
            catalystSlot = pickFromArray(simInv, r.catalystFilter.get());
            if (catalystSlot < 0) {
                fail("missing catalyst item: " + McRegistries.itemId(r.catalystFilter.get().item()), FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            catalystOne = simInv[catalystSlot].copy();
            catalystOne.stackSize = 1;
            if (!recipe.catalystMatches(catalystOne)) {
                fail("item " + ThaumcraftLookups.itemKey(catalystOne) + " does not match catalyst for " + ThaumcraftLookups.itemKey(recipe.getRecipeOutput()), FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
        } else {
            for (int i = 0; i < simInv.length; i++) {
                if (!Stacks.isEmpty(simInv[i]) && recipe.catalystMatches(simInv[i])) {
                    catalystSlot = i;
                    catalystOne = simInv[i].copy();
                    catalystOne.stackSize = 1;
                    break;
                }
            }
            if (catalystOne == null) {
                fail("missing catalyst (" + ThaumcraftLookups.describeIngredient(recipe.catalyst) + ") for " + ThaumcraftLookups.itemKey(recipe.getRecipeOutput()), FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
        }

        Map<String, Integer> currentAspects = ThaumcraftLookups.aspectMapFromList(crucible.aspects);
        Map<String, Integer> needAspects = ThaumcraftLookups.aspectMapFromList(recipe.aspects);
        CruciblePlanEstimate est = ThaumcraftLogic.estimateCrucibleExcess(currentAspects, addedAspects, needAspects, crucible.maxTags);
        if (!est.canCraft()) {
            fail("crucible aspects insufficient for " + ThaumcraftLookups.itemKey(recipe.getRecipeOutput()) + "; missing " + est.missingAspects(), FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        if (est.overflowTags() > 0) {
            fail("refusing crucible craft to prevent flux overflow: total tags would reach " + est.afterAddTotal() + " > " + crucible.maxTags, FailureType.REFUSED);
            return TaskState.FAILED;
        }
        if (est.leftoverTotal() > r.maxFlux) {
            fail("refusing crucible craft: leftover aspects=" + est.leftoverTotal() + " " + est.leftoverByAspect() + " exceeds max_flux=" + r.maxFlux, FailureType.REFUSED);
            return TaskState.FAILED;
        }

        // 真实消耗玩家背包物品并通过 EntityItem("thrower") 调用 TileCrucible.attemptSmelt（按模拟阶段命中的槽位逐一消耗，确保与模拟要素完全一致）
        for (int i = 0; i < dissolveSlots.size(); i++) {
            int slot = dissolveSlots.get(i);
            Stacks.Which which = r.crucibleInputs.get(i);
            ItemStack live = player.inventory.mainInventory[slot];
            if (Stacks.isEmpty(live) || !which.matches(live)) {
                fail("crucible input disappeared during craft", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            ItemStack one = live.copy();
            one.stackSize = 1;
            consumeOneFromArray(player.inventory.mainInventory, slot);
            EntityItem ei = makeThrowerEntity(world, one);
            crucible.attemptSmelt(ei);
            if (!ei.isDead && !Stacks.isEmpty(ei.getEntityItem())) {
                giveOrDrop(ei.getEntityItem());
            }
        }

        // 投入触媒触发合成（优先使用模拟阶段命中的槽位）
        int liveCatSlot = (catalystSlot >= 0
            && !Stacks.isEmpty(player.inventory.mainInventory[catalystSlot])
            && (r.catalystFilter.isPresent()
                ? r.catalystFilter.get().matches(player.inventory.mainInventory[catalystSlot])
                : recipe.catalystMatches(player.inventory.mainInventory[catalystSlot])))
            ? catalystSlot
            : findCatalystSlot(player.inventory.mainInventory, recipe, r.catalystFilter);
        if (liveCatSlot < 0) {
            fail("catalyst disappeared before triggering crucible craft", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        ItemStack liveCatOne = player.inventory.mainInventory[liveCatSlot].copy();
        liveCatOne.stackSize = 1;
        consumeOneFromArray(player.inventory.mainInventory, liveCatSlot);
        EntityItem catEi = makeThrowerEntity(world, liveCatOne);
        crucible.attemptSmelt(catEi);
        if (!catEi.isDead && !Stacks.isEmpty(catEi.getEntityItem())) {
            giveOrDrop(catEi.getEntityItem());
            fail("crucible did not consume catalyst for " + ThaumcraftLookups.itemKey(recipe.getRecipeOutput()), FailureType.UNKNOWN);
            return TaskState.FAILED;
        }

        crucible.markDirty();
        world.markBlockForUpdate(r.pos.x(), r.pos.y(), r.pos.z());
        player.inventoryContainer.detectAndSendChanges();
        player.inventory.markDirty();

        crucibleEstimate = est;
        crucibleOutputKey = ThaumcraftLookups.itemKey(recipe.getRecipeOutput());
        crucibleCrafted = true;
        pickupWaitTicks = 0;
        return TaskState.RUNNING;
    }

    private EntityItem makeThrowerEntity(WorldServer world, ItemStack one) {
        EntityItem ei = new EntityItem(world, r.pos.x() + 0.5, r.pos.y() + 0.9, r.pos.z() + 0.5, one);
        ei.getEntityData().setString("thrower", player.getCommandSenderName());
        return ei;
    }

    private List<String> pickupNearbyOutputs(WorldServer world) {
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(
            r.pos.x() - 2.0, r.pos.y() - 1.0, r.pos.z() - 2.0,
            r.pos.x() + 3.0, r.pos.y() + 3.0, r.pos.z() + 3.0);
        List<?> entities = world.getEntitiesWithinAABB(EntityItem.class, box);
        List<String> picked = new ArrayList<>();
        for (Object obj : entities) {
            if (!(obj instanceof EntityItem ei) || ei.isDead) {
                continue;
            }
            ItemStack st = ei.getEntityItem();
            if (Stacks.isEmpty(st)) {
                continue;
            }
            ItemStack copy = st.copy();
            if (player.inventory.addItemStackToInventory(copy)) {
                picked.add(ThaumcraftLookups.itemKey(st) + " x" + st.stackSize);
                ei.setDead();
            } else if (copy.stackSize < st.stackSize) {
                int moved = st.stackSize - copy.stackSize;
                picked.add(ThaumcraftLookups.itemKey(st) + " x" + moved);
                ei.setEntityItemStack(copy);
            }
        }
        player.inventoryContainer.detectAndSendChanges();
        player.inventory.markDirty();
        return picked;
    }

    // ---- 通用辅助 ----

    private Entity findEntityByUuid(WorldServer world) {
        if (r.entityUuid == null) {
            return null;
        }
        for (Object o : world.loadedEntityList) {
            if (o instanceof Entity e && r.entityUuid.equals(e.getUniqueID())) {
                return e;
            }
        }
        return null;
    }

    private static int pickFromArray(ItemStack[] inv, Stacks.Which which) {
        for (int i = 0; i < inv.length; i++) {
            if (!Stacks.isEmpty(inv[i]) && which.matches(inv[i])) {
                return i;
            }
        }
        return -1;
    }

    private static int findCatalystSlot(ItemStack[] inv, CrucibleRecipe recipe, Optional<Stacks.Which> filter) {
        if (filter.isPresent()) {
            return pickFromArray(inv, filter.get());
        }
        for (int i = 0; i < inv.length; i++) {
            if (!Stacks.isEmpty(inv[i]) && recipe.catalystMatches(inv[i])) {
                return i;
            }
        }
        return -1;
    }

    private static void consumeOneFromArray(ItemStack[] inv, int slot) {
        ItemStack st = inv[slot];
        if (st == null) {
            return;
        }
        if (st.stackSize <= 1) {
            inv[slot] = null;
        } else {
            st.stackSize--;
        }
    }

    private void replaceSlot(int slot, ItemStack stack, ItemStack returned, List<String> log) {
        if (!Stacks.isEmpty(returned)) {
            log.add(ThaumcraftLookups.itemKey(returned));
        }
        if (stack.stackSize <= 1) {
            player.inventory.mainInventory[slot] = Stacks.isEmpty(returned) ? null : returned;
            return;
        }
        stack.stackSize--;
        if (!Stacks.isEmpty(returned)) {
            giveOrDrop(returned);
        }
    }

    private void giveOrDrop(ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return;
        }
        if (!player.inventory.addItemStackToInventory(stack)) {
            player.dropPlayerItemWithRandomChoice(stack, false);
        }
    }

    private void moveToMainHand(int slot) {
        int cur = player.inventory.currentItem;
        if (slot == cur) {
            return;
        }
        if (slot < 9) {
            player.inventory.currentItem = slot;
            player.inventoryContainer.detectAndSendChanges();
            return;
        }
        ItemStack target = player.inventory.mainInventory[slot];
        player.inventory.mainInventory[slot] = player.inventory.mainInventory[cur];
        player.inventory.mainInventory[cur] = target;
        player.inventoryContainer.detectAndSendChanges();
        player.inventory.markDirty();
    }

    private static String posText(BlockPos pos) {
        return pos.x() + "," + pos.y() + "," + pos.z();
    }
}
