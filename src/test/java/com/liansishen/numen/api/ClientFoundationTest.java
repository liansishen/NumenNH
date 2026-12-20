package com.liansishen.numen.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import org.junit.Test;
import org.lwjgl.input.Keyboard;

import com.liansishen.numen.api.agent.conversation.Conversation;
import com.liansishen.numen.api.client.agent.Conversations;
import com.liansishen.numen.api.client.agent.LibraryTables;
import com.liansishen.numen.api.client.agent.NumenRoster;
import com.liansishen.numen.api.client.chat.QuickVoice;
import com.liansishen.numen.api.client.command.ChatCommands;
import com.liansishen.numen.api.client.command.Completion;
import com.liansishen.numen.api.client.data.ClientPrefs;
import com.liansishen.numen.api.client.screen.UiTheme;
import com.liansishen.numen.api.client.stt.MicrophoneManager;
import com.liansishen.numen.api.client.stt.VoiceInputController;
import com.liansishen.numen.api.client.ui.KeyCodes;
import com.liansishen.numen.api.client.ui.mc.LwjglKeyMap;
import com.liansishen.numen.api.client.ui.svg.SvgIcon;
import com.liansishen.numen.api.client.ui.svg.SvgRaster;
import com.liansishen.numen.api.client.voice.SpokenVoice;
import com.liansishen.numen.api.client.voice.VoicePipeline;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.mind.LibraryDesk;
import com.liansishen.numen.api.network.payload.LibraryPayload;
import com.liansishen.numen.api.network.payload.LibraryRequestPayload;
import com.liansishen.numen.api.platform.forge.ForgePlatformHelper;
import com.liansishen.numen.api.scene.LookReceipt;
import com.liansishen.numen.api.scene.Scene;
import com.liansishen.numen.api.scene.SceneRequest;
import com.liansishen.numen.api.scene.Shot;
import com.liansishen.numen.api.client.scene.ClientScenePainter;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonObject;

public final class ClientFoundationTest {

    @Test
    public void lwjglKeyMapAndModifiers() {
        assertEquals(KeyCodes.ESCAPE, LwjglKeyMap.toGlfw(Keyboard.KEY_ESCAPE));
        assertEquals(KeyCodes.ENTER, LwjglKeyMap.toGlfw(Keyboard.KEY_RETURN));
        assertEquals(KeyCodes.KP_ENTER, LwjglKeyMap.toGlfw(Keyboard.KEY_NUMPADENTER));
        assertEquals(KeyCodes.ENTER, LwjglKeyMap.canonicalFromLwjgl(Keyboard.KEY_NUMPADENTER));
        assertEquals(KeyCodes.TAB, LwjglKeyMap.toGlfw(Keyboard.KEY_TAB));
        assertEquals(KeyCodes.BACKSPACE, LwjglKeyMap.toGlfw(Keyboard.KEY_BACK));
        assertEquals(KeyCodes.DELETE, LwjglKeyMap.toGlfw(Keyboard.KEY_DELETE));
        assertEquals(KeyCodes.RIGHT, LwjglKeyMap.toGlfw(Keyboard.KEY_RIGHT));
        assertEquals(KeyCodes.LEFT, LwjglKeyMap.toGlfw(Keyboard.KEY_LEFT));
        assertEquals(KeyCodes.DOWN, LwjglKeyMap.toGlfw(Keyboard.KEY_DOWN));
        assertEquals(KeyCodes.UP, LwjglKeyMap.toGlfw(Keyboard.KEY_UP));
        assertEquals(KeyCodes.HOME, LwjglKeyMap.toGlfw(Keyboard.KEY_HOME));
        assertEquals(KeyCodes.END, LwjglKeyMap.toGlfw(Keyboard.KEY_END));

        assertEquals(KeyCodes.KEY_A, LwjglKeyMap.toGlfw(Keyboard.KEY_A));
        assertEquals(KeyCodes.KEY_C, LwjglKeyMap.toGlfw(Keyboard.KEY_C));
        assertEquals(KeyCodes.KEY_F, LwjglKeyMap.toGlfw(Keyboard.KEY_F));
        assertEquals(KeyCodes.KEY_V, LwjglKeyMap.toGlfw(Keyboard.KEY_V));
        assertEquals(KeyCodes.KEY_X, LwjglKeyMap.toGlfw(Keyboard.KEY_X));

        int[] mainDigits = {
            Keyboard.KEY_1, Keyboard.KEY_2, Keyboard.KEY_3,
            Keyboard.KEY_4, Keyboard.KEY_5, Keyboard.KEY_6,
            Keyboard.KEY_7, Keyboard.KEY_8, Keyboard.KEY_9
        };
        int[] numpadDigits = {
            Keyboard.KEY_NUMPAD1, Keyboard.KEY_NUMPAD2, Keyboard.KEY_NUMPAD3,
            Keyboard.KEY_NUMPAD4, Keyboard.KEY_NUMPAD5, Keyboard.KEY_NUMPAD6,
            Keyboard.KEY_NUMPAD7, Keyboard.KEY_NUMPAD8, Keyboard.KEY_NUMPAD9
        };
        for (int i = 0; i < 9; i++) {
            assertEquals(i + 1, KeyCodes.digit(LwjglKeyMap.toGlfw(mainDigits[i])));
            assertEquals(i + 1, KeyCodes.digit(LwjglKeyMap.toGlfw(numpadDigits[i])));
        }
        assertEquals(-1, KeyCodes.digit(LwjglKeyMap.toGlfw(Keyboard.KEY_A)));

        assertTrue(KeyCodes.ctrl(KeyCodes.MOD_CTRL));
        assertTrue(KeyCodes.shift(KeyCodes.MOD_SHIFT));
        assertTrue(KeyCodes.alt(KeyCodes.MOD_ALT));
        assertTrue(KeyCodes.superKey(KeyCodes.MOD_SUPER));
        assertFalse(KeyCodes.ctrl(KeyCodes.MOD_SHIFT));
    }

