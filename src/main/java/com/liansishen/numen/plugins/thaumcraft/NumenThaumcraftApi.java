package com.liansishen.numen.plugins.thaumcraft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import com.liansishen.numen.api.compat.BlockPos;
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
import com.liansishen.numen.api.sdk.StackRef;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftActionTaskRecord.ActionKind;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftLookups.ArcaneWorkbenchSnapshot;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftLookups.CrucibleSnapshot;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftLookups.NodeSnapshot;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.crafting.CrucibleRecipe;
import thaumcraft.api.crafting.IArcaneRecipe;
import thaumcraft.api.crafting.InfusionRecipe;
import thaumcraft.api.nodes.INode;
import thaumcraft.api.research.ResearchCategories;
import thaumcraft.api.research.ResearchItem;
import thaumcraft.common.Thaumcraft;
import thaumcraft.common.lib.research.PlayerKnowledge;
import thaumcraft.common.tiles.TileArcaneWorkbench;
import thaumcraft.common.tiles.TileCrucible;

/**
 * 神秘时代（Thaumcraft 4）Phase 1 服务端 Lua API（12 个函数）。
 */
public final class NumenThaumcraftApi {

    private NumenThaumcraftApi() {}

    // ---- 公共返回结构（一律使用 double，不用 float） ----

    public record ResearchEntry(
        String key,
        String category,
        String name,
        boolean secondary) {}

    public record KnowledgeSnapshot(
        int researchCount,
        List<ResearchEntry> research,
        Map<String, Integer> aspectPoints,
        int warpPerm,
        int warpSticky,
        int warpTemp,
        int warpTotal,
        int scannedObjects,
        int scannedEntities,
        int scannedPhenomena) {}

    public record AspectNode(
        String tag,
        String name,
        boolean primal,
        boolean discovered,
        int points,
        List<String> parents) {}

    public record ItemAspectsResult(
        String item,
        boolean scanned,
        boolean detailsHidden,
        Optional<Map<String, Integer>> aspects,
        Optional<String> hint) {}

    public record RecipeEntry(
        String kind,
        String output,
        String research,
        boolean unlocked,
        Optional<Map<String, Integer>> aspects,
        List<String> inputs,
        Optional<String> catalyst,
        Optional<Integer> instability) {}

    public record ScanNodesResult(
        boolean canSeeNodes,
        boolean gogglesEquipped,
        int total,
        List<NodeSnapshot> nodes,
        Optional<String> hint) {}

    public record ActionResult(
        boolean accepted,
        String status,
        List<String> items,
        Optional<Map<String, Integer>> aspects,
        Optional<Map<String, Double>> wandVis,
        Optional<ArcaneWorkbenchSnapshot> workbench,
        Optional<CrucibleSnapshot> crucible,
        int amount) {}

    // ---- 1. knowledge ----

    public record KnowledgeArgs(
        @Doc("Optional research category filter (e.g. BASICS, ALCHEMY, THAUMATURGY).")
        @Omitted("include all categories") Optional<String> category,
        @Doc("Optional substring filter for research key or localized name.")
        @Omitted("include all completed research") Optional<String> query,
        @Doc("Maximum number of completed research entries to return (1-50).")
        @Omitted("return up to 20 entries") Optional<Integer> limit) {}

