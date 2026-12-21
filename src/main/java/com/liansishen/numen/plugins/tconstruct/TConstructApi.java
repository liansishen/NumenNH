package com.liansishen.numen.plugins.tconstruct;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.fluids.FluidStack;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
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
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Deed;
import com.liansishen.numen.plugins.minecraft.tools.station.Stations;
import com.liansishen.numen.plugins.tconstruct.TConstructActionTaskRecord.ActionKind;
import com.liansishen.numen.plugins.tconstruct.TConstructLookups.ResolvedSmeltery;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import tconstruct.library.TConstructRegistry;
import tconstruct.library.crafting.Smeltery;
import tconstruct.library.tools.ToolMaterial;
import tconstruct.library.weaponry.IAmmo;
import tconstruct.smeltery.inventory.SmelteryContainer;
import tconstruct.smeltery.logic.CastingBlockLogic;
import tconstruct.smeltery.logic.SmelteryLogic;
import tconstruct.tools.inventory.ToolStationContainer;
import tconstruct.tools.logic.ToolForgeLogic;
import tconstruct.tools.logic.ToolStationLogic;

/**
 * 匠魂 Lua API：工具耐久与属性详查、冶炼炉感知与多流体选择、投料熔炼、燃料灌装、铸造台/盆放模、浇筑与保模取件、配方与合金查询。
 */
public final class TConstructApi {

    private static final int DEFAULT_SCAN_RADIUS = 16;
    private static final int MAX_SCAN_RADIUS = 48;
    private static final int DEFAULT_SCAN_LIMIT = 12;
    private static final int MAX_SCAN_LIMIT = 32;
    private static final int DEFAULT_RECIPE_LIMIT = 20;
    private static final int MAX_RECIPE_LIMIT = 50;
    private static final int MAX_COUNT = 64;

    private static final String[] MATERIAL_KEYS = { "Head", "Handle", "Accessory", "Extra" };
    private static final String[] MODIFIER_KEYS = {
        "Lapis", "Redstone", "Diamond", "Emerald", "Moss", "Necrotic",
        "Quartz", "Lava", "Silk Touch", "Piston", "Fiery", "ModSmite",
        "ModAntiSpider", "Beheading", "BaneOfArthropods", "AutoSmelt",
        "Fortify", "Flux", "Energy"
    };

    private TConstructApi() {}

    // ---- 公共返回结构 ----

    @Doc("Detailed stats of a Tinkers' Construct tool.")
    public record ToolDetails(
        String item,
        String name,
        long durabilityUsed,
        long durabilityMax,
        long durabilityRemaining,
        boolean broken,
        boolean unbreakable,
        int reinforcedLevel,
        int harvestLevel,
        double miningSpeed,
        int attackDamage,
        int modifiersLeft,
        Map<String, String> materials,
        List<String> modifiers,
        Optional<String> ammo,
        Optional<Long> energy,
        Optional<Long> maxEnergy) {}

    public record FluidEntry(
        @Doc("0-based position in the smeltery tank (0 is the bottom fluid ready to drain).") int index,
        @Doc("Forge fluid registry id (e.g. iron.molten).") String fluidId,
        @Doc("Localized display name of the fluid.") String name,
        @Doc("Amount in millibuckets (mB).") int amountMb,
        @Doc("True if this fluid is at the bottom (index 0) and will pour first.") boolean selected) {}

    public record SmelterySlotInfo(
        @Doc("Smeltery inventory slot index.") int slot,
        @Doc("Item id@meta.") String item,
        @Doc("Localized display name.") String name,
        @Doc("Stack size (normally 1 per smeltery slot).") int count,
        @Doc("Current heating temperature of this slot.") int temp,
        @Doc("Required melting temperature of this slot.") int meltingPoint,
        @Doc("True if this item has a registered smeltery melting recipe.") boolean meltable) {}

    public record TankInfo(
        @Doc("Block position of the seared lava tank.") BlockPos pos,
        @Doc("Fluid id currently inside (omitted if empty).") Optional<String> fluidId,
        @Doc("Fluid display name (omitted if empty).") Optional<String> fluidName,
        @Doc("Stored fluid amount in mB.") int amountMb,
        @Doc("Tank capacity in mB.") int capacityMb) {}

    public record FaucetInfo(
        @Doc("Block position of the seared faucet.") BlockPos pos,
        @Doc("Horizontal facing direction (north/south/west/east).") String facing,
        @Doc("True if actively pouring.") boolean active,
        @Doc("Fluid id currently pouring through the faucet.") Optional<String> fluidId,
        @Doc("Block position directly below the faucet.") BlockPos targetPos,
        @Doc("Target type below the faucet: casting_table, casting_basin, fluid_handler, or none.") String targetKind) {}