    @Test
    public void assetsAndLangResourcesPresent() throws IOException {
        Map<String, String> en = loadLang("/assets/numennh/lang/en_US.lang");
        Map<String, String> zh = loadLang("/assets/numennh/lang/zh_CN.lang");
        assertTrue("en_US.lang keys should be >= 200, got " + en.size(), en.size() >= 200);
        assertTrue("zh_CN.lang keys should be >= 200, got " + zh.size(), zh.size() >= 200);
        assertTrue(en.containsKey("numen.voice.disabled"));
        assertTrue(zh.containsKey("numen.voice.disabled"));
        assertTrue(en.containsKey("numen.gui.settings.provider"));
        assertTrue(zh.containsKey("numen.gui.settings.provider"));

        String disabled = ClientMc.i18n("numen.voice.disabled");
        assertNotNull(disabled);
        assertFalse(disabled.isBlank());
        assertFalse("numen.voice.disabled".equals(disabled));

        try (InputStream gear = ClientFoundationTest.class.getResourceAsStream("/assets/numennh/icons/gear.svg")) {
            assertNotNull("gear.svg missing", gear);
            SvgIcon icon = SvgIcon.parse(gear);
            assertTrue(icon.viewWidth() > 0f);
            assertTrue(icon.viewHeight() > 0f);
            assertFalse(icon.pieces().isEmpty());
        }
        try (InputStream up = ClientFoundationTest.class.getResourceAsStream("/assets/numennh/icons/up.svg")) {
            assertNotNull("up.svg missing", up);
            assertTrue(up.readAllBytes().length > 0);
        }
        try (InputStream white = ClientFoundationTest.class.getResourceAsStream("/assets/numennh/textures/gui/white.png")) {
            assertNotNull("white.png missing", white);
            BufferedImage img = ImageIO.read(white);
            assertNotNull("white.png unreadable", img);
            assertTrue(img.getWidth() > 0 && img.getHeight() > 0);
        }
    }

