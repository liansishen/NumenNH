package com.liansishen.numen.plugins.cropsnh;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;

import com.gtnewhorizon.cropsnh.api.CropsNHCrops;
import com.gtnewhorizon.cropsnh.api.CropsNHItemList;
import com.gtnewhorizon.cropsnh.farming.SeedData;
import com.gtnewhorizon.cropsnh.farming.SeedStats;
import com.gtnewhorizon.cropsnh.init.CropsNHBlocks;
import com.gtnewhorizon.cropsnh.init.CropsNHItems;
import com.gtnewhorizon.cropsnh.tileentity.TileEntityCropSticks;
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

/**
 * CropsNH 实机端到端自检器：仅在 {@code ClientPocRunner} 的 {@code autocheck} 模式下调用。
 * 使用真实生存模式 {@link NumenPlayer}、真实工具与耗材，经 {@link ServerPrograms#launch} 驱动完整 Lua 链路验证。
 */
public final class CropsNHSelfCheck {

    private static final long PHASE_TIMEOUT_MS = 30_000L;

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
        CLEANUP,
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

    // 测试场与同伴状态（仅在集成服务端主线程读写）
    private static final List<SavedBlock> savedBlocks = new ArrayList<>();
    private static WorldServer world;
    private static int originX;
    private static int originY;
    private static int originZ;
    private static BlockPos p1;
    private static BlockPos p2;
    private static BlockPos crossPos;
    private static BlockPos weedPos;
    private static BlockPos sickPos;
    private static BlockPos emptyBagPos;
    private static UUID companionUuid;
    private static UUID ownerUuid;
    private static NumenPlayer body;
    private static ItemStack stashedLens;
    private static int weedExDamageBefore;
    private static int plantCureDamageBefore;
    private static String wheatId;
    private static String carrotId;
    private static String crossResultId = "";

    private CropsNHSelfCheck() {}

    public static void reset() {
        phase = Phase.INIT;
        phaseStartMs = System.currentTimeMillis();
        failure.set(null);
        receipt.set(null);
        summary.set("");
        serverOpPending = false;
        finished = false;
    }