    public record SmelteryStatus(
        @Doc("Controller block position.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("True when the smeltery multiblock is validly assembled.") boolean valid,
        @Doc("Vertical interior layer count.") int layers,
        @Doc("Internal smeltery temperature from active fuel.") int internalTemp,
        @Doc("Active fuel fluid id (omitted if empty).") Optional<String> fuelFluid,
        @Doc("Active fuel amount in mB.") int fuelMb,
        @Doc("Active fuel tank capacity in mB.") int fuelCapacityMb,
        @Doc("Total molten liquid stored in mB.") int liquidMb,
        @Doc("Total molten liquid capacity in mB.") int liquidCapacityMb,
        @Doc("Bottom fluid id ready to drain (omitted if empty).") Optional<String> selectedFluid,
        @Doc("Ordered list of molten fluids in the smeltery (index 0 pours first).") List<FluidEntry> fluids,
        @Doc("Number of occupied input slots.") int occupiedSlots,
        @Doc("Total input slot capacity.") int totalSlots,
        @Doc("Occupied smeltery input slots.") List<SmelterySlotInfo> slots,
        @Doc("Attached seared lava tanks.") List<TankInfo> tanks,
        @Doc("Attached smeltery drains.") List<BlockPos> drains,
        @Doc("Attached faucets pointing out of smeltery drains.") List<FaucetInfo> faucets) {}

    public record CastingStatus(
        @Doc("Casting block kind: table or basin.") String kind,
        @Doc("Block position of the casting table or basin.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("Item id@meta in slot 0 (cast or input item).") Optional<String> castItem,
        @Doc("Display name of slot 0.") Optional<String> castName,
        @Doc("Item id@meta in slot 1 (finished output).") Optional<String> outputItem,
        @Doc("Display name of slot 1.") Optional<String> outputName,
        @Doc("Fluid id currently inside (omitted if empty).") Optional<String> fluidId,
        @Doc("Fluid display name (omitted if empty).") Optional<String> fluidName,
        @Doc("Fluid amount currently inside in mB.") int fluidMb,
        @Doc("Current fluid capacity in mB.") int capacityMb,
        @Doc("Expected output item id@meta while cooling.") Optional<String> expectedOutput,
        @Doc("Remaining cooling ticks.") int castingDelay,
        @Doc("Total cooling ticks required.") int maxCastingDelay,
        @Doc("Cooling progress percentage (0-100).") int progressPercent,
        @Doc("True if molten fluid is currently inside.") boolean busy,
        @Doc("Position of the faucet directly above, if present.") Optional<BlockPos> faucetPos,
        @Doc("Whether the faucet above is actively pouring.") Optional<Boolean> faucetActive) {}

    public record CastingRecipeInfo(
        @Doc("table or basin.") String kind,
        @Doc("Required fluid id.") String fluidId,
        @Doc("Fluid display name.") String fluidName,
        @Doc("Required fluid amount in mB.") int amountMb,
        @Doc("Result item id@meta.") String outputItem,
        @Doc("Result display name.") String outputName,
        @Doc("Result count.") int outputCount,
        @Doc("Required cast item id@meta (omitted if none).") Optional<String> castItem,
        @Doc("Cast display name (omitted if none).") Optional<String> castName,
        @Doc("True if the cast item is consumed during casting.") boolean consumeCast,
        @Doc("Cooling delay in ticks.") int coolTime) {}

    public record MeltingInfo(
        @Doc("Meltable item id@meta.") String item,
        @Doc("Display name of the item.") String name,
        @Doc("Output molten fluid id.") String fluidId,
        @Doc("Output fluid display name.") String fluidName,
        @Doc("Output amount in mB.") int amountMb,
        @Doc("Required melting temperature.") int temperature) {}

    public record AlloyInfo(
        @Doc("Result alloy fluid id.") String resultFluid,
        @Doc("Result alloy display name.") String resultName,
        @Doc("Result output amount per batch in mB.") int resultAmountMb,
        @Doc("Required mixer fluids formatted as fluidId (amount mB).") List<String> inputs) {}

    public record ActionResult(
        @Doc("True if the operation succeeded.") boolean accepted,
        @Doc("Items placed, taken, or containers returned.") List<String> items,
        @Doc("Fluid id selected, poured, or filled (if applicable).") Optional<String> fluidId,
        @Doc("Current faucet active state (for pour operations).") Optional<Boolean> faucetActive,
        @Doc("Updated casting block status (for cast/pour/take_casting).") Optional<CastingStatus> casting,
        @Doc("Updated lava tank status (for fill_fuel).") Optional<TankInfo> tank,
        @Doc("Count of items moved, pours triggered, or mB filled.") int amount) {}

    public record SmelteryBrief(
        @Doc("Number of occupied input slots.") int occupiedSlots,
        @Doc("Total input slot capacity.") int totalSlots,
        @Doc("Total molten liquid stored in mB.") int liquidMb,
        @Doc("Total molten liquid capacity in mB.") int liquidCapacityMb,
        @Doc("Bottom fluid id ready to drain (omitted if empty).") Optional<String> selectedFluid,
        @Doc("Ordered list of molten fluids in the smeltery (index 0 pours first).") List<FluidEntry> fluids,
        @Doc("Active fuel amount in mB.") int fuelMb) {

        static SmelteryBrief of(SmelteryStatus s) {
            return new SmelteryBrief(
                s.occupiedSlots(), s.totalSlots(), s.liquidMb(), s.liquidCapacityMb(),
                s.selectedFluid(), s.fluids(), s.fuelMb());
        }
    }

    public record SmelteryItemResult(
        @Doc("Number of items moved.") int moved,
        @Doc("Items inserted or extracted.") List<String> items,
        @Doc("Compact smeltery summary (call tconstruct.inspect_smeltery for full slot/drain/faucet details).") SmelteryBrief smeltery) {}

    public record BuildToolResult(
        @Doc("Crafted item id@meta.") String item,
        @Doc("Localized display name of the crafted item.") String name,
        @Doc("Parsed Tinkers tool stats if the output carries InfiTool data.") Optional<ToolDetails> details) {}

    // ---- inspect_tool ----

    public record InspectArgs(
        @Doc("The Tinkers tool to inspect (item id or inventory entry).")
        @Omitted("inspect the item in your main hand")
        @Positional Optional<StackRef> item) {}

    @Fn("Inspect a Tinkers' Construct tool in full: real durability, broken state, reinforced level, harvest level, mining speed, attack damage, part materials, and modifiers.")
    @Example("local t = tconstruct.inspect_tool()\nprint(t.name, t.durability_remaining, t.durability_max)")
    @Example("tconstruct.inspect_tool(\"TConstruct:hammer\")")
    public static ToolDetails inspectTool(ServerCall call, InspectArgs args) {
        NumenPlayer her = call.her();
        ItemStack stack;
        if (args.item().isPresent()) {
            Stacks.Which which = args.item().get().in(her.inventory);
            Stacks.Pick pick = Stacks.pick(her.inventory, which).orElseThrow(
                () -> new ApiError(ErrorKind.NOT_FOUND, "you do not carry " + McRegistries.itemId(which.item()), null));
            stack = her.inventory.mainInventory[pick.slot()];
        } else {
            stack = her.getHeldItem();
        }
        NBTTagCompound infi = TConstructDescribers.infiTool(stack);
        if (infi == null) {
            String got = Stacks.isEmpty(stack) ? "empty hand" : McRegistries.itemId(stack.getItem());
            throw new ApiError(ErrorKind.BAD_ARGUMENT, got + " is not a Tinkers' Construct tool with InfiTool data", null);
        }
        return readToolDetails(stack, infi);
    }

    private static ToolDetails readToolDetails(ItemStack stack, NBTTagCompound infi) {
        long max = infi.getInteger("TotalDurability");
        long used = Math.max(0L, max > 0L ? Math.min(infi.getInteger("Damage"), max) : infi.getInteger("Damage"));
        long remaining = Math.max(0L, max - used);
        boolean broken = infi.getBoolean("Broken");
        int reinforced = infi.getInteger("Unbreaking");
        boolean unbreakable = reinforced >= 10;
        int harvestLevel = infi.getInteger("HarvestLevel");
        double miningSpeed = Math.round(infi.getInteger("MiningSpeed")) / 100.0;
        int attack = infi.getInteger("Attack");
        int modifiersLeft = infi.getInteger("Modifiers");

        Map<String, String> materials = new LinkedHashMap<>();
        for (String key : MATERIAL_KEYS) {
            if (!infi.hasKey(key)) {
                continue;
            }
            int matId = infi.getInteger(key);
            ToolMaterial mat = TConstructRegistry.getMaterial(matId);
            String label = mat != null ? mat.localizedName() : ("id:" + matId);
            materials.put(key.toLowerCase(java.util.Locale.ROOT), label);
        }

        List<String> modifiers = new ArrayList<>();
        for (String modKey : MODIFIER_KEYS) {
            if (!infi.hasKey(modKey)) {
                continue;
            }
            byte tagType = infi.getTag(modKey).getId();
            if (tagType == 1) {
                if (infi.getBoolean(modKey)) {
                    modifiers.add(modKey);
                }
            } else if (tagType == 2 || tagType == 3 || tagType == 4) {
                long val = infi.getInteger(modKey);
                if (val > 0L) {
                    modifiers.add(modKey + ":" + val);
                }
            } else if (tagType == 11) {
                int[] arr = infi.getIntArray(modKey);
                if (arr != null && arr.length >= 2) {
                    modifiers.add(modKey + ":" + arr[0] + "/" + arr[1]);
                }
            }
        }

        Optional<String> ammo = Optional.empty();
        if (stack.getItem() instanceof IAmmo iAmmo) {
            int maxAmmo = iAmmo.getMaxAmmo(stack);
            if (maxAmmo > 0) {
                ammo = Optional.of(iAmmo.getAmmoCount(stack) + "/" + maxAmmo);
            }
        }
        long[] flux = TConstructDescribers.readFluxEnergy(stack.getTagCompound(), infi);
        return new ToolDetails(
            McRegistries.itemId(stack.getItem()),
            TConstructLookups.stripFormatting(stack.getDisplayName()),
            used,
            max,
            remaining,
            broken,
            unbreakable,
            reinforced,
            harvestLevel,
            miningSpeed,
            attack,
            modifiersLeft,
            materials,
            modifiers,
            ammo,
            flux != null ? Optional.of(flux[0]) : Optional.empty(),
            flux != null && flux[1] > 0L ? Optional.of(flux[1]) : Optional.empty());
    }

    // ---- scan_smelteries ----

    public record ScanSmelteriesArgs(
        @Doc("Spherical scan radius in loaded chunks (1-" + MAX_SCAN_RADIUS + ").")
        @Omitted("search " + DEFAULT_SCAN_RADIUS + " blocks around you")
        Optional<Integer> radius,
        @Doc("Maximum smelteries to return (1-" + MAX_SCAN_LIMIT + ").")
        @Omitted("return up to " + DEFAULT_SCAN_LIMIT + " smelteries")
        Optional<Integer> limit) {}

    public record ScanSmelteriesResult(
        @Doc("Total loaded smeltery controllers found within radius.") int total,
        @Doc("Distance-sorted smeltery snapshots.") List<SmelteryStatus> smelteries) {}

    @Fn("Scan loaded chunks around you for Tinkers' Construct smeltery controllers, returning each smeltery's fluids, slots, tanks, drains, and faucets.")
    @Example("local s = tconstruct.scan_smelteries({radius = 24})\nprint(s.total)")
    @SeeAlso({"tconstruct.inspect_smeltery", "tconstruct.select_fluid", "tconstruct.pour"})
    public static ScanSmelteriesResult scanSmelteries(ServerCall call, ScanSmelteriesArgs args) {
        int radius = TConstructLookups.normalizeRadius(args.radius(), DEFAULT_SCAN_RADIUS, MAX_SCAN_RADIUS);
        int limit = TConstructLookups.normalizeLimit(args.limit(), DEFAULT_SCAN_LIMIT, MAX_SCAN_LIMIT);
        double rSq = (double) radius * radius;

        NumenPlayer her = call.her();
        WorldServer world = her.getServerForPlayer();
        int cx0 = ((int) Math.floor(her.posX) - radius) >> 4;
        int cx1 = ((int) Math.floor(her.posX) + radius) >> 4;
        int cz0 = ((int) Math.floor(her.posZ) - radius) >> 4;
        int cz1 = ((int) Math.floor(her.posZ) + radius) >> 4;

        List<SmelteryStatus> found = new ArrayList<>();
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                if (!world.getChunkProvider().chunkExists(cx, cz)) {
                    continue;
                }
                Chunk chunk = world.getChunkFromChunkCoords(cx, cz);
                if (chunk == null || chunk.chunkTileEntityMap == null) {
                    continue;
                }
                for (Object obj : chunk.chunkTileEntityMap.values()) {
                    if (!(obj instanceof SmelteryLogic s)) {
                        continue;
                    }
                    double dx = s.xCoord + 0.5 - her.posX;
                    double dy = s.yCoord + 0.5 - her.posY;
                    double dz = s.zCoord + 0.5 - her.posZ;
                    if (dx * dx + dy * dy + dz * dz > rSq) {
                        continue;
                    }
                    found.add(TConstructLookups.snapshotSmeltery(
                        world, her, new BlockPos(s.xCoord, s.yCoord, s.zCoord), s));
                }
            }
        }
        found.sort(Comparator.comparingDouble(SmelteryStatus::distance));
        int total = found.size();
        if (found.size() > limit) {
            found = new ArrayList<>(found.subList(0, limit));
        }
        return new ScanSmelteriesResult(total, found);
    }

