package com.liansishen.numen.plugins.thaumcraft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;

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
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftPhase2Lookups.Phase2ActionResult;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftPhase2TaskRecord.ActionKind;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftPhase2TaskRecord.HexPlacement;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftResearchSolver.InfusionStabilityEstimate;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftResearchSolver.Placement;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftResearchSolver.SolveResult;

import thaumcraft.api.IScribeTools;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.aspects.IAspectContainer;
import thaumcraft.api.crafting.InfusionRecipe;
import thaumcraft.api.research.ResearchCategories;
import thaumcraft.api.research.ResearchItem;
import thaumcraft.common.Thaumcraft;
import thaumcraft.common.config.ConfigItems;
import thaumcraft.common.items.ItemEssence;
import thaumcraft.common.items.ItemResearchNotes;
import thaumcraft.common.items.wands.ItemWandCasting;
import thaumcraft.common.lib.crafting.ThaumcraftCraftingManager;
import thaumcraft.common.lib.research.PlayerKnowledge;
import thaumcraft.common.lib.research.ResearchManager;
import thaumcraft.common.lib.research.ResearchNoteData;
import thaumcraft.common.tiles.TileAlchemyFurnace;
import thaumcraft.common.tiles.TileAlembic;
import thaumcraft.common.tiles.TileEssentiaReservoir;
import thaumcraft.common.tiles.TileInfusionMatrix;
import thaumcraft.common.tiles.TileJarFillable;
import thaumcraft.common.tiles.TileJarFillableVoid;
import thaumcraft.common.tiles.TilePedestal;
import thaumcraft.common.tiles.TileResearchTable;
import thaumcraft.common.tiles.TileTubeFilter;
import thaumcraft.common.tiles.TileTubeValve;

/**
 * 神秘时代（Thaumcraft 4）Phase 2 真实任务执行器：
 * 覆盖研究台（制笔记、要素合成、求解、复制）、源质蒸馏/转移/配置与注魔祭坛稳定度及安全注魔。
 */
final class ThaumcraftPhase2Task extends InReachTask<ThaumcraftPhase2TaskRecord, Phase2ActionResult> {

    private boolean infusionWaiting;
    private int infusionWaitTicks;
    private String expectedInfusionOutput;
    private Phase2ActionResult result;
    private String successMsg = "done";

    ThaumcraftPhase2Task(NumenPlayer player, ThaumcraftPhase2TaskRecord record) {
        super(player, record);
    }

