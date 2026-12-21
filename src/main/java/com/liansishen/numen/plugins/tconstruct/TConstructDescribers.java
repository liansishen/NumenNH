package com.liansishen.numen.plugins.tconstruct;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.fluids.FluidStack;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.describe.Describer;
import com.liansishen.numen.api.describe.ItemDurability;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;

import tconstruct.library.tools.ToolCore;
import tconstruct.library.weaponry.IAmmo;
import tconstruct.smeltery.logic.CastingBasinLogic;
import tconstruct.smeltery.logic.CastingBlockLogic;
import tconstruct.smeltery.logic.FaucetLogic;
import tconstruct.smeltery.logic.LavaTankLogic;
import tconstruct.smeltery.logic.SmelteryLogic;

/**
 * 匠魂物品真实耐久、工具摘要及冶炼炉/铸造台/铸造盆/浇筑口/焦黑储罐方块状态回答者。
 */
final class TConstructDescribers {

    static final String INFI_TOOL = "InfiTool";

    private TConstructDescribers() {}

    static NBTTagCompound infiTool(ItemStack stack) {
        if (Stacks.isEmpty(stack) || !(stack.getItem() instanceof ToolCore) || !stack.hasTagCompound()) {
            return null;
        }
        NBTTagCompound root = stack.getTagCompound();
        if (!root.hasKey(INFI_TOOL, 10)) {
            return null;
        }
        return root.getCompoundTag(INFI_TOOL);
    }

    static ItemDurability.Reading readDurability(ItemStack stack) {
        NBTTagCompound infi = infiTool(stack);
        if (infi == null) {
            return null;
        }
        long total = infi.getInteger("TotalDurability");
        if (total <= 0L) {
            // 纯弹药武器（飞镖/手里剑等）用弹药数而非耐久
            return null;
        }
        long damage = infi.getInteger("Damage");
        boolean broken = infi.getBoolean("Broken");
        long clamped = Math.max(0L, Math.min(damage, total));
        return new ItemDurability.Reading(clamped, total, broken);
    }

    static Describer<ItemStack> toolDescriber() {
        return Describer.of(NumenTConstruct.NAMESPACE, ToolSummary.class, TConstructDescribers::describeTool);
    }

    static Describer<BlockPos> smelteryDescriber() {
        return Describer.of(NumenTConstruct.NAMESPACE, SmelterySummary.class, TConstructDescribers::describeBlock);
    }

    public record ToolSummary(
        @Doc("True when the Tinkers tool is unbreakable (Reinforced X+).") Optional<Boolean> tinkerUnbreakable,
        @Doc("Harvest level of the Tinkers tool.") Optional<Integer> tinkerHarvestLevel,
        @Doc("Base mining speed of the Tinkers tool.") Optional<Double> tinkerMiningSpeed,
        @Doc("Remaining modifier slots.") Optional<Integer> tinkerModifiersLeft,
        @Doc("Ammo remaining/max for Tinkers ammo weapons.") Optional<String> tinkerAmmo,
        @Doc("Stored RF energy when Flux modifier is installed.") Optional<Long> tinkerEnergy,
        @Doc("Max RF energy when Flux modifier is installed.") Optional<Long> tinkerEnergyMax) {}

    private static ToolSummary describeTool(NumenPlayer her, ItemStack stack) {
        NBTTagCompound infi = infiTool(stack);
        if (infi == null) {
            return null;
        }
        Optional<Boolean> unbreakable = infi.getInteger("Unbreaking") >= 10
            ? Optional.of(Boolean.TRUE) : Optional.empty();
        Optional<Integer> harvest = infi.hasKey("HarvestLevel")
            ? Optional.of(infi.getInteger("HarvestLevel")) : Optional.empty();
        int rawSpeed = infi.getInteger("MiningSpeed");
        Optional<Double> speed = rawSpeed > 0 ? Optional.of(Math.round(rawSpeed) / 100.0) : Optional.empty();
        Optional<Integer> modsLeft = infi.hasKey("Modifiers")
            ? Optional.of(infi.getInteger("Modifiers")) : Optional.empty();
        Optional<String> ammo = Optional.empty();
        if (stack.getItem() instanceof IAmmo iAmmo) {
            int maxAmmo = iAmmo.getMaxAmmo(stack);
            if (maxAmmo > 0) {
                ammo = Optional.of(iAmmo.getAmmoCount(stack) + "/" + maxAmmo);
            }
        }
        long[] energy = readFluxEnergy(stack.getTagCompound(), infi);
        Optional<Long> energyNow = energy != null ? Optional.of(energy[0]) : Optional.empty();
        Optional<Long> energyMax = energy != null && energy[1] > 0L ? Optional.of(energy[1]) : Optional.empty();
        return new ToolSummary(unbreakable, harvest, speed, modsLeft, ammo, energyNow, energyMax);
    }

    static long[] readFluxEnergy(NBTTagCompound root, NBTTagCompound infi) {
        long stored = 0L;
        long max = 0L;
        boolean found = false;
        if (root != null && (root.hasKey("Energy") || root.hasKey("EnergyMax"))) {
            stored = root.getInteger("Energy");
            max = root.getInteger("EnergyMax");
            found = true;
        } else if (infi != null && (infi.hasKey("Energy") || infi.hasKey("EnergyMax"))) {
            stored = infi.getInteger("Energy");
            max = infi.getInteger("EnergyMax");
            found = true;
        }
        if (!found || (stored <= 0L && max <= 0L)) {
            return null;
        }
        return new long[] { stored, max };
    }

