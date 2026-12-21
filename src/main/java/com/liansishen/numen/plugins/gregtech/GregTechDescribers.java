package com.liansishen.numen.plugins.gregtech;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.FluidStack;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.describe.Describer;
import com.liansishen.numen.api.describe.ItemDurability;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;
import gregtech.api.interfaces.IConfigurationCircuitSupport;
import gregtech.api.interfaces.IOreMaterial;
import gregtech.api.interfaces.IStoneType;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.items.MetaBaseItem;
import gregtech.api.metatileentity.MetaPipeEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineBronze;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTETieredMachineBlock;
import gregtech.api.objects.ItemData;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.common.ores.OreInfo;
import gregtech.common.ores.OreManager;
import gregtech.common.tileentities.machines.multi.MTEBrickedBlastFurnace;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

/**
 * GT5-Unofficial 工具真实耐久、物品摘要（含元物品名称/材料/电量/流体）与方块摘要（矿石/机器/多方块）。
 */
final class GregTechDescribers {

    // 通过反射访问 MetaGeneratedTool，避免编译期触发其可选依赖接口（Forestry/Railcraft/BC/EnderIO）的类解析。
    private static final Class<?> META_TOOL_CLASS;
    private static final Method GET_TOOL_MAX_DAMAGE;
    private static final Method GET_TOOL_DAMAGE;
    private static final Method GET_PRIMARY_MATERIAL;
    private static final Method GET_TOOL_MODE_NAME;

    static {
        Class<?> cls = null;
        Method maxDmg = null;
        Method dmg = null;
        Method primary = null;
        Method modeName = null;
        try {
            cls = Class.forName("gregtech.api.items.MetaGeneratedTool");
            maxDmg = cls.getMethod("getToolMaxDamage", ItemStack.class);
            dmg = cls.getMethod("getToolDamage", ItemStack.class);
            primary = cls.getMethod("getPrimaryMaterial", ItemStack.class);
            modeName = cls.getMethod("getToolModeName", ItemStack.class);
        } catch (Throwable ignored) {}
        META_TOOL_CLASS = cls;
        GET_TOOL_MAX_DAMAGE = maxDmg;
        GET_TOOL_DAMAGE = dmg;
        GET_PRIMARY_MATERIAL = primary;
        GET_TOOL_MODE_NAME = modeName;
    }

    private GregTechDescribers() {}

    private static boolean isMetaTool(ItemStack stack) {
        return META_TOOL_CLASS != null && !Stacks.isEmpty(stack) && META_TOOL_CLASS.isInstance(stack.getItem());
    }

    static String stripFormatting(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u00a7' && i + 1 < s.length()) {
                i++;
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    static String stoneName(IStoneType stone) {
        if (stone == null) {
            return "unknown";
        }
        if (stone instanceof Enum<?> e) {
            return e.name();
        }
        if (stone.getStone() != null && stone.getStone().getBlock() != null) {
            return McRegistries.blockId(stone.getStone().getBlock());
        }
        return String.valueOf(stone);
    }

    static String materialName(IOreMaterial mat) {
        if (mat == null) {
            return "unknown";
        }
        String local = mat.getDefaultLocalName();
        if (local != null && !local.isEmpty()) {
            return stripFormatting(local);
        }
        String internal = mat.getInternalName();
        return internal == null || internal.isEmpty() ? "unknown" : internal;
    }

    static String gtItemName(ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return "";
        }
        try {
            return stripFormatting(stack.getDisplayName());
        } catch (RuntimeException ignored) {
            return McRegistries.itemKey(stack);
        }
    }

    static List<String> maintenanceIssues(MTEMultiBlockBase multi) {
        List<String> issues = new ArrayList<>();
        if (!multi.mWrench) {
            issues.add("wrench");
        }
        if (!multi.mScrewdriver) {
            issues.add("screwdriver");
        }
        if (!multi.mSoftMallet) {
            issues.add("soft_mallet");
        }
        if (!multi.mHardHammer) {
            issues.add("hard_hammer");
        }
        if (!multi.mSolderingTool) {
            issues.add("soldering_iron");
        }
        if (!multi.mCrowbar) {
            issues.add("crowbar");
        }
        return issues;
    }

    static String tierName(IMetaTileEntity mte) {
        if (mte instanceof MTETieredMachineBlock tiered) {
            int tier = tiered.mTier;
            if (tier >= 0 && tier < GTValues.VN.length) {
                return GTValues.VN[tier];
            }
        }
        return null;
    }

