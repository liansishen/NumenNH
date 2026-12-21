package com.liansishen.numen.plugins.thaumcraft;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Omitted;
import com.liansishen.numen.api.sdk.Pending;
import com.liansishen.numen.api.sdk.SeeAlso;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.sdk.StackRef;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftPhase2Lookups.EssentiaNetworkSnapshot;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftPhase2Lookups.InfusionAltarSnapshot;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftPhase2Lookups.Phase2ActionResult;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftPhase2Lookups.ResearchTableSnapshot;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftPhase2TaskRecord.ActionKind;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftPhase2TaskRecord.HexPlacement;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import thaumcraft.common.tiles.TileInfusionMatrix;
import thaumcraft.common.tiles.TileResearchTable;

/**
 * 神秘时代（Thaumcraft 4）Phase 2 服务端 Lua API（12 个函数）：
 * 研究台、源质蒸馏/管网与注魔祭坛。
 */
public final class NumenThaumcraftPhase2Api {

    private NumenThaumcraftPhase2Api() {}

    public record PosArgs(
        @Doc("Block position.") BlockPos pos) {}

    // ---- 1. research_table ----

    @Fn("Inspect a Thaumcraft research table: scribing tools ink, loaded research note, hex grid, and bonus aspects.")
    @Example("thaumcraft.research_table({x = 0, y = 4, z = 0})")
    @SeeAlso({"thaumcraft.create_research_note", "thaumcraft.combine_aspects", "thaumcraft.research_solve", "thaumcraft.duplicate_research"})
    public static ResearchTableSnapshot researchTable(ServerCall call, PosArgs args) {
        NumenPlayer her = call.her();
        WorldServer world = her.getServerForPlayer();
        TileEntity te = world.getTileEntity(args.pos().x(), args.pos().y(), args.pos().z());
        if (!(te instanceof TileResearchTable rt)) {
            throw new ApiError(ErrorKind.NOT_FOUND, "no Thaumcraft research table at " + args.pos(), null);
        }
        return ThaumcraftPhase2Lookups.snapshotResearchTable(her, args.pos(), rt);
    }

    // ---- 2. create_research_note ----

    public record CreateNoteArgs(
        @Doc("Research key to draft onto paper (e.g. ALUMENTUM, TUBES, JARLABEL).") String research) {}

