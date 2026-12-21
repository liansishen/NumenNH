package com.liansishen.numen.plugins.tconstruct;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidHandler;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.AlloyInfo;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.CastingRecipeInfo;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.CastingStatus;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.FaucetInfo;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.FluidEntry;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.MeltingInfo;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.SmelterySlotInfo;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.SmelteryStatus;
import com.liansishen.numen.plugins.tconstruct.TConstructApi.TankInfo;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import mantle.blocks.abstracts.MultiServantLogic;
import mantle.utils.ItemMetaWrapper;
import mantle.world.CoordTuple;
import tconstruct.library.TConstructRegistry;
import tconstruct.library.crafting.AlloyMix;
import tconstruct.library.crafting.CastingRecipe;
import tconstruct.library.crafting.LiquidCasting;
import tconstruct.library.crafting.Smeltery;
import tconstruct.smeltery.logic.CastingBasinLogic;
import tconstruct.smeltery.logic.CastingBlockLogic;
import tconstruct.smeltery.logic.CastingTableLogic;
import tconstruct.smeltery.logic.FaucetLogic;
import tconstruct.smeltery.logic.LavaTankLogic;
import tconstruct.smeltery.logic.SmelteryDrainLogic;
import tconstruct.smeltery.logic.SmelteryLogic;

/**
 * 匠魂冶炼炉拓扑解析、流体/配方查询与纯参数校验工具。
 *
 * <p>顶部纯校验方法不触碰 Forge / TConstruct 运行时类，供纯 JUnit 单测直接调用。
 */
final class TConstructLookups {

    private static final int MAX_SHELL_SPAN = 16;
    private static final int MAX_SHELL_LAYERS = 32;

    private static final int[][] HORIZONTAL_DIRS = {
        { 0, -1 }, { 0, 1 }, { -1, 0 }, { 1, 0 }
    };

    // GTNH 2.9.3 (TConstruct 1.14.126) 缺失 getCastingDelay/getMaxCastingDelay/getRecipeOutput，仅保留 protected 字段。
    private static final Field CASTING_DELAY_FIELD = findCastingField("castingDelay");
    private static final Field MAX_CASTING_DELAY_FIELD = findCastingField("maxCastingDelay");
    private static final Method CASTING_DELAY_METHOD = findCastingMethod("getCastingDelay");
    private static final Method MAX_CASTING_DELAY_METHOD = findCastingMethod("getMaxCastingDelay");
    private static final Method CASTING_RECIPE_OUTPUT_METHOD = findCastingMethod("getRecipeOutput");

    private static Field findCastingField(String name) {
        try {
            Field f = CastingBlockLogic.class.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findCastingMethod(String name) {
        try {
            Method m = CastingBlockLogic.class.getMethod(name);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static int castingDelay(CastingBlockLogic c) {
        if (c == null) {
            return 0;
        }
        if (CASTING_DELAY_FIELD != null) {
            try {
                return CASTING_DELAY_FIELD.getInt(c);
            } catch (Throwable ignored) {}
        }
        if (CASTING_DELAY_METHOD != null) {
            try {
                Object v = CASTING_DELAY_METHOD.invoke(c);
                if (v instanceof Number n) {
                    return n.intValue();
                }
            } catch (Throwable ignored) {}
        }
        return 0;
    }

    static int maxCastingDelay(CastingBlockLogic c) {
        if (c == null) {
            return 0;
        }
        if (MAX_CASTING_DELAY_FIELD != null) {
            try {
                return MAX_CASTING_DELAY_FIELD.getInt(c);
            } catch (Throwable ignored) {}
        }
        if (MAX_CASTING_DELAY_METHOD != null) {
            try {
                Object v = MAX_CASTING_DELAY_METHOD.invoke(c);
                if (v instanceof Number n) {
                    return n.intValue();
                }
            } catch (Throwable ignored) {}
        }
        return 0;
    }

    static ItemStack castingRecipeOutput(CastingBlockLogic c) {
        if (c == null) {
            return null;
        }
        if (CASTING_RECIPE_OUTPUT_METHOD != null) {
            try {
                Object v = CASTING_RECIPE_OUTPUT_METHOD.invoke(c);
                if (v instanceof ItemStack st) {
                    return st;
                }
            } catch (Throwable ignored) {}
        }
        CastingRecipe recipe = findCastingRecipeFor(c, c.getFluid(), c.getStackInSlot(0));
        return recipe != null ? recipe.getResult() : null;
    }

    record ResolvedSmeltery(BlockPos pos, SmelteryLogic logic) {}

    record AttachedComponents(
        List<BlockPos> tankPositions,
        List<BlockPos> drainPositions,
        List<BlockPos> faucetPositions) {}

    private TConstructLookups() {}

    // ---- 纯参数校验与匹配工具（零 Forge / TConstruct 运行时依赖） ----

    static int normalizeRadius(Optional<Integer> raw, int defaultVal, int maxVal) {
        int val = raw.orElse(defaultVal);
        if (val < 1 || val > maxVal) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "radius must be between 1 and " + maxVal + "; got " + val, null);
        }
        return val;
    }

    static int normalizeLimit(Optional<Integer> raw, int defaultVal, int maxVal) {
        int val = raw.orElse(defaultVal);
        if (val < 1 || val > maxVal) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "limit must be between 1 and " + maxVal + "; got " + val, null);
        }
        return val;
    }

