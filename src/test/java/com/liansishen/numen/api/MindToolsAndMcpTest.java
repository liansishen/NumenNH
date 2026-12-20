package com.liansishen.numen.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import net.minecraft.util.IChatComponent;

import org.junit.Test;

import com.liansishen.numen.api.agent.http.CancelToken;
import com.liansishen.numen.api.agent.llm.ConvoState;
import com.liansishen.numen.api.agent.llm.KeptPicture;
import com.liansishen.numen.api.agent.llm.LlmEndpoint;
import com.liansishen.numen.api.agent.llm.PictureRef;
import com.liansishen.numen.api.agent.llm.Pictures;
import com.liansishen.numen.api.agent.llm.ProviderLibrary;
import com.liansishen.numen.api.agent.loop.Cause;
import com.liansishen.numen.api.agent.loop.LoopEvent;
import com.liansishen.numen.api.agent.loop.LoopStatus;
import com.liansishen.numen.api.agent.loop.ModelOutcome;
import com.liansishen.numen.api.agent.loop.ModelPort;
import com.liansishen.numen.api.agent.loop.ModelRequest;
import com.liansishen.numen.api.agent.memory.NoteBook;
import com.liansishen.numen.api.agent.provider.AssistantTurn;
import com.liansishen.numen.api.agent.provider.LlmToolCall;
import com.liansishen.numen.api.agent.provider.Picture;
import com.liansishen.numen.api.agent.provider.Usage;
import com.liansishen.numen.api.agent.request.AgentRequestContext;
import com.liansishen.numen.api.agent.request.MemoryPreamble;
import com.liansishen.numen.api.agent.request.SystemPromptComposer;
import com.liansishen.numen.api.agent.skill.SkillInfo;
import com.liansishen.numen.api.agent.skill.SkillInjection;
import com.liansishen.numen.api.agent.skill.SkillRegistry;
import com.liansishen.numen.api.agent.tool.AskUserQuestionTool;
import com.liansishen.numen.api.agent.tool.LookTool;
import com.liansishen.numen.api.agent.tool.MemoryTool;
import com.liansishen.numen.api.agent.tool.QuestionDesk;
import com.liansishen.numen.api.agent.tool.Questions;
import com.liansishen.numen.api.agent.tool.SkillTool;
import com.liansishen.numen.api.agent.tool.TodoTool;
import com.liansishen.numen.api.agent.tool.ToolAnchor;
import com.liansishen.numen.api.agent.tool.ToolBook;
import com.liansishen.numen.api.agent.tool.ToolCall;
import com.liansishen.numen.api.agent.tool.ToolLine;
import com.liansishen.numen.api.agent.tool.ToolRegistry;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.contact.Reply;
import com.liansishen.numen.api.contact.Roster;
import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.home.Home;
import com.liansishen.numen.api.library.EntryId;
import com.liansishen.numen.api.library.Library;
import com.liansishen.numen.api.library.LibraryHub;
import com.liansishen.numen.api.library.Switches;
import com.liansishen.numen.api.mcp.server.ExternalHands;
import com.liansishen.numen.api.mcp.server.ExternalHost;
import com.liansishen.numen.api.mcp.server.McpAccessPrompt;
import com.liansishen.numen.api.mcp.server.McpChannels;
import com.liansishen.numen.api.mcp.server.McpMode;
import com.liansishen.numen.api.mind.ClientMachine;
import com.liansishen.numen.api.mind.ClientPrefs;
import com.liansishen.numen.api.mind.ConsentVenues;
import com.liansishen.numen.api.mind.DoingText;
import com.liansishen.numen.api.mind.Feed;
import com.liansishen.numen.api.mind.LibraryDesk;
import com.liansishen.numen.api.mind.LoopHost;
import com.liansishen.numen.api.mind.Mind;
import com.liansishen.numen.api.mind.Slot;
import com.liansishen.numen.api.permission.ConsentAnswer;
import com.liansishen.numen.api.program.ProgramRunner;
import com.liansishen.numen.api.records.RosterBook;
import com.liansishen.numen.api.records.StreamBook;
import com.liansishen.numen.api.scene.ScenePainter;
import com.liansishen.numen.api.scene.SceneReply;
import com.liansishen.numen.api.scene.SceneRequest;
import com.liansishen.numen.api.scene.Shot;
import com.liansishen.numen.api.seat.Catalog;
import com.liansishen.numen.api.seat.Opened;
import com.liansishen.numen.api.seat.SeatPipe;
import com.liansishen.numen.api.seat.SeatState;
import com.liansishen.numen.api.seat.SeatWorld;
import com.liansishen.numen.api.seat.Seats;
import com.liansishen.numen.api.store.Io;
import com.liansishen.numen.api.task.Timers;
import com.liansishen.numen.mcp.server.McpToken;
import com.liansishen.numen.mcp.server.McpTokens;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