    // ---- inspect_smeltery ----

    public record PosArgs(@Doc("Block position of the Tinkers smeltery block (controller, drain, tank, faucet, or casting block).") BlockPos pos) {}

    @Fn("Inspect a Tinkers' Construct smeltery in full from its controller or any linked drain, tank, faucet, or casting block.")
    @Example("local st = tconstruct.inspect_smeltery({x = 0, y = 4, z = -6})\nprint(st.selected_fluid, st.fuel_mb)")
    @SeeAlso({"tconstruct.scan_smelteries", "tconstruct.select_fluid", "tconstruct.smelt"})
    public static SmelteryStatus inspectSmeltery(ServerCall call, PosArgs args) {
        WorldServer world = call.her().getServerForPlayer();
        ResolvedSmeltery resolved = TConstructLookups.resolveSmeltery(world, args.pos());
        return TConstructLookups.snapshotSmeltery(world, call.her(), resolved.pos(), resolved.logic());
    }

    // ---- inspect_casting ----

    public record CastingPosArgs(@Doc("Block position of the Tinkers casting table or casting basin.") BlockPos pos) {}

    @Fn("Inspect a Tinkers' Construct casting table or casting basin: cast slot, output slot, fluid inside, cooling progress, and faucet directly above.")
    @Example("local c = tconstruct.inspect_casting({x = 1, y = 4, z = -7})\nprint(c.kind, c.cast_item, c.output_item)")
    @SeeAlso({"tconstruct.put_cast", "tconstruct.pour", "tconstruct.take_casting"})
    public static CastingStatus inspectCasting(ServerCall call, CastingPosArgs args) {
        WorldServer world = call.her().getServerForPlayer();
        TileEntity te = world.getTileEntity(args.pos().x(), args.pos().y(), args.pos().z());
        if (!(te instanceof CastingBlockLogic c)) {
            throw new ApiError(
                ErrorKind.NOT_FOUND,
                "no Tinkers casting table or basin at " + args.pos().x() + "," + args.pos().y() + "," + args.pos().z(),
                null);
        }
        return TConstructLookups.snapshotCasting(world, call.her(), args.pos(), c);
    }

