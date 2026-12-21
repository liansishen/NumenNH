package com.liansishen.numen.plugins.forestry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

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
import com.liansishen.numen.api.sdk.SeeAlso;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.plugins.forestry.ForestryLookups.BeeSummary;
import com.liansishen.numen.plugins.forestry.ForestryLookups.HousingStatus;
import com.liansishen.numen.plugins.forestry.ForestryLookups.SpeciesHit;
import com.liansishen.numen.plugins.forestry.ForestryLookups.SpeciesInfo;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Deed;
import com.liansishen.numen.plugins.minecraft.tools.station.Stations;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import forestry.api.apiculture.BeeManager;
import forestry.api.apiculture.EnumBeeType;
import forestry.api.apiculture.IAlleleBeeSpecies;
import forestry.api.apiculture.IBee;
import forestry.api.apiculture.IBeeHousing;
import forestry.api.apiculture.IBeeHousingInventory;
import forestry.api.apiculture.IBeeRoot;
import forestry.api.apiculture.IHiveFrame;
import forestry.api.genetics.IBreedingTracker;
import forestry.apiculture.IApiary;
import forestry.apiculture.InventoryBeeHousing;
import forestry.apiculture.inventory.InventoryApiary;
import forestry.apiculture.items.ItemBeealyzer;
import forestry.apiculture.items.ItemRegistryApiculture;
import forestry.plugins.PluginApiculture;

/**
 * Forestry 养蜂 Lua API：蜂房/蜂箱检查与扫描、单步蜂种图鉴、严格反透视检查、真实消耗分析仪鉴定、放蜂/放框架/取产物。
 */
public final class ForestryApi {

    private static final int DEFAULT_SCAN_RADIUS = 16;
    private static final int MAX_SCAN_RADIUS = 48;
    private static final int DEFAULT_SCAN_LIMIT = 30;
    private static final int MAX_SCAN_LIMIT = 60;
    private static final int DEFAULT_SEARCH_LIMIT = 20;
    private static final int MAX_SEARCH_LIMIT = 40;
    private static final int INVENTORY_SLOTS = 36;

    private ForestryApi() {}

    // ---- inspect_housing ----

    public record PosArgs(@Doc("Block position of the Forestry bee housing.") BlockPos pos) {}

    @Fn("Inspect a Forestry bee housing (Apiary, Bee House, Alveary, or addon IBeeHousing) in full: climate, sky/light, progress, active error states, queen/drone (redacted if unanalyzed), products, and installed frames.")
    @Example("local h = forestry.inspect_housing({x = 10, y = 4, z = 20})\nprint(h.housing_type, h.progress_percent, #h.errors)")
    @SeeAlso({"forestry.scan_housings", "forestry.put_bee", "forestry.take_products"})
    public static HousingStatus inspectHousing(ServerCall call, PosArgs args) {
        WorldServer world = call.her().getServerForPlayer();
        TileEntity te = requireHousingTile(world, args.pos());
        return ForestryLookups.snapshotHousing(world, call.her(), args.pos(), te, (IBeeHousing) te);
    }

    // ---- scan_housings ----

    public record ScanHousingsArgs(
        @Doc("Spherical scan radius in loaded chunks (1-" + MAX_SCAN_RADIUS + ").")
        @Omitted("search " + DEFAULT_SCAN_RADIUS + " blocks around you")
        Optional<Integer> radius,
        @Doc("Filter: all, working, error, needs_bee, has_products, or ready_mate.")
        @Omitted("all") Optional<String> filter,
        @Doc("Maximum housings to return (1-" + MAX_SCAN_LIMIT + ").")
        @Omitted("return up to " + DEFAULT_SCAN_LIMIT + " housings")
        Optional<Integer> limit) {}

    public record ScanHousingsResult(
        @Doc("Total loaded bee housings within radius.") int total,
        @Doc("Housings currently working without blocking errors.") int working,
        @Doc("Housings reporting at least one error state.") int withErrors,
        @Doc("Assembled housings missing a queen/princess or waiting for a drone.") int needsBee,
        @Doc("Housings with at least one occupied product slot.") int withProducts,
        @Doc("Matching housings sorted by distance.") List<HousingStatus> housings) {}

