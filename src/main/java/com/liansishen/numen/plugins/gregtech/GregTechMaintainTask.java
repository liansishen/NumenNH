package com.liansishen.numen.plugins.gregtech;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import net.minecraft.item.ItemStack;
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
import com.liansishen.numen.plugins.gregtech.GregTechApi.MaintainResult;
import com.liansishen.numen.plugins.gregtech.GregTechMultiblocks.OwnerMultiblock;
import com.liansishen.numen.plugins.gregtech.GregTechMultiblocks.ResolvedHatch;
import com.liansishen.numen.plugins.minecraft.FailureType;
import com.liansishen.numen.plugins.minecraft.task.base.InReachTask;
import com.liansishen.numen.plugins.minecraft.task.base.Precondition;
import com.liansishen.numen.plugins.minecraft.task.move.Arrival;
import com.liansishen.numen.script.ApiError;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchMaintenance;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.objects.GTItemStack;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;

/**
 * 走近多方块维护仓，使用背包里的真实 GT 工具（或胶带）执行零作弊修护。
 */
final class GregTechMaintainTask extends InReachTask<GregTechMaintainTaskRecord, MaintainResult> {

    private BlockPos hatchPos;
    private MTEMultiBlockBase ownerController;
    private MaintainResult result;
    private String successMsg = "done";

    GregTechMaintainTask(NumenPlayer player, GregTechMaintainTaskRecord record) {
        super(player, record);
    }

    @Override
    protected List<Precondition> preconditions() {
        WorldServer world = player.getServerForPlayer();
        try {
            ResolvedHatch<MTEHatchMaintenance> resolved = GregTechMultiblocks.findMaintenanceHatch(world, r.pos);
            hatchPos = resolved.pos();
            if (world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof IGregTechTileEntity gt
                && gt.getMetaTileEntity() instanceof MTEMultiBlockBase multi) {
                ownerController = multi;
            } else {
                OwnerMultiblock owner = GregTechMultiblocks.findOwnerMultiblock(world, hatchPos);
                ownerController = owner != null ? owner.controller() : null;
            }
            return List.of();
        } catch (ApiError err) {
            return List.of(() -> new Precondition.Failure(err.getMessage(), FailureType.UNSUPPORTED));
        }
    }

    @Override
    protected Arrival approach() {
        return Arrival.use(hatchPos != null ? hatchPos : r.pos);
    }

    @Override
    protected boolean reached() {
        return bodySettled() && hatchPos != null && player.mouse().reaches(hatchPos);
    }