    @Test
    public void allIconsParseAndRasterizeAndPngAssetsValid() throws IOException {
        String[] iconNames = {
            "axe", "backpack", "book", "boots", "brk", "brush", "chat", "check", "chest", "chestplate",
            "chevron-up", "clock", "copy", "cpu", "crown", "cube", "down", "edit", "eye", "flag",
            "folder-plus", "folder", "gear", "half", "helmet", "image", "inbox", "left", "leggings",
            "map-pin", "menu", "mic", "moon", "more", "out", "pause", "paw", "person", "pin", "play",
            "plug", "plus", "power", "puzzle", "q", "read", "refresh", "reply", "ride", "right",
            "robot", "search", "shield", "spark", "spinner", "star", "stop", "sun", "sword", "take",
            "trash", "up", "user-plus", "user-x", "users", "wave", "x"
        };
        assertEquals(67, iconNames.length);
        for (String name : iconNames) {
            String path = "/assets/numennh/icons/" + name + ".svg";
            try (InputStream in = ClientFoundationTest.class.getResourceAsStream(path)) {
                assertNotNull("missing icon: " + path, in);
                SvgIcon icon = SvgIcon.parse(in);
                assertFalse("empty icon pieces: " + name, icon.pieces().isEmpty());
                int[] pixels = SvgRaster.rasterize(icon, 24);
                boolean hasOpaque = false;
                for (int px : pixels) {
                    if ((px & 0xFF000000) != 0) {
                        hasOpaque = true;
                        break;
                    }
                }
                assertTrue("icon rasterized completely transparent: " + name, hasOpaque);
            }
        }

        try (InputStream logo = ClientFoundationTest.class.getResourceAsStream("/numen.png")) {
            assertNotNull("numen.png missing", logo);
            BufferedImage img = ImageIO.read(logo);
            assertNotNull("numen.png unreadable", img);
            assertEquals(512, img.getWidth());
            assertEquals(512, img.getHeight());
        }
        try (InputStream mcpIcon = ClientFoundationTest.class.getResourceAsStream("/numen_mcp_icon.png")) {
            assertNotNull("numen_mcp_icon.png missing", mcpIcon);
            BufferedImage img = ImageIO.read(mcpIcon);
            assertNotNull("numen_mcp_icon.png unreadable", img);
            assertEquals(32, img.getWidth());
            assertEquals(32, img.getHeight());
        }
        try (InputStream white = ClientFoundationTest.class.getResourceAsStream("/assets/numennh/textures/gui/white.png")) {
            assertNotNull("white.png missing", white);
            BufferedImage img = ImageIO.read(white);
            assertNotNull("white.png unreadable", img);
            assertEquals(4, img.getWidth());
            assertEquals(4, img.getHeight());
            for (int y = 0; y < 4; y++) {
                for (int x = 0; x < 4; x++) {
                    assertEquals(0xFFFFFFFF, img.getRGB(x, y));
                }
            }
        }
    }