    @Fn("Read your own completed Thaumcraft research, discovered aspect research points, warp totals, and scan counts.")
    @Example("thaumcraft.knowledge({category = \"BASICS\", limit = 20})")
    @SeeAlso({"thaumcraft.aspect_tree", "thaumcraft.recipes", "thaumcraft.scan"})
    public static KnowledgeSnapshot knowledge(ServerCall call, KnowledgeArgs args) {
        int limit = ThaumcraftLogic.normalizeLimit(args.limit(), ThaumcraftLogic.DEFAULT_LIMIT, ThaumcraftLogic.MAX_LIMIT);
        NumenPlayer her = call.her();
        String name = her.getCommandSenderName();
        PlayerKnowledge pk = Thaumcraft.proxy.getPlayerKnowledge();
        String catFilter = args.category().orElse("").trim();
        String query = args.query().orElse("").trim();

        List<String> done = pk.researchCompleted.getOrDefault(name, new ArrayList<>());
        List<ResearchEntry> entries = new ArrayList<>();
        for (String key : done) {
            if (entries.size() >= limit) {
                break;
            }
            ResearchItem ri = ResearchCategories.getResearch(key);
            String cat = ri != null ? ri.category : "UNKNOWN";
            String disp = ri != null ? ThaumcraftLogic.stripFormatting(ri.getName()) : key;
            boolean secondary = ri != null && ri.isSecondary();
            if (!catFilter.isEmpty() && !cat.equalsIgnoreCase(catFilter)) {
                continue;
            }
            if (!ThaumcraftLogic.matchesQuery(query, key, disp)) {
                continue;
            }
            entries.add(new ResearchEntry(key, cat, disp, secondary));
        }

        Map<String, Integer> aspectPoints = new LinkedHashMap<>();
        AspectList discovered = pk.getAspectsDiscovered(name);
        if (discovered != null && discovered.size() > 0) {
            for (Aspect a : discovered.getAspectsSorted()) {
                if (a != null) {
                    aspectPoints.put(a.getTag(), (int) pk.getAspectPoolFor(name, a));
                }
            }
        }

        int sObj = pk.objectsScanned.getOrDefault(name, new ArrayList<>()).size();
        int sEnt = pk.entitiesScanned.getOrDefault(name, new ArrayList<>()).size();
        int sPhn = pk.phenomenaScanned.getOrDefault(name, new ArrayList<>()).size();
        return new KnowledgeSnapshot(
            done.size(), entries, aspectPoints,
            pk.getWarpPerm(name), pk.getWarpSticky(name), pk.getWarpTemp(name), pk.getWarpTotal(name),
            sObj, sEnt, sPhn);
    }

    // ---- 2. aspect_tree ----

    public record AspectTreeArgs(
        @Doc("Optional aspect tag or name filter.")
        @Omitted("return discovered aspects (and primals)") Optional<String> query,
        @Doc("If true, list only aspects already discovered by you (default true).")
        @Omitted("true") Optional<Boolean> knownOnly,
        @Doc("Maximum entries to return (1-50).")
        @Omitted("return up to 50 entries") Optional<Integer> limit) {}

    @Fn("List Thaumcraft aspects, discovery status, research points, and direct parent combinations.")
    @Example("thaumcraft.aspect_tree({known_only = true, limit = 50})")
    @SeeAlso({"thaumcraft.knowledge", "thaumcraft.aspects"})
    public static List<AspectNode> aspectTree(ServerCall call, AspectTreeArgs args) {
        int limit = ThaumcraftLogic.normalizeLimit(args.limit(), ThaumcraftLogic.MAX_LIMIT, ThaumcraftLogic.MAX_LIMIT);
        boolean knownOnly = args.knownOnly().orElse(true);
        String query = args.query().orElse("").trim();
        NumenPlayer her = call.her();
        String name = her.getCommandSenderName();
        PlayerKnowledge pk = Thaumcraft.proxy.getPlayerKnowledge();

        List<AspectNode> out = new ArrayList<>();
        for (Aspect a : Aspect.aspects.values()) {
            if (out.size() >= limit) {
                break;
            }
            boolean discovered = pk.hasDiscoveredAspect(name, a);
            if (knownOnly && !discovered && !a.isPrimal()) {
                continue;
            }
            if (!ThaumcraftLogic.matchesQuery(query, a.getTag(), a.getName())) {
                continue;
            }
            List<String> parents = new ArrayList<>();
            if (a.getComponents() != null && (discovered || !knownOnly)) {
                for (Aspect comp : a.getComponents()) {
                    if (comp != null) {
                        parents.add(comp.getTag());
                    }
                }
            }
            out.add(new AspectNode(
                a.getTag(), a.getName(), a.isPrimal(), discovered,
                discovered ? pk.getAspectPoolFor(name, a) : 0,
                parents));
        }
        return out;
    }

    // ---- 3. aspects ----

    public record AspectsArgs(
        @Doc("Item stack in your inventory to inspect aspects for.") StackRef item) {}

