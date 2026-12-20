package com.liansishen.numen.api.platform.forge;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidHandler;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.platform.services.BlockStorageReading;
import com.liansishen.numen.api.platform.services.BlockStorageReading.Energy;
import com.liansishen.numen.api.platform.services.BlockStorageReading.FluidTank;
import com.liansishen.numen.api.platform.services.BlockStorageReading.FluidTanks;
import com.liansishen.numen.api.platform.services.BlockStorageReading.ItemInventory;
import com.liansishen.numen.api.platform.services.BlockStorageReading.ItemSlot;
import com.liansishen.numen.api.platform.services.Exposures;
import com.liansishen.numen.api.platform.services.IBlockCapabilityReader;

/**
 * 1.7.10 方块内容读取器：适配 {@link IInventory} / {@link ISidedInventory} / {@link IFluidHandler}，
 * 并通过缓存反射零硬依赖兼容 CoFH RF 与 GregTech EU（按 1 EU = 4 FE 估算）。
 */
public final class ForgeBlockCapabilityReader implements IBlockCapabilityReader {

    private static final long EU_TO_FE = 4L;

    private static volatile boolean energyReflectInit;
    private static Class<?> rfEnergyClass;
    private static Method rfGetStored;
    private static Method rfGetMax;
    private static Class<?> gtEnergyClass;
    private static Method gtGetStored;
    private static Method gtGetCapacity;
    private static Method gtInputsEnergy;
    private static Method gtOutputsEnergy;

    @Override
    public BlockStorageReading read(World world, BlockPos pos) {
        if (world == null || pos == null) {
            return new BlockStorageReading(List.of(), List.of(), null);
        }
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (te == null) {
            return new BlockStorageReading(List.of(), List.of(), null);
        }
        List<BlockStorageReading.Exposed<ItemInventory>> items = new Exposures<ItemInventory>()
            .probe(dir -> readItems(te, dir))
            .found();
        List<BlockStorageReading.Exposed<FluidTanks>> fluids = new Exposures<FluidTanks>()
            .probe(dir -> readFluids(te, dir))
            .found();
        return new BlockStorageReading(items, fluids, readEnergy(te));
    }

    private static ItemInventory readItems(TileEntity te, Direction dir) {
        if (!(te instanceof IInventory inv)) {
            return null;
        }
        int[] indices;
        if (te instanceof ISidedInventory sided && dir != null) {
            indices = sided.getAccessibleSlotsFromSide(dir.index());
            if (indices == null) {
                return null;
            }
        } else {
            int size = inv.getSizeInventory();
            indices = new int[size];
            for (int i = 0; i < size; i++) {
                indices[i] = i;
            }
        }
        List<ItemSlot> slots = new ArrayList<>(indices.length);
        for (int slotIndex : indices) {
            if (slotIndex < 0 || slotIndex >= inv.getSizeInventory()) {
                slots.add(ItemSlot.EMPTY);
                continue;
            }
            ItemStack stack = inv.getStackInSlot(slotIndex);
            if (stack == null || stack.getItem() == null || stack.stackSize <= 0) {
                slots.add(ItemSlot.EMPTY);
            } else {
                slots.add(new ItemSlot(McRegistries.itemKey(stack), stack.stackSize));
            }
        }
        return new ItemInventory(slots);
    }

    private static FluidTanks readFluids(TileEntity te, Direction dir) {
        if (!(te instanceof IFluidHandler handler)) {
            return null;
        }
        ForgeDirection side = dir == null ? ForgeDirection.UNKNOWN : dir.toForge();
        FluidTankInfo[] infos = handler.getTankInfo(side);
        if (infos == null || infos.length == 0) {
            return null;
        }
        List<FluidTank> tanks = new ArrayList<>(infos.length);
        for (FluidTankInfo info : infos) {
            if (info == null) {
                tanks.add(new FluidTank(null, 0L, 0L));
                continue;
            }
            FluidStack fluid = info.fluid;
            if (fluid == null || fluid.getFluid() == null || fluid.amount <= 0) {
                tanks.add(new FluidTank(null, 0L, info.capacity));
            } else {
                tanks.add(new FluidTank(McRegistries.fluidId(fluid.getFluid()), fluid.amount, info.capacity));
            }
        }
        return new FluidTanks(tanks);
    }

    private static Energy readEnergy(TileEntity te) {
        initEnergyReflection();
        if (rfEnergyClass != null && rfEnergyClass.isInstance(te)) {
            Energy e = readRf(te);
            if (e != null) {
                return e;
            }
        }
        if (gtEnergyClass != null && gtEnergyClass.isInstance(te)) {
            return readGtEu(te);
        }
        return null;
    }

    private static Energy readRf(TileEntity te) {
        for (ForgeDirection side : new ForgeDirection[] { ForgeDirection.UNKNOWN, ForgeDirection.DOWN,
            ForgeDirection.UP, ForgeDirection.NORTH, ForgeDirection.SOUTH, ForgeDirection.WEST, ForgeDirection.EAST }) {
            try {
                int max = ((Number) rfGetMax.invoke(te, side)).intValue();
                if (max > 0) {
                    int stored = ((Number) rfGetStored.invoke(te, side)).intValue();
                    return new Energy(stored, max, true, true);
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static Energy readGtEu(TileEntity te) {
        try {
            long stored = ((Number) gtGetStored.invoke(te)).longValue();
            long capacity = ((Number) gtGetCapacity.invoke(te)).longValue();
            boolean accepts = false;
            boolean provides = false;
            for (byte side = 0; side < 6; side++) {
                if (gtInputsEnergy != null && Boolean.TRUE.equals(gtInputsEnergy.invoke(te, side))) {
                    accepts = true;
                }
                if (gtOutputsEnergy != null && Boolean.TRUE.equals(gtOutputsEnergy.invoke(te, side))) {
                    provides = true;
                }
            }
            return new Energy(stored * EU_TO_FE, capacity * EU_TO_FE, accepts, provides);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void initEnergyReflection() {
        if (energyReflectInit) {
            return;
        }
        synchronized (ForgeBlockCapabilityReader.class) {
            if (energyReflectInit) {
                return;
            }
            try {
                Class<?> rf = Class.forName("cofh.api.energy.IEnergyHandler");
                rfGetStored = rf.getMethod("getEnergyStored", ForgeDirection.class);
                rfGetMax = rf.getMethod("getMaxEnergyStored", ForgeDirection.class);
                rfEnergyClass = rf;
            } catch (Throwable ignored) {
                rfEnergyClass = null;
            }
            try {
                Class<?> gt = Class.forName("gregtech.api.interfaces.tileentity.IBasicEnergyContainer");
                gtGetStored = gt.getMethod("getStoredEU");
                gtGetCapacity = gt.getMethod("getEUCapacity");
                try {
                    gtInputsEnergy = gt.getMethod("inputEnergyFrom", byte.class);
                } catch (NoSuchMethodException ignored) {}
                try {
                    gtOutputsEnergy = gt.getMethod("outputsEnergyTo", byte.class);
                } catch (NoSuchMethodException ignored) {}
                gtEnergyClass = gt;
            } catch (Throwable ignored) {
                gtEnergyClass = null;
            }
            energyReflectInit = true;
        }
    }
}
