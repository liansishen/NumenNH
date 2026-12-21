package com.liansishen.numen.plugins.gregtech;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.plugins.gregtech.GregTechApi.FluidDetail;
import com.liansishen.numen.plugins.gregtech.GregTechApi.SlotDetail;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.HeatingCoilLevel;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaPipeEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchDynamo;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchMaintenance;
import gregtech.api.metatileentity.implementations.MTEHatchMuffler;
import gregtech.api.metatileentity.implementations.MTEHatchMultiInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gregtech.common.tileentities.machines.multi.MTEAbstractMultiFurnace;
import gregtech.common.tileentities.machines.multi.MTEBrickedBlastFurnace;
import gregtech.common.tileentities.machines.multi.MTEElectricBlastFurnace;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSteamBusInput;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSteamBusOutput;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTEHatchCustomFluidBase;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

/**
 * GT5-Unofficial 多方块拓扑感知、仓室归属反查、多电路输入总线路由及纯参数校验工具。
 *
 * <p>顶部纯校验与总线选择逻辑不触碰 Minecraft / GT5u 运行时类，供纯 JUnit 单测直接调用。
 */
final class GregTechMultiblocks {

    private static final int OWNER_SCAN_RADIUS = 24;
    private static final int MAX_BUS_ITEM_SAMPLES = 8;

    private static final Field EBF_HEATING_CAPACITY_FIELD;

    static {
        Field f = null;
        try {
            f = MTEElectricBlastFurnace.class.getDeclaredField("mHeatingCapacity");
            f.setAccessible(true);
        } catch (Throwable ignored) {}
        EBF_HEATING_CAPACITY_FIELD = f;
    }

    private GregTechMultiblocks() {}

    // ---- 公共返回结构 ----

    public record HatchItemSummary(
        @Doc("Inventory slot index on the hatch.") int slot,
        @Doc("Item id@meta.") String item,
        @Doc("Localized item name.") String name,
        @Doc("Stack count.") int count) {}

    public record HatchInfo(
        @Doc("1-based index among hatches with the same role on this multiblock.") int index,
        @Doc("Hatch role: input_bus, output_bus, input_hatch, output_hatch, dual_input, energy_hatch, exotic_energy, dynamo_hatch, exotic_dynamo, maintenance_hatch, or muffler_hatch.") String role,
        @Doc("Optional subtype, e.g. steam, multi, or me.") Optional<String> subtype,
        @Doc("Localized hatch display name.") String name,
        @Doc("GregTech MetaTileEntity numeric ID.") int metaId,
        @Doc("World block position of the hatch.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("Voltage tier name if tiered.") Optional<String> tier,
        @Doc("Front facing direction of the hatch.") String facing,
        @Doc("True if this is an AE2 ME hatch that should not be filled/emptied manually.") boolean isMeHatch,
        @Doc("Effective programmed circuit number on this input bus (virtual or physical).") Optional<Integer> circuit,
        @Doc("Locked output item id@meta if configured on an output bus.") Optional<String> lockedItem,
        @Doc("Locked fluid id if configured on an output or custom fluid hatch.") Optional<String> lockedFluid,
        @Doc("True if input filtering is disabled on this input bus or input hatch.") Optional<Boolean> disableFilter,
        @Doc("True if a muffler hatch's exhaust face is obstructed.") Optional<Boolean> mufflerObstructed,
        @Doc("Number of occupied item slots.") int occupiedSlots,
        @Doc("Total non-circuit item slots.") int totalSlots,
        @Doc("Summary of occupied item slots.") List<HatchItemSummary> items,
        @Doc("Fluid tanks on this hatch.") List<FluidDetail> fluids,
        @Doc("Stored EU on an energy/dynamo hatch.") long euStored,
        @Doc("EU capacity on an energy/dynamo hatch.") long euCapacity) {}

    public record MultiblockStatus(
        @Doc("Localized multiblock controller name.") String name,
        @Doc("GregTech MetaTileEntity numeric ID.") int metaId,
        @Doc("Controller block position.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("Where inputs/outputs live: hatches (interact via hatches or auto-routed controller calls) or controller (direct slots on controller, e.g. Bricked Blast Furnace).") String ioMode,
        @Doc("True when the multiblock structure is validly formed.") boolean formed,
        @Doc("True when actively running a recipe.") boolean active,
        @Doc("True when allowed to work (soft mallet enabled).") boolean allowedToWork,
        @Doc("Current progress ticks.") int progress,
        @Doc("Total recipe duration ticks.") int maxProgress,
        @Doc("Current recipe EU/t.") Optional<Integer> eut,
        @Doc("Efficiency percentage (0-100).") Optional<Integer> efficiencyPercent,
        @Doc("Max input voltage from attached energy hatches.") Optional<Long> maxInputVoltage,
        @Doc("Max input amperage from attached energy hatches.") Optional<Long> maxInputAmps,
        @Doc("Max input EU/t from attached energy hatches.") Optional<Long> maxInputEu,
        @Doc("Voltage tier derived from energy hatches.") Optional<String> voltageTier,
        @Doc("Total EU stored across attached energy hatches.") long energyStored,
        @Doc("Total EU capacity across attached energy hatches.") long energyCapacity,
        @Doc("Total steam stored across steam input hatches (for GT++ steam multis).") long steamStored,
        @Doc("Total steam capacity across steam input hatches (for GT++ steam multis).") long steamCapacity,
        @Doc("Heating coil level name (e.g. Cupronickel) for coil-based furnaces.") Optional<String> coilLevel,
        @Doc("Effective heating capacity in Kelvin for coil-based furnaces.") Optional<Long> heatingCapacity,
        @Doc("True when input bus separation is enabled.") Optional<Boolean> inputSeparation,
        @Doc("True when batch mode is enabled.") Optional<Boolean> batchMode,
        @Doc("Voiding mode name (e.g. VOID_NONE).") Optional<String> voidingMode,
        @Doc("True when locked to a single recipe.") Optional<Boolean> lockedToSingleRecipe,
        @Doc("True if any muffler hatch exhaust face is obstructed.") Optional<Boolean> mufflerObstructed,
        @Doc("Pending maintenance issues on the controller.") List<String> maintenanceIssues,
        @Doc("All attached hatches with coordinates, circuits, locks, and live contents.") List<HatchInfo> hatches,
        @Doc("Direct controller inventory slots (populated for controller I/O multiblocks like Bricked Blast Furnace).") List<SlotDetail> controllerSlots,
        @Doc("Scanner info lines from the controller.") List<String> infoLines) {}

    // ---- 内部结构 ----

    record BusCandidate(
        int index,
        BlockPos pos,
        Integer circuit,
        boolean meHatch,
        boolean hasSpace,
        boolean hasMatchingItem,
        boolean filterDisabled) {}

    record ResolvedHatch<T>(int index, BlockPos pos, T hatch, IGregTechTileEntity gtTe) {}

    record OwnerMultiblock(BlockPos pos, String name, MTEMultiBlockBase controller) {}

    record RawHatch(String role, String subtype, IGregTechTileEntity gtTe, IMetaTileEntity mte) {}

    // ---- 纯校验与路由算法（零 MC / GT 运行时依赖） ----

    static String parseScanKind(Optional<String> raw) {
        if (raw.isEmpty() || raw.get().trim().isEmpty()) {
            return "all";
        }
        String norm = raw.get().trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "all", "multiblock", "singleblock", "hatch", "pipe" -> norm;
            default -> throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid kind \"" + raw.get() + "\": expected all, multiblock, singleblock, hatch, or pipe",
                null);
        };
    }

