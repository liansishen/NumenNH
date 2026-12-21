package com.liansishen.numen.plugins.thaumcraft;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;

import com.liansishen.numen.NumenMod;
import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.ServerMainThread;
import com.liansishen.numen.api.entity.CompanionFactory;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.permission.PermissionStore;
import com.liansishen.numen.api.program.CallObserver;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.api.program.ServerPrograms;
import com.liansishen.numen.api.script.Modules;
import com.liansishen.numen.permission.Edit;
import com.liansishen.numen.permission.Tier;
import com.liansishen.numen.permission.Verb;
import com.liansishen.numen.script.ApiReply;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

import thaumcraft.api.ThaumcraftApi;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.crafting.CrucibleRecipe;
import thaumcraft.api.crafting.InfusionRecipe;
import thaumcraft.api.crafting.ShapedArcaneRecipe;
import thaumcraft.api.crafting.ShapelessArcaneRecipe;
import thaumcraft.api.nodes.NodeType;
import thaumcraft.api.research.ResearchCategories;
import thaumcraft.api.research.ResearchCategoryList;
import thaumcraft.api.research.ResearchItem;
import thaumcraft.common.Thaumcraft;
import thaumcraft.common.config.ConfigBlocks;
import thaumcraft.common.config.ConfigItems;
import thaumcraft.common.items.ItemEssence;
import thaumcraft.common.items.ItemResearchNotes;
import thaumcraft.common.items.wands.ItemWandCasting;
import thaumcraft.common.lib.research.PlayerKnowledge;
import thaumcraft.common.lib.research.ResearchManager;
import thaumcraft.common.lib.research.ResearchNoteData;
import thaumcraft.common.tiles.TileAlchemyFurnace;
import thaumcraft.common.tiles.TileAlembic;
import thaumcraft.common.tiles.TileArcaneWorkbench;
import thaumcraft.common.tiles.TileCrucible;
import thaumcraft.common.tiles.TileInfusionMatrix;
import thaumcraft.common.tiles.TileInfusionPillar;
import thaumcraft.common.tiles.TileJarFillable;
import thaumcraft.common.tiles.TileNode;
import thaumcraft.common.tiles.TilePedestal;
import thaumcraft.common.tiles.TileResearchTable;
import thaumcraft.common.tiles.TileTubeFilter;
import thaumcraft.common.tiles.TileTubeValve;

/**
 * Thaumcraft 4 Phase 1 + Phase 2 实机端到端自检器：仅在 {@code ClientPocRunner} 的 {@code autocheck} 模式下调用。
 * 验证脱敏感知、魔导透镜扫描、护目镜读数、安全充魔（min_keep=5）、奥术工作台（未解锁拦截 + 真实合成扣 Vis）、
 * 研究笔记右键学习、坩埚（未解锁拦截 + 真实灌水退空桶 + 沸腾防 Flux 炼金产 Nitor）、
 * 研究台（要素合成 + 制笔记 + 自动求解 + 复制 + 学习解锁）、源质蒸馏/管网与注魔祭坛稳定度及安全注魔。
 */
public final class ThaumcraftSelfCheck {

    private static final long PHASE_TIMEOUT_MS = 120_000L;

    private static final ClientTransport NOOP_TRANSPORT = new ClientTransport() {
        @Override
        public void request(Request request, Consumer<String> done) {
            done.accept(ApiReply.error(ErrorKind.FAILED, "no client transport in self-check", null, null).toString());
        }

        @Override
        public void cancel(String callId) {}
    };

    private enum Phase {
        INIT,
        WAIT_PHASE1,
        SETUP_PHASE2,
        WAIT_PHASE2,
        SETUP_PHASE3,
        WAIT_PHASE3,
        SETUP_PHASE4,
        WAIT_PHASE4,
        CLEANUP,
        DONE
    }

    private record SavedBlock(int x, int y, int z, Block block, int meta) {}

    private static Phase phase = Phase.INIT;
    private static long phaseStartMs;
    private static final AtomicReference<Throwable> failure = new AtomicReference<>();
    private static final AtomicReference<String> receipt = new AtomicReference<>();
    private static volatile boolean serverOpPending;
    private static volatile boolean finished;

    private static final List<SavedBlock> savedBlocks = new ArrayList<>();
    private static WorldServer world;
    private static BlockPos nodePos;
    private static BlockPos workbenchPos;
    private static BlockPos cruciblePos;
    private static UUID companionUuid;
    private static NumenPlayer body;
    private static ItemStack testWand;
    private static CrucibleRecipe nitorRecipe;
    private static String arcaneLockedKey;
    private static String arcaneLockedGridLua;
    private static String arcaneOpenOutKey;
    private static String arcaneOpenBaseId;
    private static String arcaneOpenResearch;
    private static String arcaneOpenGridLua;
    private static String arcaneOpenCostSummary;
    private static int arcaneOpenOutBaseCount;
    private static int arcaneOpenBaseIdCount;
    private static String crucibleItemsLua = "{}";
    private static String crucibleCatLua = "minecraft:glowstone_dust";
    private static int crucibleMaxFlux = 40;

    // Phase 2 (Stage 3/4) fixtures
    private static int arenaOx;
    private static int arenaOy;
    private static int arenaOz;
    private static BlockPos rtPos;
    private static BlockPos furnacePos;
    private static BlockPos alembicPos;
    private static BlockPos valvePos;
    private static BlockPos filterPos;
    private static BlockPos jarAPos;
    private static BlockPos jarBPos;
    private static BlockPos matrixPos;
    private static BlockPos centerPedPos;
    private static final List<BlockPos> asymPedPositions = new ArrayList<>();
    private static final List<BlockPos> infusionJarPositions = new ArrayList<>();
    private static final List<BlockPos> outerPedPositions = new ArrayList<>();
    private static final List<String> infusionCompKeys = new ArrayList<>();
    private static String combineAspect1 = "ignis";
    private static String combineAspect2 = "aer";
    private static String rtTargetKey;
    private static String infusionCenterKey;
    private static String infusionOutKey;
    private static int infusionOutBaseCount;
    private static int infusionEssentiaBefore;
    private static int infusionBaseInst;
    private static boolean phase2OutputsVerified;

    private ThaumcraftSelfCheck() {}

    public static void reset() {
        phase = Phase.INIT;
        phaseStartMs = System.currentTimeMillis();
        failure.set(null);
        receipt.set(null);
        serverOpPending = false;
        finished = false;
    }

    public static boolean step() {
        if (finished) {
            return true;
        }
        Throwable err = failure.get();
        if (err != null) {
            if (err instanceof RuntimeException re) {
                throw re;
            }
            if (err instanceof Error e) {
                throw e;
            }
            throw new AssertionError("Thaumcraft self-check failed", err);
        }
        if (System.currentTimeMillis() - phaseStartMs > PHASE_TIMEOUT_MS) {
            throw new AssertionError("Thaumcraft self-check timed out in phase " + phase);
        }
        if (serverOpPending) {
            return false;
        }
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null) {
            return false;
        }

