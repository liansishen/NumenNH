package com.liansishen.numen.plugins.tconstruct;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;
import net.minecraftforge.fluids.IFluidHandler;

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
import com.liansishen.numen.plugins.tconstruct.TConstructActionTaskRecord.ActionKind;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.ActionResult;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.CastingStatus;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.TankInfo;
import com.liansishen.numen.plugins.tconstruct.TConstructLookups.ResolvedSmeltery;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import tconstruct.library.crafting.CastingRecipe;
import tconstruct.library.crafting.Smeltery;
import tconstruct.smeltery.logic.CastingBlockLogic;
import tconstruct.smeltery.logic.FaucetLogic;
import tconstruct.smeltery.logic.LavaTankLogic;
import tconstruct.smeltery.logic.SmelteryDrainLogic;
import tconstruct.smeltery.logic.SmelteryLogic;

/**
 * 匠魂无 GUI 方块交互执行器：铸造台/盆放模与保模取件、浇筑口多流体切换与等待冷却、焦黑储罐燃料灌装。
 */
final class TConstructActionTask extends InReachTask<TConstructActionTaskRecord, ActionResult> {

    private static final int POUR_WAIT_MAX_TICKS = 60 * 20;

    private BlockPos resolvedTarget;
    private boolean waitingPour;
    private boolean sawFluidOrActive;
    private int pourWaitTicks;
    private String selectedFluidId;
    private boolean pouringFaucetActive;
    private ActionResult result;
    private String successMsg = "done";

    TConstructActionTask(NumenPlayer player, TConstructActionTaskRecord record) {
        super(player, record);
    }

    @Override
    protected List<Precondition> preconditions() {
        WorldServer world = player.getServerForPlayer();
        return switch (r.kind) {
            case PUT_CAST -> List.of(
                () -> world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof CastingBlockLogic
                    ? null
                    : new Precondition.Failure("no Tinkers casting table or basin at " + posText(r.pos), FailureType.UNSUPPORTED),
                () -> Stacks.pick(player.inventory, r.itemFilter).isPresent()
                    || alreadyMatchesCast(world)
                    ? null
                    : new Precondition.Failure("you carry no matching " + McRegistries.itemId(r.itemFilter.item()), FailureType.NO_MATERIAL));
            case TAKE_CASTING -> List.of(
                () -> world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof CastingBlockLogic
                    ? null
                    : new Precondition.Failure("no Tinkers casting table or basin at " + posText(r.pos), FailureType.UNSUPPORTED));
            case POUR -> List.of(
                () -> resolveFaucetPos(world, r.pos) != null
                    ? null
                    : new Precondition.Failure("no Tinkers faucet at or directly above " + posText(r.pos), FailureType.UNSUPPORTED));
            case FILL_FUEL -> List.of(
                () -> resolveTankPos(world, r.pos) != null
                    ? null
                    : new Precondition.Failure("no Tinkers lava tank linked to " + posText(r.pos), FailureType.UNSUPPORTED),
                () -> Stacks.pick(player.inventory, r.itemFilter).isPresent()
                    ? null
                    : new Precondition.Failure("you carry no matching " + McRegistries.itemId(r.itemFilter.item()), FailureType.NO_MATERIAL));
        };
    }

    private boolean alreadyMatchesCast(WorldServer world) {
        if (world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof CastingBlockLogic c) {
            ItemStack slot0 = c.getStackInSlot(0);
            return !Stacks.isEmpty(slot0) && r.itemFilter.matches(slot0);
        }
        return false;
    }

