package com.liansishen.numen.plugins.cropsnh;

import java.util.List;
import java.util.Optional;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;

import com.gtnewhorizon.cropsnh.api.ICropCard;
import com.gtnewhorizon.cropsnh.api.ISeedStats;
import com.gtnewhorizon.cropsnh.farming.SeedStats;
import com.gtnewhorizon.cropsnh.farming.registries.CropRegistry;
import com.gtnewhorizon.cropsnh.init.CropsNHItems;
import com.gtnewhorizon.cropsnh.items.ItemGenericSeed;
import com.gtnewhorizon.cropsnh.items.blocks.ItemCropSticks;
import com.gtnewhorizon.cropsnh.items.tools.ItemPlantCure;
import com.gtnewhorizon.cropsnh.items.tools.ItemPlantLens;
import com.gtnewhorizon.cropsnh.items.tools.ItemReinforcedSpade;
import com.gtnewhorizon.cropsnh.items.tools.ItemSpade;
import com.gtnewhorizon.cropsnh.items.tools.ItemWeedEX;
import com.gtnewhorizon.cropsnh.tileentity.TileEntityCropSticks;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.describe.Describer;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;

/**
 * CropsNH 物品与作物架方块摘要：严格遵守未分析保护，未分析种子/作物绝不暴露品种、Tier、三维属性、精确进度或失败条件。
 */
final class CropsNHDescribers {

    private CropsNHDescribers() {}

    static Describer<ItemStack> itemDescriber() {
        return Describer.of(NumenCropsNH.NAMESPACE, CropsNHItemSummary.class, CropsNHDescribers::describeItem);
    }

    static Describer<BlockPos> blockDescriber() {
        return Describer.of(NumenCropsNH.NAMESPACE, CropsNHBlockSummary.class, CropsNHDescribers::describeBlock);
    }

    public record CropsNHItemSummary(
        @Doc("Whether this CropsNH generic seed has been analyzed (false hides species and stats).") Optional<Boolean> cropsnhAnalyzed,
        @Doc("Analyzed crop id, e.g. cropsnh:carrot (omitted when unanalyzed).") Optional<String> cropsnhCropId,
        @Doc("Analyzed crop display name (omitted when unanalyzed).") Optional<String> cropsnhCropName,
        @Doc("Analyzed crop tier (omitted when unanalyzed).") Optional<Integer> cropsnhTier,
        @Doc("Analyzed Growth stat (omitted when unanalyzed).") Optional<Integer> cropsnhGrowth,
        @Doc("Analyzed Gain stat (omitted when unanalyzed).") Optional<Integer> cropsnhGain,
        @Doc("Analyzed Resistance stat (omitted when unanalyzed).") Optional<Integer> cropsnhResistance,
        @Doc("Whether this analyzed crop can breed on crop sticks.") Optional<Boolean> cropsnhCanBreedOnSticks,
        @Doc("Whether this analyzed crop can cross-replicate to adjacent cross sticks.") Optional<Boolean> cropsnhCanCross,
        @Doc("CropsNH tool or consumable role: plant_lens, reinforced_spade, spade, weed_ex, plant_cure, crop_sticks, or fertilizer.") Optional<String> cropsnhToolRole) {}

    private static CropsNHItemSummary describeItem(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return null;
        }
        Item item = stack.getItem();
        if (item instanceof ItemGenericSeed) {
            ISeedStats stats = SeedStats.getStatsFromStack(stack);
            if (stats == null || !stats.isAnalyzed()) {
                return new CropsNHItemSummary(
                    Optional.of(Boolean.FALSE),
                    Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty());
            }
            ICropCard crop = CropRegistry.instance.get(stack, false);
            if (crop == null) {
                return new CropsNHItemSummary(
                    Optional.of(Boolean.TRUE),
                    Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.of((int) stats.getGrowth()),
                    Optional.of((int) stats.getGain()),
                    Optional.of((int) stats.getResistance()),
                    Optional.empty(), Optional.empty(), Optional.empty());
            }
            return new CropsNHItemSummary(
                Optional.of(Boolean.TRUE),
                Optional.of(crop.getId()),
                Optional.of(CropsNHLookups.cropDisplayName(crop)),
                Optional.of(crop.getTier()),
                Optional.of((int) stats.getGrowth()),
                Optional.of((int) stats.getGain()),
                Optional.of((int) stats.getResistance()),
                Optional.of(crop.getBreedingThreshold() >= 0.0f),
                Optional.of(crop.getCrossingThreshold() >= 0.0f),
                Optional.empty());
        }

