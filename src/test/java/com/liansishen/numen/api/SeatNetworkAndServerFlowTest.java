package com.liansishen.numen.api;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.command.ICommandSender;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;

import org.junit.Test;

import com.liansishen.numen.api.agent.inbox.EventQueue;
import com.liansishen.numen.api.agent.memory.NoteBook;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.contact.Contacts;
import com.liansishen.numen.api.contact.Mail;
import com.liansishen.numen.api.contact.Notice;
import com.liansishen.numen.api.contact.Reply;
import com.liansishen.numen.api.contact.Roster;
import com.liansishen.numen.api.database.Forgetting;
import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.entity.Attendance;
import com.liansishen.numen.api.entity.CompanionOption;
import com.liansishen.numen.api.entity.NumenCommands;
import com.liansishen.numen.api.entity.SummonSetup;
import com.liansishen.numen.api.network.Wire;
import com.liansishen.numen.api.network.payload.BackpackOpenPayload;
import com.liansishen.numen.api.network.payload.BackpackRequestPayload;
import com.liansishen.numen.api.network.payload.ClientUiActionPayload;
import com.liansishen.numen.api.network.payload.CompanionListPayload;
import com.liansishen.numen.api.network.payload.ConsentReplyPayload;
import com.liansishen.numen.api.network.payload.DismissRequestPayload;
import com.liansishen.numen.api.network.payload.LibraryPayload;
import com.liansishen.numen.api.network.payload.LibraryRequestPayload;
import com.liansishen.numen.api.network.payload.LocateNumenPayload;
import com.liansishen.numen.api.network.payload.NumenLocationsPayload;
import com.liansishen.numen.api.network.payload.NumenStatePayload;
import com.liansishen.numen.api.network.payload.OfflineRequestPayload;
import com.liansishen.numen.api.network.payload.RequestStatePayload;
import com.liansishen.numen.api.network.payload.SeatPayload;
import com.liansishen.numen.api.network.payload.SetCompanionOptionPayload;
import com.liansishen.numen.api.network.payload.SetGameModePayload;
import com.liansishen.numen.api.network.payload.SpeakingStatePayload;
import com.liansishen.numen.api.network.payload.SummonRequestPayload;
import com.liansishen.numen.api.network.payload.TokenOrderPayload;
import com.liansishen.numen.api.permission.ConsentAnswer;
import com.liansishen.numen.api.program.ProgramRunner;
import com.liansishen.numen.api.records.MemoryBook;
import com.liansishen.numen.api.records.QueueBook;
import com.liansishen.numen.api.records.RosterBook;
import com.liansishen.numen.api.records.StreamBook;
import com.liansishen.numen.api.records.TimerBook;
import com.liansishen.numen.api.scene.Scene;
import com.liansishen.numen.api.scene.SceneReply;
import com.liansishen.numen.api.scene.SceneRequest;
import com.liansishen.numen.api.seat.Opened;
import com.liansishen.numen.api.seat.SeatEvent;
import com.liansishen.numen.api.seat.SeatPipe;
import com.liansishen.numen.api.seat.SeatState;
import com.liansishen.numen.api.seat.SeatWorld;
import com.liansishen.numen.api.seat.Seats;
import com.liansishen.numen.api.social.Chats;
import com.liansishen.numen.api.social.Party;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.BodyHold;
import com.liansishen.numen.api.task.Timers;
import com.liansishen.numen.mcp.rpc.RpcMessage;
import com.liansishen.numen.mcp.server.McpToken;
import com.liansishen.numen.permission.PermissionBook;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonPrimitive;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public final class SeatNetworkAndServerFlowTest {

    private static <T> T roundTrip(StreamCodec<ByteBuf, T> codec, T value) {
        ByteBuf buf = Unpooled.buffer();
        try {
            codec.encode(buf, value);
            T decoded = codec.decode(buf);
            assertEquals("buffer should be fully consumed", 0, buf.readableBytes());
            return decoded;
        } finally {
            buf.release();
        }
    }

    @Test
    public void newPayloadsRoundTrip() throws Exception {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();

        // NumenStatePayload: 含 null 槽、非空 BodyHold、shrunk()
        List<ItemStack> items = Arrays.asList(null, null, null);
        List<ItemStack> craft = Arrays.asList(null, null, null, null, null);
        BodyHold hold = new BodyHold("sleep", "sleeping", new Activity("numen.activity.sleep", List.of("bed")), 123L);
        NumenStatePayload state = new NumenStatePayload(u1, true, items, craft, 2, null, hold);
        NumenStatePayload stateOut = roundTrip(NumenStatePayload.STREAM_CODEC, state);
        assertEquals(u1, stateOut.uuid());
        assertTrue(stateOut.loaded());
        assertEquals(3, stateOut.items().size());
        assertNull(stateOut.items().get(0));
        assertNull(stateOut.offhand());
        assertEquals(2, stateOut.selectedSlot());
        assertEquals(hold, stateOut.hold());
        NumenStatePayload shrunk = state.shrunk(p -> true, 100, 10);
        assertEquals(3, shrunk.items().size());
        assertNull(shrunk.items().get(0));
        assertEquals(5, shrunk.craft().size());
        assertNull(shrunk.craft().get(0));
        assertNull(shrunk.offhand());
        assertEquals(hold, shrunk.hold());

        // CompanionListPayload
        CompanionOption opt = new CompanionOption(
            "numen.style",
            "opt.style",
            "compass",
            List.of(new CompanionOption.Choice("calm", "c.calm"), new CompanionOption.Choice("bold", "c.bold")),
            "calm");
        CompanionListPayload list = new CompanionListPayload(
            "world-1",
            List.of(new CompanionListPayload.Entry(u1, "小满", true, Attendance.Outside.byOwner(), "ref-1",
                Map.of("numen.style", "bold"))),
            List.of(opt));
        CompanionListPayload listOut = roundTrip(CompanionListPayload.STREAM_CODEC, list);
        assertEquals(list, listOut);

        // TokenOrderPayload 3 分支
        TokenOrderPayload create = new TokenOrderPayload(
            new TokenOrderPayload.Order.Create(McpToken.Role.BRAIN, List.of(u1, u2), 7));
        TokenOrderPayload mine = new TokenOrderPayload(new TokenOrderPayload.Order.Mine());
        TokenOrderPayload revoke = new TokenOrderPayload(new TokenOrderPayload.Order.Revoke("tok-9"));
        assertEquals(create, roundTrip(TokenOrderPayload.STREAM_CODEC, create));
        assertEquals(mine, roundTrip(TokenOrderPayload.STREAM_CODEC, mine));
        assertEquals(revoke, roundTrip(TokenOrderPayload.STREAM_CODEC, revoke));

        // LocateNumenPayload / NumenLocationsPayload
        LocateNumenPayload locate = new LocateNumenPayload(List.of(u1, u2));
        assertEquals(locate, roundTrip(LocateNumenPayload.STREAM_CODEC, locate));
        NumenLocationsPayload locations = new NumenLocationsPayload(List.of(
            NumenLocationsPayload.Snapshot.live(u1, 1.5, 64.0, -3.25, "minecraft:overworld", 18.5F, 20.0F),
            NumenLocationsPayload.Snapshot.lastSeen(u2, 10, 70, 20, "minecraft:the_nether"),
            NumenLocationsPayload.Snapshot.notFound(UUID.randomUUID())));
        assertEquals(locations, roundTrip(NumenLocationsPayload.STREAM_CODEC, locations));

        // SeatPayload 双方向
        RpcMessage req = new RpcMessage.Request(new JsonPrimitive(1L), "seat/open", new JsonObject());
        SeatPayload c2s = SeatPayload.frame(Wire.TO_SERVER, req);
        SeatPayload s2c = SeatPayload.frame(Wire.TO_CLIENT, req);
        assertEquals(c2s.json(), roundTrip(SeatPayload.TO_SERVER_CODEC, c2s).json());
        assertEquals(s2c.json(), roundTrip(SeatPayload.TO_CLIENT_CODEC, s2c).json());

        // Library / Summon / Consent / Backpack / UI / Option / GameMode / Speaking / Offline / Dismiss / RequestState
        LibraryRequestPayload libReq = new LibraryRequestPayload("permission", "list", "{\"k\":1}", 42L);
        assertEquals(libReq, roundTrip(LibraryRequestPayload.STREAM_CODEC, libReq));
        LibraryPayload libRes = new LibraryPayload("permission", "[]", "", 42L);
        assertEquals(libRes, roundTrip(LibraryPayload.STREAM_CODEC, libRes));

        SummonRequestPayload summon = new SummonRequestPayload("小满", new SummonSetup(true));
        assertEquals(summon, roundTrip(SummonRequestPayload.STREAM_CODEC, summon));
        SummonRequestPayload summonNone = new SummonRequestPayload("Alice", SummonSetup.NONE);
        assertEquals(summonNone, roundTrip(SummonRequestPayload.STREAM_CODEC, summonNone));

        ConsentReplyPayload consentReply = new ConsentReplyPayload(u1, 9L, ConsentAnswer.Decision.ALLOW_ONCE, "ok");
        assertEquals(consentReply, roundTrip(ConsentReplyPayload.STREAM_CODEC, consentReply));

        BackpackRequestPayload bpReq = new BackpackRequestPayload(u1);
        assertEquals(bpReq, roundTrip(BackpackRequestPayload.STREAM_CODEC, bpReq));
        BackpackOpenPayload bpOpen = new BackpackOpenPayload(3, 99);
        assertEquals(bpOpen, roundTrip(BackpackOpenPayload.STREAM_CODEC, bpOpen));

        ClientUiActionPayload ui = new ClientUiActionPayload(ClientUiActionPayload.Action.DEBUG_TEXT_ON);
        assertEquals(ui, roundTrip(ClientUiActionPayload.STREAM_CODEC, ui));

        SetCompanionOptionPayload setOpt = new SetCompanionOptionPayload(u1, "numen.style", "calm");
        assertEquals(setOpt, roundTrip(SetCompanionOptionPayload.STREAM_CODEC, setOpt));

        SetGameModePayload gm = new SetGameModePayload(u1, true);
        assertEquals(gm, roundTrip(SetGameModePayload.STREAM_CODEC, gm));

        SpeakingStatePayload speak = new SpeakingStatePayload(u1, true);
        assertEquals(speak, roundTrip(SpeakingStatePayload.STREAM_CODEC, speak));

        OfflineRequestPayload offline = new OfflineRequestPayload(u1);
        assertEquals(offline, roundTrip(OfflineRequestPayload.STREAM_CODEC, offline));
        DismissRequestPayload dismiss = new DismissRequestPayload(u2);
        assertEquals(dismiss, roundTrip(DismissRequestPayload.STREAM_CODEC, dismiss));
        RequestStatePayload reqState = new RequestStatePayload(u1);
        assertEquals(reqState, roundTrip(RequestStatePayload.STREAM_CODEC, reqState));
    }

    @Test
    public void seatPipeMemoryQueueContactsAndForgetting() throws Exception {
        Path tmp = Files.createTempDirectory("numen-seat-test-");
        ExecutorService dbExec = Executors.newSingleThreadExecutor();
        ExecutorService handlers = Executors.newSingleThreadExecutor();
        Executor inline = Runnable::run;
        Database db = WorldDatabase.openAt(tmp.resolve("numen.db"), tmp.resolve("native"), dbExec)
            .get(15, TimeUnit.SECONDS);
        try {
            UUID owner = UUID.randomUUID();
            UUID companion = UUID.randomUUID();
            AtomicLong gameTime = new AtomicLong(100L);
            AtomicLong dayTime = new AtomicLong(6000L);
            List<Notice> notices = new ArrayList<>();
            Notice.Sink noticeSink = notices::add;

            db.write(tx -> {
                RosterBook.put(
                    tx,
                    new RosterBook.Row(
                        companion.toString(),
                        owner.toString(),
                        "Alice",
                        "minecraft:overworld",
                        0,
                        64,
                        0,
                        "",
                        "",
                        "",
                        Optional.empty(),
                        "",
                        java.util.OptionalLong.empty()));
                TimerBook.put(
                    tx,
                    companion.toString(),
                    new TimerBook.Timer(
                        "sched-1",
                        1200L,
                        java.util.OptionalLong.of(1200L),
                        "check crop",
                        "owner"));
                PermissionBook.replace(
                    tx,
                    owner.toString(),
                    companion.toString(),
                    com.liansishen.numen.permission.Settings.FACTORY
                        .withTier(com.liansishen.numen.permission.Verb.BREAK, com.liansishen.numen.permission.Tier.ALLOW));
                return null;
            }).get(10, TimeUnit.SECONDS);

            Timers timers = Timers.load(db);
            SeatWorld world = new SeatWorld() {

                @Override
                public Executor main() {
                    return inline;
                }

                @Override
                public boolean mayOpen(UUID player, UUID comp) {
                    return owner.equals(player) && companion.equals(comp);
                }

                @Override
                public SeatState state(UUID comp) {
                    return new SeatState("<runtime_state/>", null, gameTime.get(), dayTime.get());
                }

                @Override
                public long gameTime() {
                    return gameTime.get();
                }

                @Override
                public long dayTime() {
                    return dayTime.get();
                }

                @Override
                public ProgramRunner programs() {
                    return null;
                }

                @Override
                public boolean owns(UUID comp, UUID person) {
                    return companion.equals(comp) && owner.equals(person);
                }

                @Override
                public JsonObject catalog(UUID comp) {
                    JsonObject c = new JsonObject();
                    c.addProperty("version", "v1");
                    return c;
                }

                @Override
                public Timers timers() {
                    return timers;
                }

                @Override
                public Roster roster(Map<UUID, String> people) {
                    Map<UUID, String> names = new java.util.HashMap<>(people);
                    names.put(companion, "Alice");
                    return new Roster(Map.of(companion, owner), names);
                }

                @Override
                public SceneReply scene(UUID comp, SceneRequest request) {
                    return new SceneReply.Refused("headless");
                }

                @Override
                public Database database() {
                    return db;
                }
            };

            Seats seats = new Seats(world, handlers);
            SeatPipe pipe = SeatPipe.connect(seats, owner, inline, handlers);
            AtomicReference<SeatEvent> received = new AtomicReference<>();
            CompletableFuture<SeatEvent> gotEvent = new CompletableFuture<>();
            pipe.client().onEvent(ev -> {
                received.set(ev);
                gotEvent.complete(ev);
            });

            Opened opened = pipe.client().open(companion).get(10, TimeUnit.SECONDS);
            assertNotNull(opened.conversation());

            // HerMemory CRUD via SeatPipe
            NoteBook.Note note = new NoteBook.Note("base", "Home base", "place", 1, "x=0 z=0");
            pipe.client().putMemory(companion, note);
            db.settle().get(10, TimeUnit.SECONDS);
            NoteBook.Note fetched = pipe.client().getMemory(companion, "base").get(10, TimeUnit.SECONDS);
            assertNotNull(fetched);
            assertEquals("x=0 z=0", fetched.content());
            assertEquals(1, pipe.client().allMemories(companion).get(10, TimeUnit.SECONDS).size());

            // HerQueue + onEvent
            EventQueue.Entry entry = new EventQueue.Entry("owner_say", "hi Alice", 1234L, true);
            seats.publish(companion, entry);
            SeatEvent ev = gotEvent.get(10, TimeUnit.SECONDS);
            assertEquals("owner_say", ev.type());
            assertEquals("hi Alice", ev.text());
            pipe.client().consume(companion, List.of(ev.seq()));
            db.settle().get(10, TimeUnit.SECONDS);
            assertTrue(db.read(r -> QueueBook.all(r, companion.toString())).get(10, TimeUnit.SECONDS).isEmpty());

            // Contacts createGroup + say + listContacts + readMessages
            Roster roster = world.roster(Map.of(owner, "Owner"));
            String groupId = Contacts.createGroup(db, roster, noticeSink, owner.toString(), "Squad")
                .get(10, TimeUnit.SECONDS);
            // 通过公共请求 API 把 companion 带进群（默认无需审批，owner 发起即生效）
            assertTrue(Contacts.request(
                db,
                roster,
                noticeSink,
                owner.toString(),
                new com.liansishen.numen.api.social.Action.BringCompanion(groupId, companion.toString()))
                .get(10, TimeUnit.SECONDS).isEmpty());
            Mail noopMail = (tx, woken, message) -> {};
            Contacts.say(db, noticeSink, noopMail, owner.toString(), groupId, "hello squad", true, List.of())
                .get(10, TimeUnit.SECONDS);
            Reply listed = pipe.client().listContacts(companion).get(10, TimeUnit.SECONDS);
            assertFalse(listed.refused());
            assertTrue("expected group in contact list: " + listed.text(), listed.text().contains("Squad"));
            Reply read = pipe.client().readMessages(companion, Roster.groupId(groupId), null, 10)
                .get(10, TimeUnit.SECONDS);
            assertFalse(read.refused());
            assertTrue("expected message in readMessages: " + read.text(), read.text().contains("hello squad"));

            // Forgetting.companion 清 7 表
            pipe.disconnect();
            db.write(tx -> {
                Forgetting.companion(tx, roster, noticeSink, companion);
                return null;
            }).get(10, TimeUnit.SECONDS);

            assertTrue(db.read(RosterBook::all).get(10, TimeUnit.SECONDS).isEmpty());
            assertTrue(db.read(r -> StreamBook.sessions(r, companion.toString())).get(10, TimeUnit.SECONDS).isEmpty());
            assertTrue(db.read(r -> MemoryBook.all(r, companion.toString())).get(10, TimeUnit.SECONDS).isEmpty());
            assertTrue(db.read(r -> QueueBook.all(r, companion.toString())).get(10, TimeUnit.SECONDS).isEmpty());
            assertTrue(db.read(r -> TimerBook.timers(r, companion.toString())).get(10, TimeUnit.SECONDS).isEmpty());
            assertTrue(db.read(PermissionBook::readAll).get(10, TimeUnit.SECONDS).isEmpty());
            assertTrue(db.read(r -> Chats.summaries(r, Party.companion(companion.toString())))
                .get(10, TimeUnit.SECONDS).isEmpty());
            seats.clear();
        } finally {
            db.close().get(10, TimeUnit.SECONDS);
            handlers.shutdownNow();
            dbExec.shutdownNow();
        }
    }

    @Test
    public void sceneCodecRequestAndReply() {
        NBTTagCompound teTag = new NBTTagCompound();
        teTag.setString("id", "Chest");
        teTag.setInteger("slots", 27);
        Scene.BlockState17 air = new Scene.BlockState17("minecraft:air", 0);
        Scene.BlockState17 stone = new Scene.BlockState17("minecraft:stone", 2);
        int[] cells = new int[] { 0, 1, 0, 0, 1, 0, 0, 0 };
        Scene scene = new Scene(
            0,
            new BlockPos(10, 64, -5),
            2,
            2,
            2,
            List.of(air, stone),
            cells,
            List.of(1, 4),
            new int[] { 0, 1, 1, 0 },
            List.of(new Scene.BlockEntry(new BlockPos(10, 64, -5), teTag)),
            List.of(new Scene.EntityEntry("cow@123456", "Cow", "minecraft:cow", 10.5, 65.0, -4.5, 90F, 0F, 90F,
                new NBTTagCompound())),
            0,
            new Scene.Viewpoint(7, 10.5, 65.62, -4.5, 180F, 10F),
            new Scene.Focus.OnCell(new BlockPos(11, 64, -5)),
            false);

        String encoded = Scene.encode(scene);
        Scene decoded = Scene.decode(encoded);
        assertEquals(0, decoded.dimensionId());
        assertEquals(new BlockPos(10, 64, -5), decoded.min());
        assertEquals(2, decoded.sizeX());
        assertArrayEquals(cells, decoded.cells());
        assertEquals(stone, decoded.blockAt(new BlockPos(11, 64, -5)));
        assertEquals(List.of(1, 4), decoded.biomes());
        assertEquals(1, decoded.blockEntities().size());
        assertEquals("Chest", decoded.blockEntities().get(0).tag().getString("id"));
        assertEquals(27, decoded.blockEntities().get(0).tag().getInteger("slots"));
        assertEquals(1, decoded.entities().size());
        assertEquals("cow@123456", decoded.entities().get(0).id());
        assertEquals(new Scene.Focus.OnCell(new BlockPos(11, 64, -5)), decoded.focus());

        SceneRequest req = SceneRequest.parse("12 64 -30", "above", 16);
        assertEquals(SceneRequest.View.ABOVE, req.view());
        assertEquals(16, req.range());
        assertEquals(new SceneRequest.Target.Cell(12, 64, -30), req.target().orElseThrow());

        SceneReply ok = SceneReply.fitting(encoded);
        assertTrue(ok instanceof SceneReply.Delivered);
        assertEquals(ok, SceneReply.fromJson(ok.toJson()));
        SceneReply refused = SceneReply.fitting("x".repeat(SceneReply.MAX_CHARS + 1));
        assertTrue(refused instanceof SceneReply.Refused);
        assertEquals(refused, SceneReply.fromJson(refused.toJson()));
    }

    @Test
    public void commandsTokenizeAndSummonSetup() {
        assertEquals(
            List.of("token", "create", "brain", "小满 号", "7"),
            NumenCommands.tokenize(new String[] { "token", "create", "brain", "\"小满", "号\"", "7" }));
        assertEquals(
            List.of("drive", "Alice Smith", "return \"hi\""),
            NumenCommands.tokenize(new String[] { "drive", "'Alice", "Smith'", "\"return \\\"hi\\\"\"" }));

        NumenCommands cmd = new NumenCommands();
        ICommandSender console = new ICommandSender() {

            @Override
            public String getCommandSenderName() {
                return "Server";
            }

            @Override
            public IChatComponent func_145748_c_() {
                return McText.literal("Server");
            }

            @Override
            public void addChatMessage(IChatComponent component) {}

            @Override
            public boolean canCommandSenderUseCommand(int level, String commandName) {
                return true;
            }

            @Override
            public ChunkCoordinates getPlayerCoordinates() {
                return new ChunkCoordinates(0, 0, 0);
            }

            @Override
            public World getEntityWorld() {
                return null;
            }
        };
        assertTrue(cmd.canCommandSenderUseCommand(console));

        SummonSetup.Prepared denied = new SummonSetup(true).prepare(() -> false, "Alice");
        assertNotNull(denied.refusal());
        SummonSetup.Prepared allowed = new SummonSetup(true).prepare(() -> true, "Alice");
        assertNull(allowed.refusal());
        SummonSetup.Prepared survival = new SummonSetup(false).prepare(() -> false, "Alice");
        assertNull(survival.refusal());
    }
}