    // ---- casting_recipes ----

    public record CastingRecipesArgs(
        @Doc("Optional fluid query filter (e.g. iron, gold.molten).")
        @Omitted("match all fluids") Optional<String> fluid,
        @Doc("Optional output item id or display name filter.")
        @Omitted("match all outputs") Optional<String> output,
        @Doc("Optional cast item filter (use \"none\" for recipes without a cast).")
        @Omitted("match all casts") Optional<String> cast,
        @Doc("Recipe kind: all, table, or basin.")
        @Omitted("all") Optional<String> kind,
        @Doc("Maximum recipes to return (1-" + MAX_RECIPE_LIMIT + ").")
        @Omitted("return up to " + DEFAULT_RECIPE_LIMIT + " recipes") Optional<Integer> limit) {}

    @Fn("Query registered Tinkers' Construct table and basin casting recipes filtered by fluid, output, cast, or kind.")
    @Example("local rs = tconstruct.casting_recipes({fluid = \"iron\", kind = \"table\"})\nprint(#rs)")
    @SeeAlso({"tconstruct.melting_info", "tconstruct.alloys"})
    public static List<CastingRecipeInfo> castingRecipes(ServerCall call, CastingRecipesArgs args) {
        String kind = TConstructLookups.parseRecipeKind(args.kind());
        int limit = TConstructLookups.normalizeLimit(args.limit(), DEFAULT_RECIPE_LIMIT, MAX_RECIPE_LIMIT);
        return TConstructLookups.queryCastingRecipes(
            args.fluid().map(String::trim).filter(s -> !s.isEmpty()).orElse(null),
            args.output().map(String::trim).filter(s -> !s.isEmpty()).orElse(null),
            args.cast().map(String::trim).filter(s -> !s.isEmpty()).orElse(null),
            kind,
            limit);
    }

    // ---- melting_info ----

    public record MeltingArgs(
        @Doc("Item id/name or fluid id/name substring to look up.") String query,
        @Doc("Maximum entries to return (1-" + MAX_RECIPE_LIMIT + ").")
        @Omitted("return up to " + DEFAULT_RECIPE_LIMIT + " entries") Optional<Integer> limit) {}

    @Fn("Look up Tinkers' Construct smeltery melting recipes matching an item or molten fluid query.")
    @Example("local ms = tconstruct.melting_info(\"iron_ingot\")\nprint(ms[1].fluid_id, ms[1].amount_mb, ms[1].temperature)")
    @SeeAlso({"tconstruct.casting_recipes", "tconstruct.smelt"})
    public static List<MeltingInfo> meltingInfo(ServerCall call, MeltingArgs args) {
        int limit = TConstructLookups.normalizeLimit(args.limit(), DEFAULT_RECIPE_LIMIT, MAX_RECIPE_LIMIT);
        return TConstructLookups.queryMeltingInfo(args.query(), limit);
    }

    // ---- alloys ----

    public record AlloysArgs(
        @Doc("Optional fluid query matching either the alloy result or any input mixer fluid.")
        @Omitted("return all alloy recipes") Optional<String> fluid,
        @Doc("Maximum alloy recipes to return (1-" + MAX_RECIPE_LIMIT + ").")
        @Omitted("return up to " + DEFAULT_RECIPE_LIMIT + " alloys") Optional<Integer> limit) {}

    @Fn("Query Tinkers' Construct smeltery alloy mixing recipes (helps avoid accidentally alloying metals in the same smeltery).")
    @Example("local al = tconstruct.alloys({fluid = \"copper\"})\nprint(#al)")
    @SeeAlso({"tconstruct.select_fluid", "tconstruct.casting_recipes"})
    public static List<AlloyInfo> alloys(ServerCall call, AlloysArgs args) {
        int limit = TConstructLookups.normalizeLimit(args.limit(), DEFAULT_RECIPE_LIMIT, MAX_RECIPE_LIMIT);
        return TConstructLookups.queryAlloys(
            args.fluid().map(String::trim).filter(s -> !s.isEmpty()).orElse(null),
            limit);
    }

    // ---- select_fluid ----

    public record SelectFluidArgs(
        @Doc("Position of the smeltery controller or any linked drain, tank, faucet, or casting block.") BlockPos pos,
        @Doc("Target molten fluid id or short name (e.g. \"gold.molten\", \"iron\", \"gold\").") String fluid,
        @Doc("If true, move the fluid to the top/end instead of the bottom drain slot (index 0).")
        @Omitted("false (move to bottom drain slot so faucets pour it first)") Optional<Boolean> toTop) {}

