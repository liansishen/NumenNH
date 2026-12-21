package com.liansishen.numen.plugins.gregtech;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import net.minecraft.block.Block;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidContainerItem;
import net.minecraftforge.fluids.IFluidTank;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.BadValue;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Note;
import com.liansishen.numen.api.sdk.Omitted;
import com.liansishen.numen.api.sdk.Pending;
import com.liansishen.numen.api.sdk.Positional;
import com.liansishen.numen.api.sdk.SeeAlso;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.sdk.StackRef;
import com.liansishen.numen.plugins.gregtech.GregTechMultiblocks.BusCandidate;
import com.liansishen.numen.plugins.gregtech.GregTechMultiblocks.MultiblockStatus;
import com.liansishen.numen.plugins.gregtech.GregTechMultiblocks.OwnerMultiblock;
import com.liansishen.numen.plugins.gregtech.GregTechMultiblocks.ResolvedHatch;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Deed;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Move;
import com.liansishen.numen.plugins.minecraft.tools.station.Stations;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.IConfigurationCircuitSupport;
import gregtech.api.interfaces.IOreMaterial;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineBronze;
import gregtech.api.metatileentity.implementations.MTEBasicTank;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchMultiInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.objects.GTItemStack;
import gregtech.api.util.GTUtility;
import gregtech.common.blocks.GTBlockOre;
import gregtech.common.covers.Cover;
import gregtech.common.ores.OreInfo;
import gregtech.common.ores.OreManager;
import gregtech.common.tileentities.machines.multi.MTEBrickedBlastFurnace;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSteamBusInput;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSteamBusOutput;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTEHatchCustomFluidBase;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

/**
 * GT5-Unofficial Lua API：机器/管道/多方块拓扑检查、多电路输入总线智能路由、维护仓真工具修护、流体灌装/抽液、虚拟电路与九宫格工具交互。
 */
public final class GregTechApi {

    private static final int DEFAULT_ORE_RADIUS = 16;
    private static final int MAX_ORE_RADIUS = 32;
    private static final int DEFAULT_MACHINE_RADIUS = 16;
    private static final int MAX_MACHINE_RADIUS = 48;
    private static final int MAX_ORE_SAMPLE_POSITIONS = 5;

    private GregTechApi() {}

    // ---- 公共结构 ----

    public record PosArgs(@Doc("The block position of the GregTech machine, hatch, pipe, or multiblock.") BlockPos pos) {}

    public record SlotDetail(int slot, String role, Optional<String> item, Optional<String> name, int count) {}

    public record FluidDetail(int slot, String role, Optional<String> fluid, int amountMb, int capacityMb) {}

    public record MachineDetails(
        String name,
        int metaId,
        BlockPos pos,
        double distance,
        Optional<String> tier,
        String frontFacing,
        Optional<String> outputFacing,
        boolean active,
        boolean allowedToWork,
        int progress,
        int maxProgress,
        Optional<Integer> eut,
        long euStored,
        long euCapacity,
        long steamStored,
        long steamCapacity,
        boolean needsVenting,
        Optional<Boolean> itemAutoOutput,
        Optional<Boolean> fluidAutoOutput,
        Optional<Boolean> allowInputFromOutputSide,
        Optional<Boolean> disableFilter,
        Optional<Boolean> muffled,
        Optional<Integer> circuit,
        Optional<Boolean> multiblockFormed,
        Optional<String> ioMode,
        Optional<BlockPos> controllerPos,
        Optional<String> controllerName,
        Optional<String> lockedItem,
        Optional<String> lockedFluid,
        Optional<Integer> efficiencyPercent,
        List<String> maintenanceIssues,
        List<String> connections,
        Map<String, Integer> hatches,
        Map<String, String> covers,
        List<SlotDetail> slots,
        List<FluidDetail> fluids,
        List<String> infoLines) {}

    // ---- machine ----

