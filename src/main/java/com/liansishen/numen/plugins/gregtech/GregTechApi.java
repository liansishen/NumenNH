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

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IChatComponent;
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
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.sdk.StackRef;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Deed;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Move;
import com.liansishen.numen.plugins.minecraft.tools.station.Stations;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.IConfigurationCircuitSupport;
import gregtech.api.interfaces.IOreMaterial;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineBronze;
import gregtech.api.metatileentity.implementations.MTEBasicTank;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.objects.GTItemStack;
import gregtech.api.util.GTUtility;
import gregtech.common.blocks.GTBlockOre;
import gregtech.common.covers.Cover;
import gregtech.common.ores.OreInfo;
import gregtech.common.ores.OreManager;

/**
 * GT5-Unofficial Lua API：机器/管道检查、矿石与机器扫描、槽位语义装卸、流体单元灌装/抽液、虚拟电路、自动输出开关与 GT 工具九宫格交互。
 */
public final class GregTechApi {

    private static final int DEFAULT_ORE_RADIUS = 16;
    private static final int MAX_ORE_RADIUS = 32;
    private static final int DEFAULT_MACHINE_RADIUS = 16;
    private static final int MAX_MACHINE_RADIUS = 48;
    private static final int MAX_ORE_SAMPLE_POSITIONS = 5;

    private GregTechApi() {}

    // ---- machine ----