    @Fn("Walk to the Tinkers smeltery controller, open it, and reorder the requested molten fluid to the bottom drain slot (index 0) so faucets pour it next.")
    @Example("tconstruct.select_fluid({x = 0, y = 4, z = -6}, \"gold.molten\")")
    @Example("tconstruct.select_fluid({x = 0, y = 4, z = -6}, \"iron\", {to_top = false})")
    @Note("Works identically to clicking a fluid bar inside the Smeltery GUI (SmelteryLogic.reorderFluid).")
    @SeeAlso({"tconstruct.inspect_smeltery", "tconstruct.pour"})
    public static Pending<SmelteryStatus> selectFluid(ServerCall call, SelectFluidArgs args) {
        WorldServer world = call.her().getServerForPlayer();
        ResolvedSmeltery resolved = TConstructLookups.resolveSmeltery(world, args.pos());
        BlockPos ctrlPos = resolved.pos();
        boolean toTop = args.toTop().orElse(false);

        AtomicReference<SmelteryStatus> resRef = new AtomicReference<>();
        Deed deed = new Deed((menu, her) -> {
            WorldServer liveWorld = her.getServerForPlayer();
            if (!(liveWorld.getTileEntity(ctrlPos.x(), ctrlPos.y(), ctrlPos.z()) instanceof SmelteryLogic smeltery)) {
                throw new ApiError(ErrorKind.NOT_FOUND, "smeltery controller disappeared at " + ctrlPos, null);
            }
            if (!smeltery.validStructure) {
                throw new ApiError(ErrorKind.FAILED, "smeltery at " + ctrlPos + " is not a valid multiblock", null);
            }
            FluidStack matched = TConstructLookups.findMatchingFluid(smeltery.moltenMetal, args.fluid());
            smeltery.reorderFluid(matched.getFluidID(), toTop);
            smeltery.markDirty();
            liveWorld.markBlockForUpdate(ctrlPos.x(), ctrlPos.y(), ctrlPos.z());
            menu.detectAndSendChanges();
            SmelteryStatus snap = TConstructLookups.snapshotSmeltery(liveWorld, her, ctrlPos, smeltery);
            resRef.set(snap);
            String fid = TConstructLookups.fluidIdOf(matched);
            return "moved " + fid + (toTop ? " to top" : " to bottom drain slot (index 0)");
        });
        return Stations.at(call, ctrlPos, SmelteryContainer.class, "Tinkers smeltery", List.of(deed), resRef::get);
    }

    // ---- smelt ----

    public record SmeltArgs(
        @Doc("Position of the smeltery controller or any linked smeltery block.") BlockPos pos,
        @Doc("Item id or inventory entry to insert for melting.") StackRef item,
        @Doc("Number of items to insert (1-" + MAX_COUNT + ", one item per smeltery slot).")
        @Omitted("insert 1 item") Optional<Integer> count) {}