    @Fn("Inspect Thaumcraft aspects of an item you carry. Unscanned items stay hidden until scanned with a Thaumometer.")
    @Example("thaumcraft.aspects(\"minecraft:coal\")")
    @SeeAlso({"thaumcraft.scan", "thaumcraft.knowledge"})
    public static ItemAspectsResult aspects(ServerCall call, AspectsArgs args) {
        NumenPlayer her = call.her();
        Stacks.Which which = args.item().in(her.inventory);
        ItemStack probe = Stacks.pick(her.inventory, which)
            .map(p -> her.inventory.mainInventory[p.slot()].copy())
            .orElseGet(() -> {
                Integer m = which.meta();
                int dmg = (m == null || m < 0) ? 0 : m;
                return new ItemStack(which.item(), 1, dmg);
            });
        probe.stackSize = 1;
        String key = ThaumcraftLookups.itemKey(probe);
        if (!ThaumcraftLookups.isItemScanned(her, probe)) {
            return new ItemAspectsResult(
                key, false, true, Optional.empty(),
                Optional.of("Unscanned item: carry a Thaumometer and call thaumcraft.scan first."));
        }
        AspectList al = ThaumcraftLookups.readItemAspects(probe);
        return new ItemAspectsResult(key, true, false, Optional.of(ThaumcraftLookups.aspectMapFromList(al)), Optional.empty());
    }

    // ---- 4. recipes ----

    public record RecipesArgs(
        @Doc("Optional output item id or display name filter.")
        @Omitted("list any matching recipes") Optional<String> output,
        @Doc("Recipe kind: all, arcane, crucible, or infusion.")
        @Omitted("all") Optional<String> kind,
        @Doc("If true, include only recipes whose prerequisite research you have completed.")
        @Omitted("false") Optional<Boolean> knownOnly,
        @Doc("Maximum number of recipes to return (1-50).")
        @Omitted("return up to 20 recipes") Optional<Integer> limit) {}

    @Fn("Search Thaumcraft arcane workbench, crucible, and infusion recipes with unlock status.")
    @Example("thaumcraft.recipes({output = \"nitor\", kind = \"crucible\", limit = 10})")
    @Note("Dynamic wand assembly recipes (Thaumcraft:WandCasting@<meta>) are registered as special recipes: query nei.recipes(\"Thaumcraft:WandCasting@<meta>\") for exact 3x3 slot layouts.")
    @SeeAlso({"thaumcraft.knowledge", "thaumcraft.arcane_craft", "thaumcraft.crucible_craft"})
    public static List<RecipeEntry> recipes(ServerCall call, RecipesArgs args) {
        String type = ThaumcraftLogic.normalizeRecipeType(args.kind());
        int limit = ThaumcraftLogic.normalizeLimit(args.limit(), ThaumcraftLogic.DEFAULT_LIMIT, ThaumcraftLogic.MAX_LIMIT);
        boolean knownOnly = args.knownOnly().orElse(false);
        String q = args.output().orElse("").trim();
        NumenPlayer her = call.her();
        List<RecipeEntry> out = new ArrayList<>();

        if ("all".equals(type) || "arcane".equals(type)) {
            for (IArcaneRecipe ar : ThaumcraftLookups.findArcaneRecipes(q)) {
                if (out.size() >= limit) {
                    return out;
                }
                String resKey = ar.getResearch() == null ? "" : ar.getResearch();
                boolean unlocked = ThaumcraftLookups.isResearchUnlocked(her, resKey);
                if (knownOnly && !unlocked) {
                    continue;
                }
                AspectList al = ar.getAspects();
                out.add(new RecipeEntry(
                    "arcane", ThaumcraftLookups.itemKey(ar.getRecipeOutput()), resKey, unlocked,
                    al != null && al.size() > 0 ? Optional.of(ThaumcraftLookups.aspectMapFromList(al)) : Optional.empty(),
                    ThaumcraftLookups.describeArcaneInputs(ar), Optional.empty(), Optional.empty()));
            }
        }
        if ("all".equals(type) || "crucible".equals(type)) {
            for (CrucibleRecipe cr : ThaumcraftLookups.findCrucibleRecipes(q)) {
                if (out.size() >= limit) {
                    return out;
                }
                String resKey = cr.key == null ? "" : cr.key;
                boolean unlocked = ThaumcraftLookups.isResearchUnlocked(her, resKey);
                if (knownOnly && !unlocked) {
                    continue;
                }
                out.add(new RecipeEntry(
                    "crucible", ThaumcraftLookups.itemKey(cr.getRecipeOutput()), resKey, unlocked,
                    cr.aspects != null && cr.aspects.size() > 0 ? Optional.of(ThaumcraftLookups.aspectMapFromList(cr.aspects)) : Optional.empty(),
                    List.of(), Optional.of(ThaumcraftLookups.describeIngredient(cr.catalyst)), Optional.empty()));
            }
        }
        if ("all".equals(type) || "infusion".equals(type)) {
            for (InfusionRecipe ir : ThaumcraftLookups.findInfusionRecipes(q)) {
                if (out.size() >= limit) {
                    return out;
                }
                String resKey = ir.getResearch() == null ? "" : ir.getResearch();
                boolean unlocked = ThaumcraftLookups.isResearchUnlocked(her, resKey);
                if (knownOnly && !unlocked) {
                    continue;
                }
                List<String> inputs = new ArrayList<>();
                if (ir.getComponents() != null) {
                    for (ItemStack c : ir.getComponents()) {
                        if (!Stacks.isEmpty(c)) {
                            inputs.add(ThaumcraftLookups.itemKey(c));
                        }
                    }
                }
                out.add(new RecipeEntry(
                    "infusion", ThaumcraftLookups.itemKey((ItemStack) ir.getRecipeOutput()), resKey, unlocked,
                    ir.getAspects() != null && ir.getAspects().size() > 0 ? Optional.of(ThaumcraftLookups.aspectMapFromList(ir.getAspects())) : Optional.empty(),
                    inputs,
                    ir.getRecipeInput() != null ? Optional.of(ThaumcraftLookups.itemKey(ir.getRecipeInput())) : Optional.empty(),
                    Optional.of(ir.getInstability())));
            }
        }
        return out;
    }

