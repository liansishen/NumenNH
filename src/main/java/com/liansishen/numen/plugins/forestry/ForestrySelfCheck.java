package com.liansishen.numen.plugins.forestry;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.NumenMod;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.ServerMainThread;
import com.liansishen.numen.api.entity.CompanionFactory;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.permission.PermissionStore;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.api.program.ServerPrograms;
import com.liansishen.numen.permission.Edit;
import com.liansishen.numen.permission.Tier;
import com.liansishen.numen.permission.Verb;
import com.liansishen.numen.script.ApiReply;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

import forestry.api.apiculture.BeeManager;
import forestry.api.apiculture.EnumBeeType;
import forestry.api.apiculture.IBee;
import forestry.api.apiculture.IBeeHousing;
import forestry.api.apiculture.IBeeRoot;
import forestry.apiculture.IApiary;
import forestry.apiculture.InventoryBeeHousing;
import forestry.apiculture.blocks.BlockApicultureType;
import forestry.core.access.IRestrictedAccess;
import forestry.plugins.PluginApiculture;

/**
 * Forestry 养蜂插件实机端到端自检器：仅在 {@code ClientPocRunner} 的 {@code autocheck} 模式下调用。
 *
 * <p>使用真实生存模式 {@link NumenPlayer}、真实蜂箱/框架/便携分析仪/蜂蜜滴与真实 {@code BeekeepingLogic} 周期验证。
 */
public final class ForestrySelfCheck {