    static int normalizeCount(Optional<Integer> raw, int defaultVal, int maxVal) {
        int val = raw.orElse(defaultVal);
        if (val < 1 || val > maxVal) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "count must be between 1 and " + maxVal + "; got " + val, null);
        }
        return val;
    }

    static String parseTakeCastingKind(Optional<String> raw) {
        if (raw.isEmpty() || raw.get().trim().isEmpty()) {
            return "output";
        }
        String norm = raw.get().trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "output", "cast", "all" -> norm;
            default -> throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid kind \"" + raw.get() + "\": expected output, cast, or all",
                null);
        };
    }

    static String parseRecipeKind(Optional<String> raw) {
        if (raw.isEmpty() || raw.get().trim().isEmpty()) {
            return "all";
        }
        String norm = raw.get().trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "all", "table", "basin" -> norm;
            default -> throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid kind \"" + raw.get() + "\": expected all, table, or basin",
                null);
        };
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
        return out.toString().trim();
    }

    static String coreFluidName(String fluidId) {
        if (fluidId == null) {
            return "";
        }
        String norm = fluidId.trim().toLowerCase(Locale.ROOT);
        if (norm.endsWith(".molten")) {
            return norm.substring(0, norm.length() - ".molten".length());
        }
        if (norm.startsWith("molten.")) {
            return norm.substring("molten.".length());
        }
        if (norm.startsWith("molten_")) {
            return norm.substring("molten_".length());
        }
        return norm;
    }

    /**
     * 流体查询匹配打分：0 精确 ID/核名，1 精确显示名，2 前缀匹配，3 子串匹配，-1 不匹配。
     */
    static int rankFluidQuery(String query, String fluidId, String displayName) {
        if (query == null) {
            return -1;
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return -1;
        }
        String id = fluidId != null ? fluidId.trim().toLowerCase(Locale.ROOT) : "";
        String core = coreFluidName(id);
        String name = stripFormatting(displayName).toLowerCase(Locale.ROOT);

        if (id.equals(q) || (!core.isEmpty() && core.equals(q))) {
            return 0;
        }
        if (!name.isEmpty() && name.equals(q)) {
            return 1;
        }
        if (id.startsWith(q) || (!core.isEmpty() && core.startsWith(q)) || (!name.isEmpty() && name.startsWith(q))) {
            return 2;
        }
        if (id.contains(q) || (!core.isEmpty() && core.contains(q)) || (!name.isEmpty() && name.contains(q))) {
            return 3;
        }
        return -1;
    }

    // ---- 冶炼炉拓扑与方向解析 ----

    static BlockPos faucetSourcePos(BlockPos faucetPos, FaucetLogic faucet) {
        return switch (faucet.getRenderDirection()) {
            case 2 -> new BlockPos(faucetPos.x(), faucetPos.y(), faucetPos.z() + 1);
            case 3 -> new BlockPos(faucetPos.x(), faucetPos.y(), faucetPos.z() - 1);
            case 4 -> new BlockPos(faucetPos.x() + 1, faucetPos.y(), faucetPos.z());
            case 5 -> new BlockPos(faucetPos.x() - 1, faucetPos.y(), faucetPos.z());
            default -> null;
        };
    }

    static BlockPos faucetTargetPos(BlockPos faucetPos) {
        return new BlockPos(faucetPos.x(), faucetPos.y() - 1, faucetPos.z());
    }

    static String facingName(byte renderDir) {
        return switch (renderDir) {
            case 2 -> "north";
            case 3 -> "south";
            case 4 -> "west";
            case 5 -> "east";
            default -> "unknown";
        };
    }

    static String fluidDisplayName(FluidStack fs) {
        if (fs == null || fs.getFluid() == null) {
            return "";
        }
        try {
            String loc = fs.getLocalizedName();
            if (loc != null && !loc.isBlank()) {
                return stripFormatting(loc);
            }
        } catch (Throwable ignored) {}
        return McRegistries.fluidId(fs.getFluid());
    }

    static String fluidIdOf(FluidStack fs) {
        if (fs == null || fs.getFluid() == null) {
            return "";
        }
        return McRegistries.fluidId(fs.getFluid());
    }

    static String itemDisplayName(ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return "";
        }
        try {
            return stripFormatting(stack.getDisplayName());
        } catch (Throwable ignored) {
            return McRegistries.itemKeyAlwaysMeta(stack);
        }
    }

    static double distanceTo(NumenPlayer her, BlockPos pos) {
        double dx = pos.x() + 0.5 - her.posX;
        double dy = pos.y() + 0.5 - her.posY;
        double dz = pos.z() + 0.5 - her.posZ;
        return Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz) * 10.0) / 10.0;
    }

    static ResolvedSmeltery resolveSmeltery(WorldServer world, BlockPos pos) {
        ResolvedSmeltery found = findSmelteryOrNull(world, pos);
        if (found != null) {
            return found;
        }
        throw new ApiError(
            ErrorKind.NOT_FOUND,
            "no Tinkers smeltery controller linked to " + pos.x() + "," + pos.y() + "," + pos.z(),
            null);
    }

    static ResolvedSmeltery findSmelteryOrNull(WorldServer world, BlockPos pos) {
        if (pos == null) {
            return null;
        }
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (te instanceof SmelteryLogic s) {
            return new ResolvedSmeltery(pos.immutable(), s);
        }
        if (te instanceof MultiServantLogic servant) {
            return masterOf(world, servant);
        }
        if (te instanceof FaucetLogic faucet) {
            BlockPos src = faucetSourcePos(pos, faucet);
            if (src != null) {
                TileEntity srcTe = world.getTileEntity(src.x(), src.y(), src.z());
                if (srcTe instanceof SmelteryLogic s) {
                    return new ResolvedSmeltery(src, s);
                }
                if (srcTe instanceof MultiServantLogic servant) {
                    return masterOf(world, servant);
                }
            }
            return null;
        }
        if (te instanceof CastingBlockLogic) {
            BlockPos above = new BlockPos(pos.x(), pos.y() + 1, pos.z());
            TileEntity aboveTe = world.getTileEntity(above.x(), above.y(), above.z());
            if (aboveTe instanceof FaucetLogic faucet) {
                return findSmelteryOrNull(world, above);
            }
        }
        return null;
    }

    private static ResolvedSmeltery masterOf(WorldServer world, MultiServantLogic servant) {
        if (!servant.getHasMaster()) {
            return null;
        }
        CoordTuple m = servant.getMasterPosition();
        if (m == null) {
            return null;
        }
        TileEntity masterTe = world.getTileEntity(m.x, m.y, m.z);
        if (masterTe instanceof SmelteryLogic s) {
            return new ResolvedSmeltery(new BlockPos(m.x, m.y, m.z), s);
        }
        return null;
    }

    static AttachedComponents collectAttachedComponents(WorldServer world, BlockPos controllerPos, SmelteryLogic s) {
        List<BlockPos> tanks = new ArrayList<>();
        List<BlockPos> drains = new ArrayList<>();
        Set<BlockPos> faucetSet = new LinkedHashSet<>();

        if (!s.validStructure || s.minPos == null || s.maxPos == null || s.layers <= 0) {
            return new AttachedComponents(tanks, drains, List.of());
        }
        int minX = s.minPos.x - 1;
        int maxX = s.maxPos.x + 1;
        int minZ = s.minPos.z - 1;
        int maxZ = s.maxPos.z + 1;
        int minY = s.minPos.y;
        int layers = Math.min(s.layers, MAX_SHELL_LAYERS);
        int maxY = minY + layers - 1;
        if (maxX - minX > MAX_SHELL_SPAN || maxZ - minZ > MAX_SHELL_SPAN) {
            return new AttachedComponents(tanks, drains, List.of());
        }

        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    boolean onWall = (x == minX || x == maxX || z == minZ || z == maxZ);
                    if (!onWall) {
                        continue;
                    }
                    TileEntity te = world.getTileEntity(x, y, z);
                    if (!(te instanceof MultiServantLogic servant)) {
                        continue;
                    }
                    CoordTuple m = servant.getMasterPosition();
                    if (m == null || m.x != controllerPos.x() || m.y != controllerPos.y() || m.z != controllerPos.z()) {
                        continue;
                    }
                    BlockPos p = new BlockPos(x, y, z);
                    if (te instanceof LavaTankLogic) {
                        tanks.add(p);
                    } else if (te instanceof SmelteryDrainLogic) {
                        drains.add(p);
                        for (int[] d : HORIZONTAL_DIRS) {
                            BlockPos np = new BlockPos(x + d[0], y, z + d[1]);
                            TileEntity nte = world.getTileEntity(np.x(), np.y(), np.z());
                            if (nte instanceof FaucetLogic faucet) {
                                BlockPos src = faucetSourcePos(np, faucet);
                                if (p.equals(src)) {
                                    faucetSet.add(np);
                                }
                            }
                        }
                    }
                }
            }
        }
        return new AttachedComponents(tanks, drains, new ArrayList<>(faucetSet));
    }

    static FluidStack findMatchingFluid(List<FluidStack> moltenMetal, String query) {
        if (query == null || query.trim().isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "fluid query must not be blank", null);
        }
        FluidStack best = null;
        int bestRank = Integer.MAX_VALUE;
        if (moltenMetal != null) {
            for (FluidStack fs : moltenMetal) {
                if (fs == null || fs.getFluid() == null || fs.amount <= 0) {
                    continue;
                }
                int rank = rankFluidQuery(query, McRegistries.fluidId(fs.getFluid()), fluidDisplayName(fs));
                if (rank >= 0 && rank < bestRank) {
                    bestRank = rank;
                    best = fs;
                    if (rank == 0) {
                        break;
                    }
                }
            }
        }
        if (best == null) {
            throw new ApiError(
                ErrorKind.NOT_FOUND,
                "fluid \"" + query + "\" not found in smeltery; available: " + formatFluids(moltenMetal),
                null);
        }
        return best;
    }

    static String formatFluids(List<FluidStack> moltenMetal) {
        if (moltenMetal == null || moltenMetal.isEmpty()) {
            return "(empty)";
        }
        List<String> parts = new ArrayList<>();
        for (FluidStack fs : moltenMetal) {
            if (fs != null && fs.getFluid() != null && fs.amount > 0) {
                parts.add(fluidIdOf(fs) + " (" + fs.amount + " mB)");
            }
        }
        return parts.isEmpty() ? "(empty)" : String.join(", ", parts);
    }

    // ---- 状态快照 ----

    static SmelteryStatus snapshotSmeltery(WorldServer world, NumenPlayer her, BlockPos pos, SmelteryLogic s) {
        List<FluidEntry> fluids = new ArrayList<>();
        String selectedFluid = null;
        if (s.moltenMetal != null) {
            int idx = 0;
            for (FluidStack fs : s.moltenMetal) {
                if (fs == null || fs.getFluid() == null || fs.amount <= 0) {
                    continue;
                }
                String fid = fluidIdOf(fs);
                if (idx == 0) {
                    selectedFluid = fid;
                }
                fluids.add(new FluidEntry(idx, fid, fluidDisplayName(fs), fs.amount, idx == 0));
                idx++;
            }
        }

        List<SmelterySlotInfo> slots = new ArrayList<>();
        int totalSlots = s.getSizeInventory();
        int occupiedSlots = 0;
        for (int i = 0; i < totalSlots; i++) {
            ItemStack st = s.getStackInSlot(i);
            if (Stacks.isEmpty(st)) {
                continue;
            }
            occupiedSlots++;
            int curTemp = s.getTempForSlot(i);
            int meltTemp = s.getMeltingPointForSlot(i);
            boolean meltable = s.getResultFor(st) != null;
            slots.add(new SmelterySlotInfo(
                i,
                McRegistries.itemKeyAlwaysMeta(st),
                itemDisplayName(st),
                st.stackSize,
                curTemp,
                meltTemp,
                meltable));
        }

        AttachedComponents comps = collectAttachedComponents(world, pos, s);
        List<TankInfo> tanks = new ArrayList<>();
        for (BlockPos tp : comps.tankPositions()) {
            TileEntity te = world.getTileEntity(tp.x(), tp.y(), tp.z());
            if (te instanceof LavaTankLogic tank && tank.tank != null) {
                FluidStack f = tank.tank.getFluid();
                boolean has = f != null && f.getFluid() != null && f.amount > 0;
                tanks.add(new TankInfo(
                    tp,
                    has ? Optional.of(fluidIdOf(f)) : Optional.empty(),
                    has ? Optional.of(fluidDisplayName(f)) : Optional.empty(),
                    has ? f.amount : 0,
                    tank.tank.getCapacity()));
            }
        }

        List<FaucetInfo> faucets = new ArrayList<>();
        for (BlockPos fp : comps.faucetPositions()) {
            TileEntity te = world.getTileEntity(fp.x(), fp.y(), fp.z());
            if (te instanceof FaucetLogic faucet) {
                BlockPos targetPos = faucetTargetPos(fp);
                TileEntity targetTe = world.getTileEntity(targetPos.x(), targetPos.y(), targetPos.z());
                String targetKind = "none";
                if (targetTe instanceof CastingTableLogic) {
                    targetKind = "casting_table";
                } else if (targetTe instanceof CastingBasinLogic) {
                    targetKind = "casting_basin";
                } else if (targetTe instanceof IFluidHandler) {
                    targetKind = "fluid_handler";
                }
                FluidStack pouring = faucet.liquid;
                boolean hasPour = pouring != null && pouring.getFluid() != null && pouring.amount > 0;
                faucets.add(new FaucetInfo(
                    fp,
                    facingName(faucet.getRenderDirection()),
                    faucet.getActive(),
                    hasPour ? Optional.of(fluidIdOf(pouring)) : Optional.empty(),
                    targetPos,
                    targetKind));
            }
        }

        FluidStack fuel = s.getFuel();
        boolean hasFuel = fuel != null && fuel.getFluid() != null && fuel.amount > 0;

        return new SmelteryStatus(
            pos,
            distanceTo(her, pos),
            s.validStructure,
            s.layers,
            s.getInternalTemperature(),
            hasFuel ? Optional.of(fluidIdOf(fuel)) : Optional.empty(),
            s.fuelAmount,
            s.fuelCapacity,
            s.currentLiquid,
            s.maxLiquid,
            Optional.ofNullable(selectedFluid),
            fluids,
            occupiedSlots,
            totalSlots,
            slots,
            tanks,
            comps.drainPositions(),
            faucets);
    }

    static CastingStatus snapshotCasting(WorldServer world, NumenPlayer her, BlockPos pos, CastingBlockLogic c) {
        String kind = c instanceof CastingBasinLogic ? "basin" : "table";
        ItemStack castStack = c.getStackInSlot(0);
        ItemStack outStack = c.getStackInSlot(1);
        FluidStack fs = c.getFluid();
        boolean hasFluid = fs != null && fs.getFluid() != null && fs.amount > 0;
        ItemStack expected = hasFluid ? castingRecipeOutput(c) : null;

        BlockPos above = new BlockPos(pos.x(), pos.y() + 1, pos.z());
        TileEntity aboveTe = world.getTileEntity(above.x(), above.y(), above.z());
        BlockPos faucetPos = null;
        Boolean faucetActive = null;
        if (aboveTe instanceof FaucetLogic faucet) {
            faucetPos = above;
            faucetActive = faucet.getActive();
        }

        return new CastingStatus(
            kind,
            pos,
            distanceTo(her, pos),
            !Stacks.isEmpty(castStack) ? Optional.of(McRegistries.itemKeyAlwaysMeta(castStack)) : Optional.empty(),
            !Stacks.isEmpty(castStack) ? Optional.of(itemDisplayName(castStack)) : Optional.empty(),
            !Stacks.isEmpty(outStack) ? Optional.of(McRegistries.itemKeyAlwaysMeta(outStack)) : Optional.empty(),
            !Stacks.isEmpty(outStack) ? Optional.of(itemDisplayName(outStack)) : Optional.empty(),
            hasFluid ? Optional.of(fluidIdOf(fs)) : Optional.empty(),
            hasFluid ? Optional.of(fluidDisplayName(fs)) : Optional.empty(),
            hasFluid ? fs.amount : 0,
            c.getCapacity(),
            !Stacks.isEmpty(expected) ? Optional.of(McRegistries.itemKeyAlwaysMeta(expected)) : Optional.empty(),
            castingDelay(c),
            maxCastingDelay(c),
            c.getProgress(),
            hasFluid,
            Optional.ofNullable(faucetPos),
            Optional.ofNullable(faucetActive));
    }

    static CastingRecipe findCastingRecipeFor(CastingBlockLogic c, FluidStack fluid, ItemStack castStack) {
        if (fluid == null || fluid.getFluid() == null || fluid.amount <= 0) {
            return null;
        }
        LiquidCasting lc = c instanceof CastingBasinLogic
            ? TConstructRegistry.getBasinCasting()
            : TConstructRegistry.getTableCasting();
        return lc != null ? lc.getCastingRecipe(fluid, castStack) : null;
    }

    // ---- 配方与图鉴查询 ----

    static List<CastingRecipeInfo> queryCastingRecipes(
        String fluidFilter,
        String outputFilter,
        String castFilter,
        String kind,
        int limit) {
        List<CastingRecipeInfo> results = new ArrayList<>();
        if ("all".equals(kind) || "table".equals(kind)) {
            appendCastingRecipes(results, "table", TConstructRegistry.getTableCasting(), fluidFilter, outputFilter, castFilter, limit);
        }
        if (results.size() < limit && ("all".equals(kind) || "basin".equals(kind))) {
            appendCastingRecipes(results, "basin", TConstructRegistry.getBasinCasting(), fluidFilter, outputFilter, castFilter, limit);
        }
        return results;
    }

    private static void appendCastingRecipes(
        List<CastingRecipeInfo> out,
        String kind,
        LiquidCasting casting,
        String fluidFilter,
        String outputFilter,
        String castFilter,
        int limit) {
        if (casting == null || casting.getCastingRecipes() == null) {
            return;
        }
        for (CastingRecipe r : casting.getCastingRecipes()) {
            if (out.size() >= limit) {
                break;
            }
            if (r == null || r.castingMetal == null || r.castingMetal.getFluid() == null || Stacks.isEmpty(r.output)) {
                continue;
            }
            String fid = fluidIdOf(r.castingMetal);
            String fName = fluidDisplayName(r.castingMetal);
            String outId = McRegistries.itemKeyAlwaysMeta(r.output);
            String outName = itemDisplayName(r.output);
            boolean hasCast = !Stacks.isEmpty(r.cast);
            String castId = hasCast ? McRegistries.itemKeyAlwaysMeta(r.cast) : "";
            String castName = hasCast ? itemDisplayName(r.cast) : "";

            if (fluidFilter != null && rankFluidQuery(fluidFilter, fid, fName) < 0) {
                continue;
            }
            if (outputFilter != null && !matchesItemFilter(outputFilter, outId, outName)) {
                continue;
            }
            if (castFilter != null) {
                if ("none".equalsIgnoreCase(castFilter) || "empty".equalsIgnoreCase(castFilter)) {
                    if (hasCast) {
                        continue;
                    }
                } else if (!hasCast || !matchesItemFilter(castFilter, castId, castName)) {
                    continue;
                }
            }
            out.add(new CastingRecipeInfo(
                kind,
                fid,
                fName,
                r.castingMetal.amount,
                outId,
                outName,
                r.output.stackSize,
                hasCast ? Optional.of(castId) : Optional.empty(),
                hasCast ? Optional.of(castName) : Optional.empty(),
                r.consumeCast,
                r.coolTime));
        }
    }

    static List<MeltingInfo> queryMeltingInfo(String query, int limit) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "query must not be blank", null);
        }
        Map<ItemMetaWrapper, FluidStack> smelting = Smeltery.getSmeltingList();
        List<MeltingInfo> results = new ArrayList<>();
        if (smelting == null) {
            return results;
        }
        for (Map.Entry<ItemMetaWrapper, FluidStack> e : smelting.entrySet()) {
            if (results.size() >= limit) {
                break;
            }
            ItemMetaWrapper key = e.getKey();
            FluidStack fs = e.getValue();
            if (key == null || key.item == null || fs == null || fs.getFluid() == null) {
                continue;
            }
            int meta = key.meta != null ? key.meta : 0;
            ItemStack st = new ItemStack(key.item, 1, meta);
            String itemId = McRegistries.itemKeyAlwaysMeta(st);
            String itemName = itemDisplayName(st);
            String fid = fluidIdOf(fs);
            String fName = fluidDisplayName(fs);
            if (!matchesText(q, itemId, itemName) && rankFluidQuery(q, fid, fName) < 0) {
                continue;
            }
            Integer temp = Smeltery.getLiquifyTemperature(st);
            results.add(new MeltingInfo(itemId, itemName, fid, fName, fs.amount, temp != null ? temp : 0));
        }
        return results;
    }

    static List<AlloyInfo> queryAlloys(String fluidFilter, int limit) {
        List<AlloyMix> alloys = Smeltery.getAlloyList();
        List<AlloyInfo> results = new ArrayList<>();
        if (alloys == null) {
            return results;
        }
        for (AlloyMix mix : alloys) {
            if (results.size() >= limit) {
                break;
            }
            if (mix == null || mix.result == null || mix.result.getFluid() == null) {
                continue;
            }
            String resId = fluidIdOf(mix.result);
            String resName = fluidDisplayName(mix.result);
            boolean match = (fluidFilter == null) || rankFluidQuery(fluidFilter, resId, resName) >= 0;
            List<String> inputs = new ArrayList<>();
            if (mix.mixers != null) {
                for (FluidStack in : mix.mixers) {
                    if (in == null || in.getFluid() == null) {
                        continue;
                    }
                    String inId = fluidIdOf(in);
                    String inName = fluidDisplayName(in);
                    inputs.add(inId + " (" + in.amount + " mB)");
                    if (!match && fluidFilter != null && rankFluidQuery(fluidFilter, inId, inName) >= 0) {
                        match = true;
                    }
                }
            }
            if (!match) {
                continue;
            }
            results.add(new AlloyInfo(resId, resName, mix.result.amount, inputs));
        }
        return results;
    }

    /**
     * 精确/模糊物品过滤器：
     * <ul>
     *   <li>含 {@code @meta} 或三段 {@code mod:item:meta} 时严格等值匹配（避免 {@code @2} 误匹配 {@code @20}）；</li>
     *   <li>含 {@code mod:item}（无 meta）时匹配基础 ID 精确相等；</li>
     *   <li>否则退回子串模糊匹配 ID 与显示名。</li>
     * </ul>
     */
    static boolean matchesItemFilter(String filter, String itemIdWithMeta, String displayName) {
        String f = filter.trim().toLowerCase(Locale.ROOT);
        if (f.isEmpty()) {
            return true;
        }
        String lid = itemIdWithMeta != null ? itemIdWithMeta.toLowerCase(Locale.ROOT) : "";
        // 将 mod:item:meta 归一化为 mod:item@meta
        String[] colonParts = f.split(":", -1);
        if (!f.contains("@") && colonParts.length == 3 && isAllDigits(colonParts[2])) {
            f = colonParts[0] + ":" + colonParts[1] + "@" + colonParts[2];
        }
        if (f.contains("@")) {
            return lid.equals(f);
        }
        if (f.contains(":")) {
            int at = lid.lastIndexOf('@');
            String baseId = at >= 0 ? lid.substring(0, at) : lid;
            return baseId.equals(f);
        }
        return matchesText(filter, itemIdWithMeta, displayName);
    }

    private static boolean isAllDigits(String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesText(String filter, String id, String name) {
        String f = filter.trim().toLowerCase(Locale.ROOT);
        if (f.isEmpty()) {
            return true;
        }
        String lid = id != null ? id.toLowerCase(Locale.ROOT) : "";
        String lname = name != null ? name.toLowerCase(Locale.ROOT) : "";
        return lid.contains(f) || lname.contains(f);
    }

    static String drainableFluidSummary(IFluidHandler handler, net.minecraftforge.common.util.ForgeDirection dir) {
        FluidTankInfo[] infos = handler.getTankInfo(dir);
        if (infos == null || infos.length == 0) {
            return "(empty)";
        }
        Map<String, Integer> agg = new LinkedHashMap<>();
        for (FluidTankInfo info : infos) {
            if (info != null && info.fluid != null && info.fluid.getFluid() != null && info.fluid.amount > 0) {
                String fid = fluidIdOf(info.fluid);
                agg.merge(fid, info.fluid.amount, Integer::sum);
            }
        }
        if (agg.isEmpty()) {
            return "(empty)";
        }
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : agg.entrySet()) {
            parts.add(e.getKey() + " (" + e.getValue() + " mB)");
        }
        return String.join(", ", parts);
    }
}