        switch (phase) {
            case INIT -> {
                serverOpPending = true;
                ServerMainThread.execute(server, () -> {
                    try {
                        setupWorldAndCompanion(server);
                        launchPhase1();
                        phase = Phase.WAIT_PHASE1;
                        phaseStartMs = System.currentTimeMillis();
                    } catch (Throwable t) {
                        failure.set(t);
                    } finally {
                        serverOpPending = false;
                    }
                });
            }
            case WAIT_PHASE1 -> {
                String rec = receipt.getAndSet(null);
                if (rec != null) {
                    assertLuaOk("phase1", rec);
                    phase = Phase.SETUP_PHASE2;
                    phaseStartMs = System.currentTimeMillis();
                }
            }
            case SETUP_PHASE2 -> {
                serverOpPending = true;
                ServerMainThread.execute(server, () -> {
                    try {
                        preparePhase2();
                        launchPhase2();
                        phase = Phase.WAIT_PHASE2;
                        phaseStartMs = System.currentTimeMillis();
                    } catch (Throwable t) {
                        failure.set(t);
                    } finally {
                        serverOpPending = false;
                    }
                });
            }
            case WAIT_PHASE2 -> {
                String rec = receipt.getAndSet(null);
                if (rec != null) {
                    assertLuaOk("phase2", rec);
                    phase = Phase.SETUP_PHASE3;
                    phaseStartMs = System.currentTimeMillis();
                }
            }
            case SETUP_PHASE3 -> {
                serverOpPending = true;
                ServerMainThread.execute(server, () -> {
                    try {
                        preparePhase3();
                        launchPhase3();
                        phase = Phase.WAIT_PHASE3;
                        phaseStartMs = System.currentTimeMillis();
                    } catch (Throwable t) {
                        failure.set(t);
                    } finally {
                        serverOpPending = false;
                    }
                });
            }
            case WAIT_PHASE3 -> {
                String rec = receipt.getAndSet(null);
                if (rec != null) {
                    assertLuaOk("phase3", rec);
                    phase = Phase.SETUP_PHASE4;
                    phaseStartMs = System.currentTimeMillis();
                }
            }
            case SETUP_PHASE4 -> {
                serverOpPending = true;
                ServerMainThread.execute(server, () -> {
                    try {
                        preparePhase4();
                        launchPhase4();
                        phase = Phase.WAIT_PHASE4;
                        phaseStartMs = System.currentTimeMillis();
                    } catch (Throwable t) {
                        failure.set(t);
                    } finally {
                        serverOpPending = false;
                    }
                });
            }
            case WAIT_PHASE4 -> {
                String rec = receipt.getAndSet(null);
                if (rec != null) {
                    assertLuaOk("phase4", rec);
                    phase = Phase.CLEANUP;
                    phaseStartMs = System.currentTimeMillis();
                }
            }
            case CLEANUP -> {
                serverOpPending = true;
                ServerMainThread.execute(server, () -> {
                    try {
                        verifyFinalAndCleanup(server);
                        phase = Phase.DONE;
                        finished = true;
                    } catch (Throwable t) {
                        failure.set(t);
                    } finally {
                        serverOpPending = false;
                    }
                });
            }
            case DONE -> {
                return true;
            }
        }
        return false;
    }

    private static void setupWorldAndCompanion(MinecraftServer server) {
        world = server.worldServerForDimension(0);
        UUID ownerUuid = UUID.randomUUID();
        if (!server.getConfigurationManager().playerEntityList.isEmpty()) {
            Object p = server.getConfigurationManager().playerEntityList.get(0);
            if (p instanceof EntityPlayerMP mp) {
                ownerUuid = mp.getUniqueID();
            }
        }

        ChunkCoordinates spawn = world.getSpawnPoint();
        int ox = spawn.posX + 28;
        int oy = 4; // 超平坦地面 y=3，方块放置 y=4
        int oz = spawn.posZ + 12;
        arenaOx = ox;
        arenaOy = oy;
        arenaOz = oz;
        phase2OutputsVerified = false;

        savedBlocks.clear();
        for (int y = oy - 1; y <= oy + 6; y++) {
            for (int x = ox - 4; x <= ox + 28; x++) {
                for (int z = oz - 12; z <= oz + 12; z++) {
                    saveAndSet(x, y, z, y == oy - 1 ? Blocks.grass : Blocks.air, 0);
                }
            }
        }

        // 1. 纯净灵气节点（6 基础要素各 30）
        nodePos = new BlockPos(ox, oy + 2, oz);
        saveAndSet(nodePos.x(), nodePos.y(), nodePos.z(), ConfigBlocks.blockAiry, 0);
        TileEntity nte = world.getTileEntity(nodePos.x(), nodePos.y(), nodePos.z());
        if (!(nte instanceof TileNode node)) {
            throw new AssertionError("missing TileNode at " + nodePos + ", got " + nte);
        }
        AspectList nodeAspects = new AspectList();
        for (Aspect primal : Aspect.getPrimalAspects()) {
            nodeAspects.add(primal, 30);
        }
        node.setNodeType(NodeType.PURE);
        node.setAspects(nodeAspects);
        for (Aspect primal : Aspect.getPrimalAspects()) {
            node.setNodeVisBase(primal, (short) 30);
        }
        node.markDirty();
        world.markBlockForUpdate(nodePos.x(), nodePos.y(), nodePos.z());

        // 2. 奥术工作台
        workbenchPos = new BlockPos(ox + 3, oy, oz);
        saveAndSet(workbenchPos.x(), workbenchPos.y(), workbenchPos.z(), ConfigBlocks.blockTable, 15);
        if (!(world.getTileEntity(workbenchPos.x(), workbenchPos.y(), workbenchPos.z()) instanceof TileArcaneWorkbench)) {
            throw new AssertionError("missing TileArcaneWorkbench at " + workbenchPos);
        }

        // 3. 地狱岩 + 火焰 上的空坩埚
        cruciblePos = new BlockPos(ox + 6, oy + 1, oz);
        saveAndSet(cruciblePos.x(), cruciblePos.y() - 2, cruciblePos.z(), Blocks.netherrack, 0);
        saveAndSet(cruciblePos.x(), cruciblePos.y() - 1, cruciblePos.z(), Blocks.fire, 0);
        saveAndSet(cruciblePos.x(), cruciblePos.y(), cruciblePos.z(), ConfigBlocks.blockMetalDevice, 0);
        if (!(world.getTileEntity(cruciblePos.x(), cruciblePos.y(), cruciblePos.z()) instanceof TileCrucible)) {
            throw new AssertionError("missing TileCrucible at " + cruciblePos);
        }

        // 查找 Nitor 配方（GTNH 2.9 真实注册配方）
        List<CrucibleRecipe> nitors = ThaumcraftLookups.findCrucibleRecipes("Thaumcraft:ItemResource@1");
        if (nitors.isEmpty()) {
            nitors = ThaumcraftLookups.findCrucibleRecipes("nitor");
        }
        if (nitors.isEmpty()) {
            throw new AssertionError("NITOR crucible recipe not found in ThaumcraftApi");
        }
        nitorRecipe = nitors.get(0);

        companionUuid = UUID.randomUUID();
        body = CompanionFactory.spawn(
            server,
            companionUuid,
            "thaumcraft_check",
            ownerUuid,
            world,
            ox + 1.5,
            (double) oy,
            oz - 2.5);
        body.setGameType(WorldSettings.GameType.SURVIVAL);
        PermissionStore perms = PermissionStore.of(server, ownerUuid);
        for (Verb v : Verb.values()) {
            perms.edit(companionUuid, new Edit.SetTier(v, Tier.ALLOW));
        }
        for (int i = 0; i < body.inventory.mainInventory.length; i++) {
            body.inventory.mainInventory[i] = null;
        }
        body.inventory.armorInventory[3] = null;

        // TC4 新玩家出生默认已知 6 大基础要素（不包含复合要素如 praecantatio/auram）
        Thaumcraft.proxy.getPlayerKnowledge().addDiscoveredPrimalAspects(body.getCommandSenderName());

        // 低 Vis 铁木法杖（每系 2 Vis，需向节点充魔）
        testWand = new ItemStack(ConfigItems.itemWandCasting, 1, 0);
        ItemWandCasting wc = (ItemWandCasting) testWand.getItem();
        wc.setRod(testWand, ConfigItems.WAND_ROD_WOOD);
        wc.setCap(testWand, ConfigItems.WAND_CAP_IRON);
        AspectList lowVis = new AspectList();
        for (Aspect primal : Aspect.getPrimalAspects()) {
            lowVis.add(primal, 200);
        }
        wc.storeAllVis(testWand, lowVis);

        body.inventory.mainInventory[0] = new ItemStack(Items.stick, 2); // 初始拿木棍，无视野
        body.inventory.mainInventory[1] = new ItemStack(ConfigItems.itemThaumometer, 1);
        body.inventory.mainInventory[2] = testWand;
        body.inventory.mainInventory[3] = new ItemStack(Items.coal, 2);
        body.inventory.mainInventory[4] = new ItemStack(Items.water_bucket, 1);
        body.inventory.currentItem = 0;

        // 选取一个可测的基础无研究奥术配方（例如火把或木杖等）和一个带锁定研究的奥术配方
        prepareArcaneRecipeFixtures();
        body.inventoryContainer.detectAndSendChanges();
        NumenMod.LOG.info(
            "[NUMEN-CLIENT-POC] Thaumcraft arena ready (node={}, wb={}, crucible={}, nitorKey={}, nitorAspects={}, lockedArcane={}, openArcane={}, openArcaneResearch={}, openArcaneVis={})",
            nodePos, workbenchPos, cruciblePos, nitorRecipe.key,
            ThaumcraftLookups.aspectMapFromList(nitorRecipe.aspects),
            arcaneLockedKey, arcaneOpenOutKey, arcaneOpenResearch, arcaneOpenCostSummary);
    }

    private static void prepareArcaneRecipeFixtures() {
        arcaneLockedKey = null;
        arcaneLockedGridLua = null;
        arcaneOpenOutKey = null;
        arcaneOpenBaseId = null;
        arcaneOpenResearch = null;
        arcaneOpenGridLua = null;
        arcaneOpenCostSummary = "";
        arcaneOpenOutBaseCount = 0;
        arcaneOpenBaseIdCount = 0;

        String nitorKey = nitorRecipe.key == null ? "" : nitorRecipe.key;
        Set<String> nitorPrereqs = new HashSet<>();
        if (!nitorKey.isEmpty()) {
            nitorPrereqs.add(nitorKey);
            ResearchItem nitorRi = ResearchCategories.getResearch(nitorKey);
            if (nitorRi != null) {
                if (nitorRi.parents != null) {
                    for (String p : nitorRi.parents) {
                        if (p != null && !p.isBlank()) {
                            nitorPrereqs.add(p);
                        }
                    }
                }
                if (nitorRi.parentsHidden != null) {
                    for (String p : nitorRi.parentsHidden) {
                        if (p != null && !p.isBlank()) {
                            nitorPrereqs.add(p);
                        }
                    }
                }
            }
        }

        // 1. 先选锁定研究用的真实低耗能奥术配方（跳过 nitor 及其前置研究，优先 Thaumcraft 原生输出）
        record Candidate(String outKey, String research, AspectList vis, List<Map.Entry<Integer, ItemStack>> slots) {}
        Candidate lockedTc = null;
        Candidate lockedAny = null;
        for (Object raw : ThaumcraftApi.getCraftingRecipes()) {
            String res = null;
            ItemStack out = null;
            AspectList vis = null;
            List<Map.Entry<Integer, ItemStack>> resolved = null;
            if (raw instanceof ShapedArcaneRecipe ar && ar.getResearch() != null && !ar.getResearch().isBlank()
                && !nitorPrereqs.contains(ar.getResearch()) && hasAcceptableVisCost(ar.getAspects(), 18)) {
                resolved = resolveShapedSlots(ar);
                res = ar.getResearch();
                out = ar.getRecipeOutput();
                vis = ar.getAspects();
            } else if (raw instanceof ShapelessArcaneRecipe sl && sl.getResearch() != null && !sl.getResearch().isBlank()
                && !nitorPrereqs.contains(sl.getResearch()) && hasAcceptableVisCost(sl.getAspects(), 18)) {
                resolved = resolveShapelessSlots(sl);
                res = sl.getResearch();
                out = sl.getRecipeOutput();
                vis = sl.getAspects();
            }
            if (resolved == null || resolved.isEmpty() || out == null || vis == null) {
                continue;
            }
            String outKey = ThaumcraftLookups.itemKey(out);
            Candidate c = new Candidate(outKey, res, vis, resolved);
            if (lockedTc == null && outKey.startsWith("Thaumcraft:")) {
                lockedTc = c;
                break;
            }
            if (lockedAny == null) {
                lockedAny = c;
            }
        }
        Candidate lockedPicked = lockedTc != null ? lockedTc : lockedAny;
        if (lockedPicked != null) {
            arcaneLockedKey = lockedPicked.research();
            arcaneLockedGridLua = buildGridLuaAndGiveItems(lockedPicked.slots());
            List<String> done = Thaumcraft.proxy.getPlayerKnowledge().researchCompleted.get(body.getCommandSenderName());
            if (done != null) {
                done.remove(arcaneLockedKey);
            }
        }

        // 2. 选真正消耗 Vis 的奥术配方：优先无研究，其次优先 Thaumcraft 原生研究（且不同于 arcaneLockedKey / nitorKey），最后任意模组
        Candidate openNoRes = null;
        Candidate openTc = null;
        Candidate openAny = null;
        for (Object raw : ThaumcraftApi.getCraftingRecipes()) {
            String res = null;
            ItemStack out = null;
            AspectList vis = null;
            List<Map.Entry<Integer, ItemStack>> resolved = null;
            if (raw instanceof ShapedArcaneRecipe ar && hasAcceptableVisCost(ar.getAspects(), 18)) {
                res = ar.getResearch() == null ? "" : ar.getResearch().trim();
                if (!res.isEmpty() && (res.equals(arcaneLockedKey) || res.equals(nitorKey))) {
                    continue;
                }
                resolved = resolveShapedSlots(ar);
                out = ar.getRecipeOutput();
                vis = ar.getAspects();
            } else if (raw instanceof ShapelessArcaneRecipe sl && hasAcceptableVisCost(sl.getAspects(), 18)) {
                res = sl.getResearch() == null ? "" : sl.getResearch().trim();
                if (!res.isEmpty() && (res.equals(arcaneLockedKey) || res.equals(nitorKey))) {
                    continue;
                }
                resolved = resolveShapelessSlots(sl);
                out = sl.getRecipeOutput();
                vis = sl.getAspects();
            }
            if (resolved == null || resolved.isEmpty() || out == null || vis == null) {
                continue;
            }
            String outKey = ThaumcraftLookups.itemKey(out);
            Candidate c = new Candidate(outKey, res, vis, resolved);
            if (res.isEmpty()) {
                openNoRes = c;
                break;
            }
            if (openTc == null && outKey.startsWith("Thaumcraft:")) {
                openTc = c;
            }
            if (openAny == null) {
                openAny = c;
            }
        }
        Candidate picked = openNoRes != null ? openNoRes : (openTc != null ? openTc : openAny);
        if (picked == null) {
            throw new AssertionError("No usable real IArcaneRecipe (<=18 Vis/aspect) found in ThaumcraftApi");
        }
        arcaneOpenOutKey = picked.outKey();
        arcaneOpenBaseId = stripMeta(arcaneOpenOutKey);
        arcaneOpenResearch = picked.research();
        arcaneOpenCostSummary = ThaumcraftLookups.aspectMapFromList(picked.vis()).toString();
        arcaneOpenGridLua = buildGridLuaAndGiveItems(picked.slots());
        arcaneOpenOutBaseCount = countByItemKey(body.inventory.mainInventory, arcaneOpenOutKey);
        arcaneOpenBaseIdCount = countByBaseId(body.inventory.mainInventory, arcaneOpenBaseId);
    }

    private static boolean hasAcceptableVisCost(AspectList aspects, int maxPerAspect) {
        if (aspects == null || aspects.visSize() <= 0) {
            return false;
        }
        for (Aspect a : aspects.getAspects()) {
            if (a != null && aspects.getAmount(a) > maxPerAspect) {
                return false;
            }
        }
        return true;
    }

    private static List<Map.Entry<Integer, ItemStack>> resolveShapedSlots(ShapedArcaneRecipe recipe) {
        if (recipe.input == null || recipe.width <= 0 || recipe.height <= 0
            || recipe.width > 3 || recipe.height > 3 || recipe.getRecipeOutput() == null) {
            return null;
        }
        List<Map.Entry<Integer, ItemStack>> out = new ArrayList<>();
        for (int row = 0; row < recipe.height; row++) {
            for (int col = 0; col < recipe.width; col++) {
                int idx = row * recipe.width + col;
                if (idx >= recipe.input.length || recipe.input[idx] == null) {
                    continue;
                }
                ItemStack sample = resolveCatalystSample(recipe.input[idx]);
                if (sample == null || sample.getItem() == null) {
                    return null;
                }
                sample.stackSize = 1;
                out.add(Map.entry(row * 3 + col, sample));
            }
        }
        return out;
    }

    private static List<Map.Entry<Integer, ItemStack>> resolveShapelessSlots(ShapelessArcaneRecipe recipe) {
        if (recipe.getInput() == null || recipe.getInput().isEmpty()
            || recipe.getInput().size() > 9 || recipe.getRecipeOutput() == null) {
            return null;
        }
        List<Map.Entry<Integer, ItemStack>> out = new ArrayList<>();
        for (int i = 0; i < recipe.getInput().size(); i++) {
            Object spec = recipe.getInput().get(i);
            ItemStack sample = resolveCatalystSample(spec);
            if (sample == null || sample.getItem() == null) {
                return null;
            }
            sample.stackSize = 1;
            out.add(Map.entry(i, sample));
        }
        return out;
    }

    private static String buildGridLuaAndGiveItems(List<Map.Entry<Integer, ItemStack>> slots) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < slots.size(); i++) {
            int slot = slots.get(i).getKey();
            ItemStack it = slots.get(i).getValue().copy();
            it.stackSize = 1;
            String key = ThaumcraftLookups.itemKey(it);
            if (!body.inventory.addItemStackToInventory(it)) {
                throw new AssertionError("failed to add arcane recipe item: " + key);
            }
            if (i > 0) {
                sb.append(",");
            }
            sb.append("[\"").append(slot).append("\"]=\"").append(key).append("\"");
        }
        sb.append("}");
        return sb.toString();
    }

    private static int countByItemKey(ItemStack[] inv, String targetKey) {
        int total = 0;
        for (ItemStack st : inv) {
            if (st != null && targetKey.equals(ThaumcraftLookups.itemKey(st))) {
                total += st.stackSize;
            }
        }
        return total;
    }

    private static String stripMeta(String key) {
        if (key == null) {
            return "";
        }
        int at = key.indexOf('@');
        return at >= 0 ? key.substring(0, at) : key;
    }

    private static int countByBaseId(ItemStack[] inv, String baseId) {
        int total = 0;
        for (ItemStack st : inv) {
            if (st != null && baseId.equals(stripMeta(ThaumcraftLookups.itemKey(st)))) {
                total += st.stackSize;
            }
        }
        return total;
    }

    private static void saveAndSet(int x, int y, int z, Block block, int meta) {
        savedBlocks.add(new SavedBlock(x, y, z, world.getBlock(x, y, z), world.getBlockMetadata(x, y, z)));
        world.setBlock(x, y, z, block, meta, 3);
    }

    private static String posLua(BlockPos p) {
        return "{x=" + p.x() + ",y=" + p.y() + ",z=" + p.z() + "}";
    }

    private static void launchLua(String tag, String script) {
        UUID owner = body.getOwnerUuid() != null ? body.getOwnerUuid() : body.getUniqueID();
        receipt.set(null);
        ServerPrograms.run(
            body,
            body.getUniqueID(),
            owner,
            new ServerPrograms.Request(Program.newId(), script, tag, Modules.of(body.getUniqueID()), true),
            NOOP_TRANSPORT,
            CallObserver.NONE,
            () -> {},
            outcome -> receipt.set(outcome.receipt()));
    }

    private static void launchPhase1() {
        String script = """
            local node = %s
            local cru = %s

            -- 1. 无护目镜、空手/拿木棍时必须隐藏灵气节点与未扫描物品要素
            local blind = thaumcraft.scan_nodes({radius = 16})
            assert(not blind.can_see_nodes and #blind.nodes == 0, "expected nodes hidden without revealer/thaumometer")
            local coalAsp = thaumcraft.aspects("minecraft:coal")
            assert(not coalAsp.scanned and coalAsp.details_hidden and coalAsp.aspects == nil, "expected unscanned coal aspects hidden")
            local cruBlind = thaumcraft.crucible(cru)
            assert(cruBlind.details_hidden and cruBlind.aspects == nil, "expected crucible aspects hidden without goggles")

            -- 2. 未发现 praecantatio 时直接扫节点应被 validScan 拒绝；持透镜扫煤炭应合法成功
            local okEarlyNode, errEarlyNode = pcall(function()
              thaumcraft.scan({pos = node})
            end)
            assert(not okEarlyNode and tostring(errEarlyNode):find("undiscovered compound"), "expected early node scan rejected: " .. tostring(errEarlyNode))
            local sc = thaumcraft.scan({item = "minecraft:coal"})
            assert(sc.accepted and sc.status == "scanned", "coal scan failed: " .. tostring(sc.status))
            local coalAfter = thaumcraft.aspects("minecraft:coal")
            assert(coalAfter.scanned and coalAfter.aspects ~= nil, "expected coal aspects visible after scanning")
            local know = thaumcraft.knowledge({limit = 20})
            assert(know.scanned_objects >= 1, "expected scanned_objects >= 1")
            return "phase1_ok"
            """.formatted(posLua(nodePos), posLua(cruciblePos));
        launchLua("thaumcraft-selfcheck-1", script);
    }

    private static void preparePhase3() {
        // 先校验 Phase 1/2 产物与节点 min_keep=5，避免后续清理背包耗材误删证据
        if (world.getTileEntity(nodePos.x(), nodePos.y(), nodePos.z()) instanceof TileNode node) {
            for (Map.Entry<String, Integer> e : ThaumcraftLookups.aspectMapFromList(node.getAspects()).entrySet()) {
                if (e.getValue() < 5) {
                    throw new AssertionError("node aspect " + e.getKey() + " violated min_keep=5: " + e.getValue());
                }
            }
        }
        int arcaneNow = countByItemKey(body.inventory.mainInventory, arcaneOpenOutKey);
        if (arcaneNow <= arcaneOpenOutBaseCount) {
            throw new AssertionError("expected exact arcane output " + arcaneOpenOutKey
                + " > " + arcaneOpenOutBaseCount + ", got " + arcaneNow);
        }
        int nitorNow = countByItemKey(body.inventory.mainInventory, "Thaumcraft:ItemResource@1");
        if (nitorNow < 1) {
            throw new AssertionError("expected exact Nitor (Thaumcraft:ItemResource@1) >= 1, got " + nitorNow);
        }
        phase2OutputsVerified = true;

        // 保留法杖与护目镜，其余背包格清空以便 Phase 3 完整放入夹具物品
        for (int i = 0; i < body.inventory.mainInventory.length; i++) {
            ItemStack st = body.inventory.mainInventory[i];
            if (st != null && st.getItem() instanceof ItemWandCasting) {
                continue;
            }
            body.inventory.mainInventory[i] = null;
        }
        if (body.inventory.armorInventory[3] == null) {
            body.inventory.armorInventory[3] = new ItemStack(ConfigItems.itemGoggles, 1);
        }

        String pName = body.getCommandSenderName();
        PlayerKnowledge pk = Thaumcraft.proxy.getPlayerKnowledge();
        // 确认法杖在背包中
        if (ThaumcraftLookups.findWandSlot(body.inventory, Optional.empty()) < 0) {
            body.inventory.mainInventory[0] = testWand;
        }

        // ---- 区域 A：研究台 ----
        rtPos = new BlockPos(arenaOx + 10, arenaOy, arenaOz);
        world.setBlock(rtPos.x(), rtPos.y(), rtPos.z(), ConfigBlocks.blockTable, 2, 3);
        if (!(world.getTileEntity(rtPos.x(), rtPos.y(), rtPos.z()) instanceof TileResearchTable)) {
            throw new AssertionError("missing TileResearchTable at " + rtPos);
        }

        // 先挑 1 个真实注魔配方（避免研究台目标研究与其冲突）
        InfusionRecipe pickedInfusion = pickSimpleInfusionRecipe(pName);
        if (pickedInfusion == null) {
            throw new AssertionError("no usable low-cost InfusionRecipe found in ThaumcraftApi");
        }
        String infResearch = pickedInfusion.getResearch() == null ? "" : pickedInfusion.getResearch();
        if (!infResearch.isBlank()) {
            ResearchManager.completeResearchUnsaved(pName, infResearch);
            ResearchItem iri = ResearchCategories.getResearch(infResearch);
            if (iri != null) {
                if (iri.parents != null) {
                    for (String pr : iri.parents) {
                        ResearchManager.completeResearchUnsaved(pName, pr);
                    }
                }
                if (iri.parentsHidden != null) {
                    for (String pr : iri.parentsHidden) {
                        ResearchManager.completeResearchUnsaved(pName, pr);
                    }
                }
            }
        }

        // 发现 6 大基础要素并各补充充足点数
        for (Aspect primal : Aspect.getPrimalAspects()) {
            pk.addDiscoveredAspect(pName, primal);
            pk.addAspectPool(pName, primal, (short) 25);
        }
        combineAspect1 = "ignis";
        combineAspect2 = "aer";

        // 挑选研究台目标研究：前置已满足、自身未解锁、非 auto/virtual/stub/lost、有 primary tag、有 tags（优先非 secondary 主研究）
        String nitorKey = (nitorRecipe.key == null) ? "" : nitorRecipe.key;
        rtTargetKey = null;
        ResearchItem rtTargetItem = null;
        ResearchItem rtFallbackSecondary = null;
        for (ResearchCategoryList cat : ResearchCategories.researchCategories.values()) {
            if (cat == null || cat.research == null) {
                continue;
            }
            for (ResearchItem ri : cat.research.values()) {
                if (ri == null || ri.key == null || ri.key.isBlank()) {
                    continue;
                }
                if (ri.key.equals(nitorKey) || ri.key.equals(arcaneLockedKey)
                    || ri.key.equals(arcaneOpenResearch) || ri.key.equals(infResearch)) {
                    continue;
                }
                if (ri.isAutoUnlock() || ri.isVirtual() || ri.isStub() || ri.isLost()) {
                    continue;
                }
                if (ri.getResearchPrimaryTag() == null) {
                    continue;
                }
                if (ri.tags == null || ri.tags.size() <= 0 || ri.tags.size() > 6) {
                    continue;
                }
                if (ResearchManager.isResearchComplete(pName, ri.key)) {
                    continue;
                }
                if (!ResearchManager.doesPlayerHaveRequisites(pName, ri.key)) {
                    continue;
                }
                if (!ri.isSecondary()) {
                    rtTargetKey = ri.key;
                    rtTargetItem = ri;
                    break;
                }
                if (rtFallbackSecondary == null) {
                    rtFallbackSecondary = ri;
                }
            }
            if (rtTargetItem != null) {
                break;
            }
        }
        if (rtTargetItem == null && rtFallbackSecondary != null) {
            rtTargetItem = rtFallbackSecondary;
            rtTargetKey = rtFallbackSecondary.key;
        }
        if (rtTargetItem == null) {
            throw new AssertionError("no solvable incomplete ResearchItem with satisfied requisites found");
        }
        // 为目标研究的 tags 及其递归父要素补充发现状态与研究点数（绝不提前解锁 rtTargetKey）
        for (Aspect a : rtTargetItem.tags.getAspects()) {
            if (a != null) {
                grantAspectHierarchy(pName, pk, a, 20);
            }
        }
        // 同时给一些常用一阶复合要素，确保求解器桥接路径顺畅
        for (String tag : List.of("lux", "potentia", "motus", "tempestas", "vacuos", "praecantatio", "auram", "victus")) {
            Aspect a = Aspect.getAspect(tag);
            if (a != null) {
                grantAspectHierarchy(pName, pk, a, 12);
            }
        }

        // ---- 区域 B：源质蒸馏与管网 ----
        furnacePos = new BlockPos(arenaOx + 12, arenaOy, arenaOz + 5);
        alembicPos = new BlockPos(arenaOx + 12, arenaOy + 1, arenaOz + 5);
        valvePos = new BlockPos(arenaOx + 13, arenaOy + 1, arenaOz + 5);
        filterPos = new BlockPos(arenaOx + 14, arenaOy + 1, arenaOz + 5);
        jarAPos = new BlockPos(arenaOx + 15, arenaOy, arenaOz + 5);
        jarBPos = new BlockPos(arenaOx + 16, arenaOy, arenaOz + 5);

        world.setBlock(furnacePos.x(), furnacePos.y(), furnacePos.z(), ConfigBlocks.blockStoneDevice, 0, 3);
        world.setBlock(alembicPos.x(), alembicPos.y(), alembicPos.z(), ConfigBlocks.blockMetalDevice, 1, 3);
        world.setBlock(valvePos.x(), valvePos.y(), valvePos.z(), ConfigBlocks.blockTube, 1, 3);
        world.setBlock(filterPos.x(), filterPos.y(), filterPos.z(), ConfigBlocks.blockTube, 3, 3);
        world.setBlock(jarAPos.x(), jarAPos.y(), jarAPos.z(), ConfigBlocks.blockJar, 0, 3);
        world.setBlock(jarBPos.x(), jarBPos.y(), jarBPos.z(), ConfigBlocks.blockJar, 0, 3);

        if (!(world.getTileEntity(furnacePos.x(), furnacePos.y(), furnacePos.z()) instanceof TileAlchemyFurnace)) {
            throw new AssertionError("missing TileAlchemyFurnace at " + furnacePos);
        }
        if (!(world.getTileEntity(alembicPos.x(), alembicPos.y(), alembicPos.z()) instanceof TileAlembic)) {
            throw new AssertionError("missing TileAlembic at " + alembicPos);
        }
        if (!(world.getTileEntity(valvePos.x(), valvePos.y(), valvePos.z()) instanceof TileTubeValve)) {
            throw new AssertionError("missing TileTubeValve at " + valvePos);
        }
        if (!(world.getTileEntity(filterPos.x(), filterPos.y(), filterPos.z()) instanceof TileTubeFilter)) {
            throw new AssertionError("missing TileTubeFilter at " + filterPos);
        }
        TileEntity jarATe = world.getTileEntity(jarAPos.x(), jarAPos.y(), jarAPos.z());
        if (!(jarATe instanceof TileJarFillable jarA)) {
            throw new AssertionError("missing TileJarFillable jarA at " + jarAPos);
        }
        jarA.addToContainer(Aspect.FIRE, 16);
        jarA.markDirty();
        world.markBlockForUpdate(jarAPos.x(), jarAPos.y(), jarAPos.z());
        if (!(world.getTileEntity(jarBPos.x(), jarBPos.y(), jarBPos.z()) instanceof TileJarFillable)) {
            throw new AssertionError("missing TileJarFillable jarB at " + jarBPos);
        }

        // ---- 区域 C：注魔祭坛 ----
        int mx = arenaOx + 21;
        int my = arenaOy + 2;
        int mz = arenaOz;
        matrixPos = new BlockPos(mx, my, mz);
        centerPedPos = new BlockPos(mx, arenaOy, mz);
        world.setBlock(mx, arenaOy, mz, ConfigBlocks.blockStoneDevice, 1, 3);
        world.setBlock(mx + 1, arenaOy, mz + 1, ConfigBlocks.blockStoneDevice, 3, 3);
        world.setBlock(mx + 1, arenaOy, mz - 1, ConfigBlocks.blockStoneDevice, 3, 3);
        world.setBlock(mx - 1, arenaOy, mz + 1, ConfigBlocks.blockStoneDevice, 3, 3);
        world.setBlock(mx - 1, arenaOy, mz - 1, ConfigBlocks.blockStoneDevice, 3, 3);
        world.setBlock(mx, my, mz, ConfigBlocks.blockStoneDevice, 2, 3);

        if (!(world.getTileEntity(mx, my, mz) instanceof TileInfusionMatrix matrix) || !matrix.validLocation()) {
            throw new AssertionError("TileInfusionMatrix invalid at " + matrixPos);
        }
        if (!(world.getTileEntity(mx, arenaOy, mz) instanceof TilePedestal)) {
            throw new AssertionError("missing center TilePedestal at " + centerPedPos);
        }

        // 12 对对称头颅（stabilizerPairs = 12, stabilizerDelta = -24 => symmetry = -2）
        int[][] stabOffsets = {
            {4, 2}, {4, 3}, {4, 4},
            {5, 2}, {5, 3}, {5, 4},
            {4, -2}, {4, -3}, {4, -4},
            {5, -2}, {5, -3}, {5, -4}
        };
        for (int[] d : stabOffsets) {
            world.setBlock(mx + d[0], arenaOy, mz + d[1], Blocks.skull, 1, 3);
            world.setBlock(mx - d[0], arenaOy, mz - d[1], Blocks.skull, 1, 3);
        }

        // 对称外围基座
        outerPedPositions.clear();
        infusionCompKeys.clear();
        ItemStack[] comps = pickedInfusion.getComponents();
        int[][] pedOffsets = {
            {2, 0}, {-2, 0},
            {0, 2}, {0, -2},
            {3, 0}, {-3, 0},
            {0, 3}, {0, -3}
        };
        int pairCount = (comps.length + 1) / 2;
        for (int p = 0; p < pairCount; p++) {
            int[] a = pedOffsets[p * 2];
            int[] b = pedOffsets[p * 2 + 1];
            world.setBlock(mx + a[0], arenaOy, mz + a[1], ConfigBlocks.blockStoneDevice, 1, 3);
            world.setBlock(mx + b[0], arenaOy, mz + b[1], ConfigBlocks.blockStoneDevice, 1, 3);
            outerPedPositions.add(new BlockPos(mx + a[0], arenaOy, mz + a[1]));
            outerPedPositions.add(new BlockPos(mx + b[0], arenaOy, mz + b[1]));
        }

        // 临时放置 2 个单边不对称空基座（+4 惩罚 + (-2) 稳定物 = +2 > 0，保证 max_instability=0 必被拦截）
        asymPedPositions.clear();
        BlockPos asym1 = new BlockPos(mx + 4, arenaOy, mz);
        BlockPos asym2 = new BlockPos(mx + 5, arenaOy, mz);
        world.setBlock(asym1.x(), asym1.y(), asym1.z(), ConfigBlocks.blockStoneDevice, 1, 3);
        world.setBlock(asym2.x(), asym2.y(), asym2.z(), ConfigBlocks.blockStoneDevice, 1, 3);
        asymPedPositions.add(asym1);
        asymPedPositions.add(asym2);

        // 源质罐阵列（距矩阵 5..8 格内，确保在 12 格抽取半径内）
        infusionJarPositions.clear();
        infusionEssentiaBefore = 0;
        Map<String, Integer> reqEss = ThaumcraftLookups.aspectMapFromList(pickedInfusion.getAspects());
        int jarIdx = 0;
        for (Map.Entry<String, Integer> e : reqEss.entrySet()) {
            Aspect a = Aspect.getAspect(e.getKey());
            if (a == null || e.getValue() <= 0) {
                continue;
            }
            int jx = mx - 4 + jarIdx;
            int jz = mz + 6;
            world.setBlock(jx, arenaOy, jz, ConfigBlocks.blockJar, 0, 3);
            TileEntity jte = world.getTileEntity(jx, arenaOy, jz);
            if (!(jte instanceof TileJarFillable jar)) {
                throw new AssertionError("missing infusion source jar at " + jx + "," + arenaOy + "," + jz);
            }
            int fillAmt = Math.min(jar.maxAmount, Math.max(e.getValue() + 8, 32));
            jar.addToContainer(a, fillAmt);
            jar.markDirty();
            world.markBlockForUpdate(jx, arenaOy, jz);
            infusionJarPositions.add(new BlockPos(jx, arenaOy, jz));
            infusionEssentiaBefore += fillAmt;
            jarIdx++;
        }

        // 补给背包物品（全部先取 itemKey 再 addItemStackToInventory 并断言成功）
        mustGiveItem(new ItemStack(ConfigItems.itemInkwell, 1, 0), "inkwell");
        mustGiveItem(new ItemStack(Items.paper, 6), "paper");
        mustGiveItem(new ItemStack(Items.dye, 6, 0), "ink_sac");
        mustGiveItem(new ItemStack(Items.coal, 2), "coal");
        mustGiveItem(new ItemStack(ConfigItems.itemEssence, 2, 0), "empty_phial");
        mustGiveItem(new ItemStack(ConfigItems.itemResource, 2, 13), "blank_label");

        ItemStack centerItem = pickedInfusion.getRecipeInput().copy();
        if (centerItem.getItemDamage() == net.minecraftforge.oredict.OreDictionary.WILDCARD_VALUE) {
            centerItem.setItemDamage(0);
        }
        centerItem.stackSize = 1;
        infusionCenterKey = mustGiveItem(centerItem, "infusion_center");
        for (ItemStack c : comps) {
            ItemStack copy = c.copy();
            if (copy.getItemDamage() == net.minecraftforge.oredict.OreDictionary.WILDCARD_VALUE) {
                copy.setItemDamage(0);
            }
            copy.stackSize = 1;
            infusionCompKeys.add(mustGiveItem(copy, "infusion_comp"));
        }
        ItemStack outStack = (ItemStack) pickedInfusion.getRecipeOutput();
        infusionOutKey = ThaumcraftLookups.itemKey(outStack);
        infusionOutBaseCount = countByItemKey(body.inventory.mainInventory, infusionOutKey);
        infusionBaseInst = pickedInfusion.getInstability();

        body.inventoryContainer.detectAndSendChanges();
        body.inventory.markDirty();
        NumenMod.LOG.info(
            "[NUMEN-CLIENT-POC] Thaumcraft phase3 fixtures (rtPos={}, rtTarget={}, infResearch={}, infOut={}, infBaseInst={}, infEss={})",
            rtPos, rtTargetKey, infResearch, infusionOutKey, infusionBaseInst, reqEss);
    }

    private static InfusionRecipe pickSimpleInfusionRecipe(String pName) {
        InfusionRecipe tcEven = null;
        InfusionRecipe anyEven = null;
        String nitorKey = nitorRecipe.key == null ? "" : nitorRecipe.key;
        for (Object raw : ThaumcraftApi.getCraftingRecipes()) {
            if (!(raw instanceof InfusionRecipe ir)) {
                continue;
            }
            if (!(ir.getRecipeOutput() instanceof ItemStack out) || out.getItem() == null) {
                continue;
            }
            if (ir.getRecipeInput() == null || ir.getRecipeInput().getItem() == null) {
                continue;
            }
            ItemStack[] comps = ir.getComponents();
            if (comps == null || comps.length < 2 || comps.length > 6 || (comps.length % 2) != 0) {
                continue;
            }
            AspectList asp = ir.getAspects();
            if (asp == null || asp.visSize() <= 0 || asp.visSize() > 32) {
                continue;
            }
            if (ir.getInstability() > 4) {
                continue;
            }
            String res = ir.getResearch() == null ? "" : ir.getResearch();
            if (res.equals(nitorKey) || res.equals(arcaneLockedKey) || res.equals(arcaneOpenResearch)) {
                continue;
            }
            // 自校验归一化后的输入物品是否仍能被 TC4 matches 接受
            ItemStack normCenter = ir.getRecipeInput().copy();
            if (normCenter.getItemDamage() == net.minecraftforge.oredict.OreDictionary.WILDCARD_VALUE) {
                normCenter.setItemDamage(0);
            }
            normCenter.stackSize = 1;
            if (!InfusionRecipe.areItemStacksEqual(ir.getRecipeInput(), normCenter, true)) {
                continue;
            }
            boolean allOk = true;
            for (ItemStack c : comps) {
                if (c == null || c.getItem() == null) {
                    allOk = false;
                    break;
                }
                ItemStack nc = c.copy();
                if (nc.getItemDamage() == net.minecraftforge.oredict.OreDictionary.WILDCARD_VALUE) {
                    nc.setItemDamage(0);
                }
                nc.stackSize = 1;
                if (!InfusionRecipe.areItemStacksEqual(c, nc, true)) {
                    allOk = false;
                    break;
                }
            }
            if (!allOk) {
                continue;
            }
            String outKey = ThaumcraftLookups.itemKey(out);
            if (outKey.startsWith("Thaumcraft:")) {
                tcEven = ir;
                break;
            }
            if (anyEven == null) {
                anyEven = ir;
            }
        }
        return tcEven != null ? tcEven : anyEven;
    }

    private static void grantAspectHierarchy(String pName, PlayerKnowledge pk, Aspect a, int points) {
        if (a == null) {
            return;
        }
        if (!a.isPrimal() && a.getComponents() != null) {
            for (Aspect p : a.getComponents()) {
                if (p != null) {
                    grantAspectHierarchy(pName, pk, p, Math.max(8, points / 2));
                }
            }
        }
        pk.addDiscoveredAspect(pName, a);
        int cur = pk.getAspectPoolFor(pName, a);
        if (cur < points) {
            pk.addAspectPool(pName, a, (short) (points - cur));
        }
    }

    private static String mustGiveItem(ItemStack stack, String label) {
        String key = ThaumcraftLookups.itemKey(stack);
        if (!body.inventory.addItemStackToInventory(stack)) {
            throw new AssertionError("failed to add phase3 fixture " + label + ": " + key);
        }
        return key;
    }

    private static void launchPhase3() {
        StringBuilder putPedLua = new StringBuilder();
        putPedLua.append("local cp = thaumcraft.pedestal(").append(posLua(centerPedPos))
            .append(", \"put\", {item = \"").append(infusionCenterKey).append("\"})\n");
        putPedLua.append("assert(cp.accepted, \"center pedestal put failed\")\n");
        for (int i = 0; i < infusionCompKeys.size(); i++) {
            BlockPos pPos = outerPedPositions.get(i);
            String k = infusionCompKeys.get(i);
            putPedLua.append("local pp").append(i).append(" = thaumcraft.pedestal(").append(posLua(pPos))
                .append(", \"put\", {item = \"").append(k).append("\"})\n");
            putPedLua.append("assert(pp").append(i).append(".accepted, \"pedestal put ").append(i).append(" failed\")\n");
        }

        String script = """
            local rt = %s
            local furnace = %s
            local valve = %s
            local filter = %s
            local jarA = %s
            local jarB = %s
            local matrix = %s

            -- 1. 研究台：要素合成 -> 创建未完成笔记 -> 检视 -> 自动求解 -> 复制 -> 右键学习解锁
            local ca = thaumcraft.combine_aspects(rt, "%s", "%s", {count = 1})
            assert(ca.accepted and ca.status == "combined", "combine_aspects failed: " .. tostring(ca.status))
            local cn = thaumcraft.create_research_note("%s")
            assert(cn.accepted and cn.status == "created", "create_research_note failed: " .. tostring(cn.status))
            local rs = thaumcraft.research_solve(rt, {auto_solve = true, take_note = true})
            assert(rs.accepted and rs.status == "completed", "research_solve failed: " .. tostring(rs.status))
            local rtAfter = thaumcraft.research_table(rt)
            assert(rtAfter ~= nil and rtAfter.has_scribe_tools, "expected research table snapshot after solve")
            local dup = thaumcraft.duplicate_research(rt, {take_note = true})
            assert(dup.accepted and dup.status == "duplicated", "duplicate_research failed: " .. tostring(dup.status))
            minecraft.hold("Thaumcraft:ItemResearchNotes@64")
            minecraft.use_item()
            local kRt = thaumcraft.knowledge({query = "%s", limit = 10})
            assert(#kRt.research >= 1, "expected research %s unlocked after learning solved note")

            -- 2. 源质蒸馏与管网：验证戴护目镜后完整可见 -> 投料炼金炉 -> 抽/灌药瓶 -> 标签/阀门/过滤管
            local netG = thaumcraft.essentia_network({pos = jarA, radius = 10, limit = 30})
            assert(netG.goggles_equipped and not netG.details_hidden and netG.totals_by_aspect ~= nil, "expected goggles essentia_network visible")
            local sm = thaumcraft.essentia_smelt(furnace, {item = "minecraft:coal", fuel = "minecraft:coal", count = 1, fuel_count = 1})
            assert(sm.accepted and sm.status == "loaded", "essentia_smelt failed: " .. tostring(sm.status))
            local fp1 = thaumcraft.essentia_transfer(jarA, "fill_phial", {aspect = "ignis", count = 1})
            assert(fp1.accepted and fp1.amount == 8, "fill_phial 1 failed: " .. tostring(fp1.amount))
            local ep1 = thaumcraft.essentia_transfer(jarB, "empty_phial", {aspect = "ignis", count = 1})
            assert(ep1.accepted and ep1.amount == 8, "empty_phial failed: " .. tostring(ep1.amount))
            local fp2 = thaumcraft.essentia_transfer(jarA, "fill_phial", {aspect = "ignis", count = 1})
            assert(fp2.accepted and fp2.amount == 8, "fill_phial 2 failed: " .. tostring(fp2.amount))
            local lblSet = thaumcraft.essentia_configure(jarB, "set_label", {aspect = "ignis"})
            assert(lblSet.accepted and lblSet.status == "label_set", "set_label failed")
            local lblClr = thaumcraft.essentia_configure(jarB, "clear_label")
            assert(lblClr.accepted and lblClr.status == "label_cleared", "clear_label failed")
            local vc = thaumcraft.essentia_configure(valve, "close_valve")
            assert(vc.accepted and vc.status == "valve_closed", "close_valve failed")
            local vo = thaumcraft.essentia_configure(valve, "open_valve")
            assert(vo.accepted and vo.status == "valve_open", "open_valve failed")
            local sf = thaumcraft.essentia_configure(filter, "set_filter", {aspect = "ignis"})
            assert(sf.accepted and sf.status == "filter_set", "set_filter failed")

            -- 3. 注魔祭坛：校验单边不对称基座检测与 max_instability=0 安全拦截
            local altAsym = thaumcraft.infusion_altar(matrix)
            assert(altAsym.valid_location, "expected valid infusion altar location")
            assert(#altAsym.asymmetric_positions >= 2, "expected asymmetric_positions >= 2, got " .. tostring(#altAsym.asymmetric_positions))
            %s
            local okAsym, errAsym = pcall(function()
              thaumcraft.infusion_start(matrix, {max_instability = 0, wait_done = false})
            end)
            assert(not okAsym and tostring(errAsym):find("instability"), "expected asymmetric infusion refused, got: " .. tostring(errAsym))
            return "phase3_ok"
            """.formatted(
                posLua(rtPos),
                posLua(furnacePos),
                posLua(valvePos),
                posLua(filterPos),
                posLua(jarAPos),
                posLua(jarBPos),
                posLua(matrixPos),
                combineAspect1,
                combineAspect2,
                rtTargetKey,
                rtTargetKey,
                rtTargetKey,
                putPedLua);
        launchLua("thaumcraft-selfcheck-3", script);
    }

    private static void preparePhase4() {
        // 先验证脱护目镜时 essentia_network 严格脱敏，并在本步骤移除 2 个单边不对称空基座
        for (BlockPos ap : asymPedPositions) {
            world.setBlock(ap.x(), ap.y(), ap.z(), Blocks.air, 0, 3);
        }
        // 脱下护目镜，让 phase4 开头验证一次脱敏后立刻由 Java 侧或 Lua 戴回？
        // 这里直接用 Java 侧脱下 -> 调用 snapshotEssentiaNetwork 断言脱敏 -> 立即戴回护目镜
        ItemStack savedGoggles = body.inventory.armorInventory[3];
        body.inventory.armorInventory[3] = null;
        ThaumcraftPhase2Lookups.EssentiaNetworkSnapshot blindNet = ThaumcraftPhase2Lookups.scanEssentiaNetwork(
            world, body, jarAPos, 10, 30);
        if (!blindNet.detailsHidden() || blindNet.totalsByAspect().isPresent()) {
            throw new AssertionError("expected essentia_network redacted without goggles");
        }
        for (ThaumcraftPhase2Lookups.EssentiaNodeInfo info : blindNet.devices()) {
            if (("jar".equals(info.kind()) || "alembic".equals(info.kind()) || "alchemy_furnace".equals(info.kind()))
                && (!info.detailsHidden() || info.aspects().isPresent())) {
                throw new AssertionError("expected essentia device " + info.kind() + " aspects hidden without goggles");
            }
        }
        body.inventory.armorInventory[3] = savedGoggles != null ? savedGoggles : new ItemStack(ConfigItems.itemGoggles, 1);
        body.inventoryContainer.detectAndSendChanges();
    }

    private static void launchPhase4() {
        int maxInstAllow = Math.max(5, infusionBaseInst + 2);
        String script = """
            local matrix = %s
            local centerPed = %s

            -- 确认移除不对称基座后对称稳定度正确（stabilizer_pairs == 12, symmetry == -2, 无不对称位置）
            local altOk = thaumcraft.infusion_altar(matrix)
            assert(altOk.valid_location, "expected valid infusion altar")
            assert(#altOk.asymmetric_positions == 0, "expected 0 asymmetric positions after cleanup, got " .. tostring(#altOk.asymmetric_positions))
            assert(altOk.stabilizer_pairs >= 12 and altOk.symmetry <= -2, "expected stabilized altar, pairs=" .. tostring(altOk.stabilizer_pairs) .. " sym=" .. tostring(altOk.symmetry))
            assert(altOk.matched_recipe ~= nil and altOk.matched_recipe.unlocked, "expected unlocked matched infusion recipe")

            -- 启动安全注魔并等待完成，最后从中心基座取回成品
            local inf = thaumcraft.infusion_start(matrix, {max_instability = %d, wait_done = true, timeout_seconds = 90})
            assert(inf.accepted and inf.status == "completed", "infusion_start failed: " .. tostring(inf.status))
            local taken = thaumcraft.pedestal(centerPed, "take")
            assert(taken.accepted and taken.status == "taken", "pedestal take failed: " .. tostring(taken.status))
            return "phase4_ok"
            """.formatted(posLua(matrixPos), posLua(centerPedPos), maxInstAllow);
        launchLua("thaumcraft-selfcheck-4", script);
    }

    private static void preparePhase2() {
        // 戴上揭示之护目镜，并赋予节点扫描所需的复合父要素前置（仍不提前扫描该节点）
        body.inventory.armorInventory[3] = new ItemStack(ConfigItems.itemGoggles, 1);
        thaumcraft.common.lib.research.PlayerKnowledge pk = Thaumcraft.proxy.getPlayerKnowledge();
        String pName = body.getCommandSenderName();
        pk.addDiscoveredAspect(pName, Aspect.getAspect("vacuos"));
        pk.addDiscoveredAspect(pName, Aspect.getAspect("potentia"));
        pk.addDiscoveredAspect(pName, Aspect.getAspect("praecantatio"));
        pk.addDiscoveredAspect(pName, Aspect.getAspect("lux"));
        pk.addDiscoveredAspect(pName, Aspect.getAspect("auram"));
        // PURE 节点在 ScanManager.generateNodeAspects 中额外包含 Aspect.HEAL (sano = victus + ordo)
        pk.addDiscoveredAspect(pName, Aspect.LIFE);

        if (arcaneOpenResearch != null && !arcaneOpenResearch.isBlank()) {
            ResearchManager.completeResearchUnsaved(pName, arcaneOpenResearch);
        }

        // 先验证 NITOR 未解锁时的拦截，再给已完成 NITOR 研究笔记让同伴学习
        String nitorKey = nitorRecipe.key;
        if (nitorKey != null && !nitorKey.isBlank()) {
            ResearchItem ri = ResearchCategories.getResearch(nitorKey);
            if (ri != null) {
                if (ri.parents != null) {
                    for (String p : ri.parents) {
                        ResearchManager.completeResearchUnsaved(body.getCommandSenderName(), p);
                    }
                }
                if (ri.parentsHidden != null) {
                    for (String p : ri.parentsHidden) {
                        ResearchManager.completeResearchUnsaved(body.getCommandSenderName(), p);
                    }
                }
            }
            // 移除 NITOR 本身以便测试拦截与右键笔记解锁
            List<String> done = Thaumcraft.proxy.getPlayerKnowledge().researchCompleted.get(body.getCommandSenderName());
            if (done != null) {
                done.remove(nitorKey);
            }
        }

        // 准备 NITOR 真实完成态发现笔记（直接放到主手方便右键学习）
        ItemStack note = new ItemStack(ConfigItems.itemResearchNotes, 1, 64);
        ResearchNoteData data = new ResearchNoteData();
        data.key = (nitorKey == null || nitorKey.isBlank()) ? "NITOR" : nitorKey;
        data.complete = true;
        ResearchManager.updateData(note, data);
        note.setItemDamage(64);
        if (!body.inventory.addItemStackToInventory(note)) {
            throw new AssertionError("failed to add NITOR research note");
        }

        // 准备 NITOR 配方真实触媒与源质物品，并用真实物品要素累计动态计算 maxFlux
        List<ItemStack> toAdd = new ArrayList<>();
        Map<String, Integer> addedAspects = new java.util.LinkedHashMap<>();
        StringBuilder itemsLua = new StringBuilder("{");
        int idx = 0;
        Map<String, Integer> needAspects = ThaumcraftLookups.aspectMapFromList(nitorRecipe.aspects);
        for (Map.Entry<String, Integer> e : needAspects.entrySet()) {
            Aspect a = Aspect.getAspect(e.getKey());
            if (a == null) continue;
            int need = e.getValue();
            int phials = (need + 7) / 8;
            for (int i = 0; i < phials; i++) {
                ItemStack phial = new ItemStack(ConfigItems.itemEssence, 1, 1);
                ((thaumcraft.common.items.ItemEssence) ConfigItems.itemEssence).setAspects(phial, new AspectList().add(a, 8));
                AspectList objTags = ThaumcraftLookups.readItemAspects(phial);
                for (Aspect oa : objTags.getAspects()) {
                    if (oa != null) {
                        addedAspects.merge(oa.getTag(), objTags.getAmount(oa), Integer::sum);
                    }
                }
                toAdd.add(phial);
                if (idx++ > 0) itemsLua.append(",");
                itemsLua.append("\"").append(ThaumcraftLookups.itemKey(phial)).append("\"");
            }
        }
        itemsLua.append("}");
        for (ItemStack s : toAdd) {
            body.inventory.addItemStackToInventory(s);
        }
        ThaumcraftLogic.CruciblePlanEstimate est = ThaumcraftLogic.estimateCrucibleExcess(
            Map.of(), addedAspects, needAspects, ThaumcraftLogic.CRUCIBLE_MAX_TAGS);
        crucibleMaxFlux = Math.max(40, est.leftoverTotal() + 5);
        // 给触媒（兼容 ItemStack / String oreDict / List）
        ItemStack catStack = resolveCatalystSample(nitorRecipe.catalyst);
        if (catStack == null) {
            catStack = new ItemStack(Items.glowstone_dust, 1);
        }
        catStack.stackSize = 2;
        crucibleItemsLua = itemsLua.toString();
        crucibleCatLua = ThaumcraftLookups.itemKey(catStack);
        body.inventory.addItemStackToInventory(catStack);
        body.inventoryContainer.detectAndSendChanges();
        NumenMod.LOG.info(
            "[NUMEN-CLIENT-POC] Thaumcraft phase2 fixtures (nitorNeed={}, addedAspects={}, leftover={}, maxFlux={}, lockedArcane={})",
            needAspects, addedAspects, est.leftoverTotal(), crucibleMaxFlux, arcaneLockedKey);
    }

    private static ItemStack resolveCatalystSample(Object spec) {
        if (spec instanceof ItemStack st) {
            ItemStack copy = st.copy();
            if (copy.getItemDamage() == net.minecraftforge.oredict.OreDictionary.WILDCARD_VALUE) {
                copy.setItemDamage(0);
            }
            copy.stackSize = 1;
            return copy;
        }
        if (spec instanceof String ore) {
            List<ItemStack> list = net.minecraftforge.oredict.OreDictionary.getOres(ore);
            if (list != null && !list.isEmpty()) {
                return resolveCatalystSample(list.get(0));
            }
        }
        if (spec instanceof List<?> list) {
            for (Object o : list) {
                ItemStack s = resolveCatalystSample(o);
                if (s != null) return s;
            }
        }
        return null;
    }

    private static void launchPhase2() {
        String nitorKey = (nitorRecipe.key == null || nitorRecipe.key.isBlank()) ? "NITOR" : nitorRecipe.key;
        String script = """
            local node = %s
            local wb = %s
            local cru = %s

            -- 1. 戴护目镜后应可见节点精确要素与坩埚要素，且具备父要素后可真实扫描节点
            local nodes = thaumcraft.scan_nodes({radius = 16})
            assert(nodes.can_see_nodes and nodes.goggles_equipped and #nodes.nodes >= 1, "expected node visible with goggles")
            assert(nodes.nodes[1].aspects ~= nil and not nodes.nodes[1].details_hidden, "expected node aspects with goggles")
            local sn = thaumcraft.scan({pos = node})
            assert(sn.accepted and sn.status == "scanned", "node scan failed in phase2: " .. tostring(sn.status))
            local knowNode = thaumcraft.knowledge({limit = 20})
            assert(knowNode.scanned_phenomena >= 1, "expected scanned_phenomena >= 1 after node scan")
            local cruG = thaumcraft.crucible(cru)
            assert(not cruG.details_hidden and cruG.aspects ~= nil, "expected crucible aspects visible with goggles")

            -- 2. 安全充魔 min_keep = 5
            local cw = thaumcraft.charge_wand(node, {min_keep = 5})
            assert(cw.accepted and cw.amount > 0, "expected wand charging transfer > 0, got " .. tostring(cw.amount))
            local nodesAfter = thaumcraft.scan_nodes({radius = 16})
            for k, v in pairs(nodesAfter.nodes[1].aspects) do
              assert(v >= 5, "node aspect " .. k .. " dropped below min_keep=5: " .. tostring(v))
            end

            -- 3. 奥术工作台未解锁研究拦截 + 真实合成扣 Vis 与成品入包
            local function sumWandVis()
              local total = 0
              for _, it in ipairs(minecraft.items()) do
                if it.tc_wand and it.tc_vis then
                  for _, v in pairs(it.tc_vis) do total = total + v end
                  return total
                end
              end
              return 0
            end
            local lockedArcaneCheck = %s
            if lockedArcaneCheck then
              local okArcLock, errArcLock = pcall(function()
                thaumcraft.arcane_craft(wb, {grid = %s})
              end)
              assert(not okArcLock and tostring(errArcLock):find("locked research"), "expected locked arcane recipe refusal, got: " .. tostring(errArcLock))
            end
            local wbInfo = thaumcraft.arcane_workbench(wb)
            assert(wbInfo ~= nil, "arcane workbench inspection failed")
            local visBefore = sumWandVis()
            local ac = thaumcraft.arcane_craft(wb, {grid = %s})
            assert(ac.accepted and ac.status == "crafted" and ac.amount > 0, "arcane_craft failed: " .. tostring(ac.status) .. " amount=" .. tostring(ac.amount))
            local expectedArcaneKey = "%s"
            assert(ac.items ~= nil and #ac.items >= 1 and string.sub(tostring(ac.items[1]), 1, #expectedArcaneKey) == expectedArcaneKey, "expected arcane output " .. expectedArcaneKey .. ", got " .. tostring(ac.items and ac.items[1]))
            local visAfter = sumWandVis()
            assert(visAfter < visBefore, "expected wand Vis to decrease after arcane_craft: before=" .. visBefore .. " after=" .. visAfter)
            assert(minecraft.count("%s") > %d, "expected crafted arcane output %s in inventory")

            -- 4. 坩埚未解锁 NITOR 时必须拦截
            local okLock = pcall(function()
              thaumcraft.crucible_craft(cru, "nitor", {items = {"minecraft:torch"}, catalyst = "minecraft:glowstone_dust", max_flux = 50})
            end)
            assert(not okLock, "expected locked NITOR crucible craft to be refused")

            -- 5. 右键学习完成态研究笔记解锁 NITOR
            minecraft.hold("Thaumcraft:ItemResearchNotes@64")
            minecraft.use_item()
            local know = thaumcraft.knowledge({query = "%s", limit = 10})
            assert(#know.research >= 1, "expected NITOR research unlocked after using completed note")

            -- 6. 真实水桶灌水退空桶并执行防 Flux 炼金产出 Nitor
            local fw = thaumcraft.crucible_fill_water(cru, "minecraft:water_bucket", {count = 1})
            assert(fw.accepted and fw.amount == 1000, "crucible_fill_water failed: " .. tostring(fw.amount))
            assert(minecraft.count("minecraft:bucket") >= 1, "expected empty bucket returned")
            local cruWet = thaumcraft.crucible(cru)
            assert(cruWet.water_mb == 1000 and cruWet.has_heat_source, "expected full heated crucible")

            local cc = thaumcraft.crucible_craft(cru, "%s", {items = %s, catalyst = "%s", max_flux = %d})
            assert(cc.accepted and cc.status == "crafted", "crucible_craft NITOR failed: " .. tostring(cc.status))
            local cruAfter = thaumcraft.crucible(cru)
            assert(cruAfter.water_mb < 1000, "expected water consumed after crucible craft, got " .. tostring(cruAfter.water_mb))
            assert(minecraft.count("Thaumcraft:ItemResource") >= 1, "expected Nitor in inventory after crucible craft")
            return "phase2_ok"
            """.formatted(
                posLua(nodePos),
                posLua(workbenchPos),
                posLua(cruciblePos),
                arcaneLockedKey != null ? "true" : "false",
                arcaneLockedGridLua != null ? arcaneLockedGridLua : "{}",
                arcaneOpenGridLua,
                arcaneOpenOutKey,
                arcaneOpenBaseId,
                arcaneOpenBaseIdCount,
                arcaneOpenOutKey,
                nitorKey,
                ThaumcraftLookups.itemKey(nitorRecipe.getRecipeOutput()),
                crucibleItemsLua,
                crucibleCatLua,
                crucibleMaxFlux);
        launchLua("thaumcraft-selfcheck-2", script);
    }

    private static void verifyFinalAndCleanup(MinecraftServer server) {
        if (!phase2OutputsVerified) {
            throw new AssertionError("phase2 outputs were not verified before phase3");
        }
        if (body != null) {
            String pName = body.getCommandSenderName();
            if (!ResearchManager.isResearchComplete(pName, rtTargetKey)) {
                throw new AssertionError("expected research " + rtTargetKey + " unlocked after phase3");
            }
            boolean hasCompletedNote = false;
            for (ItemStack st : body.inventory.mainInventory) {
                if (st != null && st.getItem() instanceof ItemResearchNotes && st.getItemDamage() == 64) {
                    ResearchNoteData data = ResearchManager.getData(st);
                    if (data != null && rtTargetKey.equals(data.key)) {
                        hasCompletedNote = true;
                        break;
                    }
                }
            }
            if (!hasCompletedNote) {
                throw new AssertionError("expected completed research note for " + rtTargetKey + " left in inventory");
            }
            if (world.getTileEntity(filterPos.x(), filterPos.y(), filterPos.z()) instanceof TileTubeFilter filter) {
                if (filter.aspectFilter != Aspect.FIRE) {
                    throw new AssertionError("expected filter tube aspect ignis, got " + filter.aspectFilter);
                }
            } else {
                throw new AssertionError("filter tube missing at " + filterPos);
            }
            int infOutNow = countByItemKey(body.inventory.mainInventory, infusionOutKey);
            if (infOutNow <= infusionOutBaseCount) {
                throw new AssertionError("expected exact infusion output " + infusionOutKey
                    + " > " + infusionOutBaseCount + ", got " + infOutNow);
            }
            int infEssAfter = 0;
            for (BlockPos jp : infusionJarPositions) {
                if (world.getTileEntity(jp.x(), jp.y(), jp.z()) instanceof TileJarFillable jar && jar.amount > 0) {
                    infEssAfter += jar.amount;
                }
            }
            if (infEssAfter >= infusionEssentiaBefore) {
                throw new AssertionError("expected infusion jars essentia to decrease: before="
                    + infusionEssentiaBefore + ", after=" + infEssAfter);
            }
            server.getConfigurationManager().playerLoggedOut(body);
            body = null;
        }
        for (int i = savedBlocks.size() - 1; i >= 0; i--) {
            SavedBlock sb = savedBlocks.get(i);
            world.setBlock(sb.x, sb.y, sb.z, sb.block, sb.meta, 2);
        }
        savedBlocks.clear();
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] Thaumcraft plugin verified (Phase 1 + Phase 2 OK: research/essentia/infusion)");
    }

    private static void assertLuaOk(String tag, String replyJson) {
        JsonObject obj = JsonParser.parseString(replyJson).getAsJsonObject();
        boolean ok = obj.has("success") && obj.get("success").getAsBoolean();
        String msg = obj.has("message") ? obj.get("message").getAsString() : replyJson;
        if (!ok) {
            throw new AssertionError("Thaumcraft self-check " + tag + " Lua failed: " + replyJson);
        }
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] Thaumcraft {} OK: {}", tag, msg);
    }
}