public final class MindToolsAndMcpTest {

    private static Io directIo() {
        return Io.direct(e -> {
            throw e;
        });
    }

    private static ToolAnchor stubAnchor(UUID companion, NoteBook notes, SkillRegistry skills, QuestionDesk questions) {
        return new ToolAnchor() {

            @Override
            public UUID entityUuid() {
                return companion;
            }

            @Override
            public NoteBook notes() {
                return notes;
            }

            @Override
            public SkillRegistry skills() {
                return skills;
            }

            @Override
            public CompletableFuture<String> searchApi(String query, int maxResults) {
                return CompletableFuture.completedFuture("api doc for " + query);
            }

            @Override
            public CompletableFuture<Reply> listContacts() {
                return CompletableFuture.completedFuture(new Reply("no contacts", false, 0));
            }

            @Override
            public CompletableFuture<Reply> readMessages(String contact, Long before, int limit) {
                return CompletableFuture.completedFuture(new Reply("empty", false, 0));
            }

            @Override
            public CompletableFuture<Reply> sendMessage(String to, String message, boolean everyone) {
                return CompletableFuture.completedFuture(new Reply("sent", false, 0));
            }

            @Override
            public CompletableFuture<KeptPicture> keepPicture(Picture picture) {
                return CompletableFuture.completedFuture(
                    new KeptPicture(new PictureRef("pic-1", picture.mediaType()), ""));
            }

            @Override
            public CompletableFuture<SceneReply> scene(SceneRequest request) {
                return CompletableFuture.completedFuture(new SceneReply.Delivered("scene-data"));
            }

            @Override
            public QuestionDesk questions() {
                return questions;
            }

            @Override
            public boolean channelVisit() {
                return false;
            }
        };
    }

    private static NoteBook memoryNoteBook() {
        Map<String, NoteBook.Note> store = new HashMap<>();
        return new NoteBook(new NoteBook.Shelf() {

            @Override
            public void put(NoteBook.Note note) {
                store.put(note.name(), note);
            }

            @Override
            public void forget(String name) {
                store.remove(name);
            }

            @Override
            public void clear() {
                store.clear();
            }

            @Override
            public CompletableFuture<NoteBook.Note> get(String name) {
                return CompletableFuture.completedFuture(store.get(name));
            }
        }, () -> 3);
    }

