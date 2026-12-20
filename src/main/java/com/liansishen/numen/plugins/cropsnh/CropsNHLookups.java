package com.liansishen.numen.plugins.cropsnh;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraftforge.common.BiomeDictionary;

import com.gtnewhorizon.cropsnh.api.IBreedingRequirement;
import com.gtnewhorizon.cropsnh.api.ICropCard;
import com.gtnewhorizon.cropsnh.api.ICropMutation;
import com.gtnewhorizon.cropsnh.api.IGrowthRequirement;
import com.gtnewhorizon.cropsnh.api.IMutationPool;
import com.gtnewhorizon.cropsnh.api.IPotencyData;
import com.gtnewhorizon.cropsnh.api.ISeedData;
import com.gtnewhorizon.cropsnh.api.ISeedStats;
import com.gtnewhorizon.cropsnh.farming.SeedStats;
import com.gtnewhorizon.cropsnh.farming.registries.CropRegistry;
import com.gtnewhorizon.cropsnh.farming.registries.FertilizerRegistry;
import com.gtnewhorizon.cropsnh.farming.registries.MutationRegistry;
import com.gtnewhorizon.cropsnh.farming.requirements.breeding.MachineOnlyBreedingRequirement;
import com.gtnewhorizon.cropsnh.init.CropsNHItems;
import com.gtnewhorizon.cropsnh.items.ItemGenericSeed;
import com.gtnewhorizon.cropsnh.items.blocks.ItemCropSticks;
import com.gtnewhorizon.cropsnh.items.tools.ItemPlantCure;
import com.gtnewhorizon.cropsnh.items.tools.ItemPlantLens;
import com.gtnewhorizon.cropsnh.items.tools.ItemReinforcedSpade;
import com.gtnewhorizon.cropsnh.items.tools.ItemSpadeNH;
import com.gtnewhorizon.cropsnh.items.tools.ItemWeedEX;
import com.gtnewhorizon.cropsnh.tileentity.TileEntityCropSticks;
import com.gtnewhorizon.cropsnh.utility.CropsNHUtils;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * CropsNH 只读解析、防透视快照、单步公开图鉴、背包工具/种子挑选以及纯 Java 参数校验助手。
 *
 * <p>纯 Java 校验方法不接触任何 MC 或 CropsNH 类，以便在脱离运行时的 JUnit 测试中直接验证。
 */
final class CropsNHLookups {

    private static final int MAX_LISTED_ITEMS = 24;
    private static final int MAX_POOL_MEMBERS = 32;

    private CropsNHLookups() {}

    // ---- 纯 Java 校验与规范化（无 MC / CropsNH 依赖） ----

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