    @Fn("Inspect a GregTech machine, hatch, pipe, or multiblock in full: slot layout with roles, fluids, EU/steam, auto-output flags, covers, connections, circuit, io_mode, owning controller (for hatches), lock filters, maintenance issues, multiblock hatch counts, and scanner info lines.")
    @Example("local m = gregtech.machine({x = -210, y = 59, z = 167})\nprint(m.name, m.front_facing, m.output_facing, m.circuit)")
    @SeeAlso({"gregtech.multiblock", "gregtech.scan_machines"})
    public static MachineDetails machine(ServerCall call, PosArgs args) {
        NumenPlayer her = call.her();
        WorldServer world = her.getServerForPlayer();
        BlockPos pos = args.pos();
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof IGregTechTileEntity gtTe) || !gtTe.canAccessData()) {
            throw new ApiError(ErrorKind.NOT_FOUND, "no accessible GregTech machine at " + pos.x() + "," + pos.y() + "," + pos.z(), null);
        }
        IMetaTileEntity mte = gtTe.getMetaTileEntity();
        String name = GregTechDescribers.stripFormatting(mte != null ? mte.getLocalName() : gtTe.getInventoryName());
        double dist = GregTechMultiblocks.distanceTo(her, pos);
        String frontFacing = GregTechDescribers.frontFacing(gtTe, mte);
        Optional<String> outputFacing = Optional.ofNullable(GregTechDescribers.outputFacing(gtTe, mte));
        Optional<Integer> eut = Optional.empty();
        Optional<Boolean> itemAuto = Optional.empty();
        Optional<Boolean> fluidAuto = Optional.empty();
        Optional<Boolean> inputFromOut = Optional.empty();
        Optional<Boolean> disableFilter = Optional.empty();
        Optional<Boolean> muffled = Optional.of(gtTe.isMuffled());
        Optional<Boolean> multiblockFormed = Optional.empty();
        Optional<String> ioMode = Optional.ofNullable(GregTechMultiblocks.ioMode(mte));
        Optional<BlockPos> controllerPos = Optional.empty();
        Optional<String> controllerName = Optional.empty();
        Optional<String> lockedItem = Optional.ofNullable(GregTechMultiblocks.lockedItemOf(mte));
        Optional<String> lockedFluid = Optional.ofNullable(GregTechMultiblocks.lockedFluidOf(mte));
        Optional<Integer> efficiency = Optional.empty();
        List<String> issues = List.of();
        List<String> connections = GregTechDescribers.pipeConnections(mte);
        Map<String, Integer> hatches = new LinkedHashMap<>();
        long steamStored = gtTe.getStoredSteam();
        long steamCap = gtTe.getSteamCapacity();

        if (mte instanceof MTEBasicMachine bm) {
            if (bm.mEUt != 0) {
                eut = Optional.of(bm.mEUt);
            }
            itemAuto = Optional.of(bm.mItemTransfer);
            fluidAuto = Optional.of(bm.mFluidTransfer);
            inputFromOut = Optional.of(bm.mAllowInputFromOutputSide);
            disableFilter = Optional.of(bm.mDisableFilter);
        } else if (mte instanceof MTEHatchInputBus ib) {
            disableFilter = Optional.of(ib.disableFilter);
        } else if (mte instanceof MTEHatchInput ih) {
            disableFilter = Optional.of(ih.disableFilter);
        }

        if (mte instanceof MTEMultiBlockBase multi) {
            multiblockFormed = Optional.of(multi.mMachine);
            efficiency = Optional.of(multi.mEfficiency / 100);
            if (multi.mEUt != 0) {
                eut = Optional.of(multi.mEUt);
            }
            issues = GregTechDescribers.maintenanceIssues(multi);
            for (GregTechMultiblocks.RawHatch rh : GregTechMultiblocks.collectRawHatches(multi)) {
                hatches.merge(rh.role(), 1, Integer::sum);
            }
            if (multi instanceof MTESteamMultiBlockBase<?> steam) {
                try {
                    steamStored = steam.getTotalSteamStored();
                    steamCap = steam.getTotalSteamCapacity();
                } catch (Throwable ignored) {}
            }
        } else if (mte instanceof MTEBrickedBlastFurnace bbf) {
            multiblockFormed = Optional.of(bbf.mMachine);
        } else {
            OwnerMultiblock owner = GregTechMultiblocks.findOwnerMultiblock(world, pos);
            if (owner != null) {
                controllerPos = Optional.of(owner.pos());
                controllerName = Optional.of(owner.name());
            }
        }
        boolean needsVenting = mte instanceof MTEBasicMachineBronze bronze && bronze.needsSteamVenting();

        Map<String, String> covers = new LinkedHashMap<>();
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (gtTe.hasCoverAtSide(side)) {
                Cover cover = gtTe.getCoverAtSide(side);
                if (cover != null) {
                    String desc = GregTechDescribers.stripFormatting(cover.getDescription());
                    if (desc.isEmpty()) {
                        ItemStack coverItem = cover.asItemStack();
                        desc = !Stacks.isEmpty(coverItem) ? GregTechDescribers.gtItemName(coverItem) : "cover";
                    }
                    covers.put(side.name().toLowerCase(Locale.ROOT), desc);
                }
            }
        }

        List<SlotDetail> slots = describeAllSlots(gtTe, mte);
        List<FluidDetail> fluids = describeFluids(gtTe, mte);
        List<String> infoLines = GregTechMultiblocks.readInfoLines(gtTe);

        return new MachineDetails(
            name,
            gtTe.getMetaTileID(),
            pos.immutable(),
            dist,
            Optional.ofNullable(GregTechDescribers.tierName(mte)),
            frontFacing,
            outputFacing,
            gtTe.isActive(),
            gtTe.isAllowedToWork(),
            gtTe.getProgress(),
            gtTe.getMaxProgress(),
            eut,
            gtTe.getStoredEU(),
            gtTe.getEUCapacity(),
            steamStored,
            steamCap,
            needsVenting,
            itemAuto,
            fluidAuto,
            inputFromOut,
            disableFilter,
            muffled,
            Optional.ofNullable(GregTechDescribers.circuitNumber(mte)),
            multiblockFormed,
            ioMode,
            controllerPos,
            controllerName,
            lockedItem,
            lockedFluid,
            efficiency,
            issues,
            connections,
            hatches,
            covers,
            slots,
            fluids,
            infoLines);
    }

    // ---- wait_idle ----

    public record WaitIdleArgs(
        @Doc("Block position of the GregTech machine or multiblock controller.") BlockPos pos,
        @Doc("Maximum wait time in seconds (1-120).")
        @Omitted("60") Optional<Integer> timeoutSeconds,
        @Doc("Polling interval in seconds (1-10).")
        @Omitted("1") Optional<Integer> pollSeconds) {}

    public record WaitIdleResult(
        @Doc("True when the machine became idle before timeout.") boolean idle,
        @Doc("True when timeout_seconds elapsed while the machine was still running.") boolean timedOut,
        @Doc("Final active state when wait ended.") boolean active,
        @Doc("Final progress ticks.") int progress,
        @Doc("Final max progress ticks.") int maxProgress,
        @Doc("Elapsed wait duration in seconds.") double waitedSeconds) {}

    @Fn("Wait server-side until a GregTech machine or multiblock controller becomes idle (without spending script loop calls), returning its final active/progress state.")
    @Example("local w = gregtech.wait_idle({x = 280, y = 4, z = -299}, {timeout_seconds = 60})")
    @SeeAlso({"gregtech.machine", "gregtech.take_output"})
    public static Pending<WaitIdleResult> waitIdle(ServerCall call, WaitIdleArgs args) {
        int timeoutSec = Math.max(1, Math.min(args.timeoutSeconds().orElse(60), 120));
        int pollSec = Math.max(1, Math.min(args.pollSeconds().orElse(1), 10));
        requireMachine(call.her().getServerForPlayer(), args.pos());
        return call.sync(new GregTechWaitIdleTaskRecord(call, args.pos(), timeoutSec, pollSec));
    }

    // ---- multiblock ----

    @Fn("Inspect a GregTech multiblock topology in full from either its controller or any attached hatch: io_mode (hatches vs controller), formed status, energy/steam totals, coil heating capacity, separation/batch/voiding modes, muffler obstruction, maintenance issues, and every hatch with coordinates, 1-based index, circuit, locks, items, and fluids.")
    @Example("local mb = gregtech.multiblock({x = -210, y = 59, z = 167})\nprint(mb.name, mb.io_mode, mb.formed, #mb.hatches)")
    @SeeAlso({"gregtech.scan_machines", "gregtech.maintain", "gregtech.put"})
    public static MultiblockStatus multiblock(ServerCall call, PosArgs args) {
        WorldServer world = call.her().getServerForPlayer();
        return GregTechMultiblocks.snapshotMultiblock(world, call.her(), args.pos());
    }

    // ---- maintain ----

    public record MaintainArgs(
        @Doc("Block position of the multiblock controller or maintenance hatch.") BlockPos pos,
        @Doc("Duct tape usage policy: auto (default, use tools first and tape remaining), always, or never.")
        @Omitted("auto") Optional<String> ductTape) {}

    public record MaintainResult(
        @Doc("True when all maintenance issues are cleared.") boolean repaired,
        @Doc("World block position of the maintenance hatch.") BlockPos hatchPos,
        @Doc("Issues fixed during this call.") List<String> fixed,
        @Doc("Issues still remaining.") List<String> remaining,
        @Doc("Items/tools actually used.") List<String> toolsUsed,
        @Doc("Actionable hint (e.g. missing tool/solder, or re-enabling a disabled controller with soft_mallet).") Optional<String> hint) {}

    @Fn("Walk up to a multiblock's maintenance hatch and repair pending maintenance issues using real GT tools and soldering material (or duct tape) from your inventory.")
    @Example("local r = gregtech.maintain({x = -210, y = 59, z = 167})\nprint(r.repaired, #r.remaining)")
    @Example("gregtech.maintain({x = -210, y = 59, z = 167}, {duct_tape = \"never\"})")
    @SeeAlso({"gregtech.multiblock"})
    public static Pending<MaintainResult> maintain(ServerCall call, MaintainArgs args) {
        String mode = GregTechMultiblocks.parseDuctTapeMode(args.ductTape());
        return call.sync(new GregTechMaintainTaskRecord(call, args.pos(), mode));
    }

    // ---- 槽位与流体描述工具（供 GregTechMultiblocks 复用） ----

    static List<SlotDetail> describeAllSlots(IGregTechTileEntity gtTe, IMetaTileEntity mte) {
        List<SlotDetail> slots = new ArrayList<>();
        int invSize = gtTe.getSizeInventory();
        for (int i = 0; i < invSize; i++) {
            String role = slotRole(mte, i);
            ItemStack stack = gtTe.getStackInSlot(i);
            boolean hasItem = "circuit".equals(role)
                ? (stack != null && stack.getItem() != null)
                : !Stacks.isEmpty(stack);
            if (hasItem) {
                slots.add(new SlotDetail(
                    i,
                    role,
                    Optional.of(McRegistries.itemKeyAlwaysMeta(stack)),
                    Optional.of(circuitDisplayName(role, stack)),
                    stack.stackSize));
            } else {
                slots.add(new SlotDetail(i, role, Optional.empty(), Optional.empty(), 0));
            }
        }
        return slots;
    }

    private static String circuitDisplayName(String role, ItemStack stack) {
        if ("circuit".equals(role) && stack.stackSize == 0) {
            return "Programmed Circuit #" + stack.getItemDamage();
        }
        return GregTechDescribers.gtItemName(stack);
    }

    static List<FluidDetail> describeFluids(IGregTechTileEntity gtTe, IMetaTileEntity mte) {
        List<FluidDetail> fluids = new ArrayList<>();
        if (mte instanceof MTEBasicMachine bm) {
            IFluidTank inTank = bm.getFluidTank();
            if (inTank != null && inTank.getCapacity() > 0) {
                fluids.add(fluidDetail(0, "input", inTank.getFluid(), inTank.getCapacity()));
            }
            IFluidTank outTank = bm.getFluidOutputTank();
            if (outTank != null && outTank.getCapacity() > 0) {
                fluids.add(fluidDetail(1, "output", outTank.getFluid(), outTank.getCapacity()));
            }
            return fluids;
        }
        if (mte instanceof MTEHatchMultiInput multiIn) {
            int maxTypes = multiIn.getMaxType();
            int cap = multiIn.mCapacityPer;
            for (int i = 0; i < maxTypes; i++) {
                fluids.add(fluidDetail(i, "input", multiIn.getFluid(i), cap));
            }
            return fluids;
        }
        if (mte instanceof MTEHatchCustomFluidBase customFluid) {
            fluids.add(fluidDetail(0, "input", customFluid.getFluid(), customFluid.getCapacity()));
            return fluids;
        }
        FluidTankInfo[] infos = gtTe.getTankInfo(ForgeDirection.UNKNOWN);
        if (infos != null) {
            String role = mte instanceof MTEHatchInput ? "input"
                : (mte instanceof MTEHatchOutput ? "output" : "tank");
            for (int i = 0; i < infos.length; i++) {
                FluidTankInfo info = infos[i];
                if (info == null || info.capacity <= 0) {
                    continue;
                }
                fluids.add(fluidDetail(i, role, info.fluid, info.capacity));
            }
        }
        return fluids;
    }

    private static FluidDetail fluidDetail(int slot, String role, FluidStack fs, int capacity) {
        if (fs != null && fs.getFluid() != null && fs.amount > 0) {
            return new FluidDetail(slot, role, Optional.of(McRegistries.fluidId(fs.getFluid())), fs.amount, capacity);
        }
        return new FluidDetail(slot, role, Optional.empty(), 0, capacity);
    }

    private static String slotRole(IMetaTileEntity mte, int slot) {
        if (mte instanceof IConfigurationCircuitSupport ccs && ccs.allowSelectCircuit() && slot == ccs.getCircuitSlot()) {
            return "circuit";
        }
        if (mte instanceof MTEBrickedBlastFurnace) {
            if (slot >= 0 && slot < 3) {
                return "input";
            }
            if (slot >= 3 && slot < 6) {
                return "output";
            }
            return "other";
        }
        if (mte instanceof MTEMultiBlockBase) {
            return slot == 1 ? "controller" : "other";
        }
        if (mte instanceof MTEHatchInputBus || mte instanceof MTEHatchSteamBusInput) {
            return "input";
        }
        if (mte instanceof MTEHatchOutputBus || mte instanceof MTEHatchSteamBusOutput) {
            return "output";
        }
        if (mte instanceof MTEBasicMachine bm) {
            int inStart = bm.getInputSlot();
            if (slot >= inStart && slot < inStart + bm.mInputSlotCount) {
                return "input";
            }
            int outStart = bm.getOutputSlot();
            if (bm.mOutputItems != null && slot >= outStart && slot < outStart + bm.mOutputItems.length) {
                return "output";
            }
            if (slot == bm.getSpecialSlotIndex()) {
                return "special";
            }
            if (slot == bm.rechargerSlotStartIndex() || slot == bm.dechargerSlotStartIndex()) {
                return "charger";
            }
            if (slot == bm.getStackDisplaySlot()) {
                return "display";
            }
            return "other";
        }
        return "slot";
    }

    // ---- put / take ----

    public record PutArgs(
        @Doc("The GregTech machine, input bus, or multiblock controller position.") BlockPos pos,
        @Doc("The item to put in (supports mod:item:meta, mod:item@meta, or an inventory entry).") StackRef item,
        @Doc("How many items to put in.")
        @Omitted("put all you carry of it")
        @Positional Optional<Integer> count,
        @Doc("Target slot role: input (default), special (mold/lens), charger (battery), or controller (multiblock slot 1).")
        @Omitted("input") Optional<String> role,
        @Doc("Explicit underlying inventory slot index (overrides role and multiblock routing).")
        @Omitted("select slots by role") Optional<Integer> slot,
        @Doc("Target input bus virtual circuit number (0-24, 0 = no circuit) when routing from a multiblock controller.")
        @Omitted("auto-route only when there is a single bus or all buses share one circuit") Optional<Integer> circuit,
        @Doc("Explicit 1-based input bus index from gregtech.multiblock(pos).hatches when routing from a multiblock controller.")
        @Omitted("auto-select input bus") Optional<Integer> bus) {}

    @Fn("Walk up to a GregTech machine or input bus (auto-routing from a hatch-based multiblock controller), open it, put items into slots matching a role or circuit-matched input bus, and close it.")
    @Example("gregtech.put({x = -210, y = 59, z = 167}, \"minecraft:iron_ingot\", 8)")
    @Example("gregtech.put({x = -210, y = 59, z = 167}, \"minecraft:iron_ingot\", 1, {circuit = 11})")
    @Example("gregtech.put({x = -210, y = 59, z = 167}, \"minecraft:iron_ingot\", 1, {bus = 2})")
    @SeeAlso({"gregtech.multiblock", "gregtech.set_circuit", "gregtech.take_output"})
    public static Pending<Integer> put(ServerCall call, PutArgs args) {
        BlockPos pos = args.pos();
        WorldServer world = call.her().getServerForPlayer();
        IGregTechTileEntity gtTe = requireMachine(world, pos);
        IMetaTileEntity mte = gtTe.getMetaTileEntity();
        String role = args.role().map(s -> s.trim().toLowerCase(Locale.ROOT)).orElse("input");
        Stacks.Which which = args.item().in(call.her().inventory);
        Integer circuitFilter = GregTechMultiblocks.normalizeCircuitFilter(args.circuit());
        Integer explicitBus = args.bus().orElse(null);

        BlockPos targetPos = pos;
        IGregTechTileEntity targetGt = gtTe;
        IMetaTileEntity targetMte = mte;
        String stationLabel = "GregTech machine";

        if (args.slot().isEmpty() && mte instanceof MTEMultiBlockBase multi && !"controller".equals(role)) {
            if (!multi.mMachine) {
                throw new ApiError(ErrorKind.FAILED,
                    "multiblock at " + fmtPos(pos) + " is not formed yet; cannot route to input bus", null);
            }
            if (!"input".equals(role)) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT,
                    "hatch-based multiblock controllers only support role = \"input\" (auto-routed to input bus) or role = \"controller\" (slot 1)",
                    null);
            }
            boolean sep = false;
            try {
                sep = multi.supportsInputSeparation() && multi.isInputSeparationEnabled();
            } catch (Throwable ignored) {}
            List<BusCandidate> candidates = GregTechMultiblocks.buildInputBusCandidates(multi, which);
            BusCandidate chosen = GregTechMultiblocks.selectInputBusCandidate(candidates, explicitBus, circuitFilter, sep);
            targetPos = chosen.pos();
            targetGt = requireMachine(world, targetPos);
            targetMte = targetGt.getMetaTileEntity();
            stationLabel = "input bus #" + chosen.index()
                + (chosen.circuit() != null ? " (circuit #" + chosen.circuit() + ")" : "");
        } else if (GregTechMultiblocks.isMeHatch(mte)) {
            throw new ApiError(ErrorKind.FAILED, "ME hatches cannot be filled manually", null);
        }

        int[] targetSlots;
        String label;
        if (args.slot().isPresent()) {
            int s = args.slot().get();
            if (s < 0 || s >= targetGt.getSizeInventory()) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "slot " + s + " is out of range (0-" + (targetGt.getSizeInventory() - 1) + ")", null);
            }
            targetSlots = new int[] { s };
            label = "slot " + s;
        } else {
            targetSlots = slotsForRole(targetGt, targetMte, role, true);
            if (targetSlots.length == 0) {
                throw new ApiError(ErrorKind.FAILED, "this GregTech machine has no " + role + " slots", null);
            }
            label = role;
        }
        Move move = Move.putSlots(which, args.count().orElse(null), targetSlots, label);
        return openGtStation(call, targetPos, stationLabel, List.of(move), () -> move.moved().count());
    }

    public record TakeArgs(
        @Doc("The GregTech machine, hatch, or multiblock controller position.") BlockPos pos,
        @Doc("Maximum total items to take.")
        @Omitted("take everything matching")
        @Positional Optional<Integer> count,
        @Doc("Source slot role: output (default), input, special, charger, or controller.")
        @Omitted("output") Optional<String> role,
        @Doc("Optional item filter (supports mod:item, mod:item:meta, mod:item@meta).")
        @Omitted("take any item in the selected slots") Optional<StackRef> item,
        @Doc("Explicit underlying inventory slot index (overrides role and multiblock routing).")
        @Omitted("select slots by role") Optional<Integer> slot,
        @Doc("Explicit 1-based bus index from gregtech.multiblock(pos).hatches when routing from a multiblock controller.")
        @Omitted("pick the first non-empty matching bus") Optional<Integer> bus) {}

    public record TakenOutput(String item, String name, int count) {}

    @Fn("Walk up to a GregTech machine or bus (auto-routing from a hatch-based multiblock controller), open it, pull items from matching slots, and close it.")
    @Example("gregtech.take({x = -210, y = 59, z = 167})")
    @Example("gregtech.take({x = -210, y = 59, z = 167}, 1, {role = \"special\"})")
    @Example("gregtech.take({x = -210, y = 59, z = 167}, {role = \"input\", bus = 2})")
    @SeeAlso({"gregtech.take_output", "gregtech.multiblock"})
    public static Pending<List<TakenOutput>> take(ServerCall call, TakeArgs args) {
        int limit = args.count().orElse(Integer.MAX_VALUE);
        if (limit < 1) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "count must be at least 1; got " + limit, null);
        }
        BlockPos pos = args.pos();
        WorldServer world = call.her().getServerForPlayer();
        IGregTechTileEntity gtTe = requireMachine(world, pos);
        IMetaTileEntity mte = gtTe.getMetaTileEntity();
        String role = args.role().map(s -> s.trim().toLowerCase(Locale.ROOT)).orElse("output");
        Stacks.Which filter = args.item().map(StackRef::toWhich).orElse(null);
        Integer explicitSlot = args.slot().orElse(null);
        Integer explicitBus = args.bus().orElse(null);

        BlockPos targetPos = pos;
        String stationLabel = "GregTech machine";
        if (explicitSlot == null && mte instanceof MTEMultiBlockBase multi && !"controller".equals(role)) {
            ResolvedHatch<IMetaTileEntity> picked = routeTakeBus(multi, role, explicitBus, filter);
            targetPos = picked.pos();
            stationLabel = role + " bus #" + picked.index();
        } else if (explicitSlot != null) {
            if (explicitSlot < 0 || explicitSlot >= gtTe.getSizeInventory()) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "slot " + explicitSlot + " is out of range (0-" + (gtTe.getSizeInventory() - 1) + ")", null);
            }
        }
        return pullFromSlots(call, targetPos, stationLabel, limit, explicitSlot, role, filter);
    }

    private static ResolvedHatch<IMetaTileEntity> routeTakeBus(
        MTEMultiBlockBase multi, String role, Integer explicitBus, Stacks.Which filter) {
        if (!multi.mMachine) {
            throw new ApiError(ErrorKind.FAILED, "this multiblock is not formed yet; cannot route to " + role + " bus", null);
        }
        List<ResolvedHatch<IMetaTileEntity>> buses;
        if ("output".equals(role)) {
            buses = GregTechMultiblocks.outputBuses(multi);
        } else if ("input".equals(role)) {
            buses = GregTechMultiblocks.inputBuses(multi);
        } else {
            throw new ApiError(ErrorKind.BAD_ARGUMENT,
                "hatch-based multiblock controllers only support role = \"output\", \"input\", or \"controller\"", null);
        }
        if (buses.isEmpty()) {
            throw new ApiError(ErrorKind.FAILED, "this multiblock has no " + role + " buses attached", null);
        }
        if (explicitBus != null) {
            int idx = GregTechMultiblocks.normalizeBusIndex(Optional.of(explicitBus), buses.size(), role + " bus");
            ResolvedHatch<IMetaTileEntity> rh = buses.get(idx - 1);
            if (GregTechMultiblocks.isMeHatch(rh.hatch())) {
                throw new ApiError(ErrorKind.FAILED,
                    role + " bus #" + idx + " at " + fmtPos(rh.pos()) + " is an ME hatch", null);
            }
            return rh;
        }
        for (ResolvedHatch<IMetaTileEntity> rh : buses) {
            if (GregTechMultiblocks.isMeHatch(rh.hatch())) {
                continue;
            }
            int[] slots = slotsForRole(rh.gtTe(), rh.hatch(), role, false);
            for (int s : slots) {
                ItemStack st = rh.gtTe().getStackInSlot(s);
                if (!Stacks.isEmpty(st) && (filter == null || filter.matches(st))) {
                    return rh;
                }
            }
        }
        throw new ApiError(ErrorKind.NOT_FOUND, "no matching items found in any manual " + role + " bus", null);
    }

    private static int[] slotsForRole(IGregTechTileEntity gtTe, IMetaTileEntity mte, String role, boolean forPut) {
        return switch (role) {
            case "input" -> {
                if (mte instanceof MTEBrickedBlastFurnace) {
                    yield new int[] { 0, 1, 2 };
                }
                if (mte instanceof MTEHatchInputBus || mte instanceof MTEHatchSteamBusInput) {
                    int circuitSlot = (mte instanceof IConfigurationCircuitSupport ccs && ccs.allowSelectCircuit())
                        ? ccs.getCircuitSlot() : -1;
                    List<Integer> list = new ArrayList<>();
                    int size = gtTe.getSizeInventory();
                    for (int i = 0; i < size; i++) {
                        if (i != circuitSlot) {
                            list.add(i);
                        }
                    }
                    yield list.stream().mapToInt(Integer::intValue).toArray();
                }
                if (mte instanceof MTEBasicMachine bm) {
                    int start = bm.getInputSlot();
                    List<Integer> list = new ArrayList<>();
                    for (int i = start; i < start + bm.mInputSlotCount && i < gtTe.getSizeInventory(); i++) {
                        if (i >= 0) {
                            list.add(i);
                        }
                    }
                    yield list.stream().mapToInt(Integer::intValue).toArray();
                }
                yield collectByRole(gtTe, mte, "slot", forPut);
            }
            case "output" -> outputSlotsOf(gtTe, mte);
            case "controller" -> gtTe.getSizeInventory() > 1 ? new int[] { 1 } : new int[0];
            case "special" -> {
                if (mte instanceof MTEBasicMachine bm) {
                    int idx = bm.getSpecialSlotIndex();
                    yield idx >= 0 && idx < gtTe.getSizeInventory() ? new int[] { idx } : new int[0];
                }
                yield new int[0];
            }
            case "charger" -> {
                if (mte instanceof MTEBasicMachine bm) {
                    int idx = bm.rechargerSlotStartIndex();
                    yield idx >= 0 && idx < gtTe.getSizeInventory() ? new int[] { idx } : new int[0];
                }
                yield new int[0];
            }
            default -> throw new ApiError(ErrorKind.BAD_ARGUMENT,
                "invalid role \"" + role + "\": expected input, output, special, charger, or controller", null);
        };
    }

    private static int[] collectByRole(IGregTechTileEntity gtTe, IMetaTileEntity mte, String role, boolean forPut) {
        List<Integer> list = new ArrayList<>();
        int size = gtTe.getSizeInventory();
        for (int i = 0; i < size; i++) {
            if (mte != null) {
                ItemStack stack = gtTe.getStackInSlot(i);
                if (forPut ? mte.isValidSlot(i) : (!Stacks.isEmpty(stack) && mte.allowPullStack(gtTe, i, ForgeDirection.UNKNOWN, stack))) {
                    list.add(i);
                }
            } else if ("slot".equals(role)) {
                list.add(i);
            }
        }
        return list.stream().mapToInt(Integer::intValue).toArray();
    }

    // ---- take_output ----

    public record TakeOutputArgs(
        @Doc("The GregTech machine, output bus, or multiblock controller position.") BlockPos pos,
        @Doc("Maximum total items to take.")
        @Omitted("take everything in output slots")
        @Positional Optional<Integer> count,
        @Doc("Explicit 1-based output bus index when routing from a multiblock controller.")
        @Omitted("pick the first non-empty output bus") Optional<Integer> bus) {}

    @Fn("Walk up to a GregTech machine or output bus (auto-routing from a multiblock controller), pull items from output slots into your inventory, and close it.")
    @Example("local items = gregtech.take_output({x = -210, y = 59, z = 167})\nfor _, it in ipairs(items) do print(it.name, it.count) end")
    @SeeAlso({"gregtech.take", "gregtech.multiblock"})
    public static Pending<List<TakenOutput>> takeOutput(ServerCall call, TakeOutputArgs args) {
        int limit = args.count().orElse(Integer.MAX_VALUE);
        if (limit < 1) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "count must be at least 1; got " + limit, null);
        }
        BlockPos pos = args.pos();
        IGregTechTileEntity gtTe = requireMachine(call.her().getServerForPlayer(), pos);
        IMetaTileEntity mte = gtTe.getMetaTileEntity();
        BlockPos targetPos = pos;
        String stationLabel = "GregTech machine";
        if (mte instanceof MTEMultiBlockBase multi) {
            ResolvedHatch<IMetaTileEntity> picked = routeTakeBus(multi, "output", args.bus().orElse(null), null);
            targetPos = picked.pos();
            stationLabel = "output bus #" + picked.index();
        }
        return pullFromSlots(call, targetPos, stationLabel, limit, null, "output", null);
    }

    private static Pending<List<TakenOutput>> pullFromSlots(
        ServerCall call, BlockPos pos, String stationLabel, int limit, Integer explicitSlot, String role, Stacks.Which filter) {
        AtomicReference<List<TakenOutput>> takenRef = new AtomicReference<>(List.of());
        String label = explicitSlot != null ? "slot " + explicitSlot : role;
        Deed pull = new Deed((menu, her) -> {
            IGregTechTileEntity liveGt = requireMachine(her.getServerForPlayer(), pos);
            IMetaTileEntity mte = liveGt.getMetaTileEntity();
            int[] outSlots = explicitSlot != null ? new int[] { explicitSlot } : slotsForRole(liveGt, mte, role, false);
            if (outSlots.length == 0) {
                throw new ApiError(ErrorKind.FAILED, "this GregTech machine exposes no " + label + " slots directly", null);
            }
            int remaining = limit;
            List<TakenOutput> taken = new ArrayList<>();
            for (int slotIdx : outSlots) {
                if (remaining <= 0) {
                    break;
                }
                if (slotIdx < 0 || slotIdx >= liveGt.getSizeInventory()) {
                    continue;
                }
                ItemStack stack = liveGt.getStackInSlot(slotIdx);
                if (Stacks.isEmpty(stack)) {
                    continue;
                }
                if (filter != null && !filter.matches(stack)) {
                    continue;
                }
                int want = Math.min(remaining, stack.stackSize);
                ItemStack copy = stack.copy();
                copy.stackSize = want;
                String key = McRegistries.itemKeyAlwaysMeta(stack);
                String name = GregTechDescribers.gtItemName(stack);
                her.inventory.addItemStackToInventory(copy);
                int moved = want - copy.stackSize;
                if (moved > 0) {
                    liveGt.decrStackSize(slotIdx, moved);
                    remaining -= moved;
                    taken.add(new TakenOutput(key, name, moved));
                }
            }
            if (taken.isEmpty()) {
                throw new ApiError(ErrorKind.NOT_FOUND, "no matching items could be taken from " + label + " (empty or inventory full)", null);
            }
            if (mte != null) {
                mte.markDirty();
            }
            liveGt.markDirty();
            menu.detectAndSendChanges();
            her.inventory.markDirty();
            takenRef.set(taken);
            List<String> summary = new ArrayList<>(taken.size());
            for (TakenOutput t : taken) {
                summary.add(t.count() + " " + (t.name().isEmpty() ? t.item() : t.name()));
            }
            return "took " + String.join(", ", summary) + " from " + label;
        });
        return openGtStation(call, pos, stationLabel, List.of(pull), takenRef::get);
    }

    private static int[] outputSlotsOf(IGregTechTileEntity gtTe, IMetaTileEntity mte) {
        if (mte instanceof MTEBrickedBlastFurnace) {
            return new int[] { 3, 4, 5 };
        }
        if (mte instanceof MTEBasicMachine bm && bm.mOutputItems != null) {
            int start = bm.getOutputSlot();
            int len = bm.mOutputItems.length;
            List<Integer> list = new ArrayList<>(len);
            for (int i = start; i < start + len && i < gtTe.getSizeInventory(); i++) {
                if (i >= 0) {
                    list.add(i);
                }
            }
            return list.stream().mapToInt(Integer::intValue).toArray();
        }
        if (mte instanceof MTEHatchOutputBus || mte instanceof MTEHatchSteamBusOutput) {
            int size = gtTe.getSizeInventory();
            int[] all = new int[size];
            for (int i = 0; i < size; i++) {
                all[i] = i;
            }
            return all;
        }
        if (mte != null) {
            List<Integer> pullable = new ArrayList<>();
            int size = gtTe.getSizeInventory();
            for (int i = 0; i < size; i++) {
                ItemStack stack = gtTe.getStackInSlot(i);
                if (!Stacks.isEmpty(stack) && mte.allowPullStack(gtTe, i, ForgeDirection.UNKNOWN, stack)) {
                    pullable.add(i);
                }
            }
            return pullable.stream().mapToInt(Integer::intValue).toArray();
        }
        return new int[0];
    }

    // ---- fill_fluid / drain_fluid ----

    public record FillFluidArgs(
        @Doc("The GregTech machine, fluid hatch, tank, or multiblock controller position.") BlockPos pos,
        @Doc("Filled fluid container item in your inventory (e.g. Oxygen Cell, Steam Cell, water bucket).") StackRef item,
        @Doc("Maximum number of containers to pour in.")
        @Omitted("pour until containers run out or tank is full")
        @Positional Optional<Integer> count,
        @Doc("Optional tank index for multi-input fluid hatches (0-based).")
        @Omitted("pick the matching or first available input tank") Optional<Integer> tank,
        @Doc("Explicit 1-based input hatch index when routing from a multiblock controller.")
        @Omitted("auto-pick matching input hatch") Optional<Integer> hatch) {}

    public record DrainFluidArgs(
        @Doc("The GregTech machine, fluid hatch, tank, or multiblock controller position.") BlockPos pos,
        @Doc("Empty fluid container item in your inventory (e.g. Empty Cell, minecraft:bucket, Universal Fluid Cell).") StackRef item,
        @Doc("Maximum number of containers to fill.")
        @Omitted("drain until containers run out or tank is empty")
        @Positional Optional<Integer> count,
        @Doc("Fluid slot: output (default) or input.")
        @Omitted("output") Optional<String> slot,
        @Doc("Optional tank index for multi-input fluid hatches (0-based).")
        @Omitted("pick the first non-empty tank") Optional<Integer> tank,
        @Doc("Explicit 1-based hatch index when routing from a multiblock controller.")
        @Omitted("pick the first non-empty matching hatch") Optional<Integer> hatch,
        @Doc("Optional fluid id substring filter when routing from a multiblock controller.")
        @Omitted("match any fluid") Optional<String> fluid) {}

    public record FluidTransferResult(
        String fluid,
        int transferredMb,
        int containersUsed,
        Optional<String> returnedItem,
        int tankAmountMb,
        int tankCapacityMb) {}

    @Fn("Walk up to a GregTech machine, fluid hatch, or tank (auto-routing from a multiblock controller to a matching input hatch, including multi-input and steam hatches), empty filled fluid containers into its input tank, and return empty containers.")
    @Example("local r = gregtech.fill_fluid({x = -210, y = 59, z = 167}, \"minecraft:water_bucket\", 1)")
    @SeeAlso({"gregtech.drain_fluid", "gregtech.multiblock"})
    public static Pending<FluidTransferResult> fillFluid(ServerCall call, FillFluidArgs args) {
        int limit = args.count().orElse(Integer.MAX_VALUE);
        if (limit < 1) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "count must be at least 1; got " + limit, null);
        }
        BlockPos pos = args.pos();
        NumenPlayer herInit = call.her();
        IGregTechTileEntity gtTe = requireMachine(herInit.getServerForPlayer(), pos);
        IMetaTileEntity mte = gtTe.getMetaTileEntity();
        Stacks.Which which = args.item().in(herInit.inventory);
        Integer tankIdx = args.tank().orElse(null);
        Integer explicitHatch = args.hatch().orElse(null);

        BlockPos targetPos = pos;
        String stationLabel = "GregTech machine";
        if (mte instanceof MTEMultiBlockBase multi) {
            if (!multi.mMachine) {
                throw new ApiError(ErrorKind.FAILED, "multiblock at " + fmtPos(pos) + " is not formed yet", null);
            }
            int sampleSlot = findMatchingSlot(herInit.inventory.mainInventory, which);
            if (sampleSlot < 0) {
                throw new ApiError(ErrorKind.NO_MATERIAL, "you do not carry matching " + McRegistries.itemId(which.item()), null);
            }
            ItemStack sampleOne = herInit.inventory.mainInventory[sampleSlot].copy();
            sampleOne.stackSize = 1;
            FluidStack sampleFluid = fluidInside(sampleOne);
            if (sampleFluid == null || sampleFluid.getFluid() == null || sampleFluid.amount <= 0) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT,
                    McRegistries.itemKeyAlwaysMeta(sampleOne) + " is not a filled fluid container", null);
            }
            ResolvedHatch<IMetaTileEntity> picked = GregTechMultiblocks.pickInputHatchForFluid(multi, sampleFluid, explicitHatch);
            targetPos = picked.pos();
            stationLabel = "input hatch #" + picked.index();
        } else if (GregTechMultiblocks.isMeHatch(mte)) {
            throw new ApiError(ErrorKind.FAILED, "ME fluid hatches cannot be filled manually", null);
        }

        final BlockPos fillTargetPos = targetPos;
        AtomicReference<FluidTransferResult> resRef = new AtomicReference<>();
        Deed fillDeed = new Deed((menu, her) -> {
            IGregTechTileEntity liveGt = requireMachine(her.getServerForPlayer(), fillTargetPos);
            IMetaTileEntity liveMte = liveGt.getMetaTileEntity();
            IFluidTank directTank = null;
            if (liveMte instanceof MTEBasicMachine bm) {
                directTank = bm.getFluidTank();
                if (directTank == null || directTank.getCapacity() <= 0) {
                    throw new ApiError(ErrorKind.FAILED, "this GregTech machine has no fluid input tank", null);
                }
            } else if (liveMte instanceof MTEHatchMultiInput multiIn) {
                if (tankIdx != null) {
                    if (tankIdx < 0 || tankIdx >= multiIn.getMaxType()) {
                        throw new ApiError(ErrorKind.BAD_ARGUMENT,
                            "tank " + tankIdx + " is out of range (0-" + (multiIn.getMaxType() - 1) + ")", null);
                    }
                    directTank = multiIn.getFluidTanks()[tankIdx];
                }
                // tankIdx 为空时 directTank 保持 null，走 liveGt.fill 多槽自动路由
            } else if (liveMte instanceof MTEBasicTank bt && (tankIdx == null || tankIdx == 0)) {
                if (!bt.canTankBeFilled()) {
                    throw new ApiError(ErrorKind.FAILED, "this GregTech tank does not accept fluid input", null);
                }
                directTank = bt.getFluidTank();
            }

            int totalMoved = 0;
            int usedContainers = 0;
            String movedFluidId = "";
            String returnedKey = null;
            int finalAmount = 0;
            int finalCap = 0;

            for (int iter = 0; iter < limit; iter++) {
                int invSlot = findMatchingSlot(her.inventory.mainInventory, which);
                if (invSlot < 0) {
                    break;
                }
                ItemStack stack = her.inventory.mainInventory[invSlot];
                ItemStack one = stack.copy();
                one.stackSize = 1;

                if (one.getItem() instanceof IFluidContainerItem container) {
                    FluidStack available = container.drain(one, Integer.MAX_VALUE, false);
                    if (available == null || available.getFluid() == null || available.amount <= 0) {
                        break;
                    }
                    if (!fluidAllowed(liveMte, available)) {
                        throw new ApiError(ErrorKind.FAILED,
                            "machine/hatch does not accept fluid " + McRegistries.fluidId(available.getFluid()), null);
                    }
                    int accepted = directTank != null
                        ? directTank.fill(available, false)
                        : liveGt.fill(ForgeDirection.UNKNOWN, available, false);
                    if (accepted <= 0) {
                        break;
                    }
                    FluidStack drained = container.drain(one, accepted, true);
                    if (drained == null || drained.amount <= 0) {
                        break;
                    }
                    int filled = directTank != null
                        ? directTank.fill(drained, true)
                        : liveGt.fill(ForgeDirection.UNKNOWN, drained, true);
                    if (filled <= 0) {
                        break;
                    }
                    movedFluidId = McRegistries.fluidId(drained.getFluid());
                    returnedKey = replaceConsumedContainer(her, invSlot, stack, one);
                    totalMoved += filled;
                    usedContainers++;
                } else {
                    FluidStack content = GTUtility.getFluidForFilledItem(one, true);
                    if (content == null || content.getFluid() == null || content.amount <= 0) {
                        if (usedContainers == 0) {
                            throw new ApiError(ErrorKind.BAD_ARGUMENT,
                                McRegistries.itemKeyAlwaysMeta(one) + " is not a filled fluid container", null);
                        }
                        break;
                    }
                    if (!fluidAllowed(liveMte, content)) {
                        throw new ApiError(ErrorKind.FAILED,
                            "machine/hatch does not accept fluid " + McRegistries.fluidId(content.getFluid()), null);
                    }
                    int accepted = directTank != null
                        ? directTank.fill(content, false)
                        : liveGt.fill(ForgeDirection.UNKNOWN, content, false);
                    if (accepted < content.amount) {
                        break;
                    }
                    int filled = directTank != null
                        ? directTank.fill(content, true)
                        : liveGt.fill(ForgeDirection.UNKNOWN, content, true);
                    if (filled <= 0) {
                        break;
                    }
                    ItemStack empty = GTUtility.getContainerForFilledItem(one, true);
                    movedFluidId = McRegistries.fluidId(content.getFluid());
                    returnedKey = replaceConsumedContainer(her, invSlot, stack, empty);
                    totalMoved += filled;
                    usedContainers++;
                }
            }

            if (totalMoved <= 0) {
                throw new ApiError(ErrorKind.FAILED, "no fluid could be filled (tank full, incompatible fluid, or no matching containers)", null);
            }
            if (directTank != null) {
                finalAmount = directTank.getFluidAmount();
                finalCap = directTank.getCapacity();
            } else {
                FluidTankInfo[] infos = liveGt.getTankInfo(ForgeDirection.UNKNOWN);
                if (infos != null && infos.length > 0) {
                    int idx = tankIdx != null && tankIdx >= 0 && tankIdx < infos.length ? tankIdx : 0;
                    for (int i = 0; i < infos.length; i++) {
                        if (infos[i] != null && infos[i].fluid != null
                            && McRegistries.fluidId(infos[i].fluid.getFluid()).equals(movedFluidId)) {
                            idx = i;
                            break;
                        }
                    }
                    if (infos[idx] != null) {
                        finalAmount = infos[idx].fluid != null ? infos[idx].fluid.amount : 0;
                        finalCap = infos[idx].capacity;
                    }
                }
            }
            if (liveMte != null) {
                liveMte.markDirty();
            }
            liveGt.markDirty();
            menu.detectAndSendChanges();
            her.inventory.markDirty();
            FluidTransferResult res = new FluidTransferResult(
                movedFluidId, totalMoved, usedContainers, Optional.ofNullable(returnedKey), finalAmount, finalCap);
            resRef.set(res);
            return "filled " + totalMoved + " mB of " + movedFluidId + " using " + usedContainers + " container(s)";
        });
        return openGtStation(call, targetPos, stationLabel, List.of(fillDeed), resRef::get);
    }

    @Fn("Walk up to a GregTech machine, fluid hatch, or tank (auto-routing from a multiblock controller), drain fluid into empty containers from your inventory, and close it.")
    @Example("local r = gregtech.drain_fluid({x = -210, y = 59, z = 167}, \"minecraft:bucket\", 1)")
    @Example("gregtech.drain_fluid({x = -210, y = 59, z = 167}, \"minecraft:bucket\", 1, {slot = \"input\"})")
    @SeeAlso({"gregtech.fill_fluid", "gregtech.multiblock"})
    public static Pending<FluidTransferResult> drainFluid(ServerCall call, DrainFluidArgs args) {
        int limit = args.count().orElse(Integer.MAX_VALUE);
        if (limit < 1) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "count must be at least 1; got " + limit, null);
        }
        String slotMode = args.slot().map(s -> s.trim().toLowerCase(Locale.ROOT)).orElse("output");
        if (!"output".equals(slotMode) && !"input".equals(slotMode)) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "invalid slot \"" + slotMode + "\": expected output or input", null);
        }
        BlockPos pos = args.pos();
        IGregTechTileEntity gtTe = requireMachine(call.her().getServerForPlayer(), pos);
        IMetaTileEntity mte = gtTe.getMetaTileEntity();
        Stacks.Which which = args.item().in(call.her().inventory);
        Integer tankIdx = args.tank().orElse(null);
        Integer explicitHatch = args.hatch().orElse(null);
        String fluidFilter = args.fluid().map(String::trim).filter(s -> !s.isEmpty()).orElse(null);

        BlockPos targetPos = pos;
        String stationLabel = "GregTech machine";
        if (mte instanceof MTEMultiBlockBase multi) {
            if (!multi.mMachine) {
                throw new ApiError(ErrorKind.FAILED, "multiblock at " + fmtPos(pos) + " is not formed yet", null);
            }
            ResolvedHatch<IMetaTileEntity> picked = GregTechMultiblocks.pickHatchForDrain(multi, slotMode, explicitHatch, fluidFilter);
            targetPos = picked.pos();
            stationLabel = slotMode + " hatch #" + picked.index();
        } else if (GregTechMultiblocks.isMeHatch(mte)) {
            throw new ApiError(ErrorKind.FAILED, "ME fluid hatches cannot be drained manually", null);
        }

        final BlockPos drainTargetPos = targetPos;
        AtomicReference<FluidTransferResult> resRef = new AtomicReference<>();
        Deed drainDeed = new Deed((menu, her) -> {
            IGregTechTileEntity liveGt = requireMachine(her.getServerForPlayer(), drainTargetPos);
            IMetaTileEntity liveMte = liveGt.getMetaTileEntity();
            IFluidTank directTank = null;
            if (liveMte instanceof MTEBasicMachine bm) {
                directTank = "input".equals(slotMode) ? bm.getFluidTank() : bm.getFluidOutputTank();
                if (directTank == null || directTank.getCapacity() <= 0) {
                    throw new ApiError(ErrorKind.FAILED, "this GregTech machine has no fluid " + slotMode + " tank", null);
                }
            } else if (liveMte instanceof MTEHatchMultiInput multiIn) {
                if (tankIdx != null) {
                    if (tankIdx < 0 || tankIdx >= multiIn.getMaxType()) {
                        throw new ApiError(ErrorKind.BAD_ARGUMENT,
                            "tank " + tankIdx + " is out of range (0-" + (multiIn.getMaxType() - 1) + ")", null);
                    }
                    directTank = multiIn.getFluidTanks()[tankIdx];
                } else {
                    for (int i = 0; i < multiIn.getMaxType(); i++) {
                        FluidStack fs = multiIn.getFluid(i);
                        if (fs != null && fs.getFluid() != null && fs.amount > 0) {
                            if (fluidFilter == null || McRegistries.fluidId(fs.getFluid()).toLowerCase(Locale.ROOT)
                                .contains(fluidFilter.toLowerCase(Locale.ROOT))) {
                                directTank = multiIn.getFluidTanks()[i];
                                break;
                            }
                        }
                    }
                    if (directTank == null) {
                        throw new ApiError(ErrorKind.FAILED, "no matching non-empty slot in multi-input hatch", null);
                    }
                }
            } else if (liveMte instanceof MTEBasicTank bt && (tankIdx == null || tankIdx == 0)) {
                if (!bt.canTankBeEmptied()) {
                    throw new ApiError(ErrorKind.FAILED, "this GregTech tank cannot be emptied", null);
                }
                directTank = bt.getFluidTank();
            }

            int totalMoved = 0;
            int usedContainers = 0;
            String movedFluidId = "";
            String returnedKey = null;
            int finalAmount = 0;
            int finalCap = 0;

            for (int iter = 0; iter < limit; iter++) {
                int invSlot = findMatchingSlot(her.inventory.mainInventory, which);
                if (invSlot < 0) {
                    break;
                }
                FluidStack available = directTank != null
                    ? directTank.getFluid()
                    : liveGt.drain(ForgeDirection.UNKNOWN, Integer.MAX_VALUE, false);
                if (available == null || available.getFluid() == null || available.amount <= 0) {
                    break;
                }
                ItemStack stack = her.inventory.mainInventory[invSlot];
                ItemStack one = stack.copy();
                one.stackSize = 1;

                if (one.getItem() instanceof IFluidContainerItem container) {
                    int accepted = container.fill(one, available.copy(), false);
                    if (accepted <= 0) {
                        break;
                    }
                    FluidStack drained = directTank != null
                        ? directTank.drain(accepted, true)
                        : liveGt.drain(ForgeDirection.UNKNOWN, accepted, true);
                    if (drained == null || drained.amount <= 0) {
                        break;
                    }
                    container.fill(one, drained, true);
                    movedFluidId = McRegistries.fluidId(drained.getFluid());
                    returnedKey = replaceConsumedContainer(her, invSlot, stack, one);
                    totalMoved += drained.amount;
                    usedContainers++;
                } else {
                    ItemStack filled = GTUtility.fillFluidContainer(available.copy(), one, false, true);
                    if (filled == null || filled.getItem() == null) {
                        break;
                    }
                    FluidStack takenFluid = GTUtility.getFluidForFilledItem(filled, true);
                    int need = takenFluid != null ? takenFluid.amount : 0;
                    if (need <= 0 || need > available.amount) {
                        break;
                    }
                    FluidStack drained = directTank != null
                        ? directTank.drain(need, true)
                        : liveGt.drain(ForgeDirection.UNKNOWN, need, true);
                    if (drained == null || drained.amount <= 0) {
                        break;
                    }
                    movedFluidId = McRegistries.fluidId(drained.getFluid());
                    returnedKey = replaceConsumedContainer(her, invSlot, stack, filled);
                    totalMoved += drained.amount;
                    usedContainers++;
                }
            }

            if (totalMoved <= 0) {
                throw new ApiError(ErrorKind.FAILED, "no fluid could be drained (tank empty or containers incompatible/insufficient)", null);
            }
            if (directTank != null) {
                finalAmount = directTank.getFluidAmount();
                finalCap = directTank.getCapacity();
            } else {
                FluidTankInfo[] infos = liveGt.getTankInfo(ForgeDirection.UNKNOWN);
                if (infos != null && infos.length > 0) {
                    int idx = tankIdx != null && tankIdx >= 0 && tankIdx < infos.length ? tankIdx : 0;
                    if (infos[idx] != null) {
                        finalAmount = infos[idx].fluid != null ? infos[idx].fluid.amount : 0;
                        finalCap = infos[idx].capacity;
                    }
                }
            }
            if (liveMte != null) {
                liveMte.markDirty();
            }
            liveGt.markDirty();
            menu.detectAndSendChanges();
            her.inventory.markDirty();
            FluidTransferResult res = new FluidTransferResult(
                movedFluidId, totalMoved, usedContainers, Optional.ofNullable(returnedKey), finalAmount, finalCap);
            resRef.set(res);
            return "drained " + totalMoved + " mB of " + movedFluidId + " into " + usedContainers + " container(s)";
        });
        return openGtStation(call, targetPos, stationLabel, List.of(drainDeed), resRef::get);
    }

    private static FluidStack fluidInside(ItemStack one) {
        if (one.getItem() instanceof IFluidContainerItem container) {
            return container.drain(one, Integer.MAX_VALUE, false);
        }
        return GTUtility.getFluidForFilledItem(one, true);
    }

    private static boolean fluidAllowed(IMetaTileEntity mte, FluidStack fs) {
        if (mte instanceof MTEBasicMachine bm) {
            return bm.isFluidInputAllowed(fs);
        }
        if (mte instanceof MTEHatchInput ih) {
            return ih.isFluidInputAllowed(fs);
        }
        if (mte instanceof MTEHatchCustomFluidBase cf) {
            return cf.isFluidInputAllowed(fs);
        }
        return true;
    }

    private static int findMatchingSlot(ItemStack[] inv, Stacks.Which which) {
        for (int i = 0; i < inv.length; i++) {
            if (which.matches(inv[i])) {
                return i;
            }
        }
        return -1;
    }

    private static String replaceConsumedContainer(NumenPlayer her, int invSlot, ItemStack stack, ItemStack returned) {
        String key = !Stacks.isEmpty(returned) ? McRegistries.itemKeyAlwaysMeta(returned) : null;
        if (stack.stackSize <= 1) {
            her.inventory.mainInventory[invSlot] = Stacks.isEmpty(returned) ? null : returned;
            return key;
        }
        stack.stackSize--;
        if (!Stacks.isEmpty(returned)) {
            if (!her.inventory.addItemStackToInventory(returned)) {
                her.dropPlayerItemWithRandomChoice(returned, false);
            }
        }
        return key;
    }

    // ---- use_tool ----

    public record UseToolArgs(
        @Doc("The GregTech machine, hatch, or pipe position.") BlockPos pos,
        @Doc("Tool role (wrench, screwdriver, wire_cutter, soft_mallet, hard_hammer, crowbar, soldering_iron) or an explicit item id.") String tool,
        @Doc("Target logical side on the GT 3x3 grid: down, up, north, south, west, or east.")
        @Omitted("use the clicked face") Optional<String> side,
        @Doc("Physical block face to click: down, up, north, south, west, or east.")
        @Omitted("auto-pick facing you (or output/front face for screwdriver on basic machines)") Optional<String> clickFace,
        @Doc("Hold sneak while right-clicking (e.g. Shift+wrench rotates front facing, Shift+screwdriver toggles input filter, Shift+crowbar removes covers).")
        @Omitted("press standing") Optional<Boolean> sneak) {}

    public record ToolActionResult(
        boolean accepted,
        String toolUsed,
        String clickFace,
        String targetSide,
        boolean sneak,
        Optional<String> frontFacing,
        Optional<String> outputFacing,
        Optional<Boolean> allowInputFromOutputSide,
        Optional<Boolean> disableFilter,
        Optional<Boolean> allowedToWork,
        Optional<Boolean> muffled,
        List<String> connections,
        Map<String, String> covers) {}

    @Fn("Walk up to a GregTech machine or pipe, equip a matching GT tool from your inventory, right-click the exact GT 3x3 grid point for the requested logical side, and return the updated machine/pipe state.")
    @Example("gregtech.use_tool({x = -210, y = 59, z = 167}, \"wrench\", {side = \"east\"})")
    @Example("gregtech.use_tool({x = -210, y = 59, z = 167}, \"screwdriver\")")
    @Example("gregtech.use_tool({x = -210, y = 59, z = 167}, \"wire_cutter\", {side = \"west\"})")
    public static Pending<ToolActionResult> useTool(ServerCall call, UseToolArgs args) {
        NumenPlayer her = call.her();
        String rawTool = args.tool().trim();
        String normTool = rawTool.toLowerCase(Locale.ROOT);
        Collection<GTItemStack> toolList = toolListFor(normTool);
        Stacks.Which toolWhich;
        String toolLabel;
        if (toolList != null) {
            ItemStack found = findToolInInventory(her.inventory.mainInventory, toolList);
            if (found == null) {
                throw new ApiError(ErrorKind.NO_MATERIAL, "you do not carry a GregTech " + normTool, null);
            }
            toolWhich = Stacks.Which.exactly(found);
            toolLabel = normTool;
        } else {
            try {
                toolWhich = StackRef.parseString(rawTool).in(her.inventory);
            } catch (BadValue bad) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, bad.getMessage(), null);
            }
            if (Stacks.pick(her.inventory, toolWhich).isEmpty()) {
                throw new ApiError(ErrorKind.NO_MATERIAL, "you do not carry " + rawTool, null);
            }
            toolLabel = rawTool;
        }

        Direction targetSide = parseOptionalDir(args.side(), "side");
        Direction clickFace = parseOptionalDir(args.clickFace(), "click_face");
        boolean sneak = args.sneak().orElse(false);
        boolean screwdriverAutoFace = "screwdriver".equals(normTool) && targetSide == null && clickFace == null;

        return call.sync(new GregTechToolTaskRecord(
            call, args.pos(), toolLabel, toolWhich, targetSide, clickFace, sneak, screwdriverAutoFace));
    }

    private static Collection<GTItemStack> toolListFor(String name) {
        return switch (name) {
            case "wrench" -> GregTechAPI.sWrenchList;
            case "screwdriver" -> GregTechAPI.sScrewdriverList;
            case "wire_cutter" -> GregTechAPI.sWireCutterList;
            case "soft_mallet" -> GregTechAPI.sSoftMalletList;
            case "hard_hammer" -> GregTechAPI.sHardHammerList;
            case "crowbar" -> GregTechAPI.sCrowbarList;
            case "soldering_iron" -> GregTechAPI.sSolderingToolList;
            default -> null;
        };
    }

    private static ItemStack findToolInInventory(ItemStack[] inv, Collection<GTItemStack> list) {
        for (ItemStack stack : inv) {
            if (!Stacks.isEmpty(stack) && GTUtility.isStackInList(stack, list)) {
                return stack;
            }
        }
        return null;
    }

    private static Direction parseOptionalDir(Optional<String> raw, String field) {
        if (raw.isEmpty()) {
            return null;
        }
        Direction dir = Direction.byName(raw.get().trim());
        if (dir == null) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT,
                "invalid " + field + " \"" + raw.get() + "\": expected down, up, north, south, west, or east", null);
        }
        return dir;
    }

    // ---- set_auto_output ----

    public record SetAutoOutputArgs(
        @Doc("The GregTech singleblock machine position.") BlockPos pos,
        @Doc("Enable or disable item auto-output.")
        @Omitted("leave unchanged") Optional<Boolean> item,
        @Doc("Enable or disable fluid auto-output.")
        @Omitted("leave unchanged") Optional<Boolean> fluid) {}

    public record AutoOutputState(boolean itemAutoOutput, boolean fluidAutoOutput) {}

    @Fn("Walk up to a GregTech singleblock machine, open it, toggle item and/or fluid auto-output, and close it.")
    @Example("gregtech.set_auto_output({x = -210, y = 59, z = 167}, {item = true})")
    @Example("gregtech.set_auto_output({x = -210, y = 59, z = 167}, {item = true, fluid = true})")
    public static Pending<AutoOutputState> setAutoOutput(ServerCall call, SetAutoOutputArgs args) {
        if (args.item().isEmpty() && args.fluid().isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "pass at least one of item or fluid", null);
        }
        BlockPos pos = args.pos();
        IGregTechTileEntity gtTe = requireMachine(call.her().getServerForPlayer(), pos);
        if (!(gtTe.getMetaTileEntity() instanceof MTEBasicMachine)) {
            throw new ApiError(ErrorKind.FAILED, "auto-output toggle is only supported on GregTech singleblock basic machines", null);
        }
        AtomicReference<AutoOutputState> stateRef = new AtomicReference<>();
        Deed toggle = new Deed((menu, her) -> {
            IGregTechTileEntity liveGt = requireMachine(her.getServerForPlayer(), pos);
            if (!(liveGt.getMetaTileEntity() instanceof MTEBasicMachine bm)) {
                throw new ApiError(ErrorKind.FAILED, "machine no longer supports auto-output toggles", null);
            }
            args.item().ifPresent(v -> bm.mItemTransfer = v);
            args.fluid().ifPresent(v -> bm.mFluidTransfer = v);
            bm.markDirty();
            liveGt.markDirty();
            menu.detectAndSendChanges();
            AutoOutputState state = new AutoOutputState(bm.mItemTransfer, bm.mFluidTransfer);
            stateRef.set(state);
            return "set auto-output (item=" + state.itemAutoOutput() + ", fluid=" + state.fluidAutoOutput() + ")";
        });
        return openGtStation(call, pos, "GregTech machine", List.of(toggle), stateRef::get);
    }

    // ---- scan_ores ----

    public record ScanOresArgs(
        @Doc("Optional case-insensitive material substring filter, e.g. coal or copper.")
        @Omitted("return all GregTech ore materials")
        @Positional Optional<String> material,
        @Doc("Spherical search radius in blocks (1-" + MAX_ORE_RADIUS + ").")
        @Omitted("search " + DEFAULT_ORE_RADIUS + " blocks around you")
        Optional<Integer> radius) {}

    public record OreGroup(String material, String stone, boolean small, int harvestLevel, int count, List<BlockPos> nearest) {}

    public record OreScanResult(int radius, int totalOres, List<OreGroup> groups) {}

    @Fn("Scan loaded chunks around you for GregTech ores, grouped by material, stone type, and small/normal, with harvest level and nearest coordinates.")
    @Example("local scan = gregtech.scan_ores(\"coal\")\nprint(scan.total_ores, scan.groups[1] and scan.groups[1].nearest[1].x)")
    @Example("gregtech.scan_ores({radius = 24})")
    @Example("gregtech.scan_ores(\"copper\", {radius = 24})")
    @Note("Only already-loaded chunks are read; chunks are never force-loaded.")
    public static OreScanResult scanOres(ServerCall call, ScanOresArgs args) {
        NumenPlayer her = call.her();
        WorldServer world = her.getServerForPlayer();
        int radius = Math.clamp(args.radius().orElse(DEFAULT_ORE_RADIUS), 1, MAX_ORE_RADIUS);
        String filter = args.material().map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).orElse(null);

        int cx = (int) Math.floor(her.posX);
        int cy = (int) Math.floor(her.posY);
        int cz = (int) Math.floor(her.posZ);
        int rSq = radius * radius;
        int minY = Math.max(0, cy - radius);
        int maxY = Math.min(world.getHeight() - 1, cy + radius);

        Map<String, MutableOreGroup> grouped = new LinkedHashMap<>();
        int total = 0;

        for (int x = cx - radius; x <= cx + radius; x++) {
            int dx = x - cx;
            for (int z = cz - radius; z <= cz + radius; z++) {
                int dz = z - cz;
                if (dx * dx + dz * dz > rSq) {
                    continue;
                }
                if (!world.blockExists(x, cy, z)) {
                    continue;
                }
                for (int y = minY; y <= maxY; y++) {
                    int dy = y - cy;
                    int distSq = dx * dx + dy * dy + dz * dz;
                    if (distSq > rSq) {
                        continue;
                    }
                    Block block = world.getBlock(x, y, z);
                    if (!(block instanceof GTBlockOre)) {
                        continue;
                    }
                    try (OreInfo<IOreMaterial> info = OreManager.getOreInfo(world, x, y, z)) {
                        if (info == null || info.material == null) {
                            continue;
                        }
                        String matName = GregTechDescribers.materialName(info.material);
                        String internal = info.material.getInternalName();
                        if (filter != null) {
                            boolean hit = matName.toLowerCase(Locale.ROOT).contains(filter)
                                || (internal != null && internal.toLowerCase(Locale.ROOT).contains(filter));
                            if (!hit) {
                                continue;
                            }
                        }
                        String stone = GregTechDescribers.stoneName(info.stoneType);
                        boolean small = info.isSmall;
                        int harvest = block.getHarvestLevel(world.getBlockMetadata(x, y, z));
                        String key = matName + "|" + stone + "|" + small;
                        MutableOreGroup g = grouped.computeIfAbsent(
                            key,
                            k -> new MutableOreGroup(matName, stone, small, harvest));
                        g.count++;
                        g.harvestLevel = Math.min(g.harvestLevel, harvest);
                        g.samples.add(new ScoredPos(new BlockPos(x, y, z), distSq));
                        total++;
                    } catch (RuntimeException ignored) {}
                }
            }
        }

        List<OreGroup> groups = new ArrayList<>(grouped.size());
        for (MutableOreGroup g : grouped.values()) {
            g.samples.sort(Comparator.comparingInt(s -> s.distSq));
            List<BlockPos> nearest = g.samples.stream().limit(MAX_ORE_SAMPLE_POSITIONS).map(s -> s.pos).toList();
            groups.add(new OreGroup(g.material, g.stone, g.small, g.harvestLevel, g.count, nearest));
        }
        groups.sort(Comparator.comparingInt((OreGroup g) -> -g.count).thenComparing(g -> g.material));
        return new OreScanResult(radius, total, groups);
    }

    private record ScoredPos(BlockPos pos, int distSq) {}

    private static final class MutableOreGroup {
        final String material;
        final String stone;
        final boolean small;
        int harvestLevel;
        int count;
        final List<ScoredPos> samples = new ArrayList<>();

        MutableOreGroup(String material, String stone, boolean small, int harvestLevel) {
            this.material = material;
            this.stone = stone;
            this.small = small;
            this.harvestLevel = harvestLevel;
        }
    }

    // ---- scan_machines ----

    public record ScanMachinesArgs(
        @Doc("Optional case-insensitive machine name filter, e.g. macerator or blast furnace.")
        @Omitted("return all GregTech machines")
        @Positional Optional<String> name,
        @Doc("Spherical search radius in blocks (1-" + MAX_MACHINE_RADIUS + ").")
        @Omitted("search " + DEFAULT_MACHINE_RADIUS + " blocks around you")
        Optional<Integer> radius,
        @Doc("Kind filter: all (default), multiblock, singleblock, hatch, or pipe.")
        @Omitted("all") Optional<String> kind) {}

    public record MachineBrief(
        String name,
        int metaId,
        String kind,
        Optional<String> ioMode,
        BlockPos pos,
        double distance,
        Optional<String> tier,
        boolean active,
        boolean allowedToWork,
        Optional<String> problem) {}

    @Fn("Find nearby GregTech machines in loaded chunks, sorted nearest first, with kind, io_mode, status, and problem flags.")
    @Example("for _, m in ipairs(gregtech.scan_machines()) do print(m.name, m.kind, m.pos.x, m.pos.y, m.pos.z, m.problem) end")
    @Example("gregtech.scan_machines({radius = 24, kind = \"multiblock\"})")
    @SeeAlso({"gregtech.multiblock", "gregtech.machine"})
    public static List<MachineBrief> scanMachines(ServerCall call, ScanMachinesArgs args) {
        NumenPlayer her = call.her();
        WorldServer world = her.getServerForPlayer();
        int radius = Math.clamp(args.radius().orElse(DEFAULT_MACHINE_RADIUS), 1, MAX_MACHINE_RADIUS);
        String filter = args.name().map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).orElse(null);
        String kindFilter = GregTechMultiblocks.parseScanKind(args.kind());
        double rSq = radius * (double) radius;

        int minChunkX = ((int) Math.floor(her.posX) - radius) >> 4;
        int maxChunkX = ((int) Math.floor(her.posX) + radius) >> 4;
        int minChunkZ = ((int) Math.floor(her.posZ) - radius) >> 4;
        int maxChunkZ = ((int) Math.floor(her.posZ) + radius) >> 4;

        List<MachineBrief> out = new ArrayList<>();
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                if (!world.getChunkProvider().chunkExists(cx, cz)) {
                    continue;
                }
                Chunk chunk = world.getChunkFromChunkCoords(cx, cz);
                if (chunk == null || chunk.chunkTileEntityMap == null) {
                    continue;
                }
                for (Object obj : chunk.chunkTileEntityMap.values()) {
                    if (!(obj instanceof IGregTechTileEntity gtTe) || !gtTe.canAccessData()) {
                        continue;
                    }
                    double dSq = her.getDistanceSq(gtTe.getXCoord() + 0.5, gtTe.getYCoord() + 0.5, gtTe.getZCoord() + 0.5);
                    if (dSq > rSq) {
                        continue;
                    }
                    IMetaTileEntity mte = gtTe.getMetaTileEntity();
                    String kind = GregTechMultiblocks.machineKind(mte);
                    if (!"all".equals(kindFilter) && !kindFilter.equals(kind)) {
                        continue;
                    }
                    String machineName = GregTechDescribers.stripFormatting(mte != null ? mte.getLocalName() : gtTe.getInventoryName());
                    if (filter != null && !machineName.toLowerCase(Locale.ROOT).contains(filter)) {
                        continue;
                    }
                    String problem = machineProblem(gtTe, mte);
                    out.add(new MachineBrief(
                        machineName,
                        gtTe.getMetaTileID(),
                        kind,
                        Optional.ofNullable(GregTechMultiblocks.ioMode(mte)),
                        new BlockPos(gtTe.getXCoord(), gtTe.getYCoord(), gtTe.getZCoord()),
                        Math.round(Math.sqrt(dSq) * 10.0) / 10.0,
                        Optional.ofNullable(GregTechDescribers.tierName(mte)),
                        gtTe.isActive(),
                        gtTe.isAllowedToWork(),
                        Optional.ofNullable(problem)));
                }
            }
        }
        out.sort(Comparator.comparingDouble(MachineBrief::distance));
        return out;
    }

    private static String machineProblem(IGregTechTileEntity gtTe, IMetaTileEntity mte) {
        if (mte instanceof MTEMultiBlockBase multi) {
            if (!multi.mMachine) {
                return "unformed";
            }
            List<String> issues = GregTechDescribers.maintenanceIssues(multi);
            if (!issues.isEmpty()) {
                return "maintenance:" + String.join(",", issues);
            }
        } else if (mte instanceof MTEBrickedBlastFurnace bbf && !bbf.mMachine) {
            return "unformed";
        }
        if (GregTechMultiblocks.isMufflerObstructed(gtTe, mte)) {
            return "muffler_obstructed";
        }
        if (mte instanceof MTEBasicMachineBronze bronze && bronze.needsSteamVenting()) {
            return "needs_venting";
        }
        if (gtTe.wasShutdown() && gtTe.getLastShutDownReason() != null) {
            String msg = GregTechDescribers.stripFormatting(gtTe.getLastShutDownReason().getDisplayString());
            return "shutdown:" + (msg.isEmpty() ? gtTe.getLastShutDownReason().getKey() : msg);
        }
        return null;
    }

    // ---- set_circuit ----

    public record SetCircuitArgs(
        @Doc("The GregTech machine, input bus, or multiblock controller position.") BlockPos pos,
        @Doc("Programmed circuit number: 1-24 to select, or 0 to clear.") int number,
        @Doc("Explicit 1-based input bus index when routing from a multiblock controller with multiple input buses.")
        @Omitted("auto-pick the single input bus") Optional<Integer> bus) {}

    @Fn("Walk up to a GregTech machine or input bus (auto-routing from a multiblock controller when unambiguous), set its virtual programmed circuit (1-24, or 0 to clear), and close it.")
    @Example("gregtech.set_circuit({x = -210, y = 59, z = 167}, 1)")
    @Example("gregtech.set_circuit({x = -210, y = 59, z = 167}, 11, {bus = 2})")
    @SeeAlso({"gregtech.multiblock", "gregtech.put"})
    public static Pending<Integer> setCircuit(ServerCall call, SetCircuitArgs args) {
        int num = args.number();
        if (num < 0 || num > 24) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "circuit number must be between 0 and 24; got " + num, null);
        }
        BlockPos pos = args.pos();
        WorldServer world = call.her().getServerForPlayer();
        IGregTechTileEntity gtTe = requireMachine(world, pos);
        IMetaTileEntity mte = gtTe.getMetaTileEntity();

        BlockPos targetPos = pos;
        String stationLabel = "GregTech machine";
        if (!(mte instanceof IConfigurationCircuitSupport ccs && ccs.allowSelectCircuit())) {
            if (mte instanceof MTEMultiBlockBase multi) {
                if (!multi.mMachine) {
                    throw new ApiError(ErrorKind.FAILED, "multiblock at " + fmtPos(pos) + " is not formed yet", null);
                }
                List<ResolvedHatch<IMetaTileEntity>> allBuses = GregTechMultiblocks.inputBuses(multi);
                if (allBuses.isEmpty()) {
                    throw new ApiError(ErrorKind.FAILED, "this multiblock has no input buses attached", null);
                }
                Integer explicitBus = args.bus().orElse(null);
                ResolvedHatch<IMetaTileEntity> picked;
                if (explicitBus != null) {
                    int idx = GregTechMultiblocks.normalizeBusIndex(Optional.of(explicitBus), allBuses.size(), "input bus");
                    picked = allBuses.get(idx - 1);
                } else {
                    List<ResolvedHatch<IMetaTileEntity>> configurable = allBuses.stream()
                        .filter(h -> !GregTechMultiblocks.isMeHatch(h.hatch())
                            && h.hatch() instanceof IConfigurationCircuitSupport hc && hc.allowSelectCircuit())
                        .toList();
                    if (configurable.isEmpty()) {
                        throw new ApiError(ErrorKind.FAILED, "no input bus on this multiblock supports virtual programmed circuits", null);
                    }
                    if (configurable.size() > 1) {
                        List<BusCandidate> desc = GregTechMultiblocks.buildInputBusCandidates(multi, null);
                        throw new ApiError(ErrorKind.BAD_ARGUMENT,
                            "multiple input buses support circuits; specify {bus = idx} or an explicit bus position. Available: "
                                + GregTechMultiblocks.describeBuses(desc),
                            null);
                    }
                    picked = configurable.get(0);
                }
                if (GregTechMultiblocks.isMeHatch(picked.hatch())
                    || !(picked.hatch() instanceof IConfigurationCircuitSupport hc && hc.allowSelectCircuit())) {
                    throw new ApiError(ErrorKind.FAILED,
                        "input bus #" + picked.index() + " at " + fmtPos(picked.pos()) + " does not support virtual circuit selection", null);
                }
                targetPos = picked.pos();
                stationLabel = "input bus #" + picked.index();
            } else {
                throw new ApiError(ErrorKind.FAILED, "this GregTech machine does not support virtual programmed circuit selection", null);
            }
        }

        BlockPos finalPos = targetPos;
        Deed select = new Deed((menu, her) -> {
            IGregTechTileEntity liveGt = requireMachine(her.getServerForPlayer(), finalPos);
            IMetaTileEntity liveMte = liveGt.getMetaTileEntity();
            if (!(liveMte instanceof IConfigurationCircuitSupport liveCcs) || !liveCcs.allowSelectCircuit()) {
                throw new ApiError(ErrorKind.FAILED, "machine no longer supports virtual circuit selection", null);
            }
            int slot = liveCcs.getCircuitSlot();
            ItemStack circuit = num == 0 ? null : GTUtility.getIntegratedCircuit(num);
            liveMte.setInventorySlotContents(slot, circuit);
            liveMte.markDirty();
            liveGt.markDirty();
            menu.detectAndSendChanges();
            return num == 0 ? "cleared programmed circuit" : "set programmed circuit to " + num;
        });
        return openGtStation(call, finalPos, stationLabel, List.of(select), () -> num);
    }

    /**
     * 打开任意 GT 机器/仓室界面前自动避开会在 {@code BaseMetaTileEntity.onRightclick} 中拦截点击的物品。
     */
    private static <V> Pending<V> openGtStation(
        ServerCall call, BlockPos pos, String stationLabel, List<? extends StationTaskRecord.Step> steps, Supplier<V> value) {
        ensureSafeHandForGuiOpen(call.her());
        return Stations.at(call, pos, null, stationLabel, steps, value);
    }

    static void ensureSafeHandForGuiOpen(NumenPlayer her) {
        if (her == null || her.inventory == null || her.inventory.mainInventory == null) {
            return;
        }
        ItemStack[] inv = her.inventory.mainInventory;
        int cur = her.inventory.currentItem;
        if (cur < 0 || cur >= inv.length) {
            return;
        }
        boolean[] unsafe = new boolean[inv.length];
        boolean[] empty = new boolean[inv.length];
        for (int i = 0; i < inv.length; i++) {
            ItemStack st = inv[i];
            if (Stacks.isEmpty(st)) {
                empty[i] = true;
                unsafe[i] = false;
            } else {
                empty[i] = false;
                unsafe[i] = isUnsafeGuiHandItem(st);
            }
        }
        int picked = GregTechMultiblocks.chooseSafeGuiSlot(unsafe, empty, cur);
        if (picked < 0) {
            return;
        }
        if (picked < 9) {
            her.inventory.currentItem = picked;
        } else {
            ItemStack tmp = inv[cur];
            inv[cur] = inv[picked];
            inv[picked] = tmp;
        }
        her.inventory.markDirty();
        if (her.inventoryContainer != null) {
            her.inventoryContainer.detectAndSendChanges();
        }
    }

    private static boolean isUnsafeGuiHandItem(ItemStack stack) {
        if (GTUtility.isStackInList(stack, GregTechAPI.sWrenchList)
            || GTUtility.isStackInList(stack, GregTechAPI.sScrewdriverList)
            || GTUtility.isStackInList(stack, GregTechAPI.sSoftMalletList)
            || GTUtility.isStackInList(stack, GregTechAPI.sHardHammerList)
            || GTUtility.isStackInList(stack, GregTechAPI.sJackhammerList)
            || GTUtility.isStackInList(stack, GregTechAPI.sCrowbarList)
            || GTUtility.isStackInList(stack, GregTechAPI.sWireCutterList)
            || GTUtility.isStackInList(stack, GregTechAPI.sSolderingToolList)) {
            return true;
        }
        if (ItemList.Upgrade_Lock.isStackEqual(stack, false, true)
            || ItemList.Cell_Empty.isStackEqual(stack, false, true)) {
            return true;
        }
        if (stack.getItem() == Items.water_bucket || stack.getItem() == Items.bucket) {
            return true;
        }
        if (stack.getItem() instanceof IFluidContainerItem) {
            return true;
        }
        return GTUtility.getFluidForFilledItem(stack, true) != null;
    }

    private static IGregTechTileEntity requireMachine(WorldServer world, BlockPos pos) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof IGregTechTileEntity gtTe) || !gtTe.canAccessData()) {
            throw new ApiError(ErrorKind.NOT_FOUND, "no accessible GregTech machine at " + fmtPos(pos), null);
        }
        return gtTe;
    }

    private static String fmtPos(BlockPos p) {
        return p.x() + "," + p.y() + "," + p.z();
    }
}
