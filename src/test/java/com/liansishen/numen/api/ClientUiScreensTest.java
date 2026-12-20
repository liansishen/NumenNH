package com.liansishen.numen.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.IChatComponent;

import org.junit.Test;

import com.liansishen.numen.api.agent.tool.ToolRegistry;
import com.liansishen.numen.api.client.ClientPayloadHandlers;
import com.liansishen.numen.api.client.NumenKeys;
import com.liansishen.numen.api.client.agent.NumenRoster;
import com.liansishen.numen.api.client.chat.ChatDisplayModes;
import com.liansishen.numen.api.client.chat.CompanionWheelScreen;
import com.liansishen.numen.api.client.chat.OwnerWordsMode;
import com.liansishen.numen.api.client.chat.RawMessageMode;
import com.liansishen.numen.api.client.data.ClientNumenLocations;
import com.liansishen.numen.api.client.screen.BackpackScreen;
import com.liansishen.numen.api.client.screen.CrosshairCover;
import com.liansishen.numen.api.client.screen.SetupDraft;
import com.liansishen.numen.api.client.screen.UiTheme;
import com.liansishen.numen.api.client.screen.chat.ProcessLine;
import com.liansishen.numen.api.client.screen.settings.HostThemeColors;
import com.liansishen.numen.api.client.screen.settings.SettingsWindow;
import com.liansishen.numen.api.client.ui.NumenTheme;
import com.liansishen.numen.api.entity.Attendance;
import com.liansishen.numen.api.library.EntryId;
import com.liansishen.numen.api.network.ClientPayloadSink;
import com.liansishen.numen.api.network.payload.ClientUiActionPayload;
import com.liansishen.numen.api.network.payload.CompanionListPayload;
import com.liansishen.numen.api.network.payload.NumenLocationsPayload;
import com.liansishen.numen.api.platform.forge.ForgePlatformHelper;

public final class ClientUiScreensTest {

    @Test
    public void clientPayloadHandlersInstallAndDispatch() {
        UUID alice = UUID.randomUUID();
        try {
            ClientPayloadHandlers.install();
            assertNotNull(ToolRegistry.resolve(alice, "look"));

            CompanionListPayload rosterPayload = new CompanionListPayload(
                "world-ui-test",
                List.of(new CompanionListPayload.Entry(alice, "Aria", true, Attendance.Outside.NONE, "", Map.of())),
                List.of());
            ClientPayloadSink.companionList.accept(rosterPayload);
            assertEquals(1, NumenRoster.instance().size());
            assertEquals("Aria", NumenRoster.instance().name(alice));

            NumenLocationsPayload locPayload = new NumenLocationsPayload(
                List.of(NumenLocationsPayload.Snapshot.live(alice, 12.5, 64.0, -8.5, "0", 18f, 20f)));
            ClientPayloadSink.locations.accept(locPayload);
            assertTrue(ClientNumenLocations.get(alice).isPresent());
            assertEquals(12.5, ClientNumenLocations.get(alice).get().x(), 0.001);

            ClientPayloadSink.uiAction.accept(new ClientUiActionPayload(ClientUiActionPayload.Action.DEBUG_TEXT_ON));
            assertTrue(ChatDisplayModes.current() instanceof RawMessageMode);
            ClientPayloadSink.uiAction.accept(new ClientUiActionPayload(ClientUiActionPayload.Action.DEBUG_TEXT_OFF));
            assertTrue(ChatDisplayModes.current() instanceof OwnerWordsMode);
        } finally {
            NumenRoster.instance().clear();
            ClientNumenLocations.clear();
            ChatDisplayModes.set(null);
        }
    }

    @Test
    public void numenKeysAndCrosshairCoverContract() {
        assertNotNull(NumenKeys.OPEN_ROSTER);
        assertNotNull(NumenKeys.COMPANION_WHEEL);
        assertNotNull(NumenKeys.TALK_COMPANION);
        assertNotNull(NumenKeys.QUICK_VOICE);
        assertFalse(NumenKeys.keyName(NumenKeys.OPEN_ROSTER).isBlank());
        assertFalse(NumenKeys.keyName(NumenKeys.COMPANION_WHEEL).isBlank());
        assertFalse(NumenKeys.keyName(NumenKeys.TALK_COMPANION).isBlank());
        assertFalse(NumenKeys.keyName(NumenKeys.QUICK_VOICE).isBlank());

        assertTrue(CrosshairCover.class.isAssignableFrom(CompanionWheelScreen.class));
        assertTrue(CrosshairCover.class.isAssignableFrom(BackpackScreen.class));
    }

    @Test
    public void settingsWindowAndVoiceSttDisabledSections() throws IOException {
        Path tempDir = Files.createTempDirectory("numen-ui-settings-test");
        ForgePlatformHelper.setConfigDir(tempDir);
        try {
            SettingsWindow.Screen host = new SettingsWindow.Screen() {
                @Override
                public FontRenderer font() {
                    return null;
                }

                @Override
                public int left() {
                    return 0;
                }

                @Override
                public int top() {
                    return 0;
                }

                @Override
                public int panelW() {
                    return 420;
                }

                @Override
                public int panelH() {
                    return 280;
                }

                @Override
                public UUID uuid() {
                    return null;
                }

                @Override
                public void rebuild() {}

                @Override
                public void close() {}

                @Override
                public void tip(List<IChatComponent> lines, int x, int y) {}

                @Override
                public void repaintPalette() {}
            };
            SettingsWindow window = new SettingsWindow(host);
            window.show(SettingsWindow.VOICE);
            assertTrue(window.open());
            window.select("stt");
            window.select("theme");
            window.select("provider");
            window.hide();
            assertFalse(window.open());
        } finally {
            ForgePlatformHelper.setConfigDir(null);
            deleteRecursive(tempDir);
        }
    }

    @Test
    public void chatCardsProcessLineAndSetupDraft() {
        String prevTheme = UiTheme.current().id();
        try {
            SetupDraft summon = SetupDraft.summonDefaults();
            assertFalse(summon.changed(SetupDraft.Item.MODE));
            summon.set(SetupDraft.Item.MODE, Boolean.TRUE);
            assertTrue(summon.changed(SetupDraft.Item.MODE));

            EntryId persona = EntryId.parse("local:default");
            SetupDraft editing = SetupDraft.current(persona, null, null, false);
            assertFalse(editing.changed(SetupDraft.Item.PERSONA));
            assertEquals(persona, editing.value(SetupDraft.Item.PERSONA));

            ProcessLine.Step thought = ProcessLine.Step.thought("thinking", 1000L, 5000L);
            List<ProcessLine.Wait> waits = List.of(new ProcessLine.Wait(2000L, 3500L));
            assertEquals(2500L, thought.millis(6000L, waits));

            UiTheme.set("light");
            NumenTheme.Colors light = HostThemeColors.current();
            UiTheme.set("dark");
            NumenTheme.Colors dark = HostThemeColors.current();
            assertTrue(light.panelBg() != dark.panelBg());
        } finally {
            UiTheme.set(prevTheme);
        }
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