    public record SmelterySummary(
        @Doc("True when the smeltery multiblock structure is valid.") Optional<Boolean> smelteryValid,
        @Doc("Internal temperature of the smeltery.") Optional<Integer> smelteryTemp,
        @Doc("Number of vertical smeltery layers.") Optional<Integer> smelteryLayers,
        @Doc("Fuel amount in the active lava tank (mB).") Optional<Integer> smelteryFuelMb,
        @Doc("Fuel capacity of the active lava tank (mB).") Optional<Integer> smelteryFuelCapacityMb,
        @Doc("Total molten liquid currently held (mB).") Optional<Integer> smelteryLiquidMb,
        @Doc("Total molten liquid capacity (mB).") Optional<Integer> smelteryLiquidCapacityMb,
        @Doc("Bottom/selected fluid id ready to drain.") Optional<String> smelterySelectedFluid,
        @Doc("Molten fluids currently in the smeltery (name:mB).") Optional<List<String>> smelteryMolten,
        @Doc("Casting block type: table or basin.") Optional<String> castingType,
        @Doc("Cast or input item currently in slot 0.") Optional<String> castingCast,
        @Doc("Finished output item currently in slot 1.") Optional<String> castingOutput,
        @Doc("Fluid currently inside a casting table or basin (name:mB/capacity).") Optional<String> castingFluid,
        @Doc("Current casting cooling progress ticks.") Optional<Integer> castingDelay,
        @Doc("Total casting cooling ticks required.") Optional<Integer> castingMaxDelay,
        @Doc("Whether a faucet is actively pouring.") Optional<Boolean> faucetActive,
        @Doc("Faucet facing direction.") Optional<String> faucetFacing,
        @Doc("Fluid currently pouring through the faucet.") Optional<String> faucetFluid,
        @Doc("Fluid id inside a seared lava tank.") Optional<String> tankFluid,
        @Doc("Fluid amount inside a seared lava tank (mB).") Optional<Integer> tankAmountMb,
        @Doc("Capacity of a seared lava tank (mB).") Optional<Integer> tankCapacityMb) {}

    private static SmelterySummary describeBlock(NumenPlayer her, BlockPos pos) {
        TileEntity te = her.getServerForPlayer().getTileEntity(pos.x(), pos.y(), pos.z());
        if (te instanceof SmelteryLogic s) {
            List<String> fluids = new ArrayList<>();
            String selected = null;
            if (s.moltenMetal != null) {
                for (FluidStack fs : s.moltenMetal) {
                    if (fs != null && fs.getFluid() != null && fs.amount > 0) {
                        String fid = McRegistries.fluidId(fs.getFluid());
                        if (selected == null) {
                            selected = fid;
                        }
                        fluids.add(fid + ":" + fs.amount);
                    }
                }
            }
            return new SmelterySummary(
                Optional.of(s.validStructure),
                Optional.of(s.getInternalTemperature()),
                Optional.of(s.layers),
                Optional.of(s.fuelAmount),
                Optional.of(s.fuelCapacity),
                Optional.of(s.currentLiquid),
                Optional.of(s.maxLiquid),
                Optional.ofNullable(selected),
                fluids.isEmpty() ? Optional.empty() : Optional.of(fluids),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty());
        }
        if (te instanceof CastingBlockLogic c) {
            String type = c instanceof CastingBasinLogic ? "basin" : "table";
            ItemStack cast = c.getStackInSlot(0);
            ItemStack out = c.getStackInSlot(1);
            FluidStack fs = c.getFluid();
            Optional<String> fluidText = fs != null && fs.getFluid() != null && fs.amount > 0
                ? Optional.of(McRegistries.fluidId(fs.getFluid()) + ":" + fs.amount + "/" + c.getCapacity())
                : Optional.empty();
            int maxDelay = TConstructLookups.maxCastingDelay(c);
            int delay = TConstructLookups.castingDelay(c);
            return new SmelterySummary(
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(type),
                !Stacks.isEmpty(cast) ? Optional.of(McRegistries.itemKeyAlwaysMeta(cast)) : Optional.empty(),
                !Stacks.isEmpty(out) ? Optional.of(McRegistries.itemKeyAlwaysMeta(out)) : Optional.empty(),
                fluidText,
                maxDelay > 0 ? Optional.of(delay) : Optional.empty(),
                maxDelay > 0 ? Optional.of(maxDelay) : Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty());
        }
        if (te instanceof FaucetLogic f) {
            FluidStack fs = f.liquid;
            Optional<String> pouring = fs != null && fs.getFluid() != null && fs.amount > 0
                ? Optional.of(McRegistries.fluidId(fs.getFluid()))
                : Optional.empty();
            return new SmelterySummary(
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(f.getActive()),
                Optional.of(TConstructLookups.facingName(f.getRenderDirection())),
                pouring,
                Optional.empty(), Optional.empty(), Optional.empty());
        }
        if (te instanceof LavaTankLogic t && t.tank != null) {
            FluidStack fs = t.tank.getFluid();
            boolean has = fs != null && fs.getFluid() != null && fs.amount > 0;
            return new SmelterySummary(
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                has ? Optional.of(McRegistries.fluidId(fs.getFluid())) : Optional.empty(),
                Optional.of(has ? fs.amount : 0),
                Optional.of(t.tank.getCapacity()));
        }
        return null;
    }
}
