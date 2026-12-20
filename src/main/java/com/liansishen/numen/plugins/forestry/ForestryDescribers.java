package com.liansishen.numen.plugins.forestry;

import java.util.List;
import java.util.Optional;

import net.minecraft.block.Block;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidHandler;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.describe.Describer;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.plugins.forestry.ForestryLookups.BeeSummary;
import com.liansishen.numen.plugins.forestry.ForestryLookups.BeeTraits;
import com.liansishen.numen.plugins.forestry.ForestryLookups.HousingError;
import com.liansishen.numen.plugins.forestry.ForestryLookups.HousingStatus;

import forestry.api.apiculture.BeeManager;
import forestry.api.apiculture.IBeeHousing;
import forestry.api.apiculture.IHiveFrame;
import forestry.api.core.IErrorLogicSource;
import forestry.apiculture.blocks.BlockBeehives;
import forestry.apiculture.items.ItemBeealyzer;
import forestry.apiculture.items.ItemRegistryApiculture;
import forestry.core.inventory.InventoryAnalyzer;
import forestry.core.items.ItemScoop;
import forestry.plugins.PluginApiculture;

/**
 * Forestry 物品与方块摘要：严格遵守未分析保护，未分析蜜蜂绝不暴露隐性基因、纯种、世代、属性或配偶。
 */
final class ForestryDescribers {

    private ForestryDescribers() {}

    static Describer<ItemStack> itemDescriber() {
        return Describer.of(NumenForestry.NAMESPACE, ForestryItemSummary.class, ForestryDescribers::describeItem);
    }

    static Describer<BlockPos> blockDescriber() {
        return Describer.of(NumenForestry.NAMESPACE, ForestryBlockSummary.class, ForestryDescribers::describeBlock);
    }

    public record ForestryItemSummary(
        @Doc("Bee caste when item is a bee: drone, princess, queen, or larvae.") Optional<String> forestryBeeType,
        @Doc("Whether this bee has been analyzed (false hides secondary species, purity, generation, traits, and mate).") Optional<Boolean> forestryAnalyzed,
        @Doc("Visible primary bee species UID.") Optional<String> forestrySpeciesId,
        @Doc("Visible primary bee species display name.") Optional<String> forestrySpeciesName,
        @Doc("True for Pristine Stock, false for Ignoble Stock (princess/queen only).") Optional<Boolean> forestryPristine,
        @Doc("Current remaining lifespan ticks (queen only).") Optional<Integer> forestryHealth,
        @Doc("Maximum lifespan ticks (queen only).") Optional<Integer> forestryMaxHealth,
        @Doc("Secondary species UID (analyzed bees only).") Optional<String> forestrySecondarySpeciesId,
        @Doc("Secondary species display name (analyzed bees only).") Optional<String> forestrySecondarySpeciesName,
        @Doc("True when primary and secondary species match (analyzed bees only).") Optional<Boolean> forestryPureSpecies,
        @Doc("Generations bred from wild stock (analyzed bees only).") Optional<Integer> forestryGeneration,
        @Doc("Active speed modifier (analyzed bees only).") Optional<Double> forestrySpeed,
        @Doc("Active lifespan value (analyzed bees only).") Optional<Integer> forestryLifespan,
        @Doc("Active fertility value (analyzed bees only).") Optional<Integer> forestryFertility,
        @Doc("Active nocturnal flag (analyzed bees only).") Optional<Boolean> forestryNocturnal,
        @Doc("Active rain tolerance flag (analyzed bees only).") Optional<Boolean> forestryTolerantFlyer,
        @Doc("Active cave dwelling flag (analyzed bees only).") Optional<Boolean> forestryCaveDwelling,
        @Doc("Active flower type id (analyzed bees only).") Optional<String> forestryFlowerType,
        @Doc("Mate primary species UID (analyzed queen only).") Optional<String> forestryMateSpeciesId,
        @Doc("Forestry tool or consumable role: beealyzer, scoop, frame, honey_drop, or honeydew.") Optional<String> forestryToolRole) {}

    private static ForestryItemSummary describeItem(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return null;
        }
        if (BeeManager.beeRoot != null && BeeManager.beeRoot.isMember(stack)) {
            BeeSummary bee = ForestryLookups.describeBee(stack, true);
            if (bee == null) {
                return null;
            }
            if (!bee.analyzed()) {
                return new ForestryItemSummary(
                    Optional.of(bee.beeType()),
                    Optional.of(Boolean.FALSE),
                    Optional.of(bee.speciesId()),
                    Optional.of(bee.speciesName()),
                    bee.pristine(),
                    bee.health(),
                    bee.maxHealth(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty());
            }
            BeeTraits act = bee.activeTraits().orElse(null);
            return new ForestryItemSummary(
                Optional.of(bee.beeType()),
                Optional.of(Boolean.TRUE),
                Optional.of(bee.speciesId()),
                Optional.of(bee.speciesName()),
                bee.pristine(),
                bee.health(),
                bee.maxHealth(),
                bee.secondarySpeciesId(),
                bee.secondarySpeciesName(),
                bee.pureSpecies(),
                bee.generation(),
                act != null ? Optional.of(act.speed()) : Optional.empty(),
                act != null ? Optional.of(act.lifespan()) : Optional.empty(),
                act != null ? Optional.of(act.fertility()) : Optional.empty(),
                act != null ? Optional.of(act.nocturnal()) : Optional.empty(),
                act != null ? Optional.of(act.tolerantFlyer()) : Optional.empty(),
                act != null ? Optional.of(act.caveDwelling()) : Optional.empty(),
                act != null && !act.flowerType().isEmpty() ? Optional.of(act.flowerType()) : Optional.empty(),
                bee.mate().map(ForestryLookups.BeeMateSummary::speciesId),
                Optional.empty());
        }

        String role = toolRole(stack);
        if (role == null) {
            return null;
        }
        return new ForestryItemSummary(
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(role));
    }