    @Test
    public void coreToolsRegistryFormattingAndLookTool() throws Exception {
        CommonClass.registerTools();
        CommonClass.registerTools(); // 幂等
        assertTrue(ToolRegistry.size() >= 9);
        assertNotNull(ToolRegistry.resolve(TodoTool.NAME));
        assertNotNull(ToolRegistry.resolve(SkillTool.NAME));
        assertNotNull(ToolRegistry.resolve(MemoryTool.NAME));
        assertNotNull(ToolRegistry.resolve(AskUserQuestionTool.NAME));

        Path tmp = Files.createTempDirectory("numen-skill-test-");
        Path skillDir = tmp.resolve("skills/user/farming");
        Files.createDirectories(skillDir.resolve("references"));
        Files.writeString(
            skillDir.resolve("SKILL.md"),
            "---\nname: farming\ndescription: How to tend wheat\n---\nPlant seeds near water.",
            StandardCharsets.UTF_8);
        Files.writeString(skillDir.resolve("references/tips.md"), "Use bone meal.", StandardCharsets.UTF_8);

        Switches switches = Switches.inMemory();
        LibraryHub hub = LibraryHub.local(new Home(tmp, directIo()), switches, List.of(), java.util.Set.of());
        SkillRegistry skills = SkillRegistry.of(
            hub.library(SkillRegistry.KIND),
            () -> List.of(EntryId.parse("user:farming")));
        NoteBook notes = memoryNoteBook();
        QuestionDesk desk = new QuestionDesk();
        ToolAnchor anchor = stubAnchor(UUID.randomUUID(), notes, skills, desk);

        // SkillInjection + SkillTool
        SkillInfo info = skills.get("farming").orElseThrow();
        String body = SkillInjection.body(info, "focus on wheat");
        assertTrue(body.contains("<skill_content name=\"farming\">"));
        assertTrue(body.contains("ARGUMENTS: focus on wheat"));
        String support = SkillInjection.supportFile("farming", "references/tips.md", "Use bone meal.");
        assertTrue(support.contains("<skill_file skill=\"farming\" path=\"references/tips.md\">"));

        CompletableFuture<String> skillRes = new CompletableFuture<>();
        new SkillTool().invoke(new ToolCall("c1", SkillTool.NAME, "{\"skill\":\"farming\"}", anchor, skillRes::complete));
        assertTrue(skillRes.get(5, TimeUnit.SECONDS).contains("Plant seeds near water."));

        // TodoTool
        CompletableFuture<String> todoRes = new CompletableFuture<>();
        new TodoTool().invoke(new ToolCall(
            "c2",
            TodoTool.NAME,
            "{\"items\":[\"[>] Harvest\"]}",
            anchor,
            todoRes::complete));
        JsonObject todoJson = JsonParser.parseString(todoRes.get(5, TimeUnit.SECONDS)).getAsJsonObject();
        assertTrue(todoJson.get("success").getAsBoolean());

        // MemoryTool save + recall
        CompletableFuture<String> memSave = new CompletableFuture<>();
        new MemoryTool().invoke(new ToolCall(
            "c3",
            MemoryTool.NAME,
            "{\"command\":\"remember\",\"name\":\"farm\",\"description\":\"Wheat farm\",\"type\":\"world\",\"content\":\"north side\"}",
            anchor,
            memSave::complete));
        assertTrue(JsonParser.parseString(memSave.get(5, TimeUnit.SECONDS)).getAsJsonObject().get("success").getAsBoolean());

        CompletableFuture<String> memRecall = new CompletableFuture<>();
        new MemoryTool().invoke(new ToolCall(
            "c4",
            MemoryTool.NAME,
            "{\"command\":\"recall\",\"name\":\"farm\"}",
            anchor,
            memRecall::complete));
        assertTrue(memRecall.get(5, TimeUnit.SECONDS).contains("north side"));

        // AskUserQuestionTool + QuestionDesk
        CompletableFuture<String> askRes = new CompletableFuture<>();
        new AskUserQuestionTool().invoke(new ToolCall(
            "c5",
            AskUserQuestionTool.NAME,
            "{\"questions\":[{\"header\":\"Crop\",\"question\":\"Which crop?\",\"options\":[{\"label\":\"Wheat\",\"description\":\"Bread\"},{\"label\":\"Carrot\",\"description\":\"Food\"}]}]}",
            anchor,
            askRes::complete));
        assertNotNull(desk.pending());
        desk.pending().pick(0);
        assertTrue(askRes.get(5, TimeUnit.SECONDS).contains("Wheat"));

        // LookTool + mock ScenePainter
        ScenePainter painter = (encoded, req) -> CompletableFuture.completedFuture(
            new Shot(
                new Picture("image/png", new byte[] { 1, 2, 3 }),
                "north",
                17,
                17,
                17,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                0,
                false));
        CompletableFuture<String> lookRes = new CompletableFuture<>();
        new LookTool(painter).invoke(new ToolCall("c6", LookTool.NAME, "{\"view\":\"behind\",\"range\":8}", anchor,
            lookRes::complete));
        String lookRaw = lookRes.get(5, TimeUnit.SECONDS);
        JsonObject lookJson = JsonParser.parseString(lookRaw).getAsJsonObject();
        assertTrue(lookJson.get("success").getAsBoolean());
        assertTrue(lookRaw.contains("pic-1"));

        // ToolLine + DoingText
        IChatComponent base = McText.literal("Mine");
        IChatComponent combined = ToolLine.of(base, "stone");
        assertEquals("Mine", base.getUnformattedText()); // 不污染原组件
        assertEquals("Mine  stone", combined.getUnformattedText());

        LoopStatus.Doing doingTool = new LoopStatus.Doing(ToolLine.key("Look"), List.of("Look", "cow@123456"));
        assertEquals("Look  cow@123456", DoingText.of(doingTool, k -> false).getUnformattedText());
        assertTrue(DoingText.of(doingTool, k -> true).getUnformattedText().contains("cow@123456"));
    }