    @Test
    public void scenePainterSoftwareRenderEndToEnd() throws Exception {
        int sizeX = 8, sizeY = 6, sizeZ = 8;
        List<Scene.BlockState17> palette = List.of(
            new Scene.BlockState17("minecraft:air", 0),
            new Scene.BlockState17("minecraft:stone", 0),
            new Scene.BlockState17("minecraft:grass", 0),
            new Scene.BlockState17("minecraft:water", 0),
            new Scene.BlockState17("minecraft:log", 0));
        int[] cells = new int[sizeX * sizeY * sizeZ];
        for (int z = 0; z < sizeZ; z++) {
            for (int x = 0; x < sizeX; x++) {
                cells[(0 * sizeZ + z) * sizeX + x] = 1; // stone
                cells[(1 * sizeZ + z) * sizeX + x] = (x >= 5 && z >= 5) ? 3 : 2; // water / grass
            }
        }
        cells[(2 * sizeZ + 2) * sizeX + 2] = 4; // wood pillar
        cells[(3 * sizeZ + 2) * sizeX + 2] = 4;

        List<Integer> biomes = List.of(1);
        int[] columns = new int[sizeX * sizeZ];
        List<Scene.EntityEntry> entities = List.of(
            new Scene.EntityEntry("companion@1", "Aria", "player", 3.5, 2.0, 3.5, 0f, 0f, 0f, null),
            new Scene.EntityEntry("cow@2", "Cow", "cow", 4.5, 2.0, 6.0, 90f, 0f, 90f, null));
        Scene.Viewpoint her = new Scene.Viewpoint(1, 3.5, 3.62, 3.5, 0f, 0f);
        Scene scene = new Scene(0, new BlockPos(0, 64, 0), sizeX, sizeY, sizeZ, palette, cells, biomes, columns,
            List.of(), entities, 0, her, new Scene.Focus.OnEntity(2), false);
        String encoded = Scene.encode(scene);

        ClientScenePainter painter = new ClientScenePainter();
        for (SceneRequest.View view : List.of(SceneRequest.View.BEHIND, SceneRequest.View.ABOVE, SceneRequest.View.EYES)) {
            SceneRequest request = new SceneRequest(java.util.Optional.empty(), view, 4);
            Shot shot = painter.paint(encoded, request).get(10, TimeUnit.SECONDS);
            assertNotNull(shot);
            assertNotNull(shot.picture());
            assertEquals("image/png", shot.picture().mediaType());
            byte[] data = shot.picture().data();
            assertTrue("PNG too small", data.length > 64);
            assertEquals((byte) 0x89, data[0]);
            assertEquals((byte) 'P', data[1]);
            assertEquals((byte) 'N', data[2]);
            assertEquals((byte) 'G', data[3]);

            BufferedImage rendered = ImageIO.read(new ByteArrayInputStream(data));
            assertNotNull("rendered PNG unreadable", rendered);
            assertTrue(rendered.getWidth() >= 64 && rendered.getHeight() >= 64);
            assertEquals(sizeX, shot.sizeX());
            assertEquals(sizeY, shot.sizeY());
            assertEquals(sizeZ, shot.sizeZ());
            assertNotNull(shot.inFrame());
            assertNotNull(shot.unlabelled());
            assertNotNull(shot.hidden());

            String receipt = LookReceipt.of(request, shot);
            assertTrue(receipt.contains(view.wire()));
            assertTrue(receipt.contains(sizeX + "x" + sizeY + "x" + sizeZ));
        }
    }

    @Test
    public void voiceStubsDisabledCleanly() {
        UUID id = UUID.randomUUID();
        assertNull(SpokenVoice.of(id));

        VoicePipeline pipeline = new VoicePipeline(id);
        pipeline.tick();
        int gen = pipeline.beginTurn(null, false);
        pipeline.deltaSink(gen).accept("hello");
        pipeline.sayAppend(null, "world");
        pipeline.endTurn(gen);
        pipeline.interrupt();
        assertFalse(pipeline.isPlaying());
        assertFalse(pipeline.isSpeaking());

        assertFalse(VoiceInputController.isActive());
        AtomicReference<String> status = new AtomicReference<>();
        assertFalse(VoiceInputController.start(s -> {}, s -> {}, status::set));
        assertNotNull(status.get());
        assertFalse(status.get().isBlank());
        VoiceInputController.stop();

        assertEquals(0f, MicrophoneManager.level(), 0f);
        assertTrue(MicrophoneManager.devices().isEmpty());

        QuickVoice.press();
        QuickVoice.release();
        assertNull(QuickVoice.view(System.currentTimeMillis()));
        QuickVoice.clear();
    }

