package com.liansishen.numen.plugins.cropsnh;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import com.gtnewhorizon.cropsnh.api.ICropCard;
import com.gtnewhorizon.cropsnh.tileentity.TileEntityCropSticks;
import com.liansishen.numen.api.compat.BlockPos;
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
import com.liansishen.numen.plugins.cropsnh.CropsNHActionTaskRecord.ActionKind;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * CropsNH Lua API：作物架脱敏感知、单步公开图鉴、铺架/种植/透镜扫描/收获/除草/拔除/施肥除草剂治病。
 */
public final class CropsNHApi {

    private static final int DEFAULT_SCAN_RADIUS = 12;
    private static final int MAX_SCAN_RADIUS = 32;
    private static final int MAX_SCAN_STICKS = 128;
    private static final int DEFAULT_SEARCH_LIMIT = 20;
    private static final int MAX_SEARCH_LIMIT = 30;
    private static final int MAX_APPLY_TIMES = 10;

    private CropsNHApi() {}

    // ---- 公共返回结构 ----

    public record CropStickStatus(
        @Doc("Block position of the crop sticks.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("True if double cross crop sticks are installed for breeding.") boolean crossCrop,
        @Doc("True if a crop or weed occupies the sticks.") boolean hasCrop,
        @Doc("True if weeds have overrun the sticks.") boolean weed,
        @Doc("Whether the planted non-weed crop has been analyzed (omitted for empty sticks or weeds).") Optional<Boolean> analyzed,
        @Doc("True when a crop is planted and must be scanned with cropsnh:plantLens before stats are visible.") boolean needsLens,
        @Doc("True if the crop is sick.") boolean sick,
        @Doc("True if the crop is mature.") boolean mature,
        @Doc("Stored fertilizer level (0-200; manual apply caps at 100, Crop Manager reaches 200).") int fertilizer,
        @Doc("Stored water level (0-100+).") int water,
        @Doc("Stored Weed-EX level (0-100).") int weedEx,
        @Doc("Block id[:meta] directly beneath the crop sticks (soil).") String soilBlock,
        @Doc("Block id[:meta] two blocks beneath the crop sticks (sub-soil).") String subSoilBlock,
        @Doc("True if sky is visible directly above the sticks.") boolean canSeeSky,
        @Doc("Biome name at this position.") String biome,
        @Doc("BiomeDictionary tags at this position.") List<String> biomeTags,
        @Doc("Biome rainfall humidity value.") double humidity,
        @Doc("Block light level at the crop sticks.") int lightLevel,
        @Doc("Number of cardinal-adjacent crop stick tiles.") int cropNeighbours,
        @Doc("Analyzed crop id (omitted when unanalyzed).") Optional<String> cropId,
        @Doc("Analyzed crop display name (omitted when unanalyzed).") Optional<String> cropName,
        @Doc("Analyzed crop tier (omitted when unanalyzed).") Optional<Integer> tier,
        @Doc("Analyzed Growth stat (omitted when unanalyzed).") Optional<Integer> growth,
        @Doc("Analyzed Gain stat (omitted when unanalyzed).") Optional<Integer> gain,
        @Doc("Analyzed Resistance stat (omitted when unanalyzed).") Optional<Integer> resistance,
        @Doc("Current growth progress points (omitted when unanalyzed).") Optional<Integer> growthProgress,
        @Doc("Total growth duration points needed to mature (omitted when unanalyzed).") Optional<Integer> growthDuration,
        @Doc("Growth percentage 0-100 (omitted when unanalyzed).") Optional<Integer> growthPercent,
        @Doc("True when harvestable now (omitted when unanalyzed).") Optional<Boolean> canHarvest,
        @Doc("True when mature enough to breed (omitted when unanalyzed).") Optional<Boolean> canBreed,
        @Doc("True when mature enough to cross-replicate (omitted when unanalyzed).") Optional<Boolean> canCross,
        @Doc("Current nutrient score (omitted when unanalyzed).") Optional<Integer> nutrientScore,
        @Doc("Current growth rate per growth tick (omitted when unanalyzed).") Optional<Integer> growthRate,
        @Doc("Failed world growth requirement descriptions (empty when unanalyzed or satisfied).") List<String> failedRequirements) {}

    public record ActionResult(
        @Doc("True if the interaction succeeded or took effect.") boolean accepted,
        @Doc("Item id[:meta] used for the interaction (empty if already satisfied).") String toolUsed,
        @Doc("Number of applications performed (0 when already satisfied).") int applied,
        @Doc("Messages emitted by ItemPlantLens during scan_lens.") List<String> lensLines,
        @Doc("Updated crop stick status after the action (respects analyzed flag).") CropStickStatus status) {}

    // ---- inspect ----

    public record PosArgs(@Doc("Block position of the CropsNH crop sticks.") BlockPos pos) {}

    @Fn("Inspect CropsNH crop sticks at a position. Unanalyzed crops only reveal visible state (never species, tier, stats, exact progress, or failed requirements); use cropsnh.scan_lens with a Plant Lens to analyze them.")
    @Example("local s = cropsnh.inspect({x = 10, y = 4, z = 20})\nif s.needs_lens then cropsnh.scan_lens(s.pos) end")
    @SeeAlso({"cropsnh.scan", "cropsnh.scan_lens"})
    public static CropStickStatus inspect(ServerCall call, PosArgs args) {
        WorldServer world = call.her().getServerForPlayer();
        TileEntity te = world.getTileEntity(args.pos().x(), args.pos().y(), args.pos().z());
        if (!(te instanceof TileEntityCropSticks cropTe)) {
            throw new ApiError(
                ErrorKind.NOT_FOUND,
                "no CropsNH crop sticks at " + args.pos().x() + "," + args.pos().y() + "," + args.pos().z(),
                null);
        }
        return CropsNHLookups.snapshot(world, call.her(), args.pos(), cropTe);
    }

    // ---- scan ----

    public record ScanArgs(
        @Doc("Spherical scan radius in loaded chunks (1-" + MAX_SCAN_RADIUS + ").")
        @Omitted("search " + DEFAULT_SCAN_RADIUS + " blocks around you")
        Optional<Integer> radius,
        @Doc("Filter: all, unanalyzed, weeds, mature, sick, empty, cross, or crop.")
        @Omitted("all") Optional<String> filter) {}

    public record ScanResult(
        @Doc("Radius scanned.") int radius,
        @Doc("Applied filter.") String filter,
        @Doc("Total crop stick tiles inside the radius (before filter).") int totalSticks,
        @Doc("Empty single crop sticks count.") int emptyCount,
        @Doc("Double cross crop sticks count.") int crossCount,
        @Doc("Planted non-weed crops count.") int cropCount,
        @Doc("Unanalyzed planted crops count.") int unanalyzedCount,
        @Doc("Weeds count.") int weedCount,
        @Doc("Sick crops count.") int sickCount,
        @Doc("Mature non-weed crops count.") int matureCount,
        @Doc("Matching crop stick statuses sorted nearest first (up to " + MAX_SCAN_STICKS + ").") List<CropStickStatus> sticks,
        @Doc("Number of matching sticks omitted above the cap.") Optional<Integer> omitted) {}

    @Fn("Scan loaded chunks around you for CropsNH crop sticks with summary counts and status snapshots sorted nearest first. Unanalyzed crops stay redacted.")
    @Example("local r = cropsnh.scan({radius = 12, filter = \"unanalyzed\"})\nfor _, s in ipairs(r.sticks) do print(s.pos.x, s.pos.y, s.pos.z) end")
    @Note("Only already-loaded chunks are scanned.")
    @SeeAlso({"cropsnh.inspect", "cropsnh.scan_lens", "cropsnh.weed"})
    @SuppressWarnings("unchecked")
    public static ScanResult scan(ServerCall call, ScanArgs args) {
        int radius = CropsNHLookups.normalizeRadius(args.radius(), DEFAULT_SCAN_RADIUS, MAX_SCAN_RADIUS);
        String filter = CropsNHLookups.parseScanFilter(args.filter());
        NumenPlayer her = call.her();
        WorldServer world = her.getServerForPlayer();
        double rSq = radius * (double) radius;

        int minChunkX = ((int) Math.floor(her.posX) - radius) >> 4;
        int maxChunkX = ((int) Math.floor(her.posX) + radius) >> 4;
        int minChunkZ = ((int) Math.floor(her.posZ) - radius) >> 4;
        int maxChunkZ = ((int) Math.floor(her.posZ) + radius) >> 4;

        int total = 0;
        int empty = 0;
        int cross = 0;
        int crop = 0;
        int unanalyzed = 0;
        int weed = 0;
        int sick = 0;
        int mature = 0;

        List<CropStickStatus> matched = new ArrayList<>();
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
                    if (!(obj instanceof TileEntityCropSticks te)) {
                        continue;
                    }
                    double dSq = her.getDistanceSq(te.xCoord + 0.5, te.yCoord + 0.5, te.zCoord + 0.5);
                    if (dSq > rSq) {
                        continue;
                    }
                    total++;
                    if (te.hasWeed()) {
                        weed++;
                    } else if (te.hasCrop()) {
                        crop++;
                        if (!te.getSeed().getStats().isAnalyzed()) {
                            unanalyzed++;
                        }
                        if (te.isSick()) {
                            sick++;
                        }
                        if (te.isMature()) {
                            mature++;
                        }
                    } else if (te.isCrossCrop()) {
                        cross++;
                    } else {
                        empty++;
                    }
                    if (CropsNHLookups.matchesScanFilter(te, filter)) {
                        matched.add(CropsNHLookups.snapshot(world, her, new BlockPos(te.xCoord, te.yCoord, te.zCoord), te));
                    }
                }
            }
        }
        matched.sort(Comparator.comparingDouble(CropStickStatus::distance));
        int omitted = Math.max(0, matched.size() - MAX_SCAN_STICKS);
        List<CropStickStatus> trimmed = omitted == 0 ? matched : new ArrayList<>(matched.subList(0, MAX_SCAN_STICKS));
        return new ScanResult(
            radius, filter, total, empty, cross, crop, unanalyzed, weed, sick, mature,
            trimmed, omitted == 0 ? Optional.empty() : Optional.of(omitted));
    }

    // ---- crop_info / search_crops ----

    public record CropQueryArgs(@Doc("Crop id (e.g. cropsnh:wheat), localized crop name, or alternate seed item id.") String query) {}

    public record DirectMutation(
        @Doc("Result crop id.") String output,
        @Doc("Required parent crop ids.") List<String> parents,
        @Doc("Breeding requirement descriptions.") List<String> requirements,
        @Doc("Usable sub-soil blocks (y-2) for this mutation.") List<String> subSoils,
        @Doc("True if this mutation can only happen inside a Crop Breeder machine.") boolean machineOnly) {}

    public record MutationPoolInfo(
        @Doc("Localized mutation pool name.") String name,
        @Doc("Member crop ids inside this pool (up to 32).") List<String> members) {}

    public record CropInfo(
        @Doc("Crop registry id.") String cropId,
        @Doc("Localized crop display name.") String name,
        @Doc("Crop tier.") int tier,
        @Doc("Growth duration points to reach maturity.") int growthDuration,
        @Doc("Base drop round multiplier.") double dropChance,
        @Doc("Minimum growth fraction required to self-cross (negative disables crossing).") double crossingThreshold,
        @Doc("Minimum growth fraction required to breed (negative disables breeding).") double breedingThreshold,
        @Doc("Whether this crop can breed on crop sticks.") boolean canBreedOnSticks,
        @Doc("Whether this crop can cross-replicate to adjacent cross sticks.") boolean canCross,
        @Doc("Growth stat threshold above which weeds may spread.") int startsSpreadingWeedsAt,
        @Doc("Contact damage dealt to non-sneaking entities.") double entityDamage,
        @Doc("Valid soil blocks directly underneath (y-1).") List<String> soils,
        @Doc("Required sub-soil blocks two below (y-2).") List<String> subSoils,
        @Doc("Liked BiomeDictionary tags for nutrient bonuses.") List<String> likedBiomes,
        @Doc("World/machine growth requirement descriptions.") List<String> growthRequirements,
        @Doc("Alternate seed items that can plant this crop directly.") List<String> alternateSeeds,
        @Doc("Harvest drop table sorted by chance descending.") List<String> drops,
        @Doc("Single-step deterministic mutations that produce this crop (NEI-equivalent, no breeding tree).") List<DirectMutation> directMutationsTo,
        @Doc("Single-step deterministic mutations that use this crop as a parent.") List<DirectMutation> directMutationsFrom,
        @Doc("Random mutation pools containing this crop.") List<MutationPoolInfo> mutationPools) {}

    @Fn("Look up public NEI-equivalent information for a single CropsNH crop: soils, sub-soils, growth requirements, liked biomes, alternate seeds, drops, and single-step direct mutations/pools (does not compute a breeding tree).")
    @Example("local info = cropsnh.crop_info(\"cropsnh:wheat\")\nprint(info.tier, #info.direct_mutations_from)")
    @SeeAlso({"cropsnh.search_crops"})
    public static CropInfo cropInfo(ServerCall call, CropQueryArgs args) {
        ICropCard cc = CropsNHLookups.resolveCropCard(args.query());
        return CropsNHLookups.buildCropInfo(cc);
    }

    public record SearchCropsArgs(
        @Doc("Substring to match against crop id, name, alternate seeds, or drops.") String query,
        @Doc("Maximum results to return (1-" + MAX_SEARCH_LIMIT + ").")
        @Omitted("return up to " + DEFAULT_SEARCH_LIMIT + " entries") Optional<Integer> limit,
        @Doc("Optional exact tier filter.")
        @Omitted("include all tiers") Optional<Integer> tier) {}

    public record CropSearchEntry(
        @Doc("Crop registry id.") String cropId,
        @Doc("Localized crop display name.") String name,
        @Doc("Crop tier.") int tier,
        @Doc("Whether this crop can breed on crop sticks.") boolean canBreedOnSticks,
        @Doc("Whether this crop can cross-replicate.") boolean canCross) {}

    public record CropSearchResult(
        @Doc("Matched crops sorted by relevance and tier.") List<CropSearchEntry> items,
        @Doc("Number of matched entries omitted above limit.") Optional<Integer> omitted) {}

    @Fn("Search public CropsNH crops by id, localized name, alternate seed, or harvest drop.")
    @Example("local res = cropsnh.search_crops(\"wheat\", {limit = 10})")
    @SeeAlso({"cropsnh.crop_info"})
    public static CropSearchResult searchCrops(ServerCall call, SearchCropsArgs args) {
        int limit = CropsNHLookups.normalizeLimit(args.limit(), DEFAULT_SEARCH_LIMIT, MAX_SEARCH_LIMIT);
        return CropsNHLookups.searchCrops(args.query(), limit, args.tier());
    }

    // ---- place_sticks ----

    public record PlaceSticksArgs(
        @Doc("Target air position above valid soil, or existing empty crop sticks to upgrade.") BlockPos pos,
        @Doc("True to place or upgrade double cross sticks for breeding.")
        @Omitted("false (single crop sticks)") Optional<Boolean> cross) {}

    @Fn("Walk near a valid soil block and place single CropsNH crop sticks (or double cross crop sticks with {cross = true}), consuming cropsnh:cropSticks from your inventory.")
    @Example("cropsnh.place_sticks({x = 10, y = 4, z = 20})\ncropsnh.place_sticks({x = 11, y = 4, z = 20}, {cross = true})")
    @SeeAlso({"cropsnh.plant", "cropsnh.uproot"})
    public static Pending<ActionResult> placeSticks(ServerCall call, PlaceSticksArgs args) {
        return call.sync(new CropsNHActionTaskRecord(
            call, ActionKind.PLACE_STICKS, args.pos(),
            args.cross().orElse(false),
            null, null, null, false, "best",
            false, null, 1));
    }

    // ---- plant ----

    public record PlantArgs(
        @Doc("Position of empty single CropsNH crop sticks.") BlockPos pos,
        @Doc("Optional item ref (e.g. minecraft:wheat_seeds or cropsnh:genericSeed).")
        @Omitted("select by crop, slot, unanalyzed, or first available seed") Optional<StackRef> item,
        @Doc("Optional analyzed crop id/name to pick (NEVER matches unanalyzed generic seeds).")
        @Omitted("do not filter by crop id") Optional<String> crop,
        @Doc("Explicit player inventory slot index (0-35) holding the seed.")
        @Omitted("auto-pick from inventory") Optional<Integer> slot,
        @Doc("Set true to pick an unanalyzed cropsnh:genericSeed bag so you can plant and scan it with a Plant Lens.")
        @Omitted("false") Optional<Boolean> unanalyzed,
        @Doc("Stat preference when matching multiple analyzed seeds of crop: best (default), worst, or any.")
        @Omitted("best") Optional<String> prefer) {}

    @Fn("Walk to empty single crop sticks and plant a seed from your inventory. Filtering by crop never matches unanalyzed generic seed bags (use slot or {unanalyzed = true} to plant unanalyzed bags for lens scanning).")
    @Example("cropsnh.plant({x = 10, y = 4, z = 20}, {slot = 0})")
    @Example("cropsnh.plant({x = 10, y = 4, z = 20}, {crop = \"cropsnh:carrot\", prefer = \"best\"})")
    @Example("cropsnh.plant({x = 10, y = 4, z = 20}, {unanalyzed = true})")
    @Note("You can also pass {item = \"minecraft:wheat_seeds\"} or another alternate seed item id.")
    @SeeAlso({"cropsnh.place_sticks", "cropsnh.scan_lens"})
    public static Pending<ActionResult> plant(ServerCall call, PlantArgs args) {
        String prefer = CropsNHLookups.parseSeedPrefer(args.prefer());
        Stacks.Which filter = null;
        if (args.item().isPresent()) {
            try {
                filter = args.item().get().in(call.her().inventory);
            } catch (BadValue bad) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, bad.getMessage(), null);
            }
        }
        ICropCard wantedCrop = args.crop().map(CropsNHLookups::resolveCropCard).orElse(null);
        Integer explicitSlot = args.slot().orElse(null);
        if (explicitSlot != null && (explicitSlot < 0 || explicitSlot > 35)) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "slot must be between 0 and 35; got " + explicitSlot, null);
        }
        return call.sync(new CropsNHActionTaskRecord(
            call, ActionKind.PLANT, args.pos(),
            false, explicitSlot, filter, wantedCrop,
            args.unanalyzed().orElse(false), prefer,
            false, null, 1));
    }

    // ---- scan_lens ----

    @Fn("Walk to CropsNH crop sticks holding cropsnh:plantLens and right-click to analyze the crop, returning the Plant Lens output lines and updated full status.")
    @Example("local res = cropsnh.scan_lens({x = 11, y = 4, z = 20})\nprint(res.status.crop_id, res.status.growth, res.status.gain, res.status.resistance)")
    @Note("Requires cropsnh:plantLens in your inventory; fails with no_material if missing.")
    @SeeAlso({"cropsnh.inspect", "cropsnh.scan"})
    public static Pending<ActionResult> scanLens(ServerCall call, PosArgs args) {
        return call.sync(new CropsNHActionTaskRecord(
            call, ActionKind.SCAN_LENS, args.pos(),
            false, null, null, null, false, "best",
            false, null, 1));
    }

    // ---- harvest ----

    public record SpadeOptArgs(
        @Doc("Position of the CropsNH crop sticks.") BlockPos pos,
        @Doc("Use a CropsNH spade (prefers reinforcedSpade) if carried to gain extra seed drops or handle seed-only crops.")
        @Omitted("true") Optional<Boolean> useSpade) {}

    @Fn("Walk to mature CropsNH crop sticks and right-click to harvest (defaults to using cropsnh:reinforcedSpade / cropsnh:spade if available; switches to empty hand otherwise to avoid intercepting right-clicks).")
    @Example("cropsnh.harvest({x = 10, y = 4, z = 20})")
    @SeeAlso({"cropsnh.uproot", "cropsnh.weed"})
    public static Pending<ActionResult> harvest(ServerCall call, SpadeOptArgs args) {
        return call.sync(new CropsNHActionTaskRecord(
            call, ActionKind.HARVEST, args.pos(),
            false, null, null, null, false, "best",
            args.useSpade().orElse(true), null, 1));
    }

    // ---- weed ----

    @Fn("Walk to weed-infested CropsNH crop sticks holding a CropsNH spade and right-click to remove weeds while keeping the sticks intact.")
    @Example("cropsnh.weed({x = 11, y = 4, z = 20})")
    @Note("Requires cropsnh:reinforcedSpade or cropsnh:spade in your inventory.")
    @SeeAlso({"cropsnh.scan", "cropsnh.apply"})
    public static Pending<ActionResult> weed(ServerCall call, PosArgs args) {
        return call.sync(new CropsNHActionTaskRecord(
            call, ActionKind.WEED, args.pos(),
            false, null, null, null, false, "best",
            true, null, 1));
    }

    // ---- uproot ----

    @Fn("Walk to CropsNH crop sticks and left-click safely to remove the planted crop or downgrade double cross sticks, preserving the single crop sticks block.")
    @Example("cropsnh.uproot({x = 11, y = 4, z = 20})")
    @SeeAlso({"cropsnh.harvest", "cropsnh.place_sticks"})
    public static Pending<ActionResult> uproot(ServerCall call, SpadeOptArgs args) {
        return call.sync(new CropsNHActionTaskRecord(
            call, ActionKind.UPROOT, args.pos(),
            false, null, null, null, false, "best",
            args.useSpade().orElse(true), null, 1));
    }

    // ---- apply ----

    public record ApplyArgs(
        @Doc("Position of the CropsNH crop sticks.") BlockPos pos,
        @Doc("What to apply: fertilizer, weed_ex, or cure.") String kind,
        @Doc("Optional explicit item ref (only used for fertilizer).")
        @Omitted("auto-pick best available fertilizer, weedEX, or plantCure") Optional<StackRef> item,
        @Doc("Maximum number of applications (1-" + MAX_APPLY_TIMES + ").")
        @Omitted("1") Optional<Integer> times) {}

    @Fn("Walk to CropsNH crop sticks and apply fertilizer, Weed-EX, or Plant Cure from your inventory, consuming real items/durability.")
    @Example("cropsnh.apply({x = 10, y = 4, z = 20}, \"fertilizer\", {times = 1})\ncropsnh.apply({x = 11, y = 4, z = 20}, \"weed_ex\", {times = 2})\ncropsnh.apply({x = 12, y = 4, z = 20}, \"cure\")")
    @SeeAlso({"cropsnh.scan", "cropsnh.inspect"})
    public static Pending<ActionResult> apply(ServerCall call, ApplyArgs args) {
        String kind = CropsNHLookups.parseApplyKind(args.kind());
        int times = CropsNHLookups.normalizeTimes(args.times(), MAX_APPLY_TIMES);
        Stacks.Which filter = null;
        if (args.item().isPresent()) {
            try {
                filter = args.item().get().in(call.her().inventory);
            } catch (BadValue bad) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, bad.getMessage(), null);
            }
        }
        return call.sync(new CropsNHActionTaskRecord(
            call, ActionKind.APPLY, args.pos(),
            false, null, filter, null, false, "best",
            false, kind, times));
    }
}