    private static final long PHASE_TIMEOUT_MS = 45_000L;
    private static final int MAX_MATE_TICKS = 400;
    private static final int MAX_LIFECYCLE_TICKS = 35_000;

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
        WAIT_PHASE2_NO_FUEL,
        WAIT_PHASE2_MATED,
        WAIT_PHASE3,
        DONE
    }

    private record SavedBlock(int x, int y, int z, Block block, int meta) {}

    private static Phase phase = Phase.INIT;
    private static long phaseStartMs;
    private static final AtomicReference<Throwable> failure = new AtomicReference<>();
    private static final AtomicReference<String> receipt = new AtomicReference<>();
    private static final AtomicReference<String> summary = new AtomicReference<>("");
    private static volatile boolean serverOpPending;
    private static volatile boolean finished;

    private static final List<SavedBlock> savedBlocks = new ArrayList<>();
    private static WorldServer world;
    private static int originX;
    private static int originY;
    private static int originZ;
    private static BlockPos apiaryPos;
    private static UUID companionUuid;
    private static UUID ownerUuid;
    private static NumenPlayer body;
    private static int princessSlot;
    private static int extraDroneSlot;
    private static int honeyBeforeAnalyze;
    private static String initialErrorsSummary = "";

    private ForestrySelfCheck() {}

    public static void reset() {
        phase = Phase.INIT;
        phaseStartMs = System.currentTimeMillis();
        failure.set(null);
        receipt.set(null);
        summary.set("");
        serverOpPending = false;
        finished = false;
    }

    public static boolean step() {
        Throwable err = failure.get();
        if (err != null) {
            if (err instanceof AssertionError ae) {
                throw ae;
            }
            if (err instanceof RuntimeException re) {
                throw re;
            }
            throw new AssertionError("Forestry self-check failed", err);
        }
        if (finished) {
            return true;
        }
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null) {
            if (System.currentTimeMillis() - phaseStartMs > PHASE_TIMEOUT_MS) {
                throw new AssertionError("Integrated server unavailable during Forestry self-check");
            }
            return false;
        }
        // 超时判断必须写在 serverOpPending 之前，防止异步任务异常挂起时静默死等
        if (System.currentTimeMillis() - phaseStartMs > PHASE_TIMEOUT_MS) {
            if (!serverOpPending && phase != Phase.DONE) {
                scheduleServer(Phase.DONE, () -> cleanup(server));
            }
            throw new AssertionError(
                "Forestry self-check timed out in phase " + phase + " (serverOpPending=" + serverOpPending + ")");
        }
        if (serverOpPending) {
            return false;
        }

        switch (phase) {
            case INIT -> scheduleServer(Phase.WAIT_PHASE1, () -> setupAndLaunchPhase1(server));
            case WAIT_PHASE1 -> {
                String r = receipt.getAndSet(null);
                if (r != null) {
                    assertLuaOk("phase1", r);
                    scheduleServer(Phase.WAIT_PHASE2_NO_FUEL, () -> setupAndLaunchPhase2NoFuel(server));
                }
            }
            case WAIT_PHASE2_NO_FUEL -> {
                String r = receipt.getAndSet(null);
                if (r != null) {
                    assertLuaOk("phase2_no_fuel", r);
                    scheduleServer(Phase.WAIT_PHASE2_MATED, () -> setupAndLaunchPhase2Mated(server));
                }
            }
            case WAIT_PHASE2_MATED -> {
                String r = receipt.getAndSet(null);
                if (r != null) {
                    assertLuaOk("phase2_mated", r);
                    scheduleServer(Phase.WAIT_PHASE3, () -> driveLifecycleAndLaunchPhase3(server));
                }
            }
            case WAIT_PHASE3 -> {
                String r = receipt.getAndSet(null);
                if (r != null) {
                    assertLuaOk("phase3", r);
                    scheduleServer(Phase.DONE, () -> cleanup(server));
                }
            }
            case DONE -> {
                finished = true;
                return true;
            }
        }
        return false;
    }

    private static void scheduleServer(Phase nextPhase, Runnable action) {
        serverOpPending = true;
        phaseStartMs = System.currentTimeMillis();
        ServerMainThread.execute(MinecraftServer.getServer(), () -> {
            try {
                action.run();
                phase = nextPhase;
                phaseStartMs = System.currentTimeMillis();
            } catch (Throwable t) {
                failure.compareAndSet(null, t);
                try {
                    cleanup(MinecraftServer.getServer());
                } catch (Throwable ignored) {}
            } finally {
                serverOpPending = false;
            }
        });
    }

    private static void setupAndLaunchPhase1(MinecraftServer server) {
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] Forestry entering phase1 (species lookup, redaction, missing tool, error states)");
        IBeeRoot root = BeeManager.beeRoot;
        if (root == null || PluginApiculture.blocks == null || PluginApiculture.items == null) {
            throw new AssertionError("Forestry apiculture registry is not initialized");
        }
        world = server.worldServerForDimension(0);
        world.setWorldTime(6000L);
        world.getWorldInfo().setRaining(false);
        world.getWorldInfo().setThundering(false);

        var hostPlayers = server.getConfigurationManager().playerEntityList;
        if (hostPlayers.isEmpty()) {
            throw new AssertionError("No host player found in integrated server");
        }
        EntityPlayerMP host = (EntityPlayerMP) hostPlayers.get(0);
        ownerUuid = host.getUniqueID();

        // 避开 CropsNH 测试区（host + 6, hostZ），选在 (-8, y, +8)
        originX = (int) Math.floor(host.posX) - 8;
        originY = Math.max(4, (int) Math.floor(host.posY));
        originZ = (int) Math.floor(host.posZ) + 8;

        savedBlocks.clear();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -2; dy <= 3; dy++) {
                    int x = originX + dx;
                    int y = originY + dy;
                    int z = originZ + dz;
                    savedBlocks.add(new SavedBlock(x, y, z, world.getBlock(x, y, z), world.getBlockMetadata(x, y, z)));
                }
            }
        }
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int x = originX + dx;
                int z = originZ + dz;
                world.setBlock(x, originY - 1, z, Blocks.grass, 0, 3);
                for (int dy = 0; dy <= 3; dy++) {
                    world.setBlockToAir(x, originY + dy, z);
                }
            }
        }

        // 放置真实 TileApiary，并故意在正上方放圆石遮挡天空且不放花，以便读取真实报错状态
        apiaryPos = new BlockPos(originX, originY, originZ);
        world.setBlock(originX, originY, originZ, PluginApiculture.blocks.apiculture, BlockApicultureType.APIARY.getMeta(), 3);
        world.setBlock(originX, originY + 2, originZ, Blocks.cobblestone, 0, 3);

        TileEntity te = world.getTileEntity(originX, originY, originZ);
        if (!(te instanceof IApiary apiary)) {
            throw new AssertionError("Failed to create TileApiary at " + apiaryPos + ", got " + te);
        }
        if (te instanceof IRestrictedAccess access) {
            access.getAccessHandler().setOwner(host.getGameProfile());
        }

        // 创建生存模式测试同伴（站在蜂箱旁 1.5 格处）
        companionUuid = UUID.randomUUID();
        body = CompanionFactory.spawn(
            server,
            companionUuid,
            "forestry_check",
            ownerUuid,
            world,
            originX + 1.5,
            (double) originY,
            originZ + 0.5);
        grantAllPermissions(server, ownerUuid, companionUuid);

        ItemStack forestPrincess = makeUnanalyzedBee(root, "forestry.speciesForest", EnumBeeType.PRINCESS);
        ItemStack meadowsDrone = makeUnanalyzedBee(root, "forestry.speciesMeadows", EnumBeeType.DRONE);
        ItemStack frame = new ItemStack(PluginApiculture.items.frameImpregnated, 1);

        // 暂不发 beealyzer 与 honeyDrop，用于验证无工具拦截
        princessSlot = 0;
        body.inventory.mainInventory[0] = forestPrincess;
        body.inventory.mainInventory[1] = meadowsDrone;
        body.inventory.mainInventory[2] = frame;
        body.inventory.markDirty();

        // 先刷新一次空蜂箱状态
        for (int i = 0; i < 5; i++) {
            te.updateEntity();
        }
        initialErrorsSummary = apiary.getErrorLogic().getErrorStates().toString();

        String code = String.format("""
            local sr = forestry.search_species("common", {limit = 10})
            assert(sr.total >= 1, "search_species(common) found nothing")
            local info = forestry.species_info("forestry.speciesCommon")
            assert(info.uid == "forestry.speciesCommon", "unexpected species uid: " .. tostring(info.uid))
            local foundPair = false
            for _, m in ipairs(info.direct_mutations_to) do
              if (m.parent1_id == "forestry.speciesForest" and m.parent2_id == "forestry.speciesMeadows")
                 or (m.parent1_id == "forestry.speciesMeadows" and m.parent2_id == "forestry.speciesForest") then
                foundPair = true
              end
            end
            assert(foundPair, "Common mutation missing Forest+Meadows parent pair")

            local b = forestry.inspect_bee(%d)
            assert(b.bee.analyzed == false, "princess should start unanalyzed")
            assert(b.bee.species_id == "forestry.speciesForest", "unexpected primary species")
            assert(b.bee.pristine == true, "template princess should be pristine")
            assert(b.bee.needs_alyzer == true, "needs_alyzer must be true")
            assert(b.bee.secondary_species_id == nil and b.bee.pure_species == nil and b.bee.generation == nil, "inspect_bee leaked hidden genes")
            assert(b.bee.active_traits == nil and b.bee.inactive_traits == nil and b.bee.mate == nil, "inspect_bee leaked hidden traits")

            local items = minecraft.items()
            local sawPrincess = false
            for _, it in ipairs(items) do
              if it.forestry_bee_type == "princess" then
                sawPrincess = true
                assert(it.forestry_analyzed == false, "item describer analyzed should be false")
                assert(it.forestry_species_id == "forestry.speciesForest", "item describer primary missing")
                assert(it.forestry_secondary_species_id == nil and it.forestry_pure_species == nil and it.forestry_speed == nil, "item describer leaked hidden genes")
              end
            end
            assert(sawPrincess, "minecraft.items did not list princess")

            local lb = forestry.list_bees({include_traits = true})
            assert(lb.total == 2 and lb.unanalyzed == 2 and lb.analyzed == 0, "list_bees initial count mismatch")
            local foundSlot0 = false
            for _, e in ipairs(lb.bees) do
              assert(e.bee.analyzed == false and e.bee.secondary_species_id == nil and e.bee.active_traits == nil, "list_bees leaked hidden genetics")
              if e.slot == %d and e.bee.bee_type == "princess" then
                foundSlot0 = true
              end
            end
            assert(foundSlot0, "list_bees did not report princess at slot " .. tostring(%d))

            local okNoTool, _ = pcall(forestry.analyze_bee, {slot = %d})
            assert(not okNoTool, "analyze_bee must fail without beealyzer")

            local pos = {x = %d, y = %d, z = %d}
            local okPeek, _ = pcall(forestry.put_bee, pos, {role = "princess", pure_only = true})
            assert(not okPeek, "put_bee(pure_only=true) must not pick an unanalyzed princess")

            local rp = forestry.put_bee(pos, {role = "princess", species = "forestry.speciesForest"})
            assert(rp.housing_slot == 0 and rp.moved == 1, "put_bee princess failed")
            local rd = forestry.put_bee(pos, {role = "drone", species = "forestry.speciesMeadows"})
            assert(rd.housing_slot == 1 and rd.moved == 1, "put_bee drone failed")
            local rf = forestry.put_frame(pos, {count = 1})
            assert(rf.moved == 1 and #rf.slots_filled == 1, "put_frame failed")

            local h = forestry.inspect_housing(pos)
            assert(h.housing_type == "apiary" and h.assembled == true, "housing type/assembled mismatch")
            assert(h.queen ~= nil and h.queen.analyzed == false, "housing queen should be unanalyzed")
            assert(h.queen.secondary_species_id == nil and h.queen.mate == nil, "housing leaked unanalyzed queen")
            assert(#h.frames == 1, "expected 1 installed frame")

            local scan = forestry.scan_housings({radius = 12})
            assert(scan.total >= 1, "scan_housings missed apiary")
            return "phase1_ok"
            """,
            princessSlot, princessSlot, princessSlot, princessSlot,
            apiaryPos.x(), apiaryPos.y(), apiaryPos.z());

        ServerPrograms.launch(body, "forestry-selfcheck-1", code, NOOP_TRANSPORT, receipt::set);
    }

    private static void setupAndLaunchPhase2NoFuel(MinecraftServer server) {
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] Forestry entering phase2a (mated queen error detection + missing honeyDrop guard)");
        TileEntity apiary = requireApiary();
        IBeeHousing housing = (IBeeHousing) apiary;
        // Forestry 的 BeekeepingLogic 在公主交配期只查 NO_DRONE，交配成蜂王后才查 NO_SKY 与 NO_FLOWER
        boolean mated = false;
        for (int t = 0; t < MAX_MATE_TICKS; t++) {
            apiary.updateEntity();
            ItemStack q = housing.getBeeInventory().getQueen();
            if (q != null && BeeManager.beeRoot.getType(q) == EnumBeeType.QUEEN) {
                mated = true;
                break;
            }
        }
        if (!mated) {
            throw new AssertionError(
                "Apiary did not mate princess+drone into a queen within " + MAX_MATE_TICKS
                    + " ticks (errors=" + housing.getErrorLogic().getErrorStates() + ")");
        }
        // 多跑 15 ticks 刷新 QueenCanWorkCache（10 tick 冷却）与 HasFlowersCache
        for (int i = 0; i < 15; i++) {
            apiary.updateEntity();
        }

        // 发便携分析仪和 1 只额外未分析雄蜂，但不发蜂蜜滴，验证燃料拦截
        extraDroneSlot = 4;
        body.inventory.mainInventory[3] = new ItemStack(PluginApiculture.items.beealyzer, 1);
        body.inventory.mainInventory[extraDroneSlot] = makeUnanalyzedBee(BeeManager.beeRoot, "forestry.speciesMeadows", EnumBeeType.DRONE);
        body.inventory.markDirty();

        String code = String.format("""
            local pos = {x = %d, y = %d, z = %d}
            local h = forestry.inspect_housing(pos)
            assert(h.queen ~= nil and h.queen.bee_type == "queen", "expected mated queen in slot 0")
            assert(h.queen.analyzed == false and h.queen.mate == nil, "mated unanalyzed queen must not leak mate")
            assert(#h.errors >= 1, "covered apiary without flowers must report errors")
            local hasSkyOrFlower = false
            for _, e in ipairs(h.errors) do
              if string.find(string.lower(e.code), "sky") or string.find(string.lower(e.code), "flower") then
                hasSkyOrFlower = true
              end
            end
            assert(hasSkyOrFlower, "expected noSky or noFlower error in apiary")

            local okNoFuel, _ = pcall(forestry.analyze_bee, {slot = %d})
            assert(not okNoFuel, "analyze_bee must fail without honeyDrop or honeydew")
            return "phase2a_ok"
            """,
            apiaryPos.x(), apiaryPos.y(), apiaryPos.z(), extraDroneSlot);

        ServerPrograms.launch(body, "forestry-selfcheck-2a", code, NOOP_TRANSPORT, receipt::set);
    }

    private static void setupAndLaunchPhase2Mated(MinecraftServer server) {
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] Forestry entering phase2b (clear errors after opening sky+flowers + real honey analysis)");
        world.setWorldTime(6000L);
        world.getWorldInfo().setRaining(false);
        world.getWorldInfo().setThundering(false);

        // 移除挡天圆石并放 4 朵原版红花
        world.setBlockToAir(originX, originY + 2, originZ);
        world.setBlock(originX + 1, originY, originZ + 1, Blocks.red_flower, 0, 3);
        world.setBlock(originX - 1, originY, originZ + 1, Blocks.red_flower, 0, 3);
        world.setBlock(originX + 1, originY, originZ - 1, Blocks.red_flower, 0, 3);
        world.setBlock(originX - 1, originY, originZ - 1, Blocks.red_flower, 0, 3);

        // 发放 5 滴蜂蜜滴
        ItemStack drops = new ItemStack(PluginApiculture.items.honeyDrop, 5, 0);
        body.inventory.mainInventory[5] = drops;
        body.inventory.markDirty();
        honeyBeforeAnalyze = countHoneyDrops(body);

        // 驱动足够 tick 跨过 HasFlowersCache（550 ticks）与 QueenCanWorkCache（10 ticks）冷却
        TileEntity apiary = requireApiary();
        IBeeHousing housing = (IBeeHousing) apiary;
        boolean ready = false;
        for (int t = 0; t < 700; t++) {
            if (t % 100 == 0) {
                world.setWorldTime(6000L);
                world.getWorldInfo().setRaining(false);
                world.getWorldInfo().setThundering(false);
            }
            apiary.updateEntity();
            if (housing.getErrorLogic().getErrorStates().isEmpty()) {
                ready = true;
                break;
            }
        }
        if (!ready) {
            throw new AssertionError(
                "Apiary still reported errors after clearing sky and placing flowers (700 ticks): "
                    + housing.getErrorLogic().getErrorStates());
        }

        String code = String.format("""
            local pos = {x = %d, y = %d, z = %d}
            local h = forestry.inspect_housing(pos)
            assert(h.queen ~= nil and h.queen.bee_type == "queen", "expected mated queen in slot 0")
            assert(h.queen.analyzed == false and h.queen.mate == nil, "mated unanalyzed queen must not leak mate")
            assert(h.can_work == true and #h.errors == 0, "open sunny apiary with flowers should have no errors")

            local a = forestry.analyze_bee({slot = %d})
            assert(a.already_analyzed == false, "extra drone should not be pre-analyzed")
            assert(a.fuel_used ~= nil, "fuel_used must report consumed honeyDrop")
            assert(a.bee.analyzed == true, "drone must now be analyzed")
            assert(a.bee.active_traits ~= nil and a.bee.inactive_traits ~= nil, "analyzed bee must expose active and inactive traits")
            assert(a.bee.secondary_species_id ~= nil and a.bee.pure_species ~= nil, "analyzed bee must expose secondary species and purity")
            return "phase2b_ok"
            """,
            apiaryPos.x(), apiaryPos.y(), apiaryPos.z(), extraDroneSlot);

        ServerPrograms.launch(body, "forestry-selfcheck-2b", code, NOOP_TRANSPORT, receipt::set);
    }

    private static void driveLifecycleAndLaunchPhase3(MinecraftServer server) {
        int afterFirstAnalyze = countHoneyDrops(body);
        if (afterFirstAnalyze != honeyBeforeAnalyze - 1) {
            throw new AssertionError(
                "Expected exactly 1 honeyDrop consumed by analyze_bee, before=" + honeyBeforeAnalyze
                    + ", after=" + afterFirstAnalyze);
        }
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] Forestry entering phase3 (full queen lifecycle + collect + analyze offspring)");

        TileEntity apiary = requireApiary();
        IBeeHousing housing = (IBeeHousing) apiary;
        boolean completed = false;
        for (int t = 0; t < MAX_LIFECYCLE_TICKS; t++) {
            if (t % 100 == 0) {
                world.setWorldTime(6000L);
                world.getWorldInfo().setRaining(false);
                world.getWorldInfo().setThundering(false);
            }
            apiary.updateEntity();
            ItemStack q = housing.getBeeInventory().getQueen();
            int prodCount = countProductSlots((IInventory) apiary);
            if (q == null && prodCount >= 2) {
                completed = true;
                break;
            }
        }
        if (!completed) {
            throw new AssertionError(
                "Queen lifecycle did not finish within " + MAX_LIFECYCLE_TICKS
                    + " ticks (queen=" + housing.getBeeInventory().getQueen()
                    + ", prodSlots=" + countProductSlots((IInventory) apiary)
                    + ", errors=" + housing.getErrorLogic().getErrorStates() + ")");
        }

        honeyBeforeAnalyze = countHoneyDrops(body);
        String code = String.format("""
            local pos = {x = %d, y = %d, z = %d}
            local h = forestry.inspect_housing(pos)
            assert(h.product_slots_used >= 2, "expected offspring princess and drone in product slots")
            for _, p in ipairs(h.products) do
              if p.bee ~= nil then
                assert(p.bee.analyzed == false, "offspring must start unanalyzed")
                assert(p.bee.secondary_species_id == nil and p.bee.active_traits == nil, "offspring leaked hidden genetics")
              end
            end

            local tk = forestry.take_products(pos, {kind = "all"})
            assert(tk.total_moved >= 2, "take_products moved fewer than 2 items")
            local gotPrincess = false
            local gotDrone = false
            for _, e in ipairs(tk.taken) do
              if e.bee ~= nil then
                if e.bee.bee_type == "princess" then gotPrincess = true end
                if e.bee.bee_type == "drone" then gotDrone = true end
              end
            end
            assert(gotPrincess and gotDrone, "expected both offspring princess and drone collected")

            local unanPrincess = forestry.list_bees({bee_type = "princess", analyzed = false})
            assert(unanPrincess.total >= 1 and unanPrincess.bees[1].slot ~= nil, "collected unanalyzed princess not found in inventory")
            local pSlot = unanPrincess.bees[1].slot

            local an = forestry.analyze_bee({slot = pSlot})
            assert(an.already_analyzed == false and an.bee.analyzed == true, "failed to analyze offspring princess")
            assert(an.bee.generation ~= nil and an.bee.generation >= 1, "offspring princess should have generation >= 1")
            assert(an.bee.active_traits ~= nil and an.bee.inactive_traits ~= nil, "offspring traits missing")
            return "phase3_ok"
            """,
            apiaryPos.x(), apiaryPos.y(), apiaryPos.z());

        ServerPrograms.launch(body, "forestry-selfcheck-3", code, NOOP_TRANSPORT, receipt::set);
    }

    private static void cleanup(MinecraftServer server) {
        Throwable existingFail = failure.get();
        if (existingFail == null && body != null) {
            int afterSecondAnalyze = countHoneyDrops(body);
            if (afterSecondAnalyze != honeyBeforeAnalyze - 1) {
                throw new AssertionError(
                    "Expected exactly 1 honeyDrop consumed on offspring analysis, before=" + honeyBeforeAnalyze
                        + ", after=" + afterSecondAnalyze);
            }
            summary.set(String.format(
                "initialErrors=%s, honeyLeft=%d, redaction=strict, lifecycleVerified=true",
                initialErrorsSummary, afterSecondAnalyze));
            NumenMod.LOG.info("[NUMEN-CLIENT-POC] Forestry plugin verified ({})", summary.get());
        }

        if (body != null && server != null) {
            try {
                CompanionFactory.despawn(server, body);
            } catch (Throwable ignored) {}
            body = null;
        }
        if (world != null) {
            AxisAlignedBB box = AxisAlignedBB.getBoundingBox(
                originX - 5, originY - 3, originZ - 5,
                originX + 5, originY + 5, originZ + 5);
            for (Object obj : world.getEntitiesWithinAABB(EntityItem.class, box)) {
                if (obj instanceof EntityItem ei) {
                    ei.setDead();
                }
            }
            for (SavedBlock sb : savedBlocks) {
                world.setBlock(sb.x(), sb.y(), sb.z(), sb.block(), sb.meta(), 2);
            }
            savedBlocks.clear();
        }
    }

    private static TileEntity requireApiary() {
        TileEntity te = world.getTileEntity(originX, originY, originZ);
        if (!(te instanceof IApiary) || !(te instanceof IInventory)) {
            throw new AssertionError("TileApiary lost at " + apiaryPos + ", got " + te);
        }
        return te;
    }

    private static ItemStack makeUnanalyzedBee(IBeeRoot root, String speciesUid, EnumBeeType type) {
        var tpl = root.getTemplate(speciesUid);
        if (tpl == null) {
            throw new AssertionError("Bee template not found: " + speciesUid);
        }
        IBee bee = root.templateAsIndividual(tpl);
        ItemStack stack = root.getMemberStack(bee, type.ordinal());
        if (stack == null) {
            throw new AssertionError("Failed to build bee stack for " + speciesUid + " " + type);
        }
        return stack;
    }

    private static int countHoneyDrops(NumenPlayer player) {
        int total = 0;
        for (ItemStack s : player.inventory.mainInventory) {
            if (s != null && s.getItem() == PluginApiculture.items.honeyDrop) {
                total += s.stackSize;
            }
        }
        return total;
    }

    private static int countProductSlots(IInventory apiary) {
        int count = 0;
        for (int i = InventoryBeeHousing.SLOT_PRODUCT_1;
            i < InventoryBeeHousing.SLOT_PRODUCT_1 + InventoryBeeHousing.SLOT_PRODUCT_COUNT;
            i++) {
            if (apiary.getStackInSlot(i) != null) {
                count++;
            }
        }
        return count;
    }

    private static void grantAllPermissions(MinecraftServer server, UUID owner, UUID companion) {
        if (server == null || owner == null || companion == null) {
            return;
        }
        PermissionStore store = PermissionStore.of(server, owner);
        for (Verb verb : Verb.values()) {
            store.edit(companion, new Edit.SetTier(verb, Tier.ALLOW));
        }
    }

    private static void assertLuaOk(String tag, String replyJson) {
        JsonObject obj = JsonParser.parseString(replyJson).getAsJsonObject();
        boolean ok = obj.has("success") && obj.get("success").getAsBoolean();
        String msg = obj.has("message") ? obj.get("message").getAsString() : replyJson;
        if (!ok) {
            throw new AssertionError("Forestry self-check " + tag + " Lua failed: " + replyJson);
        }
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] Forestry {} OK: {}", tag, msg);
    }
}
