package com.liansishen.numen.plugins.thaumcraft;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftResearchSolver.Cell;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftResearchSolver.InfusionStabilityEstimate;

import thaumcraft.api.IScribeTools;
import thaumcraft.api.ThaumcraftApi;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.aspects.IAspectContainer;
import thaumcraft.api.aspects.IAspectSource;
import thaumcraft.api.aspects.IEssentiaTransport;
import thaumcraft.api.crafting.IInfusionStabiliser;
import thaumcraft.api.crafting.InfusionRecipe;
import thaumcraft.api.research.ResearchCategories;
import thaumcraft.api.research.ResearchItem;
import thaumcraft.common.Thaumcraft;
import thaumcraft.common.items.ItemResearchNotes;
import thaumcraft.common.lib.crafting.ThaumcraftCraftingManager;
import thaumcraft.common.lib.research.PlayerKnowledge;
import thaumcraft.common.lib.research.ResearchManager;
import thaumcraft.common.lib.research.ResearchNoteData;
import thaumcraft.common.lib.utils.HexUtils;
import thaumcraft.common.tiles.TileAlchemyFurnace;
import thaumcraft.common.tiles.TileAlembic;
import thaumcraft.common.tiles.TileEssentiaReservoir;
import thaumcraft.common.tiles.TileInfusionMatrix;
import thaumcraft.common.tiles.TileJarFillable;
import thaumcraft.common.tiles.TileJarFillableVoid;
import thaumcraft.common.tiles.TilePedestal;
import thaumcraft.common.tiles.TileResearchTable;
import thaumcraft.common.tiles.TileTube;
import thaumcraft.common.tiles.TileTubeFilter;
import thaumcraft.common.tiles.TileTubeValve;

/**
 * 神秘时代（Thaumcraft 4）Phase 2 查询、脱敏快照与研究/注魔辅助。
 */
final class ThaumcraftPhase2Lookups {

    static final int INFUSION_SCAN_RADIUS_XZ = 12;
    static final int INFUSION_SCAN_DOWN = 5;
    static final int INFUSION_SCAN_UP = 10;
    static final int INFUSION_ESSENTIA_RADIUS = 12;

    private static volatile Field tubeVentingField;
    private static volatile boolean tubeVentingResolved;

    private ThaumcraftPhase2Lookups() {}

    // ---- 公共返回结构（严禁 float，一律 double） ----

    public record HexCellInfo(
        @Doc("Hex axial q coordinate.") int q,
        @Doc("Hex axial r coordinate.") int r,
        @Doc("Cell kind: empty, anchor, or placed.") String kind,
        @Doc("Aspect tag placed on this hex, if any.") Optional<String> aspect) {}