    @Fn("Scan loaded chunks around you for Forestry bee housings with summary counts and distance-sorted status snapshots (unanalyzed bees remain redacted).")
    @Example("local s = forestry.scan_housings({radius = 16, filter = \"error\"})\nprint(s.total, s.with_errors)")
    @SeeAlso({"forestry.inspect_housing"})
    public static ScanHousingsResult scanHousings(ServerCall call, ScanHousingsArgs args) {
        int radius = ForestryLookups.normalizeRadius(args.radius(), DEFAULT_SCAN_RADIUS, MAX_SCAN_RADIUS);
        String filter = ForestryLookups.parseScanFilter(args.filter());
        int limit = ForestryLookups.normalizeLimit(args.limit(), DEFAULT_SCAN_LIMIT, MAX_SCAN_LIMIT);
        double rSq = (double) radius * radius;

        NumenPlayer her = call.her();
        WorldServer world = her.getServerForPlayer();
        int cx0 = ((int) Math.floor(her.posX) - radius) >> 4;
        int cx1 = ((int) Math.floor(her.posX) + radius) >> 4;
        int cz0 = ((int) Math.floor(her.posZ) - radius) >> 4;
        int cz1 = ((int) Math.floor(her.posZ) + radius) >> 4;

        int total = 0;
        int working = 0;
        int withErrors = 0;
        int needsBee = 0;
        int withProducts = 0;
        List<HousingStatus> matched = new ArrayList<>();

        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                if (!world.getChunkProvider().chunkExists(cx, cz)) {
                    continue;
                }
                Chunk chunk = world.getChunkFromChunkCoords(cx, cz);
                if (chunk == null || chunk.chunkTileEntityMap == null) {
                    continue;
                }
                for (Object raw : chunk.chunkTileEntityMap.values()) {
                    if (!(raw instanceof TileEntity te) || !(te instanceof IBeeHousing housing)) {
                        continue;
                    }
                    double dSq = her.getDistanceSq(te.xCoord + 0.5, te.yCoord + 0.5, te.zCoord + 0.5);
                    if (dSq > rSq) {
                        continue;
                    }
                    BlockPos pos = new BlockPos(te.xCoord, te.yCoord, te.zCoord);
                    HousingStatus st = ForestryLookups.snapshotHousing(world, her, pos, te, housing);
                    total++;
                    if (st.assembled() && st.canWork() && st.queen().isPresent()) {
                        working++;
                    }
                    if (!st.errors().isEmpty()) {
                        withErrors++;
                    }
                    if (ForestryLookups.matchesHousingFilter(st, "needs_bee")) {
                        needsBee++;
                    }
                    if (st.productSlotsUsed() > 0) {
                        withProducts++;
                    }
                    if (ForestryLookups.matchesHousingFilter(st, filter)) {
                        matched.add(st);
                    }
                }
            }
        }
        matched.sort(Comparator.comparingDouble(HousingStatus::distance));
        if (matched.size() > limit) {
            matched = matched.subList(0, limit);
        }
        return new ScanHousingsResult(total, working, withErrors, needsBee, withProducts, matched);
    }

    // ---- species_info ----

    public record SpeciesQueryArgs(
        @Doc("Bee species UID, short name, display name, or binomial.") String query,
        @Doc("Maximum mutations returned in each of direct_mutations_to / direct_mutations_from (1-100).")
        @Omitted("15") Optional<Integer> mutationLimit) {}

    @Fn("Look up single-step NEI-equivalent details for one public bee species: climate, default traits, products, specialties, direct parent mutations, and direct child mutations (no secret entries and no breeding tree solver).")
    @Example("local info = forestry.species_info(\"forestry.speciesCommon\")\nprint(info.name, info.total_mutations_to, info.total_mutations_from)")
    @SeeAlso({"forestry.search_species"})
    public static SpeciesInfo speciesInfo(ServerCall call, SpeciesQueryArgs args) {
        IAlleleBeeSpecies sp = ForestryLookups.findPublicSpecies(args.query());
        if (sp == null) {
            throw new ApiError(ErrorKind.NOT_FOUND, "no public bee species matching \"" + args.query() + "\"", null);
        }
        int mutLimit = args.mutationLimit().map(v -> Math.max(1, Math.min(v, 100))).orElse(15);
        return ForestryLookups.toSpeciesInfo(sp, mutLimit);
    }

    // ---- search_species ----

    public record SearchSpeciesArgs(
        @Doc("Search query matching UID, display name, binomial, or product/specialty item (empty lists first matches).") String query,
        @Doc("Maximum species to return (1-" + MAX_SEARCH_LIMIT + ").")
        @Omitted("return up to " + DEFAULT_SEARCH_LIMIT + " species")
        Optional<Integer> limit) {}

    public record SearchSpeciesResult(
        @Doc("Total matching public species.") int total,
        @Doc("Matched species entries.") List<SpeciesHit> species) {}

    @Fn("Search all public registered bee species (including addon bees registered via IBeeRoot) by UID, name, binomial, or product.")
    @Example("local res = forestry.search_species(\"common\", {limit = 10})\nprint(res.total)")
    @SeeAlso({"forestry.species_info"})
    public static SearchSpeciesResult searchSpecies(ServerCall call, SearchSpeciesArgs args) {
        int limit = ForestryLookups.normalizeLimit(args.limit(), DEFAULT_SEARCH_LIMIT, MAX_SEARCH_LIMIT);
        String rawQuery = args.query() == null ? "" : args.query().trim();
        String lower = rawQuery.toLowerCase(Locale.ROOT);

        record Ranked(int rank, IAlleleBeeSpecies sp) {}
        List<Ranked> ranked = new ArrayList<>();
        for (IAlleleBeeSpecies sp : ForestryLookups.allPublicSpecies()) {
            if (lower.isEmpty()) {
                ranked.add(new Ranked(0, sp));
                continue;
            }
            int rank = ForestryLookups.rankSpeciesQuery(
                rawQuery, sp.getUID(), ForestryLookups.speciesDisplayName(sp), sp.getBinomial());
            if (rank < 0 && ForestryLookups.matchesProductQuery(sp, lower)) {
                rank = 4;
            }
            if (rank >= 0) {
                ranked.add(new Ranked(rank, sp));
            }
        }
        ranked.sort(Comparator.comparingInt(Ranked::rank).thenComparing(r -> r.sp().getUID()));
        int total = ranked.size();
        List<SpeciesHit> hits = new ArrayList<>();
        for (int i = 0; i < Math.min(total, limit); i++) {
            hits.add(ForestryLookups.toSpeciesHit(ranked.get(i).sp()));
        }
        return new SearchSpeciesResult(total, hits);
    }

    // ---- list_bees ----

    public record ListBeesArgs(
        @Doc("Filter by bee caste: all, princess, drone, queen, or larvae.")
        @Omitted("all") Optional<String> beeType,
        @Doc("Filter by analysis state (true for analyzed only, false for unanalyzed only).")
        @Omitted("include both analyzed and unanalyzed bees") Optional<Boolean> analyzed,
        @Doc("Include active/inactive traits and mate for analyzed bees (never exposes hidden data on unanalyzed bees).")
        @Omitted("false") Optional<Boolean> includeTraits) {}

    public record InventoryBeeEntry(
        @Doc("Underlying inventory slot index (0-35).") int slot,
        @Doc("Item id[:meta].") String item,
        @Doc("Stack count in this slot.") int count,
        @Doc("Redacted bee summary (hidden genetics omitted when unanalyzed).") BeeSummary bee) {}

    public record ListBeesResult(
        @Doc("Total matching bee slots returned.") int total,
        @Doc("Count of unanalyzed bee slots among matched entries.") int unanalyzed,
        @Doc("Count of analyzed bee slots among matched entries.") int analyzed,
        @Doc("Matching bees with exact inventory slot indices.") List<InventoryBeeEntry> bees) {}

    @Fn("List all Forestry bees currently in your inventory (slots 0-35) with exact slot indices. Unanalyzed bees remain strictly redacted even when include_traits is true.")
    @Example("local res = forestry.list_bees({bee_type = \"princess\", analyzed = false})\nprint(res.total, res.unanalyzed)")
    @SeeAlso({"forestry.inspect_bee", "forestry.analyze_bee", "forestry.put_bee"})
    public static ListBeesResult listBees(ServerCall call, ListBeesArgs args) {
        String typeFilter = ForestryLookups.parseBeeTypeFilter(args.beeType());
        Optional<Boolean> analyzedFilter = args.analyzed();
        boolean includeTraits = args.includeTraits().orElse(false);

        ItemStack[] inv = call.her().inventory.mainInventory;
        List<InventoryBeeEntry> entries = new ArrayList<>();
        int unanalyzedCount = 0;
        int analyzedCount = 0;

        for (int i = 0; i < Math.min(INVENTORY_SLOTS, inv.length); i++) {
            ItemStack st = inv[i];
            if (Stacks.isEmpty(st)) {
                continue;
            }
            BeeSummary bee = ForestryLookups.describeBee(st, includeTraits);
            if (bee == null) {
                continue;
            }
            if (!"all".equals(typeFilter) && !typeFilter.equals(bee.beeType())) {
                continue;
            }
            if (analyzedFilter.isPresent() && analyzedFilter.get() != bee.analyzed()) {
                continue;
            }
            if (bee.analyzed()) {
                analyzedCount++;
            } else {
                unanalyzedCount++;
            }
            entries.add(new InventoryBeeEntry(i, McRegistries.itemKeyAlwaysMeta(st), st.stackSize, bee));
        }
        return new ListBeesResult(entries.size(), unanalyzedCount, analyzedCount, entries);
    }

    // ---- inspect_bee ----

    public record SlotArgs(@Doc("Inventory slot index (0-35) holding a bee.") int slot) {}

    public record InspectBeeResult(
        @Doc("Inventory slot index inspected.") int slot,
        @Doc("Item id[:meta].") String item,
        @Doc("Stack count in this slot.") int count,
        @Doc("Redacted bee summary (full active/inactive traits and mate only when analyzed).") BeeSummary bee) {}

    @Fn("Inspect one bee in your inventory slot (0-35). Unanalyzed bees hide secondary species, purity, generation, traits, and mate.")
    @Example("local b = forestry.inspect_bee(0)\nprint(b.bee.species_id, b.bee.analyzed)")
    @SeeAlso({"forestry.analyze_bee", "forestry.put_bee"})
    public static InspectBeeResult inspectBee(ServerCall call, SlotArgs args) {
        int slot = ForestryLookups.normalizeInventorySlot(args.slot());
        ItemStack stack = call.her().inventory.mainInventory[slot];
        if (Stacks.isEmpty(stack)) {
            throw new ApiError(ErrorKind.NOT_FOUND, "inventory slot " + slot + " is empty", null);
        }
        BeeSummary bee = ForestryLookups.describeBee(stack, true);
        if (bee == null) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "inventory slot " + slot + " does not hold a Forestry bee", null);
        }
        return new InspectBeeResult(slot, McRegistries.itemKeyAlwaysMeta(stack), stack.stackSize, bee);
    }

    // ---- analyze_bee ----

    public record AnalyzeBeeArgs(
        @Doc("Inventory slot index (0-35) of the bee to analyze.")
        @Omitted("pick the first unanalyzed bee in your inventory")
        Optional<Integer> slot,
        @Doc("Honey fuel preference: auto, honey_drop, or honeydew.")
        @Omitted("auto") Optional<String> fuel) {}

    public record AnalyzeBeeResult(
        @Doc("Inventory slot holding the analyzed bee (if a stacked drone was split, points to the analyzed single drone).") int slot,
        @Doc("True if the bee was already analyzed (no fuel consumed).") boolean alreadyAnalyzed,
        @Doc("Fuel item id[:meta] consumed (empty if already analyzed).") Optional<String> fuelUsed,
        @Doc("Full analyzed bee summary including active/inactive traits and queen mate.") BeeSummary bee) {}

    @Fn("Analyze a bee in your inventory using a carried Forestry:beealyzer. Consumes 1 Forestry:honeyDrop or Forestry:honeydew per unanalyzed bee (stacked drones are split to 1 bee per honey drop).")
    @Note("Requires Forestry:beealyzer plus at least 1 Forestry:honeyDrop or Forestry:honeydew in your inventory.")
    @Example("local res = forestry.analyze_bee({slot = 0})\nprint(res.bee.pure_species, res.fuel_used)")
    @SeeAlso({"forestry.inspect_bee", "forestry.put_bee"})
    public static AnalyzeBeeResult analyzeBee(ServerCall call, AnalyzeBeeArgs args) {
        NumenPlayer her = call.her();
        IBeeRoot root = requireBeeRoot();
        String fuelPref = ForestryLookups.parseAnalyzeFuel(args.fuel());
        if (!hasBeealyzer(her.inventory.mainInventory)) {
            throw new ApiError(ErrorKind.FAILED, "you must carry Forestry:beealyzer to analyze bees", null);
        }

        int targetSlot;
        if (args.slot().isPresent()) {
            targetSlot = ForestryLookups.normalizeInventorySlot(args.slot().get());
            ItemStack st = her.inventory.mainInventory[targetSlot];
            if (Stacks.isEmpty(st) || !root.isMember(st)) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "inventory slot " + targetSlot + " does not hold a Forestry bee", null);
            }
        } else {
            targetSlot = findFirstUnanalyzedBee(root, her.inventory.mainInventory);
            if (targetSlot < 0) {
                throw new ApiError(ErrorKind.NOT_FOUND, "no unanalyzed bee found in your inventory", null);
            }
        }

        ItemStack stack = her.inventory.mainInventory[targetSlot];
        IBee bee = root.getMember(stack);
        if (bee == null || bee.getGenome() == null) {
            throw new ApiError(ErrorKind.FAILED, "failed to read bee genome from slot " + targetSlot, null);
        }
        if (bee.isAnalyzed()) {
            return new AnalyzeBeeResult(targetSlot, true, Optional.empty(), ForestryLookups.describeBee(stack, true));
        }

        int fuelSlot = findFuelSlot(her.inventory.mainInventory, fuelPref);
        if (fuelSlot < 0) {
            throw new ApiError(
                ErrorKind.FAILED,
                "you need at least 1 Forestry:honeyDrop or Forestry:honeydew to analyze a bee",
                null);
        }
        ItemStack fuelStack = her.inventory.mainInventory[fuelSlot];
        String fuelId = McRegistries.itemKeyAlwaysMeta(fuelStack);

        // 若该格为多只堆叠雄蜂，先拆出 1 只分析并只消耗 1 滴蜂蜜，避免 1 滴免费鉴定整叠
        int resultSlot = targetSlot;
        ItemStack workStack;
        boolean split = stack.stackSize > 1;
        if (split) {
            workStack = stack.copy();
            workStack.stackSize = 1;
            int freeSlot = findEmptySlot(her.inventory.mainInventory);
            if (freeSlot < 0) {
                throw new ApiError(ErrorKind.FAILED, "need one free inventory slot to split and analyze a single drone", null);
            }
            bee = root.getMember(workStack);
            if (bee == null || bee.getGenome() == null) {
                throw new ApiError(ErrorKind.FAILED, "failed to clone stacked bee for analysis", null);
            }
            resultSlot = freeSlot;
        } else {
            workStack = stack;
        }

        // 真实消耗 1 滴蜂蜜滴或甘露（与 ItemInventoryAlyzer.onSlotClick 一致）
        her.inventory.decrStackSize(fuelSlot, 1);

        bee.analyze();
        IBreedingTracker tracker = root.getBreedingTracker(her.getServerForPlayer(), her.getGameProfile());
        if (tracker != null && bee.getGenome() != null) {
            if (bee.getGenome().getPrimary() != null) {
                tracker.registerSpecies(bee.getGenome().getPrimary());
            }
            if (bee.getGenome().getSecondary() != null) {
                tracker.registerSpecies(bee.getGenome().getSecondary());
            }
        }
        NBTTagCompound tag = new NBTTagCompound();
        bee.writeToNBT(tag);
        workStack.setTagCompound(tag);

        if (split) {
            stack.stackSize--;
            if (stack.stackSize <= 0) {
                her.inventory.mainInventory[targetSlot] = null;
            }
            her.inventory.mainInventory[resultSlot] = workStack;
        }
        her.inventory.markDirty();

        return new AnalyzeBeeResult(
            resultSlot,
            false,
            Optional.of(fuelId),
            ForestryLookups.describeBee(workStack, true));
    }

    // ---- put_bee ----

    public record PutBeeArgs(
        @Doc("Block position of the Forestry bee housing.") BlockPos pos,
        @Doc("Explicit inventory slot (0-35) holding the bee.")
        @Omitted("search your inventory for a matching bee") Optional<Integer> slot,
        @Doc("Slot role: auto, queen, princess, or drone.")
        @Omitted("auto") Optional<String> role,
        @Doc("Filter by visible primary species UID or name.")
        @Omitted("any primary species") Optional<String> species,
        @Doc("Filter by secondary species UID or name (strictly skips unanalyzed bees).")
        @Omitted("do not filter secondary species") Optional<String> secondary,
        @Doc("When true, match only pure-bred bees (strictly skips unanalyzed bees).")
        @Omitted("false") Optional<Boolean> pureOnly,
        @Doc("When true, match only analyzed bees.")
        @Omitted("false") Optional<Boolean> analyzedOnly,
        @Doc("When true, match only Pristine Stock princess/queen.")
        @Omitted("false") Optional<Boolean> pristineOnly,
        @Doc("Count to insert for drones (1-64); ignored as 1 for princess/queen.")
        @Omitted("1") Optional<Integer> count) {}

    public record PutBeeResult(
        @Doc("Target housing slot filled (0 for queen/princess, 1 for drone).") int housingSlot,
        @Doc("Number of bees inserted.") int moved,
        @Doc("Redacted summary of the inserted bee.") BeeSummary bee,
        @Doc("Updated housing status snapshot.") HousingStatus housing) {}

    @Fn("Walk to a Forestry bee housing and insert a matching queen/princess (slot 0) or drone (slot 1). Filtering by secondary species or pure_only strictly skips unanalyzed bees to prevent hidden-gene peeking.")
    @Example("forestry.put_bee({x = 10, y = 4, z = 20}, {role = \"princess\", species = \"forestry.speciesForest\"})")
    @SeeAlso({"forestry.put_frame", "forestry.take_products", "forestry.analyze_bee"})
    public static Pending<PutBeeResult> putBee(ServerCall call, PutBeeArgs args) {
        BlockPos pos = args.pos();
        String role = ForestryLookups.parsePutRole(args.role());
        int reqCount = ForestryLookups.normalizeCount(args.count(), 1, 64);
        Optional<Integer> explicitSlot = args.slot().map(ForestryLookups::normalizeInventorySlot);
        String speciesFilter = args.species().map(String::trim).filter(s -> !s.isEmpty()).orElse(null);
        String secondaryFilter = args.secondary().map(String::trim).filter(s -> !s.isEmpty()).orElse(null);
        boolean pureOnly = args.pureOnly().orElse(false);
        boolean analyzedOnly = args.analyzedOnly().orElse(false);
        boolean pristineOnly = args.pristineOnly().orElse(false);
        boolean geneticFilter = secondaryFilter != null || pureOnly;

        IBeeRoot root = requireBeeRoot();
        requireAssembledHousing(call.her().getServerForPlayer(), pos);

        AtomicReference<PutBeeResult> resRef = new AtomicReference<>();
        Deed deed = new Deed((menu, her) -> {
            WorldServer world = her.getServerForPlayer();
            TileEntity te = requireAssembledHousing(world, pos);
            IBeeHousing housing = (IBeeHousing) te;
            IBeeHousingInventory beeInv = housing.getBeeInventory();
            if (beeInv == null) {
                throw new ApiError(ErrorKind.FAILED, "bee housing inventory is unavailable", null);
            }

            int invSlot = selectBeeSlot(
                root, her.inventory.mainInventory, explicitSlot, role,
                speciesFilter, secondaryFilter, pureOnly, analyzedOnly, pristineOnly, geneticFilter);
            ItemStack src = her.inventory.mainInventory[invSlot];
            EnumBeeType type = root.getType(src);
            boolean isDrone = type == EnumBeeType.DRONE;
            int housingSlot = isDrone ? InventoryBeeHousing.SLOT_DRONE : InventoryBeeHousing.SLOT_QUEEN;
            int moveCount;
            if (!isDrone) {
                if (!Stacks.isEmpty(beeInv.getQueen())) {
                    throw new ApiError(ErrorKind.FAILED, "housing slot 0 already contains a queen or princess", null);
                }
                ItemStack put = src.copy();
                put.stackSize = 1;
                beeInv.setQueen(put);
                src.stackSize--;
                if (src.stackSize <= 0) {
                    her.inventory.mainInventory[invSlot] = null;
                }
                moveCount = 1;
            } else {
                ItemStack existing = beeInv.getDrone();
                if (!Stacks.isEmpty(existing) && !ForestryLookups.canStackDrones(existing, src)) {
                    throw new ApiError(ErrorKind.FAILED, "housing slot 1 already holds an incompatible or full drone stack", null);
                }
                int space = Stacks.isEmpty(existing) ? src.getMaxStackSize() : (existing.getMaxStackSize() - existing.stackSize);
                moveCount = Math.min(Math.min(reqCount, src.stackSize), space);
                if (moveCount <= 0) {
                    throw new ApiError(ErrorKind.FAILED, "no room for drone in housing slot 1", null);
                }
                if (Stacks.isEmpty(existing)) {
                    ItemStack put = src.copy();
                    put.stackSize = moveCount;
                    beeInv.setDrone(put);
                } else {
                    existing.stackSize += moveCount;
                    beeInv.setDrone(existing);
                }
                src.stackSize -= moveCount;
                if (src.stackSize <= 0) {
                    her.inventory.mainInventory[invSlot] = null;
                }
            }

            te.markDirty();
            menu.detectAndSendChanges();
            her.inventory.markDirty();

            ItemStack placed = isDrone ? beeInv.getDrone() : beeInv.getQueen();
            BeeSummary summary = ForestryLookups.describeBee(placed, false);
            HousingStatus updated = ForestryLookups.snapshotHousing(world, her, pos, te, housing);
            resRef.set(new PutBeeResult(housingSlot, moveCount, summary, updated));
            return "inserted " + moveCount + " " + type.getName() + " into housing slot " + housingSlot;
        });

        return Stations.at(call, pos, null, "Forestry bee housing", List.of(deed), resRef::get);
    }

    // ---- put_frame ----

    public record PutFrameArgs(
        @Doc("Block position of the Forestry Apiary.") BlockPos pos,
        @Doc("Explicit inventory slot (0-35) holding a hive frame.")
        @Omitted("search your inventory for IHiveFrame items") Optional<Integer> slot,
        @Doc("Optional frame item id filter, e.g. Forestry:frameImpregnated.")
        @Omitted("accept any hive frame") Optional<String> item,
        @Doc("Number of frames to insert (1-3).")
        @Omitted("1") Optional<Integer> count) {}

    public record PutFrameResult(
        @Doc("Apiary frame slots filled (9-11).") List<Integer> slotsFilled,
        @Doc("Number of frames inserted.") int moved,
        @Doc("Updated housing status snapshot.") HousingStatus housing) {}

    @Fn("Walk to a Forestry Apiary and install hive frames into empty frame slots (9-11).")
    @Note("Only Apiary blocks have 3 frame slots (e.g. Forestry:frameUntreated, Forestry:frameImpregnated, Forestry:frameProven).")
    @Example("forestry.put_frame({x = 10, y = 4, z = 20}, {count = 1})")
    @SeeAlso({"forestry.put_bee", "forestry.take_products"})
    public static Pending<PutFrameResult> putFrame(ServerCall call, PutFrameArgs args) {
        BlockPos pos = args.pos();
        int reqCount = ForestryLookups.normalizeCount(args.count(), 1, InventoryApiary.SLOT_FRAMES_COUNT);
        Optional<Integer> explicitSlot = args.slot().map(ForestryLookups::normalizeInventorySlot);
        String itemFilter = args.item().map(String::trim).filter(s -> !s.isEmpty()).orElse(null);

        TileEntity initialTe = requireHousingTile(call.her().getServerForPlayer(), pos);
        if (!(initialTe instanceof IApiary)) {
            throw new ApiError(
                ErrorKind.FAILED,
                "this bee housing does not have frame slots (only Apiary has 3 frame slots)",
                null);
        }

        AtomicReference<PutFrameResult> resRef = new AtomicReference<>();
        Deed deed = new Deed((menu, her) -> {
            WorldServer world = her.getServerForPlayer();
            TileEntity te = requireHousingTile(world, pos);
            if (!(te instanceof IApiary apiary) || !(te instanceof IInventory inv)) {
                throw new ApiError(ErrorKind.FAILED, "target block is no longer an Apiary", null);
            }
            List<Integer> filled = new ArrayList<>();
            for (int fSlot = InventoryApiary.SLOT_FRAMES_1;
                fSlot < InventoryApiary.SLOT_FRAMES_1 + InventoryApiary.SLOT_FRAMES_COUNT && filled.size() < reqCount;
                fSlot++) {
                if (!Stacks.isEmpty(inv.getStackInSlot(fSlot))) {
                    continue;
                }
                int srcSlot = findFrameSlot(her.inventory.mainInventory, explicitSlot, itemFilter);
                if (srcSlot < 0) {
                    break;
                }
                ItemStack src = her.inventory.mainInventory[srcSlot];
                ItemStack one = src.copy();
                one.stackSize = 1;
                inv.setInventorySlotContents(fSlot, one);
                src.stackSize--;
                if (src.stackSize <= 0) {
                    her.inventory.mainInventory[srcSlot] = null;
                }
                filled.add(fSlot);
                if (explicitSlot.isPresent()) {
                    break;
                }
            }
            if (filled.isEmpty()) {
                throw new ApiError(ErrorKind.FAILED, "no frame inserted (either frame slots 9-11 are full or no matching frame in inventory)", null);
            }
            te.markDirty();
            menu.detectAndSendChanges();
            her.inventory.markDirty();
            HousingStatus updated = ForestryLookups.snapshotHousing(world, her, pos, te, apiary);
            resRef.set(new PutFrameResult(filled, filled.size(), updated));
            return "installed " + filled.size() + " frame(s) into slot(s) " + filled;
        });

        return Stations.at(call, pos, null, "Forestry apiary", List.of(deed), resRef::get);
    }

    // ---- take_products ----

    public record TakeProductsArgs(
        @Doc("Block position of the Forestry bee housing.") BlockPos pos,
        @Doc("What to take: all, bees, items, princess, drone (slots 2-8); or queen (slot 0), drone_slot (slot 1), frame (slots 9-11).")
        @Omitted("all") Optional<String> kind,
        @Doc("Optional explicit housing inventory slot index.")
        @Omitted("scan slots selected by kind") Optional<Integer> slot,
        @Doc("Maximum total items to take.")
        @Omitted("take all matching items") Optional<Integer> count) {}

    public record TakenEntry(
        @Doc("Housing slot taken from.") int slot,
        @Doc("Item id[:meta].") String item,
        @Doc("Display name.") String name,
        @Doc("Quantity moved into your inventory.") int count,
        @Doc("Redacted bee summary when this entry is a bee.") Optional<BeeSummary> bee) {}

    public record TakeProductsResult(
        @Doc("Total item count taken into your inventory.") int totalMoved,
        @Doc("Taken entries (bees remain redacted if unanalyzed).") List<TakenEntry> taken,
        @Doc("Updated housing status snapshot.") HousingStatus housing) {}

    @Fn("Walk to a Forestry bee housing and collect products/offspring from product slots (2-8), or explicitly remove the queen (slot 0), drone_slot (slot 1), or frame (slots 9-11).")
    @Example("local r = forestry.take_products({x = 10, y = 4, z = 20}, {kind = \"all\"})\nprint(r.total_moved)")
    @SeeAlso({"forestry.inspect_housing", "forestry.put_bee", "forestry.put_frame"})
    public static Pending<TakeProductsResult> takeProducts(ServerCall call, TakeProductsArgs args) {
        BlockPos pos = args.pos();
        String kind = ForestryLookups.parseTakeKind(args.kind());
        int maxTotal = ForestryLookups.normalizeCount(args.count(), Integer.MAX_VALUE, Integer.MAX_VALUE);
        Optional<Integer> explicitSlot = args.slot();
        if (explicitSlot.isPresent() && explicitSlot.get() < 0) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "slot must be non-negative; got " + explicitSlot.get(), null);
        }

        IBeeRoot root = requireBeeRoot();
        requireAssembledHousing(call.her().getServerForPlayer(), pos);

        AtomicReference<TakeProductsResult> resRef = new AtomicReference<>();
        Deed deed = new Deed((menu, her) -> {
            WorldServer world = her.getServerForPlayer();
            TileEntity te = requireAssembledHousing(world, pos);
            IBeeHousing housing = (IBeeHousing) te;
            if (!(te instanceof IInventory inv)) {
                throw new ApiError(ErrorKind.FAILED, "bee housing does not expose a slot inventory", null);
            }
            List<Integer> targetSlots = resolveTakeSlots(te, inv, kind, explicitSlot);
            List<TakenEntry> taken = new ArrayList<>();
            int movedTotal = 0;

            for (int sIdx : targetSlots) {
                if (movedTotal >= maxTotal) {
                    break;
                }
                ItemStack stack = inv.getStackInSlot(sIdx);
                if (Stacks.isEmpty(stack) || !matchesTakeKind(root, stack, kind, explicitSlot.isPresent())) {
                    continue;
                }
                int want = Math.min(stack.stackSize, maxTotal - movedTotal);
                ItemStack toAdd = stack.copy();
                toAdd.stackSize = want;
                BeeSummary beeSnap = ForestryLookups.describeBee(toAdd, false);
                String itemKey = McRegistries.itemKeyAlwaysMeta(toAdd);
                String displayName = ForestryLookups.stackDisplayName(toAdd);

                int beforeLeftover = toAdd.stackSize;
                her.inventory.addItemStackToInventory(toAdd);
                int moved = beforeLeftover - toAdd.stackSize;
                if (moved <= 0) {
                    break;
                }
                int remainingInSlot = stack.stackSize - moved;
                if (remainingInSlot <= 0) {
                    inv.setInventorySlotContents(sIdx, null);
                } else {
                    stack.stackSize = remainingInSlot;
                    inv.setInventorySlotContents(sIdx, stack);
                }
                taken.add(new TakenEntry(sIdx, itemKey, displayName, moved, Optional.ofNullable(beeSnap)));
                movedTotal += moved;
            }

            if (movedTotal > 0) {
                te.markDirty();
                menu.detectAndSendChanges();
                her.inventory.markDirty();
            }
            HousingStatus updated = ForestryLookups.snapshotHousing(world, her, pos, te, housing);
            resRef.set(new TakeProductsResult(movedTotal, taken, updated));
            return "collected " + movedTotal + " item(s) from bee housing";
        });

        return Stations.at(call, pos, null, "Forestry bee housing", List.of(deed), resRef::get);
    }

    // ---- 内部辅助 ----

    private static IBeeRoot requireBeeRoot() {
        if (BeeManager.beeRoot == null) {
            throw new ApiError(ErrorKind.FAILED, "Forestry beeRoot is not initialized", null);
        }
        return BeeManager.beeRoot;
    }

    private static TileEntity requireHousingTile(WorldServer world, BlockPos pos) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof IBeeHousing)) {
            throw new ApiError(
                ErrorKind.NOT_FOUND,
                "no Forestry bee housing at " + pos.x() + "," + pos.y() + "," + pos.z(),
                null);
        }
        return te;
    }

    private static TileEntity requireAssembledHousing(WorldServer world, BlockPos pos) {
        TileEntity te = requireHousingTile(world, pos);
        if (!ForestryLookups.isHousingAssembled(te)) {
            throw new ApiError(
                ErrorKind.FAILED,
                "Alveary multiblock at " + pos.x() + "," + pos.y() + "," + pos.z() + " is not assembled",
                null);
        }
        return te;
    }

    private static boolean hasBeealyzer(ItemStack[] inv) {
        for (ItemStack s : inv) {
            if (!Stacks.isEmpty(s) && s.getItem() instanceof ItemBeealyzer) {
                return true;
            }
        }
        return false;
    }

    private static int findFirstUnanalyzedBee(IBeeRoot root, ItemStack[] inv) {
        for (int i = 0; i < Math.min(INVENTORY_SLOTS, inv.length); i++) {
            ItemStack s = inv[i];
            if (!Stacks.isEmpty(s) && root.isMember(s)) {
                IBee b = root.getMember(s);
                if (b != null && !b.isAnalyzed()) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int findFuelSlot(ItemStack[] inv, String fuelPref) {
        ItemRegistryApiculture beeItems = PluginApiculture.items;
        if (beeItems == null) {
            return -1;
        }
        Item honeyDrop = beeItems.honeyDrop;
        Item honeydew = beeItems.honeydew;
        int fallback = -1;
        for (int i = 0; i < Math.min(INVENTORY_SLOTS, inv.length); i++) {
            ItemStack s = inv[i];
            if (Stacks.isEmpty(s)) {
                continue;
            }
            Item item = s.getItem();
            if ("honey_drop".equals(fuelPref) && item == honeyDrop) {
                return i;
            }
            if ("honeydew".equals(fuelPref) && item == honeydew) {
                return i;
            }
            if ("auto".equals(fuelPref)) {
                if (item == honeyDrop) {
                    return i;
                }
                if (item == honeydew && fallback < 0) {
                    fallback = i;
                }
            }
        }
        return fallback;
    }

    private static int findEmptySlot(ItemStack[] inv) {
        for (int i = 0; i < Math.min(INVENTORY_SLOTS, inv.length); i++) {
            if (Stacks.isEmpty(inv[i])) {
                return i;
            }
        }
        return -1;
    }

    private static int selectBeeSlot(
        IBeeRoot root,
        ItemStack[] inv,
        Optional<Integer> explicitSlot,
        String role,
        String speciesFilter,
        String secondaryFilter,
        boolean pureOnly,
        boolean analyzedOnly,
        boolean pristineOnly,
        boolean geneticFilter) {
        if (explicitSlot.isPresent()) {
            int slot = explicitSlot.get();
            ItemStack st = inv[slot];
            if (Stacks.isEmpty(st) || !root.isMember(st)) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "inventory slot " + slot + " does not hold a Forestry bee", null);
            }
            IBee bee = root.getMember(st);
            if (bee == null || bee.getGenome() == null || bee.getGenome().getPrimary() == null) {
                throw new ApiError(ErrorKind.FAILED, "cannot read bee in slot " + slot, null);
            }
            if (geneticFilter && !bee.isAnalyzed()) {
                throw new ApiError(
                    ErrorKind.FAILED,
                    "cannot filter an unanalyzed bee by hidden genetics; analyze it first with forestry.analyze_bee",
                    null);
            }
            if (analyzedOnly && !bee.isAnalyzed()) {
                throw new ApiError(ErrorKind.FAILED, "bee in slot " + slot + " is not analyzed yet", null);
            }
            if (!matchesBeeFilter(root, st, bee, role, speciesFilter, secondaryFilter, pureOnly, analyzedOnly, pristineOnly)) {
                throw new ApiError(ErrorKind.FAILED, "bee in slot " + slot + " does not match requested filters", null);
            }
            return slot;
        }

        for (int i = 0; i < Math.min(INVENTORY_SLOTS, inv.length); i++) {
            ItemStack st = inv[i];
            if (Stacks.isEmpty(st) || !root.isMember(st)) {
                continue;
            }
            IBee bee = root.getMember(st);
            if (bee == null || bee.getGenome() == null || bee.getGenome().getPrimary() == null) {
                continue;
            }
            // 严格防侧信道：筛选隐性基因或纯种时跳过全部未分析蜜蜂
            if ((geneticFilter || analyzedOnly) && !bee.isAnalyzed()) {
                continue;
            }
            if (matchesBeeFilter(root, st, bee, role, speciesFilter, secondaryFilter, pureOnly, analyzedOnly, pristineOnly)) {
                return i;
            }
        }
        throw new ApiError(ErrorKind.FAILED, "no matching bee found in your inventory", null);
    }

    private static boolean matchesBeeFilter(
        IBeeRoot root,
        ItemStack st,
        IBee bee,
        String role,
        String speciesFilter,
        String secondaryFilter,
        boolean pureOnly,
        boolean analyzedOnly,
        boolean pristineOnly) {
        EnumBeeType type = root.getType(st);
        if (type == null || type == EnumBeeType.NONE || type == EnumBeeType.LARVAE) {
            return false;
        }
        if ("queen".equals(role) && type != EnumBeeType.QUEEN) {
            return false;
        }
        if ("princess".equals(role) && type != EnumBeeType.PRINCESS) {
            return false;
        }
        if ("drone".equals(role) && type != EnumBeeType.DRONE) {
            return false;
        }
        if (pristineOnly && (type == EnumBeeType.DRONE || !bee.isNatural())) {
            return false;
        }
        if (analyzedOnly && !bee.isAnalyzed()) {
            return false;
        }
        IAlleleBeeSpecies primary = bee.getGenome().getPrimary();
        if (speciesFilter != null) {
            int r = ForestryLookups.rankSpeciesQuery(
                speciesFilter, primary.getUID(), ForestryLookups.speciesDisplayName(primary), primary.getBinomial());
            if (r < 0 || r > 1) {
                return false;
            }
        }
        if (secondaryFilter != null || pureOnly) {
            if (!bee.isAnalyzed()) {
                return false;
            }
            IAlleleBeeSpecies sec = bee.getGenome().getSecondary();
            String secUid = sec != null ? sec.getUID() : primary.getUID();
            if (pureOnly && !primary.getUID().equals(secUid)) {
                return false;
            }
            if (secondaryFilter != null) {
                int r = ForestryLookups.rankSpeciesQuery(
                    secondaryFilter,
                    secUid,
                    ForestryLookups.speciesDisplayName(sec != null ? sec : primary),
                    sec != null ? sec.getBinomial() : primary.getBinomial());
                if (r < 0 || r > 1) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int findFrameSlot(ItemStack[] inv, Optional<Integer> explicitSlot, String itemFilter) {
        if (explicitSlot.isPresent()) {
            int s = explicitSlot.get();
            ItemStack st = inv[s];
            if (Stacks.isEmpty(st) || !(st.getItem() instanceof IHiveFrame)) {
                return -1;
            }
            if (itemFilter != null && !matchesItemId(st, itemFilter)) {
                return -1;
            }
            return s;
        }
        for (int i = 0; i < Math.min(INVENTORY_SLOTS, inv.length); i++) {
            ItemStack st = inv[i];
            if (Stacks.isEmpty(st) || !(st.getItem() instanceof IHiveFrame)) {
                continue;
            }
            if (itemFilter == null || matchesItemId(st, itemFilter)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean matchesItemId(ItemStack stack, String query) {
        String key = McRegistries.itemKeyAlwaysMeta(stack);
        String base = McRegistries.itemId(stack.getItem());
        return query.equalsIgnoreCase(key) || (base != null && query.equalsIgnoreCase(base));
    }

    private static List<Integer> resolveTakeSlots(TileEntity te, IInventory inv, String kind, Optional<Integer> explicitSlot) {
        int size = inv.getSizeInventory();
        if (explicitSlot.isPresent()) {
            int s = explicitSlot.get();
            if (s < 0 || s >= size) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "housing slot " + s + " out of range (0-" + (size - 1) + ")", null);
            }
            return List.of(s);
        }
        List<Integer> out = new ArrayList<>();
        switch (kind) {
            case "queen" -> {
                if (size > InventoryBeeHousing.SLOT_QUEEN) {
                    out.add(InventoryBeeHousing.SLOT_QUEEN);
                }
            }
            case "drone_slot" -> {
                if (size > InventoryBeeHousing.SLOT_DRONE) {
                    out.add(InventoryBeeHousing.SLOT_DRONE);
                }
            }
            case "frame" -> {
                if (!(te instanceof IApiary)) {
                    throw new ApiError(ErrorKind.FAILED, "this bee housing does not have frame slots", null);
                }
                for (int i = InventoryApiary.SLOT_FRAMES_1;
                    i < Math.min(size, InventoryApiary.SLOT_FRAMES_1 + InventoryApiary.SLOT_FRAMES_COUNT);
                    i++) {
                    out.add(i);
                }
            }
            default -> {
                for (int i = InventoryBeeHousing.SLOT_PRODUCT_1;
                    i < Math.min(size, InventoryBeeHousing.SLOT_PRODUCT_1 + InventoryBeeHousing.SLOT_PRODUCT_COUNT);
                    i++) {
                    out.add(i);
                }
            }
        }
        return out;
    }

    private static boolean matchesTakeKind(IBeeRoot root, ItemStack stack, String kind, boolean explicit) {
        if (explicit) {
            return true;
        }
        return switch (kind) {
            case "all", "queen", "drone_slot", "frame" -> true;
            case "bees" -> root.isMember(stack);
            case "items" -> !root.isMember(stack);
            case "princess" -> root.getType(stack) == EnumBeeType.PRINCESS;
            case "drone" -> root.getType(stack) == EnumBeeType.DRONE;
            default -> false;
        };
    }
}