    static String parseScanFilter(Optional<String> raw) {
        if (raw.isEmpty() || raw.get().trim().isEmpty()) {
            return "all";
        }
        String norm = raw.get().trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "all", "unanalyzed", "weeds", "mature", "sick", "empty", "cross", "crop" -> norm;
            default -> throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid filter \"" + raw.get()
                    + "\": expected all, unanalyzed, weeds, mature, sick, empty, cross, or crop",
                null);
        };
    }

    static String parseApplyKind(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "kind must be fertilizer, weed_ex, or cure",
                null);
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "fertilizer" -> "fertilizer";
            case "weed_ex", "weedex" -> "weed_ex";
            case "cure" -> "cure";
            default -> throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid kind \"" + raw + "\": expected fertilizer, weed_ex, or cure",
                null);
        };
    }

    static String parseSeedPrefer(Optional<String> raw) {
        if (raw.isEmpty() || raw.get().trim().isEmpty()) {
            return "best";
        }
        String norm = raw.get().trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "best", "worst", "any" -> norm;
            default -> throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid prefer \"" + raw.get() + "\": expected best, worst, or any",
                null);
        };
    }

    static int normalizeRadius(Optional<Integer> raw, int defaultValue, int maxValue) {
        int val = raw.orElse(defaultValue);
        if (val < 1 || val > maxValue) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "radius must be between 1 and " + maxValue + "; got " + val,
                null);
        }
        return val;
    }

    static int normalizeTimes(Optional<Integer> raw, int maxValue) {
        int val = raw.orElse(1);
        if (val < 1 || val > maxValue) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "times must be between 1 and " + maxValue + "; got " + val,
                null);
        }
        return val;
    }

    static int normalizeLimit(Optional<Integer> raw, int defaultValue, int maxValue) {
        int val = raw.orElse(defaultValue);
        if (val < 1 || val > maxValue) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "limit must be between 1 and " + maxValue + "; got " + val,
                null);
        }
        return val;
    }

    static int rankCropQuery(String wantedLower, String cropIdLower, String cropNameLower) {
        if (wantedLower == null || wantedLower.isEmpty()) {
            return -1;
        }
        String id = cropIdLower == null ? "" : cropIdLower;
        String name = cropNameLower == null ? "" : cropNameLower;
        if (id.equals(wantedLower) || name.equals(wantedLower)) {
            return 0;
        }
        int colon = id.indexOf(':');
        String shortId = colon >= 0 ? id.substring(colon + 1) : id;
        if (shortId.equals(wantedLower)) {
            return 1;
        }
        if (shortId.startsWith(wantedLower) || id.startsWith(wantedLower) || name.startsWith(wantedLower)) {
            return 2;
        }
        if (id.contains(wantedLower) || name.contains(wantedLower)) {
            return 3;
        }
        return -1;
    }

    // ---- 作物架脱敏快照 ----

    static String cropDisplayName(ICropCard crop) {
        if (crop == null) {
            return "";
        }
        String unloc = crop.getUnlocalizedName();
        if (unloc == null || unloc.isEmpty()) {
            return crop.getId();
        }
        String localized = stripFormatting(StatCollector.translateToLocal(unloc));
        return localized.isEmpty() ? crop.getId() : localized;
    }

    static String blockKeyWithMeta(WorldServer world, int x, int y, int z) {
        Block block = world.getBlock(x, y, z);
        if (block == null) {
            return McRegistries.AIR_ID;
        }
        String id = McRegistries.blockId(block);
        int meta = world.getBlockMetadata(x, y, z);
        return meta > 0 ? id + ":" + meta : id;
    }

    static String stackDisplayName(ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return "";
        }
        try {
            return stripFormatting(stack.getDisplayName());
        } catch (RuntimeException ignored) {
            return McRegistries.itemKeyAlwaysMeta(stack);
        }
    }

    static String formatStackLabel(ItemStack stack) {
        String key = McRegistries.itemKeyAlwaysMeta(stack);
        String name = stackDisplayName(stack);
        return name.isEmpty() || name.equals(key) ? key : key + " (" + name + ")";
    }

    static List<String> failedRequirementTexts(TileEntityCropSticks cropTe) {
        List<IGrowthRequirement> failed = cropTe.getFailedChecks();
        if (failed == null || failed.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>(failed.size());
        for (IGrowthRequirement req : failed) {
            if (req == null) {
                continue;
            }
            String text = stripFormatting(req.getDescription());
            if (!text.isEmpty()) {
                out.add(text);
            }
        }
        return out;
    }

    static CropsNHApi.CropStickStatus snapshot(WorldServer world, NumenPlayer her, BlockPos pos, TileEntityCropSticks te) {
        int x = pos.x();
        int y = pos.y();
        int z = pos.z();
        double dist = Math.round(Math.sqrt(her.getDistanceSq(x + 0.5, y + 0.5, z + 0.5)) * 10.0) / 10.0;
        boolean crossCrop = te.isCrossCrop();
        boolean hasCrop = te.hasCrop();
        boolean weed = te.hasWeed();
        boolean sick = te.isSick();
        boolean mature = te.isMature();
        int fert = te.getFertilizerStorage();
        int water = te.getWaterStorage();
        int weedEx = te.getWeedExStorage();
        String soilBlock = blockKeyWithMeta(world, x, y - 1, z);
        String subSoilBlock = blockKeyWithMeta(world, x, y - 2, z);
        boolean canSeeSky = world.canBlockSeeTheSky(x, y + 1, z);
        BiomeGenBase biome = world.getBiomeGenForCoordsBody(x, z);
        String biomeName = biome != null && biome.biomeName != null ? biome.biomeName : "unknown";
        List<String> biomeTags = new ArrayList<>();
        if (biome != null) {
            for (BiomeDictionary.Type tag : BiomeDictionary.getTypesForBiome(biome)) {
                biomeTags.add(tag.name());
            }
        }
        double humidity = biome != null ? Math.round(biome.rainfall * 100.0) / 100.0 : 0.0;
        int lightLevel = world.getBlockLightValue(x, y, z);
        int cropNeighbours = te.getNeighbours().size();

        if (!hasCrop || weed) {
            return new CropsNHApi.CropStickStatus(
                pos.immutable(), dist, crossCrop, hasCrop, weed,
                Optional.empty(), false, sick, mature,
                fert, water, weedEx,
                soilBlock, subSoilBlock, canSeeSky, biomeName, biomeTags, humidity, lightLevel, cropNeighbours,
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), List.of());
        }

        ISeedStats stats = te.getSeed().getStats();
        boolean analyzed = stats.isAnalyzed();
        if (!analyzed) {
            return new CropsNHApi.CropStickStatus(
                pos.immutable(), dist, crossCrop, true, false,
                Optional.of(Boolean.FALSE), true, sick, mature,
                fert, water, weedEx,
                soilBlock, subSoilBlock, canSeeSky, biomeName, biomeTags, humidity, lightLevel, cropNeighbours,
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), List.of());
        }

        ICropCard crop = te.getSeed().getCrop();
        List<String> failed = failedRequirementTexts(te);
        return new CropsNHApi.CropStickStatus(
            pos.immutable(), dist, crossCrop, true, false,
            Optional.of(Boolean.TRUE), false, sick, mature,
            fert, water, weedEx,
            soilBlock, subSoilBlock, canSeeSky, biomeName, biomeTags, humidity, lightLevel, cropNeighbours,
            Optional.of(crop.getId()),
            Optional.of(cropDisplayName(crop)),
            Optional.of(crop.getTier()),
            Optional.of((int) stats.getGrowth()),
            Optional.of((int) stats.getGain()),
            Optional.of((int) stats.getResistance()),
            Optional.of(te.getGrowthProgress()),
            Optional.of(crop.getGrowthDuration()),
            Optional.of(Math.round(te.getGrowthPercent() * 100.0f)),
            Optional.of(te.canHarvest()),
            Optional.of(te.canBreed()),
            Optional.of(te.canCross()),
            Optional.of(te.getNutrientScore()),
            Optional.of(te.calcGrowthRate()),
            failed);
    }

    static boolean matchesScanFilter(TileEntityCropSticks te, String filter) {
        return switch (filter) {
            case "all" -> true;
            case "unanalyzed" -> te.hasCrop() && !te.hasWeed() && !te.getSeed().getStats().isAnalyzed();
            case "weeds" -> te.hasWeed();
            case "mature" -> te.hasCrop() && !te.hasWeed() && te.isMature();
            case "sick" -> te.isSick();
            case "empty" -> !te.hasCrop() && !te.isCrossCrop();
            case "cross" -> te.isCrossCrop();
            case "crop" -> te.hasCrop() && !te.hasWeed();
            default -> true;
        };
    }

    // ---- 单品种公开图鉴（不做杂交树） ----

    static ICropCard resolveCropCard(String rawQuery) {
        if (rawQuery == null || rawQuery.trim().isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "query must not be blank", null);
        }
        String query = rawQuery.trim();
        ICropCard exact = CropRegistry.instance.get(query);
        if (exact != null && !exact.hideFromNEI()) {
            return exact;
        }
        String wanted = query.toLowerCase(Locale.ROOT);
        ICropCard best = null;
        int bestRank = Integer.MAX_VALUE;
        for (ICropCard cc : CropRegistry.instance.getAllInRegistrationOrder()) {
            if (cc == null || cc.hideFromNEI()) {
                continue;
            }
            int rank = rankCropQuery(
                wanted,
                cc.getId().toLowerCase(Locale.ROOT),
                cropDisplayName(cc).toLowerCase(Locale.ROOT));
            if (rank >= 0 && rank < bestRank) {
                bestRank = rank;
                best = cc;
                if (rank == 0) {
                    return best;
                }
            }
        }
        if (best != null) {
            return best;
        }
        // 尝试按替代种子注册名匹配（如 minecraft:wheat_seeds）
        for (ICropCard cc : CropRegistry.instance.getAllInRegistrationOrder()) {
            if (cc == null || cc.hideFromNEI()) {
                continue;
            }
            Collection<ItemStack> alts = cc.getAlternateSeeds();
            if (alts == null) {
                continue;
            }
            for (ItemStack alt : alts) {
                if (Stacks.isEmpty(alt)) {
                    continue;
                }
                String altKey = McRegistries.itemKeyAlwaysMeta(alt).toLowerCase(Locale.ROOT);
                String altBase = McRegistries.itemId(alt.getItem()).toLowerCase(Locale.ROOT);
                String altName = stackDisplayName(alt).toLowerCase(Locale.ROOT);
                if (altKey.equals(wanted) || altBase.equals(wanted) || altName.equals(wanted)) {
                    return cc;
                }
            }
        }
        throw new ApiError(
            ErrorKind.NOT_FOUND,
            "unknown crop \"" + query + "\"",
            "use cropsnh.search_crops to find valid crop ids or names");
    }

    static CropsNHApi.CropInfo buildCropInfo(ICropCard cc) {
        List<String> soils = formatStackList(cc.getSoilsForNEI(true), MAX_LISTED_ITEMS);
        List<String> subSoils = formatStackList(cc.getSubSoilsForNEI(true), MAX_LISTED_ITEMS);
        List<String> likedBiomes = new ArrayList<>();
        if (cc.getLikedBiomeTags() != null) {
            for (BiomeDictionary.Type t : cc.getLikedBiomeTags()) {
                likedBiomes.add(t.name());
            }
        }
        List<String> growthReqs = new ArrayList<>();
        if (cc.getGrowthRequirements() != null) {
            for (IGrowthRequirement req : cc.getGrowthRequirements()) {
                if (req == null) {
                    continue;
                }
                String desc = stripFormatting(req.getDescription());
                if (!desc.isEmpty()) {
                    growthReqs.add(desc);
                }
            }
        }
        List<String> altSeeds = new ArrayList<>();
        if (cc.getAlternateSeeds() != null) {
            for (ItemStack alt : cc.getAlternateSeeds()) {
                if (!Stacks.isEmpty(alt)) {
                    altSeeds.add(formatStackLabel(alt));
                }
            }
        }
        List<String> drops = new ArrayList<>();
        if (cc.getDropTable() != null) {
            List<Map.Entry<ItemStack, Integer>> sorted = new ArrayList<>(cc.getDropTable().entrySet());
            sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
            for (Map.Entry<ItemStack, Integer> entry : sorted) {
                if (Stacks.isEmpty(entry.getKey())) {
                    continue;
                }
                int pctBasis = entry.getValue();
                String pct = String.format(Locale.ROOT, "%.2f%%", pctBasis / 100.0);
                drops.add(formatStackLabel(entry.getKey()) + " @ " + pct);
            }
        }

        List<CropsNHApi.DirectMutation> mutationsTo = new ArrayList<>();
        List<CropsNHApi.DirectMutation> mutationsFrom = new ArrayList<>();
        Collection<ICropMutation> allDeterministic = MutationRegistry.instance.getDeterministicMutations();
        if (allDeterministic != null) {
            for (ICropMutation m : allDeterministic) {
                if (m == null || m.getOutput() == null || m.getOutput().hideFromNEI()) {
                    continue;
                }
                if (m.getOutput() == cc) {
                    mutationsTo.add(toDirectMutation(m));
                } else if (m.getParents() != null && m.getParents().contains(cc)) {
                    mutationsFrom.add(toDirectMutation(m));
                }
            }
        }

        List<CropsNHApi.MutationPoolInfo> pools = new ArrayList<>();
        Collection<IMutationPool> allPools = MutationRegistry.instance.getMutationPools();
        if (allPools != null) {
            for (IMutationPool pool : allPools) {
                if (pool == null || !pool.contains(cc)) {
                    continue;
                }
                String poolName = stripFormatting(StatCollector.translateToLocal(pool.getUnlocalisedName()));
                if (poolName.isEmpty()) {
                    poolName = pool.getUnlocalisedName();
                }
                List<String> members = new ArrayList<>();
                for (ICropCard member : pool.getMembers()) {
                    if (member == null || member.hideFromNEI()) {
                        continue;
                    }
                    if (members.size() >= MAX_POOL_MEMBERS) {
                        members.add("... (truncated)");
                        break;
                    }
                    members.add(member.getId());
                }
                pools.add(new CropsNHApi.MutationPoolInfo(poolName, members));
            }
        }

        return new CropsNHApi.CropInfo(
            cc.getId(),
            cropDisplayName(cc),
            cc.getTier(),
            cc.getGrowthDuration(),
            Math.round(cc.getDropChance() * 100.0) / 100.0,
            Math.round(cc.getCrossingThreshold() * 100.0) / 100.0,
            Math.round(cc.getBreedingThreshold() * 100.0) / 100.0,
            cc.getBreedingThreshold() >= 0.0f,
            cc.getCrossingThreshold() >= 0.0f,
            cc.startsSpreadingWeedsAt(),
            Math.round(cc.getEntityDamage() * 100.0) / 100.0,
            soils,
            subSoils,
            likedBiomes,
            growthReqs,
            altSeeds,
            drops,
            mutationsTo,
            mutationsFrom,
            pools);
    }

    private static CropsNHApi.DirectMutation toDirectMutation(ICropMutation m) {
        List<String> parents = new ArrayList<>();
        if (m.getParents() != null) {
            for (ICropCard p : m.getParents()) {
                if (p != null) {
                    parents.add(p.getId());
                }
            }
        }
        List<String> reqs = new ArrayList<>();
        boolean machineOnly = false;
        if (m.getRequirements() != null) {
            for (IBreedingRequirement req : m.getRequirements()) {
                if (req == null) {
                    continue;
                }
                if (req instanceof MachineOnlyBreedingRequirement) {
                    machineOnly = true;
                }
                String desc = stripFormatting(req.getDescription());
                if (!desc.isEmpty()) {
                    reqs.add(desc);
                }
            }
        }
        List<String> subSoils = formatStackList(m.getSubSoilsForNEI(true), MAX_LISTED_ITEMS);
        return new CropsNHApi.DirectMutation(m.getOutput().getId(), parents, reqs, subSoils, machineOnly);
    }

    private static List<String> formatStackList(List<ItemStack> stacks, int cap) {
        if (stacks == null || stacks.isEmpty()) {
            return List.of();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (ItemStack stack : stacks) {
            if (Stacks.isEmpty(stack)) {
                continue;
            }
            unique.add(formatStackLabel(stack));
            if (unique.size() >= cap) {
                break;
            }
        }
        return new ArrayList<>(unique);
    }

    static CropsNHApi.CropSearchResult searchCrops(String rawQuery, int limit, Optional<Integer> tierFilter) {
        String wanted = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        if (wanted.isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "query must not be blank", null);
        }
        record Ranked(int rank, CropsNHApi.CropSearchEntry entry) {}
        List<Ranked> matched = new ArrayList<>();
        for (ICropCard cc : CropRegistry.instance.getAllInRegistrationOrder()) {
            if (cc == null || cc.hideFromNEI()) {
                continue;
            }
            if (tierFilter.isPresent() && cc.getTier() != tierFilter.get()) {
                continue;
            }
            String id = cc.getId();
            String name = cropDisplayName(cc);
            int rank = rankCropQuery(wanted, id.toLowerCase(Locale.ROOT), name.toLowerCase(Locale.ROOT));
            if (rank < 0) {
                rank = matchSecondaryText(wanted, cc);
            }
            if (rank < 0) {
                continue;
            }
            matched.add(new Ranked(
                rank,
                new CropsNHApi.CropSearchEntry(
                    id,
                    name,
                    cc.getTier(),
                    cc.getBreedingThreshold() >= 0.0f,
                    cc.getCrossingThreshold() >= 0.0f)));
        }
        matched.sort(Comparator.comparingInt(Ranked::rank)
            .thenComparingInt(r -> r.entry().tier())
            .thenComparing(r -> r.entry().cropId()));
        int omitted = Math.max(0, matched.size() - limit);
        List<CropsNHApi.CropSearchEntry> items = new ArrayList<>(matched.size() - omitted);
        for (int i = 0; i < matched.size() - omitted; i++) {
            items.add(matched.get(i).entry());
        }
        return new CropsNHApi.CropSearchResult(items, omitted == 0 ? Optional.empty() : Optional.of(omitted));
    }

    private static int matchSecondaryText(String wanted, ICropCard cc) {
        if (cc.getAlternateSeeds() != null) {
            for (ItemStack alt : cc.getAlternateSeeds()) {
                if (Stacks.isEmpty(alt)) {
                    continue;
                }
                if (McRegistries.itemKeyAlwaysMeta(alt).toLowerCase(Locale.ROOT).contains(wanted)
                    || stackDisplayName(alt).toLowerCase(Locale.ROOT).contains(wanted)) {
                    return 4;
                }
            }
        }
        if (cc.getDropTable() != null) {
            for (ItemStack drop : cc.getDropTable().keySet()) {
                if (Stacks.isEmpty(drop)) {
                    continue;
                }
                if (McRegistries.itemKeyAlwaysMeta(drop).toLowerCase(Locale.ROOT).contains(wanted)
                    || stackDisplayName(drop).toLowerCase(Locale.ROOT).contains(wanted)) {
                    return 5;
                }
            }
        }
        return -1;
    }

    // ---- 背包工具 / 耗材 / 种子挑选（严格不侧信道透视未分析种袋） ----

    static int findPlantLensSlot(InventoryPlayer inv) {
        for (int i = 0; i < inv.mainInventory.length; i++) {
            ItemStack stack = inv.mainInventory[i];
            if (!Stacks.isEmpty(stack) && stack.getItem() instanceof ItemPlantLens) {
                return i;
            }
        }
        return -1;
    }

    static int findSpadeSlot(InventoryPlayer inv) {
        int fallback = -1;
        for (int i = 0; i < inv.mainInventory.length; i++) {
            ItemStack stack = inv.mainInventory[i];
            if (Stacks.isEmpty(stack)) {
                continue;
            }
            if (stack.getItem() instanceof ItemReinforcedSpade) {
                return i;
            }
            if (fallback < 0 && stack.getItem() instanceof ItemSpadeNH) {
                fallback = i;
            }
        }
        return fallback;
    }

    static int findWeedExSlot(InventoryPlayer inv) {
        for (int i = 0; i < inv.mainInventory.length; i++) {
            ItemStack stack = inv.mainInventory[i];
            if (!Stacks.isEmpty(stack) && stack.getItem() instanceof ItemWeedEX) {
                return i;
            }
        }
        return -1;
    }

    static int findPlantCureSlot(InventoryPlayer inv) {
        for (int i = 0; i < inv.mainInventory.length; i++) {
            ItemStack stack = inv.mainInventory[i];
            if (!Stacks.isEmpty(stack) && stack.getItem() instanceof ItemPlantCure) {
                return i;
            }
        }
        return -1;
    }

    static int countCropSticks(InventoryPlayer inv) {
        int total = 0;
        for (ItemStack stack : inv.mainInventory) {
            if (!Stacks.isEmpty(stack) && stack.getItem() instanceof ItemCropSticks) {
                total += stack.stackSize;
            }
        }
        return total;
    }

    static int findCropSticksSlot(InventoryPlayer inv, int minCount) {
        int fallback = -1;
        for (int i = 0; i < inv.mainInventory.length; i++) {
            ItemStack stack = inv.mainInventory[i];
            if (Stacks.isEmpty(stack) || !(stack.getItem() instanceof ItemCropSticks)) {
                continue;
            }
            if (stack.stackSize >= minCount) {
                return i;
            }
            if (fallback < 0) {
                fallback = i;
            }
        }
        return fallback;
    }

    static int findFertilizerSlot(InventoryPlayer inv, Stacks.Which explicitFilter) {
        int bestSlot = -1;
        int bestScore = -1;
        for (int i = 0; i < inv.mainInventory.length; i++) {
            ItemStack stack = inv.mainInventory[i];
            if (Stacks.isEmpty(stack)) {
                continue;
            }
            if (explicitFilter != null && !explicitFilter.matches(stack)) {
                continue;
            }
            IPotencyData data = FertilizerRegistry.instance.getPotency(stack);
            if (data == null || stack.stackSize < data.getUnitsConsumedPerApplication()) {
                continue;
            }
            int score = stack.getItem() == CropsNHItems.fertilizer ? Integer.MAX_VALUE : data.getPotency();
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    static boolean isRightClickInterceptItem(ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return false;
        }
        Item item = stack.getItem();
        if (item instanceof ItemCropSticks
            || item instanceof ItemPlantLens
            || item instanceof ItemWeedEX
            || item instanceof ItemPlantCure
            || item instanceof ItemGenericSeed) {
            return true;
        }
        if (FertilizerRegistry.instance.getPotency(stack) != null) {
            return true;
        }
        return CropsNHUtils.getSeedData(stack, true, false) != null;
    }

    /**
     * 按规则选取种子槽位。
     *
     * <p>严禁侧信道透视：当按 {@code wantedCrop} 选种时，任何未分析（{@code !stats.isAnalyzed()}）的 {@link ItemGenericSeed}
     * 一律跳过！种植未分析种袋必须显式传 {@code explicitSlot} 或 {@code unanalyzedOnly = true}。
     */
    static int findSeedSlot(
        InventoryPlayer inv,
        Integer explicitSlot,
        Stacks.Which itemFilter,
        ICropCard wantedCrop,
        boolean unanalyzedOnly,
        String prefer) {
        if (explicitSlot != null) {
            if (explicitSlot < 0 || explicitSlot >= inv.mainInventory.length) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "slot " + explicitSlot + " is out of range (0-35)", null);
            }
            ItemStack stack = inv.mainInventory[explicitSlot];
            if (Stacks.isEmpty(stack) || CropsNHUtils.getSeedData(stack, true, false) == null) {
                return -1;
            }
            return explicitSlot;
        }
        if (unanalyzedOnly) {
            for (int i = 0; i < inv.mainInventory.length; i++) {
                ItemStack stack = inv.mainInventory[i];
                if (Stacks.isEmpty(stack) || !(stack.getItem() instanceof ItemGenericSeed)) {
                    continue;
                }
                if (itemFilter != null && !itemFilter.matches(stack)) {
                    continue;
                }
                ISeedStats stats = SeedStats.getStatsFromStack(stack);
                if (stats == null || !stats.isAnalyzed()) {
                    return i;
                }
            }
            return -1;
        }
        if (wantedCrop != null) {
            int bestSlot = -1;
            int bestSum = "worst".equals(prefer) ? Integer.MAX_VALUE : Integer.MIN_VALUE;
            boolean bestGeneric = false;
            for (int i = 0; i < inv.mainInventory.length; i++) {
                ItemStack stack = inv.mainInventory[i];
                if (Stacks.isEmpty(stack)) {
                    continue;
                }
                if (itemFilter != null && !itemFilter.matches(stack)) {
                    continue;
                }
                boolean isGeneric = stack.getItem() instanceof ItemGenericSeed;
                if (isGeneric) {
                    ISeedStats stats = SeedStats.getStatsFromStack(stack);
                    // 核心防透视门禁：绝不按品种匹配未分析通用种袋
                    if (stats == null || !stats.isAnalyzed()) {
                        continue;
                    }
                }
                ISeedData data = CropsNHUtils.getSeedData(stack, true, true);
                if (data == null || data.getCrop() != wantedCrop) {
                    continue;
                }
                if ("any".equals(prefer)) {
                    return i;
                }
                ISeedStats stats = data.getStats();
                int sum = stats.getGrowth() + stats.getGain() + stats.getResistance();
                boolean better = bestSlot < 0
                    || ("worst".equals(prefer) ? sum < bestSum : sum > bestSum)
                    || (sum == bestSum && isGeneric && !bestGeneric);
                if (better) {
                    bestSlot = i;
                    bestSum = sum;
                    bestGeneric = isGeneric;
                }
            }
            return bestSlot;
        }
        if (itemFilter != null) {
            for (int i = 0; i < inv.mainInventory.length; i++) {
                ItemStack stack = inv.mainInventory[i];
                if (!Stacks.isEmpty(stack) && itemFilter.matches(stack)
                    && CropsNHUtils.getSeedData(stack, true, false) != null) {
                    return i;
                }
            }
            return -1;
        }
        // 未传任何过滤条件时：优先挑选已分析通用种子或替代种子，最后兜底未分析通用种子
        int unanalyzedFallback = -1;
        for (int i = 0; i < inv.mainInventory.length; i++) {
            ItemStack stack = inv.mainInventory[i];
            if (Stacks.isEmpty(stack)) {
                continue;
            }
            ISeedData data = CropsNHUtils.getSeedData(stack, true, false);
            if (data == null) {
                continue;
            }
            if (stack.getItem() instanceof ItemGenericSeed && !data.getStats().isAnalyzed()) {
                if (unanalyzedFallback < 0) {
                    unanalyzedFallback = i;
                }
                continue;
            }
            return i;
        }
        return unanalyzedFallback;
    }
}