    private static BlockPos resolveFaucetPos(WorldServer world, BlockPos pos) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (te instanceof FaucetLogic) {
            return pos;
        }
        if (te instanceof CastingBlockLogic) {
            BlockPos above = new BlockPos(pos.x(), pos.y() + 1, pos.z());
            if (world.getTileEntity(above.x(), above.y(), above.z()) instanceof FaucetLogic) {
                return above;
            }
        }
        return null;
    }

    private static BlockPos resolveTankPos(WorldServer world, BlockPos pos) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (te instanceof LavaTankLogic) {
            return pos;
        }
        if (te instanceof SmelteryLogic s) {
            List<BlockPos> tanks = TConstructLookups.collectAttachedComponents(world, pos, s).tankPositions();
            for (BlockPos tp : tanks) {
                if (world.getTileEntity(tp.x(), tp.y(), tp.z()) instanceof LavaTankLogic lt
                    && lt.tank != null && lt.tank.getFluidAmount() < lt.tank.getCapacity()) {
                    return tp;
                }
            }
            return tanks.isEmpty() ? null : tanks.get(0);
        }
        return null;
    }

    @Override
    protected Arrival approach() {
        WorldServer world = player.getServerForPlayer();
        resolvedTarget = switch (r.kind) {
            case POUR -> resolveFaucetPos(world, r.pos);
            case FILL_FUEL -> resolveTankPos(world, r.pos);
            default -> r.pos;
        };
        if (resolvedTarget == null) {
            resolvedTarget = r.pos;
        }
        return Arrival.use(resolvedTarget);
    }

    @Override
    protected boolean reached() {
        if (waitingPour) {
            return true;
        }
        return bodySettled() && resolvedTarget != null && player.mouse().reaches(resolvedTarget);
    }

    @Override
    protected TaskState act() {
        return switch (r.kind) {
            case PUT_CAST -> actPutCast();
            case TAKE_CASTING -> actTakeCasting();
            case POUR -> actPour();
            case FILL_FUEL -> actFillFuel();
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
        proposed.add(Action.useBlock(target, BlockState17.of(world, target)));
        if (includeHeldItem) {
            ItemStack held = player.getHeldItem();
            if (!Stacks.isEmpty(held)) {
                proposed.add(Action.useItem(held.getItem()));
            }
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

    // ---- PUT_CAST ----

    private TaskState actPutCast() {
        WorldServer world = player.getServerForPlayer();
        if (!(world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof CastingBlockLogic c)) {
            fail("no Tinkers casting table or basin at " + posText(r.pos), FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        if (c.getFluid() != null && c.getFluid().amount > 0) {
            fail("casting block is busy with " + TConstructLookups.fluidIdOf(c.getFluid())
                + " (" + c.getFluid().amount + "/" + c.getCapacity() + " mB, " + c.getProgress() + "%)", FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        ItemStack slot1 = c.getStackInSlot(1);
        if (!Stacks.isEmpty(slot1)) {
            fail("casting output slot holds " + McRegistries.itemKeyAlwaysMeta(slot1)
                + "; call tconstruct.take_casting first", FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        ItemStack slot0 = c.getStackInSlot(0);
        if (!Stacks.isEmpty(slot0)) {
            if (r.itemFilter.matches(slot0)) {
                CastingStatus st = TConstructLookups.snapshotCasting(world, player, r.pos, c);
                result = new ActionResult(true, List.of(), Optional.empty(), Optional.empty(), Optional.of(st), Optional.empty(), 0);
                successMsg = "cast " + McRegistries.itemKeyAlwaysMeta(slot0) + " is already in place at " + posText(r.pos);
                return TaskState.SUCCESS;
            }
            fail("casting slot already holds " + McRegistries.itemKeyAlwaysMeta(slot0)
                + "; call tconstruct.take_casting(pos, {kind = \"cast\"}) first", FailureType.UNKNOWN);
            return TaskState.FAILED;
        }

        Optional<Stacks.Pick> pickOpt = Stacks.pick(player.inventory, r.itemFilter);
        if (pickOpt.isEmpty()) {
            fail("you carry no matching " + McRegistries.itemId(r.itemFilter.item()), FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        int slot = pickOpt.get().slot();
        if (!moveToMainHand(slot)) {
            return TaskState.FAILED;
        }
        TaskState perm = checkPerm(r.pos, true);
        if (perm != null) {
            return perm;
        }

        c.interact(player);
        c.markDirty();
        world.markBlockForUpdate(r.pos.x(), r.pos.y(), r.pos.z());
        player.inventoryContainer.detectAndSendChanges();
        player.inventory.markDirty();

        ItemStack placed = c.getStackInSlot(0);
        if (Stacks.isEmpty(placed)) {
            fail("failed to place cast at " + posText(r.pos), FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        CastingStatus st = TConstructLookups.snapshotCasting(world, player, r.pos, c);
        String key = McRegistries.itemKeyAlwaysMeta(placed);
        result = new ActionResult(true, List.of(key), Optional.empty(), Optional.empty(), Optional.of(st), Optional.empty(), 1);
        successMsg = "placed " + key + " on casting block at " + posText(r.pos);
        return TaskState.SUCCESS;
    }

    // ---- TAKE_CASTING ----

    private TaskState actTakeCasting() {
        WorldServer world = player.getServerForPlayer();
        if (!(world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof CastingBlockLogic c)) {
            fail("no Tinkers casting table or basin at " + posText(r.pos), FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        if (c.getFluid() != null && c.getFluid().amount > 0) {
            fail("casting block is still cooling " + TConstructLookups.fluidIdOf(c.getFluid())
                + " (" + c.getProgress() + "%, " + TConstructLookups.castingDelay(c) + " ticks left)", FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        boolean hasCast = !Stacks.isEmpty(c.getStackInSlot(0));
        boolean hasOut = !Stacks.isEmpty(c.getStackInSlot(1));

        if ("output".equals(r.takeKind) && !hasOut) {
            fail("no finished output to take at " + posText(r.pos)
                + (hasCast ? " (cast remains in slot 0)" : ""), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        if ("cast".equals(r.takeKind)) {
            if (hasOut) {
                fail("finished output is still in slot 1 at " + posText(r.pos)
                    + "; take output first so you do not lose track of it", FailureType.UNKNOWN);
                return TaskState.FAILED;
            }
            if (!hasCast) {
                fail("no cast in slot 0 at " + posText(r.pos), FailureType.TARGET_LOST);
                return TaskState.FAILED;
            }
        }
        if ("all".equals(r.takeKind) && !hasOut && !hasCast) {
            fail("casting block is empty at " + posText(r.pos), FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }

        TaskState perm = checkPerm(r.pos, false);
        if (perm != null) {
            return perm;
        }

        List<String> taken = new ArrayList<>();
        if (("output".equals(r.takeKind) || "all".equals(r.takeKind)) && !Stacks.isEmpty(c.getStackInSlot(1))) {
            ItemStack outBefore = c.getStackInSlot(1).copy();
            c.interact(player);
            if (Stacks.isEmpty(c.getStackInSlot(1))) {
                taken.add(McRegistries.itemKeyAlwaysMeta(outBefore) + " x" + outBefore.stackSize);
            }
        }
        if (("cast".equals(r.takeKind) || "all".equals(r.takeKind))
            && Stacks.isEmpty(c.getStackInSlot(1))
            && !Stacks.isEmpty(c.getStackInSlot(0))) {
            ItemStack castBefore = c.getStackInSlot(0).copy();
            c.interact(player);
            if (Stacks.isEmpty(c.getStackInSlot(0))) {
                taken.add(McRegistries.itemKeyAlwaysMeta(castBefore) + " x" + castBefore.stackSize);
            }
        }
        c.markDirty();
        world.markBlockForUpdate(r.pos.x(), r.pos.y(), r.pos.z());
        player.inventoryContainer.detectAndSendChanges();
        player.inventory.markDirty();

        CastingStatus st = TConstructLookups.snapshotCasting(world, player, r.pos, c);
        result = new ActionResult(true, taken, Optional.empty(), Optional.empty(), Optional.of(st), Optional.empty(), taken.size());
        successMsg = "took " + String.join(", ", taken) + " from casting block at " + posText(r.pos);
        return TaskState.SUCCESS;
    }

    // ---- POUR ----

    private TaskState actPour() {
        WorldServer world = player.getServerForPlayer();
        BlockPos faucetPos = resolvedTarget != null ? resolvedTarget : resolveFaucetPos(world, r.pos);
        if (faucetPos == null || !(world.getTileEntity(faucetPos.x(), faucetPos.y(), faucetPos.z()) instanceof FaucetLogic faucet)) {
            fail("faucet at " + posText(r.pos) + " is no longer present", FailureType.TARGET_LOST);
            return TaskState.FAILED;
        }
        BlockPos targetPos = TConstructLookups.faucetTargetPos(faucetPos);
        TileEntity targetTe = world.getTileEntity(targetPos.x(), targetPos.y(), targetPos.z());

        if (waitingPour) {
            return pollPour(world, faucetPos, faucet, targetPos, targetTe);
        }

        if (r.stopPour) {
            if (faucet.getActive()) {
                TaskState perm = checkPerm(faucetPos, false);
                if (perm != null) {
                    return perm;
                }
                faucet.setActive(true); // 原生为 toggle：active==true 时置为 false
                faucet.markDirty();
                world.markBlockForUpdate(faucetPos.x(), faucetPos.y(), faucetPos.z());
            }
            Optional<CastingStatus> cst = targetTe instanceof CastingBlockLogic cb
                ? Optional.of(TConstructLookups.snapshotCasting(world, player, targetPos, cb))
                : Optional.empty();
            result = new ActionResult(true, List.of(), Optional.empty(), Optional.of(faucet.getActive()), cst, Optional.empty(), 0);
            successMsg = "stopped faucet at " + posText(faucetPos);
            return TaskState.SUCCESS;
        }

        BlockPos srcPos = TConstructLookups.faucetSourcePos(faucetPos, faucet);
        if (srcPos == null) {
            fail("faucet at " + posText(faucetPos) + " has an invalid facing direction", FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        TileEntity srcTe = world.getTileEntity(srcPos.x(), srcPos.y(), srcPos.z());
        if (!(srcTe instanceof IFluidHandler srcHandler)) {
            fail("no fluid container behind faucet at " + posText(srcPos), FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        if (!(targetTe instanceof IFluidHandler)) {
            fail("no casting block or fluid container below faucet at " + posText(targetPos), FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }

        // 显式选择流体（需背后连接冶炼炉排液口）
        SmelteryLogic smeltery = null;
        BlockPos ctrlPos = null;
        if (r.fluidQuery != null && !r.fluidQuery.isBlank()) {
            if (!(srcTe instanceof SmelteryDrainLogic)) {
                fail("fluid selection requires the faucet to be attached to a Tinkers smeltery drain", FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            ResolvedSmeltery resolved;
            try {
                resolved = TConstructLookups.resolveSmeltery(world, srcPos);
            } catch (ApiError err) {
                fail(err.getMessage(), FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            ctrlPos = resolved.pos();
            smeltery = resolved.logic();
            if (!smeltery.validStructure) {
                fail("smeltery at " + posText(ctrlPos) + " is not a valid multiblock", FailureType.UNSUPPORTED);
                return TaskState.FAILED;
            }
            FluidStack matched;
            try {
                matched = TConstructLookups.findMatchingFluid(smeltery.moltenMetal, r.fluidQuery);
            } catch (ApiError err) {
                fail(err.getMessage(), FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            smeltery.reorderFluid(matched.getFluidID(), false);
            smeltery.markDirty();
            world.markBlockForUpdate(ctrlPos.x(), ctrlPos.y(), ctrlPos.z());
            selectedFluidId = TConstructLookups.fluidIdOf(matched);
        }

        ForgeDirection drainSide = faucet.getForgeDirection();
        FluidStack bottom = srcHandler.drain(drainSide, 144, false);
        if (bottom == null || bottom.getFluid() == null || bottom.amount <= 0) {
            fail("no fluid available behind faucet at " + posText(srcPos), FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        if (selectedFluidId == null) {
            selectedFluidId = TConstructLookups.fluidIdOf(bottom);
        }

        if (targetTe instanceof CastingBlockLogic casting) {
            if (!Stacks.isEmpty(casting.getStackInSlot(1))) {
                fail("casting block at " + posText(targetPos) + " already holds finished output "
                    + McRegistries.itemKeyAlwaysMeta(casting.getStackInSlot(1))
                    + "; call tconstruct.take_casting first", FailureType.UNKNOWN);
                return TaskState.FAILED;
            }
            FluidStack cur = casting.getFluid();
            if (cur == null || cur.amount <= 0) {
                CastingRecipe recipe = TConstructLookups.findCastingRecipeFor(casting, bottom, casting.getStackInSlot(0));
                if (recipe == null) {
                    ItemStack cast = casting.getStackInSlot(0);
                    String castDesc = Stacks.isEmpty(cast) ? "empty slot" : McRegistries.itemKeyAlwaysMeta(cast);
                    fail("no " + (casting.getClass().getSimpleName().contains("Basin") ? "basin" : "table")
                        + " casting recipe for fluid " + selectedFluidId + " with " + castDesc, FailureType.UNSUPPORTED);
                    return TaskState.FAILED;
                }
            }
        }

        TaskState perm = checkPerm(faucetPos, false);
        if (perm != null) {
            return perm;
        }

        if (!faucet.getActive() && faucet.liquid == null) {
            faucet.setActive(true);
            faucet.markDirty();
            world.markBlockForUpdate(faucetPos.x(), faucetPos.y(), faucetPos.z());
        }
        pouringFaucetActive = faucet.getActive();
        sawFluidOrActive = pouringFaucetActive || faucet.liquid != null;

        if (!r.waitPour) {
            Optional<CastingStatus> cst = targetTe instanceof CastingBlockLogic cb
                ? Optional.of(TConstructLookups.snapshotCasting(world, player, targetPos, cb))
                : Optional.empty();
            result = new ActionResult(
                true, List.of(), Optional.ofNullable(selectedFluidId), Optional.of(pouringFaucetActive), cst, Optional.empty(), 1);
            successMsg = "started pouring " + selectedFluidId + " from faucet at " + posText(faucetPos);
            return TaskState.SUCCESS;
        }
        waitingPour = true;
        pourWaitTicks = 0;
        return TaskState.RUNNING;
    }

    private TaskState pollPour(
        WorldServer world,
        BlockPos faucetPos,
        FaucetLogic faucet,
        BlockPos targetPos,
        TileEntity targetTe) {
        pourWaitTicks++;
        boolean active = faucet.getActive();
        boolean faucetHasLiquid = faucet.liquid != null && faucet.liquid.amount > 0;
        if (active || faucetHasLiquid) {
            sawFluidOrActive = true;
        }

        if (targetTe instanceof CastingBlockLogic casting) {
            boolean hasOut = !Stacks.isEmpty(casting.getStackInSlot(1));
            FluidStack curFluid = casting.getFluid();
            boolean hasFluid = curFluid != null && curFluid.amount > 0;
            int delay = TConstructLookups.castingDelay(casting);
            if (hasFluid || delay > 0 || hasOut) {
                sawFluidOrActive = true;
            }
            if (sawFluidOrActive && !active && !faucetHasLiquid && !hasFluid && delay == 0 && hasOut) {
                CastingStatus cst = TConstructLookups.snapshotCasting(world, player, targetPos, casting);
                String outDesc = McRegistries.itemKeyAlwaysMeta(casting.getStackInSlot(1));
                result = new ActionResult(
                    true, List.of(), Optional.ofNullable(selectedFluidId), Optional.of(false), Optional.of(cst), Optional.empty(), 1);
                successMsg = "finished casting " + outDesc + " using " + selectedFluidId + " at " + posText(targetPos);
                return TaskState.SUCCESS;
            }
            // 若浇筑口已停但铸造台残留未满且未开始冷却，说明流体余量不足以完成本件铸造
            if (sawFluidOrActive && !active && !faucetHasLiquid && hasFluid && delay == 0 && !hasOut) {
                if (pourWaitTicks > 10) {
                    fail("casting stopped with partial fluid " + TConstructLookups.fluidIdOf(curFluid)
                        + " (" + curFluid.amount + "/" + casting.getCapacity() + " mB) at " + posText(targetPos)
                        + "; smeltery likely ran short of that molten metal", FailureType.NO_MATERIAL);
                    return TaskState.FAILED;
                }
            }
        } else if (sawFluidOrActive && !active && !faucetHasLiquid) {
            result = new ActionResult(
                true, List.of(), Optional.ofNullable(selectedFluidId), Optional.of(false), Optional.empty(), Optional.empty(), 1);
            successMsg = "finished pouring " + selectedFluidId + " at " + posText(faucetPos);
            return TaskState.SUCCESS;
        }

        if (pourWaitTicks >= POUR_WAIT_MAX_TICKS) {
            fail("timed out waiting for casting/pouring to finish at " + posText(targetPos), FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        return TaskState.RUNNING;
    }

    // ---- FILL_FUEL ----

    private TaskState actFillFuel() {
        WorldServer world = player.getServerForPlayer();
        BlockPos tankPos = resolvedTarget != null ? resolvedTarget : resolveTankPos(world, r.pos);
        if (tankPos == null || !(world.getTileEntity(tankPos.x(), tankPos.y(), tankPos.z()) instanceof LavaTankLogic tank)) {
            fail("no Tinkers lava tank at " + posText(r.pos), FailureType.UNSUPPORTED);
            return TaskState.FAILED;
        }
        TaskState perm = checkPerm(tankPos, true);
        if (perm != null) {
            return perm;
        }

        int filledTotal = 0;
        int usedContainers = 0;
        String fuelFluidId = null;
        List<String> returned = new ArrayList<>();

        for (int i = 0; i < r.count; i++) {
            Optional<Stacks.Pick> pickOpt = Stacks.pick(player.inventory, r.itemFilter);
            if (pickOpt.isEmpty()) {
                break;
            }
            int slot = pickOpt.get().slot();
            ItemStack stack = player.inventory.mainInventory[slot];
            ItemStack one = stack.copy();
            one.stackSize = 1;

            if (one.getItem() instanceof IFluidContainerItem container) {
                FluidStack inside = container.getFluid(one);
                if (inside == null || inside.getFluid() == null || inside.amount <= 0) {
                    break;
                }
                if (!Smeltery.isSmelteryFuel(inside.getFluid())) {
                    if (usedContainers == 0) {
                        fail(TConstructLookups.fluidIdOf(inside) + " is not a valid Tinkers smeltery fuel", FailureType.UNSUPPORTED);
                        return TaskState.FAILED;
                    }
                    break;
                }
                int canFill = tank.fill(ForgeDirection.UNKNOWN, inside, false);
                if (canFill <= 0) {
                    break;
                }
                FluidStack drained = container.drain(one, canFill, true);
                if (drained == null || drained.amount <= 0) {
                    break;
                }
                int accepted = tank.fill(ForgeDirection.UNKNOWN, drained, true);
                fuelFluidId = TConstructLookups.fluidIdOf(drained);
                replaceSlot(slot, stack, one, returned);
                filledTotal += accepted;
                usedContainers++;
            } else {
                FluidStack inside = FluidContainerRegistry.getFluidForFilledItem(one);
                if (inside == null || inside.getFluid() == null || inside.amount <= 0) {
                    if (usedContainers == 0) {
                        fail(McRegistries.itemKeyAlwaysMeta(one) + " is not a filled fluid container", FailureType.UNSUPPORTED);
                        return TaskState.FAILED;
                    }
                    break;
                }
                if (!Smeltery.isSmelteryFuel(inside.getFluid())) {
                    if (usedContainers == 0) {
                        fail(TConstructLookups.fluidIdOf(inside) + " is not a valid Tinkers smeltery fuel", FailureType.UNSUPPORTED);
                        return TaskState.FAILED;
                    }
                    break;
                }
                int canFill = tank.fill(ForgeDirection.UNKNOWN, inside, false);
                if (canFill < inside.amount) {
                    break;
                }
                tank.fill(ForgeDirection.UNKNOWN, inside, true);
                ItemStack empty = FluidContainerRegistry.drainFluidContainer(one);
                fuelFluidId = TConstructLookups.fluidIdOf(inside);
                replaceSlot(slot, stack, empty, returned);
                filledTotal += inside.amount;
                usedContainers++;
            }
        }

        if (filledTotal <= 0) {
            fail("could not fill smeltery fuel tank at " + posText(tankPos) + " (tank full or container incompatible)", FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        tank.markDirty();
        world.markBlockForUpdate(tankPos.x(), tankPos.y(), tankPos.z());
        player.inventoryContainer.detectAndSendChanges();
        player.inventory.markDirty();

        ResolvedSmeltery resolved = TConstructLookups.findSmelteryOrNull(world, tankPos);
        if (resolved != null) {
            resolved.logic().updateFuelDisplay();
            resolved.logic().markDirty();
            world.markBlockForUpdate(resolved.pos().x(), resolved.pos().y(), resolved.pos().z());
        }

        FluidStack cur = tank.tank != null ? tank.tank.getFluid() : null;
        boolean has = cur != null && cur.getFluid() != null && cur.amount > 0;
        TankInfo tankInfo = new TankInfo(
            tankPos,
            has ? Optional.of(TConstructLookups.fluidIdOf(cur)) : Optional.empty(),
            has ? Optional.of(TConstructLookups.fluidDisplayName(cur)) : Optional.empty(),
            has ? cur.amount : 0,
            tank.tank != null ? tank.tank.getCapacity() : 0);

        result = new ActionResult(
            true,
            returned,
            Optional.ofNullable(fuelFluidId),
            Optional.empty(),
            Optional.empty(),
            Optional.of(tankInfo),
            filledTotal);
        successMsg = "filled " + filledTotal + " mB of " + fuelFluidId + " into lava tank at " + posText(tankPos);
        return TaskState.SUCCESS;
    }

    private void replaceSlot(int slot, ItemStack stack, ItemStack returned, List<String> log) {
        if (!Stacks.isEmpty(returned)) {
            log.add(McRegistries.itemKeyAlwaysMeta(returned));
        }
        if (stack.stackSize <= 1) {
            player.inventory.mainInventory[slot] = Stacks.isEmpty(returned) ? null : returned;
            return;
        }
        stack.stackSize--;
        if (!Stacks.isEmpty(returned) && !player.inventory.addItemStackToInventory(returned)) {
            player.dropPlayerItemWithRandomChoice(returned, false);
        }
    }

    private boolean moveToMainHand(int slot) {
        int cur = player.inventory.currentItem;
        if (slot == cur) {
            return true;
        }
        if (slot < 9) {
            player.inventory.currentItem = slot;
            player.inventoryContainer.detectAndSendChanges();
            return true;
        }
        ItemStack target = player.inventory.mainInventory[slot];
        player.inventory.mainInventory[slot] = player.inventory.mainInventory[cur];
        player.inventory.mainInventory[cur] = target;
        player.inventoryContainer.detectAndSendChanges();
        player.inventory.markDirty();
        return true;
    }

    private static String posText(BlockPos pos) {
        return pos.x() + "," + pos.y() + "," + pos.z();
    }
}