    static Integer circuitNumber(IMetaTileEntity mte) {
        if (mte instanceof IConfigurationCircuitSupport ccs && ccs.allowSelectCircuit()) {
            int slot = ccs.getCircuitSlot();
            if (slot >= 0 && slot < mte.getSizeInventory()) {
                ItemStack circuit = mte.getStackInSlot(slot);
                // GTUtility.getIntegratedCircuit 生成的虚拟编程电路 stackSize 为 0，不可用 Stacks.isEmpty 判空
                if (circuit != null && circuit.getItem() != null) {
                    return circuit.getItemDamage();
                }
            }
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

    /**
     * GT5u 单方块机器的真正正面（屏幕面）是 {@code bm.mMainFacing}；其他机器是 {@code gtTe.getFrontFacing()}。
     */
    static String frontFacing(IGregTechTileEntity gtTe, IMetaTileEntity mte) {
        if (mte instanceof MTEBasicMachine bm && bm.mMainFacing != null) {
            return bm.mMainFacing.name().toLowerCase(Locale.ROOT);
        }
        return gtTe.getFrontFacing() != null
            ? gtTe.getFrontFacing().name().toLowerCase(Locale.ROOT) : "unknown";
    }

    /**
     * GT5u 单方块机器的输出面是 {@code gtTe.getFrontFacing()}；非单方块机器无单独输出面，返回 {@code null}。
     */
    static String outputFacing(IGregTechTileEntity gtTe, IMetaTileEntity mte) {
        if (mte instanceof MTEBasicMachine && gtTe.getFrontFacing() != null) {
            return gtTe.getFrontFacing().name().toLowerCase(Locale.ROOT);
        }
        return null;
    }

    static List<String> pipeConnections(IMetaTileEntity mte) {
        if (!(mte instanceof MetaPipeEntity pipe)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (net.minecraftforge.common.util.ForgeDirection dir : net.minecraftforge.common.util.ForgeDirection.VALID_DIRECTIONS) {
            if (pipe.isConnectedAtSide(dir)) {
                out.add(dir.name().toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    static ItemDurability.Reading readToolDurability(ItemStack stack) {
        if (!isMetaTool(stack) || GET_TOOL_MAX_DAMAGE == null || GET_TOOL_DAMAGE == null) {
            return null;
        }
        try {
            long max = ((Number) GET_TOOL_MAX_DAMAGE.invoke(null, stack)).longValue();
            if (max <= 0L) {
                return null;
            }
            long rawUsed = ((Number) GET_TOOL_DAMAGE.invoke(null, stack)).longValue();
            long used = Math.max(0L, Math.min(rawUsed, max));
            return new ItemDurability.Reading(used, max, used >= max);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Describer<ItemStack> itemDescriber() {
        return Describer.of(NumenGregTech.NAMESPACE, GtItemSummary.class, GregTechDescribers::describeItem);
    }

    static Describer<BlockPos> blockDescriber() {
        return Describer.of(NumenGregTech.NAMESPACE, GtBlockSummary.class, GregTechDescribers::describeBlock);
    }

    public record GtItemSummary(
        @Doc("Human-readable GregTech item name (helpful for meta items like gt.metaitem.03@5535).") Optional<String> gtName,
        @Doc("GregTech ore prefix and material, e.g. oreRaw:Coal or dust:Iron.") Optional<String> gtMaterial,
        @Doc("Current mode of a GregTech tool, if applicable.") Optional<String> gtToolMode,
        @Doc("Stored EU in a GregTech battery or electric tool.") Optional<Long> gtEuStored,
        @Doc("Max EU capacity of a GregTech battery or electric tool.") Optional<Long> gtEuMax,
        @Doc("Fluid stored in a GregTech fluid cell/container.") Optional<String> gtFluid) {}

    private static GtItemSummary describeItem(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return null;
        }
        boolean isMeta = stack.getItem() instanceof MetaBaseItem;
        if (!isMeta && !McRegistries.itemId(stack.getItem()).startsWith("gregtech:")) {
            return null;
        }
        String nameText = gtItemName(stack);
        Optional<String> gtName = nameText.isEmpty() ? Optional.empty() : Optional.of(nameText);

        Optional<String> gtMaterial = Optional.empty();
        if (isMetaTool(stack) && GET_PRIMARY_MATERIAL != null) {
            try {
                Object obj = GET_PRIMARY_MATERIAL.invoke(null, stack);
                if (obj instanceof Materials primary && primary != Materials._NULL) {
                    String label = primary.mDefaultLocalName != null && !primary.mDefaultLocalName.isEmpty()
                        ? primary.mDefaultLocalName : primary.mName;
                    if (label != null && !label.isEmpty()) {
                        gtMaterial = Optional.of(label);
                    }
                }
            } catch (Throwable ignored) {}
        } else {
            try {
                ItemData data = GTOreDictUnificator.getItemData(stack);
                if (data != null && data.hasValidPrefixMaterialData()
                    && data.mMaterial != null && data.mMaterial.mMaterial != null) {
                    Materials mat = data.mMaterial.mMaterial;
                    String label = mat.mDefaultLocalName != null && !mat.mDefaultLocalName.isEmpty()
                        ? mat.mDefaultLocalName : mat.mName;
                    gtMaterial = Optional.of(data.mPrefix.name() + ":" + label);
                }
            } catch (RuntimeException ignored) {}
        }

        Optional<String> toolMode = Optional.empty();
        if (isMetaTool(stack) && GET_TOOL_MODE_NAME != null) {
            try {
                Object obj = GET_TOOL_MODE_NAME.invoke(stack.getItem(), stack);
                if (obj instanceof String s) {
                    String mode = stripFormatting(s);
                    if (!mode.isEmpty()) {
                        toolMode = Optional.of(mode);
                    }
                }
            } catch (Throwable ignored) {}
        }

        Optional<Long> euStored = Optional.empty();
        Optional<Long> euMax = Optional.empty();
        Optional<String> fluid = Optional.empty();
        if (stack.getItem() instanceof MetaBaseItem meta) {
            try {
                if (meta.getElectricStats(stack) != null) {
                    long max = Math.round(meta.getMaxCharge(stack));
                    if (max > 0L) {
                        euStored = Optional.of(meta.getRealCharge(stack));
                        euMax = Optional.of(max);
                    }
                }
            } catch (RuntimeException ignored) {}
            try {
                if (meta.getFluidContainerStats(stack) != null) {
                    FluidStack fs = meta.getFluid(stack);
                    if (fs != null && fs.getFluid() != null && fs.amount > 0) {
                        fluid = Optional.of(McRegistries.fluidId(fs.getFluid()) + ":" + fs.amount);
                    }
                }
            } catch (RuntimeException ignored) {}
        }
        return new GtItemSummary(gtName, gtMaterial, toolMode, euStored, euMax, fluid);
    }

    public record GtBlockSummary(
        // GT 矿石字段
        @Doc("GregTech ore material name, e.g. Coal, Copper, Tetrahedrite.") Optional<String> gtOreMaterial,
        @Doc("Host stone type of the ore, e.g. Stone, Netherrack, Black Granite.") Optional<String> gtOreStone,
        @Doc("True if this is a small GregTech ore.") Optional<Boolean> gtOreSmall,
        @Doc("Required pickaxe harvest level for this ore.") Optional<Integer> gtOreHarvestLevel,
        // GT 机器 / 管道字段
        @Doc("GregTech MetaTileEntity display name.") Optional<String> gtMachine,
        @Doc("GregTech MetaTileEntity numeric ID.") Optional<Integer> gtMetaId,
        @Doc("Voltage tier name (ULV, LV, MV, HV, ...).") Optional<String> gtTier,
        @Doc("Machine front facing direction (screen face on basic singleblock machines).") Optional<String> gtFacing,
        @Doc("Machine output facing direction (for singleblock machines).") Optional<String> gtOutputFacing,
        @Doc("Connected sides for GregTech cables and pipes.") Optional<List<String>> gtConnections,
        @Doc("Whether the machine is actively running a recipe.") Optional<Boolean> gtActive,
        @Doc("Whether working is enabled (soft mallet state).") Optional<Boolean> gtAllowedToWork,
        @Doc("Current progress percentage (0-100) while running.") Optional<Integer> gtProgressPercent,
        @Doc("Stored EU in the machine.") Optional<Long> gtEuStored,
        @Doc("EU capacity of the machine.") Optional<Long> gtEuCapacity,
        @Doc("Stored steam in mB for steam-powered machines.") Optional<Long> gtSteamStored,
        @Doc("Steam capacity in mB for steam-powered machines.") Optional<Long> gtSteamCapacity,
        @Doc("True when a steam machine's exhaust is blocked and needs venting.") Optional<Boolean> gtNeedsVenting,
        @Doc("Configured integrated circuit number (1-24) if set.") Optional<Integer> gtCircuit,
        @Doc("True when a multiblock structure is validly formed.") Optional<Boolean> gtMultiblockFormed,
        @Doc("Where a multiblock's inputs/outputs live: hatches or controller.") Optional<String> gtIoMode,
        @Doc("Maintenance issues on a multiblock (tools needed to fix).") Optional<List<String>> gtMaintenanceIssues,
        @Doc("Reason for last machine shutdown, if shut down.") Optional<String> gtShutdownReason) {}

    private static GtBlockSummary describeBlock(NumenPlayer her, BlockPos pos) {
        WorldServer world = her.getServerForPlayer();
        Block block = world.getBlock(pos.x(), pos.y(), pos.z());
        int meta = world.getBlockMetadata(pos.x(), pos.y(), pos.z());

        // 1) 尝试读取 GT 矿石信息（必须 close 归还对象池）
        try (OreInfo<IOreMaterial> info = OreManager.getOreInfo(world, pos.x(), pos.y(), pos.z())) {
            if (info != null && info.material != null) {
                return new GtBlockSummary(
                    Optional.of(materialName(info.material)),
                    Optional.of(stoneName(info.stoneType)),
                    Optional.of(info.isSmall),
                    Optional.of(block.getHarvestLevel(meta)),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty());
            }
        } catch (RuntimeException ignored) {}

        // 2) 尝试读取 GT 机器 / 多方块 / 管道
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof IGregTechTileEntity gtTe) || !gtTe.canAccessData()) {
            return null;
        }
        IMetaTileEntity mte = gtTe.getMetaTileEntity();
        String machineName = stripFormatting(mte != null ? mte.getLocalName() : gtTe.getInventoryName());
        Optional<String> tier = Optional.ofNullable(tierName(mte));
        String facing = frontFacing(gtTe, mte);
        Optional<String> outFacing = Optional.ofNullable(outputFacing(gtTe, mte));
        List<String> conns = pipeConnections(mte);
        Optional<List<String>> connections = conns.isEmpty() ? Optional.empty() : Optional.of(conns);
        int maxProg = gtTe.getMaxProgress();
        Optional<Integer> progressPct = maxProg > 0
            ? Optional.of(Math.min(100, gtTe.getProgress() * 100 / maxProg)) : Optional.empty();
        long euCap = gtTe.getEUCapacity();
        Optional<Long> euStored = euCap > 0L ? Optional.of(gtTe.getStoredEU()) : Optional.empty();
        Optional<Long> euCapacity = euCap > 0L ? Optional.of(euCap) : Optional.empty();
        long steamCap = gtTe.getSteamCapacity();
        long steamNow = gtTe.getStoredSteam();
        if (mte instanceof MTESteamMultiBlockBase<?> steamMulti) {
            try {
                steamNow = steamMulti.getTotalSteamStored();
                steamCap = steamMulti.getTotalSteamCapacity();
            } catch (Throwable ignored) {}
        }
        boolean steamPowered = gtTe.isSteampowered() || steamCap > 0L;
        Optional<Long> steamStored = steamPowered ? Optional.of(steamNow) : Optional.empty();
        Optional<Long> steamCapacity = steamPowered ? Optional.of(steamCap) : Optional.empty();
        Optional<Boolean> needsVenting = mte instanceof MTEBasicMachineBronze bronze && bronze.needsSteamVenting()
            ? Optional.of(Boolean.TRUE) : Optional.empty();
        Optional<Integer> circuit = Optional.ofNullable(circuitNumber(mte));
        Optional<Boolean> multiblockFormed = Optional.empty();
        Optional<String> ioMode = Optional.empty();
        Optional<List<String>> issues = Optional.empty();
        if (mte instanceof MTEMultiBlockBase multi) {
            multiblockFormed = Optional.of(multi.mMachine);
            ioMode = Optional.of("hatches");
            List<String> list = maintenanceIssues(multi);
            if (!list.isEmpty()) {
                issues = Optional.of(list);
            }
        } else if (mte instanceof MTEBrickedBlastFurnace bbf) {
            multiblockFormed = Optional.of(bbf.mMachine);
            ioMode = Optional.of("controller");
        }
        Optional<String> shutdown = Optional.empty();
        if (gtTe.wasShutdown() && gtTe.getLastShutDownReason() != null) {
            String msg = stripFormatting(gtTe.getLastShutDownReason().getDisplayString());
            if (msg.isEmpty()) {
                msg = gtTe.getLastShutDownReason().getKey();
            }
            if (msg != null && !msg.isEmpty()) {
                shutdown = Optional.of(msg);
            }
        }
        return new GtBlockSummary(
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.of(machineName),
            Optional.of(gtTe.getMetaTileID()),
            tier,
            Optional.of(facing),
            outFacing,
            connections,
            Optional.of(gtTe.isActive()),
            Optional.of(gtTe.isAllowedToWork()),
            progressPct,
            euStored,
            euCapacity,
            steamStored,
            steamCapacity,
            needsVenting,
            circuit,
            multiblockFormed,
            ioMode,
            issues,
            shutdown);
    }
}