    private static String toolRole(ItemStack stack) {
        Item item = stack.getItem();
        if (item == null) {
            return null;
        }
        if (item instanceof ItemBeealyzer) {
            return "beealyzer";
        }
        if (item instanceof IHiveFrame) {
            return "frame";
        }
        if (item instanceof ItemScoop) {
            return "scoop";
        }
        try {
            if (item.getToolClasses(stack).contains("scoop")) {
                return "scoop";
            }
        } catch (RuntimeException ignored) {}
        ItemRegistryApiculture beeItems = PluginApiculture.items;
        if (beeItems != null) {
            if (item == beeItems.honeyDrop) {
                return "honey_drop";
            }
            if (item == beeItems.honeydew) {
                return "honeydew";
            }
        }
        return null;
    }

    public record ForestryBlockSummary(
        @Doc("Forestry block type: apiary, beehouse, alveary, analyzer, beehive, or other.") String forestryBlockType,
        @Doc("True when a bee housing is assembled and ready.") Optional<Boolean> forestryAssembled,
        @Doc("Climate temperature tier enum for bee housings.") Optional<String> forestryTemperature,
        @Doc("Climate humidity tier enum for bee housings.") Optional<String> forestryHumidity,
        @Doc("Breeding/production progress percent (0-100).") Optional<Integer> forestryProgressPercent,
        @Doc("Active error codes reported by housing or analyzer.") Optional<List<String>> forestryErrors,
        @Doc("Visible primary species UID of queen/princess in slot 0.") Optional<String> forestryQueenSpecies,
        @Doc("Whether queen/princess in slot 0 is analyzed.") Optional<Boolean> forestryQueenAnalyzed,
        @Doc("Visible primary species UID of drone in slot 1.") Optional<String> forestryDroneSpecies,
        @Doc("Occupied product slot count (slots 2-8).") Optional<Integer> forestryProductCount,
        @Doc("Installed hive frame count (Apiary only).") Optional<Integer> forestryFrameCount,
        @Doc("Honey fluid stored in Analyzer (mB).") Optional<Integer> forestryHoneyMb,
        @Doc("Honey tank capacity in Analyzer (mB).") Optional<Integer> forestryHoneyCapacityMb,
        @Doc("True when Analyzer currently holds a specimen.") Optional<Boolean> forestryHasSpecimen,
        @Doc("Wild beehive type: forest, meadows, desert, jungle, end, snow, swamp, or swarm.") Optional<String> forestryHiveType,
        @Doc("True when a scoop is required to harvest bees from this block.") Optional<Boolean> forestryRequiresScoop) {}

    private static ForestryBlockSummary describeBlock(NumenPlayer her, BlockPos pos) {
        WorldServer world = her.getServerForPlayer();
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (te instanceof IBeeHousing housing) {
            HousingStatus st = ForestryLookups.snapshotHousing(world, her, pos, te, housing);
            List<String> errorCodes = st.errors().stream().map(HousingError::code).toList();
            return new ForestryBlockSummary(
                st.housingType(),
                Optional.of(st.assembled()),
                Optional.of(st.temperature()),
                Optional.of(st.humidity()),
                Optional.of(st.progressPercent()),
                Optional.of(errorCodes),
                st.queen().map(BeeSummary::speciesId),
                st.queen().map(BeeSummary::analyzed),
                st.drone().map(BeeSummary::speciesId),
                Optional.of(st.productSlotsUsed()),
                Optional.of(st.frames().size()),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty());
        }
        if (te != null && "forestry.core.tiles.TileAnalyzer".equals(te.getClass().getName())) {
            // 通过通用接口读取，避免编译期触发 TileAnalyzer 可选 BuildCraft 接口解析
            int honeyMb = 0;
            int capMb = 0;
            if (te instanceof IFluidHandler fluidHandler) {
                FluidTankInfo[] infos = fluidHandler.getTankInfo(ForgeDirection.UNKNOWN);
                if (infos != null && infos.length > 0 && infos[0] != null) {
                    capMb = infos[0].capacity;
                    honeyMb = infos[0].fluid != null ? infos[0].fluid.amount : 0;
                }
            }
            List<String> errorCodes = (te instanceof IErrorLogicSource errSrc && errSrc.getErrorLogic() != null)
                ? ForestryLookups.readErrors(errSrc.getErrorLogic().getErrorStates())
                    .stream().map(HousingError::code).toList()
                : List.of();
            boolean hasSpecimen = te instanceof IInventory inv
                && !Stacks.isEmpty(inv.getStackInSlot(InventoryAnalyzer.SLOT_ANALYZE));
            return new ForestryBlockSummary(
                "analyzer",
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(errorCodes),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(honeyMb),
                Optional.of(capMb),
                Optional.of(hasSpecimen),
                Optional.empty(), Optional.empty());
        }
        Block block = world.getBlock(pos.x(), pos.y(), pos.z());
        if (block instanceof BlockBeehives) {
            int meta = world.getBlockMetadata(pos.x(), pos.y(), pos.z());
            return new ForestryBlockSummary(
                "beehive",
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(ForestryLookups.hiveTypeName(meta)),
                Optional.of(Boolean.TRUE));
        }
        return null;
    }
}