    public record ResearchTableSnapshot(
        @Doc("Research table block position.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("True when scribing tools occupy slot 0.") boolean hasScribeTools,
        @Doc("Remaining ink uses on scribing tools, if known.") Optional<Integer> scribeUsesLeft,
        @Doc("True when research notes occupy slot 1.") boolean hasNote,
        @Doc("Research key on the notes in slot 1.") Optional<String> noteKey,
        @Doc("Localized research name, if known.") Optional<String> noteName,
        @Doc("True when the research notes are complete (damage 64).") boolean noteComplete,
        @Doc("Number of copies recorded on the notes.") int noteCopies,
        @Doc("Stack count of the notes in slot 1.") int noteCount,
        @Doc("Bonus aspect points available from nearby bookshelves/crystal clusters.") Map<String, Integer> bonusAspects,
        @Doc("Total initial anchor hexes.") int anchorCount,
        @Doc("Total player-placed hexes.") int placedCount,
        @Doc("Total empty hexes.") int emptyCount,
        @Doc("All hex cells in the research note grid.") List<HexCellInfo> hexes) {}

    public record EssentiaNodeInfo(
        @Doc("Device block position.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("Device kind: alchemy_furnace, alembic, jar, void_jar, essentia_reservoir, tube, valve_tube, or filter_tube.") String kind,
        @Doc("True when an alchemy furnace is actively burning fuel.") Optional<Boolean> burning,
        @Doc("Remaining burn time in ticks for an alchemy furnace.") Optional<Integer> burnTime,
        @Doc("Current cook progress in ticks for an alchemy furnace.") Optional<Integer> cookTime,
        @Doc("Input item key in slot 0 of an alchemy furnace.") Optional<String> inputItem,
        @Doc("Fuel item key in slot 1 of an alchemy furnace.") Optional<String> fuelItem,
        @Doc("Label or filter aspect tag on a jar, alembic, or filter tube.") Optional<String> filter,
        @Doc("True when a valve tube currently allows flow.") Optional<Boolean> allowFlow,
        @Doc("Venting timer (> 0 indicates clogged/leaking tube).") Optional<Integer> venting,
        @Doc("Current suction aspect type on the top/default face.") Optional<String> suctionType,
        @Doc("Current suction strength on the top/default face.") Optional<Integer> suction,
        @Doc("Maximum essentia capacity, if applicable.") Optional<Integer> maxAmount,
        @Doc("True when exact aspect amounts are hidden without Goggles of Revealing.") boolean detailsHidden,
        @Doc("Exact stored aspects (Goggles of Revealing required).") Optional<Map<String, Integer>> aspects) {}

    public record EssentiaNetworkSnapshot(
        @Doc("Search center position.") BlockPos center,
        @Doc("Search radius in blocks.") int radius,
        @Doc("True when you are wearing Goggles of Revealing.") boolean gogglesEquipped,
        @Doc("True when exact aspect totals are redacted without Goggles.") boolean detailsHidden,
        @Doc("Total matching essentia devices found.") int totalDevices,
        @Doc("Inspected essentia devices sorted by distance.") List<EssentiaNodeInfo> devices,
        @Doc("Total stored essentia by aspect across jars/reservoirs/alembics/furnaces (Goggles required).") Optional<Map<String, Integer>> totalsByAspect,
        @Doc("Hint when details are redacted.") Optional<String> hint) {}

    public record PedestalInfo(
        @Doc("Pedestal block position.") BlockPos pos,
        @Doc("Item key currently resting on the pedestal, if any.") Optional<String> item,
        @Doc("Display name of the item on the pedestal, if any.") Optional<String> name) {}

    public record InfusionRecipeMatch(
        @Doc("Expected output item key (or special label).") String output,
        @Doc("Required research key.") String research,
        @Doc("True when you have unlocked this research.") boolean unlocked,
        @Doc("Base recipe instability.") int baseInstability,
        @Doc("Estimated effective instability after symmetry.") int effectiveInstability,
        @Doc("Required essentia aspects.") Map<String, Integer> requiredEssentia) {}

    public record InfusionAltarSnapshot(
        @Doc("Runic Matrix block position.") BlockPos pos,
        @Doc("Distance from you in blocks.") double distance,
        @Doc("True when matrix + 4 pillars + center pedestal are validly formed.") boolean validLocation,
        @Doc("True when the Runic Matrix has been activated with a wand.") boolean active,
        @Doc("True when an infusion is currently in progress.") boolean crafting,
        @Doc("Current matrix instability counter.") int currentInstability,
        @Doc("Computed altar symmetry penalty/bonus (negative is safer).") int symmetry,
        @Doc("Number of symmetric stabilizer pairs.") int stabilizerPairs,
        @Doc("Positions of asymmetric pedestals, unbalanced items, or unpaired stabilizers.") List<String> asymmetricPositions,
        @Doc("Center pedestal status directly beneath the matrix (y - 2).") Optional<PedestalInfo> centerPedestal,
        @Doc("Surrounding pedestals within matrix range.") List<PedestalInfo> pedestals,
        @Doc("Matched infusion recipe (or locked recipe hint), if center and pedestal items match.") Optional<InfusionRecipeMatch> matchedRecipe,
        @Doc("True when nearby essentia amounts are redacted without Goggles of Revealing.") boolean detailsHidden,
        @Doc("Available essentia in IAspectSource containers within 12 blocks (Goggles required).") Optional<Map<String, Integer>> availableEssentia,
        @Doc("Missing essentia for the matched recipe (Goggles required).") Optional<Map<String, Integer>> missingEssentia,
        @Doc("Remaining essentia required while infusion is active (Goggles required).") Optional<Map<String, Integer>> remainingEssentia,
        @Doc("Optional guidance hint.") Optional<String> hint) {}

    public record Phase2ActionResult(
        @Doc("True when the action succeeded.") boolean accepted,
        @Doc("Machine-readable status string.") String status,
        @Doc("Produced, moved, or returned item keys.") List<String> items,
        @Doc("Relevant aspect delta or summary map.") Optional<Map<String, Integer>> aspects,
        @Doc("Numeric count/amount associated with this action.") int amount,
        @Doc("Optional diagnostic detail.") Optional<String> detail) {}

    // ---- 反射安全读取 TileTube.venting ----

    static int readTubeVenting(TileTube tube) {
        if (tube == null) {
            return 0;
        }
        if (!tubeVentingResolved) {
            synchronized (ThaumcraftPhase2Lookups.class) {
                if (!tubeVentingResolved) {
                    try {
                        Field f = TileTube.class.getDeclaredField("venting");
                        f.setAccessible(true);
                        tubeVentingField = f;
                    } catch (Throwable ignored) {
                        tubeVentingField = null;
                    }
                    tubeVentingResolved = true;
                }
            }
        }
        Field f = tubeVentingField;
        if (f == null) {
            return 0;
        }
        try {
            return f.getInt(tube);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    // ---- 研究台快照与图构建 ----

    static ResearchTableSnapshot snapshotResearchTable(EntityPlayer player, BlockPos pos, TileResearchTable rt) {
        double dist = ThaumcraftLogic.round2(Math.sqrt(player.getDistanceSq(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5)));
        ItemStack scribe = rt.getStackInSlot(0);
        boolean hasScribe = !Stacks.isEmpty(scribe) && scribe.getItem() instanceof IScribeTools;
        Optional<Integer> usesLeft = (hasScribe && scribe.getMaxDamage() > 0)
            ? Optional.of(Math.max(0, scribe.getMaxDamage() - scribe.getItemDamage()))
            : Optional.empty();

        ItemStack note = rt.getStackInSlot(1);
        boolean hasNote = !Stacks.isEmpty(note) && note.getItem() instanceof ItemResearchNotes;
        Optional<String> noteKey = Optional.empty();
        Optional<String> noteName = Optional.empty();
        boolean noteComplete = false;
        int noteCopies = 0;
        int noteCount = hasNote ? note.stackSize : 0;
        List<HexCellInfo> hexes = new ArrayList<>();
        int anchorCount = 0;
        int placedCount = 0;
        int emptyCount = 0;

        if (hasNote) {
            ResearchNoteData data = rt.data != null ? rt.data : ResearchManager.getData(note);
            noteComplete = note.getItemDamage() >= 64 || (data != null && data.isComplete());
            if (data != null) {
                if (data.key != null && !data.key.isBlank()) {
                    noteKey = Optional.of(data.key);
                    ResearchItem ri = ResearchCategories.getResearch(data.key);
                    if (ri != null) {
                        noteName = Optional.of(ThaumcraftLogic.stripFormatting(ri.getName()));
                    }
                }
                noteCopies = data.copies;
                if (data.hexes != null) {
                    for (HexUtils.Hex hex : data.hexes.values()) {
                        if (hex == null) {
                            continue;
                        }
                        ResearchManager.HexEntry entry = data.hexEntries != null
                            ? data.hexEntries.get(hex.toString())
                            : null;
                        int type = entry != null ? entry.type : 0;
                        String kind;
                        Optional<String> asp = Optional.empty();
                        if (type == 1) {
                            kind = "anchor";
                            anchorCount++;
                            if (entry.aspect != null) {
                                asp = Optional.of(entry.aspect.getTag());
                            }
                        } else if (type >= 2) {
                            kind = "placed";
                            placedCount++;
                            if (entry.aspect != null) {
                                asp = Optional.of(entry.aspect.getTag());
                            }
                        } else {
                            kind = "empty";
                            emptyCount++;
                        }
                        hexes.add(new HexCellInfo(hex.q, hex.r, kind, asp));
                    }
                    hexes.sort(Comparator.comparingInt(HexCellInfo::q).thenComparingInt(HexCellInfo::r));
                }
            }
        }

        Map<String, Integer> bonus = ThaumcraftLookups.aspectMapFromList(rt.bonusAspects);
        return new ResearchTableSnapshot(
            pos.immutable(), dist, hasScribe, usesLeft,
            hasNote, noteKey, noteName, noteComplete, noteCopies, noteCount,
            bonus, anchorCount, placedCount, emptyCount, hexes);
    }

    static List<Cell> extractSolverCells(ResearchNoteData data) {
        List<Cell> cells = new ArrayList<>();
        if (data == null || data.hexes == null) {
            return cells;
        }
        for (HexUtils.Hex hex : data.hexes.values()) {
            if (hex == null) {
                continue;
            }
            ResearchManager.HexEntry entry = data.hexEntries != null
                ? data.hexEntries.get(hex.toString())
                : null;
            int type = entry != null ? entry.type : 0;
            String tag = (entry != null && entry.aspect != null) ? entry.aspect.getTag() : null;
            cells.add(new Cell(hex.q, hex.r, type, tag));
        }
        return cells;
    }

    static Map<String, Set<String>> buildDiscoveredAspectGraph(EntityPlayer player) {
        String name = player.getCommandSenderName();
        PlayerKnowledge pk = Thaumcraft.proxy.getPlayerKnowledge();
        Map<String, Set<String>> graph = new LinkedHashMap<>();
        AspectList discovered = pk.getAspectsDiscovered(name);
        if (discovered == null || discovered.size() <= 0) {
            return graph;
        }
        Set<String> knownTags = new LinkedHashSet<>();
        for (Aspect a : discovered.getAspects()) {
            if (a != null) {
                String tag = a.getTag();
                knownTags.add(tag);
                graph.put(tag, new LinkedHashSet<>());
            }
        }
        for (Aspect a : discovered.getAspects()) {
            if (a == null || a.isPrimal()) {
                continue;
            }
            Aspect[] comps = a.getComponents();
            if (comps == null || comps.length < 2 || comps[0] == null || comps[1] == null) {
                continue;
            }
            String child = a.getTag();
            for (Aspect p : comps) {
                if (p == null) {
                    continue;
                }
                String pt = p.getTag();
                if (knownTags.contains(pt)) {
                    graph.get(child).add(pt);
                    graph.get(pt).add(child);
                }
            }
        }
        return graph;
    }

    static Map<String, Integer> buildAvailableAspectPoints(EntityPlayer player, TileResearchTable rt) {
        String name = player.getCommandSenderName();
        PlayerKnowledge pk = Thaumcraft.proxy.getPlayerKnowledge();
        Map<String, Integer> points = new LinkedHashMap<>();
        AspectList discovered = pk.getAspectsDiscovered(name);
        if (discovered != null) {
            for (Aspect a : discovered.getAspects()) {
                if (a == null) {
                    continue;
                }
                int total = pk.getAspectPoolFor(name, a);
                if (rt != null && rt.bonusAspects != null) {
                    total += rt.bonusAspects.getAmount(a);
                }
                if (total > 0) {
                    points.put(a.getTag(), total);
                }
            }
        }
        return points;
    }

    // ---- 源质网络扫描 ----

    @SuppressWarnings("unchecked")
    static EssentiaNetworkSnapshot scanEssentiaNetwork(
        WorldServer world, EntityPlayer player, BlockPos center, int radius, int limit) {
        boolean goggles = ThaumcraftLookups.hasGogglesEquipped(player);
        int cx = center.x();
        int cy = center.y();
        int cz = center.z();
        int rSq = radius * radius;
        int minChunkX = (cx - radius) >> 4;
        int maxChunkX = (cx + radius) >> 4;
        int minChunkZ = (cz - radius) >> 4;
        int maxChunkZ = (cz + radius) >> 4;

        List<EssentiaNodeInfo> found = new ArrayList<>();
        Map<String, Integer> totals = new LinkedHashMap<>();

        for (int chx = minChunkX; chx <= maxChunkX; chx++) {
            for (int chz = minChunkZ; chz <= maxChunkZ; chz++) {
                if (!world.getChunkProvider().chunkExists(chx, chz)) {
                    continue;
                }
                Chunk chunk = world.getChunkFromChunkCoords(chx, chz);
                for (Object teObj : new ArrayList<>(chunk.chunkTileEntityMap.values())) {
                    if (!(teObj instanceof TileEntity te)) {
                        continue;
                    }
                    int dx = te.xCoord - cx;
                    int dy = te.yCoord - cy;
                    int dz = te.zCoord - cz;
                    if (dx * dx + dy * dy + dz * dz > rSq) {
                        continue;
                    }
                    EssentiaNodeInfo info = describeEssentiaTile(player, te, goggles, totals);
                    if (info != null) {
                        found.add(info);
                    }
                }
            }
        }

        found.sort(Comparator.comparingDouble(EssentiaNodeInfo::distance));
        int totalDevices = found.size();
        if (found.size() > limit) {
            found = new ArrayList<>(found.subList(0, limit));
        }
        Optional<String> hint = goggles
            ? Optional.empty()
            : Optional.of("Wear Goggles of Revealing to read exact essentia amounts across jars, alembics, reservoirs, and alchemy furnaces.");
        return new EssentiaNetworkSnapshot(
            center.immutable(),
            radius,
            goggles,
            !goggles,
            totalDevices,
            found,
            goggles ? Optional.of(totals) : Optional.empty(),
            hint);
    }

    private static EssentiaNodeInfo describeEssentiaTile(
        EntityPlayer player, TileEntity te, boolean goggles, Map<String, Integer> totals) {
        BlockPos p = new BlockPos(te.xCoord, te.yCoord, te.zCoord);
        double dist = ThaumcraftLogic.round2(Math.sqrt(player.getDistanceSq(te.xCoord + 0.5, te.yCoord + 0.5, te.zCoord + 0.5)));

        if (te instanceof TileAlchemyFurnace furnace) {
            Map<String, Integer> asp = ThaumcraftLookups.aspectMapFromList(furnace.aspects);
            if (goggles) {
                mergeTotals(totals, asp);
            }
            ItemStack in = furnace.getStackInSlot(0);
            ItemStack fuel = furnace.getStackInSlot(1);
            return new EssentiaNodeInfo(
                p, dist, "alchemy_furnace",
                Optional.of(furnace.isBurning()),
                Optional.of(furnace.furnaceBurnTime),
                Optional.of(furnace.furnaceCookTime),
                !Stacks.isEmpty(in) ? Optional.of(ThaumcraftLookups.itemKey(in)) : Optional.empty(),
                !Stacks.isEmpty(fuel) ? Optional.of(ThaumcraftLookups.itemKey(fuel)) : Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                !goggles,
                goggles ? Optional.of(asp) : Optional.empty());
        }

        if (te instanceof TileAlembic alembic) {
            Map<String, Integer> asp = (alembic.aspect != null && alembic.amount > 0)
                ? Map.of(alembic.aspect.getTag(), alembic.amount)
                : Map.of();
            if (goggles) {
                mergeTotals(totals, asp);
            }
            Optional<String> filter = alembic.aspectFilter != null ? Optional.of(alembic.aspectFilter.getTag()) : Optional.empty();
            return new EssentiaNodeInfo(
                p, dist, "alembic",
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                filter, Optional.empty(), Optional.empty(),
                suctionTypeOf(alembic), suctionAmountOf(alembic),
                Optional.of(alembic.maxAmount),
                !goggles,
                goggles ? Optional.of(asp) : Optional.empty());
        }

        if (te instanceof TileJarFillable jar) {
            Map<String, Integer> asp = (jar.aspect != null && jar.amount > 0)
                ? Map.of(jar.aspect.getTag(), jar.amount)
                : Map.of();
            if (goggles) {
                mergeTotals(totals, asp);
            }
            boolean isVoid = te instanceof TileJarFillableVoid;
            Optional<String> filter = jar.aspectFilter != null ? Optional.of(jar.aspectFilter.getTag()) : Optional.empty();
            return new EssentiaNodeInfo(
                p, dist, isVoid ? "void_jar" : "jar",
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                filter, Optional.empty(), Optional.empty(),
                suctionTypeOf(jar), suctionAmountOf(jar),
                Optional.of(jar.maxAmount),
                !goggles,
                goggles ? Optional.of(asp) : Optional.empty());
        }

        if (te instanceof TileEssentiaReservoir reservoir) {
            Map<String, Integer> asp = ThaumcraftLookups.aspectMapFromList(reservoir.essentia);
            if (goggles) {
                mergeTotals(totals, asp);
            }
            return new EssentiaNodeInfo(
                p, dist, "essentia_reservoir",
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                suctionTypeOf(reservoir), suctionAmountOf(reservoir),
                Optional.of(reservoir.maxAmount),
                !goggles,
                goggles ? Optional.of(asp) : Optional.empty());
        }

        if (te instanceof TileTube tube) {
            String kind = te instanceof TileTubeValve ? "valve_tube" : (te instanceof TileTubeFilter ? "filter_tube" : "tube");
            Optional<Boolean> allowFlow = te instanceof TileTubeValve valve ? Optional.of(valve.allowFlow) : Optional.empty();
            Optional<String> filter = (te instanceof TileTubeFilter ft && ft.aspectFilter != null)
                ? Optional.of(ft.aspectFilter.getTag())
                : Optional.empty();
            int vent = readTubeVenting(tube);
            Optional<Integer> venting = vent > 0 ? Optional.of(vent) : Optional.empty();
            return new EssentiaNodeInfo(
                p, dist, kind,
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                filter, allowFlow, venting,
                suctionTypeOf(tube), suctionAmountOf(tube),
                Optional.empty(),
                false,
                Optional.empty());
        }

        return null;
    }

    private static Optional<String> suctionTypeOf(IEssentiaTransport tr) {
        Aspect a = tr.getSuctionType(net.minecraftforge.common.util.ForgeDirection.UP);
        return a != null ? Optional.of(a.getTag()) : Optional.empty();
    }

    private static Optional<Integer> suctionAmountOf(IEssentiaTransport tr) {
        int s = tr.getSuctionAmount(net.minecraftforge.common.util.ForgeDirection.UP);
        return s > 0 ? Optional.of(s) : Optional.empty();
    }

    private static void mergeTotals(Map<String, Integer> totals, Map<String, Integer> delta) {
        for (Map.Entry<String, Integer> e : delta.entrySet()) {
            totals.merge(e.getKey(), e.getValue(), Integer::sum);
        }
    }

    // ---- 注魔祭坛快照与稳定度/源质汇总 ----

    static Map<String, Integer> collectNearbyEssentiaSources(World world, BlockPos matrixPos, int radius) {
        Map<String, Integer> total = new LinkedHashMap<>();
        int cx = matrixPos.x();
        int cy = matrixPos.y();
        int cz = matrixPos.z();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    TileEntity te = world.getTileEntity(cx + dx, cy + dy, cz + dz);
                    if (!(te instanceof IAspectSource src)) {
                        continue;
                    }
                    AspectList list = src.getAspects();
                    if (list == null || list.size() <= 0) {
                        continue;
                    }
                    for (Aspect a : list.getAspectsSorted()) {
                        if (a != null) {
                            int amt = list.getAmount(a);
                            if (amt > 0) {
                                total.merge(a.getTag(), amt, Integer::sum);
                            }
                        }
                    }
                }
            }
        }
        return total;
    }

    static InfusionStabilityEstimate analyzeInfusionSurroundings(
        World world, TileInfusionMatrix matrix, List<PedestalInfo> outPedestals, int recipeInstability) {
        int cx = matrix.xCoord;
        int cy = matrix.yCoord;
        int cz = matrix.zCoord;
        Set<String> pedestalCoords = new TreeSet<>();
        Set<String> filledPedestalCoords = new TreeSet<>();
        Set<String> stabilizerCoords = new TreeSet<>();

        for (int dx = -INFUSION_SCAN_RADIUS_XZ; dx <= INFUSION_SCAN_RADIUS_XZ; dx++) {
            for (int dz = -INFUSION_SCAN_RADIUS_XZ; dz <= INFUSION_SCAN_RADIUS_XZ; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                boolean foundPedestalInCol = false;
                for (int dy = -INFUSION_SCAN_DOWN; dy <= INFUSION_SCAN_UP; dy++) {
                    int x = cx + dx;
                    int y = cy + dy;
                    int z = cz + dz;
                    if (!foundPedestalInCol) {
                        TileEntity te = world.getTileEntity(x, y, z);
                        if (te instanceof TilePedestal ped) {
                            String ck = ThaumcraftResearchSolver.coordKey(x, y, z);
                            pedestalCoords.add(ck);
                            ItemStack held = ped.getStackInSlot(0);
                            if (!Stacks.isEmpty(held)) {
                                filledPedestalCoords.add(ck);
                                if (outPedestals != null) {
                                    outPedestals.add(new PedestalInfo(
                                        new BlockPos(x, y, z),
                                        Optional.of(ThaumcraftLookups.itemKey(held)),
                                        Optional.of(ThaumcraftLookups.stackDisplayName(held))));
                                }
                            } else if (outPedestals != null) {
                                outPedestals.add(new PedestalInfo(new BlockPos(x, y, z), Optional.empty(), Optional.empty()));
                            }
                            foundPedestalInCol = true;
                            continue;
                        }
                    }
                    if (isStabilizerBlock(world, x, y, z)) {
                        stabilizerCoords.add(ThaumcraftResearchSolver.coordKey(x, y, z));
                    }
                }
            }
        }
        return ThaumcraftResearchSolver.evaluateInfusionStability(
            cx, cy - 2, cz, pedestalCoords, filledPedestalCoords, stabilizerCoords, recipeInstability);
    }

    static boolean isStabilizerBlock(World world, int x, int y, int z) {
        Block block = world.getBlock(x, y, z);
        if (block == Blocks.skull) {
            return true;
        }
        return block instanceof IInfusionStabiliser stab && stab.canStabaliseInfusion(world, x, y, z);
    }

    static InfusionAltarSnapshot snapshotInfusionAltar(
        WorldServer world, EntityPlayer player, BlockPos pos, TileInfusionMatrix matrix) {
        double dist = ThaumcraftLogic.round2(Math.sqrt(player.getDistanceSq(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5)));
        boolean valid = matrix.validLocation();
        boolean goggles = ThaumcraftLookups.hasGogglesEquipped(player);

        Optional<PedestalInfo> centerPedestal = Optional.empty();
        ItemStack centerStack = null;
        TileEntity centerTe = world.getTileEntity(pos.x(), pos.y() - 2, pos.z());
        if (centerTe instanceof TilePedestal cp) {
            ItemStack st = cp.getStackInSlot(0);
            if (!Stacks.isEmpty(st)) {
                centerStack = st.copy();
                centerPedestal = Optional.of(new PedestalInfo(
                    new BlockPos(pos.x(), pos.y() - 2, pos.z()),
                    Optional.of(ThaumcraftLookups.itemKey(st)),
                    Optional.of(ThaumcraftLookups.stackDisplayName(st))));
            } else {
                centerPedestal = Optional.of(new PedestalInfo(
                    new BlockPos(pos.x(), pos.y() - 2, pos.z()),
                    Optional.empty(), Optional.empty()));
            }
        }

        List<PedestalInfo> pedestals = new ArrayList<>();
        InfusionStabilityEstimate est = analyzeInfusionSurroundings(world, matrix, pedestals, 0);
        pedestals.sort(Comparator.comparingInt((PedestalInfo pi) -> pi.pos().x())
            .thenComparingInt(pi -> pi.pos().z()));

        ArrayList<ItemStack> pedestalStacks = new ArrayList<>();
        for (PedestalInfo pi : pedestals) {
            if (pi.item().isPresent()) {
                TileEntity pte = world.getTileEntity(pi.pos().x(), pi.pos().y(), pi.pos().z());
                if (pte instanceof TilePedestal p && !Stacks.isEmpty(p.getStackInSlot(0))) {
                    pedestalStacks.add(p.getStackInSlot(0).copy());
                }
            }
        }

        Optional<InfusionRecipeMatch> matched = Optional.empty();
        Map<String, Integer> available = goggles ? collectNearbyEssentiaSources(world, pos, INFUSION_ESSENTIA_RADIUS) : Map.of();
        Map<String, Integer> missing = new LinkedHashMap<>();
        if (!Stacks.isEmpty(centerStack) && !pedestalStacks.isEmpty()) {
            InfusionRecipe recipe = ThaumcraftCraftingManager.findMatchingInfusionRecipe(pedestalStacks, centerStack, player);
            boolean unlocked = true;
            if (recipe == null) {
                recipe = findLockedInfusionRecipe(world, pedestalStacks, centerStack);
                unlocked = false;
            }
            if (recipe != null) {
                String outLabel = describeInfusionOutput(recipe, centerStack);
                String res = recipe.getResearch() == null ? "" : recipe.getResearch();
                int baseInst = recipe.getInstability(centerStack);
                int effInst = Math.max(0, baseInst + est.symmetry());
                Map<String, Integer> req = ThaumcraftLookups.aspectMapFromList(recipe.getAspects(centerStack));
                matched = Optional.of(new InfusionRecipeMatch(outLabel, res, unlocked, baseInst, effInst, req));
                if (goggles) {
                    for (Map.Entry<String, Integer> e : req.entrySet()) {
                        int have = available.getOrDefault(e.getKey(), 0);
                        if (have < e.getValue()) {
                            missing.put(e.getKey(), e.getValue() - have);
                        }
                    }
                }
            }
        }

        Optional<String> hint = Optional.empty();
        if (!valid) {
            hint = Optional.of("Infusion altar structure is incomplete (requires Runic Matrix, 4 arcane pillars at (x±1,y-2,z±1), and center pedestal at (x,y-2,z)).");
        } else if (!goggles) {
            hint = Optional.of("Wear Goggles of Revealing to inspect nearby essentia availability and missing aspects.");
        } else if (!est.asymmetricCoords().isEmpty()) {
            hint = Optional.of("Altar has asymmetric pedestals/items/stabilizers; add matching symmetric pairs to reduce instability.");
        }

        return new InfusionAltarSnapshot(
            pos.immutable(), dist, valid, matrix.active, matrix.crafting,
            matrix.instability, est.symmetry(), est.stabilizerPairs(), est.asymmetricCoords(),
            centerPedestal, pedestals, matched,
            !goggles,
            goggles ? Optional.of(available) : Optional.empty(),
            goggles && matched.isPresent() ? Optional.of(missing) : Optional.empty(),
            Optional.empty(),
            hint);
    }

    static InfusionRecipe findLockedInfusionRecipe(World world, ArrayList<ItemStack> components, ItemStack center) {
        if (Stacks.isEmpty(center) || components == null || components.isEmpty()) {
            return null;
        }
        for (Object raw : ThaumcraftApi.getCraftingRecipes()) {
            if (!(raw instanceof InfusionRecipe ir)) {
                continue;
            }
            if (!InfusionRecipe.areItemStacksEqual(ir.getRecipeInput(), center, true)) {
                continue;
            }
            ItemStack[] needed = ir.getComponents();
            if (needed == null || needed.length != components.size()) {
                continue;
            }
            ArrayList<ItemStack> pool = new ArrayList<>(components);
            boolean allMatched = true;
            for (ItemStack n : needed) {
                boolean hit = false;
                for (int i = 0; i < pool.size(); i++) {
                    if (InfusionRecipe.areItemStacksEqual(n, pool.get(i), true)) {
                        pool.remove(i);
                        hit = true;
                        break;
                    }
                }
                if (!hit) {
                    allMatched = false;
                    break;
                }
            }
            if (allMatched && pool.isEmpty()) {
                return ir;
            }
        }
        return null;
    }

    static String describeInfusionOutput(InfusionRecipe recipe, ItemStack center) {
        Object out = recipe.getRecipeOutput(center);
        if (out instanceof ItemStack st) {
            return ThaumcraftLookups.itemKey(st);
        }
        if (out instanceof Object[] arr && arr.length > 0) {
            return String.valueOf(arr[0]);
        }
        return out == null ? "unknown" : out.toString();
    }
}