    @Test
    public void clientDataRosterConversationsAndCommands() throws IOException {
        Path tempDir = Files.createTempDirectory("numen-client-foundation-test");
        String prevTheme = ClientPrefs.theme();
        boolean prevTalkHint = ClientPrefs.talkHint();
        List<String> prevRecent = ClientPrefs.recentCommands();
        ForgePlatformHelper.setConfigDir(tempDir);
        try {
            // UiTheme + ClientPrefs
            UiTheme.init(tempDir);
            assertEquals(UiTheme.LIGHT, UiTheme.current());
            UiTheme.select("dark");
            assertEquals(UiTheme.DARK, UiTheme.current());
            assertEquals("dark", ClientPrefs.theme());
            ClientPrefs.setTalkHint(false);
            assertFalse(ClientPrefs.talkHint());
            UiTheme.init(tempDir);
            assertEquals(UiTheme.DARK, UiTheme.current());
            assertFalse(ClientPrefs.talkHint());

            // NumenRoster + Conversations 草稿/置顶/选择
            UUID aliceId = UUID.randomUUID();
            UUID bobId = UUID.randomUUID();
            NumenRoster.instance().replaceAll("world-test", List.of(
                new NumenRoster.Entry(aliceId, "Alice"),
                new NumenRoster.Entry(bobId, "Bob")), List.of());
            assertEquals(2, NumenRoster.instance().size());
            assertEquals("Alice", NumenRoster.instance().name(aliceId));

            Conversations convos = Conversations.instance();
            Conversation alice = convos.of(aliceId);
            Conversation bob = convos.of(bobId);
            convos.setDraft(alice, "hello draft");
            assertEquals("hello draft", convos.draft(alice));
            convos.togglePin(bob);
            assertTrue(convos.pinned(bob));
            assertEquals(bob.id(), convos.all().get(0).id());
            convos.select(alice);
            assertEquals(alice.id(), convos.selected().id());
            convos.setDraft(alice, "");
            assertEquals("", convos.draft(alice));
            convos.togglePin(bob);
            assertFalse(convos.pinned(bob));

            // LibraryTables 路由与回调
            List<LibraryRequestPayload> sent = new ArrayList<>();
            List<String> changedKinds = new ArrayList<>();
            LibraryTables tables = new LibraryTables(sent::add, changedKinds::add);
            AtomicReference<LibraryTables.Reply> replyRef = new AtomicReference<>();
            JsonObject entry = new JsonObject();
            entry.addProperty("id", "p1");
            entry.addProperty("name", "Persona 1");
            tables.put("persona", entry, replyRef::set);
            assertEquals(1, sent.size());
            long reqId = sent.get(0).request();
            assertTrue(reqId > 0);

            JsonArray rows = new JsonArray();
            rows.add(entry);
            JsonObject createdMarker = new JsonObject();
            createdMarker.addProperty(LibraryDesk.CREATED, "p1");
            rows.add(createdMarker);
            tables.onPayload(new LibraryPayload("persona", rows.toString(), "", reqId));
            assertEquals(List.of("persona"), changedKinds);
            assertNotNull(replyRef.get());
            assertTrue(replyRef.get().ok());
            assertEquals("p1", replyRef.get().created());
            assertEquals(1, tables.entries("persona").size());

            tables.delete("persona", "p1");
            assertEquals(0, tables.entries("persona").size());
            tables.clear();
            assertEquals(0, tables.version("persona"));

            // ChatCommands 解析、补全与基础分发
            assertTrue(ChatCommands.isCommand("/"));
            assertTrue(ChatCommands.isCommand("  /compact now"));
            assertFalse(ChatCommands.isCommand("hello"));
            assertEquals("compact", ChatCommands.parse("/compact now").name());
            assertEquals("now", ChatCommands.parse("/compact now").args());
            List<Completion> completions = ChatCommands.complete(null, "/");
            assertFalse(completions.isEmpty());
            assertTrue(completions.stream().anyMatch(c -> c.insert().startsWith("/compact")));
            String rootHint = ChatCommands.dispatch(null, "/");
            assertNotNull(rootHint);
            assertFalse(rootHint.isBlank());
            String unknown = ChatCommands.dispatch(null, "/not_a_real_command");
            assertNotNull(unknown);
            assertTrue(unknown.contains("/not_a_real_command"));
        } finally {
            NumenRoster.instance().clear();
            ClientPrefs.setTheme(prevTheme);
            ClientPrefs.setTalkHint(prevTalkHint);
            ClientPrefs.setRecentCommands(prevRecent);
            UiTheme.set(prevTheme);
            ForgePlatformHelper.setConfigDir(null);
            deleteRecursive(tempDir);
        }
    }

    private static Map<String, String> loadLang(String resourcePath) throws IOException {
        Map<String, String> map = new HashMap<>();
        try (InputStream in = ClientFoundationTest.class.getResourceAsStream(resourcePath)) {
            assertNotNull(resourcePath + " missing", in);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isEmpty() || line.startsWith("#")) {
                        continue;
                    }
                    int eq = line.indexOf('=');
                    assertTrue("invalid lang line in " + resourcePath + ": " + line, eq > 0);
                    map.put(line.substring(0, eq), line.substring(eq + 1));
                }
            }
        }
        return map;
    }

    private static void deleteRecursive(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        }
    }
}