    static int normalizeBusIndex(Optional<Integer> raw, int total, String label) {
        int val = raw.orElseThrow(() -> new ApiError(ErrorKind.BAD_ARGUMENT, label + " index is required", null));
        if (val < 1 || val > total) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                label + " index " + val + " is out of range (1-" + total + ")",
                null);
        }
        return val;
    }

    static Integer normalizeCircuitFilter(Optional<Integer> raw) {
        if (raw.isEmpty()) {
            return null;
        }
        int num = raw.get();
        if (num < 0 || num > 24) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "circuit must be between 0 and 24 (0 = no circuit); got " + num,
                null);
        }
        return num;
    }

    static String parseDuctTapeMode(Optional<String> raw) {
        if (raw.isEmpty() || raw.get().trim().isEmpty()) {
            return "auto";
        }
        String norm = raw.get().trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "auto", "always", "never" -> norm;
            default -> throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid duct_tape \"" + raw.get() + "\": expected auto, always, or never",
                null);
        };
    }

    /**
     * 选择一个不会在 {@code BaseMetaTileEntity.onRightclick} 中误触发工具/流体/锁升级逻辑的安全槽位。
     *
     * @return {@code -1} 表示当前主手已安全或背包无安全槽位无需操作；{@code 0..8} 表示直接切换快捷栏下标；
     *         {@code 9..35} 表示需与当前快捷栏槽位对调的主背包下标
     */
    static int chooseSafeGuiSlot(boolean[] unsafeSlots, boolean[] emptySlots, int currentHotbar) {
        if (unsafeSlots == null || emptySlots == null || unsafeSlots.length == 0
            || currentHotbar < 0 || currentHotbar >= unsafeSlots.length) {
            return -1;
        }
        if (!unsafeSlots[currentHotbar]) {
            return -1;
        }
        int len = Math.min(unsafeSlots.length, emptySlots.length);
        int hotbarLimit = Math.min(9, len);
        for (int i = 0; i < hotbarLimit; i++) {
            if (emptySlots[i]) {
                return i;
            }
        }
        for (int i = 0; i < hotbarLimit; i++) {
            if (!unsafeSlots[i]) {
                return i;
            }
        }
        for (int i = 9; i < len; i++) {
            if (emptySlots[i]) {
                return i;
            }
        }
        for (int i = 9; i < len; i++) {
            if (!unsafeSlots[i]) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 在多方块输入总线候选中按显式 {@code bus} 序号或 {@code circuit} 虚拟电路精准路由。
     * 多总线存在不同电路且未指定筛选条件时，直接拒绝猜测并列出全部总线供模型选择。
     */
    static BusCandidate selectInputBusCandidate(
        List<BusCandidate> buses,
        Integer explicitBus,
        Integer circuitFilter,
        boolean inputSeparation) {
        if (buses == null || buses.isEmpty()) {
            throw new ApiError(ErrorKind.FAILED, "this multiblock has no input buses attached", null);
        }
        if (explicitBus != null) {
            if (explicitBus < 1 || explicitBus > buses.size()) {
                throw new ApiError(
                    ErrorKind.BAD_ARGUMENT,
                    "bus " + explicitBus + " is out of range (1-" + buses.size() + "); available: " + describeBuses(buses),
                    null);
            }
            BusCandidate picked = buses.get(explicitBus - 1);
            if (picked.meHatch()) {
                throw new ApiError(
                    ErrorKind.FAILED,
                    "input bus #" + picked.index() + " at " + fmtPos(picked.pos()) + " is an ME hatch and cannot be filled manually",
                    null);
            }
            return picked;
        }

        List<BusCandidate> manual = buses.stream().filter(b -> !b.meHatch()).toList();
        if (manual.isEmpty()) {
            throw new ApiError(
                ErrorKind.FAILED,
                "all input buses on this multiblock are ME hatches and cannot be filled manually",
                null);
        }

        if (circuitFilter != null) {
            List<BusCandidate> matching = manual.stream()
                .filter(b -> circuitFilter == 0 ? b.circuit() == null : circuitFilter.equals(b.circuit()))
                .toList();
            if (matching.isEmpty()) {
                throw new ApiError(
                    ErrorKind.NOT_FOUND,
                    "no manual input bus matches circuit #" + circuitFilter
                        + "; available: " + describeBuses(buses)
                        + " (use gregtech.set_circuit(pos, " + circuitFilter + ", {bus = N}) or pass an explicit bus position)",
                    null);
            }
            return pickBestSpaceCandidate(matching);
        }

        if (manual.size() == 1) {
            return manual.get(0);
        }

        Set<Integer> distinctCircuits = new TreeSet<>();
        for (BusCandidate b : manual) {
            distinctCircuits.add(b.circuit() == null ? 0 : b.circuit());
        }
        if (distinctCircuits.size() > 1) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "this multiblock has multiple input buses with different circuits"
                    + (inputSeparation ? " (input separation enabled)" : "")
                    + "; specify {circuit = N}, {bus = idx}, or an explicit bus position. Available: "
                    + describeBuses(buses),
                null);
        }
        return pickBestSpaceCandidate(manual);
    }

    private static BusCandidate pickBestSpaceCandidate(List<BusCandidate> candidates) {
        return candidates.stream()
            .filter(c -> c.hasSpace() && c.hasMatchingItem())
            .findFirst()
            .or(() -> candidates.stream().filter(BusCandidate::hasSpace).findFirst())
            .orElse(candidates.get(0));
    }

    static String describeBuses(List<BusCandidate> buses) {
        return buses.stream()
            .map(b -> "bus #" + b.index() + " at " + fmtPos(b.pos())
                + (b.meHatch() ? " [ME]" : "")
                + " circuit=" + (b.circuit() == null ? "none" : "#" + b.circuit()))
            .collect(Collectors.joining(", "));
    }

    private static String fmtPos(BlockPos p) {
        return p.x() + "," + p.y() + "," + p.z();
    }

    // ---- GT5u 类型识别 ----

    static boolean isMultiblockController(IMetaTileEntity mte) {
        return mte instanceof MTEMultiBlockBase || mte instanceof MTEBrickedBlastFurnace;
    }

    static String ioMode(IMetaTileEntity mte) {
        if (mte instanceof MTEBrickedBlastFurnace) {
            return "controller";
        }
        if (mte instanceof MTEMultiBlockBase) {
            return "hatches";
        }
        return null;
    }

    static String machineKind(IMetaTileEntity mte) {
        if (isMultiblockController(mte)) {
            return "multiblock";
        }
        if (mte instanceof MTEHatch || mte instanceof IDualInputHatch) {
            return "hatch";
        }
        if (mte instanceof MetaPipeEntity) {
            return "pipe";
        }
        return "singleblock";
    }

    static boolean isMeHatch(IMetaTileEntity mte) {
        if (mte == null) {
            return false;
        }
        String n = mte.getClass().getSimpleName();
        return n.contains("ME") && (n.contains("Hatch") || n.contains("Bus"));
    }

    static Integer effectiveCircuit(IMetaTileEntity mte) {
        Integer virt = GregTechDescribers.circuitNumber(mte);
        if (virt != null) {
            return virt;
        }
        if (mte instanceof MTEHatchInputBus bus) {
            try {
                List<Integer> physical = bus.getPhysicalCircuitNumbers();
                if (physical != null && !physical.isEmpty() && physical.get(0) != null) {
                    return physical.get(0);
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    static boolean isMufflerObstructed(IGregTechTileEntity gtTe, IMetaTileEntity mte) {
        if (!(mte instanceof MTEHatchMuffler) || gtTe == null) {
            return false;
        }
        ForgeDirection face = gtTe.getFrontFacing();
        return face != null && !gtTe.getAirAtSide(face);
    }

    static String lockedItemOf(IMetaTileEntity mte) {
        if (mte instanceof MTEHatchOutputBus ob && ob.isLocked()) {
            ItemStack locked = ob.getLockedItem();
            if (!Stacks.isEmpty(locked)) {
                return McRegistries.itemKeyAlwaysMeta(locked);
            }
        }
        return null;
    }

    static String lockedFluidOf(IMetaTileEntity mte) {
        if (mte instanceof MTEHatchOutput oh && oh.isFluidLocked()) {
            Fluid f = oh.getLockedFluid();
            if (f != null) {
                return McRegistries.fluidId(f);
            }
        }
        if (mte instanceof MTEHatchCustomFluidBase cf && cf.mLockedFluid != null) {
            return McRegistries.fluidId(cf.mLockedFluid);
        }
        return null;
    }

    // ---- 仓室采集与归属反查 ----

    static List<RawHatch> collectRawHatches(MTEMultiBlockBase multi) {
        List<RawHatch> out = new ArrayList<>();
        Set<BlockPos> seen = new LinkedHashSet<>();

        // GT++ 蒸汽多方块专属列表优先，以准确标记 subtype = steam
        if (multi instanceof MTESteamMultiBlockBase<?> steam) {
            addHatches(out, seen, steam.mSteamInputs, "input_bus", "steam");
            addHatches(out, seen, steam.mSteamOutputs, "output_bus", "steam");
            addHatches(out, seen, steam.mSteamInputFluids, "input_hatch", "steam");
        }

        addHatches(out, seen, multi.mInputBusses, "input_bus", null);
        addHatches(out, seen, multi.mOutputBusses, "output_bus", null);
        addHatches(out, seen, multi.mInputHatches, "input_hatch", null);
        addHatches(out, seen, multi.mOutputHatches, "output_hatch", null);
        if (multi.mDualInputHatches != null) {
            for (IDualInputHatch dual : multi.mDualInputHatches) {
                if (dual instanceof IMetaTileEntity mte) {
                    addOneHatch(out, seen, mte, "dual_input", null);
                }
            }
        }
        addHatches(out, seen, multi.mEnergyHatches, "energy_hatch", null);
        try {
            addHatches(out, seen, multi.getExoticEnergyHatches(), "exotic_energy", null);
        } catch (Throwable ignored) {}
        addHatches(out, seen, multi.mDynamoHatches, "dynamo_hatch", null);
        try {
            addHatches(out, seen, multi.getExoticDynamoHatches(), "exotic_dynamo", null);
        } catch (Throwable ignored) {}
        addHatches(out, seen, multi.mMaintenanceHatches, "maintenance_hatch", null);
        addHatches(out, seen, multi.mMufflerHatches, "muffler_hatch", null);
        return out;
    }

    private static void addHatches(
        List<RawHatch> out, Set<BlockPos> seen, Collection<? extends MTEHatch> list, String role, String forcedSubtype) {
        if (list == null) {
            return;
        }
        for (MTEHatch h : list) {
            addOneHatch(out, seen, h, role, forcedSubtype);
        }
    }

    private static void addOneHatch(
        List<RawHatch> out, Set<BlockPos> seen, IMetaTileEntity mte, String role, String forcedSubtype) {
        if (mte == null) {
            return;
        }
        IGregTechTileEntity gt = mte.getBaseMetaTileEntity();
        if (gt == null || gt.isDead() || !gt.canAccessData()) {
            return;
        }
        BlockPos pos = new BlockPos(gt.getXCoord(), gt.getYCoord(), gt.getZCoord());
        if (!seen.add(pos)) {
            return;
        }
        String subtype = forcedSubtype;
        if (subtype == null) {
            if (isMeHatch(mte)) {
                subtype = "me";
            } else if (mte instanceof MTEHatchMultiInput) {
                subtype = "multi";
            }
        }
        out.add(new RawHatch(role, subtype, gt, mte));
    }

    static List<ResolvedHatch<IMetaTileEntity>> inputBuses(MTEMultiBlockBase multi) {
        return filterByRole(multi, "input_bus");
    }

    static List<ResolvedHatch<IMetaTileEntity>> outputBuses(MTEMultiBlockBase multi) {
        return filterByRole(multi, "output_bus");
    }

    static List<ResolvedHatch<IMetaTileEntity>> inputHatches(MTEMultiBlockBase multi) {
        return filterByRole(multi, "input_hatch");
    }

    static List<ResolvedHatch<IMetaTileEntity>> outputHatches(MTEMultiBlockBase multi) {
        return filterByRole(multi, "output_hatch");
    }

    static List<ResolvedHatch<IMetaTileEntity>> filterByRole(MTEMultiBlockBase multi, String role) {
        List<ResolvedHatch<IMetaTileEntity>> list = new ArrayList<>();
        int idx = 1;
        for (RawHatch rh : collectRawHatches(multi)) {
            if (!role.equals(rh.role())) {
                continue;
            }
            BlockPos p = new BlockPos(rh.gtTe().getXCoord(), rh.gtTe().getYCoord(), rh.gtTe().getZCoord());
            list.add(new ResolvedHatch<>(idx++, p, rh.mte(), rh.gtTe()));
        }
        return list;
    }

    static OwnerMultiblock findOwnerMultiblock(WorldServer world, BlockPos hatchPos) {
        if (world == null || hatchPos == null) {
            return null;
        }
        int minCx = (hatchPos.x() - OWNER_SCAN_RADIUS) >> 4;
        int maxCx = (hatchPos.x() + OWNER_SCAN_RADIUS) >> 4;
        int minCz = (hatchPos.z() - OWNER_SCAN_RADIUS) >> 4;
        int maxCz = (hatchPos.z() + OWNER_SCAN_RADIUS) >> 4;
        double rSq = OWNER_SCAN_RADIUS * (double) OWNER_SCAN_RADIUS;

        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (!world.getChunkProvider().chunkExists(cx, cz)) {
                    continue;
                }
                Chunk chunk = world.getChunkFromChunkCoords(cx, cz);
                if (chunk == null || chunk.chunkTileEntityMap == null) {
                    continue;
                }
                for (Object obj : chunk.chunkTileEntityMap.values()) {
                    if (!(obj instanceof IGregTechTileEntity gt) || !gt.canAccessData()) {
                        continue;
                    }
                    double dx = gt.getXCoord() - hatchPos.x();
                    double dy = gt.getYCoord() - hatchPos.y();
                    double dz = gt.getZCoord() - hatchPos.z();
                    if (dx * dx + dy * dy + dz * dz > rSq) {
                        continue;
                    }
                    IMetaTileEntity mte = gt.getMetaTileEntity();
                    if (!(mte instanceof MTEMultiBlockBase multi) || !multi.mMachine) {
                        continue;
                    }
                    for (RawHatch rh : collectRawHatches(multi)) {
                        if (rh.gtTe().getXCoord() == hatchPos.x()
                            && rh.gtTe().getYCoord() == hatchPos.y()
                            && rh.gtTe().getZCoord() == hatchPos.z()) {
                            String name = GregTechDescribers.stripFormatting(multi.getLocalName());
                            return new OwnerMultiblock(
                                new BlockPos(gt.getXCoord(), gt.getYCoord(), gt.getZCoord()),
                                name,
                                multi);
                        }
                    }
                }
            }
        }
        return null;
    }

    static ResolvedHatch<MTEHatchMaintenance> findMaintenanceHatch(WorldServer world, BlockPos pos) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof IGregTechTileEntity gtTe) || !gtTe.canAccessData()) {
            throw new ApiError(ErrorKind.NOT_FOUND, "no accessible GregTech block at " + fmtPos(pos), null);
        }
        IMetaTileEntity mte = gtTe.getMetaTileEntity();
        if (mte instanceof MTEHatchMaintenance maint) {
            return new ResolvedHatch<>(1, pos.immutable(), maint, gtTe);
        }
        if (mte instanceof MTEMultiBlockBase multi) {
            if (!multi.mMachine) {
                throw new ApiError(ErrorKind.FAILED, "multiblock at " + fmtPos(pos) + " is not formed yet", null);
            }
            if (multi.mMaintenanceHatches == null || multi.mMaintenanceHatches.isEmpty()) {
                throw new ApiError(ErrorKind.NOT_FOUND, "this multiblock has no maintenance hatch attached", null);
            }
            int idx = 1;
            for (MTEHatchMaintenance maint : multi.mMaintenanceHatches) {
                if (maint == null) {
                    continue;
                }
                IGregTechTileEntity hgt = maint.getBaseMetaTileEntity();
                if (hgt != null && !hgt.isDead() && hgt.canAccessData()) {
                    return new ResolvedHatch<>(idx, new BlockPos(hgt.getXCoord(), hgt.getYCoord(), hgt.getZCoord()), maint, hgt);
                }
                idx++;
            }
            throw new ApiError(ErrorKind.NOT_FOUND, "maintenance hatch is no longer accessible", null);
        }
        throw new ApiError(ErrorKind.BAD_ARGUMENT,
            "block at " + fmtPos(pos) + " is neither a multiblock controller nor a maintenance hatch", null);
    }

    // ---- 完整快照 ----

    static MultiblockStatus snapshotMultiblock(WorldServer world, NumenPlayer her, BlockPos pos) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof IGregTechTileEntity gtTe) || !gtTe.canAccessData()) {
            throw new ApiError(ErrorKind.NOT_FOUND, "no accessible GregTech multiblock or hatch at " + fmtPos(pos), null);
        }
        IMetaTileEntity mte = gtTe.getMetaTileEntity();
        BlockPos ctrlPos = pos.immutable();
        IGregTechTileEntity ctrlGt = gtTe;
        IMetaTileEntity ctrlMte = mte;

        if (!isMultiblockController(mte)) {
            OwnerMultiblock owner = findOwnerMultiblock(world, pos);
            if (owner == null) {
                throw new ApiError(
                    ErrorKind.NOT_FOUND,
                    "block at " + fmtPos(pos) + " is not a multiblock controller and does not belong to any formed multiblock within "
                        + OWNER_SCAN_RADIUS + " blocks",
                    null);
            }
            ctrlPos = owner.pos();
            TileEntity ote = world.getTileEntity(ctrlPos.x(), ctrlPos.y(), ctrlPos.z());
            if (!(ote instanceof IGregTechTileEntity ogt) || !ogt.canAccessData()) {
                throw new ApiError(ErrorKind.NOT_FOUND, "owner multiblock controller disappeared at " + fmtPos(ctrlPos), null);
            }
            ctrlGt = ogt;
            ctrlMte = ogt.getMetaTileEntity();
        }

        double dist = distanceTo(her, ctrlPos);
        String name = GregTechDescribers.stripFormatting(ctrlMte != null ? ctrlMte.getLocalName() : ctrlGt.getInventoryName());
        List<String> infoLines = readInfoLines(ctrlGt);

        if (ctrlMte instanceof MTEBrickedBlastFurnace bbf) {
            List<SlotDetail> directSlots = GregTechApi.describeAllSlots(ctrlGt, ctrlMte);
            return new MultiblockStatus(
                name,
                ctrlGt.getMetaTileID(),
                ctrlPos,
                dist,
                "controller",
                bbf.mMachine,
                ctrlGt.isActive(),
                ctrlGt.isAllowedToWork(),
                ctrlGt.getProgress(),
                ctrlGt.getMaxProgress(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0L,
                0L,
                0L,
                0L,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                List.of(),
                List.of(),
                directSlots,
                infoLines);
        }

        MTEMultiBlockBase multi = (MTEMultiBlockBase) ctrlMte;
        List<RawHatch> rawHatches = collectRawHatches(multi);
        Map<String, Integer> roleSeq = new LinkedHashMap<>();
        List<HatchInfo> hatches = new ArrayList<>(rawHatches.size());
        long energyStored = 0L;
        long energyCapacity = 0L;
        boolean hasMuffler = false;
        boolean anyMufflerBlocked = false;

        for (RawHatch rh : rawHatches) {
            int idx = roleSeq.merge(rh.role(), 1, Integer::sum);
            HatchInfo info = describeHatch(her, idx, rh);
            hatches.add(info);
            if ("energy_hatch".equals(rh.role()) || "exotic_energy".equals(rh.role())) {
                energyStored += info.euStored();
                energyCapacity += info.euCapacity();
            }
            if ("muffler_hatch".equals(rh.role())) {
                hasMuffler = true;
                if (Boolean.TRUE.equals(info.mufflerObstructed())) {
                    anyMufflerBlocked = true;
                }
            }
        }

        Optional<Long> maxInV = Optional.empty();
        Optional<Long> maxInA = Optional.empty();
        Optional<Long> maxInEu = Optional.empty();
        Optional<String> vTier = Optional.empty();
        try {
            long v = multi.getMaxInputVoltage();
            long a = multi.getMaxInputAmps();
            long eu = multi.getMaxInputEu();
            int t = (int) multi.getInputVoltageTier();
            if (v > 0L) {
                maxInV = Optional.of(v);
            }
            if (a > 0L) {
                maxInA = Optional.of(a);
            }
            if (eu > 0L) {
                maxInEu = Optional.of(eu);
            }
            if (t >= 0 && t < GTValues.VN.length && (v > 0L || eu > 0L)) {
                vTier = Optional.of(GTValues.VN[t]);
            }
        } catch (Throwable ignored) {}

        long steamStored = 0L;
        long steamCap = 0L;
        if (multi instanceof MTESteamMultiBlockBase<?> steam) {
            try {
                steamStored = steam.getTotalSteamStored();
                steamCap = steam.getTotalSteamCapacity();
            } catch (Throwable ignored) {}
        }

        Optional<String> coilName = Optional.empty();
        Optional<Long> heatCap = Optional.empty();
        if (multi instanceof MTEAbstractMultiFurnace<?> furnace) {
            try {
                HeatingCoilLevel coil = furnace.getCoilLevel();
                if (coil != null && coil != HeatingCoilLevel.None) {
                    coilName = Optional.of(coil.getName());
                    heatCap = Optional.of(coil.getHeat());
                }
            } catch (Throwable ignored) {}
        }
        if (multi instanceof MTEElectricBlastFurnace ebf && EBF_HEATING_CAPACITY_FIELD != null) {
            try {
                int cap = EBF_HEATING_CAPACITY_FIELD.getInt(ebf);
                if (cap > 0) {
                    heatCap = Optional.of((long) cap);
                }
            } catch (Throwable ignored) {}
        }

        Optional<Boolean> sep = Optional.empty();
        Optional<Boolean> batch = Optional.empty();
        Optional<String> voidMode = Optional.empty();
        try {
            if (multi.supportsInputSeparation()) {
                sep = Optional.of(multi.isInputSeparationEnabled());
            }
            if (multi.supportsBatchMode()) {
                batch = Optional.of(multi.isBatchModeEnabled());
            }
            if (multi.supportsVoidProtection() && multi.getVoidingMode() != null) {
                voidMode = Optional.of(multi.getVoidingMode().name());
            }
        } catch (Throwable ignored) {}

        return new MultiblockStatus(
            name,
            ctrlGt.getMetaTileID(),
            ctrlPos,
            dist,
            "hatches",
            multi.mMachine,
            ctrlGt.isActive(),
            ctrlGt.isAllowedToWork(),
            ctrlGt.getProgress(),
            ctrlGt.getMaxProgress(),
            multi.mEUt != 0 ? Optional.of(multi.mEUt) : Optional.empty(),
            Optional.of(multi.mEfficiency / 100),
            maxInV,
            maxInA,
            maxInEu,
            vTier,
            energyStored,
            energyCapacity,
            steamStored,
            steamCap,
            coilName,
            heatCap,
            sep,
            batch,
            voidMode,
            Optional.of(multi.mLockedToSingleRecipe),
            hasMuffler ? Optional.of(anyMufflerBlocked) : Optional.empty(),
            GregTechDescribers.maintenanceIssues(multi),
            hatches,
            GregTechApi.describeAllSlots(ctrlGt, ctrlMte),
            infoLines);
    }

    private static HatchInfo describeHatch(NumenPlayer her, int index, RawHatch rh) {
        IGregTechTileEntity gt = rh.gtTe();
        IMetaTileEntity mte = rh.mte();
        BlockPos p = new BlockPos(gt.getXCoord(), gt.getYCoord(), gt.getZCoord());
        String name = GregTechDescribers.stripFormatting(mte != null ? mte.getLocalName() : gt.getInventoryName());
        boolean me = isMeHatch(mte);
        Integer circuit = effectiveCircuit(mte);
        String lockedItem = lockedItemOf(mte);
        String lockedFluid = lockedFluidOf(mte);
        Boolean disableFilter = null;
        if (mte instanceof MTEHatchInputBus ib) {
            disableFilter = ib.disableFilter;
        } else if (mte instanceof MTEHatchInput ih) {
            disableFilter = ih.disableFilter;
        }
        Boolean mufflerBlocked = mte instanceof MTEHatchMuffler
            ? isMufflerObstructed(gt, mte)
            : null;

        int circuitSlot = (mte instanceof MTEHatchInputBus ib && ib.allowSelectCircuit()) ? ib.getCircuitSlot() : -1;
        int totalSlots = 0;
        int occupiedSlots = 0;
        List<HatchItemSummary> items = new ArrayList<>();
        if (mte instanceof MTEHatchInputBus || mte instanceof MTEHatchOutputBus
            || mte instanceof MTEHatchSteamBusInput || mte instanceof MTEHatchSteamBusOutput) {
            int size = gt.getSizeInventory();
            for (int i = 0; i < size; i++) {
                if (i == circuitSlot) {
                    continue;
                }
                totalSlots++;
                ItemStack st = gt.getStackInSlot(i);
                if (!Stacks.isEmpty(st)) {
                    occupiedSlots++;
                    if (items.size() < MAX_BUS_ITEM_SAMPLES) {
                        items.add(new HatchItemSummary(
                            i, McRegistries.itemKeyAlwaysMeta(st), GregTechDescribers.gtItemName(st), st.stackSize));
                    }
                }
            }
        }

        List<FluidDetail> fluids = GregTechApi.describeFluids(gt, mte);
        long euStored = 0L;
        long euCap = 0L;
        if (mte instanceof MTEHatchEnergy || mte instanceof MTEHatchDynamo
            || "exotic_energy".equals(rh.role()) || "exotic_dynamo".equals(rh.role())) {
            euStored = gt.getStoredEU();
            euCap = gt.getEUCapacity();
        }

        return new HatchInfo(
            index,
            rh.role(),
            Optional.ofNullable(rh.subtype()),
            name,
            gt.getMetaTileID(),
            p,
            distanceTo(her, p),
            Optional.ofNullable(GregTechDescribers.tierName(mte)),
            GregTechDescribers.frontFacing(gt, mte),
            me,
            Optional.ofNullable(circuit),
            Optional.ofNullable(lockedItem),
            Optional.ofNullable(lockedFluid),
            Optional.ofNullable(disableFilter),
            Optional.ofNullable(mufflerBlocked),
            occupiedSlots,
            totalSlots,
            items,
            fluids,
            euStored,
            euCap);
    }

    static List<BusCandidate> buildInputBusCandidates(MTEMultiBlockBase multi, Stacks.Which matchItem) {
        List<ResolvedHatch<IMetaTileEntity>> buses = inputBuses(multi);
        List<BusCandidate> out = new ArrayList<>(buses.size());
        for (ResolvedHatch<IMetaTileEntity> rh : buses) {
            IMetaTileEntity mte = rh.hatch();
            IGregTechTileEntity gt = rh.gtTe();
            boolean me = isMeHatch(mte);
            Integer circuit = effectiveCircuit(mte);
            boolean filterDisabled = mte instanceof MTEHatchInputBus ib && ib.disableFilter;
            int circuitSlot = (mte instanceof MTEHatchInputBus ib && ib.allowSelectCircuit()) ? ib.getCircuitSlot() : -1;
            boolean hasSpace = false;
            boolean hasMatch = false;
            if (!me) {
                int size = gt.getSizeInventory();
                for (int i = 0; i < size; i++) {
                    if (i == circuitSlot) {
                        continue;
                    }
                    ItemStack st = gt.getStackInSlot(i);
                    if (Stacks.isEmpty(st)) {
                        hasSpace = true;
                    } else if (matchItem != null && matchItem.matches(st)) {
                        hasMatch = true;
                        if (st.stackSize < st.getMaxStackSize()) {
                            hasSpace = true;
                        }
                    }
                }
            }
            out.add(new BusCandidate(rh.index(), rh.pos(), circuit, me, hasSpace, hasMatch, filterDisabled));
        }
        return out;
    }

    static ResolvedHatch<IMetaTileEntity> pickInputHatchForFluid(
        MTEMultiBlockBase multi, FluidStack fluid, Integer explicitHatch) {
        List<ResolvedHatch<IMetaTileEntity>> hatches = inputHatches(multi);
        if (hatches.isEmpty()) {
            throw new ApiError(ErrorKind.FAILED, "this multiblock has no fluid input hatches attached", null);
        }
        if (explicitHatch != null) {
            int idx = normalizeBusIndex(Optional.of(explicitHatch), hatches.size(), "hatch");
            ResolvedHatch<IMetaTileEntity> rh = hatches.get(idx - 1);
            if (isMeHatch(rh.hatch())) {
                throw new ApiError(ErrorKind.FAILED,
                    "input hatch #" + idx + " at " + fmtPos(rh.pos()) + " is an ME hatch and cannot be filled manually", null);
            }
            return rh;
        }
        List<ResolvedHatch<IMetaTileEntity>> manual = hatches.stream()
            .filter(h -> !isMeHatch(h.hatch()))
            .toList();
        if (manual.isEmpty()) {
            throw new ApiError(ErrorKind.FAILED, "all fluid input hatches are ME hatches and cannot be filled manually", null);
        }
        // 1. 优先锁定匹配该流体且未满的仓（如 GT++ 蒸汽输入仓）
        for (ResolvedHatch<IMetaTileEntity> rh : manual) {
            if (rh.hatch() instanceof MTEHatchCustomFluidBase cf
                && cf.mLockedFluid != null && cf.mLockedFluid == fluid.getFluid()
                && rh.gtTe().fill(ForgeDirection.UNKNOWN, fluid, false) > 0) {
                return rh;
            }
        }
        // 2. 其次已有同流体且未满的仓
        for (ResolvedHatch<IMetaTileEntity> rh : manual) {
            if (containsFluid(rh.gtTe(), rh.hatch(), fluid)
                && rh.gtTe().fill(ForgeDirection.UNKNOWN, fluid, false) > 0) {
                return rh;
            }
        }
        // 3. 再次任意可接受该流体的空仓/多重输入仓
        for (ResolvedHatch<IMetaTileEntity> rh : manual) {
            if (rh.hatch() instanceof MTEHatchInput ih && !ih.isFluidInputAllowed(fluid)) {
                continue;
            }
            if (rh.hatch() instanceof MTEHatchCustomFluidBase cf && !cf.isFluidInputAllowed(fluid)) {
                continue;
            }
            if (rh.gtTe().fill(ForgeDirection.UNKNOWN, fluid, false) > 0) {
                return rh;
            }
        }
        throw new ApiError(ErrorKind.FAILED,
            "no manual input hatch can accept " + McRegistries.fluidId(fluid.getFluid()) + " (all full or locked to another fluid)",
            null);
    }

    static ResolvedHatch<IMetaTileEntity> pickHatchForDrain(
        MTEMultiBlockBase multi, String slotMode, Integer explicitHatch, String fluidFilter) {
        List<ResolvedHatch<IMetaTileEntity>> hatches = "input".equals(slotMode)
            ? inputHatches(multi)
            : outputHatches(multi);
        if (hatches.isEmpty()) {
            throw new ApiError(ErrorKind.FAILED, "this multiblock has no " + slotMode + " fluid hatches attached", null);
        }
        if (explicitHatch != null) {
            int idx = normalizeBusIndex(Optional.of(explicitHatch), hatches.size(), "hatch");
            ResolvedHatch<IMetaTileEntity> rh = hatches.get(idx - 1);
            if (isMeHatch(rh.hatch())) {
                throw new ApiError(ErrorKind.FAILED,
                    slotMode + " hatch #" + idx + " at " + fmtPos(rh.pos()) + " is an ME hatch", null);
            }
            return rh;
        }
        String fNorm = fluidFilter != null ? fluidFilter.trim().toLowerCase(Locale.ROOT) : null;
        for (ResolvedHatch<IMetaTileEntity> rh : hatches) {
            if (isMeHatch(rh.hatch())) {
                continue;
            }
            FluidTankInfo[] infos = rh.gtTe().getTankInfo(ForgeDirection.UNKNOWN);
            if (infos == null) {
                continue;
            }
            for (FluidTankInfo info : infos) {
                if (info == null || info.fluid == null || info.fluid.getFluid() == null || info.fluid.amount <= 0) {
                    continue;
                }
                if (fNorm == null || fNorm.isEmpty()) {
                    return rh;
                }
                String fid = McRegistries.fluidId(info.fluid.getFluid()).toLowerCase(Locale.ROOT);
                if (fid.equals(fNorm) || fid.contains(fNorm)) {
                    return rh;
                }
            }
        }
        throw new ApiError(ErrorKind.NOT_FOUND,
            "no non-empty " + slotMode + " fluid hatch found" + (fNorm != null ? " matching fluid \"" + fluidFilter + "\"" : ""),
            null);
    }

    private static boolean containsFluid(IGregTechTileEntity gt, IMetaTileEntity mte, FluidStack target) {
        if (mte instanceof MTEHatchMultiInput multi) {
            return multi.hasFluid(target);
        }
        FluidTankInfo[] infos = gt.getTankInfo(ForgeDirection.UNKNOWN);
        if (infos == null) {
            return false;
        }
        for (FluidTankInfo info : infos) {
            if (info != null && info.fluid != null && info.fluid.getFluid() == target.getFluid() && info.fluid.amount > 0) {
                return true;
            }
        }
        return false;
    }

    // GTNH 2.9.3 (GT 5.09.54.279) 仅存在无参 String[] getInfoData()，新版存在 getInfoData(List<IChatComponent>)。
    private static final Method GT_GET_INFO_LIST = findGtMethod("getInfoData", List.class);
    private static final Method GT_GET_INFO_ARRAY = findGtMethod("getInfoData");

    private static Method findGtMethod(String name, Class<?>... params) {
        try {
            return IGregTechTileEntity.class.getMethod(name, params);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static List<String> readInfoLines(IGregTechTileEntity gtTe) {
        List<String> infoLines = new ArrayList<>();
        if (gtTe == null) {
            return infoLines;
        }
        if (GT_GET_INFO_LIST != null) {
            try {
                List<IChatComponent> rawInfo = new ArrayList<>();
                GT_GET_INFO_LIST.invoke(gtTe, rawInfo);
                for (IChatComponent comp : rawInfo) {
                    if (comp != null) {
                        String text = GregTechDescribers.stripFormatting(comp.getUnformattedText());
                        if (!text.isEmpty()) {
                            infoLines.add(text);
                        }
                    }
                }
                return infoLines;
            } catch (Throwable ignored) {}
        }
        if (GT_GET_INFO_ARRAY != null) {
            try {
                Object raw = GT_GET_INFO_ARRAY.invoke(gtTe);
                if (raw instanceof String[] lines) {
                    for (String line : lines) {
                        if (line != null) {
                            String text = GregTechDescribers.stripFormatting(line);
                            if (!text.isEmpty()) {
                                infoLines.add(text);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        return infoLines;
    }

    static double distanceTo(NumenPlayer her, BlockPos pos) {
        return Math.round(Math.sqrt(her.getDistanceSq(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5)) * 10.0) / 10.0;
    }

    static List<String> maintenanceIssuesOfHatch(MTEHatchMaintenance hatch) {
        List<String> issues = new ArrayList<>();
        if (!hatch.mWrench) {
            issues.add("wrench");
        }
        if (!hatch.mScrewdriver) {
            issues.add("screwdriver");
        }
        if (!hatch.mSoftMallet) {
            issues.add("soft_mallet");
        }
        if (!hatch.mHardHammer) {
            issues.add("hard_hammer");
        }
        if (!hatch.mSolderingTool) {
            issues.add("soldering_iron");
        }
        if (!hatch.mCrowbar) {
            issues.add("crowbar");
        }
        return issues;
    }
}