    /**
     * 在客户端 tick 调用，全部世界操作均异步投递至集成服务端主线程执行。
     *
     * @return {@code true} 表示全部验证与清理已完成；出错则直接抛出 {@link AssertionError} 或原异常。
     */
    public static boolean step() {
        Throwable err = failure.get();
        if (err != null) {
            if (err instanceof AssertionError ae) {
                throw ae;
            }
            if (err instanceof RuntimeException re) {
                throw re;
            }
            throw new AssertionError("CropsNH self-check failed", err);
        }
        if (finished) {
            return true;
        }
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null) {
            if (System.currentTimeMillis() - phaseStartMs > PHASE_TIMEOUT_MS) {
                throw new AssertionError("Integrated server unavailable during CropsNH self-check");
            }
            return false;
        }
        if (System.currentTimeMillis() - phaseStartMs > PHASE_TIMEOUT_MS) {
            if (!serverOpPending && phase != Phase.CLEANUP && phase != Phase.DONE) {
                scheduleServer(Phase.CLEANUP, () -> cleanup(server));
            }
            throw new AssertionError(
                "CropsNH self-check timed out in phase " + phase + " (serverOpPending=" + serverOpPending + ")");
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
                    scheduleServer(Phase.WAIT_PHASE2, () -> setupAndLaunchPhase2(server));
                }
            }
            case WAIT_PHASE2 -> {
                String r = receipt.getAndSet(null);
                if (r != null) {
                    assertLuaOk("phase2", r);
                    scheduleServer(Phase.WAIT_PHASE3, () -> setupAndLaunchPhase3(server));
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
            default -> {}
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
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] CropsNH entering phase1 (setup + place/plant/apply)");
        if (CropsNHCrops.Wheat == null || CropsNHCrops.Carrot == null) {
            throw new AssertionError("CropsNHCrops.Wheat or Carrot is null");
        }
        wheatId = CropsNHCrops.Wheat.getId();
        carrotId = CropsNHCrops.Carrot.getId();

        world = server.worldServerForDimension(0);
        var hostPlayers = server.getConfigurationManager().playerEntityList;
        if (hostPlayers.isEmpty()) {
            throw new AssertionError("No host player found in integrated server");
        }
        net.minecraft.entity.player.EntityPlayerMP host =
            (net.minecraft.entity.player.EntityPlayerMP) hostPlayers.get(0);
        ownerUuid = host.getUniqueID();

        // 在主人东北侧开辟一块 7x7 平坦测试区，确保全员站在走道内可触达所有作物格
        originX = (int) Math.floor(host.posX) + 6;
        originY = Math.max(4, (int) Math.floor(host.posY));
        originZ = (int) Math.floor(host.posZ);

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
                world.setBlock(x, originY - 2, z, Blocks.stone, 0, 3);
                world.setBlock(x, originY - 1, z, Blocks.stone, 0, 3);
                for (int dy = 0; dy <= 3; dy++) {
                    world.setBlockToAir(x, originY + dy, z);
                }
            }
        }
        // 中央水源与湿润耕地（3x3 周围 + 东侧备用格）
        world.setBlock(originX, originY - 1, originZ, Blocks.water, 0, 3);
        int[][] farmlands = {
            {-1, 0}, {0, -1}, {1, 0}, {0, 1},
            {-1, -1}, {1, -1}, {-1, 1}, {1, 1}
        };
        for (int[] off : farmlands) {
            world.setBlock(originX + off[0], originY - 1, originZ + off[1], Blocks.farmland, 7, 3);
        }

        // 所有测试作物架围绕中央走道/水源布置，同伴站在 (originX, originY, originZ - 2) 全部在 4.5 格伸手范围内
        p1 = new BlockPos(originX - 1, originY, originZ - 1);
        p2 = new BlockPos(originX + 1, originY, originZ - 1);
        crossPos = new BlockPos(originX, originY, originZ - 1);
        weedPos = new BlockPos(originX - 1, originY, originZ);
        sickPos = new BlockPos(originX + 1, originY, originZ);
        emptyBagPos = new BlockPos(originX, originY, originZ + 1);

        // 召唤真实生存模式同伴
        companionUuid = UUID.randomUUID();
        double sx = originX + 0.5;
        double sy = originY;
        double sz = originZ - 2.5;
        body = CompanionFactory.spawn(server, companionUuid, "CropTester", ownerUuid, world, sx, sy, sz);
        PermissionStore perms = PermissionStore.of(server, ownerUuid);
        for (Verb v : Verb.values()) {
            perms.edit(companionUuid, new Edit.SetTier(v, Tier.ALLOW));
        }

        ItemStack weedEx = new ItemStack(CropsNHItems.weedEX, 1, 0);
        ItemStack plantCure = new ItemStack(CropsNHItems.plantCure, 1, 0);
        weedExDamageBefore = weedEx.getItemDamage();
        plantCureDamageBefore = plantCure.getItemDamage();

        body.inventory.mainInventory[0] = CropsNHItemList.cropSticks.get(20);
        body.inventory.mainInventory[1] = new ItemStack(CropsNHItems.plantLens, 1, 0);
        body.inventory.mainInventory[2] = new ItemStack(CropsNHItems.reinforcedSpade, 1, 0);
        body.inventory.mainInventory[3] = weedEx;
        body.inventory.mainInventory[4] = plantCure;
        body.inventory.mainInventory[5] = CropsNHItemList.fertilizer.get(8);
        body.inventory.mainInventory[6] = new ItemStack(Items.wheat_seeds, 4, 0);
        body.inventory.mainInventory[7] = new ItemStack(Items.carrot, 4, 0);
        body.inventory.currentItem = 0;
        body.inventoryContainer.detectAndSendChanges();

        String code = String.format(
            """
            local sr = cropsnh.search_crops("wheat", {limit = 10})
            assert(sr and sr.items and #sr.items >= 1, "search_crops(wheat) empty")
            local info = cropsnh.crop_info("%s")
            assert(info and info.crop_id == "%s", "crop_info mismatch")
            assert(info.soils and #info.soils >= 1, "crop_info missing soils")
            assert(info.alternate_seeds and #info.alternate_seeds >= 1, "crop_info missing alternate_seeds")

            local p1 = {x = %d, y = %d, z = %d}
            local p2 = {x = %d, y = %d, z = %d}
            local cross = {x = %d, y = %d, z = %d}
            local r1 = cropsnh.place_sticks(p1)
            assert(r1.status and not r1.status.cross_crop and not r1.status.has_crop, "p1 sticks failed")
            local r2 = cropsnh.place_sticks(p2)
            assert(r2.status and not r2.status.cross_crop and not r2.status.has_crop, "p2 sticks failed")
            local rc = cropsnh.place_sticks(cross, {cross = true})
            assert(rc.status and rc.status.cross_crop, "cross sticks failed")

            local pl1 = cropsnh.plant(p1, {item = "minecraft:wheat_seeds"})
            assert(pl1.status and pl1.status.has_crop and pl1.status.analyzed == true, "plant p1 failed")
            local pl2 = cropsnh.plant(p2, {item = "minecraft:carrot"})
            assert(pl2.status and pl2.status.has_crop and pl2.status.analyzed == true, "plant p2 failed")

            local af = cropsnh.apply(p1, "fertilizer", {times = 1})
            assert(af.applied == 1 and af.status.fertilizer > 0, "fertilizer apply failed")
            local aw = cropsnh.apply(cross, "weed_ex", {times = 2})
            assert(aw.applied == 2 and aw.status.weed_ex >= 20, "weed_ex apply failed")
            return "phase1_ok:" .. info.crop_id .. ":" .. tostring(aw.status.weed_ex)
            """,
            wheatId, wheatId,
            p1.x(), p1.y(), p1.z(),
            p2.x(), p2.y(), p2.z(),
            crossPos.x(), crossPos.y(), crossPos.z());

        receipt.set(null);
        ServerPrograms.launch(body, "cropsnh-selfcheck-1", code, NOOP_TRANSPORT, receipt::set);
    }

    private static void setupAndLaunchPhase2(MinecraftServer server) {
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] CropsNH entering phase2 (redaction + side-channel check)");
        // 核验 weedEX 耐久真的扣减了 2 点
        int weedSlot = CropsNHLookups.findWeedExSlot(body.inventory);
        if (weedSlot < 0 || body.inventory.mainInventory[weedSlot].getItemDamage() < weedExDamageBefore + 2) {
            throw new AssertionError("weedEX durability did not decrease by 2 after phase1");
        }

        // 预先在 weedPos / sickPos / emptyBagPos 铺设真实作物架
        placeRawStick(weedPos, false);
        placeRawStick(sickPos, false);
        placeRawStick(emptyBagPos, false);

        // 生成真实杂草
        TileEntityCropSticks weedTe = getCropTe(weedPos);
        weedTe.spawnWeed();
        if (!weedTe.hasWeed()) {
            throw new AssertionError("failed to spawn real weed at " + weedPos);
        }

        // 种植小麦并触发真实生病
        TileEntityCropSticks sickTe = getCropTe(sickPos);
        sickTe.plantSeed(new SeedData(CropsNHCrops.Wheat, new SeedStats((byte) 1, (byte) 1, (byte) 1, true)));
        for (int i = 0; i < 200 && !sickTe.isSick(); i++) {
            sickTe.transferDisease();
        }
        if (!sickTe.isSick()) {
            throw new AssertionError("failed to trigger sickness via transferDisease() at " + sickPos);
        }

        // 驱动 p1 / p2 成熟并在 crossPos 触发真实 attemptBreeding() 产出未分析新苗
        TileEntityCropSticks te1 = getCropTe(p1);
        TileEntityCropSticks te2 = getCropTe(p2);
        TileEntityCropSticks crossTe = getCropTe(crossPos);
        te1.setGrowthProgress(te1.getSeed().getCrop().getGrowthDuration());
        te2.setGrowthProgress(te2.getSeed().getCrop().getGrowthDuration());
        // 临时清零 crossPos weedEX 防止杂草消耗影响正常繁殖触发；最多 2000 次 tick
        for (int i = 0; i < 2000; i++) {
            if (crossTe.hasCrop() && !crossTe.hasWeed() && !crossTe.getSeed().getStats().isAnalyzed()) {
                break;
            }
            if (crossTe.hasCrop()) {
                crossTe.clear();
            }
            crossTe.setCrossCrop(true);
            te1.setGrowthProgress(te1.getSeed().getCrop().getGrowthDuration());
            te2.setGrowthProgress(te2.getSeed().getCrop().getGrowthDuration());
            te1.addFertilizer(50, 100, 100, false);
            te2.addFertilizer(50, 100, 100, false);
            crossTe.onGrowthTick();
        }
        if (!crossTe.hasCrop() || crossTe.hasWeed() || crossTe.getSeed().getStats().isAnalyzed()) {
            throw new AssertionError("failed to produce a real unanalyzed sprout via onGrowthTick()");
        }
        crossResultId = crossTe.getSeed().getCrop().getId();

        // 放入 1 颗未分析 genericSeed（内含胡萝卜），并清空背包里的普通胡萝卜用于防侧信道检验
        body.inventory.mainInventory[7] = null;
        ItemStack unanalyzedBag = CropsNHCrops.Carrot.getSeedItem(new SeedStats((byte) 7, (byte) 8, (byte) 9, false));
        body.inventory.mainInventory[8] = unanalyzedBag;

        // 暂存 plantLens，验证无透镜时 scan_lens 必须被拒绝
        int lensSlot = CropsNHLookups.findPlantLensSlot(body.inventory);
        stashedLens = body.inventory.mainInventory[lensSlot];
        body.inventory.mainInventory[lensSlot] = null;
        body.inventory.currentItem = 0;
        body.inventoryContainer.detectAndSendChanges();

        // 阶段 2A 先验证无透镜被拒 + 全面脱敏 + 背包侧信道拦截，再用真实透镜扫描（透镜归还在 phase2 前段执行完不现实，拆成先无透镜再在 phase3 归还扫描？不，直接用两步更清晰）
        // 为了在单段 Lua 中既测无透镜拒扫又测归还透镜扫描，把无透镜拒扫和脱敏检查放 phase2，把归还透镜扫描+除草+治病+收获+拔除放 phase3！
        String code = String.format(
            """
            local cross = {x = %d, y = %d, z = %d}
            local emptyBag = {x = %d, y = %d, z = %d}

            -- 1) 无透镜拒扫
            local okScan, errScan = pcall(cropsnh.scan_lens, cross)
            assert(not okScan, "scan_lens should fail without plantLens")

            -- 2) inspect / scan / minecraft.block 零泄密断言
            local st = cropsnh.inspect(cross)
            assert(st.has_crop and not st.weed and st.analyzed == false and st.needs_lens == true, "unexpected unanalyzed inspect state")
            assert(st.crop_id == nil and st.crop_name == nil and st.tier == nil, "inspect leaked species!")
            assert(st.growth == nil and st.gain == nil and st.resistance == nil, "inspect leaked stats!")
            assert(st.growth_progress == nil and st.growth_duration == nil and st.growth_percent == nil, "inspect leaked progress!")
            assert(st.failed_requirements == nil or #st.failed_requirements == 0, "inspect leaked failed_requirements!")

            local sc = cropsnh.scan({radius = 10, filter = "unanalyzed"})
            assert(sc.unanalyzed_count >= 1 and #sc.sticks >= 1, "scan(unanalyzed) missed sprout")
            for _, item in ipairs(sc.sticks) do
              assert(item.crop_id == nil and item.growth == nil, "scan leaked unanalyzed sprout!")
            end

            local blk = minecraft.block(cross)
            assert(blk.cropsnh_analyzed == false, "minecraft.block missing cropsnh_analyzed=false")
            assert(blk.cropsnh_crop_id == nil and blk.cropsnh_growth == nil and blk.cropsnh_growth_percent == nil, "minecraft.block leaked hidden genes!")

            -- 3) 背包未分析种袋零泄密断言
            local sawBag = false
            for _, it in ipairs(minecraft.items()) do
              if it.item == "cropsnh:genericSeed" then
                sawBag = true
                assert(it.cropsnh_analyzed == false, "genericSeed should be unanalyzed")
                assert(it.cropsnh_crop_id == nil and it.cropsnh_growth == nil and it.cropsnh_gain == nil and it.cropsnh_resistance == nil, "inventory leaked unanalyzed seed!")
              end
            end
            assert(sawBag, "unanalyzed genericSeed missing from minecraft.items()")

            -- 4) 防侧信道选种：按 crop=carrot 绝不可匹配未分析胡萝卜种袋
            local okPeek, _ = pcall(cropsnh.plant, emptyBag, {crop = "%s"})
            assert(not okPeek, "plant(crop=carrot) side-channel leaked unanalyzed bag!")

            -- 5) 显式 unanalyzed=true 允许种下待透镜扫描
            local plantedBag = cropsnh.plant(emptyBag, {unanalyzed = true})
            assert(plantedBag.status and plantedBag.status.has_crop and plantedBag.status.analyzed == false, "plant(unanalyzed=true) failed")
            return "phase2_redaction_ok"
            """,
            crossPos.x(), crossPos.y(), crossPos.z(),
            emptyBagPos.x(), emptyBagPos.y(), emptyBagPos.z(),
            carrotId);

        receipt.set(null);
        ServerPrograms.launch(body, "cropsnh-selfcheck-2", code, NOOP_TRANSPORT, receipt::set);
    }

    private static void setupAndLaunchPhase3(MinecraftServer server) {
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] CropsNH entering phase3 (lens + weed + cure + harvest + uproot)");
        // 归还 plantLens
        body.inventory.mainInventory[1] = stashedLens;
        stashedLens = null;
        // 给 p1 换一株高抗性已分析小麦并设满成熟，确保强化铲收获稳定
        TileEntityCropSticks te1 = getCropTe(p1);
        te1.plantSeed(new SeedData(CropsNHCrops.Wheat, new SeedStats((byte) 5, (byte) 5, (byte) 15, true)));
        te1.setGrowthProgress(te1.getSeed().getCrop().getGrowthDuration());
        te1.addFertilizer(50, 100, 100, false);
        body.inventoryContainer.detectAndSendChanges();

        String code = String.format(
            """
            local cross = {x = %d, y = %d, z = %d}
            local emptyBag = {x = %d, y = %d, z = %d}
            local weed = {x = %d, y = %d, z = %d}
            local sick = {x = %d, y = %d, z = %d}
            local p1 = {x = %d, y = %d, z = %d}

            -- 1) 持透镜扫描两株未分析作物
            local sl1 = cropsnh.scan_lens(cross)
            assert(sl1.status.analyzed == true and sl1.status.crop_id ~= nil and sl1.status.growth ~= nil, "scan_lens cross failed")
            assert(sl1.lens_lines and #sl1.lens_lines >= 1, "scan_lens returned empty lens_lines")

            local sl2 = cropsnh.scan_lens(emptyBag)
            assert(sl2.status.analyzed == true and sl2.status.crop_id == "%s" and sl2.status.growth == 7 and sl2.status.gain == 8 and sl2.status.resistance == 9, "scan_lens emptyBag mismatch")

            -- 2) 除草保留作物架
            local wd = cropsnh.weed(weed)
            assert(wd.status and not wd.status.weed and not wd.status.has_crop, "weed clear failed")

            -- 3) 治病消耗 plantCure 耐久
            local cu = cropsnh.apply(sick, "cure")
            assert(cu.applied == 1 and cu.status and not cu.status.sick, "cure failed")

            -- 4) 强化铲收获成熟作物
            local hv = cropsnh.harvest(p1)
            assert(hv.status and hv.status.has_crop and hv.status.growth_progress == 0, "harvest failed")
            assert(hv.tool_used and string.find(hv.tool_used, "reinforcedSpade", 1, true) ~= nil, "harvest did not prefer reinforcedSpade: " .. tostring(hv.tool_used))

            -- 5) 安全左键拔除保留单作物架方块
            local up = cropsnh.uproot(cross)
            assert(up.status and not up.status.has_crop and not up.status.cross_crop, "uproot failed")
            return "phase3_ok:" .. sl1.status.crop_id .. ":" .. hv.tool_used
            """,
            crossPos.x(), crossPos.y(), crossPos.z(),
            emptyBagPos.x(), emptyBagPos.y(), emptyBagPos.z(),
            weedPos.x(), weedPos.y(), weedPos.z(),
            sickPos.x(), sickPos.y(), sickPos.z(),
            p1.x(), p1.y(), p1.z(),
            carrotId);

        receipt.set(null);
        ServerPrograms.launch(body, "cropsnh-selfcheck-3", code, NOOP_TRANSPORT, receipt::set);
    }

    private static void cleanup(MinecraftServer server) {
        if (world != null) {
            // 校验 plantCure 耐久扣减与 crossPos 方块仍为 BlockCropSticks（仅在未失败时断言）
            if (failure.get() == null) {
                int cureSlot = body != null ? CropsNHLookups.findPlantCureSlot(body.inventory) : -1;
                if (cureSlot < 0 || body.inventory.mainInventory[cureSlot].getItemDamage() < plantCureDamageBefore + 1) {
                    failure.compareAndSet(null, new AssertionError("plantCure durability did not decrease by 1"));
                }
                if (crossPos != null && world.getBlock(crossPos.x(), crossPos.y(), crossPos.z()) != CropsNHBlocks.blockCropSticks) {
                    failure.compareAndSet(null, new AssertionError("uproot broke the BlockCropSticks block itself!"));
                }
                if (weedPos != null && world.getBlock(weedPos.x(), weedPos.y(), weedPos.z()) != CropsNHBlocks.blockCropSticks) {
                    failure.compareAndSet(null, new AssertionError("weed broke the BlockCropSticks block itself!"));
                }
            }

            if (body != null && server != null) {
                CompanionFactory.despawn(server, body);
                body = null;
            }

            // 清除测试区掉落物
            AxisAlignedBB box = AxisAlignedBB.getBoundingBox(
                originX - 5, originY - 3, originZ - 5,
                originX + 5, originY + 5, originZ + 5);
            @SuppressWarnings("unchecked")
            List<EntityItem> items = world.getEntitiesWithinAABB(EntityItem.class, box);
            for (EntityItem ei : items) {
                ei.setDead();
            }

            // 逆序还原方块
            for (int i = savedBlocks.size() - 1; i >= 0; i--) {
                SavedBlock sb = savedBlocks.get(i);
                world.setBlock(sb.x(), sb.y(), sb.z(), sb.block(), sb.meta(), 2);
            }
            savedBlocks.clear();
        }
        if (failure.get() == null) {
            NumenMod.LOG.info(
                "[NUMEN-CLIENT-POC] CropsNH plugin verified (wheat={}, crossSprout={}, weedExUsed=2, plantCureUsed=1, redaction=strict, uprootPreserved=true, {})",
                wheatId,
                crossResultId,
                summary.get());
        }
    }

    private static void placeRawStick(BlockPos pos, boolean cross) {
        world.setBlock(pos.x(), pos.y(), pos.z(), CropsNHBlocks.blockCropSticks, 0, 3);
        TileEntityCropSticks te = getCropTe(pos);
        if (cross) {
            te.setCrossCrop(true);
        }
    }

    private static TileEntityCropSticks getCropTe(BlockPos pos) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof TileEntityCropSticks cropTe)) {
            throw new AssertionError("expected TileEntityCropSticks at " + pos + ", got " + te);
        }
        return cropTe;
    }

    private static void assertLuaOk(String label, String rawReceipt) {
        JsonObject json = JsonParser.parseString(rawReceipt).getAsJsonObject();
        boolean ok = json.has("success") && json.get("success").getAsBoolean();
        String msg = json.has("message") ? json.get("message").getAsString() : rawReceipt;
        if (!ok) {
            throw new AssertionError("CropsNH self-check " + label + " Lua failed: " + rawReceipt);
        }
        summary.set(msg);
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] CropsNH {} OK: {}", label, msg);
    }
}