    @Fn("Create an incomplete Thaumcraft research note using carried paper and scribing tools ink (prerequisites must be met).")
    @Example("thaumcraft.create_research_note(\"ALUMENTUM\")")
    @SeeAlso({"thaumcraft.knowledge", "thaumcraft.research_table", "thaumcraft.research_solve"})
    public static Pending<Phase2ActionResult> createResearchNote(ServerCall call, CreateNoteArgs args) {
        if (args.research() == null || args.research().isBlank()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "research key must not be blank", null);
        }
        ThaumcraftPhase2TaskRecord rec = new ThaumcraftPhase2TaskRecord(
            call, ActionKind.CREATE_RESEARCH_NOTE, null, args.research().trim(),
            null, null, 1, 0, Optional.empty(), Optional.empty(),
            List.of(), false, false, "", Optional.empty(), Optional.empty(), false,
            ThaumcraftLogic.DEFAULT_MAX_INSTABILITY, false, false, ThaumcraftLogic.DEFAULT_TIMEOUT_SECONDS);
        return call.sync(rec);
    }

    // ---- 3. combine_aspects ----

    public record CombineAspectsArgs(
        @Doc("Position of the research table.") BlockPos pos,
        @Doc("First discovered aspect tag (e.g. ignis).") String aspect1,
        @Doc("Second discovered aspect tag (e.g. aer).") String aspect2,
        @Doc("How many times to combine (1-64).")
        @Omitted("1") Optional<Integer> count) {}

    @Fn("Combine two discovered aspects at a research table, consuming real aspect points (or table bonus aspects) to discover and gain the compound aspect.")
    @Example("thaumcraft.combine_aspects({x = 0, y = 4, z = 0}, \"ignis\", \"aer\", {count = 2})")
    @SeeAlso({"thaumcraft.aspect_tree", "thaumcraft.research_solve"})
    public static Pending<Phase2ActionResult> combineAspects(ServerCall call, CombineAspectsArgs args) {
        if (args.aspect1() == null || args.aspect1().isBlank() || args.aspect2() == null || args.aspect2().isBlank()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "aspect1 and aspect2 must not be blank", null);
        }
        int count = ThaumcraftLogic.normalizeCount(args.count(), ThaumcraftLogic.DEFAULT_COUNT, ThaumcraftLogic.MAX_COUNT);
        ThaumcraftPhase2TaskRecord rec = new ThaumcraftPhase2TaskRecord(
            call, ActionKind.COMBINE_ASPECTS, args.pos(), null,
            args.aspect1().trim(), args.aspect2().trim(), count, 0, Optional.empty(), Optional.empty(),
            List.of(), false, false, "", Optional.empty(), Optional.empty(), false,
            ThaumcraftLogic.DEFAULT_MAX_INSTABILITY, false, false, ThaumcraftLogic.DEFAULT_TIMEOUT_SECONDS);
        return call.sync(rec);
    }

    // ---- 4. research_solve ----

    public record HexPlaceArg(
        @Doc("Hex axial q coordinate.") int q,
        @Doc("Hex axial r coordinate.") int r,
        @Doc("Aspect tag to place (or empty string to erase a player-placed hex).") String aspect) {}

    public record ResearchSolveArgs(
        @Doc("Position of the research table.") BlockPos pos,
        @Doc("Optional incomplete research note from inventory to insert when slot 1 is empty.")
        @Omitted("use note already in slot 1 or first incomplete note in inventory") Optional<StackRef> note,
        @Doc("Explicit list of hex placements {q, r, aspect} to apply manually.")
        @Omitted("use auto_solve when place is omitted") Optional<List<HexPlaceArg>> place,
        @Doc("When true, automatically solve the hex puzzle using only discovered aspects and real aspect points.")
        @Omitted("true when place is omitted, false otherwise") Optional<Boolean> autoSolve,
        @Doc("Take the completed note back into your backpack when solved.")
        @Omitted("true") Optional<Boolean> takeNote) {}

    @Fn("Solve a Thaumcraft research note at a research table either manually (place) or automatically (auto_solve) using real ink and aspect points.")
    @Example("thaumcraft.research_solve({x = 0, y = 4, z = 0}, {auto_solve = true, take_note = true})")
    @SeeAlso({"thaumcraft.research_table", "thaumcraft.create_research_note", "thaumcraft.duplicate_research"})
    public static Pending<Phase2ActionResult> researchSolve(ServerCall call, ResearchSolveArgs args) {
        List<HexPlacement> placements = new ArrayList<>();
        if (args.place().isPresent()) {
            for (HexPlaceArg h : args.place().get()) {
                placements.add(new HexPlacement(h.q(), h.r(), h.aspect() == null ? "" : h.aspect().trim()));
            }
        }
        boolean autoSolve = args.autoSolve().orElse(placements.isEmpty());
        if (!autoSolve && placements.isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "provide non-empty place list or set auto_solve = true", null);
        }
        Optional<Stacks.Which> noteFilter = args.note().map(ref -> ref.in(call.her().inventory));
        boolean takeNote = args.takeNote().orElse(true);
        ThaumcraftPhase2TaskRecord rec = new ThaumcraftPhase2TaskRecord(
            call, ActionKind.RESEARCH_SOLVE, args.pos(), null,
            null, null, 1, 0, noteFilter, Optional.empty(),
            placements, autoSolve, takeNote, "", Optional.empty(), Optional.empty(), false,
            ThaumcraftLogic.DEFAULT_MAX_INSTABILITY, false, false, ThaumcraftLogic.DEFAULT_TIMEOUT_SECONDS);
        return call.sync(rec);
    }

    // ---- 5. duplicate_research ----

    public record DuplicateArgs(
        @Doc("Position of the research table.") BlockPos pos,
        @Doc("Take the duplicated completed note stack back into your backpack.")
        @Omitted("true") Optional<Boolean> takeNote) {}

    @Fn("Duplicate a completed Thaumcraft research note (damage 64) at a research table using real paper, ink sac, and research rules.")
    @Example("thaumcraft.duplicate_research({x = 0, y = 4, z = 0}, {take_note = true})")
    @SeeAlso({"thaumcraft.research_table", "thaumcraft.research_solve"})
    public static Pending<Phase2ActionResult> duplicateResearch(ServerCall call, DuplicateArgs args) {
        boolean takeNote = args.takeNote().orElse(true);
        ThaumcraftPhase2TaskRecord rec = new ThaumcraftPhase2TaskRecord(
            call, ActionKind.DUPLICATE_RESEARCH, args.pos(), null,
            null, null, 1, 0, Optional.empty(), Optional.empty(),
            List.of(), false, takeNote, "", Optional.empty(), Optional.empty(), false,
            ThaumcraftLogic.DEFAULT_MAX_INSTABILITY, false, false, ThaumcraftLogic.DEFAULT_TIMEOUT_SECONDS);
        return call.sync(rec);
    }

    // ---- 6. essentia_network ----

    public record EssentiaNetworkArgs(
        @Doc("Optional center block position.")
        @Omitted("use your current position") Optional<BlockPos> pos,
        @Doc("Search radius in blocks (1-32).")
        @Omitted("12") Optional<Integer> radius,
        @Doc("Maximum device entries to return (1-50).")
        @Omitted("30") Optional<Integer> limit) {}

    @Fn("Scan nearby Thaumcraft alchemy furnaces, alembics, jars, reservoirs, and essentia tubes (exact amounts require Goggles of Revealing).")
    @Example("thaumcraft.essentia_network({radius = 12, limit = 30})")
    @SeeAlso({"thaumcraft.essentia_smelt", "thaumcraft.essentia_transfer", "thaumcraft.essentia_configure"})
    public static EssentiaNetworkSnapshot essentiaNetwork(ServerCall call, EssentiaNetworkArgs args) {
        NumenPlayer her = call.her();
        int radius = ThaumcraftLogic.normalizeRadius(args.radius(), 12, 32);
        int limit = ThaumcraftLogic.normalizeLimit(args.limit(), 30, ThaumcraftLogic.MAX_LIMIT);
        BlockPos center = args.pos().orElseGet(() -> new BlockPos(
            (int) Math.floor(her.posX),
            (int) Math.floor(her.posY),
            (int) Math.floor(her.posZ)));
        return ThaumcraftPhase2Lookups.scanEssentiaNetwork(her.getServerForPlayer(), her, center, radius, limit);
    }

    // ---- 7. essentia_smelt ----

    public record EssentiaSmeltArgs(
        @Doc("Position of the alchemy furnace.") BlockPos pos,
        @Doc("Optional aspect-bearing item to load into slot 0.")
        @Omitted("skip loading input item") Optional<StackRef> item,
        @Doc("Optional fuel item to load into slot 1.")
        @Omitted("skip loading fuel") Optional<StackRef> fuel,
        @Doc("Maximum number of input items to insert (1-64).")
        @Omitted("1") Optional<Integer> count,
        @Doc("Maximum number of fuel items to insert (1-64).")
        @Omitted("1") Optional<Integer> fuelCount) {}

    @Fn("Load aspect-bearing input items and/or fuel into a Thaumcraft alchemy furnace for essentia distillation.")
    @Example("thaumcraft.essentia_smelt({x = 2, y = 4, z = 0}, {item = \"minecraft:coal\", fuel = \"minecraft:coal\", count = 1, fuel_count = 1})")
    @SeeAlso({"thaumcraft.essentia_network", "thaumcraft.essentia_transfer"})
    public static Pending<Phase2ActionResult> essentiaSmelt(ServerCall call, EssentiaSmeltArgs args) {
        if (args.item().isEmpty() && args.fuel().isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "provide at least one of item or fuel", null);
        }
        int count = ThaumcraftLogic.normalizeCount(args.count(), ThaumcraftLogic.DEFAULT_COUNT, ThaumcraftLogic.MAX_COUNT);
        int fuelCount = ThaumcraftLogic.normalizeCount(args.fuelCount(), ThaumcraftLogic.DEFAULT_COUNT, ThaumcraftLogic.MAX_COUNT);
        NumenPlayer her = call.her();
        Optional<Stacks.Which> itemFilter = args.item().map(ref -> ref.in(her.inventory));
        Optional<Stacks.Which> fuelFilter = args.fuel().map(ref -> ref.in(her.inventory));
        ThaumcraftPhase2TaskRecord rec = new ThaumcraftPhase2TaskRecord(
            call, ActionKind.ESSENTIA_SMELT, args.pos(), null,
            null, null, count, fuelCount, itemFilter, fuelFilter,
            List.of(), false, false, "", Optional.empty(), Optional.empty(), false,
            ThaumcraftLogic.DEFAULT_MAX_INSTABILITY, false, false, ThaumcraftLogic.DEFAULT_TIMEOUT_SECONDS);
        return call.sync(rec);
    }

    // ---- 8. essentia_transfer ----

    public record EssentiaTransferArgs(
        @Doc("Position of the alembic, jar, or essentia reservoir.") BlockPos pos,
        @Doc("Transfer direction: fill_phial or empty_phial.") String mode,
        @Doc("Optional aspect tag filter (e.g. ignis).")
        @Omitted("auto-pick available aspect") Optional<String> aspect,
        @Doc("Maximum number of phials to fill or pour (1-64).")
        @Omitted("1") Optional<Integer> count) {}

    @Fn("Transfer essentia between alembics, jars, or reservoirs and real glass phials (8 essentia per phial).")
    @Example("thaumcraft.essentia_transfer({x = 2, y = 4, z = 2}, \"fill_phial\", {aspect = \"ignis\", count = 1})")
    @SeeAlso({"thaumcraft.essentia_network", "thaumcraft.essentia_configure"})
    public static Pending<Phase2ActionResult> essentiaTransfer(ServerCall call, EssentiaTransferArgs args) {
        String mode = ThaumcraftLogic.normalizeTransferMode(args.mode());
        int count = ThaumcraftLogic.normalizeCount(args.count(), ThaumcraftLogic.DEFAULT_COUNT, ThaumcraftLogic.MAX_COUNT);
        if (args.aspect().isPresent() && !args.aspect().get().isBlank()
            && ThaumcraftLookups.parseAspect(args.aspect().get()) == null) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "unknown aspect: " + args.aspect().get(), null);
        }
        ThaumcraftPhase2TaskRecord rec = new ThaumcraftPhase2TaskRecord(
            call, ActionKind.ESSENTIA_TRANSFER, args.pos(), null,
            args.aspect().orElse(""), null, count, 0, Optional.empty(), Optional.empty(),
            List.of(), false, false, mode, Optional.empty(), Optional.empty(), false,
            ThaumcraftLogic.DEFAULT_MAX_INSTABILITY, false, false, ThaumcraftLogic.DEFAULT_TIMEOUT_SECONDS);
        return call.sync(rec);
    }

    // ---- 9. essentia_configure ----

    public record EssentiaConfigureArgs(
        @Doc("Position of the valve tube, filter tube, or fillable jar.") BlockPos pos,
        @Doc("Action: toggle_valve, open_valve, close_valve, set_label, clear_label, set_filter, or clear_filter.") String action,
        @Doc("Aspect tag for set_label or set_filter.")
        @Omitted("infer from label or jar contents") Optional<String> aspect) {}

    @Fn("Configure Thaumcraft essentia valves, filter tubes, or jar labels using real labels/samples.")
    @Example("thaumcraft.essentia_configure({x = 2, y = 5, z = 1}, \"toggle_valve\")")
    @SeeAlso({"thaumcraft.essentia_network", "thaumcraft.essentia_transfer"})
    public static Pending<Phase2ActionResult> essentiaConfigure(ServerCall call, EssentiaConfigureArgs args) {
        String action = ThaumcraftLogic.normalizeConfigureAction(args.action());
        if (args.aspect().isPresent() && !args.aspect().get().isBlank()
            && ThaumcraftLookups.parseAspect(args.aspect().get()) == null) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "unknown aspect: " + args.aspect().get(), null);
        }
        ThaumcraftPhase2TaskRecord rec = new ThaumcraftPhase2TaskRecord(
            call, ActionKind.ESSENTIA_CONFIGURE, args.pos(), null,
            args.aspect().orElse(""), null, 1, 0, Optional.empty(), Optional.empty(),
            List.of(), false, false, action, Optional.empty(), Optional.empty(), false,
            ThaumcraftLogic.DEFAULT_MAX_INSTABILITY, false, false, ThaumcraftLogic.DEFAULT_TIMEOUT_SECONDS);
        return call.sync(rec);
    }

    // ---- 10. infusion_altar ----

    @Fn("Inspect a Thaumcraft infusion altar: structure validity, symmetry/stability, asymmetric positions, pedestals, matched recipe, and (with Goggles) nearby essentia.")
    @Example("thaumcraft.infusion_altar({x = 10, y = 6, z = 0})")
    @SeeAlso({"thaumcraft.pedestal", "thaumcraft.infusion_start", "thaumcraft.recipes"})
    public static InfusionAltarSnapshot infusionAltar(ServerCall call, PosArgs args) {
        NumenPlayer her = call.her();
        WorldServer world = her.getServerForPlayer();
        TileEntity te = world.getTileEntity(args.pos().x(), args.pos().y(), args.pos().z());
        if (!(te instanceof TileInfusionMatrix matrix)) {
            throw new ApiError(ErrorKind.NOT_FOUND, "no Thaumcraft Runic Matrix at " + args.pos(), null);
        }
        return ThaumcraftPhase2Lookups.snapshotInfusionAltar(world, her, args.pos(), matrix);
    }

    // ---- 11. pedestal ----

    public record PedestalArgs(
        @Doc("Position of the arcane pedestal.") BlockPos pos,
        @Doc("Operation: put or take.") String action,
        @Doc("Item from inventory to place on the pedestal when action is put.")
        @Omitted("omit when action is take") Optional<StackRef> item) {}

    @Fn("Place one item from your backpack onto an empty arcane pedestal or take the item off back into your backpack.")
    @Example("thaumcraft.pedestal({x = 10, y = 4, z = 0}, \"put\", {item = \"minecraft:coal\"})")
    @SeeAlso({"thaumcraft.infusion_altar", "thaumcraft.infusion_start"})
    public static Pending<Phase2ActionResult> pedestal(ServerCall call, PedestalArgs args) {
        String action = ThaumcraftLogic.normalizePedestalAction(args.action());
        if ("put".equals(action) && args.item().isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "pedestal put requires item", null);
        }
        Optional<Stacks.Which> filter = args.item().map(ref -> ref.in(call.her().inventory));
        ThaumcraftPhase2TaskRecord rec = new ThaumcraftPhase2TaskRecord(
            call, ActionKind.PEDESTAL_OP, args.pos(), null,
            null, null, 1, 0, filter, Optional.empty(),
            List.of(), false, false, action, Optional.empty(), Optional.empty(), false,
            ThaumcraftLogic.DEFAULT_MAX_INSTABILITY, false, false, ThaumcraftLogic.DEFAULT_TIMEOUT_SECONDS);
        return call.sync(rec);
    }

    // ---- 12. infusion_start ----

    public record InfusionStartArgs(
        @Doc("Position of the Runic Matrix.") BlockPos pos,
        @Doc("Optional wand filter (id, id@meta, or Stack entry).")
        @Omitted("use first carried wand") Optional<StackRef> wand,
        @Doc("Only activate the altar multiblock without starting infusion.")
        @Omitted("false") Optional<Boolean> activateOnly,
        @Doc("Maximum allowed effective instability (base + symmetry, default 5).")
        @Omitted("5") Optional<Integer> maxInstability,
        @Doc("Skip checking nearby essentia jars before starting.")
        @Omitted("false") Optional<Boolean> ignoreEssentiaCheck,
        @Doc("Wait until the infusion finishes and report the output on the center pedestal.")
        @Omitted("true") Optional<Boolean> waitDone,
        @Doc("Maximum wait duration in seconds when wait_done is true (5-300).")
        @Omitted("120") Optional<Integer> timeoutSeconds) {}

    @Fn("Activate a Runic Matrix with a real wand, verify stability and nearby essentia, start infusion, and optionally wait for completion.")
    @Example("thaumcraft.infusion_start({x = 10, y = 6, z = 0}, {max_instability = 5, wait_done = true, timeout_seconds = 90})")
    @SeeAlso({"thaumcraft.infusion_altar", "thaumcraft.pedestal", "thaumcraft.essentia_network"})
    public static Pending<Phase2ActionResult> infusionStart(ServerCall call, InfusionStartArgs args) {
        int maxInst = ThaumcraftLogic.normalizeMaxInstability(args.maxInstability());
        int timeoutSec = ThaumcraftLogic.normalizeTimeoutSeconds(args.timeoutSeconds());
        boolean activateOnly = args.activateOnly().orElse(false);
        boolean ignoreEssentia = args.ignoreEssentiaCheck().orElse(false);
        boolean waitDone = args.waitDone().orElse(true);
        Optional<Stacks.Which> wandFilter = args.wand()
            .map(ref -> ThaumcraftLookups.resolveWandFilter(call.her().inventory, ref));
        ThaumcraftPhase2TaskRecord rec = new ThaumcraftPhase2TaskRecord(
            call, ActionKind.INFUSION_START, args.pos(), null,
            null, null, 1, 0, Optional.empty(), Optional.empty(),
            List.of(), false, false, "", wandFilter, Optional.empty(), activateOnly,
            maxInst, ignoreEssentia, waitDone, timeoutSec);
        return call.sync(rec);
    }
}
