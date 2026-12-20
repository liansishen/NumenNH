package com.liansishen.numen.poc;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.WorldServer;

import com.liansishen.lua.LuaSandbox;
import com.liansishen.numen.NumenMod;
import com.liansishen.numen.api.agent.request.SystemPromptComposer;
import com.liansishen.numen.api.agent.tool.TodoTool;
import com.liansishen.numen.api.agent.tool.ToolRegistry;
import com.liansishen.numen.api.ai.AiLog;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.ServerMainThread;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.compat.net.ByteBufCodecs;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.db.sqlite.SqliteBackend;
import com.liansishen.numen.api.entity.BlockWriter;
import com.liansishen.numen.api.entity.CompanionFactory;
import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.entity.Companions;
import com.liansishen.numen.api.entity.Controls;
import com.liansishen.numen.api.entity.Harvest;
import com.liansishen.numen.api.entity.Mouse;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.mcp.server.ExternalHost;
import com.liansishen.numen.api.network.Fragments;
import com.liansishen.numen.api.network.Wire;
import com.liansishen.numen.api.permission.PermissionStore;
import com.liansishen.numen.api.platform.Services;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.api.program.ServerPrograms;
import com.liansishen.numen.api.records.PeopleBook;
import com.liansishen.numen.api.records.RosterBook;
import com.liansishen.numen.api.scene.Scene;
import com.liansishen.numen.api.scene.SceneReader;
import com.liansishen.numen.api.scene.SceneReply;
import com.liansishen.numen.api.scene.SceneRequest;
import com.liansishen.numen.api.scene.SceneService;
import com.liansishen.numen.api.script.BuiltinModules;
import com.liansishen.numen.api.sdk.ApiDocs;
import com.liansishen.numen.api.seat.Catalog;
import com.liansishen.numen.api.seat.SeatState;
import com.liansishen.numen.api.task.reflex.ReflexRegistry;
import com.liansishen.numen.api.seat.ServerSeats;
import com.liansishen.numen.permission.Edit;
import com.liansishen.numen.permission.Tier;
import com.liansishen.numen.permission.Verb;
import com.liansishen.numen.script.ApiReply;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

import io.netty.buffer.ByteBuf;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * 阶段 0 运行时 PoC 自动自检器：仅在 {@code -Dnumen.poc.autocheck=true} 时触发。
 */
public final class NumenPocRunner {

    private static final int START_TICK = 20;
    private static final int WALK_TICKS = 10;
    private static final int MAX_DIG_TICKS = 40;
    private static final int MAX_LUA_TICKS = 60;
    private static final double MIN_WALK_DISTANCE = 0.1D;

    private enum State {
        IDLE,
        WALKING,
        DIGGING,
        LUA_PROGRAM,
        COMMON_LUA,
        COMMON_WALK,
        DONE
    }

    private final boolean enabled = Boolean.getBoolean("numen.poc.autocheck");
    private State state = State.IDLE;
    private int ticks;
    private int walkRemaining;
    private int digTicks;
    private int luaTicks;
    private final AtomicReference<String> luaReceipt = new AtomicReference<>();
    private final CommonPocSuite.LuaE2ECheck commonLua = new CommonPocSuite.LuaE2ECheck();
    private final CommonPocSuite.MoveDetourCheck commonWalk = new CommonPocSuite.MoveDetourCheck();