        String id = McRegistries.itemId(item);
        if (id == null || !id.startsWith("cropsnh:")) {
            return null;
        }
        String role = toolRole(item);
        if (role == null) {
            return null;
        }
        return new CropsNHItemSummary(
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.of(role));
    }

    private static String toolRole(Item item) {
        if (item instanceof ItemPlantLens) {
            return "plant_lens";
        }
        if (item instanceof ItemReinforcedSpade) {
            return "reinforced_spade";
        }
        if (item instanceof ItemSpade) {
            return "spade";
        }
        if (item instanceof ItemWeedEX) {
            return "weed_ex";
        }
        if (item instanceof ItemPlantCure) {
            return "plant_cure";
        }
        if (item instanceof ItemCropSticks) {
            return "crop_sticks";
        }
        if (item == CropsNHItems.fertilizer) {
            return "fertilizer";
        }
        return null;
    }

    public record CropsNHBlockSummary(
        @Doc("True if this block has double cross crop sticks for breeding.") boolean cropsnhCrossCrop,
        @Doc("True if a crop or weed is currently planted in these sticks.") boolean cropsnhHasCrop,
        @Doc("True if the sticks are overrun by weeds.") boolean cropsnhWeed,
        @Doc("True if the planted crop is sick.") boolean cropsnhSick,
        @Doc("True if the planted crop is mature.") boolean cropsnhMature,
        @Doc("Stored fertilizer level (0-200; manual apply caps at 100, Crop Manager reaches 200).") int cropsnhFertilizer,
        @Doc("Stored water level (0-100+).") int cropsnhWater,
        @Doc("Stored Weed-EX protection level (0-100).") int cropsnhWeedEx,
        @Doc("Whether the planted non-weed crop is analyzed (false hides species, stats, exact progress, and failed requirements).") Optional<Boolean> cropsnhAnalyzed,
        @Doc("Analyzed crop id (omitted when unanalyzed).") Optional<String> cropsnhCropId,
        @Doc("Analyzed crop display name (omitted when unanalyzed).") Optional<String> cropsnhCropName,
        @Doc("Analyzed crop tier (omitted when unanalyzed).") Optional<Integer> cropsnhTier,
        @Doc("Analyzed Growth stat (omitted when unanalyzed).") Optional<Integer> cropsnhGrowth,
        @Doc("Analyzed Gain stat (omitted when unanalyzed).") Optional<Integer> cropsnhGain,
        @Doc("Analyzed Resistance stat (omitted when unanalyzed).") Optional<Integer> cropsnhResistance,
        @Doc("Growth percentage 0-100 (only shown when analyzed).") Optional<Integer> cropsnhGrowthPercent,
        @Doc("Whether the analyzed crop can currently be harvested.") Optional<Boolean> cropsnhCanHarvest,
        @Doc("Whether the analyzed crop is mature enough to breed.") Optional<Boolean> cropsnhCanBreed,
        @Doc("Whether the analyzed crop is mature enough to cross-replicate.") Optional<Boolean> cropsnhCanCross,
        @Doc("Failed growth requirement descriptions (only shown when analyzed).") Optional<List<String>> cropsnhFailedRequirements) {}

    private static CropsNHBlockSummary describeBlock(NumenPlayer her, BlockPos pos) {
        WorldServer world = her.getServerForPlayer();
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof TileEntityCropSticks cropTe)) {
            return null;
        }
        boolean crossCrop = cropTe.isCrossCrop();
        boolean hasCrop = cropTe.hasCrop();
        boolean weed = cropTe.hasWeed();
        boolean sick = cropTe.isSick();
        boolean mature = cropTe.isMature();
        int fert = cropTe.getFertilizerStorage();
        int water = cropTe.getWaterStorage();
        int weedEx = cropTe.getWeedExStorage();

        if (!hasCrop || weed) {
            return new CropsNHBlockSummary(
                crossCrop, hasCrop, weed, sick, mature, fert, water, weedEx,
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        ISeedStats stats = cropTe.getSeed().getStats();
        boolean analyzed = stats.isAnalyzed();
        if (!analyzed) {
            return new CropsNHBlockSummary(
                crossCrop, true, false, sick, mature, fert, water, weedEx,
                Optional.of(Boolean.FALSE),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        ICropCard crop = cropTe.getSeed().getCrop();
        List<String> failed = CropsNHLookups.failedRequirementTexts(cropTe);
        return new CropsNHBlockSummary(
            crossCrop, true, false, sick, mature, fert, water, weedEx,
            Optional.of(Boolean.TRUE),
            Optional.of(crop.getId()),
            Optional.of(CropsNHLookups.cropDisplayName(crop)),
            Optional.of(crop.getTier()),
            Optional.of((int) stats.getGrowth()),
            Optional.of((int) stats.getGain()),
            Optional.of((int) stats.getResistance()),
            Optional.of(Math.round(cropTe.getGrowthPercent() * 100.0f)),
            Optional.of(cropTe.canHarvest()),
            Optional.of(cropTe.canBreed()),
            Optional.of(cropTe.canCross()),
            failed.isEmpty() ? Optional.empty() : Optional.of(failed));
    }
}