    @Override
    protected List<Precondition> preconditions() {
        WorldServer world = player.getServerForPlayer();
        return switch (r.kind) {
            case CREATE_RESEARCH_NOTE -> List.of(
                () -> r.researchKey != null && !r.researchKey.isBlank()
                    ? null
                    : new Precondition.Failure("research key must not be blank", FailureType.UNSUPPORTED));
            case COMBINE_ASPECTS, RESEARCH_SOLVE, DUPLICATE_RESEARCH -> List.of(
                () -> world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof TileResearchTable
                    ? null
                    : new Precondition.Failure("no Thaumcraft research table at " + posText(r.pos), FailureType.UNSUPPORTED));
            case ESSENTIA_SMELT -> List.of(
                () -> world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof TileAlchemyFurnace
                    ? null
                    : new Precondition.Failure("no Thaumcraft alchemy furnace at " + posText(r.pos), FailureType.UNSUPPORTED));
            case ESSENTIA_TRANSFER -> List.of(
                () -> isTransferableEssentiaTile(world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()))
                    ? null
                    : new Precondition.Failure("no alembic, jar, or reservoir at " + posText(r.pos), FailureType.UNSUPPORTED));
            case ESSENTIA_CONFIGURE -> List.of(
                () -> isConfigurableEssentiaTile(world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()))
                    ? null
                    : new Precondition.Failure("no valve tube, filter tube, or fillable jar at " + posText(r.pos), FailureType.UNSUPPORTED));
            case PEDESTAL_OP -> List.of(
                () -> world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof TilePedestal
                    ? null
                    : new Precondition.Failure("no Thaumcraft pedestal at " + posText(r.pos), FailureType.UNSUPPORTED));
            case INFUSION_START -> List.of(
                () -> world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof TileInfusionMatrix
                    ? null
                    : new Precondition.Failure("no Thaumcraft Runic Matrix at " + posText(r.pos), FailureType.UNSUPPORTED),
                () -> ThaumcraftLookups.findWandSlot(player.inventory, r.wandFilter, r.wandQuery) >= 0
                    ? null
                    : new Precondition.Failure("you carry no matching Thaumcraft wand", FailureType.NO_MATERIAL));
        };
    }

    @Override
    protected Arrival approach() {
        BlockPos selfPos = new BlockPos(
            (int) Math.floor(player.posX),
            (int) Math.floor(player.posY),
            (int) Math.floor(player.posZ));
        if (r.kind == ActionKind.CREATE_RESEARCH_NOTE || r.pos == null) {
            return Arrival.use(selfPos);
        }
        return Arrival.use(r.pos);
    }

    @Override
    protected boolean reached() {
        if (r.kind == ActionKind.CREATE_RESEARCH_NOTE || r.pos == null || infusionWaiting) {
            return true;
        }
        return bodySettled() && player.mouse().reaches(r.pos);
    }

    @Override
    protected TaskState act() {
        return switch (r.kind) {
            case CREATE_RESEARCH_NOTE -> actCreateResearchNote();
            case COMBINE_ASPECTS -> actCombineAspects();
            case RESEARCH_SOLVE -> actResearchSolve();
            case DUPLICATE_RESEARCH -> actDuplicateResearch();
            case ESSENTIA_SMELT -> actEssentiaSmelt();
            case ESSENTIA_TRANSFER -> actEssentiaTransfer();
            case ESSENTIA_CONFIGURE -> actEssentiaConfigure();
            case PEDESTAL_OP -> actPedestalOp();
            case INFUSION_START -> actInfusionStart();
        };
    }

    @Override
    protected Phase2ActionResult value() {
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

    // ---- 1. CREATE_RESEARCH_NOTE ----

    private TaskState actCreateResearchNote() {
        WorldServer world = player.getServerForPlayer();
        String pName = player.getCommandSenderName();
        String key = r.researchKey.trim();
        ResearchItem ri = ResearchCategories.getResearch(key);
        if (ri == null) {
            fail("unknown Thaumcraft research key: " + key, FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        if (ResearchManager.isResearchComplete(pName, key)) {
            fail("research " + key + " is already unlocked", FailureType.REFUSED);
            return TaskState.FAILED;
        }
        if (ri.isAutoUnlock() || ri.isVirtual() || ri.isStub()) {
            fail("research " + key + " cannot be created as a research note (auto-unlock/virtual/stub)", FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        if (ri.getResearchPrimaryTag() == null) {
            fail("research " + key + " has no primary aspect tag and cannot be drafted as a note", FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        if (!ResearchManager.doesPlayerHaveRequisites(pName, key)) {
            fail("missing prerequisites for research " + key, FailureType.REFUSED);
            return TaskState.FAILED;
        }
        int existingSlot = ResearchManager.getResearchSlot(player, key);
        if (existingSlot >= 0) {
            ItemStack existing = player.inventory.getStackInSlot(existingSlot);
            String noteKey = ThaumcraftLookups.itemKey(existing);
            if (noteKey.isEmpty()) {
                noteKey = McRegistries.itemId(ConfigItems.itemResearchNotes) + "@" + existing.getItemDamage();
            }
            result = new Phase2ActionResult(
                true, "already_exists", List.of(noteKey), Optional.empty(), 0, Optional.of(key));
            successMsg = "research note for " + key + " already in inventory (" + noteKey + ")";
            return TaskState.SUCCESS;
        }
        if (findItemSlot(Items.paper, -1) < 0) {
            fail("you carry no minecraft:paper to create a research note", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        if (!ResearchManager.consumeInkFromPlayer(player, false)) {
            fail("you carry no scribing tools with ink to create a research note", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        TaskState perm = checkPerm(null, false);
        if (perm != null) {
            return perm;
        }

        ItemStack created = ResearchManager.createResearchNoteForPlayer(world, player, key);
        if (created == null) {
            fail("Thaumcraft declined creating research note for " + key, FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        player.inventoryContainer.detectAndSendChanges();
        player.inventory.markDirty();
        int newSlot = ResearchManager.getResearchSlot(player, key);
        String noteKey = newSlot >= 0
            ? ThaumcraftLookups.itemKey(player.inventory.getStackInSlot(newSlot))
            : ThaumcraftLookups.itemKey(created);
        if (noteKey.isEmpty()) {
            noteKey = McRegistries.itemId(ConfigItems.itemResearchNotes) + "@" + created.getItemDamage();
        }
        result = new Phase2ActionResult(
            true, "created", List.of(noteKey), Optional.empty(), 1, Optional.of(key));
        successMsg = "created research note for " + key + " (" + noteKey + ")";
        return TaskState.SUCCESS;
    }

    // ---- 2. COMBINE_ASPECTS ----

    private TaskState actCombineAspects() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!(te instanceof TileResearchTable rt)) {
            fail("no research table at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        TaskState perm = checkPerm(r.pos, false);
        if (perm != null) {
            return perm;
        }

        Aspect a1 = ThaumcraftLookups.parseAspect(r.aspect1);
        Aspect a2 = ThaumcraftLookups.parseAspect(r.aspect2);
        if (a1 == null || a2 == null) {
            fail("unknown aspect(s): " + r.aspect1 + ", " + r.aspect2, FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        Aspect combo = ResearchManager.getCombinationResult(a1, a2);
        if (combo == null) {
            fail(a1.getTag() + " + " + a2.getTag() + " do not combine into any Thaumcraft aspect", FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }

        String pName = player.getCommandSenderName();
        PlayerKnowledge pk = Thaumcraft.proxy.getPlayerKnowledge();
        if (!pk.hasDiscoveredAspect(pName, a1) || !pk.hasDiscoveredAspect(pName, a2)) {
            fail("you must discover both " + a1.getTag() + " and " + a2.getTag() + " before combining them", FailureType.REFUSED);
            return TaskState.FAILED;
        }

        int have1 = pk.getAspectPoolFor(pName, a1) + (rt.bonusAspects != null ? rt.bonusAspects.getAmount(a1) : 0);
        int have2 = pk.getAspectPoolFor(pName, a2) + (rt.bonusAspects != null ? rt.bonusAspects.getAmount(a2) : 0);
        if (a1 == a2) {
            if (have1 < 2 * r.count) {
                fail("insufficient " + a1.getTag() + " points: need " + (2 * r.count) + ", have " + have1, FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
        } else if (have1 < r.count || have2 < r.count) {
            fail("insufficient aspect points for " + r.count + "x combine: "
                + a1.getTag() + "=" + have1 + ", " + a2.getTag() + "=" + have2, FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }

        int spentBonus1 = 0;
        int spentBonus2 = 0;
        for (int i = 0; i < r.count; i++) {
            if (deductOneAspectPoint(pName, pk, rt, a1)) {
                spentBonus1++;
            }
            if (deductOneAspectPoint(pName, pk, rt, a2)) {
                spentBonus2++;
            }
            pk.addDiscoveredAspect(pName, combo);
            pk.addAspectPool(pName, combo, (short) 1);
        }
        ResearchManager.scheduleSave(player);
        rt.markDirty();
        world.markBlockForUpdate(r.pos.x(), r.pos.y(), r.pos.z());

        Map<String, Integer> summary = new LinkedHashMap<>();
        summary.put(combo.getTag(), (int) pk.getAspectPoolFor(pName, combo));
        summary.put(a1.getTag(), (int) pk.getAspectPoolFor(pName, a1));
        if (a2 != a1) {
            summary.put(a2.getTag(), (int) pk.getAspectPoolFor(pName, a2));
        }
        String detail = "created " + r.count + "x " + combo.getTag()
            + " (bonusUsed=" + (spentBonus1 + spentBonus2) + ")";
        result = new Phase2ActionResult(true, "combined", List.of(), Optional.of(summary), r.count, Optional.of(detail));
        successMsg = detail;
        return TaskState.SUCCESS;
    }

    private static boolean deductOneAspectPoint(String pName, PlayerKnowledge pk, TileResearchTable rt, Aspect a) {
        if (pk.getAspectPoolFor(pName, a) > 0) {
            pk.addAspectPool(pName, a, (short) -1);
            return false;
        }
        if (rt.bonusAspects != null && rt.bonusAspects.getAmount(a) > 0) {
            rt.bonusAspects.remove(a, 1);
            return true;
        }
        return false;
    }

    // ---- 3. RESEARCH_SOLVE ----

    private TaskState actResearchSolve() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!(te instanceof TileResearchTable rt)) {
            fail("no research table at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        TaskState perm = checkPerm(r.pos, false);
        if (perm != null) {
            return perm;
        }

        // 1. 确保槽 0 有可用文具
        if (!ResearchManager.consumeInkFromTable(rt.getStackInSlot(0), false)) {
            int scribeSlot = findUsableScribeSlot();
            if (scribeSlot < 0) {
                fail("research table has no ink and you carry no usable scribing tools", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            ItemStack moved = player.inventory.mainInventory[scribeSlot];
            player.inventory.mainInventory[scribeSlot] = null;
            rt.setInventorySlotContents(0, moved);
        }

        // 2. 确保槽 1 有目标研究笔记
        if (Stacks.isEmpty(rt.getStackInSlot(1)) || !(rt.getStackInSlot(1).getItem() instanceof ItemResearchNotes)) {
            int noteSlot = findIncompleteNoteSlot(r.itemFilter);
            if (noteSlot < 0) {
                fail("research table has no research note and no matching incomplete note in inventory", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            ItemStack moved = player.inventory.mainInventory[noteSlot].copy();
            moved.stackSize = 1;
            consumeOne(player.inventory.mainInventory, noteSlot);
            rt.setInventorySlotContents(1, moved);
        }

        rt.gatherResults();
        ItemStack noteStack = rt.getStackInSlot(1);
        ResearchNoteData data = rt.data != null ? rt.data : ResearchManager.getData(noteStack);
        if (data == null) {
            fail("unable to read research note data from slot 1", FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        if (noteStack.getItemDamage() >= 64 || data.isComplete()) {
            List<String> out = new ArrayList<>();
            if (r.takeNote) {
                String k = ThaumcraftLookups.itemKey(noteStack);
                rt.setInventorySlotContents(1, null);
                giveOrDrop(noteStack);
                out.add(k);
            }
            syncAll(world, rt);
            result = new Phase2ActionResult(true, "already_complete", out, Optional.empty(), 0, Optional.of(data.key == null ? "" : data.key));
            successMsg = "research note " + data.key + " is already complete";
            return TaskState.SUCCESS;
        }

        List<HexPlacement> plan = new ArrayList<>();
        if (r.autoSolve) {
            Map<String, Set<String>> graph = ThaumcraftPhase2Lookups.buildDiscoveredAspectGraph(player);
            Map<String, Integer> avail = ThaumcraftPhase2Lookups.buildAvailableAspectPoints(player, rt);
            List<ThaumcraftResearchSolver.Cell> cells = ThaumcraftPhase2Lookups.extractSolverCells(data);
            SolveResult solved = ThaumcraftResearchSolver.solve(cells, graph, avail);
            if (!solved.solved()) {
                syncAll(world, rt);
                fail(solved.reason(), FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            for (Placement p : solved.placements()) {
                plan.add(new HexPlacement(p.q(), p.r(), p.aspect()));
            }
        } else {
            plan.addAll(r.placements);
        }

        int applied = 0;
        Map<String, Integer> usedAspects = new LinkedHashMap<>();
        String pName = player.getCommandSenderName();
        PlayerKnowledge pk = Thaumcraft.proxy.getPlayerKnowledge();
        for (HexPlacement step : plan) {
            ItemStack curNote = rt.getStackInSlot(1);
            if (Stacks.isEmpty(curNote) || curNote.getItemDamage() >= 64 || (rt.data != null && rt.data.isComplete())) {
                break;
            }
            if (!ResearchManager.consumeInkFromTable(rt.getStackInSlot(0), false)) {
                syncAll(world, rt);
                fail("scribing tools ran out of ink after " + applied + " placement(s)", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            Aspect asp = null;
            if (step.aspect() != null && !step.aspect().isBlank()) {
                asp = ThaumcraftLookups.parseAspect(step.aspect());
                if (asp == null) {
                    syncAll(world, rt);
                    fail("unknown aspect in placement: " + step.aspect(), FailureType.UNSUPPORTED);
                    return TaskState.FAILED;
                }
                if (!pk.hasDiscoveredAspect(pName, asp)) {
                    syncAll(world, rt);
                    fail("aspect " + asp.getTag() + " is not yet discovered", FailureType.REFUSED);
                    return TaskState.FAILED;
                }
                int pts = pk.getAspectPoolFor(pName, asp) + (rt.bonusAspects != null ? rt.bonusAspects.getAmount(asp) : 0);
                if (pts <= 0) {
                    syncAll(world, rt);
                    fail("insufficient points for aspect " + asp.getTag() + " after " + applied + " placement(s)", FailureType.NO_MATERIAL);
                    return TaskState.FAILED;
                }
            }
            rt.placeAspect(step.q(), step.r(), asp, player);
            applied++;
            if (asp != null) {
                usedAspects.merge(asp.getTag(), 1, Integer::sum);
            }
        }

        rt.gatherResults();
        ItemStack afterNote = rt.getStackInSlot(1);
        ResearchNoteData afterData = rt.data != null ? rt.data : ResearchManager.getData(afterNote);
        boolean completed = !Stacks.isEmpty(afterNote)
            && (afterNote.getItemDamage() >= 64 || (afterData != null && afterData.isComplete()));
        List<String> returned = new ArrayList<>();
        String resKey = afterData != null && afterData.key != null ? afterData.key : "";
        if (completed && r.takeNote && !Stacks.isEmpty(afterNote)) {
            String noteKey = ThaumcraftLookups.itemKey(afterNote);
            int noteCount = afterNote.stackSize;
            rt.setInventorySlotContents(1, null);
            giveOrDrop(afterNote);
            returned.add(noteKey + " x" + noteCount);
        }
        syncAll(world, rt);

        String status = completed ? "completed" : "placed";
        result = new Phase2ActionResult(
            true, status, returned,
            usedAspects.isEmpty() ? Optional.empty() : Optional.of(usedAspects),
            applied,
            Optional.of(resKey));
        successMsg = (completed ? "completed research note " : "placed " + applied + " aspect(s) on ") + resKey;
        return TaskState.SUCCESS;
    }

    // ---- 4. DUPLICATE_RESEARCH ----

    private TaskState actDuplicateResearch() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!(te instanceof TileResearchTable rt)) {
            fail("no research table at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        TaskState perm = checkPerm(r.pos, false);
        if (perm != null) {
            return perm;
        }

        if (Stacks.isEmpty(rt.getStackInSlot(1)) || !(rt.getStackInSlot(1).getItem() instanceof ItemResearchNotes)
            || rt.getStackInSlot(1).getItemDamage() != 64) {
            int doneSlot = findCompletedNoteSlot();
            if (doneSlot < 0) {
                fail("research table has no completed note (damage 64) and none carried in inventory", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            if (!Stacks.isEmpty(rt.getStackInSlot(1))) {
                fail("research table slot 1 is occupied by an incomplete note", FailureType.UNKNOWN);
                return TaskState.FAILED;
            }
            ItemStack moved = player.inventory.mainInventory[doneSlot].copy();
            moved.stackSize = 1;
            consumeOne(player.inventory.mainInventory, doneSlot);
            rt.setInventorySlotContents(1, moved);
        }

        if (findItemSlot(Items.paper, -1) < 0) {
            fail("you carry no minecraft:paper required to duplicate research", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        if (findItemSlot(Items.dye, 0) < 0) {
            fail("you carry no black ink sac (minecraft:dye@0) required to duplicate research", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }

        rt.gatherResults();
        ItemStack noteBefore = rt.getStackInSlot(1);
        ResearchNoteData dataBefore = rt.data != null ? rt.data : ResearchManager.getData(noteBefore);
        int sizeBefore = noteBefore.stackSize;
        int copiesBefore = dataBefore != null ? dataBefore.copies : 0;
        String resKey = dataBefore != null && dataBefore.key != null ? dataBefore.key : "";

        rt.duplicate(player);
        rt.gatherResults();

        ItemStack noteAfter = rt.getStackInSlot(1);
        ResearchNoteData dataAfter = rt.data != null ? rt.data : ResearchManager.getData(noteAfter);
        int sizeAfter = Stacks.isEmpty(noteAfter) ? 0 : noteAfter.stackSize;
        int copiesAfter = dataAfter != null ? dataAfter.copies : copiesBefore;
        if (copiesAfter <= copiesBefore && sizeAfter <= sizeBefore) {
            syncAll(world, rt);
            fail("research duplication failed for " + resKey + " (check aspect points, paper, and ink sac)", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }

        List<String> returned = new ArrayList<>();
        if (r.takeNote && !Stacks.isEmpty(noteAfter)) {
            String noteKey = ThaumcraftLookups.itemKey(noteAfter);
            int taken = noteAfter.stackSize;
            rt.setInventorySlotContents(1, null);
            giveOrDrop(noteAfter);
            returned.add(noteKey + " x" + taken);
        }
        syncAll(world, rt);

        result = new Phase2ActionResult(
            true, "duplicated", returned, Optional.empty(), copiesAfter, Optional.of(resKey));
        successMsg = "duplicated completed research note " + resKey + " (copies=" + copiesAfter + ")";
        return TaskState.SUCCESS;
    }

    // ---- 5. ESSENTIA_SMELT ----

    private TaskState actEssentiaSmelt() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!(te instanceof TileAlchemyFurnace furnace)) {
            fail("no alchemy furnace at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        if (r.itemFilter.isEmpty() && r.fuelFilter.isEmpty()) {
            fail("provide at least one of item or fuel for essentia_smelt", FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        TaskState perm = checkPerm(r.pos, false);
        if (perm != null) {
            return perm;
        }

        List<String> movedLog = new ArrayList<>();
        int movedTotal = 0;

        if (r.itemFilter.isPresent()) {
            int added = insertIntoFurnaceSlot(furnace, 0, r.itemFilter.get(), r.count, false, movedLog);
            if (added <= 0) {
                fail("no compatible aspect-bearing item inserted into alchemy furnace slot 0", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            movedTotal += added;
        }
        if (r.fuelFilter.isPresent()) {
            int added = insertIntoFurnaceSlot(furnace, 1, r.fuelFilter.get(), r.fuelCount, true, movedLog);
            if (added <= 0) {
                fail("no valid fuel inserted into alchemy furnace slot 1", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            movedTotal += added;
        }

        syncAll(world, furnace);
        result = new Phase2ActionResult(
            true, "loaded", movedLog, Optional.empty(), movedTotal,
            Optional.of("burning=" + furnace.isBurning()));
        successMsg = "loaded alchemy furnace at " + posText(r.pos) + ": " + movedLog;
        return TaskState.SUCCESS;
    }

    private int insertIntoFurnaceSlot(
        TileAlchemyFurnace furnace, int slot, Stacks.Which which, int maxCount, boolean isFuel, List<String> log) {
        int inserted = 0;
        String lastKey = "";
        for (int i = 0; i < maxCount; i++) {
            Optional<Stacks.Pick> pickOpt = Stacks.pick(player.inventory, which);
            if (pickOpt.isEmpty()) {
                break;
            }
            int invSlot = pickOpt.get().slot();
            ItemStack src = player.inventory.mainInventory[invSlot];
            ItemStack one = src.copy();
            one.stackSize = 1;
            if (isFuel) {
                if (!TileAlchemyFurnace.isItemFuel(one)) {
                    break;
                }
            } else if (!furnace.isItemValidForSlot(0, one)) {
                break;
            }
            ItemStack cur = furnace.getStackInSlot(slot);
            if (Stacks.isEmpty(cur)) {
                lastKey = ThaumcraftLookups.itemKey(one);
                furnace.setInventorySlotContents(slot, one);
            } else if (Stacks.sameKind(cur, one) && cur.stackSize < cur.getMaxStackSize()
                && cur.stackSize < furnace.getInventoryStackLimit()) {
                lastKey = ThaumcraftLookups.itemKey(one);
                cur.stackSize++;
                furnace.setInventorySlotContents(slot, cur);
            } else {
                break;
            }
            consumeOne(player.inventory.mainInventory, invSlot);
            inserted++;
        }
        if (inserted > 0) {
            log.add(lastKey + " x" + inserted);
        }
        return inserted;
    }

    // ---- 6. ESSENTIA_TRANSFER ----

    private TaskState actEssentiaTransfer() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!isTransferableEssentiaTile(te)) {
            fail("no alembic, jar, or reservoir at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        TaskState perm = checkPerm(r.pos, false);
        if (perm != null) {
            return perm;
        }

        if ("fill_phial".equals(r.mode)) {
            return transferFillPhial(world, te);
        }
        return transferEmptyPhial(world, te);
    }

    private TaskState transferFillPhial(WorldServer world, TileEntity te) {
        IAspectContainer container = (IAspectContainer) te;
        Aspect filter = parseOptionalAspect(r.aspect1);
        if (r.aspect1 != null && !r.aspect1.isBlank() && filter == null) {
            fail("unknown aspect: " + r.aspect1, FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }

        int transferred = 0;
        List<String> produced = new ArrayList<>();
        Map<String, Integer> delta = new LinkedHashMap<>();

        for (int i = 0; i < r.count; i++) {
            int emptySlot = findItemSlot(ConfigItems.itemEssence, 0);
            if (emptySlot < 0) {
                break;
            }
            Aspect target = pickAspectWithAmount(container, te, filter, 8);
            if (target == null) {
                break;
            }
            if (!container.takeFromContainer(target, 8)) {
                break;
            }
            consumeOne(player.inventory.mainInventory, emptySlot);
            ItemStack filled = new ItemStack(ConfigItems.itemEssence, 1, 1);
            ((ItemEssence) ConfigItems.itemEssence).setAspects(filled, new AspectList().add(target, 8));
            String fk = ThaumcraftLookups.itemKey(filled);
            giveOrDrop(filled);
            produced.add(fk + "(" + target.getTag() + ":8)");
            delta.merge(target.getTag(), 8, Integer::sum);
            transferred += 8;
        }

        if (transferred <= 0) {
            fail("no empty phials or insufficient essentia (<8) in container at " + posText(r.pos), FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        syncAll(world, te);
        result = new Phase2ActionResult(true, "filled_phials", produced, Optional.of(delta), transferred, Optional.empty());
        successMsg = "filled " + (transferred / 8) + " phial(s) (" + transferred + " essentia) from " + posText(r.pos);
        return TaskState.SUCCESS;
    }

    private TaskState transferEmptyPhial(WorldServer world, TileEntity te) {
        if (!(te instanceof TileJarFillable) && !(te instanceof TileEssentiaReservoir)) {
            fail("only jars and essentia reservoirs can accept poured phials", FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        IAspectContainer container = (IAspectContainer) te;
        Aspect filter = parseOptionalAspect(r.aspect1);
        if (r.aspect1 != null && !r.aspect1.isBlank() && filter == null) {
            fail("unknown aspect: " + r.aspect1, FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }

        int transferred = 0;
        List<String> returned = new ArrayList<>();
        Map<String, Integer> delta = new LinkedHashMap<>();

        for (int i = 0; i < r.count; i++) {
            int phialSlot = findFilledPhialSlot(filter);
            if (phialSlot < 0) {
                break;
            }
            ItemStack phial = player.inventory.mainInventory[phialSlot];
            AspectList inside = ((ItemEssence) ConfigItems.itemEssence).getAspects(phial);
            if (inside == null || inside.size() <= 0) {
                break;
            }
            Aspect a = inside.getAspects()[0];
            int amt = inside.getAmount(a);
            if (amt < 8 || !canAcceptAmount(te, container, a, 8)) {
                break;
            }
            int leftover = container.addToContainer(a, 8);
            if (leftover > 0 && !(te instanceof TileJarFillableVoid)) {
                break;
            }
            consumeOne(player.inventory.mainInventory, phialSlot);
            ItemStack empty = new ItemStack(ConfigItems.itemEssence, 1, 0);
            String ek = ThaumcraftLookups.itemKey(empty);
            giveOrDrop(empty);
            returned.add(ek);
            delta.merge(a.getTag(), 8, Integer::sum);
            transferred += 8;
        }

        if (transferred <= 0) {
            fail("no matching full phials or container rejected/full at " + posText(r.pos), FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        syncAll(world, te);
        result = new Phase2ActionResult(true, "emptied_phials", returned, Optional.of(delta), transferred, Optional.empty());
        successMsg = "poured " + (transferred / 8) + " phial(s) (" + transferred + " essentia) into " + posText(r.pos);
        return TaskState.SUCCESS;
    }

    // ---- 7. ESSENTIA_CONFIGURE ----

    private TaskState actEssentiaConfigure() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        TaskState perm = checkPerm(r.pos, false);
        if (perm != null) {
            return perm;
        }

        String action = r.mode;
        if ("toggle_valve".equals(action) || "open_valve".equals(action) || "close_valve".equals(action)) {
            if (!(te instanceof TileTubeValve valve)) {
                fail("no valve tube at " + posText(r.pos), FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            boolean next = "toggle_valve".equals(action) ? !valve.allowFlow : "open_valve".equals(action);
            valve.allowFlow = next;
            syncAll(world, valve);
            result = new Phase2ActionResult(true, next ? "valve_open" : "valve_closed", List.of(), Optional.empty(), next ? 1 : 0, Optional.empty());
            successMsg = "valve at " + posText(r.pos) + " set to allow_flow=" + next;
            return TaskState.SUCCESS;
        }

        if ("set_label".equals(action) || "clear_label".equals(action)) {
            if (!(te instanceof TileJarFillable jar)) {
                fail("no fillable jar at " + posText(r.pos), FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            if ("clear_label".equals(action)) {
                if (jar.aspectFilter == null) {
                    fail("jar at " + posText(r.pos) + " has no label to remove", FailureType.TARGET_LOST);
                    return TaskState.FAILED;
                }
                String oldTag = jar.aspectFilter.getTag();
                jar.aspectFilter = null;
                ItemStack label = new ItemStack(ConfigItems.itemResource, 1, 13);
                String lk = ThaumcraftLookups.itemKey(label);
                giveOrDrop(label);
                syncAll(world, jar);
                result = new Phase2ActionResult(true, "label_cleared", List.of(lk), Optional.empty(), 1, Optional.of(oldTag));
                successMsg = "removed label (" + oldTag + ") from jar at " + posText(r.pos);
                return TaskState.SUCCESS;
            }
            Aspect reqAsp = parseOptionalAspect(r.aspect1);
            if (r.aspect1 != null && !r.aspect1.isBlank() && reqAsp == null) {
                fail("unknown aspect: " + r.aspect1, FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            int labelSlot = findMatchingLabelSlot(reqAsp, jar);
            if (labelSlot < 0) {
                fail("you carry no matching jar label (Thaumcraft:ItemResource@13)", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            ItemStack labelStack = player.inventory.mainInventory[labelSlot];
            Aspect labelAsp = readLabelAspect(labelStack);
            Aspect finalAsp = labelAsp != null ? labelAsp : (reqAsp != null ? reqAsp : jar.aspect);
            if (finalAsp == null) {
                fail("blank label requires a filled jar or an explicit aspect", FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            if (jar.aspect != null && jar.amount > 0 && jar.aspect != finalAsp) {
                fail("jar contains " + jar.aspect.getTag() + ", cannot label as " + finalAsp.getTag(), FailureType.REFUSED);
                return TaskState.FAILED;
            }
            consumeOne(player.inventory.mainInventory, labelSlot);
            jar.aspectFilter = finalAsp;
            syncAll(world, jar);
            result = new Phase2ActionResult(true, "label_set", List.of(), Optional.of(Map.of(finalAsp.getTag(), 1)), 1, Optional.of(finalAsp.getTag()));
            successMsg = "labeled jar at " + posText(r.pos) + " as " + finalAsp.getTag();
            return TaskState.SUCCESS;
        }

        if ("set_filter".equals(action) || "clear_filter".equals(action)) {
            if (!(te instanceof TileTubeFilter filter)) {
                fail("no filter tube at " + posText(r.pos), FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            if ("clear_filter".equals(action)) {
                filter.aspectFilter = null;
                syncAll(world, filter);
                result = new Phase2ActionResult(true, "filter_cleared", List.of(), Optional.empty(), 0, Optional.empty());
                successMsg = "cleared filter tube at " + posText(r.pos);
                return TaskState.SUCCESS;
            }
            Aspect reqAsp = parseOptionalAspect(r.aspect1);
            if (reqAsp == null) {
                fail("set_filter requires a valid aspect tag", FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            if (!hasAspectSampleItem(reqAsp)) {
                fail("you must carry a full phial or labeled jar tag of " + reqAsp.getTag() + " to configure filter tube", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            filter.aspectFilter = reqAsp;
            syncAll(world, filter);
            result = new Phase2ActionResult(true, "filter_set", List.of(), Optional.of(Map.of(reqAsp.getTag(), 1)), 1, Optional.of(reqAsp.getTag()));
            successMsg = "set filter tube at " + posText(r.pos) + " to " + reqAsp.getTag();
            return TaskState.SUCCESS;
        }

        fail("unsupported configure action: " + action, FailureType.UNSUPPORTED);
        return TaskState.FAILED;
    }

    // ---- 8. PEDESTAL_OP ----

    private TaskState actPedestalOp() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!(te instanceof TilePedestal pedestal)) {
            fail("no pedestal at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        TaskState perm = checkPerm(r.pos, false);
        if (perm != null) {
            return perm;
        }

        if ("put".equals(r.mode)) {
            if (!Stacks.isEmpty(pedestal.getStackInSlot(0))) {
                fail("pedestal at " + posText(r.pos) + " already holds " + ThaumcraftLookups.itemKey(pedestal.getStackInSlot(0)), FailureType.UNKNOWN);
                return TaskState.FAILED;
            }
            if (r.itemFilter.isEmpty()) {
                fail("pedestal put requires an item", FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            Optional<Stacks.Pick> pickOpt = Stacks.pick(player.inventory, r.itemFilter.get());
            if (pickOpt.isEmpty()) {
                fail("you carry no matching " + McRegistries.itemId(r.itemFilter.get().item()), FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            int slot = pickOpt.get().slot();
            ItemStack one = player.inventory.mainInventory[slot].copy();
            one.stackSize = 1;
            String key = ThaumcraftLookups.itemKey(one);
            consumeOne(player.inventory.mainInventory, slot);
            pedestal.setInventorySlotContents(0, one);
            syncAll(world, pedestal);
            result = new Phase2ActionResult(true, "placed", List.of(key), Optional.empty(), 1, Optional.empty());
            successMsg = "placed " + key + " on pedestal at " + posText(r.pos);
            return TaskState.SUCCESS;
        }

        ItemStack existing = pedestal.getStackInSlot(0);
        if (Stacks.isEmpty(existing)) {
            fail("pedestal at " + posText(r.pos) + " is empty", FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        String key = ThaumcraftLookups.itemKey(existing);
        int cnt = existing.stackSize;
        pedestal.setInventorySlotContents(0, null);
        giveOrDrop(existing);
        syncAll(world, pedestal);
        result = new Phase2ActionResult(true, "taken", List.of(key + " x" + cnt), Optional.empty(), cnt, Optional.empty());
        successMsg = "took " + key + " x" + cnt + " from pedestal at " + posText(r.pos);
        return TaskState.SUCCESS;
    }

    // ---- 9. INFUSION_START ----

    private TaskState actInfusionStart() {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!(te instanceof TileInfusionMatrix matrix)) {
            fail("no Runic Matrix at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }

        if (infusionWaiting) {
            player.controls().stop();
            infusionWaitTicks++;
            if (matrix.crafting) {
                if (infusionWaitTicks > r.timeoutSeconds * 20) {
                    fail("infusion did not complete within " + r.timeoutSeconds + "s (instability=" + matrix.instability + ")", FailureType.UNKNOWN);
                    return TaskState.FAILED;
                }
                return TaskState.RUNNING;
            }
            TileEntity cte = world.getTileEntity(r.pos.x(), r.pos.y() - 2, r.pos.z());
            List<String> out = new ArrayList<>();
            if (cte instanceof TilePedestal cp && !Stacks.isEmpty(cp.getStackInSlot(0))) {
                out.add(ThaumcraftLookups.itemKey(cp.getStackInSlot(0)));
            }
            result = new Phase2ActionResult(
                true, "completed", out, Optional.empty(), out.size(),
                Optional.ofNullable(expectedInfusionOutput));
            successMsg = "infusion completed at " + posText(r.pos)
                + (out.isEmpty() ? "" : " -> center pedestal holds " + out.get(0));
            return TaskState.SUCCESS;
        }

        int wandSlot = ThaumcraftLookups.findWandSlot(player.inventory, r.wandFilter, r.wandQuery);
        if (wandSlot < 0) {
            fail("you carry no matching Thaumcraft wand", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        moveToMainHand(wandSlot);
        TaskState perm = checkPerm(r.pos, true);
        if (perm != null) {
            return perm;
        }

        ItemStack held = player.getHeldItem();
        if (Stacks.isEmpty(held) || !(held.getItem() instanceof ItemWandCasting)) {
            fail("wand disappeared from hand", FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }

        if (!matrix.active) {
            if (!matrix.validLocation()) {
                fail("infusion altar structure is incomplete at " + posText(r.pos), FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            matrix.onWandRightClick(world, held, player, r.pos.x(), r.pos.y(), r.pos.z(), 0, 0);
            if (!matrix.active) {
                fail("Runic Matrix failed to activate at " + posText(r.pos), FailureType.UNKNOWN);
                return TaskState.FAILED;
            }
            if (r.activateOnly) {
                syncAll(world, matrix);
                result = new Phase2ActionResult(true, "activated", List.of(), Optional.empty(), 1, Optional.empty());
                successMsg = "activated Runic Matrix at " + posText(r.pos);
                return TaskState.SUCCESS;
            }
        } else if (r.activateOnly) {
            result = new Phase2ActionResult(true, "already_active", List.of(), Optional.empty(), 0, Optional.empty());
            successMsg = "Runic Matrix is already active at " + posText(r.pos);
            return TaskState.SUCCESS;
        }

        if (matrix.crafting) {
            fail("Runic Matrix is already running an infusion", FailureType.UNKNOWN);
            return TaskState.FAILED;
        }

        TileEntity cte = world.getTileEntity(r.pos.x(), r.pos.y() - 2, r.pos.z());
        if (!(cte instanceof TilePedestal centerPed) || Stacks.isEmpty(centerPed.getStackInSlot(0))) {
            fail("center pedestal at y-2 is empty", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        ItemStack centerStack = centerPed.getStackInSlot(0).copy();

        List<ThaumcraftPhase2Lookups.PedestalInfo> peds = new ArrayList<>();
        InfusionStabilityEstimate stab = ThaumcraftPhase2Lookups.analyzeInfusionSurroundings(world, matrix, peds, 0);
        ArrayList<ItemStack> components = new ArrayList<>();
        for (ThaumcraftPhase2Lookups.PedestalInfo pi : peds) {
            if (pi.item().isPresent()) {
                TileEntity pte = world.getTileEntity(pi.pos().x(), pi.pos().y(), pi.pos().z());
                if (pte instanceof TilePedestal p && !Stacks.isEmpty(p.getStackInSlot(0))) {
                    components.add(p.getStackInSlot(0).copy());
                }
            }
        }
        if (components.isEmpty()) {
            fail("no infusion ingredients placed on surrounding pedestals", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }

        InfusionRecipe recipe = ThaumcraftCraftingManager.findMatchingInfusionRecipe(components, centerStack, player);
        if (recipe == null) {
            InfusionRecipe locked = ThaumcraftPhase2Lookups.findLockedInfusionRecipe(world, components, centerStack);
            if (locked != null) {
                fail("infusion recipe requires locked research: " + locked.getResearch(), FailureType.REFUSED);
                return TaskState.FAILED;
            }
            fail("items on pedestals do not match any unlocked infusion recipe", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }

        int baseInst = recipe.getInstability(centerStack);
        int effInst = Math.max(0, baseInst + stab.symmetry());
        if (effInst > r.maxInstability) {
            fail("refusing infusion: effective instability=" + effInst
                + " (base=" + baseInst + ", symmetry=" + stab.symmetry() + ") exceeds max_instability=" + r.maxInstability
                + (stab.asymmetricCoords().isEmpty() ? "" : "; asymmetric=" + stab.asymmetricCoords()),
                FailureType.REFUSED);
            return TaskState.FAILED;
        }

        Map<String, Integer> reqEssentia = ThaumcraftLookups.aspectMapFromList(recipe.getAspects(centerStack));
        if (!r.ignoreEssentiaCheck && !reqEssentia.isEmpty()) {
            Map<String, Integer> avail = ThaumcraftPhase2Lookups.collectNearbyEssentiaSources(
                world, r.pos, ThaumcraftPhase2Lookups.INFUSION_ESSENTIA_RADIUS);
            Map<String, Integer> missing = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> e : reqEssentia.entrySet()) {
                int have = avail.getOrDefault(e.getKey(), 0);
                if (have < e.getValue()) {
                    missing.put(e.getKey(), e.getValue() - have);
                }
            }
            if (!missing.isEmpty()) {
                fail("insufficient essentia within 12 blocks for infusion; missing " + missing, FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
        }

        matrix.onWandRightClick(world, held, player, r.pos.x(), r.pos.y(), r.pos.z(), 0, 0);
        if (!matrix.crafting) {
            fail("Runic Matrix declined starting infusion at " + posText(r.pos), FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        expectedInfusionOutput = ThaumcraftPhase2Lookups.describeInfusionOutput(recipe, centerStack);
        syncAll(world, matrix);

        if (r.waitCompletion) {
            infusionWaiting = true;
            infusionWaitTicks = 0;
            return TaskState.RUNNING;
        }
        result = new Phase2ActionResult(
            true, "started", List.of(), Optional.of(reqEssentia), effInst,
            Optional.ofNullable(expectedInfusionOutput));
        successMsg = "started infusion for " + expectedInfusionOutput + " (effective_instability=" + effInst + ")";
        return TaskState.SUCCESS;
    }

    // ---- 辅助方法 ----

    private static boolean isTransferableEssentiaTile(TileEntity te) {
        return te instanceof TileAlembic || te instanceof TileJarFillable || te instanceof TileEssentiaReservoir;
    }

    private static boolean isConfigurableEssentiaTile(TileEntity te) {
        return te instanceof TileTubeValve || te instanceof TileTubeFilter || te instanceof TileJarFillable;
    }

    private static Aspect parseOptionalAspect(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return ThaumcraftLookups.parseAspect(raw);
    }

    private static Aspect pickAspectWithAmount(IAspectContainer container, TileEntity te, Aspect filter, int minAmt) {
        if (filter != null) {
            return container.doesContainerContainAmount(filter, minAmt) ? filter : null;
        }
        if (te instanceof TileAlembic al && al.aspect != null && al.amount >= minAmt) {
            return al.aspect;
        }
        if (te instanceof TileJarFillable jar && jar.aspect != null && jar.amount >= minAmt) {
            return jar.aspect;
        }
        AspectList all = container.getAspects();
        if (all != null) {
            for (Aspect a : all.getAspectsSorted()) {
                if (a != null && all.getAmount(a) >= minAmt) {
                    return a;
                }
            }
        }
        return null;
    }

    private static boolean canAcceptAmount(TileEntity te, IAspectContainer container, Aspect a, int amt) {
        if (te instanceof TileJarFillableVoid v) {
            return v.doesContainerAccept(a);
        }
        if (te instanceof TileJarFillable jar) {
            if (!jar.doesContainerAccept(a)) {
                return false;
            }
            return (jar.amount + amt) <= jar.maxAmount;
        }
        if (te instanceof TileEssentiaReservoir res) {
            int cur = res.essentia != null ? res.essentia.visSize() : 0;
            return (cur + amt) <= res.maxAmount;
        }
        return false;
    }

    private int findItemSlot(net.minecraft.item.Item item, int meta) {
        for (int i = 0; i < player.inventory.mainInventory.length; i++) {
            ItemStack st = player.inventory.mainInventory[i];
            if (!Stacks.isEmpty(st) && st.getItem() == item && (meta < 0 || st.getItemDamage() == meta)) {
                return i;
            }
        }
        return -1;
    }

    private int findUsableScribeSlot() {
        for (int i = 0; i < player.inventory.mainInventory.length; i++) {
            ItemStack st = player.inventory.mainInventory[i];
            if (!Stacks.isEmpty(st) && st.getItem() instanceof IScribeTools
                && ResearchManager.consumeInkFromTable(st, false)) {
                return i;
            }
        }
        return -1;
    }

    private int findIncompleteNoteSlot(Optional<Stacks.Which> filter) {
        for (int i = 0; i < player.inventory.mainInventory.length; i++) {
            ItemStack st = player.inventory.mainInventory[i];
            if (Stacks.isEmpty(st) || !(st.getItem() instanceof ItemResearchNotes) || st.getItemDamage() >= 64) {
                continue;
            }
            if (filter.isEmpty() || filter.get().matches(st)) {
                return i;
            }
        }
        return -1;
    }

    private int findCompletedNoteSlot() {
        for (int i = 0; i < player.inventory.mainInventory.length; i++) {
            ItemStack st = player.inventory.mainInventory[i];
            if (!Stacks.isEmpty(st) && st.getItem() instanceof ItemResearchNotes && st.getItemDamage() == 64) {
                return i;
            }
        }
        return -1;
    }

    private int findFilledPhialSlot(Aspect filter) {
        for (int i = 0; i < player.inventory.mainInventory.length; i++) {
            ItemStack st = player.inventory.mainInventory[i];
            if (Stacks.isEmpty(st) || st.getItem() != ConfigItems.itemEssence || st.getItemDamage() != 1) {
                continue;
            }
            AspectList al = ((ItemEssence) ConfigItems.itemEssence).getAspects(st);
            if (al == null || al.size() <= 0) {
                continue;
            }
            Aspect a = al.getAspects()[0];
            if (a != null && al.getAmount(a) >= 8 && (filter == null || filter == a)) {
                return i;
            }
        }
        return -1;
    }

    private int findMatchingLabelSlot(Aspect reqAsp, TileJarFillable jar) {
        int blankSlot = -1;
        for (int i = 0; i < player.inventory.mainInventory.length; i++) {
            ItemStack st = player.inventory.mainInventory[i];
            if (Stacks.isEmpty(st) || st.getItem() != ConfigItems.itemResource || st.getItemDamage() != 13) {
                continue;
            }
            Aspect labelAsp = readLabelAspect(st);
            if (labelAsp == null) {
                if (blankSlot < 0) {
                    blankSlot = i;
                }
            } else if ((reqAsp == null || reqAsp == labelAsp)
                && (jar.aspect == null || jar.amount <= 0 || jar.aspect == labelAsp)) {
                return i;
            }
        }
        return blankSlot;
    }

    private static Aspect readLabelAspect(ItemStack label) {
        if (Stacks.isEmpty(label) || !label.hasTagCompound()) {
            return null;
        }
        AspectList al = new AspectList();
        al.readFromNBT(label.getTagCompound());
        if (al.size() > 0) {
            return al.getAspects()[0];
        }
        return null;
    }

    private boolean hasAspectSampleItem(Aspect asp) {
        if (findFilledPhialSlot(asp) >= 0) {
            return true;
        }
        for (ItemStack st : player.inventory.mainInventory) {
            if (!Stacks.isEmpty(st) && st.getItem() == ConfigItems.itemResource && st.getItemDamage() == 13) {
                if (readLabelAspect(st) == asp) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void consumeOne(ItemStack[] inv, int slot) {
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

    private void syncAll(WorldServer world, TileEntity te) {
        te.markDirty();
        world.markBlockForUpdate(te.xCoord, te.yCoord, te.zCoord);
        player.inventoryContainer.detectAndSendChanges();
        player.inventory.markDirty();
    }

    private static String posText(BlockPos pos) {
        return pos.x() + "," + pos.y() + "," + pos.z();
    }
}
