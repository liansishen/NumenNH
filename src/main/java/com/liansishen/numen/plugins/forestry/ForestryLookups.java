package com.liansishen.numen.plugins.forestry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.StatCollector;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import forestry.api.apiculture.BeeManager;
import forestry.api.apiculture.EnumBeeChromosome;
import forestry.api.apiculture.EnumBeeType;
import forestry.api.apiculture.IAlleleBeeEffect;
import forestry.api.apiculture.IAlleleBeeSpecies;
import forestry.api.apiculture.IBee;
import forestry.api.apiculture.IBeeGenome;
import forestry.api.apiculture.IBeeHousing;
import forestry.api.apiculture.IBeeHousingInventory;
import forestry.api.apiculture.IBeeMutation;
import forestry.api.apiculture.IBeeRoot;
import forestry.api.apiculture.IHiveFrame;
import forestry.api.core.IErrorState;
import forestry.api.genetics.AlleleManager;
import forestry.api.genetics.IAllele;
import forestry.api.genetics.IAlleleArea;
import forestry.api.genetics.IAlleleBoolean;
import forestry.api.genetics.IAlleleFloat;
import forestry.api.genetics.IAlleleFlowers;
import forestry.api.genetics.IAlleleInteger;
import forestry.api.genetics.IAlleleTolerance;
import forestry.api.genetics.IFlowerProvider;
import forestry.api.multiblock.IMultiblockController;
import forestry.apiculture.IApiary;
import forestry.apiculture.InventoryBeeHousing;
import forestry.apiculture.inventory.InventoryApiary;
import forestry.apiculture.multiblock.TileAlveary;
import forestry.apiculture.tiles.TileBeehouse;
import forestry.core.tiles.IClimatised;

/**
 * Forestry 养蜂插件纯 Java 校验工具与核心查询/脱敏快照辅助。
 *
 * <p>纯 Java 参数校验方法不引用任何 Minecraft/Forestry 类，供无运行环境的 JUnit 单测直接调用。
 */
final class ForestryLookups {

    private static final int INVENTORY_SLOTS = 36;

    private static final Set<String> SCAN_FILTERS = Set.of(
        "all", "working", "error", "needs_bee", "has_products", "ready_mate");

    private static final Set<String> PUT_ROLES = Set.of("auto", "queen", "princess", "drone");

    private static final Set<String> TAKE_KINDS = Set.of(
        "all", "bees", "items", "princess", "drone", "queen", "drone_slot", "frame");

    private static final Set<String> ANALYZE_FUELS = Set.of("auto", "honey_drop", "honeydew");

    private static final Set<String> BEE_TYPE_FILTERS = Set.of("all", "princess", "drone", "queen", "larvae");

    private ForestryLookups() {}