    // ---- 5. scan_nodes ----

    public record ScanNodesArgs(
        @Doc("Search radius in blocks (1-48).")
        @Omitted("16") Optional<Integer> radius,
        @Doc("Maximum number of nodes to return (1-50).")
        @Omitted("20") Optional<Integer> limit) {}

    @Fn("Scan loaded chunks for Thaumcraft aura nodes. Requires holding a Thaumometer or wearing Goggles/Revealer; exact aspect values require Goggles of Revealing.")
    @Example("thaumcraft.scan_nodes({radius = 24, limit = 10})")
    @SeeAlso({"thaumcraft.scan", "thaumcraft.charge_wand"})
    public static ScanNodesResult scanNodes(ServerCall call, ScanNodesArgs args) {
        int radius = ThaumcraftLogic.normalizeRadius(args.radius(), ThaumcraftLogic.DEFAULT_SCAN_RADIUS, ThaumcraftLogic.MAX_SCAN_RADIUS);
        int limit = ThaumcraftLogic.normalizeLimit(args.limit(), ThaumcraftLogic.DEFAULT_LIMIT, ThaumcraftLogic.MAX_LIMIT);
        NumenPlayer her = call.her();
        boolean canSee = ThaumcraftLookups.canSeeNodes(her);
        boolean goggles = ThaumcraftLookups.canReadAuraDetails(her);
        if (!canSee) {
            return new ScanNodesResult(
                false, false, 0, List.of(),
                Optional.of("Hold a Thaumometer or wear Goggles of Revealing to detect aura nodes."));
        }
        WorldServer world = her.getServerForPlayer();
        int px = (int) Math.floor(her.posX);
        int py = (int) Math.floor(her.posY);
        int pz = (int) Math.floor(her.posZ);
        int rSq = radius * radius;
        int minCx = (px - radius) >> 4;
        int maxCx = (px + radius) >> 4;
        int minCz = (pz - radius) >> 4;
        int maxCz = (pz + radius) >> 4;

        List<NodeSnapshot> found = new ArrayList<>();
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (!world.blockExists(cx << 4, 64, cz << 4)) {
                    continue;
                }
                Chunk chunk = world.getChunkFromChunkCoords(cx, cz);
                for (Object obj : chunk.chunkTileEntityMap.values()) {
                    if (!(obj instanceof TileEntity te) || !(te instanceof INode node)) {
                        continue;
                    }
                    int dx = te.xCoord - px;
                    int dy = te.yCoord - py;
                    int dz = te.zCoord - pz;
                    if (dx * dx + dy * dy + dz * dz > rSq) {
                        continue;
                    }
                    found.add(ThaumcraftLookups.snapshotNode(her, new BlockPos(te.xCoord, te.yCoord, te.zCoord), node));
                }
            }
        }
        found.sort(Comparator.comparingDouble(NodeSnapshot::distance));
        int total = found.size();
        if (found.size() > limit) {
            found = new ArrayList<>(found.subList(0, limit));
        }
        Optional<String> hint = goggles
            ? Optional.empty()
            : Optional.of("Wear Goggles of Revealing to inspect exact node aspect values.");
        return new ScanNodesResult(true, goggles, total, found, hint);
    }

    // ---- 6. scan ----

    public record ScanArgs(
        @Doc("Block or aura node position to scan.")
        @Omitted("omit when scanning an entity or item") Optional<BlockPos> pos,
        @Doc("Entity UUID string to scan.")
        @Omitted("omit when scanning a block or item") Optional<String> entity,
        @Doc("Inventory item to scan with the Thaumometer.")
        @Omitted("omit when scanning a block or entity") Optional<StackRef> item) {}

    @Fn("Scan a block, aura node, entity, or carried item using a real Thaumometer to gain research aspects.")
    @Example("thaumcraft.scan({pos = {x = 0, y = 6, z = 0}})")
    @SeeAlso({"thaumcraft.scan_nodes", "thaumcraft.aspects", "thaumcraft.knowledge"})
    public static Pending<ActionResult> scan(ServerCall call, ScanArgs args) {
        int provided = (args.pos().isPresent() ? 1 : 0)
            + (args.entity().isPresent() ? 1 : 0)
            + (args.item().isPresent() ? 1 : 0);
        if (provided != 1) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "provide exactly one of pos, entity, or item to thaumcraft.scan", null);
        }
        if (args.pos().isPresent()) {
            ThaumcraftActionTaskRecord rec = new ThaumcraftActionTaskRecord(
                call, ActionKind.SCAN_BLOCK, args.pos().get(), null, null,
                Optional.empty(), Optional.empty(), Optional.empty(), 1, 1, Map.of(), null, List.of(), Optional.empty(), 0);
            return call.sync(rec);
        }
        if (args.entity().isPresent()) {
            UUID uuid;
            try {
                uuid = UUID.fromString(args.entity().get().trim());
            } catch (IllegalArgumentException bad) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "invalid entity UUID: " + args.entity().get(), null);
            }
            WorldServer world = call.her().getServerForPlayer();
            Entity found = null;
            for (Object o : world.loadedEntityList) {
                if (o instanceof Entity e && uuid.equals(e.getUniqueID())) {
                    found = e;
                    break;
                }
            }
            if (found == null) {
                throw new ApiError(ErrorKind.NOT_FOUND, "entity not found: " + uuid, null);
            }
            ThaumcraftActionTaskRecord rec = new ThaumcraftActionTaskRecord(
                call, ActionKind.SCAN_ENTITY, null, uuid, null,
                Optional.empty(), Optional.empty(), Optional.empty(), 1, 1, Map.of(), null, List.of(), Optional.empty(), 0);
            return call.sync(rec);
        }
        Stacks.Which which = args.item().get().in(call.her().inventory);
        ThaumcraftActionTaskRecord rec = new ThaumcraftActionTaskRecord(
            call, ActionKind.SCAN_ITEM, null, null, which,
            Optional.empty(), Optional.empty(), Optional.empty(), 1, 1, Map.of(), null, List.of(), Optional.empty(), 0);
        return call.sync(rec);
    }

    // ---- 7. charge_wand ----

    public record ChargeWandArgs(
        @Doc("Position of the aura node.") BlockPos pos,
        @Doc("Optional wand filter (item id, id@meta, id:meta, or Stack entry from minecraft.items).")
        @Omitted("use first wand in inventory") Optional<StackRef> wand,
        @Doc("Minimum Vis to leave behind in every aspect of the node (default 1 to protect the node).")
        @Omitted("1") Optional<Integer> minKeep,
        @Doc("Optional single primal aspect tag to drain (e.g. ignis).")
        @Omitted("drain all aspects needed by the wand") Optional<String> aspect) {}

    @Fn("Walk to a Thaumcraft aura node and safely charge a wand without dropping any node aspect below min_keep (default 1).")
    @Example("thaumcraft.charge_wand({x = 0, y = 6, z = 0}, {min_keep = 5})")
    @SeeAlso({"thaumcraft.scan_nodes", "thaumcraft.arcane_craft"})
    public static Pending<ActionResult> chargeWand(ServerCall call, ChargeWandArgs args) {
        int minKeep = ThaumcraftLogic.normalizeMinKeep(args.minKeep());
        if (args.aspect().isPresent() && ThaumcraftLookups.parseAspect(args.aspect().get()) == null) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "unknown Thaumcraft aspect: " + args.aspect().get(), null);
        }
        Optional<Stacks.Which> wandFilter = args.wand()
            .map(ref -> ThaumcraftLookups.resolveWandFilter(call.her().inventory, ref));
        ThaumcraftActionTaskRecord rec = new ThaumcraftActionTaskRecord(
            call, ActionKind.CHARGE_WAND, args.pos(), null, null,
            wandFilter, Optional.empty(), args.aspect(), minKeep, 1, Map.of(), null, List.of(), Optional.empty(), 0);
        return call.sync(rec);
    }

    // ---- 8. arcane_workbench ----

    public record PosArgs(
        @Doc("Block position.") BlockPos pos) {}

    @Fn("Inspect a Thaumcraft arcane workbench: wand Vis, 3x3 crafting grid, and matched arcane recipe output.")
    @Example("thaumcraft.arcane_workbench({x = 2, y = 4, z = 0})")
    @SeeAlso({"thaumcraft.arcane_craft", "thaumcraft.recipes"})
    public static ArcaneWorkbenchSnapshot arcaneWorkbench(ServerCall call, PosArgs args) {
        NumenPlayer her = call.her();
        WorldServer world = her.getServerForPlayer();
        TileEntity te = world.getTileEntity(args.pos().x(), args.pos().y(), args.pos().z());
        if (!(te instanceof TileArcaneWorkbench wb)) {
            throw new ApiError(ErrorKind.NOT_FOUND, "no Thaumcraft arcane workbench at " + args.pos(), null);
        }
        return ThaumcraftLookups.snapshotWorkbench(world, her, args.pos(), wb);
    }

    // ---- 9. arcane_craft ----

    public record ArcaneCraftArgs(
        @Doc("Position of the arcane workbench.") BlockPos pos,
        @Doc("Map of crafting grid slots (0-8) to item refs to place from your inventory.")
        @Omitted("specify slot items map or recipe output query") Optional<Map<String, StackRef>> grid,
        @Doc("Optional wand filter if the workbench has no wand in slot 10 (id, id@meta, or Stack entry).")
        @Omitted("use workbench wand or first carried wand") Optional<StackRef> wand) {}

    @Fn("Walk to an arcane workbench, place ingredients into slots 0-8, borrow a wand if needed, and craft while consuming real Vis and materials.")
    @Example("thaumcraft.arcane_craft({x = 2, y = 4, z = 0}, {grid = {[\"0\"] = \"minecraft:stick\"}})")
    @SeeAlso({"thaumcraft.arcane_workbench", "thaumcraft.charge_wand", "thaumcraft.recipes"})
    public static Pending<ActionResult> arcaneCraft(ServerCall call, ArcaneCraftArgs args) {
        if (args.grid().isEmpty() || args.grid().get().isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "grid must map at least one slot (0-8) to an item ref", null);
        }
        NumenPlayer her = call.her();
        Map<Integer, Stacks.Which> parsedSlots = new LinkedHashMap<>();
        for (Map.Entry<String, StackRef> e : args.grid().get().entrySet()) {
            int slot;
            try {
                slot = Integer.parseInt(e.getKey().trim());
            } catch (NumberFormatException nfe) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "grid slot key must be integer 0..8; got " + e.getKey(), null);
            }
            if (slot < 0 || slot > 8) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "grid slot must be between 0 and 8; got " + slot, null);
            }
            parsedSlots.put(slot, e.getValue().in(her.inventory));
        }
        Optional<Stacks.Which> wandFilter = args.wand()
            .map(ref -> ThaumcraftLookups.resolveWandFilter(her.inventory, ref));
        ThaumcraftActionTaskRecord rec = new ThaumcraftActionTaskRecord(
            call, ActionKind.ARCANE_CRAFT, args.pos(), null, null,
            wandFilter, Optional.empty(), Optional.empty(), 1, 1, parsedSlots, null, List.of(), Optional.empty(), 0);
        return call.sync(rec);
    }

    // ---- 10. crucible ----

    @Fn("Inspect a Thaumcraft crucible: water level, heat source, boiling state, and dissolved aspects (aspects require Goggles of Revealing).")
    @Example("thaumcraft.crucible({x = 4, y = 4, z = 0})")
    @SeeAlso({"thaumcraft.crucible_fill_water", "thaumcraft.crucible_craft"})
    public static CrucibleSnapshot crucible(ServerCall call, PosArgs args) {
        NumenPlayer her = call.her();
        WorldServer world = her.getServerForPlayer();
        TileEntity te = world.getTileEntity(args.pos().x(), args.pos().y(), args.pos().z());
        if (!(te instanceof TileCrucible crucible)) {
            throw new ApiError(ErrorKind.NOT_FOUND, "no Thaumcraft crucible at " + args.pos(), null);
        }
        return ThaumcraftLookups.snapshotCrucible(world, her, args.pos(), crucible);
    }

    // ---- 11. crucible_fill_water ----

    public record CrucibleFillWaterArgs(
        @Doc("Position of the crucible.") BlockPos pos,
        @Doc("Water container item in inventory (e.g. minecraft:water_bucket).") StackRef item,
        @Doc("Maximum number of containers to pour (1-64).")
        @Omitted("1") Optional<Integer> count) {}

    @Fn("Walk to a Thaumcraft crucible and fill it with water using real water containers, returning empty containers.")
    @Example("thaumcraft.crucible_fill_water({x = 4, y = 4, z = 0}, \"minecraft:water_bucket\")")
    @SeeAlso({"thaumcraft.crucible", "thaumcraft.crucible_craft"})
    public static Pending<ActionResult> crucibleFillWater(ServerCall call, CrucibleFillWaterArgs args) {
        int count = ThaumcraftLogic.normalizeCount(args.count(), ThaumcraftLogic.DEFAULT_COUNT, ThaumcraftLogic.MAX_COUNT);
        Stacks.Which which = args.item().in(call.her().inventory);
        ThaumcraftActionTaskRecord rec = new ThaumcraftActionTaskRecord(
            call, ActionKind.CRUCIBLE_FILL_WATER, args.pos(), null, which,
            Optional.empty(), Optional.empty(), Optional.empty(), 1, count, Map.of(), null, List.of(), Optional.empty(), 0);
        return call.sync(rec);
    }

    // ---- 12. crucible_craft ----

    public record CrucibleCraftArgs(
        @Doc("Position of the crucible.") BlockPos pos,
        @Doc("Target crucible recipe output query (e.g. Thaumcraft:ItemResource@1 or nitor).") String recipe,
        @Doc("Aspect-providing items from your inventory to dissolve before throwing the catalyst.")
        @Omitted("empty if crucible already contains required aspects") Optional<List<StackRef>> items,
        @Doc("Optional catalyst item ref; omit to auto-pick a matching catalyst from your inventory.")
        @Omitted("auto-pick matching catalyst") Optional<StackRef> catalyst,
        @Doc("Maximum leftover aspect tags allowed after crafting (default 0 to avoid Flux).")
        @Omitted("0") Optional<Integer> maxFlux) {}

    @Fn("Perform crucible alchemy safely: verifies research unlock, heat source, boiling, water, and refuses crafts that overflow or leave more aspects than max_flux.")
    @Example("thaumcraft.crucible_craft({x = 4, y = 4, z = 0}, \"nitor\", {items = {\"minecraft:coal\", \"minecraft:torch\"}, catalyst = \"minecraft:glowstone_dust\", max_flux = 10})")
    @SeeAlso({"thaumcraft.crucible", "thaumcraft.crucible_fill_water", "thaumcraft.recipes"})
    public static Pending<ActionResult> crucibleCraft(ServerCall call, CrucibleCraftArgs args) {
        if (args.recipe() == null || args.recipe().isBlank()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "recipe must not be blank", null);
        }
        int maxFlux = ThaumcraftLogic.normalizeMaxFlux(args.maxFlux());
        NumenPlayer her = call.her();
        List<Stacks.Which> inputs = new ArrayList<>();
        if (args.items().isPresent()) {
            for (StackRef ref : args.items().get()) {
                inputs.add(ref.in(her.inventory));
            }
        }
        Optional<Stacks.Which> cat = args.catalyst().map(c -> c.in(her.inventory));
        ThaumcraftActionTaskRecord rec = new ThaumcraftActionTaskRecord(
            call, ActionKind.CRUCIBLE_CRAFT, args.pos(), null, null,
            Optional.empty(), Optional.empty(), Optional.empty(), 1, 1, Map.of(),
            args.recipe().trim(), inputs, cat, maxFlux);
        return call.sync(rec);
    }
}