    private UUID companionUuid;
    private UUID ownerUuid;
    private NumenPlayer activeBody;
    private double startX;
    private double startY;
    private double startZ;
    private BlockPos digTarget;
    private Harvest.Ledger harvestLedger;

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!this.enabled || event.phase != TickEvent.Phase.END || this.state == State.DONE) {
            return;
        }
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || server.isServerStopped()) {
            return;
        }

        this.ticks++;
        try {
            if (this.state == State.IDLE && this.ticks >= START_TICK) {
                runStartupChecksAndSpawn(server);
                this.state = State.WALKING;
                this.walkRemaining = WALK_TICKS;
            } else if (this.state == State.WALKING) {
                this.walkRemaining--;
                if (this.walkRemaining <= 0) {
                    beginDigCheck(server);
                    this.state = State.DIGGING;
                    this.digTicks = 0;
                }
            } else if (this.state == State.DIGGING) {
                if (stepDigCheck(server)) {
                    beginLuaProgramCheck();
                    this.state = State.LUA_PROGRAM;
                    this.luaTicks = 0;
                }
            } else if (this.state == State.LUA_PROGRAM) {
                if (stepLuaProgramCheck()) {
                    CommonPocSuite.verifyRegistryAndBlockSearch(server, this.activeBody);
                    this.commonLua.start(this.activeBody);
                    this.state = State.COMMON_LUA;
                }
            } else if (this.state == State.COMMON_LUA) {
                if (this.commonLua.step()) {
                    this.commonWalk.start(server, this.activeBody);
                    this.state = State.COMMON_WALK;
                }
            } else if (this.state == State.COMMON_WALK) {
                if (this.commonWalk.step(this.activeBody)) {
                    runFinalChecksAndShutdown(server);
                    this.state = State.DONE;
                }
            }
        } catch (Throwable t) {
            this.state = State.DONE;
            NumenMod.LOG.error("[NUMEN-POC] FAILED", t);
            cleanupQuietly(server);
            FMLCommonHandler.instance().exitJava(1, true);
        }
    }

    private void runStartupChecksAndSpawn(MinecraftServer server) throws Exception {
        WorldServer overworld = server.worldServerForDimension(0);
        if (overworld == null) {
            throw new IllegalStateException("Overworld (dim 0) is null");
        }

        checkGsonAndLogging();
        checkServicesLoaded();
        checkWorldDatabaseReady(server);
        checkMainThreadAndFragments(server);
        checkSqliteAndRecords(overworld);
        checkLuaVirtualThread();

        this.companionUuid = UUID.randomUUID();
        this.ownerUuid = UUID.randomUUID();
        SpawnSpot spot = findOpenSpot(overworld);
        overworld.theChunkProviderServer.loadChunk(((int) Math.floor(spot.x)) >> 4, ((int) Math.floor(spot.z)) >> 4);

        NumenPlayer body = CompanionFactory
            .spawn(server, this.companionUuid, "NumenPoc", this.ownerUuid, overworld, spot.x, spot.y, spot.z);
        this.activeBody = body;

        if (!server.getConfigurationManager().playerEntityList.contains(body)) {
            throw new AssertionError("Spawned NumenPlayer is not in playerEntityList");
        }
        if (NumenPlayer.findByUuid(server, this.companionUuid) != body) {
            throw new AssertionError("NumenPlayer.findByUuid did not return spawned body");
        }

        body.rotationYaw = spot.yaw;
        body.rotationYawHead = spot.yaw;
        body.prevRotationYaw = spot.yaw;
        body.prevRotationYawHead = spot.yaw;
        body.rotationPitch = 0.0F;
        body.prevRotationPitch = 0.0F;
        body.playerNetServerHandler.setPlayerLocation(spot.x, spot.y, spot.z, spot.yaw, 0.0F);
        body.controls().press(Controls.Key.FORWARD);

        this.startX = body.posX;
        this.startY = body.posY;
        this.startZ = body.posZ;
        NumenMod.LOG.info(
            "[NUMEN-POC] Spawned NumenPlayer {} at ({}, {}, {}), yaw={}, walking {} ticks",
            this.companionUuid,
            this.startX,
            this.startY,
            this.startZ,
            spot.yaw,
            WALK_TICKS);
    }

    private void beginDigCheck(MinecraftServer server) {
        NumenPlayer body = this.activeBody;
        if (body == null) {
            throw new AssertionError("activeBody is null during post-walk verification");
        }
        body.controls().releaseAll();

        double dx = body.posX - this.startX;
        double dz = body.posZ - this.startZ;
        double distance = Math.hypot(dx, dz);
        NumenMod.LOG.info(
            "[NUMEN-POC] Walk finished at ({}, {}, {}), horizontal distance={}",
            body.posX,
            body.posY,
            body.posZ,
            distance);
        if (distance <= MIN_WALK_DISTANCE) {
            throw new AssertionError(
                "Expected horizontal displacement > " + MIN_WALK_DISTANCE + ", got " + distance);
        }

        double rad = Math.toRadians(body.rotationYaw);
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        this.digTarget = BlockPos.of(body.posX + fx * 2.0, body.posY + 0.5, body.posZ + fz * 2.0);
        BlockPos feetPos = BlockPos.of(body.posX, body.posY, body.posZ);
        if (this.digTarget.equals(feetPos) || this.digTarget.equals(feetPos.above())) {
            this.digTarget = BlockPos.of(body.posX + fx * 3.0, body.posY + 0.5, body.posZ + fz * 3.0);
        }

        WorldServer world = body.getServerForPlayer();
        BlockWriter.Write writeRes = body.writer()
            .write(this.digTarget, BlockState17.of(Blocks.dirt, 0), new ItemStack(Blocks.dirt));
        if (!(writeRes instanceof BlockWriter.Write.Written)) {
            throw new AssertionError("BlockWriter.write failed: " + writeRes);
        }
        if (!BlockState17.of(world, this.digTarget).is(Blocks.dirt)) {
            throw new AssertionError("Expected Blocks.dirt at " + this.digTarget + " after BlockWriter.write");
        }

        body.inventory.mainInventory[0] = new ItemStack(Items.iron_shovel);
        body.inventory.currentItem = 0;
        body.look().at(this.digTarget.center());

        PermissionStore permStore = PermissionStore.of(server, this.ownerUuid);
        permStore.edit(this.companionUuid, new Edit.SetTier(Verb.BREAK, Tier.DENY));
        Mouse.Strike blocked = body.mouse().dig(this.digTarget);
        if (!(blocked instanceof Mouse.Strike.Refused refused)
            || !(refused.reason() instanceof Mouse.Refusal.Denied)) {
            throw new AssertionError("Expected Mouse.Strike.Refused(Denied) under Verb.BREAK=DENY, got " + blocked);
        }
        NumenMod.LOG.info("[NUMEN-POC] Permission DENY gate blocked Mouse.dig OK");
        permStore.edit(this.companionUuid, new Edit.SetTier(Verb.BREAK, Tier.ALLOW));

        this.harvestLedger = body.harvest().open();
        NumenMod.LOG.info("[NUMEN-POC] BlockWriter placed dirt at {}, starting Mouse.dig()", this.digTarget);
    }

    private boolean stepDigCheck(MinecraftServer server) {
        NumenPlayer body = this.activeBody;
        if (body == null) {
            throw new AssertionError("activeBody is null during dig check");
        }
        this.digTicks++;
        Mouse.Strike strike = body.mouse().dig(this.digTarget);
        if (strike instanceof Mouse.Strike.Broke) {
            WorldServer world = body.getServerForPlayer();
            if (!BlockState17.of(world, this.digTarget).isAir()) {
                throw new AssertionError("Expected air at " + this.digTarget + " after Strike.Broke");
            }
            List<Harvest.Drop> drops = this.harvestLedger.drops();
            this.harvestLedger.close();
            this.harvestLedger = null;
            Item dirtItem = Item.getItemFromBlock(Blocks.dirt);
            boolean sawDirt = drops.stream().anyMatch(d -> d.item() == dirtItem && d.count() >= 1);
            if (!sawDirt) {
                throw new AssertionError(
                    "Harvest.Ledger did not capture dirt drop (mixin hook issue?); drops=" + drops);
            }
            NumenMod.LOG.info(
                "[NUMEN-POC] Mouse.dig + Harvest mixins OK in {} ticks (drops={})",
                this.digTicks,
                drops.size());
            return true;
        }
        if (strike instanceof Mouse.Strike.Refused || strike instanceof Mouse.Strike.Missed) {
            throw new AssertionError("Mouse.dig unexpectedly ended with " + strike + " at tick " + this.digTicks);
        }
        if (this.digTicks >= MAX_DIG_TICKS) {
            throw new AssertionError("Mouse.dig timed out after " + MAX_DIG_TICKS + " ticks at " + this.digTarget);
        }
        return false;
    }

    private void beginLuaProgramCheck() {
        NumenPlayer body = this.activeBody;
        if (body == null) {
            throw new AssertionError("activeBody is null during lua program check");
        }
        this.luaReceipt.set(null);
        String code = """
            local p = numen.geometry.pos(10, 64, -5)
            local perms = numen.permissions()
            local breakTier = "missing"
            for _, row in ipairs(perms.verbs) do
              if row.verb == "break" then
                breakTier = row.tier
              end
            end
            return "ok:" .. p.x .. "," .. p.y .. "," .. p.z .. ":" .. breakTier
            """;
        ClientTransport noopTransport = new ClientTransport() {

            @Override
            public void request(Request request, java.util.function.Consumer<String> done) {
                done.accept(ApiReply.error(ErrorKind.FAILED, "no client in poc", null, null).toString());
            }

            @Override
            public void cancel(String callId) {}
        };
        ServerPrograms.launch(body, "poc-lua", code, noopTransport, this.luaReceipt::set);
    }

    private boolean stepLuaProgramCheck() {
        this.luaTicks++;
        String receipt = this.luaReceipt.get();
        if (receipt != null) {
            JsonObject json = JsonParser.parseString(receipt).getAsJsonObject();
            boolean success = json.has("success") && json.get("success").getAsBoolean();
            String message = json.has("message") ? json.get("message").getAsString() : "";
            if (!success || !message.contains("ok:10,64,-5:allow")) {
                throw new AssertionError("ServerPrograms PoC unexpected receipt: " + receipt);
            }
            NumenMod.LOG.info("[NUMEN-POC] ServerPrograms + geometry.lua + numen.permissions() OK");
            return true;
        }
        if (this.luaTicks >= MAX_LUA_TICKS) {
            throw new AssertionError("ServerPrograms PoC timed out after " + MAX_LUA_TICKS + " ticks");
        }
        return false;
    }

    private void runFinalChecksAndShutdown(MinecraftServer server) {
        NumenPlayer body = this.activeBody;
        if (body == null) {
            throw new AssertionError("activeBody is null during final checks");
        }

        CompanionRegistry registry = CompanionRegistry.get(server);
        CompanionRegistry.Entry regEntry = new CompanionRegistry.Entry(
            "NumenPoc",
            this.ownerUuid,
            body.dimension,
            BlockPos.of(body.posX, body.posY, body.posZ));
        registry.put(this.companionUuid, regEntry);
        CompanionRegistry.Entry readBack = registry.find(this.companionUuid);
        if (readBack == null || !"NumenPoc".equals(readBack.name()) || !this.ownerUuid.equals(readBack.owner())) {
            throw new AssertionError("CompanionRegistry round-trip mismatch: " + readBack);
        }
        registry.remove(this.companionUuid);
        NumenMod.LOG.info("[NUMEN-POC] CompanionRegistry R/W OK (worldId={})", registry.worldId());

        EntityPlayerMP respawned = server.getConfigurationManager().respawnPlayer(body, body.dimension, false);
        if (respawned == body) {
            throw new AssertionError("respawnPlayer returned the old body instance");
        }
        if (!(respawned instanceof NumenPlayer respawnedNumen)) {
            throw new AssertionError(
                "PlayerListRespawnMixin failed: expected NumenPlayer, got "
                    + (respawned == null ? "null" : respawned.getClass().getName()));
        }
        if (!this.ownerUuid.equals(respawnedNumen.getOwnerUuid())) {
            throw new AssertionError(
                "Owner UUID lost across respawn: expected " + this.ownerUuid + ", got " + respawnedNumen.getOwnerUuid());
        }
        if (respawnedNumen.fakeClient() == null || !respawnedNumen.fakeClient().isArrived()) {
            throw new AssertionError("FakeClient state was not migrated across respawn");
        }
        if (respawnedNumen.playerNetServerHandler == null
            || respawnedNumen.playerNetServerHandler.playerEntity != respawnedNumen) {
            throw new AssertionError("playerNetServerHandler.playerEntity was not rebound to respawned NumenPlayer");
        }
        this.activeBody = respawnedNumen;
        NumenMod.LOG.info("[NUMEN-POC] Mixin respawnPlayer check passed: {}", respawnedNumen.getClass().getName());

        checkPathingSnapshotAndSearch(server.worldServerForDimension(0), respawnedNumen);

        CompanionFactory.despawn(server, respawnedNumen);
        this.activeBody = null;
        if (server.getConfigurationManager().playerEntityList.contains(respawnedNumen)) {
            throw new AssertionError("Despawned NumenPlayer is still in playerEntityList");
        }
        if (NumenPlayer.findByUuid(server, this.companionUuid) != null) {
            throw new AssertionError("NumenPlayer.findByUuid still found despawned body");
        }

        checkServerSeatsSceneAndCompanions(server);
        checkCommonToolsAndMcpResources();

        NumenMod.LOG.info("[NUMEN-POC] ALL CHECKS PASSED");
        server.initiateShutdown();
    }

    private static void checkPathingSnapshotAndSearch(WorldServer overworld, NumenPlayer body) {
        PathingPocSuite.verify(overworld, body);
    }

    private static void checkCommonToolsAndMcpResources() {
        if (ToolRegistry.size() < 9 || ToolRegistry.resolve(TodoTool.NAME) == null) {
            throw new AssertionError("CommonClass.registerTools incomplete: size=" + ToolRegistry.size());
        }
        if (BuiltinModules.get("numen.geometry") == null) {
            throw new AssertionError("CommonClass.registerBundledContent did not load numen.geometry");
        }
        try (InputStream in = ExternalHost.class.getResourceAsStream("/numen_mcp_icon.png")) {
            if (in == null) {
                throw new AssertionError("Missing /numen_mcp_icon.png resource on classpath");
            }
            byte[] header = in.readNBytes(8);
            byte[] pngMagic = new byte[] { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };
            if (!Arrays.equals(header, pngMagic)) {
                throw new AssertionError("Invalid PNG header for /numen_mcp_icon.png");
            }
        } catch (Exception e) {
            throw new AssertionError("Failed reading /numen_mcp_icon.png", e);
        }
        String prompt = SystemPromptComposer.compose(
            "You are Poc.",
            new Catalog("poc", ApiDocs.namespaces(UUID.randomUUID()), ReflexRegistry.descriptions()),
            "");
        if (!prompt.contains("Lua API:") || !prompt.contains("You are Poc.")) {
            throw new AssertionError("SystemPromptComposer missing expected sections: " + prompt);
        }
        NumenMod.LOG.info("[NUMEN-POC] CommonClass tools, bundled modules & MCP resources OK");
    }

    private static void checkServerSeatsSceneAndCompanions(MinecraftServer server) {
        WorldServer overworld = server.worldServerForDimension(0);
        ChunkCoordinates spawn = overworld.getSpawnPoint();
        UUID pocOwner2 = UUID.randomUUID();
        Vec3d spawnPos = new Vec3d(spawn.posX + 0.5D, overworld.getTopSolidOrLiquidBlock(spawn.posX, spawn.posZ),
            spawn.posZ + 0.5D);
        NumenPlayer poc2 = Companions.summon(server, pocOwner2, "NumenPoc2", overworld, spawnPos);
        UUID poc2Id = poc2.getUniqueID();
        try {
            SeatState seatState = ServerSeats.state(poc2Id);
            String stateText = seatState == null ? "" : seatState.text();
            if (!stateText.contains("<runtime_state>") || !stateText.contains("<inventory>")
                || !stateText.contains("<now")) {
                throw new AssertionError("ServerSeats.state missing expected tags: " + stateText);
            }

            SceneReply reply = SceneService.answer(server, poc2Id, SceneRequest.parse(null, "behind", 8));
            if (!(reply instanceof SceneReply.Refused refused)
                || !refused.why().contains("owner is not in the world")) {
                throw new AssertionError("SceneService.answer expected owner-absent refusal, got: " + reply);
            }

            BlockPos center = BlockPos.of(poc2.posX, poc2.posY, poc2.posZ);
            SceneReader.Box box = SceneReader.box(overworld, center, 4)
                .orElseThrow(() -> new AssertionError("SceneReader.box returned empty"));
            Scene scene = SceneReader.read(overworld, null, poc2, box, center, new Scene.Focus.None());
            String encoded = Scene.encode(scene);
            Scene decoded = Scene.decode(encoded);
            if (decoded.dimensionId() != overworld.provider.dimensionId || decoded.sizeX() != scene.sizeX()
                || decoded.sizeY() != scene.sizeY() || decoded.sizeZ() != scene.sizeZ()) {
                throw new AssertionError("Scene round-trip mismatch in PoC: " + decoded);
            }

            Companions.offline(server, List.of(poc2Id));
            CompanionRegistry registry = CompanionRegistry.get(server);
            CompanionRegistry.Entry offlineEntry = registry.find(poc2Id);
            if (NumenPlayer.findByUuid(server, poc2Id) != null || offlineEntry == null
                || !offlineEntry.outside().isOutside()) {
                throw new AssertionError("Companions.offline did not mark outside & despawn: " + offlineEntry);
            }

            Companions.dismiss(server, pocOwner2, List.of(poc2Id));
            WorldDatabase.of(server).settle().get(10, TimeUnit.SECONDS);
            if (registry.find(poc2Id) != null) {
                throw new AssertionError("Companions.dismiss left roster entry in memory");
            }
            List<RosterBook.Row> rows = WorldDatabase.of(server).read(RosterBook::all).get(10, TimeUnit.SECONDS);
            if (rows.stream().anyMatch(r -> poc2Id.toString().equals(r.companion()))) {
                throw new AssertionError("Companions.dismiss left RosterBook row in SQLite");
            }
            NumenMod.LOG.info("[NUMEN-POC] ServerSeats + Scene + Companions/Forgetting OK");
        } catch (AssertionError e) {
            throw e;
        } catch (Exception e) {
            throw new AssertionError("checkServerSeatsSceneAndCompanions failed", e);
        }
    }

    private void cleanupQuietly(MinecraftServer server) {
        if (this.harvestLedger != null) {
            this.harvestLedger.close();
            this.harvestLedger = null;
        }
        if (this.activeBody != null) {
            try {
                CompanionFactory.despawn(server, this.activeBody);
            } catch (Throwable ignored) {}
            this.activeBody = null;
        }
    }

    static void checkServicesLoaded() {
        if (Services.platform() == null || Services.config() == null || Services.network() == null
            || Services.caps() == null || Services.permissions() == null || Services.boats() == null
            || Services.pairing() == null) {
            throw new AssertionError("One or more platform SPI services failed to load");
        }
        NumenMod.LOG.info(
            "[NUMEN-POC] All 7 platform SPI services loaded (platform={})",
            Services.platform().getPlatformName());
    }

    static void checkWorldDatabaseReady(MinecraftServer server) throws Exception {
        Database db = WorldDatabase.of(server);
        long now = System.currentTimeMillis();
        WorldDatabase.keep(db, "poc people record", tx -> PeopleBook.put(tx, "poc-person-1", "PocOwner", now));
        java.util.Map<String, String> names = db.read(r -> PeopleBook.names(r, List.of("poc-person-1")))
            .get(10, TimeUnit.SECONDS);
        if (!"PocOwner".equals(names.get("poc-person-1"))) {
            throw new AssertionError("WorldDatabase PeopleBook readback mismatch: " + names);
        }
        NumenMod.LOG.info("[NUMEN-POC] Production WorldDatabase (8 schemas) & keep() OK");
    }

    static void checkMainThreadAndFragments(MinecraftServer server) {
        AtomicBoolean ranOnMain = new AtomicBoolean(false);
        ServerMainThread.execute(server, () -> ranOnMain.set(ServerMainThread.isSameThread(server)));
        if (!ranOnMain.get()) {
            throw new AssertionError("ServerMainThread.execute did not run inline on server thread");
        }

        byte[] payloadBytes = new byte[120_000];
        for (int i = 0; i < payloadBytes.length; i++) {
            payloadBytes[i] = (byte) (i * 31 + 7);
        }
        PocFragmentPayload sent = new PocFragmentPayload(payloadBytes);
        PocFragmentPayload c2s = Fragments.crossed(Wire.TO_SERVER, PocFragmentPayload.CODEC, sent);
        PocFragmentPayload s2c = Fragments.crossed(Wire.TO_CLIENT, PocFragmentPayload.CODEC, sent);
        if (!Arrays.equals(payloadBytes, c2s.data()) || !Arrays.equals(payloadBytes, s2c.data())) {
            throw new AssertionError("Fragments.crossed 120KB round-trip mismatch");
        }
        NumenMod.LOG.info("[NUMEN-POC] ServerMainThread & 120KB bidirectional Fragments OK");
    }

    private record PocFragmentPayload(byte[] data) implements Payload, Wire.Fragmentable {

        static final PayloadType<PocFragmentPayload> TYPE = new PayloadType<>(
            new ResourceLocation("numen", "poc_fragment"));
        static final StreamCodec<ByteBuf, PocFragmentPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.byteArray(Wire.MESSAGE_BYTES),
            PocFragmentPayload::data,
            PocFragmentPayload::new);

        @Override
        public PayloadType<? extends Payload> type() {
            return TYPE;
        }
    }

    static void checkGsonAndLogging() {
        JsonObject shaded = JsonParser.parseString("{\"ok\":true,\"ver\":\"2.10\"}").getAsJsonObject();
        if (!shaded.get("ok").getAsBoolean()) {
            throw new AssertionError("Relocated Gson 2.10 failed to parse expected payload");
        }
        com.google.gson.JsonObject vanilla = new com.google.gson.JsonParser()
            .parse("{\"legacy\":true}")
            .getAsJsonObject();
        if (!vanilla.get("legacy").getAsBoolean()) {
            throw new AssertionError("Vanilla Gson 2.2.4 failed to parse expected payload");
        }
        if (AiLog.LOG == null || AiLog.LOG.getClass().getName().contains("NOP")) {
            throw new AssertionError("SLF4J bridge resolved to NOP logger: " + AiLog.LOG);
        }
        AiLog.LOG.info("[NUMEN-POC] Gson coexistence and SLF4J->Log4j2 bridge OK");
    }

    static void checkSqliteAndRecords(WorldServer world) throws Exception {
        Path pocDir = world.getSaveHandler().getWorldDirectory().toPath().resolve("numen-poc");
        Files.createDirectories(pocDir);
        Path dbFile = pocDir.resolve("poc.db");
        Path nativeDir = pocDir.resolve("natives");
        SqliteBackend backend = new SqliteBackend(dbFile, nativeDir);
        ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "numen-poc-db");
            t.setDaemon(true);
            return t;
        });
        Database db = null;
        try {
            db = Database.open(backend, List.of(RosterBook.schema(tx -> {})), executor).get(15, TimeUnit.SECONDS);
            RosterBook.Row sample = new RosterBook.Row(
                "poc-companion-1",
                "poc-owner-1",
                "NumenPoc",
                "minecraft:overworld",
                12,
                64,
                -8,
                "",
                "",
                "",
                Optional.empty(),
                "",
                OptionalLong.empty());
            db.write(tx -> {
                RosterBook.setWorldId(tx, "poc-world");
                RosterBook.put(tx, sample);
                return null;
            }).get(10, TimeUnit.SECONDS);

            Optional<String> worldId = db.read(RosterBook::worldId).get(10, TimeUnit.SECONDS);
            if (!Optional.of("poc-world").equals(worldId)) {
                throw new AssertionError("RosterBook.worldId mismatch: " + worldId);
            }
            List<RosterBook.Row> rows = db.read(RosterBook::all).get(10, TimeUnit.SECONDS);
            if (rows.stream().noneMatch(r -> sample.companion().equals(r.companion()) && sample.name().equals(r.name()))) {
                throw new AssertionError("RosterBook.all did not contain persisted sample row: " + rows);
            }
            db.settle().get(10, TimeUnit.SECONDS);
            NumenMod.LOG.info("[NUMEN-POC] SQLite + Database + RosterBook migration & R/W OK ({})", dbFile);
        } finally {
            if (db != null) {
                try {
                    db.close().get(10, TimeUnit.SECONDS);
                } catch (Exception ignored) {}
            }
            executor.shutdownNow();
        }
    }

    static void checkLuaVirtualThread() throws Exception {
        LuaSandbox sandbox = LuaSandbox
            .builder(new LuaSandbox.Limits(10_000, 100_000, 1024 * 1024, Duration.ofSeconds(5)))
            .build();
        CompletableFuture<LuaSandbox.Outcome> done = new CompletableFuture<>();
        LuaSandbox.Running running = sandbox.start(
            "poc.lua",
            "local a, b = 19, 23; return a + b",
            List.of(),
            done::complete);
        LuaSandbox.Outcome outcome = running.await();
        if (outcome.ending() != LuaSandbox.Ending.FINISHED || !Long.valueOf(42L).equals(outcome.value())) {
            throw new AssertionError("LuaSandbox unexpected outcome: " + outcome);
        }
        LuaSandbox.Outcome callbackOutcome = done.get(5, TimeUnit.SECONDS);
        if (callbackOutcome.ending() != LuaSandbox.Ending.FINISHED) {
            throw new AssertionError("LuaSandbox callback unexpected ending: " + callbackOutcome);
        }
        NumenMod.LOG.info("[NUMEN-POC] LuaSandbox Java 21 virtual thread OK (value={})", outcome.value());
    }

    private static SpawnSpot findOpenSpot(WorldServer world) {
        ChunkCoordinates spawn = world.getSpawnPoint();
        int[] offsets = { 0, 2, -2, 4, -4 };
        float[] yaws = { 0.0F, 90.0F, 180.0F, 270.0F };
        int[][] dirs = { { 0, 1 }, { -1, 0 }, { 0, -1 }, { 1, 0 } };

        for (int ox : offsets) {
            for (int oz : offsets) {
                int bx = spawn.posX + ox;
                int bz = spawn.posZ + oz;
                int by = world.getTopSolidOrLiquidBlock(bx, bz);
                if (!isStandable(world, bx, by, bz)) {
                    continue;
                }
                for (int i = 0; i < dirs.length; i++) {
                    int dx = dirs[i][0];
                    int dz = dirs[i][1];
                    if (isClearColumn(world, bx + dx, by, bz + dz)
                        && isClearColumn(world, bx + dx * 2, by, bz + dz * 2)) {
                        return new SpawnSpot(bx + 0.5D, by, bz + 0.5D, yaws[i]);
                    }
                }
            }
        }

        // 回退：在出生点正上方确保脚下有支撑且朝 +Z 方向至少 2 格空气畅通。
        int bx = spawn.posX;
        int bz = spawn.posZ;
        int by = world.getTopSolidOrLiquidBlock(bx, bz);
        for (int step = 0; step <= 2; step++) {
            world.setBlockToAir(bx, by, bz + step);
            world.setBlockToAir(bx, by + 1, bz + step);
        }
        return new SpawnSpot(bx + 0.5D, by, bz + 0.5D, 0.0F);
    }

    private static boolean isStandable(WorldServer world, int x, int y, int z) {
        if (y <= 1 || y >= 250) {
            return false;
        }
        Block ground = world.getBlock(x, y - 1, z);
        if (!ground.getMaterial().isSolid()) {
            return false;
        }
        return isClearColumn(world, x, y, z);
    }

    private static boolean isClearColumn(WorldServer world, int x, int y, int z) {
        Block feet = world.getBlock(x, y, z);
        Block head = world.getBlock(x, y + 1, z);
        return !feet.getMaterial().isSolid() && !feet.getMaterial().isLiquid()
            && !head.getMaterial().isSolid() && !head.getMaterial().isLiquid();
    }

    private record SpawnSpot(double x, double y, double z, float yaw) {}
}