    // ---- 纯 Java 参数校验与文本/排序辅助 ----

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
        String v = raw.orElse("all").trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) {
            return "all";
        }
        if (!SCAN_FILTERS.contains(v)) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid filter \"" + v + "\": expected one of " + String.join(", ", SCAN_FILTERS),
                null);
        }
        return v;
    }

    static String parsePutRole(Optional<String> raw) {
        String v = raw.orElse("auto").trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) {
            return "auto";
        }
        if (!PUT_ROLES.contains(v)) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid role \"" + v + "\": expected one of " + String.join(", ", PUT_ROLES),
                null);
        }
        return v;
    }

    static String parseTakeKind(Optional<String> raw) {
        String v = raw.orElse("all").trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) {
            return "all";
        }
        if (!TAKE_KINDS.contains(v)) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid kind \"" + v + "\": expected one of " + String.join(", ", TAKE_KINDS),
                null);
        }
        return v;
    }

    static String parseAnalyzeFuel(Optional<String> raw) {
        String v = raw.orElse("auto").trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) {
            return "auto";
        }
        if (!ANALYZE_FUELS.contains(v)) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid fuel \"" + v + "\": expected one of " + String.join(", ", ANALYZE_FUELS),
                null);
        }
        return v;
    }

    static String parseBeeTypeFilter(Optional<String> raw) {
        String v = raw.orElse("all").trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) {
            return "all";
        }
        if (!BEE_TYPE_FILTERS.contains(v)) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid bee_type \"" + v + "\": expected one of " + String.join(", ", BEE_TYPE_FILTERS),
                null);
        }
        return v;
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

    static int normalizeCount(Optional<Integer> raw, int defaultValue, int maxValue) {
        int val = raw.orElse(defaultValue);
        if (val < 1 || val > maxValue) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "count must be between 1 and " + maxValue + "; got " + val,
                null);
        }
        return val;
    }

    static int normalizeInventorySlot(int slot) {
        if (slot < 0 || slot >= INVENTORY_SLOTS) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "slot must be between 0 and " + (INVENTORY_SLOTS - 1) + "; got " + slot,
                null);
        }
        return slot;
    }

    static int rankSpeciesQuery(String query, String uid, String displayName, String binomial) {
        if (query == null) {
            return -1;
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return -1;
        }
        String id = uid == null ? "" : uid.trim().toLowerCase(Locale.ROOT);
        String name = displayName == null ? "" : stripFormatting(displayName).toLowerCase(Locale.ROOT);
        String bio = binomial == null ? "" : binomial.trim().toLowerCase(Locale.ROOT);
        String shortUid = stripSpeciesPrefix(id);

        if (id.equals(q)) {
            return 0;
        }
        if (shortUid.equals(q) || name.equals(q) || (!bio.isEmpty() && bio.equals(q))) {
            return 1;
        }
        boolean hasNamespaceDot = q.indexOf('.') >= 0;
        if ((hasNamespaceDot && id.startsWith(q)) || shortUid.startsWith(q) || name.startsWith(q) || bio.startsWith(q)) {
            return 2;
        }
        if ((hasNamespaceDot && id.contains(q)) || shortUid.contains(q) || name.contains(q) || bio.contains(q)) {
            return 3;
        }
        return -1;
    }

    private static String stripSpeciesPrefix(String lowerUid) {
        int dot = lowerUid.lastIndexOf('.');
        String tail = dot >= 0 ? lowerUid.substring(dot + 1) : lowerUid;
        if (tail.startsWith("species") && tail.length() > "species".length()) {
            return tail.substring("species".length());
        }
        return tail;
    }

    static String hiveTypeName(int meta) {
        return switch (meta) {
            case 0 -> "legacy";
            case 1 -> "forest";
            case 2 -> "meadows";
            case 3 -> "desert";
            case 4 -> "jungle";
            case 5 -> "end";
            case 6 -> "snow";
            case 7 -> "swamp";
            case 8 -> "swarm";
            default -> "unknown";
        };
    }

    static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    // ---- API 公共数据结构（严格禁用 float，一律使用 double） ----

    @Doc("One side (active or inactive) of a bee genome's traits.")
    public record BeeTraits(
        @Doc("Production speed modifier.") double speed,
        @Doc("Speed allele label.") String speedName,
        @Doc("Lifespan in bee cycles.") int lifespan,
        @Doc("Lifespan allele label.") String lifespanName,
        @Doc("Offspring drone count per queen lifecycle.") int fertility,
        @Doc("Temperature tolerance enum, e.g. NONE, BOTH_1, UP_2.") String temperatureTolerance,
        @Doc("Humidity tolerance enum, e.g. NONE, BOTH_1, DOWN_1.") String humidityTolerance,
        @Doc("Whether the bee works during the alternate day/night phase (nocturnal trait).") boolean nocturnal,
        @Doc("Whether the bee can work during rain.") boolean tolerantFlyer,
        @Doc("Whether the bee can work without direct sky access.") boolean caveDwelling,
        @Doc("Flower provider description.") String flowerProvider,
        @Doc("Flower registry type id, e.g. flowersVanilla.") String flowerType,
        @Doc("Pollination/flowering speed integer.") int flowering,
        @Doc("Territory size [x, y, z].") List<Integer> territory,
        @Doc("Effect allele UID.") String effectId,
        @Doc("Effect allele label.") String effectName) {}

    @Doc("Mate genome summary (only shown when the queen itself is analyzed).")
    public record BeeMateSummary(
        @Doc("Mate primary species UID.") String speciesId,
        @Doc("Mate primary species name.") String speciesName,
        @Doc("Mate secondary species UID.") String secondarySpeciesId,
        @Doc("Mate secondary species name.") String secondarySpeciesName,
        @Doc("True if mate primary and secondary species match.") boolean pureSpecies,
        @Doc("Mate active traits.") Optional<BeeTraits> activeTraits,
        @Doc("Mate inactive traits.") Optional<BeeTraits> inactiveTraits) {}

    @Doc("Redaction-safe bee snapshot. Unanalyzed bees never expose secondary species, purity, generation, traits, or mate.")
    public record BeeSummary(
        @Doc("Bee caste: drone, princess, queen, or larvae.") String beeType,
        @Doc("Whether this bee has been analyzed by a Beealyzer or Analyzer.") boolean analyzed,
        @Doc("Visible primary species UID.") String speciesId,
        @Doc("Visible primary species display name.") String speciesName,
        @Doc("True for Pristine Stock, false for Ignoble Stock (princess/queen only).") Optional<Boolean> pristine,
        @Doc("Current remaining lifespan ticks (queen only).") Optional<Integer> health,
        @Doc("Maximum lifespan ticks (queen only).") Optional<Integer> maxHealth,
        @Doc("True when this bee still needs a Beealyzer to reveal hidden genetics.") boolean needsAlyzer,
        @Doc("Secondary species UID (analyzed only).") Optional<String> secondarySpeciesId,
        @Doc("Secondary species display name (analyzed only).") Optional<String> secondarySpeciesName,
        @Doc("True when primary and secondary species match (analyzed only).") Optional<Boolean> pureSpecies,
        @Doc("Generations bred from wild stock (analyzed only).") Optional<Integer> generation,
        @Doc("Active chromosome traits (analyzed and detailed view only).") Optional<BeeTraits> activeTraits,
        @Doc("Inactive chromosome traits (analyzed and detailed view only).") Optional<BeeTraits> inactiveTraits,
        @Doc("Queen's mate genome summary (analyzed queen and detailed view only).") Optional<BeeMateSummary> mate) {}

    @Doc("Active error state reported by a Forestry bee housing or machine.")
    public record HousingError(
        @Doc("Unique error code, e.g. Forestry:noFlower.") String code,
        @Doc("Localized error description.") String description) {}

    @Doc("One occupied slot inside a bee housing.")
    public record HousingSlotItem(
        @Doc("Underlying housing inventory slot index.") int slot,
        @Doc("Item id[:meta].") String item,
        @Doc("Display name.") String name,
        @Doc("Stack size.") int count,
        @Doc("Redacted bee summary when this item is a bee.") Optional<BeeSummary> bee) {}

    @Doc("One installed hive frame in an Apiary.")
    public record FrameSlotInfo(
        @Doc("Underlying apiary frame slot index (9-11).") int slot,
        @Doc("Frame item id[:meta].") String item,
        @Doc("Display name.") String name,
        @Doc("Damage already used.") int damage,
        @Doc("Maximum durability.") int maxDamage,
        @Doc("Remaining durability.") int remaining) {}

    @Doc("Full status snapshot of a Forestry bee housing.")
    public record HousingStatus(
        @Doc("Block position of the bee housing.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("Housing type: apiary, beehouse, alveary, or other.") String housingType,
        @Doc("True when the housing is ready/assembled.") boolean assembled,
        @Doc("Biome name at this housing.") String biome,
        @Doc("Climate temperature tier enum.") String temperature,
        @Doc("Climate humidity tier enum.") String humidity,
        @Doc("Exact biome temperature value.") double exactTemperature,
        @Doc("Exact biome rainfall humidity value.") double exactHumidity,
        @Doc("True if the block above the housing sees the sky.") boolean canSeeSky,
        @Doc("Light level above the housing.") int lightLevel,
        @Doc("Current breeding/production progress percent (0-100).") int progressPercent,
        @Doc("True when the housing reports no blocking errors and is assembled.") boolean canWork,
        @Doc("Active error states reported by the housing.") List<HousingError> errors,
        @Doc("Queen or princess in slot 0 (redacted if unanalyzed).") Optional<BeeSummary> queen,
        @Doc("Drone in slot 1 (redacted if unanalyzed).") Optional<BeeSummary> drone,
        @Doc("Drone stack count in slot 1.") int droneCount,
        @Doc("Number of occupied product slots (slots 2-8).") int productSlotsUsed,
        @Doc("Total product slots (7 for standard housings).") int productSlotsTotal,
        @Doc("Items currently inside product slots (bees are redacted if unanalyzed).") List<HousingSlotItem> products,
        @Doc("Total frame slots (3 for Apiary, 0 otherwise).") int frameSlotsTotal,
        @Doc("Installed hive frames.") List<FrameSlotInfo> frames) {}

    @Doc("One product or specialty entry for a bee species.")
    public record SpeciesProduct(
        @Doc("Item id[:meta].") String item,
        @Doc("Display name.") String name,
        @Doc("Base drop chance per cycle (0.0-1.0).") double chance) {}

    @Doc("One direct single-step mutation edge (never a multi-step breeding tree).")
    public record MutationStep(
        @Doc("First parent species UID.") String parent1Id,
        @Doc("First parent species display name.") String parent1Name,
        @Doc("Second parent species UID.") String parent2Id,
        @Doc("Second parent species display name.") String parent2Name,
        @Doc("Result species UID.") String resultId,
        @Doc("Result species display name.") String resultName,
        @Doc("Base mutation chance in percent (0-100).") double baseChance,
        @Doc("Special mutation conditions (biome, temperature, time, block, etc.).") List<String> specialConditions) {}

    @Doc("Public species lookup hit.")
    public record SpeciesHit(
        @Doc("Species UID.") String uid,
        @Doc("Display name.") String name,
        @Doc("Scientific binomial suffix.") String binomial,
        @Doc("Preferred temperature tier.") String temperature,
        @Doc("Preferred humidity tier.") String humidity,
        @Doc("True if naturally nocturnal.") boolean nocturnal,
        @Doc("Regular products.") List<SpeciesProduct> products,
        @Doc("Specialty products (require jubilant bee).") List<SpeciesProduct> specialties) {}

    @Doc("Single-step NEI-equivalent details for one public bee species.")
    public record SpeciesInfo(
        @Doc("Species UID.") String uid,
        @Doc("Display name.") String name,
        @Doc("Scientific binomial suffix.") String binomial,
        @Doc("Classification branch name.") String branch,
        @Doc("Preferred temperature tier.") String temperature,
        @Doc("Preferred humidity tier.") String humidity,
        @Doc("True if naturally nocturnal.") boolean nocturnal,
        @Doc("Default template traits for this species.") Optional<BeeTraits> defaultTraits,
        @Doc("Regular products.") List<SpeciesProduct> products,
        @Doc("Specialty products (require jubilant bee).") List<SpeciesProduct> specialties,
        @Doc("Direct single-step parent pairs that mutate into this species (up to mutation_limit).") List<MutationStep> directMutationsTo,
        @Doc("Direct single-step mutations where this species acts as a parent (up to mutation_limit).") List<MutationStep> directMutationsFrom,
        @Doc("Total non-secret parent mutations producing this species.") int totalMutationsTo,
        @Doc("Total non-secret child mutations using this species.") int totalMutationsFrom) {}

    // ---- 蜜蜂与基因组读取（严格反透视） ----

    static BeeSummary describeBee(ItemStack stack, boolean includeTraits) {
        IBeeRoot root = BeeManager.beeRoot;
        if (root == null || Stacks.isEmpty(stack) || !root.isMember(stack)) {
            return null;
        }
        EnumBeeType type = root.getType(stack);
        if (type == null || type == EnumBeeType.NONE) {
            return null;
        }
        IBee bee = root.getMember(stack);
        if (bee == null || bee.getGenome() == null || bee.getGenome().getPrimary() == null) {
            return null;
        }
        IBeeGenome genome = bee.getGenome();
        IAlleleBeeSpecies primary = genome.getPrimary();
        boolean analyzed = bee.isAnalyzed();
        Optional<Boolean> pristine = (type == EnumBeeType.PRINCESS || type == EnumBeeType.QUEEN)
            ? Optional.of(bee.isNatural())
            : Optional.empty();
        Optional<Integer> health = type == EnumBeeType.QUEEN ? Optional.of(bee.getHealth()) : Optional.empty();
        Optional<Integer> maxHealth = type == EnumBeeType.QUEEN ? Optional.of(bee.getMaxHealth()) : Optional.empty();

        // 严格反透视：未分析蜜蜂绝不返回隐性品种、纯种、世代、染色体属性或配偶
        if (!analyzed) {
            return new BeeSummary(
                type.getName(),
                false,
                primary.getUID(),
                speciesDisplayName(primary),
                pristine,
                health,
                maxHealth,
                true,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
        }

        IAlleleBeeSpecies secondary = genome.getSecondary();
        String secondaryUid = secondary != null ? secondary.getUID() : primary.getUID();
        String secondaryName = secondary != null ? speciesDisplayName(secondary) : speciesDisplayName(primary);
        boolean pure = primary.getUID().equals(secondaryUid);

        Optional<BeeTraits> activeTraits = includeTraits
            ? Optional.of(readTraits(genome, true))
            : Optional.empty();
        Optional<BeeTraits> inactiveTraits = includeTraits
            ? Optional.of(readTraits(genome, false))
            : Optional.empty();

        Optional<BeeMateSummary> mate = Optional.empty();
        if (includeTraits && type == EnumBeeType.QUEEN && bee.getMate() != null && bee.getMate().getPrimary() != null) {
            IBeeGenome mg = bee.getMate();
            IAlleleBeeSpecies mp = mg.getPrimary();
            IAlleleBeeSpecies ms = mg.getSecondary();
            String msUid = ms != null ? ms.getUID() : mp.getUID();
            String msName = ms != null ? speciesDisplayName(ms) : speciesDisplayName(mp);
            mate = Optional.of(new BeeMateSummary(
                mp.getUID(),
                speciesDisplayName(mp),
                msUid,
                msName,
                mp.getUID().equals(msUid),
                Optional.of(readTraits(mg, true)),
                Optional.of(readTraits(mg, false))));
        }

        return new BeeSummary(
            type.getName(),
            true,
            primary.getUID(),
            speciesDisplayName(primary),
            pristine,
            health,
            maxHealth,
            false,
            Optional.of(secondaryUid),
            Optional.of(secondaryName),
            Optional.of(pure),
            Optional.of(bee.getGeneration()),
            activeTraits,
            inactiveTraits,
            mate);
    }

    static BeeTraits readTraits(IBeeGenome genome, boolean active) {
        IAllele speedAllele = allele(genome, EnumBeeChromosome.SPEED, active);
        IAllele lifespanAllele = allele(genome, EnumBeeChromosome.LIFESPAN, active);
        IAllele fertilityAllele = allele(genome, EnumBeeChromosome.FERTILITY, active);
        IAllele tempTolAllele = allele(genome, EnumBeeChromosome.TEMPERATURE_TOLERANCE, active);
        IAllele humidTolAllele = allele(genome, EnumBeeChromosome.HUMIDITY_TOLERANCE, active);
        IAllele nocturnalAllele = allele(genome, EnumBeeChromosome.NOCTURNAL, active);
        IAllele flyerAllele = allele(genome, EnumBeeChromosome.TOLERANT_FLYER, active);
        IAllele caveAllele = allele(genome, EnumBeeChromosome.CAVE_DWELLING, active);
        IAllele flowerAllele = allele(genome, EnumBeeChromosome.FLOWER_PROVIDER, active);
        IAllele floweringAllele = allele(genome, EnumBeeChromosome.FLOWERING, active);
        IAllele territoryAllele = allele(genome, EnumBeeChromosome.TERRITORY, active);
        IAllele effectAllele = allele(genome, EnumBeeChromosome.EFFECT, active);

        double speed = speedAllele instanceof IAlleleFloat af ? round2(af.getValue()) : round2(genome.getSpeed());
        String speedName = alleleLabel(speedAllele, String.valueOf(speed));

        int lifespan = lifespanAllele instanceof IAlleleInteger ai ? ai.getValue() : genome.getLifespan();
        String lifespanName = alleleLabel(lifespanAllele, String.valueOf(lifespan));

        int fertility = fertilityAllele instanceof IAlleleInteger ai ? ai.getValue() : genome.getFertility();

        String tempTol = tempTolAllele instanceof IAlleleTolerance at && at.getValue() != null
            ? at.getValue().name()
            : String.valueOf(genome.getToleranceTemp());
        String humidTol = humidTolAllele instanceof IAlleleTolerance at && at.getValue() != null
            ? at.getValue().name()
            : String.valueOf(genome.getToleranceHumid());

        boolean nocturnal = nocturnalAllele instanceof IAlleleBoolean ab ? ab.getValue() : genome.getNocturnal();
        boolean tolerantFlyer = flyerAllele instanceof IAlleleBoolean ab ? ab.getValue() : genome.getTolerantFlyer();
        boolean caveDwelling = caveAllele instanceof IAlleleBoolean ab ? ab.getValue() : genome.getCaveDwelling();

        IFlowerProvider provider = flowerAllele instanceof IAlleleFlowers af ? af.getProvider() : genome.getFlowerProvider();
        String flowerProvider = provider != null ? stripFormatting(provider.getDescription()) : "unknown";
        String flowerType = provider != null && provider.getFlowerType() != null ? provider.getFlowerType() : "";

        int flowering = floweringAllele instanceof IAlleleInteger ai ? ai.getValue() : genome.getFlowering();

        int[] rawArea = territoryAllele instanceof IAlleleArea aa && aa.getValue() != null && aa.getValue().length == 3
            ? aa.getValue()
            : genome.getTerritory();
        List<Integer> territory = (rawArea != null && rawArea.length == 3)
            ? List.of(rawArea[0], rawArea[1], rawArea[2])
            : List.of(0, 0, 0);

        String effectId = effectAllele instanceof IAlleleBeeEffect eff ? eff.getUID()
            : (effectAllele != null ? effectAllele.getUID() : "unknown");
        String effectName = alleleLabel(effectAllele, effectId);

        return new BeeTraits(
            speed,
            speedName,
            lifespan,
            lifespanName,
            fertility,
            tempTol,
            humidTol,
            nocturnal,
            tolerantFlyer,
            caveDwelling,
            flowerProvider,
            flowerType,
            flowering,
            territory,
            effectId,
            effectName);
    }

    private static IAllele allele(IBeeGenome genome, EnumBeeChromosome chromosome, boolean active) {
        return active ? genome.getActiveAllele(chromosome) : genome.getInactiveAllele(chromosome);
    }

    private static String alleleLabel(IAllele allele, String fallback) {
        if (allele == null) {
            return fallback;
        }
        String n = stripFormatting(allele.getName());
        return n.isEmpty() ? allele.getUID() : n;
    }

    static String speciesDisplayName(IAlleleBeeSpecies species) {
        if (species == null) {
            return "unknown";
        }
        String n = stripFormatting(species.getName());
        if (!n.isEmpty()) {
            return n;
        }
        return species.getUID();
    }

    static String stackDisplayName(ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return "";
        }
        String n = stripFormatting(stack.getDisplayName());
        if (!n.isEmpty()) {
            return n;
        }
        return McRegistries.itemKeyAlwaysMeta(stack);
    }

    // ---- 蜂房/错误状态快照 ----

    static String housingType(TileEntity te) {
        if (te instanceof IApiary) {
            return "apiary";
        }
        if (te instanceof TileBeehouse) {
            return "beehouse";
        }
        if (te instanceof TileAlveary) {
            return "alveary";
        }
        return "other";
    }

    static boolean isHousingAssembled(TileEntity te) {
        if (te instanceof TileAlveary alveary) {
            if (!alveary.getMultiblockLogic().isConnected()) {
                return false;
            }
            IMultiblockController controller = alveary.getMultiblockLogic().getController();
            return controller != null && controller.isAssembled();
        }
        return te instanceof IBeeHousing;
    }

    static List<HousingError> readErrors(Iterable<IErrorState> states) {
        List<HousingError> out = new ArrayList<>();
        if (states == null) {
            return out;
        }
        for (IErrorState state : states) {
            if (state != null) {
                out.add(formatError(state));
            }
        }
        out.sort(Comparator.comparing(HousingError::code));
        return out;
    }

    static HousingError formatError(IErrorState state) {
        String code = state.getUniqueName() != null ? state.getUniqueName() : "unknown";
        String descKey = state.getDescription();
        String desc = "";
        if (descKey != null && !descKey.isEmpty()) {
            String forKey = "for." + descKey;
            if (StatCollector.canTranslate(forKey)) {
                desc = stripFormatting(StatCollector.translateToLocal(forKey));
            } else if (StatCollector.canTranslate(descKey)) {
                desc = stripFormatting(StatCollector.translateToLocal(descKey));
            }
        }
        if (desc.isEmpty()) {
            desc = code;
        }
        return new HousingError(code, desc);
    }

    static HousingStatus snapshotHousing(WorldServer world, NumenPlayer her, BlockPos pos, TileEntity te, IBeeHousing housing) {
        double dist = Math.round(Math.sqrt(her.getDistanceSq(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5)) * 10.0) / 10.0;
        String type = housingType(te);
        boolean assembled = isHousingAssembled(te);
        BiomeGenBase biomeObj = world.getBiomeGenForCoords(pos.x(), pos.z());
        String biomeName = biomeObj != null && biomeObj.biomeName != null ? biomeObj.biomeName : "unknown";

        if (!assembled) {
            return new HousingStatus(
                pos.immutable(),
                dist,
                type,
                false,
                biomeName,
                "UNKNOWN",
                "UNKNOWN",
                0.0,
                0.0,
                world.canBlockSeeTheSky(pos.x(), pos.y() + 1, pos.z()),
                world.getBlockLightValue(pos.x(), pos.y() + 1, pos.z()),
                0,
                false,
                List.of(new HousingError("numen:notAssembled", "Alveary multiblock is not assembled")),
                Optional.empty(),
                Optional.empty(),
                0,
                0,
                0,
                List.of(),
                0,
                List.of());
        }

        String temp = housing.getTemperature() != null ? housing.getTemperature().name() : "UNKNOWN";
        String humid = housing.getHumidity() != null ? housing.getHumidity().name() : "UNKNOWN";
        double exactTemp = te instanceof IClimatised clim
            ? round2(clim.getExactTemperature())
            : (biomeObj != null ? round2(biomeObj.getFloatTemperature(pos.x(), pos.y(), pos.z())) : 0.0);
        double exactHumid = te instanceof IClimatised clim
            ? round2(clim.getExactHumidity())
            : (biomeObj != null ? round2(biomeObj.rainfall) : 0.0);
        boolean canSeeSky = housing.canBlockSeeTheSky();
        int light = housing.getBlockLightValue();
        int progress = housing.getBeekeepingLogic() != null ? housing.getBeekeepingLogic().getBeeProgressPercent() : 0;
        List<HousingError> errors = housing.getErrorLogic() != null
            ? readErrors(housing.getErrorLogic().getErrorStates())
            : List.of();
        boolean canWork = errors.isEmpty();

        IBeeHousingInventory beeInv = housing.getBeeInventory();
        ItemStack queenStack = beeInv != null ? beeInv.getQueen() : null;
        ItemStack droneStack = beeInv != null ? beeInv.getDrone() : null;
        Optional<BeeSummary> queen = Optional.ofNullable(describeBee(queenStack, false));
        Optional<BeeSummary> drone = Optional.ofNullable(describeBee(droneStack, false));
        int droneCount = Stacks.isEmpty(droneStack) ? 0 : droneStack.stackSize;

        List<HousingSlotItem> products = new ArrayList<>();
        List<FrameSlotInfo> frames = new ArrayList<>();
        int frameSlotsTotal = 0;

        if (te instanceof IInventory inv) {
            int maxProd = Math.min(inv.getSizeInventory(), InventoryBeeHousing.SLOT_PRODUCT_1 + InventoryBeeHousing.SLOT_PRODUCT_COUNT);
            for (int i = InventoryBeeHousing.SLOT_PRODUCT_1; i < maxProd; i++) {
                ItemStack s = inv.getStackInSlot(i);
                if (!Stacks.isEmpty(s)) {
                    products.add(new HousingSlotItem(
                        i,
                        McRegistries.itemKeyAlwaysMeta(s),
                        stackDisplayName(s),
                        s.stackSize,
                        Optional.ofNullable(describeBee(s, false))));
                }
            }
            if (te instanceof IApiary || beeInv instanceof InventoryApiary) {
                frameSlotsTotal = InventoryApiary.SLOT_FRAMES_COUNT;
                int maxFrame = Math.min(inv.getSizeInventory(), InventoryApiary.SLOT_FRAMES_1 + InventoryApiary.SLOT_FRAMES_COUNT);
                for (int i = InventoryApiary.SLOT_FRAMES_1; i < maxFrame; i++) {
                    ItemStack s = inv.getStackInSlot(i);
                    if (!Stacks.isEmpty(s) && s.getItem() instanceof IHiveFrame) {
                        int maxDmg = s.getMaxDamage();
                        int dmg = s.getItemDamage();
                        int rem = maxDmg > 0 ? Math.max(0, maxDmg - dmg) : -1;
                        frames.add(new FrameSlotInfo(
                            i,
                            McRegistries.itemKeyAlwaysMeta(s),
                            stackDisplayName(s),
                            dmg,
                            maxDmg,
                            rem));
                    }
                }
            }
        }

        return new HousingStatus(
            pos.immutable(),
            dist,
            type,
            true,
            biomeName,
            temp,
            humid,
            exactTemp,
            exactHumid,
            canSeeSky,
            light,
            progress,
            canWork,
            errors,
            queen,
            drone,
            droneCount,
            products.size(),
            InventoryBeeHousing.SLOT_PRODUCT_COUNT,
            products,
            frameSlotsTotal,
            frames);
    }

    // ---- 单步公开图鉴（绝不做杂交树） ----

    static List<IAlleleBeeSpecies> allPublicSpecies() {
        IBeeRoot root = BeeManager.beeRoot;
        if (root == null) {
            return List.of();
        }
        Map<String, IAlleleBeeSpecies> map = new LinkedHashMap<>();
        try {
            for (IBee tpl : root.getIndividualTemplates()) {
                if (tpl == null || tpl.getGenome() == null) {
                    continue;
                }
                addIfPublic(map, tpl.getGenome().getPrimary());
            }
        } catch (RuntimeException ignored) {}
        try {
            Collection<IAllele> registered = AlleleManager.alleleRegistry.getRegisteredAlleles(EnumBeeChromosome.SPECIES);
            if (registered != null) {
                for (IAllele a : registered) {
                    if (a instanceof IAlleleBeeSpecies sp) {
                        addIfPublic(map, sp);
                    }
                }
            }
        } catch (RuntimeException ignored) {}
        List<IAlleleBeeSpecies> out = new ArrayList<>(map.values());
        out.sort(Comparator.comparing(IAlleleBeeSpecies::getUID));
        return out;
    }

    private static void addIfPublic(Map<String, IAlleleBeeSpecies> map, IAlleleBeeSpecies sp) {
        if (sp == null || sp.getUID() == null) {
            return;
        }
        // 注：Forestry 4.x 中只有 6 种地表野生蜂巢蜂未设 isSecret()，其余 Common/Cultivated 等育种蜂种
        // 均用 isSecret() 仅隐藏于创造栏而仍公开显示在 NEI 图鉴中，故此处仅排除黑名单蜂种（突变仍跳过 m.isSecret()）。
        if (AlleleManager.alleleRegistry != null && AlleleManager.alleleRegistry.isBlacklisted(sp.getUID())) {
            return;
        }
        map.putIfAbsent(sp.getUID(), sp);
    }

    static IAlleleBeeSpecies findPublicSpecies(String query) {
        if (query == null || query.trim().isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "query must not be empty", null);
        }
        IAlleleBeeSpecies best = null;
        int bestRank = Integer.MAX_VALUE;
        for (IAlleleBeeSpecies sp : allPublicSpecies()) {
            int rank = rankSpeciesQuery(query, sp.getUID(), speciesDisplayName(sp), sp.getBinomial());
            if (rank >= 0 && rank < bestRank) {
                bestRank = rank;
                best = sp;
                if (rank == 0) {
                    break;
                }
            }
        }
        return best;
    }

    static List<SpeciesProduct> readProductList(Map<ItemStack, Float> raw) {
        List<SpeciesProduct> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (Map.Entry<ItemStack, Float> entry : raw.entrySet()) {
            ItemStack st = entry.getKey();
            if (Stacks.isEmpty(st)) {
                continue;
            }
            double chance = entry.getValue() != null ? round2(entry.getValue().doubleValue()) : 0.0;
            out.add(new SpeciesProduct(McRegistries.itemKeyAlwaysMeta(st), stackDisplayName(st), chance));
        }
        out.sort(Comparator.comparingDouble(SpeciesProduct::chance).reversed().thenComparing(SpeciesProduct::item));
        return out;
    }

    static SpeciesHit toSpeciesHit(IAlleleBeeSpecies sp) {
        return new SpeciesHit(
            sp.getUID(),
            speciesDisplayName(sp),
            sp.getBinomial() != null ? sp.getBinomial() : "",
            sp.getTemperature() != null ? sp.getTemperature().name() : "UNKNOWN",
            sp.getHumidity() != null ? sp.getHumidity().name() : "UNKNOWN",
            sp.isNocturnal(),
            readProductList(sp.getProductChances()),
            readProductList(sp.getSpecialtyChances()));
    }

    static SpeciesInfo toSpeciesInfo(IAlleleBeeSpecies sp) {
        return toSpeciesInfo(sp, 15);
    }

    static SpeciesInfo toSpeciesInfo(IAlleleBeeSpecies sp, int mutationLimit) {
        int cap = Math.max(1, Math.min(mutationLimit, 100));
        IBeeRoot root = BeeManager.beeRoot;
        Optional<BeeTraits> defaultTraits = Optional.empty();
        if (root != null) {
            try {
                IAllele[] tpl = root.getTemplate(sp.getUID());
                if (tpl != null) {
                    IBeeGenome g = root.templateAsGenome(tpl);
                    if (g != null) {
                        defaultTraits = Optional.of(readTraits(g, true));
                    }
                }
            } catch (RuntimeException ignored) {}
        }

        List<MutationStep> toList = new ArrayList<>();
        List<MutationStep> fromList = new ArrayList<>();
        if (root != null) {
            String targetUid = sp.getUID();
            for (IBeeMutation m : root.getMutations(false)) {
                if (m == null || m.isSecret()) {
                    continue;
                }
                IAlleleBeeSpecies p1 = m.getAllele0() instanceof IAlleleBeeSpecies b ? b : null;
                IAlleleBeeSpecies p2 = m.getAllele1() instanceof IAlleleBeeSpecies b ? b : null;
                IAllele[] tpl = m.getTemplate();
                IAlleleBeeSpecies res = (tpl != null && tpl.length > 0 && tpl[0] instanceof IAlleleBeeSpecies b) ? b : null;
                if (p1 == null || p2 == null || res == null) {
                    continue;
                }
                boolean isTo = targetUid.equals(res.getUID());
                boolean isFrom = targetUid.equals(p1.getUID()) || targetUid.equals(p2.getUID());
                if (!isTo && !isFrom) {
                    continue;
                }
                List<String> conds = new ArrayList<>();
                Collection<String> rawConds = m.getSpecialConditions();
                if (rawConds != null) {
                    for (String c : rawConds) {
                        String clean = stripFormatting(c);
                        if (!clean.isEmpty()) {
                            conds.add(clean);
                        }
                    }
                }
                MutationStep step = new MutationStep(
                    p1.getUID(),
                    speciesDisplayName(p1),
                    p2.getUID(),
                    speciesDisplayName(p2),
                    res.getUID(),
                    speciesDisplayName(res),
                    round2(m.getBaseChance()),
                    conds);
                if (isTo) {
                    toList.add(step);
                }
                if (isFrom) {
                    fromList.add(step);
                }
            }
        }
        toList.sort(Comparator.comparingDouble(MutationStep::baseChance).reversed()
            .thenComparing(MutationStep::parent1Id)
            .thenComparing(MutationStep::parent2Id));
        fromList.sort(Comparator.comparing(MutationStep::resultId)
            .thenComparingDouble(MutationStep::baseChance).reversed());

        String branch = sp.getBranch() != null && sp.getBranch().getName() != null
            ? stripFormatting(sp.getBranch().getName())
            : "";

        int totalTo = toList.size();
        int totalFrom = fromList.size();
        List<MutationStep> trimmedTo = totalTo > cap ? new ArrayList<>(toList.subList(0, cap)) : toList;
        List<MutationStep> trimmedFrom = totalFrom > cap ? new ArrayList<>(fromList.subList(0, cap)) : fromList;

        return new SpeciesInfo(
            sp.getUID(),
            speciesDisplayName(sp),
            sp.getBinomial() != null ? sp.getBinomial() : "",
            branch,
            sp.getTemperature() != null ? sp.getTemperature().name() : "UNKNOWN",
            sp.getHumidity() != null ? sp.getHumidity().name() : "UNKNOWN",
            sp.isNocturnal(),
            defaultTraits,
            readProductList(sp.getProductChances()),
            readProductList(sp.getSpecialtyChances()),
            trimmedTo,
            trimmedFrom,
            totalTo,
            totalFrom);
    }

    static boolean matchesProductQuery(IAlleleBeeSpecies sp, String lowerQuery) {
        for (SpeciesProduct p : readProductList(sp.getProductChances())) {
            if (p.item().toLowerCase(Locale.ROOT).contains(lowerQuery)
                || p.name().toLowerCase(Locale.ROOT).contains(lowerQuery)) {
                return true;
            }
        }
        for (SpeciesProduct p : readProductList(sp.getSpecialtyChances())) {
            if (p.item().toLowerCase(Locale.ROOT).contains(lowerQuery)
                || p.name().toLowerCase(Locale.ROOT).contains(lowerQuery)) {
                return true;
            }
        }
        return false;
    }

    static boolean matchesHousingFilter(HousingStatus status, String filter) {
        return switch (filter) {
            case "all" -> true;
            case "working" -> status.assembled() && status.canWork() && status.queen().isPresent();
            case "error" -> !status.errors().isEmpty();
            case "needs_bee" -> status.assembled() && (status.queen().isEmpty()
                || (status.queen().get().beeType().equals("princess") && status.drone().isEmpty()));
            case "has_products" -> status.productSlotsUsed() > 0;
            case "ready_mate" -> status.assembled()
                && status.queen().isPresent()
                && status.queen().get().beeType().equals("princess")
                && status.drone().isPresent();
            default -> false;
        };
    }

    static boolean canStackDrones(ItemStack existing, ItemStack candidate) {
        if (Stacks.isEmpty(existing) || Stacks.isEmpty(candidate)) {
            return false;
        }
        return existing.isItemEqual(candidate)
            && ItemStack.areItemStackTagsEqual(existing, candidate)
            && existing.stackSize < existing.getMaxStackSize();
    }
}