    @Override
    protected TaskState act() {
        WorldServer world = player.getServerForPlayer();
        if (!(world.getTileEntity(hatchPos.x(), hatchPos.y(), hatchPos.z()) instanceof IGregTechTileEntity hatchGt)
            || !(hatchGt.getMetaTileEntity() instanceof MTEHatchMaintenance hatch)) {
            fail("maintenance hatch disappeared at " + fmtPos(hatchPos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }

        // 先同步控制器已有维护问题到检查视图
        if (ownerController != null) {
            ownerController.checkMaintenance();
        }
        List<String> pending = pendingIssues(hatch, ownerController);
        if (pending.isEmpty()) {
            result = new MaintainResult(true, hatchPos, List.of(), List.of(), List.of(), Optional.empty());
            successMsg = "multiblock at " + fmtPos(hatchPos) + " has no maintenance issues";
            return TaskState.SUCCESS;
        }

        List<Action> proposed = new ArrayList<>();
        proposed.add(Action.useBlock(hatchPos, BlockState17.of(world, hatchPos)));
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

        List<String> fixed = new ArrayList<>();
        List<String> toolsUsed = new ArrayList<>();
        List<String> hints = new ArrayList<>();
        Set<String> pendingSet = new LinkedHashSet<>(pending);

        // 先把控制器未修好但维护仓残留 true 的标记对齐（实际只以控制器缺口 + 维护仓自身缺口为准）
        syncHatchFromPending(hatch, pendingSet);

        int tapeSlot = findDuctTapeSlot(player.inventory.mainInventory);
        boolean usedTape = false;
        if ("always".equals(r.ductTapeMode) && tapeSlot >= 0) {
            usedTape = applyTape(tapeSlot, hatch, pending, fixed, toolsUsed);
        }

        if (!usedTape) {
            for (String issue : pending) {
                if (isIssueFixed(hatch, issue)) {
                    fixed.add(issue);
                    continue;
                }
                int toolSlot = findToolSlotForIssue(player.inventory.mainInventory, issue);
                if (toolSlot < 0) {
                    hints.add("missing " + issue);
                    continue;
                }
                if ("soldering_iron".equals(issue) && !hasSolderingMaterial(player.inventory.mainInventory)) {
                    hints.add("missing soldering material (e.g. Tin/Soldering Alloy fine wire or ingot) for soldering_iron");
                    continue;
                }
                moveToMainHand(toolSlot);
                ItemStack toolStack = player.getHeldItem();
                if (Stacks.isEmpty(toolStack)) {
                    hints.add("failed to hold tool for " + issue);
                    continue;
                }
                String toolDesc = McRegistries.itemKeyAlwaysMeta(toolStack);
                hatch.onToolClick(toolStack, player, player.inventory);
                if (toolStack.stackSize <= 0) {
                    player.inventory.mainInventory[player.inventory.currentItem] = null;
                }
                if (isIssueFixed(hatch, issue)) {
                    fixed.add(issue);
                    toolsUsed.add(toolDesc);
                } else {
                    hints.add("tool " + toolDesc + " could not fix " + issue + " (low durability/EU or missing solder)");
                }
            }
        }

        // 若仍有未修项目且模式为 auto，则尝试用胶带补修剩余全部问题
        List<String> remainingBeforeTape = pending.stream().filter(i -> !isIssueFixed(hatch, i)).toList();
        if (!remainingBeforeTape.isEmpty() && "auto".equals(r.ductTapeMode)) {
            int retryTape = findDuctTapeSlot(player.inventory.mainInventory);
            if (retryTape >= 0) {
                applyTape(retryTape, hatch, remainingBeforeTape, fixed, toolsUsed);
            }
        }

        if (ownerController != null) {
            ownerController.checkMaintenance();
            ownerController.markDirty();
        }
        hatch.markDirty();
        hatchGt.markDirty();
        GregTechApi.ensureSafeHandForGuiOpen(player);
        player.inventory.markDirty();
        player.inventoryContainer.detectAndSendChanges();

        List<String> remaining = ownerController != null
            ? GregTechDescribers.maintenanceIssues(ownerController)
            : GregTechMultiblocks.maintenanceIssuesOfHatch(hatch);
        boolean repaired = remaining.isEmpty();
        boolean controllerDisabled = repaired
            && ownerController != null
            && ownerController.getBaseMetaTileEntity() != null
            && !ownerController.getBaseMetaTileEntity().isAllowedToWork();
        String hintText = hints.isEmpty() ? null : String.join("; ", hints);
        Optional<String> finalHint = controllerDisabled
            ? Optional.of("controller is disabled (allowed_to_work = false); run gregtech.use_tool(controllerPos, \"soft_mallet\") to re-enable working")
            : (repaired ? Optional.empty() : Optional.ofNullable(hintText));
        result = new MaintainResult(
            repaired,
            hatchPos,
            fixed,
            remaining,
            toolsUsed,
            finalHint);
        if (repaired) {
            successMsg = "repaired maintenance hatch at " + fmtPos(hatchPos)
                + " (fixed=" + String.join(",", fixed) + ")"
                + (controllerDisabled ? "; controller disabled — re-enable with soft_mallet" : "");
        } else {
            successMsg = "partially repaired maintenance hatch at " + fmtPos(hatchPos)
                + " (fixed=" + String.join(",", fixed) + ", remaining=" + String.join(",", remaining) + ")";
        }
        return TaskState.SUCCESS;
    }

    private boolean applyTape(
        int tapeSlot, MTEHatchMaintenance hatch, List<String> targets, List<String> fixed, List<String> toolsUsed) {
        moveToMainHand(tapeSlot);
        ItemStack tape = player.getHeldItem();
        if (Stacks.isEmpty(tape)) {
            return false;
        }
        String desc = McRegistries.itemKeyAlwaysMeta(tape);
        hatch.onToolClick(tape, player, player.inventory);
        if (tape.stackSize <= 0) {
            player.inventory.mainInventory[player.inventory.currentItem] = null;
        }
        toolsUsed.add(desc);
        for (String issue : targets) {
            if (isIssueFixed(hatch, issue) && !fixed.contains(issue)) {
                fixed.add(issue);
            }
        }
        return true;
    }

    private static List<String> pendingIssues(MTEHatchMaintenance hatch, MTEMultiBlockBase controller) {
        if (controller != null) {
            return GregTechDescribers.maintenanceIssues(controller);
        }
        return GregTechMultiblocks.maintenanceIssuesOfHatch(hatch);
    }

    private static void syncHatchFromPending(MTEHatchMaintenance hatch, Set<String> pending) {
        if (pending.contains("wrench")) {
            hatch.mWrench = false;
        }
        if (pending.contains("screwdriver")) {
            hatch.mScrewdriver = false;
        }
        if (pending.contains("soft_mallet")) {
            hatch.mSoftMallet = false;
        }
        if (pending.contains("hard_hammer")) {
            hatch.mHardHammer = false;
        }
        if (pending.contains("soldering_iron")) {
            hatch.mSolderingTool = false;
        }
        if (pending.contains("crowbar")) {
            hatch.mCrowbar = false;
        }
    }

    private static boolean isIssueFixed(MTEHatchMaintenance hatch, String issue) {
        return switch (issue) {
            case "wrench" -> hatch.mWrench;
            case "screwdriver" -> hatch.mScrewdriver;
            case "soft_mallet" -> hatch.mSoftMallet;
            case "hard_hammer" -> hatch.mHardHammer;
            case "soldering_iron" -> hatch.mSolderingTool;
            case "crowbar" -> hatch.mCrowbar;
            default -> false;
        };
    }

    private static int findToolSlotForIssue(ItemStack[] inv, String issue) {
        return switch (issue) {
            case "wrench" -> findSlotInList(inv, GregTechAPI.sWrenchList);
            case "screwdriver" -> findSlotInList(inv, GregTechAPI.sScrewdriverList);
            case "soft_mallet" -> findSlotInList(inv, GregTechAPI.sSoftMalletList);
            case "hard_hammer" -> {
                int s = findSlotInList(inv, GregTechAPI.sHardHammerList);
                yield s >= 0 ? s : findSlotInList(inv, GregTechAPI.sJackhammerList);
            }
            case "soldering_iron" -> findSlotInList(inv, GregTechAPI.sSolderingToolList);
            case "crowbar" -> findSlotInList(inv, GregTechAPI.sCrowbarList);
            default -> -1;
        };
    }

    private static int findSlotInList(ItemStack[] inv, Collection<GTItemStack> list) {
        if (list == null) {
            return -1;
        }
        for (int i = 0; i < inv.length; i++) {
            ItemStack st = inv[i];
            if (!Stacks.isEmpty(st) && GTUtility.isStackInList(st, list)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean hasSolderingMaterial(ItemStack[] inv) {
        return findSlotInList(inv, GregTechAPI.sSolderingMetalList) >= 0;
    }

    private static int findDuctTapeSlot(ItemStack[] inv) {
        for (int i = 0; i < inv.length; i++) {
            ItemStack st = inv[i];
            if (!Stacks.isEmpty(st) && GTOreDictUnificator.isItemStackInstanceOf(st, "craftingDuctTape")) {
                return i;
            }
        }
        return -1;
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

    private static String fmtPos(BlockPos p) {
        return p.x() + "," + p.y() + "," + p.z();
    }

    @Override
    protected MaintainResult value() {
        return result;
    }

    @Override
    protected String successMessage() {
        return successMsg;
    }

    @Override
    protected String timeoutMessage() {
        return "timed out while maintaining multiblock at " + fmtPos(hatchPos != null ? hatchPos : r.pos);
    }

    @Override
    protected String cancelledMessage() {
        return r.getToolName() + " interrupted";
    }
}