    @Test
    public void promptComposerRequestContextAndMemoryPreamble() {
        Catalog catalog = new Catalog("v1", List.of("numen", "gtnh"), List.of("float at water surface"));
        String sys = SystemPromptComposer.compose("Be kind.", catalog, "Skills:\n- farming: wheat");
        assertTrue(sys.contains("Be kind."));
        assertTrue(sys.contains("- farming: wheat"));
        assertTrue(sys.contains("Lua API: numen, gtnh."));
        assertTrue(sys.contains("float at water surface"));

        List<ConvoState.Msg> source = List.of(new ConvoState.Msg.User("hello"));
        var req = AgentRequestContext.turn(source, "<runtime_state><now/></runtime_state>", "Be kind.", catalog, "",
            List.of(), Pictures.NONE);
        assertEquals(1, source.size());
        assertEquals(2, req.messages().size());

        NoteBook notes = memoryNoteBook();
        notes.write("home", "Base", "world", "0,64,0");
        MemoryPreamble preamble = new MemoryPreamble(notes);
        String first = preamble.next();
        assertTrue(first.contains("home"));
        assertEquals("", preamble.next());
        preamble.on(new LoopEvent.TranscriptBoundary(LoopEvent.Boundary.COMPACT));
        assertTrue(preamble.next().contains("home"));
    }

