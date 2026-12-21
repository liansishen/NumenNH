package com.liansishen.numen.plugins.tconstruct;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.FluidStack;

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

import tconstruct.smeltery.TinkerSmeltery;
import tconstruct.smeltery.logic.FaucetLogic;
import tconstruct.smeltery.logic.SmelteryLogic;

/**
 * TConstruct 实机端到端自检器：仅在 {@code ClientPocRunner} 的 {@code autocheck} 模式下调用。
 * 搭建真实 3×3 内腔冶炼炉并使用真实生存模式 {@link NumenPlayer} 验证燃料灌装、投料/取料、多流体切换、放模浇筑金/铁锭与铁块、保模取件。
 */
public final class TConstructSelfCheck {

    private static final long PHASE_TIMEOUT_MS = 90_000L;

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

    private static final List<SavedBlock> savedBlocks = new ArrayList<>();
    private static WorldServer world;
    private static BlockPos ctrlPos;
    private static BlockPos tankPos;
    private static BlockPos tablePos;
    private static BlockPos basinPos;
    private static UUID companionUuid;
    private static UUID ownerUuid;
    private static NumenPlayer body;

    private TConstructSelfCheck() {}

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
            throw new AssertionError("TConstruct self-check failed", err);
        }
        if (System.currentTimeMillis() - phaseStartMs > PHASE_TIMEOUT_MS) {
            throw new AssertionError("TConstruct self-check timed out in phase " + phase);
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
        ownerUuid = UUID.randomUUID();
        if (!server.getConfigurationManager().playerEntityList.isEmpty()) {
            Object p = server.getConfigurationManager().playerEntityList.get(0);
            if (p instanceof net.minecraft.entity.player.EntityPlayerMP mp) {
                ownerUuid = mp.getUniqueID();
            }
        }
        net.minecraft.util.ChunkCoordinates spawn = world.getSpawnPoint();
        int ox = spawn.posX + 12;
        int oy = 5; // 地面 y=3，底座与铸造台/盆 y=4，控制器与浇筑口 y=5
        int oz = spawn.posZ + 12;
        buildSmeltery(ox, oy, oz);

        // 预设适量熔融铁与熔融金以快速端到端验证流体排序与浇筑（不影响 MCP 零作弊实测）
        TileEntity cte = world.getTileEntity(ctrlPos.x(), ctrlPos.y(), ctrlPos.z());
        if (!(cte instanceof SmelteryLogic smeltery)) {
            throw new AssertionError("missing SmelteryLogic at " + ctrlPos);
        }
        smeltery.checkValidPlacement();
        if (!smeltery.validStructure) {
            throw new AssertionError("test smeltery failed to validate structure at " + ctrlPos);
        }
        if (TinkerSmeltery.moltenIronFluid == null || TinkerSmeltery.moltenGoldFluid == null) {
            throw new AssertionError("TConstruct molten iron/gold fluids missing");
        }
        smeltery.fill(new FluidStack(TinkerSmeltery.moltenIronFluid, 1440), true);
        smeltery.fill(new FluidStack(TinkerSmeltery.moltenGoldFluid, 288), true);
        smeltery.markDirty();
        world.markBlockForUpdate(ctrlPos.x(), ctrlPos.y(), ctrlPos.z());

        companionUuid = UUID.randomUUID();
        body = CompanionFactory.spawn(
            server,
            companionUuid,
            "tconstruct_check",
            ownerUuid,
            world,
            tablePos.x() + 0.5,
            4.0,
            tablePos.z() - 1.5);
        body.setGameType(net.minecraft.world.WorldSettings.GameType.SURVIVAL);
        PermissionStore perms = PermissionStore.of(server, ownerUuid);
        for (Verb v : Verb.values()) {
            perms.edit(companionUuid, new Edit.SetTier(v, Tier.ALLOW));
        }
        for (int i = 0; i < body.inventory.mainInventory.length; i++) {
            body.inventory.mainInventory[i] = null;
        }
        int s = 0;
        body.inventory.mainInventory[s++] = new ItemStack(Items.lava_bucket, 1);
        body.inventory.mainInventory[s++] = new ItemStack(TinkerSmeltery.metalPattern, 1, 0);
        body.inventory.mainInventory[s++] = new ItemStack(Items.iron_ingot, 2);
        body.inventory.currentItem = 0;
        body.inventoryContainer.detectAndSendChanges();
        NumenMod.LOG.info(
            "[NUMEN-CLIENT-POC] TConstruct arena ready (ctrl={}, tank={}, table={}, basin={}, valid={}, liquid={}/{})",
            ctrlPos, tankPos, tablePos, basinPos, smeltery.validStructure, smeltery.currentLiquid, smeltery.maxLiquid);
    }

    private static void saveAndSet(int x, int y, int z, Block block, int meta) {
        savedBlocks.add(new SavedBlock(x, y, z, world.getBlock(x, y, z), world.getBlockMetadata(x, y, z)));
        world.setBlock(x, y, z, block, meta, 3);
    }

    private static void buildSmeltery(int ox, int oy, int oz) {
        savedBlocks.clear();
        // 清理周边空间
        for (int y = oy - 1; y <= oy + 2; y++) {
            for (int x = ox - 3; x <= ox + 3; x++) {
                for (int z = oz - 5; z <= oz + 3; z++) {
                    saveAndSet(x, y, z, Blocks.air, 0);
                }
            }
        }
        // 底座 3x3 焦黑砖（y = oy - 1）
        for (int x = ox - 1; x <= ox + 1; x++) {
            for (int z = oz - 1; z <= oz + 1; z++) {
                saveAndSet(x, oy - 1, z, TinkerSmeltery.smeltery, 2);
            }
        }
        // 2 层四面墙体（不含四角）
        for (int y = oy; y <= oy + 1; y++) {
            for (int i = -1; i <= 1; i++) {
                saveAndSet(ox + i, y, oz - 2, TinkerSmeltery.smeltery, 2);
                saveAndSet(ox + i, y, oz + 2, TinkerSmeltery.smeltery, 2);
                saveAndSet(ox - 2, y, oz + i, TinkerSmeltery.smeltery, 2);
                saveAndSet(ox + 2, y, oz + i, TinkerSmeltery.smeltery, 2);
            }
        }
        // 北面居中控制器（SmelteryLogic.setDirection(int) 为空实现，yaw=0 对应 dir=2 朝炉腔 z+1）
        ctrlPos = new BlockPos(ox, oy, oz - 2);
        world.setBlock(ctrlPos.x(), ctrlPos.y(), ctrlPos.z(), TinkerSmeltery.smeltery, 0, 3);
        if (world.getTileEntity(ctrlPos.x(), ctrlPos.y(), ctrlPos.z()) instanceof SmelteryLogic sl) {
            sl.setDirection(0.0f, 0.0f, null);
        }
        // 西墙熔岩储罐
        tankPos = new BlockPos(ox - 2, oy, oz);
        world.setBlock(tankPos.x(), tankPos.y(), tankPos.z(), TinkerSmeltery.lavaTank, 0, 3);
        // 北墙两侧排液口 + 浇筑口 + 铸造台 / 铸造盆
        int drainLeftX = ox - 1;
        int drainRightX = ox + 1;
        world.setBlock(drainLeftX, oy, oz - 2, TinkerSmeltery.smeltery, 1, 3);
        world.setBlock(drainRightX, oy, oz - 2, TinkerSmeltery.smeltery, 1, 3);

        world.setBlock(drainLeftX, oy, oz - 3, TinkerSmeltery.searedBlock, 1, 3);
        if (world.getTileEntity(drainLeftX, oy, oz - 3) instanceof FaucetLogic fl) {
            fl.setDirection(2);
        }
        world.setBlock(drainRightX, oy, oz - 3, TinkerSmeltery.searedBlock, 1, 3);
        if (world.getTileEntity(drainRightX, oy, oz - 3) instanceof FaucetLogic fr) {
            fr.setDirection(2);
        }

        tablePos = new BlockPos(drainLeftX, oy - 1, oz - 3);
        basinPos = new BlockPos(drainRightX, oy - 1, oz - 3);
        world.setBlock(tablePos.x(), tablePos.y(), tablePos.z(), TinkerSmeltery.searedBlock, 0, 3);
        world.setBlock(basinPos.x(), basinPos.y(), basinPos.z(), TinkerSmeltery.searedBlock, 2, 3);
    }

    private static String posLua(BlockPos p) {
        return "{x=" + p.x() + ",y=" + p.y() + ",z=" + p.z() + "}";
    }

    private static void launchPhase1() {
        String script = """
            local ctrl = %s
            local tank = %s
            local scan = tconstruct.scan_smelteries({radius = 24})
            assert(scan.total >= 1, "scan_smelteries found none")
            local st = tconstruct.inspect_smeltery(ctrl)
            assert(st.valid, "smeltery invalid")
            assert(#st.fluids == 2, "expected 2 molten fluids, got " .. #st.fluids)
            assert(#st.tanks >= 1 and #st.drains == 2 and #st.faucets == 2, "unexpected attached component counts")

            local recipes = tconstruct.casting_recipes({fluid = "iron", kind = "table", limit = 10})
            assert(#recipes >= 1, "no iron table casting recipes")
            local melting = tconstruct.melting_info("iron_ingot", {limit = 5})
            assert(#melting >= 1, "no iron_ingot melting info")
            local alloys = tconstruct.alloys({limit = 10})
            assert(#alloys >= 1, "no alloy recipes")

            local fRes = tconstruct.fill_fuel(tank, "minecraft:lava_bucket", {count = 1})
            assert(fRes.accepted and fRes.amount == 1000, "fill_fuel failed: " .. tostring(fRes.amount))

            local sRes = tconstruct.smelt(ctrl, "minecraft:iron_ingot", {count = 2})
            assert(sRes.moved == 2, "smelt inserted " .. tostring(sRes.moved))
            local tRes = tconstruct.take_smeltery_items(ctrl, {item = "minecraft:iron_ingot", count = 2})
            assert(tRes.moved == 2, "take_smeltery_items moved " .. tostring(tRes.moved))

            local selGold = tconstruct.select_fluid(ctrl, "gold.molten")
            assert(selGold.selected_fluid == "gold.molten", "expected gold selected, got " .. tostring(selGold.selected_fluid))
            local selIron = tconstruct.select_fluid(ctrl, "iron")
            assert(selIron.selected_fluid == "iron.molten", "expected iron selected, got " .. tostring(selIron.selected_fluid))
            return "phase1_ok"
            """.formatted(posLua(ctrlPos), posLua(tankPos));

        receipt.set(null);
        ServerPrograms.launch(
            body,
            "tconstruct-selfcheck-1",
            script,
            NOOP_TRANSPORT,
            receipt::set);
    }

    private static void launchPhase2() {
        String script = """
            local tablePos = %s
            local basinPos = %s

            local pc = tconstruct.put_cast(tablePos, "TConstruct:metalPattern@0")
            assert(pc.accepted and pc.casting.cast_item == "TConstruct:metalPattern@0", "put_cast failed: " .. tostring(pc.casting.cast_item))

            local pg = tconstruct.pour(tablePos, {fluid = "gold.molten", wait_done = true})
            assert(pg.accepted and pg.fluid_id == "gold.molten", "pour gold failed")
            local tg = tconstruct.take_casting(tablePos, {kind = "output"})
            assert(tg.accepted and tg.casting.cast_item == "TConstruct:metalPattern@0", "cast was not preserved after taking gold ingot")

            local pi = tconstruct.pour(tablePos, {fluid = "iron.molten", wait_done = true})
            assert(pi.accepted and pi.fluid_id == "iron.molten", "pour iron ingot failed")
            local ti = tconstruct.take_casting(tablePos, {kind = "output"})
            assert(ti.accepted and ti.casting.cast_item == "TConstruct:metalPattern@0", "cast was not preserved after taking iron ingot")

            local pb = tconstruct.pour(basinPos, {fluid = "iron.molten", wait_done = true})
            assert(pb.accepted and pb.fluid_id == "iron.molten", "pour iron block failed")
            local tb = tconstruct.take_casting(basinPos, {kind = "output"})
            assert(tb.accepted, "take iron block failed")

            local g = minecraft.count("minecraft:gold_ingot")
            local b = minecraft.count("minecraft:iron_block")
            local i = minecraft.count("minecraft:iron_ingot")
            assert(g >= 1 and b >= 1 and i >= 3, "unexpected outputs g=" .. g .. " b=" .. b .. " i=" .. i)
            return "phase2_ok:g=" .. g .. ",i=" .. i .. ",b=" .. b
            """.formatted(posLua(tablePos), posLua(basinPos));

        receipt.set(null);
        ServerPrograms.launch(
            body,
            "tconstruct-selfcheck-2",
            script,
            NOOP_TRANSPORT,
            receipt::set);
    }

    private static void verifyFinalAndCleanup(MinecraftServer server) {
        int gold = countItem(body.inventory.mainInventory, Items.gold_ingot);
        int iron = countItem(body.inventory.mainInventory, Items.iron_ingot);
        int block = countItem(body.inventory.mainInventory, net.minecraft.item.Item.getItemFromBlock(Blocks.iron_block));
        int buckets = countItem(body.inventory.mainInventory, Items.bucket);
        if (gold < 1 || iron < 3 || block < 1 || buckets < 1) {
            throw new AssertionError("TConstruct final inventory mismatch: gold=" + gold + " iron=" + iron + " block=" + block + " bucket=" + buckets);
        }
        String msg = "gold=" + gold + ", iron=" + iron + ", ironBlock=" + block + ", emptyBucket=" + buckets;
        summary.set(msg);

        if (body != null) {
            server.getConfigurationManager().playerLoggedOut(body);
            body = null;
        }
        for (int i = savedBlocks.size() - 1; i >= 0; i--) {
            SavedBlock sb = savedBlocks.get(i);
            world.setBlock(sb.x, sb.y, sb.z, sb.block, sb.meta, 2);
        }
        savedBlocks.clear();
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] TConstruct plugin verified ({})", msg);
    }

    private static void assertLuaOk(String tag, String replyJson) {
        JsonObject obj = JsonParser.parseString(replyJson).getAsJsonObject();
        boolean ok = obj.has("success") && obj.get("success").getAsBoolean();
        String msg = obj.has("message") ? obj.get("message").getAsString() : replyJson;
        if (!ok) {
            throw new AssertionError("TConstruct self-check " + tag + " Lua failed: " + replyJson);
        }
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] TConstruct {} OK: {}", tag, msg);
    }

    private static int countItem(ItemStack[] inv, net.minecraft.item.Item item) {
        int total = 0;
        for (ItemStack s : inv) {
            if (s != null && s.getItem() == item) {
                total += s.stackSize;
            }
        }
        return total;
    }
}