    @Fn("Walk to the Tinkers smeltery controller, verify the item is meltable, and insert up to count items (1 per empty smeltery slot) for melting.")
    @Example("tconstruct.smelt({x = 0, y = 4, z = -6}, \"minecraft:iron_ingot\", {count = 10})")
    @SeeAlso({"tconstruct.inspect_smeltery", "tconstruct.melting_info", "tconstruct.take_smeltery_items"})
    public static Pending<SmelteryItemResult> smelt(ServerCall call, SmeltArgs args) {
        int count = TConstructLookups.normalizeCount(args.count(), 1, MAX_COUNT);
        NumenPlayer herInit = call.her();
        WorldServer worldInit = herInit.getServerForPlayer();
        ResolvedSmeltery resolved = TConstructLookups.resolveSmeltery(worldInit, args.pos());
        BlockPos ctrlPos = resolved.pos();
        Stacks.Which which = args.item().in(herInit.inventory);

        Stacks.Pick initialPick = Stacks.pick(herInit.inventory, which).orElseThrow(
            () -> new ApiError(ErrorKind.NO_MATERIAL, "you do not carry " + McRegistries.itemId(which.item()), null));
        ItemStack probe = herInit.inventory.mainInventory[initialPick.slot()].copy();
        probe.stackSize = 1;
        if (Smeltery.getSmelteryResult(probe) == null) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                McRegistries.itemKeyAlwaysMeta(probe) + " cannot be melted in a Tinkers smeltery",
                null);
        }

        AtomicReference<SmelteryItemResult> resRef = new AtomicReference<>();
        Deed deed = new Deed((menu, her) -> {
            WorldServer liveWorld = her.getServerForPlayer();
            if (!(liveWorld.getTileEntity(ctrlPos.x(), ctrlPos.y(), ctrlPos.z()) instanceof SmelteryLogic smeltery)) {
                throw new ApiError(ErrorKind.NOT_FOUND, "smeltery controller disappeared at " + ctrlPos, null);
            }
            if (!smeltery.validStructure) {
                throw new ApiError(ErrorKind.FAILED, "smeltery at " + ctrlPos + " is not a valid multiblock", null);
            }
            int moved = 0;
            List<String> inserted = new ArrayList<>();
            int size = smeltery.getSizeInventory();
            for (int i = 0; i < count; i++) {
                Optional<Stacks.Pick> pickOpt = Stacks.pick(her.inventory, which);
                if (pickOpt.isEmpty()) {
                    break;
                }
                int emptySlot = -1;
                for (int s = 0; s < size; s++) {
                    if (Stacks.isEmpty(smeltery.getStackInSlot(s))) {
                        emptySlot = s;
                        break;
                    }
                }
                if (emptySlot < 0) {
                    break;
                }
                int invSlot = pickOpt.get().slot();
                ItemStack stack = her.inventory.mainInventory[invSlot];
                ItemStack one = stack.copy();
                one.stackSize = 1;
                if (Smeltery.getSmelteryResult(one) == null) {
                    break;
                }
                smeltery.setInventorySlotContents(emptySlot, one);
                if (stack.stackSize <= 1) {
                    her.inventory.mainInventory[invSlot] = null;
                } else {
                    stack.stackSize--;
                }
                inserted.add(McRegistries.itemKeyAlwaysMeta(one));
                moved++;
            }
            if (moved == 0) {
                throw new ApiError(ErrorKind.FAILED, "no items could be inserted (smeltery full or out of matching items)", null);
            }
            smeltery.markDirty();
            liveWorld.markBlockForUpdate(ctrlPos.x(), ctrlPos.y(), ctrlPos.z());
            menu.detectAndSendChanges();
            her.inventory.markDirty();
            SmelteryStatus snap = TConstructLookups.snapshotSmeltery(liveWorld, her, ctrlPos, smeltery);
            resRef.set(new SmelteryItemResult(moved, inserted, SmelteryBrief.of(snap)));
            return "inserted " + moved + " item(s) into smeltery for melting";
        });
        return Stations.at(call, ctrlPos, SmelteryContainer.class, "Tinkers smeltery", List.of(deed), resRef::get);
    }

    // ---- take_smeltery_items ----

    public record TakeSmelteryItemsArgs(
        @Doc("Position of the smeltery controller or any linked smeltery block.") BlockPos pos,
        @Doc("Optional item filter; omit to extract any unmelted items.")
        @Omitted("extract any unmelted items") Optional<StackRef> item,
        @Doc("Maximum number of items to extract (1-" + MAX_COUNT + ").")
        @Omitted("extract all matching items (up to " + MAX_COUNT + ")") Optional<Integer> count) {}

    @Fn("Walk to the Tinkers smeltery controller and extract unmelted items back into your inventory.")
    @Example("tconstruct.take_smeltery_items({x = 0, y = 4, z = -6}, {item = \"minecraft:iron_ingot\", count = 1})")
    @SeeAlso({"tconstruct.smelt", "tconstruct.inspect_smeltery"})
    public static Pending<SmelteryItemResult> takeSmelteryItems(ServerCall call, TakeSmelteryItemsArgs args) {
        int limit = TConstructLookups.normalizeCount(args.count(), MAX_COUNT, MAX_COUNT);
        WorldServer worldInit = call.her().getServerForPlayer();
        ResolvedSmeltery resolved = TConstructLookups.resolveSmeltery(worldInit, args.pos());
        BlockPos ctrlPos = resolved.pos();
        Stacks.Which filter = args.item().map(ref -> ref.in(call.her().inventory)).orElse(null);

        AtomicReference<SmelteryItemResult> resRef = new AtomicReference<>();
        Deed deed = new Deed((menu, her) -> {
            WorldServer liveWorld = her.getServerForPlayer();
            if (!(liveWorld.getTileEntity(ctrlPos.x(), ctrlPos.y(), ctrlPos.z()) instanceof SmelteryLogic smeltery)) {
                throw new ApiError(ErrorKind.NOT_FOUND, "smeltery controller disappeared at " + ctrlPos, null);
            }
            int moved = 0;
            List<String> taken = new ArrayList<>();
            int size = smeltery.getSizeInventory();
            for (int s = 0; s < size && moved < limit; s++) {
                ItemStack st = smeltery.getStackInSlot(s);
                if (Stacks.isEmpty(st)) {
                    continue;
                }
                if (filter != null && !filter.matches(st)) {
                    continue;
                }
                ItemStack copy = st.copy();
                int give = Math.min(copy.stackSize, limit - moved);
                ItemStack moving = copy.copy();
                moving.stackSize = give;
                if (!her.inventory.addItemStackToInventory(moving)) {
                    break;
                }
                int takenNow = give - moving.stackSize;
                if (takenNow <= 0) {
                    break;
                }
                if (takenNow >= st.stackSize) {
                    smeltery.setInventorySlotContents(s, null);
                } else {
                    st.stackSize -= takenNow;
                    smeltery.setInventorySlotContents(s, st);
                }
                taken.add(McRegistries.itemKeyAlwaysMeta(copy) + " x" + takenNow);
                moved += takenNow;
            }
            if (moved == 0) {
                throw new ApiError(ErrorKind.NOT_FOUND, "no matching unmelted items in smeltery at " + ctrlPos, null);
            }
            smeltery.markDirty();
            liveWorld.markBlockForUpdate(ctrlPos.x(), ctrlPos.y(), ctrlPos.z());
            menu.detectAndSendChanges();
            her.inventory.markDirty();
            SmelteryStatus snap = TConstructLookups.snapshotSmeltery(liveWorld, her, ctrlPos, smeltery);
            resRef.set(new SmelteryItemResult(moved, taken, SmelteryBrief.of(snap)));
            return "extracted " + moved + " item(s) from smeltery";
        });
        return Stations.at(call, ctrlPos, SmelteryContainer.class, "Tinkers smeltery", List.of(deed), resRef::get);
    }

    // ---- put_cast ----

    public record PutCastArgs(
        @Doc("Block position of the casting table or casting basin.") BlockPos pos,
        @Doc("Cast or input item to place in slot 0 (e.g. \"TConstruct:metalPattern@0\").") StackRef item) {}

    @Fn("Walk to a Tinkers casting table or basin and place a cast or input item into slot 0 (idempotent if the same cast is already in place).")
    @Example("tconstruct.put_cast({x = 1, y = 4, z = -7}, \"TConstruct:metalPattern@0\")")
    @SeeAlso({"tconstruct.pour", "tconstruct.take_casting", "tconstruct.inspect_casting"})
    public static Pending<ActionResult> putCast(ServerCall call, PutCastArgs args) {
        Stacks.Which which = args.item().in(call.her().inventory);
        return call.sync(new TConstructActionTaskRecord(
            call, ActionKind.PUT_CAST, args.pos(), which, "output", null, false, false, 1));
    }

    // ---- pour ----

    public record PourArgs(
        @Doc("Block position of the seared faucet or the casting table/basin directly below it.") BlockPos pos,
        @Doc("Optional molten fluid id or short name to move to the bottom drain slot before pouring (e.g. \"gold.molten\", \"iron\").")
        @Omitted("pour whichever fluid is currently at the bottom of the smeltery") Optional<String> fluid,
        @Doc("Whether to wait until pouring and casting cooling finish.")
        @Omitted("false (return immediately after activating the faucet)") Optional<Boolean> waitDone,
        @Doc("If true, stop an active faucet instead of starting a pour.")
        @Omitted("false") Optional<Boolean> stop) {}

    @Fn("Activate (or stop) a Tinkers seared faucet to pour molten metal into the block below. Optionally selects the target molten fluid first and waits for cooling to complete.")
    @Example("tconstruct.pour({x = 1, y = 4, z = -7}, {fluid = \"gold.molten\", wait_done = true})")
    @Example("tconstruct.pour({x = 3, y = 4, z = -7}, {fluid = \"iron\", wait_done = true})")
    @Note("Does not toggle off an already pouring faucet when stop is false. When wait_done = true, aborts clearly if the smeltery runs short of the requested fluid.")
    @SeeAlso({"tconstruct.select_fluid", "tconstruct.put_cast", "tconstruct.take_casting"})
    public static Pending<ActionResult> pour(ServerCall call, PourArgs args) {
        String fluidQuery = args.fluid().map(String::trim).filter(s -> !s.isEmpty()).orElse(null);
        boolean waitPour = args.waitDone().orElse(false);
        boolean stopPour = args.stop().orElse(false);
        if (stopPour && waitPour) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "cannot combine stop = true with wait_done = true", null);
        }
        return call.sync(new TConstructActionTaskRecord(
            call, ActionKind.POUR, args.pos(), null, "output", fluidQuery, waitPour, stopPour, 1));
    }

    // ---- take_casting ----

    public record TakeCastingArgs(
        @Doc("Block position of the casting table or casting basin.") BlockPos pos,
        @Doc("What to remove: output (default, keeps cast in slot 0), cast (requires output empty), or all.")
        @Omitted("output") Optional<String> kind) {}

    @Fn("Take finished output (preserving the cast in slot 0 by default), remove the cast, or empty both slots of a Tinkers casting table or basin.")
    @Example("tconstruct.take_casting({x = 1, y = 4, z = -7}, {kind = \"output\"})")
    @Example("tconstruct.take_casting({x = 1, y = 4, z = -7}, {kind = \"cast\"})")
    @SeeAlso({"tconstruct.put_cast", "tconstruct.pour", "tconstruct.inspect_casting"})
    public static Pending<ActionResult> takeCasting(ServerCall call, TakeCastingArgs args) {
        String takeKind = TConstructLookups.parseTakeCastingKind(args.kind());
        return call.sync(new TConstructActionTaskRecord(
            call, ActionKind.TAKE_CASTING, args.pos(), null, takeKind, null, false, false, 1));
    }

    // ---- fill_fuel ----

    public record FillFuelArgs(
        @Doc("Block position of a seared lava tank or the smeltery controller linked to it.") BlockPos pos,
        @Doc("Filled fuel fluid container item (e.g. \"minecraft:lava_bucket\").") StackRef item,
        @Doc("Maximum number of containers to pour into the tank (1-" + MAX_COUNT + ").")
        @Omitted("pour 1 container") Optional<Integer> count) {}

    @Fn("Walk to a Tinkers seared lava tank (or auto-pick an unfilled tank on the smeltery) and fill it with a valid smeltery fuel container, returning empty containers.")
    @Example("tconstruct.fill_fuel({x = 0, y = 4, z = -6}, \"minecraft:lava_bucket\", {count = 2})")
    @SeeAlso({"tconstruct.inspect_smeltery"})
    public static Pending<ActionResult> fillFuel(ServerCall call, FillFuelArgs args) {
        int count = TConstructLookups.normalizeCount(args.count(), 1, MAX_COUNT);
        Stacks.Which which = args.item().in(call.her().inventory);
        return call.sync(new TConstructActionTaskRecord(
            call, ActionKind.FILL_FUEL, args.pos(), which, "output", null, false, false, count));
    }

    // ---- build_tool ----

    public record BuildToolArgs(
        @Doc("Block position of the Tinkers Tool Station or Tool Forge.") BlockPos pos,
        @Doc("Tool parts to assemble (2-3 parts for Tool Station, 2-4 parts for Tool Forge).") List<StackRef> parts,
        @Doc("Optional custom name for the crafted tool.")
        @Omitted("use the default Tinkers tool name") Optional<String> name) {}

    @Fn("Walk to a Tinkers Tool Station or Tool Forge and assemble a tool from parts in your inventory (automatically tries valid slot orders).")
    @Example("tconstruct.build_tool({x = 2, y = 4, z = -3}, {\"TConstruct:pickaxeHead@14\", \"TConstruct:binding@14\", \"TConstruct:toolRod@14\"})")
    @SeeAlso({"tconstruct.inspect_tool", "tconstruct.put_cast", "tconstruct.pour"})
    public static Pending<BuildToolResult> buildTool(ServerCall call, BuildToolArgs args) {
        if (args.parts() == null || args.parts().size() < 2 || args.parts().size() > 4) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "parts must contain 2 to 3 items for a Tool Station (or 2 to 4 for a Tool Forge)",
                null);
        }
        NumenPlayer herInit = call.her();
        List<Stacks.Which> filters = new ArrayList<>(args.parts().size());
        for (StackRef ref : args.parts()) {
            if (ref == null) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "parts entries must not be null", null);
            }
            filters.add(ref.in(herInit.inventory));
        }
        String customName = args.name().map(String::trim).orElse("");
        BlockPos stationPos = args.pos().immutable();
        AtomicReference<BuildToolResult> resRef = new AtomicReference<>();

        Deed deed = new Deed((menu, her) -> {
            WorldServer liveWorld = her.getServerForPlayer();
            if (!(liveWorld.getTileEntity(stationPos.x(), stationPos.y(), stationPos.z()) instanceof ToolStationLogic logic)) {
                throw new ApiError(ErrorKind.NOT_FOUND, "no Tinkers tool station or tool forge at " + stationPos, null);
            }
            int inputSlots = (logic instanceof ToolForgeLogic) ? 4 : Math.min(3, logic.getSizeInventory() - 1);
            if (filters.size() > inputSlots) {
                throw new ApiError(
                    ErrorKind.BAD_ARGUMENT,
                    "station at " + stationPos + " supports at most " + inputSlots + " input parts, got " + filters.size(),
                    null);
            }
            for (int s = 1; s <= inputSlots; s++) {
                if (!Stacks.isEmpty(logic.getStackInSlot(s))) {
                    throw new ApiError(
                        ErrorKind.FAILED,
                        "tool station input slot " + s + " is not empty at " + stationPos,
                        null);
                }
            }

            List<ItemStack> taken = new ArrayList<>(filters.size());
            for (Stacks.Which which : filters) {
                Optional<Stacks.Pick> pickOpt = Stacks.pick(her.inventory, which);
                if (pickOpt.isEmpty()) {
                    for (ItemStack back : taken) {
                        returnToInventory(her, back);
                    }
                    her.inventory.markDirty();
                    menu.detectAndSendChanges();
                    throw new ApiError(
                        ErrorKind.NO_MATERIAL,
                        "you do not carry matching " + McRegistries.itemId(which.item()),
                        null);
                }
                int slot = pickOpt.get().slot();
                ItemStack stack = her.inventory.mainInventory[slot];
                ItemStack one = stack.copy();
                one.stackSize = 1;
                if (stack.stackSize <= 1) {
                    her.inventory.mainInventory[slot] = null;
                } else {
                    stack.stackSize--;
                }
                taken.add(one);
            }

            List<int[]> perms = generateIndexPermutations(taken.size());
            boolean matched = false;
            for (int[] perm : perms) {
                for (int s = 1; s <= inputSlots; s++) {
                    logic.setInventorySlotContents(s, null);
                }
                for (int i = 0; i < perm.length; i++) {
                    logic.setInventorySlotContents(i + 1, taken.get(perm[i]).copy());
                }
                logic.setToolname(customName);
                logic.buildTool(customName);
                if (!Stacks.isEmpty(logic.getStackInSlot(0))) {
                    matched = true;
                    break;
                }
            }

            if (!matched) {
                for (int s = 1; s <= inputSlots; s++) {
                    logic.setInventorySlotContents(s, null);
                }
                logic.setToolname("");
                logic.markDirty();
                for (ItemStack back : taken) {
                    returnToInventory(her, back);
                }
                her.inventory.markDirty();
                menu.detectAndSendChanges();
                throw new ApiError(
                    ErrorKind.FAILED,
                    "no valid Tinkers tool recipe matched those parts at " + stationPos,
                    null);
            }

            ItemStack expected = logic.getStackInSlot(0).copy();
            ItemStack[] beforeInv = snapshotInventory(her.inventory.mainInventory);
            int[] beforeInputCounts = new int[inputSlots + 1];
            for (int s = 1; s <= inputSlots; s++) {
                ItemStack st = logic.getStackInSlot(s);
                beforeInputCounts[s] = Stacks.isEmpty(st) ? 0 : st.stackSize;
            }

            menu.slotClick(0, 0, 1, her);

            boolean anyConsumed = false;
            for (int s = 1; s <= inputSlots; s++) {
                ItemStack st = logic.getStackInSlot(s);
                int now = Stacks.isEmpty(st) ? 0 : st.stackSize;
                if (now < beforeInputCounts[s]) {
                    anyConsumed = true;
                }
            }
            ItemStack crafted = findNewInventoryStack(beforeInv, her.inventory.mainInventory);
            if (crafted == null && !Stacks.isEmpty(her.inventory.getItemStack())) {
                ItemStack cursor = her.inventory.getItemStack();
                her.inventory.setItemStack(null);
                crafted = cursor.copy();
                returnToInventory(her, cursor);
            }

            for (int s = 1; s <= inputSlots; s++) {
                ItemStack leftover = logic.getStackInSlot(s);
                if (!Stacks.isEmpty(leftover)) {
                    logic.setInventorySlotContents(s, null);
                    returnToInventory(her, leftover);
                }
            }
            logic.setToolname("");
            logic.markDirty();
            liveWorld.markBlockForUpdate(stationPos.x(), stationPos.y(), stationPos.z());
            her.inventory.markDirty();
            menu.detectAndSendChanges();

            if (crafted == null || !anyConsumed) {
                throw new ApiError(
                    ErrorKind.FAILED,
                    "tool station crafting failed to move " + McRegistries.itemKeyAlwaysMeta(expected)
                        + " into inventory (consumed=" + anyConsumed + ", inventory may be full)",
                    null);
            }

            NBTTagCompound infi = TConstructDescribers.infiTool(crafted);
            Optional<ToolDetails> details = infi != null ? Optional.of(readToolDetails(crafted, infi)) : Optional.empty();
            resRef.set(new BuildToolResult(
                McRegistries.itemKeyAlwaysMeta(crafted),
                TConstructLookups.stripFormatting(crafted.getDisplayName()),
                details));
            return "crafted " + McRegistries.itemKeyAlwaysMeta(crafted) + " at " + stationPos;
        });
        return Stations.at(call, stationPos, ToolStationContainer.class, "Tinkers tool station", List.of(deed), resRef::get);
    }

    private static void returnToInventory(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return;
        }
        ItemStack copy = stack.copy();
        if (!her.inventory.addItemStackToInventory(copy) && copy.stackSize > 0) {
            her.dropPlayerItemWithRandomChoice(copy, false);
        }
    }

    private static ItemStack[] snapshotInventory(ItemStack[] inv) {
        ItemStack[] snap = new ItemStack[inv.length];
        for (int i = 0; i < inv.length; i++) {
            snap[i] = Stacks.isEmpty(inv[i]) ? null : inv[i].copy();
        }
        return snap;
    }

    private static ItemStack findNewInventoryStack(ItemStack[] before, ItemStack[] after) {
        for (int i = 0; i < after.length; i++) {
            ItemStack now = after[i];
            if (Stacks.isEmpty(now)) {
                continue;
            }
            ItemStack prev = i < before.length ? before[i] : null;
            if (Stacks.isEmpty(prev)) {
                return now.copy();
            }
            if (!ItemStack.areItemStacksEqual(prev, now) && now.stackSize >= prev.stackSize) {
                return now.copy();
            }
        }
        return null;
    }

    private static List<int[]> generateIndexPermutations(int n) {
        List<int[]> out = new ArrayList<>();
        int[] arr = new int[n];
        for (int i = 0; i < n; i++) {
            arr[i] = i;
        }
        permuteIndices(arr, 0, out);
        return out;
    }

    private static void permuteIndices(int[] arr, int idx, List<int[]> out) {
        if (idx == arr.length) {
            out.add(arr.clone());
            return;
        }
        for (int i = idx; i < arr.length; i++) {
            int tmp = arr[idx];
            arr[idx] = arr[i];
            arr[i] = tmp;
            permuteIndices(arr, idx + 1, out);
            arr[i] = arr[idx];
            arr[idx] = tmp;
        }
    }
}