    @Test
    public void clientMachineLibraryDeskAndLoopHostEndToEnd() throws Exception {
        CommonClass.registerTools();
        Path tmp = Files.createTempDirectory("numen-loop-e2e-");
        ExecutorService dbExec = Executors.newSingleThreadExecutor();
        ExecutorService handlers = Executors.newSingleThreadExecutor();
        Executor inline = Runnable::run;
        ClientMachine machine = new ClientMachine(tmp.resolve("client"), directIo(), inline);
        Database db = WorldDatabase.openAt(tmp.resolve("numen.db"), tmp.resolve("native"), dbExec)
            .get(15, TimeUnit.SECONDS);
        try {
            UUID owner = UUID.randomUUID();
            UUID companion = UUID.randomUUID();
            LibraryDesk desk = machine.desk();

            // LibraryDesk 读写 persona / provider / key / prefs / mcp-client
            JsonObject personaBody = new JsonObject();
            personaBody.addProperty("name", "Helper");
            personaBody.addProperty("text", "You are Helper.");
            LibraryDesk.Result pRes = desk.handle(owner, LibraryDesk.PERSONA, LibraryDesk.PUT, personaBody);
            assertNull(pRes.problem());
            JsonArray pArr = JsonParser.parseString(pRes.entries()).getAsJsonArray();
            assertEquals(2, pArr.size());
            String personaId = pArr.get(0).getAsJsonObject().get("id").getAsString();
            assertEquals(personaId, pArr.get(1).getAsJsonObject().get(LibraryDesk.CREATED).getAsString());

            JsonObject keyBody = new JsonObject();
            keyBody.addProperty("service", "openai");
            keyBody.addProperty("key", "sk-test-123");
            assertNull(desk.handle(owner, LibraryDesk.KEY, LibraryDesk.PUT, keyBody).problem());

            JsonObject provBody = new JsonObject();
            provBody.addProperty("name", "TestGPT");
            provBody.addProperty("provider", "openai");
            provBody.addProperty("model", "gpt-4o-mini");
            provBody.addProperty("base_url", "https://example.invalid/v1");
            LibraryDesk.Result provRes = desk.handle(owner, LibraryDesk.PROVIDER, LibraryDesk.PUT, provBody);
            assertNull(provRes.problem());
            String provId = JsonParser.parseString(provRes.entries()).getAsJsonArray()
                .get(0).getAsJsonObject().get("id").getAsString();
            LlmEndpoint resolved = machine.providers().resolve(provId);
            assertEquals("sk-test-123", resolved.apiKey());
            assertEquals("gpt-4o-mini", resolved.model().id());

            JsonObject prefsBody = new JsonObject();
            prefsBody.addProperty("initiative", 7);
            assertNull(desk.handle(owner, LibraryDesk.PREFS, LibraryDesk.PUT, prefsBody).problem());
            assertEquals(7, machine.prefs().initiative());

            JsonObject mcpBody = new JsonObject();
            mcpBody.addProperty("name", "local");
            mcpBody.addProperty("url", "http://127.0.0.1:19999/mcp");
            assertNull(desk.handle(owner, LibraryDesk.MCP_CLIENT, LibraryDesk.PUT, mcpBody).problem());

            db.write(tx -> {
                RosterBook.put(
                    tx,
                    new RosterBook.Row(
                        companion.toString(),
                        owner.toString(),
                        "Helper",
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
                return null;
            }).get(10, TimeUnit.SECONDS);

            // 预加载并缓存 Timers，避免 Seat.open 单线程写事务自死锁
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
                    return new SeatState("<runtime_state><now/></runtime_state>", null, 100L, 6000L);
                }

                @Override
                public long gameTime() {
                    return 100L;
                }

                @Override
                public long dayTime() {
                    return 6000L;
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
                    JsonObject o = new JsonObject();
                    o.addProperty("version", "v1");
                    JsonArray ns = new JsonArray();
                    ns.add("numen");
                    o.add("namespaces", ns);
                    o.add("instincts", new JsonArray());
                    return o;
                }

                @Override
                public Timers timers() {
                    return timers;
                }

                @Override
                public Roster roster(Map<UUID, String> people) {
                    Map<UUID, String> names = new HashMap<>(people);
                    names.put(companion, "Helper");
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

            AtomicInteger turnCount = new AtomicInteger();
            CompletableFuture<String> finalReply = new CompletableFuture<>();
            CompletableFuture<LoopEvent.RunEnded> runEnded = new CompletableFuture<>();
            List<LoopEvent> seenEvents = new ArrayList<>();
            Mind fakeMind = new Mind() {

                @Override
                public Cause unavailable(EntryId provider) {
                    return null;
                }

                @Override
                public LlmEndpoint endpoint(EntryId provider) {
                    return resolved;
                }

                @Override
                public void ask(EntryId provider, UUID comp, ModelRequest request, CancelToken cancel,
                    Consumer<ModelPort.Delta> onDelta, Consumer<ModelOutcome> onDone) {
                    int n = turnCount.incrementAndGet();
                    if (n == 1) {
                        LlmToolCall call = new LlmToolCall(
                            "call-1",
                            TodoTool.NAME,
                            "{\"items\":[\"[>] Say hi\"]}",
                            new JsonObject());
                        onDone.accept(new ModelOutcome.Answered(
                            new AssistantTurn("", List.of(call), new JsonObject(), ""),
                            Usage.ZERO));
                    } else {
                        onDelta.accept(new ModelPort.Delta("All planned!", ""));
                        onDone.accept(new ModelOutcome.Answered(
                            new AssistantTurn("All planned!", List.of(), new JsonObject(), ""),
                            Usage.ZERO));
                    }
                }
            };

            Home compHome = new Home(tmp.resolve("client/companions/" + companion), directIo());
            ToolBook todoOnlyBook = new ToolBook() {

                @Override
                public List<com.liansishen.numen.api.agent.tool.NumenTool> all() {
                    return List.of(ToolRegistry.resolve(TodoTool.NAME));
                }

                @Override
                public com.liansishen.numen.api.agent.tool.NumenTool resolve(String name) {
                    return TodoTool.NAME.equals(name) ? ToolRegistry.resolve(TodoTool.NAME) : null;
                }
            };
            LoopHost host = new LoopHost(new LoopHost.Parts(
                companion,
                owner,
                compHome,
                inline,
                pipe.client(),
                fakeMind,
                todoOnlyBook,
                () -> false,
                machine.prefs()::initiative,
                id -> id.toString().equals(personaId) ? "You are Helper." : null,
                machine::library,
                id -> "Owner",
                "test"));
            host.bind(Slot.PROVIDER, EntryId.parse(provId));
            host.bind(Slot.PERSONA, EntryId.parse(personaId));
            host.subscribe(ev -> {
                seenEvents.add(ev);
                if (ev instanceof LoopEvent.AssistantMessage msg
                    && "All planned!".equals(msg.turn().content())) {
                    finalReply.complete(msg.turn().content());
                }
                if (ev instanceof LoopEvent.RunEnded ended) {
                    runEnded.complete(ended);
                }
            });

            Opened opened = pipe.client().open(companion).get(10, TimeUnit.SECONDS);
            host.attach(opened, Catalog.fromJson(world.catalog(companion)));
            assertTrue(host.submitPrompt("Plan our day"));
            for (int i = 0; i < 40 && !finalReply.isDone(); i++) {
                host.tick();
                Thread.sleep(25);
            }
            assertEquals("All planned!", finalReply.get(10, TimeUnit.SECONDS));
            runEnded.get(10, TimeUnit.SECONDS);
            handlers.submit(() -> {}).get(10, TimeUnit.SECONDS);
            db.settle().get(10, TimeUnit.SECONDS);

            List<StreamBook.Row> rows = db.read(r -> StreamBook.from(r, opened.conversation().conversation().toString(), 1, 50))
                .get(10, TimeUnit.SECONDS);
            assertFalse("StreamBook should contain persisted conversation rows", rows.isEmpty());
            assertTrue(rows.stream().anyMatch(r -> r.body().contains("All planned!")));
            assertTrue(seenEvents.stream().anyMatch(e -> e instanceof LoopEvent.ToolFinished));

            host.dispose();
            host.detach();
            pipe.disconnect();
            seats.clear();
        } finally {
            db.close().get(10, TimeUnit.SECONDS);
            handlers.shutdownNow();
            dbExec.shutdownNow();
        }
    }

    @Test
    public void mcpModeTokensPromptAndIconResource() throws Exception {
        Path tmp = Files.createTempDirectory("numen-mcp-test-");
        UUID owner = UUID.randomUUID();
        ExternalHands hands = new ExternalHands() {

            @Override
            public boolean onMainThread() {
                return false;
            }

            @Override
            public CompletableFuture<List<com.liansishen.numen.api.agent.tool.NumenTool>> tools() {
                return CompletableFuture.completedFuture(List.of());
            }

            @Override
            public CompletableFuture<String> guide(UUID companion) {
                return CompletableFuture.completedFuture("guide");
            }

            @Override
            public CompletableFuture<List<Companion>> companions() {
                return CompletableFuture.completedFuture(List.of());
            }

            @Override
            public CompletableFuture<Boolean> create(String name) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<Boolean> delete(UUID companion) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<String> takeEvents(UUID companion) {
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public CompletableFuture<String> runtimeState(UUID companion) {
                return CompletableFuture.completedFuture("");
            }

            @Override
            public CompletableFuture<Pictures> pictures(UUID companion) {
                return CompletableFuture.completedFuture(Pictures.NONE);
            }

            @Override
            public com.liansishen.numen.api.agent.inbox.ExternalWait.Parked awaitEvents(UUID companion) {
                return null;
            }

            @Override
            public CompletableFuture<Boolean> say(UUID companion, String text) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<Boolean> hear(UUID companion, String text, McpChannels.Channel channel) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<Boolean> answer(UUID companion, long id, ConsentAnswer.Decision decision,
                String note) {
                return CompletableFuture.completedFuture(false);
            }

            @Override
            public CompletableFuture<String> invoke(UUID companion, String toolName, String argsJson) {
                return CompletableFuture.completedFuture("{}");
            }
        };

        McpMode mode = new McpMode(new Home(tmp, directIo()), owner, hands, new ConsentVenues((c, i, d, n) -> {}),
            "test-ver");
        try {
            McpTokens.Issued issued = mode.tokens().issue(owner, McpToken.Role.BRAIN, McpToken.Scope.ALL, "cli", 0L);
            assertEquals(1, mode.tokens().ownedBy(owner).size());
            assertTrue(mode.tokens().authenticate(issued.secret()).isPresent());
            assertTrue(mode.tokens().revoke(owner, issued.token().id()));
            assertTrue(mode.tokens().ownedBy(owner).isEmpty());

            String prompt = McpAccessPrompt.build("http://127.0.0.1:25599/mcp");
            assertTrue(prompt.contains("http://127.0.0.1:25599/mcp"));
            assertTrue(prompt.contains("/numen token create brain"));
        } finally {
            mode.shutdown();
        }

        try (InputStream in = ExternalHost.class.getResourceAsStream("/numen_mcp_icon.png")) {
            assertNotNull("numen_mcp_icon.png should be on classpath", in);
            byte[] header = in.readNBytes(8);
            assertTrue(
                "expected PNG magic header",
                Arrays.equals(header, new byte[] { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A }));
        }
    }
}