    public record PosArgs(@Doc("The block position of the GregTech machine or pipe.") BlockPos pos) {}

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
        Optional<Integer> efficiencyPercent,
        List<String> maintenanceIssues,
        List<String> connections,
        Map<String, Integer> hatches,
        Map<String, String> covers,
        List<SlotDetail> slots,
        List<FluidDetail> fluids,
        List<String> infoLines) {}

    @Fn("Inspect a GregTech machine, hatch, pipe, or multiblock in full: complete slot layout (including empty slots) with roles, fluids with roles and capacity, EU/steam, EU/t, auto-output flags, covers, connections, circuit, maintenance issues, multiblock hatches, and scanner info lines.")
    @Example("local m = gregtech.machine({x = -210, y = 59, z = 167})\nprint(m.name, m.front_facing, m.output_facing, m.circuit)")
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
        double dist = Math.round(Math.sqrt(her.getDistanceSq(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5)) * 10.0) / 10.0;
        String frontFacing = GregTechDescribers.frontFacing(gtTe, mte);
        Optional<String> outputFacing = Optional.ofNullable(GregTechDescribers.outputFacing(gtTe, mte));
        Optional<Integer> eut = Optional.empty();
        Optional<Boolean> itemAuto = Optional.empty();
        Optional<Boolean> fluidAuto = Optional.empty();
        Optional<Boolean> inputFromOut = Optional.empty();
        Optional<Boolean> disableFilter = Optional.empty();
        Optional<Boolean> muffled = Optional.of(gtTe.isMuffled());
        Optional<Boolean> multiblockFormed = Optional.empty();
        Optional<Integer> efficiency = Optional.empty();
        List<String> issues = List.of();
        List<String> connections = GregTechDescribers.pipeConnections(mte);
        Map<String, Integer> hatches = new LinkedHashMap<>();

        if (mte instanceof MTEBasicMachine bm) {
            if (bm.mEUt != 0) {
                eut = Optional.of(bm.mEUt);
            }
            itemAuto = Optional.of(bm.mItemTransfer);
            fluidAuto = Optional.of(bm.mFluidTransfer);
            inputFromOut = Optional.of(bm.mAllowInputFromOutputSide);
            disableFilter = Optional.of(bm.mDisableFilter);
        }
        if (mte instanceof MTEMultiBlockBase multi) {
            multiblockFormed = Optional.of(multi.mMachine);
            efficiency = Optional.of(multi.mEfficiency / 100);
            if (multi.mEUt != 0) {
                eut = Optional.of(multi.mEUt);
            }
            issues = GregTechDescribers.maintenanceIssues(multi);
            if (multi.mInputBusses != null && !multi.mInputBusses.isEmpty()) {
                hatches.put("input_bus", multi.mInputBusses.size());
            }
            if (multi.mOutputBusses != null && !multi.mOutputBusses.isEmpty()) {
                hatches.put("output_bus", multi.mOutputBusses.size());
            }
            if (multi.mInputHatches != null && !multi.mInputHatches.isEmpty()) {
                hatches.put("input_hatch", multi.mInputHatches.size());
            }
            if (multi.mOutputHatches != null && !multi.mOutputHatches.isEmpty()) {
                hatches.put("output_hatch", multi.mOutputHatches.size());
            }
            if (multi.mEnergyHatches != null && !multi.mEnergyHatches.isEmpty()) {
                hatches.put("energy_hatch", multi.mEnergyHatches.size());
            }
            if (multi.mMaintenanceHatches != null && !multi.mMaintenanceHatches.isEmpty()) {
                hatches.put("maintenance_hatch", multi.mMaintenanceHatches.size());
            }
        }
        boolean needsVenting = mte instanceof MTEBasicMachineBronze bronze && bronze.needsSteamVenting();

        // 覆盖板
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

        // 完整槽位布局（包含空槽；虚拟编程电路 stackSize == 0 亦照常展示）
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

        // 流体槽明细（包含空槽容量与角色）
        List<FluidDetail> fluids = describeFluids(gtTe, mte);

        // 扫描仪信息文本
        List<String> infoLines = new ArrayList<>();
        try {
            List<IChatComponent> rawInfo = new ArrayList<>();
            gtTe.getInfoData(rawInfo);
            for (IChatComponent comp : rawInfo) {
                if (comp != null) {
                    String text = GregTechDescribers.stripFormatting(comp.getUnformattedText());
                    if (!text.isEmpty()) {
                        infoLines.add(text);
                    }
                }
            }
        } catch (RuntimeException ignored) {}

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
            gtTe.getStoredSteam(),
            gtTe.getSteamCapacity(),
            needsVenting,
            itemAuto,
            fluidAuto,
            inputFromOut,
            disableFilter,
            muffled,
            Optional.ofNullable(GregTechDescribers.circuitNumber(mte)),
            multiblockFormed,
            efficiency,
            issues,
            connections,
            hatches,
            covers,
            slots,
            fluids,
            infoLines);
    }

    private static String circuitDisplayName(String role, ItemStack stack) {
        if ("circuit".equals(role) && stack.stackSize == 0) {
            return "Programmed Circuit #" + stack.getItemDamage();
        }
        return GregTechDescribers.gtItemName(stack);
    }

    private static List<FluidDetail> describeFluids(IGregTechTileEntity gtTe, IMetaTileEntity mte) {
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
        if (mte instanceof MTEHatchOutputBus) {
            return "output";
        }
        return "slot";
    }

    // ---- put / take ----

    public record PutArgs(
        @Doc("The GregTech machine position.") BlockPos pos,
        @Doc("The item to put in (supports mod:item:meta, mod:item@meta, or an inventory entry).") StackRef item,
        @Doc("How many items to put in.")
        @Omitted("put all you carry of it")
        @Positional Optional<Integer> count,
        @Doc("Target slot role: input (default), special (mold/lens), or charger (battery).")
        @Omitted("input") Optional<String> role,
        @Doc("Explicit underlying inventory slot index (overrides role).")
        @Omitted("select slots by role") Optional<Integer> slot) {}

    @Fn("Walk up to a GregTech machine, open it, put items into slots matching a role (input, special, charger) or an explicit slot index, and close it.")
    @Example("gregtech.put({x = -210, y = 59, z = 167}, \"gregtech:gt.metaitem.03:5535\", 8)")
    @Example("gregtech.put(machine, \"gregtech:gt.metaitem.01:32301\", 1, {role = \"special\"})")
    public static Pending<Integer> put(ServerCall call, PutArgs args) {
        BlockPos pos = args.pos();
        WorldServer world = call.her().getServerForPlayer();
        IGregTechTileEntity gtTe = requireMachine(world, pos);
        IMetaTileEntity mte = gtTe.getMetaTileEntity();
        int[] targetSlots;
        String label;
        if (args.slot().isPresent()) {
            int s = args.slot().get();
            if (s < 0 || s >= gtTe.getSizeInventory()) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "slot " + s + " is out of range (0-" + (gtTe.getSizeInventory() - 1) + ")", null);
            }
            targetSlots = new int[] { s };
            label = "slot " + s;
        } else {
            String role = args.role().map(s -> s.trim().toLowerCase(Locale.ROOT)).orElse("input");
            targetSlots = slotsForRole(gtTe, mte, role, true);
            if (targetSlots.length == 0) {
                throw new ApiError(ErrorKind.FAILED, "this GregTech machine has no " + role + " slots", null);
            }
            label = role;
        }
        Move move = Move.putSlots(args.item().in(call.her().inventory), args.count().orElse(null), targetSlots, label);
        return Stations.at(call, pos, null, "GregTech machine", List.of(move), () -> move.moved().count());
    }

    public record TakeArgs(
        @Doc("The GregTech machine or hatch position.") BlockPos pos,
        @Doc("Maximum total items to take.")
        @Omitted("take everything matching")
        @Positional Optional<Integer> count,
        @Doc("Source slot role: output (default), input, special, or charger.")
        @Omitted("output") Optional<String> role,
        @Doc("Optional item filter (supports mod:item, mod:item:meta, mod:item@meta).")
        @Omitted("take any item in the selected slots") Optional<StackRef> item,
        @Doc("Explicit underlying inventory slot index (overrides role).")
        @Omitted("select slots by role") Optional<Integer> slot) {}

    public record TakenOutput(String item, String name, int count) {}

    @Fn("Walk up to a GregTech machine or bus, open it, pull items from slots matching a role (output, input, special, charger) or an explicit slot index, and close it.")
    @Example("gregtech.take({x = -210, y = 59, z = 167})")
    @Example("gregtech.take(machine, 1, {role = \"special\"})")
    @Example("gregtech.take(machine, {item = \"gregtech:gt.metaitem.01:2035\"})")
    public static Pending<List<TakenOutput>> take(ServerCall call, TakeArgs args) {
        int limit = args.count().orElse(Integer.MAX_VALUE);
        if (limit < 1) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "count must be at least 1; got " + limit, null);
        }
        BlockPos pos = args.pos();
        WorldServer world = call.her().getServerForPlayer();
        IGregTechTileEntity gtTe = requireMachine(world, pos);
        if (args.slot().isPresent()) {
            int s = args.slot().get();
            if (s < 0 || s >= gtTe.getSizeInventory()) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "slot " + s + " is out of range (0-" + (gtTe.getSizeInventory() - 1) + ")", null);
            }
        }
        String role = args.role().map(s -> s.trim().toLowerCase(Locale.ROOT)).orElse("output");
        Stacks.Which filter = args.item().map(StackRef::toWhich).orElse(null);
        Integer explicitSlot = args.slot().orElse(null);
        return pullFromSlots(call, pos, limit, explicitSlot, role, filter);
    }

    private static int[] slotsForRole(IGregTechTileEntity gtTe, IMetaTileEntity mte, String role, boolean forPut) {
        return switch (role) {
            case "input" -> {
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
                "invalid role \"" + role + "\": expected input, output, special, or charger", null);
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
        @Doc("The GregTech machine or output bus position.") BlockPos pos,
        @Doc("Maximum total items to take.")
        @Omitted("take everything in output slots")
        @Positional Optional<Integer> count) {}

    @Fn("Walk up to a GregTech machine or output bus, open it, pull items from its output slots into your inventory, and close it.")
    @Example("local items = gregtech.take_output({x = -210, y = 59, z = 167})\nfor _, it in ipairs(items) do print(it.name, it.count) end")
    public static Pending<List<TakenOutput>> takeOutput(ServerCall call, TakeOutputArgs args) {
        int limit = args.count().orElse(Integer.MAX_VALUE);
        if (limit < 1) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "count must be at least 1; got " + limit, null);
        }
        BlockPos pos = args.pos();
        requireMachine(call.her().getServerForPlayer(), pos);
        return pullFromSlots(call, pos, limit, null, "output", null);
    }

    private static Pending<List<TakenOutput>> pullFromSlots(
        ServerCall call, BlockPos pos, int limit, Integer explicitSlot, String role, Stacks.Which filter) {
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
        return Stations.at(call, pos, null, "GregTech machine", List.of(pull), takenRef::get);
    }

    private static int[] outputSlotsOf(IGregTechTileEntity gtTe, IMetaTileEntity mte) {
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
        if (mte instanceof MTEHatchOutputBus) {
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
        @Doc("The GregTech machine, fluid hatch, or tank position.") BlockPos pos,
        @Doc("Filled fluid container item in your inventory (e.g. Oxygen Cell, water bucket, Universal Fluid Cell).") StackRef item,
        @Doc("Maximum number of containers to pour in.")
        @Omitted("pour until containers run out or tank is full")
        @Positional Optional<Integer> count,
        @Doc("Optional tank index for multi-tank hatches.")
        @Omitted("pick the matching or first available input tank") Optional<Integer> tank) {}

    public record DrainFluidArgs(
        @Doc("The GregTech machine, fluid hatch, or tank position.") BlockPos pos,
        @Doc("Empty fluid container item in your inventory (e.g. Empty Cell, minecraft:bucket, Universal Fluid Cell).") StackRef item,
        @Doc("Maximum number of containers to fill.")
        @Omitted("drain until containers run out or tank is empty")
        @Positional Optional<Integer> count,
        @Doc("Fluid slot on singleblock machines: output (default) or input.")
        @Omitted("output") Optional<String> slot,
        @Doc("Optional tank index for multi-tank hatches.")
        @Omitted("pick the first non-empty tank") Optional<Integer> tank) {}

    public record FluidTransferResult(
        String fluid,
        int transferredMb,
        int containersUsed,
        Optional<String> returnedItem,
        int tankAmountMb,
        int tankCapacityMb) {}

    @Fn("Walk up to a GregTech machine, fluid hatch, or tank, open it, empty filled fluid containers (e.g. Oxygen Cell, water bucket, Universal Fluid Cell) from your inventory into its input fluid tank, return empty containers to your inventory, and close it.")
    @Example("local r = gregtech.fill_fluid(cr, \"gregtech:gt.metaitem.01:30013\", 1)")
    public static Pending<FluidTransferResult> fillFluid(ServerCall call, FillFluidArgs args) {
        int limit = args.count().orElse(Integer.MAX_VALUE);
        if (limit < 1) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "count must be at least 1; got " + limit, null);
        }
        BlockPos pos = args.pos();
        requireMachine(call.her().getServerForPlayer(), pos);
        Stacks.Which which = args.item().in(call.her().inventory);
        Integer tankIdx = args.tank().orElse(null);
        AtomicReference<FluidTransferResult> resRef = new AtomicReference<>();

        Deed fillDeed = new Deed((menu, her) -> {
            IGregTechTileEntity liveGt = requireMachine(her.getServerForPlayer(), pos);
            IMetaTileEntity mte = liveGt.getMetaTileEntity();
            IFluidTank directTank = null;
            if (mte instanceof MTEBasicMachine bm) {
                directTank = bm.getFluidTank();
                if (directTank == null || directTank.getCapacity() <= 0) {
                    throw new ApiError(ErrorKind.FAILED, "this GregTech machine has no fluid input tank", null);
                }
            } else if (mte instanceof MTEBasicTank bt && (tankIdx == null || tankIdx == 0)) {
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
                    if (mte instanceof MTEBasicMachine bm && !bm.isFluidInputAllowed(available)) {
                        throw new ApiError(ErrorKind.FAILED,
                            "machine does not accept fluid " + McRegistries.fluidId(available.getFluid()), null);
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
                    if (mte instanceof MTEBasicMachine bm && !bm.isFluidInputAllowed(content)) {
                        throw new ApiError(ErrorKind.FAILED,
                            "machine does not accept fluid " + McRegistries.fluidId(content.getFluid()), null);
                    }
                    int accepted = directTank != null
                        ? directTank.fill(content, false)
                        : liveGt.fill(ForgeDirection.UNKNOWN, content, false);
                    // 定容单元仅在剩余空间装得下整格时消费，防止白白损失流体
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
                    if (infos[idx] != null) {
                        finalAmount = infos[idx].fluid != null ? infos[idx].fluid.amount : 0;
                        finalCap = infos[idx].capacity;
                    }
                }
            }
            if (mte != null) {
                mte.markDirty();
            }
            liveGt.markDirty();
            menu.detectAndSendChanges();
            her.inventory.markDirty();
            FluidTransferResult res = new FluidTransferResult(
                movedFluidId, totalMoved, usedContainers, Optional.ofNullable(returnedKey), finalAmount, finalCap);
            resRef.set(res);
            return "filled " + totalMoved + " mB of " + movedFluidId + " using " + usedContainers + " container(s)";
        });
        return Stations.at(call, pos, null, "GregTech machine", List.of(fillDeed), resRef::get);
    }

    @Fn("Walk up to a GregTech machine, fluid hatch, or tank, open it, drain fluid into empty containers (e.g. Empty Cell, bucket, Universal Fluid Cell) from your inventory, and close it.")
    @Example("local r = gregtech.drain_fluid(cr, \"IC2:itemCellEmpty\", 1)")
    @Example("gregtech.drain_fluid(cr, \"minecraft:bucket\", 1, {slot = \"input\"})")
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
        requireMachine(call.her().getServerForPlayer(), pos);
        Stacks.Which which = args.item().in(call.her().inventory);
        Integer tankIdx = args.tank().orElse(null);
        AtomicReference<FluidTransferResult> resRef = new AtomicReference<>();

        Deed drainDeed = new Deed((menu, her) -> {
            IGregTechTileEntity liveGt = requireMachine(her.getServerForPlayer(), pos);
            IMetaTileEntity mte = liveGt.getMetaTileEntity();
            IFluidTank directTank = null;
            if (mte instanceof MTEBasicMachine bm) {
                directTank = "input".equals(slotMode) ? bm.getFluidTank() : bm.getFluidOutputTank();
                if (directTank == null || directTank.getCapacity() <= 0) {
                    throw new ApiError(ErrorKind.FAILED, "this GregTech machine has no fluid " + slotMode + " tank", null);
                }
            } else if (mte instanceof MTEBasicTank bt && (tankIdx == null || tankIdx == 0)) {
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
            if (mte != null) {
                mte.markDirty();
            }
            liveGt.markDirty();
            menu.detectAndSendChanges();
            her.inventory.markDirty();
            FluidTransferResult res = new FluidTransferResult(
                movedFluidId, totalMoved, usedContainers, Optional.ofNullable(returnedKey), finalAmount, finalCap);
            resRef.set(res);
            return "drained " + totalMoved + " mB of " + movedFluidId + " into " + usedContainers + " container(s)";
        });
        return Stations.at(call, pos, null, "GregTech machine", List.of(drainDeed), resRef::get);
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
        @Doc("The GregTech machine or pipe position.") BlockPos pos,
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
    @Example("gregtech.use_tool(macerator, \"wrench\", {side = \"east\"})")
    @Example("gregtech.use_tool(macerator, \"screwdriver\")")
    @Example("gregtech.use_tool(cable, \"wire_cutter\", {side = \"west\"})")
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
    @Example("gregtech.set_auto_output(macerator, {item = true})")
    @Example("gregtech.set_auto_output(cr, {item = true, fluid = true})")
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
        return Stations.at(call, pos, null, "GregTech machine", List.of(toggle), stateRef::get);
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
        @Doc("Optional case-insensitive machine name filter, e.g. macerator or furnace.")
        @Omitted("return all GregTech machines")
        @Positional Optional<String> name,
        @Doc("Spherical search radius in blocks (1-" + MAX_MACHINE_RADIUS + ").")
        @Omitted("search " + DEFAULT_MACHINE_RADIUS + " blocks around you")
        Optional<Integer> radius) {}

    public record MachineBrief(
        String name,
        int metaId,
        BlockPos pos,
        double distance,
        Optional<String> tier,
        boolean active,
        boolean allowedToWork,
        Optional<String> problem) {}

    @Fn("Find nearby GregTech machines in loaded chunks, sorted nearest first, with status and problem flags.")
    @Example("for _, m in ipairs(gregtech.scan_machines()) do print(m.name, m.pos.x, m.pos.y, m.pos.z, m.problem) end")
    @Example("gregtech.scan_machines(\"macerator\", {radius = 24})")
    @SuppressWarnings("unchecked")
    public static List<MachineBrief> scanMachines(ServerCall call, ScanMachinesArgs args) {
        NumenPlayer her = call.her();
        WorldServer world = her.getServerForPlayer();
        int radius = Math.clamp(args.radius().orElse(DEFAULT_MACHINE_RADIUS), 1, MAX_MACHINE_RADIUS);
        String filter = args.name().map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).orElse(null);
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
                    String machineName = GregTechDescribers.stripFormatting(mte != null ? mte.getLocalName() : gtTe.getInventoryName());
                    if (filter != null && !machineName.toLowerCase(Locale.ROOT).contains(filter)) {
                        continue;
                    }
                    String problem = machineProblem(gtTe, mte);
                    out.add(new MachineBrief(
                        machineName,
                        gtTe.getMetaTileID(),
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
        @Doc("The GregTech machine position.") BlockPos pos,
        @Doc("Programmed circuit number: 1-24 to select, or 0 to clear.") int number) {}

    @Fn("Walk up to a GregTech machine that supports virtual programmed circuits, open it, set its circuit (1-24, or 0 to clear), and close it.")
    @Example("gregtech.set_circuit({x = -210, y = 59, z = 167}, 1)")
    public static Pending<Integer> setCircuit(ServerCall call, SetCircuitArgs args) {
        int num = args.number();
        if (num < 0 || num > 24) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "circuit number must be between 0 and 24; got " + num, null);
        }
        BlockPos pos = args.pos();
        IGregTechTileEntity gtTe = requireMachine(call.her().getServerForPlayer(), pos);
        IMetaTileEntity mte = gtTe.getMetaTileEntity();
        if (!(mte instanceof IConfigurationCircuitSupport ccs) || !ccs.allowSelectCircuit()) {
            throw new ApiError(ErrorKind.FAILED, "this GregTech machine does not support virtual programmed circuit selection", null);
        }
        Deed select = new Deed((menu, her) -> {
            IGregTechTileEntity liveGt = requireMachine(her.getServerForPlayer(), pos);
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
        return Stations.at(call, pos, null, "GregTech machine", List.of(select), () -> num);
    }

    private static IGregTechTileEntity requireMachine(WorldServer world, BlockPos pos) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof IGregTechTileEntity gtTe) || !gtTe.canAccessData()) {
            throw new ApiError(ErrorKind.NOT_FOUND, "no accessible GregTech machine at " + pos.x() + "," + pos.y() + "," + pos.z(), null);
        }
        return gtTe;
    }
}
