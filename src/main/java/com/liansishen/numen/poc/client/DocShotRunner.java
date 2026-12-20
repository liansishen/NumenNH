package com.liansishen.numen.poc.client;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;

import com.liansishen.numen.NumenMod;
import com.liansishen.numen.api.agent.llm.ConnectionProfile;
import com.liansishen.numen.api.client.agent.ClientCompanions;
import com.liansishen.numen.api.client.agent.NumenRoster;
import com.liansishen.numen.api.client.screen.NumenScreen;
import com.liansishen.numen.api.client.screen.chat.ChatPage;
import com.liansishen.numen.api.client.screen.settings.McpFormPanel;
import com.liansishen.numen.api.client.screen.settings.ProfileFormPanel;
import com.liansishen.numen.api.client.screen.settings.SettingsWindow;
import com.liansishen.numen.api.entity.SummonSetup;
import com.liansishen.numen.api.network.NumenNetwork;
import com.liansishen.numen.api.network.payload.SummonRequestPayload;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * 仅在 {@code -Dnumen.client.docshots=true} 时启用的文档截图采集器。
 * 自动进入开发存档、确保至少存在 1 位同伴，并按顺序打开全部可配置界面保存 15 张高清中文截图。
 */
public final class DocShotRunner {

    private static final String WORLD_FOLDER = "numen_client_poc";
    private static final String WORLD_NAME = "Numen Client PoC";

    private static final long MENU_TIMEOUT_MS = 240_000L;
    private static final long ENTER_TIMEOUT_MS = 180_000L;
    private static final long SHOT_TIMEOUT_MS = 15_000L;
    private static final int MAX_SETTLE_TICKS = 160;
    private static final int MIN_SETTLE_TICKS = 40;
    private static final int MAX_COMPANION_WAIT_TICKS = 160;
    private static final int SHUTDOWN_WAIT_TICKS = 15;

    private record ShotStep(String fileName, int settleTicks, int minFrames, Runnable action) {}

    private enum State {
        WAIT_MAIN_MENU,
        ENTERING_WORLD,
        IN_WORLD_SETTLE,
        WAIT_COMPANION,
        SETUP_SHOT,
        SETTLE_SHOT,
        WAIT_SHOT_SAVED,
        LEAVING_WORLD,
        SHUTDOWN_WAIT,
        DONE
    }

    private State state = State.WAIT_MAIN_MENU;
    private long stateStartMs = System.currentTimeMillis();
    private int hudFrames;
    private int worldLastFrames;
    private int ticks;
    private int renderFrames;
    private int shutdownTicks;
    private boolean summonSent;
    private UUID targetCompanion;
    private List<ShotStep> shots = List.of();
    private int shotIndex;
    private String pendingShot;
    private boolean failed;

    private void transition(State next) {
        this.state = next;
        this.stateStartMs = System.currentTimeMillis();
        this.ticks = 0;
        this.renderFrames = 0;
    }

    private long elapsedMs() {
        return System.currentTimeMillis() - this.stateStartMs;
    }

    private File screenshotDir(Minecraft mc) {
        String custom = System.getProperty("numen.client.screenshotDir");
        File dir = (custom != null && !custom.isBlank()) ? new File(custom) : mc.mcDataDir;
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    private void fail(Throwable error) {
        if (this.failed) {
            return;
        }
        this.failed = true;
        this.state = State.DONE;
        NumenMod.LOG.error("[NUMEN-DOC-SHOTS] FAILED", error);
        FMLCommonHandler.instance().exitJava(1, true);
    }

    @SubscribeEvent
    public void onRenderOverlayPost(RenderGameOverlayEvent.Post event) {
        if (this.failed || this.state == State.DONE) {
            return;
        }
        if (event.type == RenderGameOverlayEvent.ElementType.ALL && this.state == State.IN_WORLD_SETTLE) {
            this.hudFrames++;
        }
    }

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        if (this.failed || this.state == State.DONE) {
            return;
        }
        if (this.state == State.IN_WORLD_SETTLE) {
            this.worldLastFrames++;
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (this.failed || this.state == State.DONE || event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        try {
            if (this.state == State.SETTLE_SHOT && mc.currentScreen instanceof NumenScreen) {
                this.renderFrames++;
            }
            if (this.pendingShot != null) {
                String shotName = this.pendingShot;
                this.pendingShot = null;
                File baseDir = screenshotDir(mc);
                IChatComponent result = ScreenShotHelper.saveScreenshot(
                    baseDir,
                    shotName,
                    mc.displayWidth,
                    mc.displayHeight,
                    mc.getFramebuffer());
                File expected = new File(new File(baseDir, "screenshots"), shotName);
                NumenMod.LOG.info(
                    "[NUMEN-DOC-SHOTS] Saved {}/{} {} ({}x{}) -> {} ({})",
                    this.shotIndex + 1,
                    this.shots.size(),
                    shotName,
                    mc.displayWidth,
                    mc.displayHeight,
                    expected.getAbsolutePath(),
                    result == null ? "null" : result.getUnformattedText());
                if (!expected.isFile() || expected.length() == 0L) {
                    throw new AssertionError("Screenshot file missing or empty: " + expected.getAbsolutePath());
                }
                this.shotIndex++;
                if (this.shotIndex >= this.shots.size()) {
                    mc.displayGuiScreen(null);
                    transition(State.LEAVING_WORLD);
                } else {
                    transition(State.SETUP_SHOT);
                }
            }
        } catch (Throwable t) {
            fail(t);
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (this.failed || this.state == State.DONE || event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        try {
            if (mc.gameSettings != null) {
                mc.gameSettings.pauseOnLostFocus = false;
            }
            if (mc.currentScreen instanceof GuiIngameMenu) {
                mc.displayGuiScreen(null);
            }
            switch (this.state) {
                case WAIT_MAIN_MENU -> stepWaitMainMenu(mc);
                case ENTERING_WORLD -> stepEnteringWorld(mc);
                case IN_WORLD_SETTLE -> stepInWorldSettle(mc);
                case WAIT_COMPANION -> stepWaitCompanion(mc);
                case SETUP_SHOT -> stepSetupShot(mc);
                case SETTLE_SHOT -> stepSettleShot(mc);
                case WAIT_SHOT_SAVED -> {
                    if (elapsedMs() > SHOT_TIMEOUT_MS) {
                        throw new AssertionError("Timed out waiting to save screenshot index " + this.shotIndex);
                    }
                }
                case LEAVING_WORLD -> stepLeavingWorld(mc);
                case SHUTDOWN_WAIT -> stepShutdownWait(mc);
                case DONE -> {}
            }
        } catch (Throwable t) {
            fail(t);
        }
    }

    private void stepWaitMainMenu(Minecraft mc) {
        if (mc.currentScreen instanceof GuiMainMenu) {
            NumenMod.LOG.info("[NUMEN-DOC-SHOTS] Reached GuiMainMenu, entering {}", WORLD_FOLDER);
            transition(State.ENTERING_WORLD);
            mc.launchIntegratedServer(
                WORLD_FOLDER,
                WORLD_NAME,
                new WorldSettings(12345L, WorldSettings.GameType.CREATIVE, true, false, WorldType.DEFAULT));
            return;
        }
        if (elapsedMs() > MENU_TIMEOUT_MS) {
            throw new AssertionError("Timed out waiting for GuiMainMenu; currentScreen=" + mc.currentScreen);
        }
    }

    private void stepEnteringWorld(Minecraft mc) {
        if (mc.theWorld != null
            && mc.thePlayer != null
            && mc.isSingleplayer()
            && mc.getIntegratedServer() != null
            && mc.getIntegratedServer().isServerRunning()
            && mc.currentScreen == null) {
            this.hudFrames = 0;
            this.worldLastFrames = 0;
            transition(State.IN_WORLD_SETTLE);
            return;
        }
        if (elapsedMs() > ENTER_TIMEOUT_MS) {
            throw new AssertionError("Timed out entering singleplayer world");
        }
    }

    private void stepInWorldSettle(Minecraft mc) {
        if (mc.theWorld == null || mc.thePlayer == null) {
            throw new AssertionError("World or player became null while settling");
        }
        this.ticks++;
        int px = MathHelper.floor_double(mc.thePlayer.posX);
        int pz = MathHelper.floor_double(mc.thePlayer.posZ);
        boolean chunkLoaded = mc.theWorld.blockExists(px, 64, pz);
        boolean served = ClientCompanions.served();
        String worldId = NumenRoster.instance().worldId();
        boolean rosterReady = worldId != null && !worldId.isBlank();
        if (this.ticks >= MIN_SETTLE_TICKS
            && chunkLoaded
            && this.hudFrames >= 5
            && this.worldLastFrames >= 5
            && served
            && rosterReady) {
            transition(State.WAIT_COMPANION);
            return;
        }
        if (this.ticks >= MAX_SETTLE_TICKS) {
            throw new AssertionError(
                "World settle timed out (chunkLoaded=" + chunkLoaded + ", served=" + served + ", worldId=" + worldId
                    + ")");
        }
    }

    private void stepWaitCompanion(Minecraft mc) {
        var entries = NumenRoster.instance().entries();
        if (!entries.isEmpty()) {
            this.targetCompanion = entries.iterator().next().uuid();
            NumenMod.LOG.info("[NUMEN-DOC-SHOTS] Using companion {} for screenshots", this.targetCompanion);
            this.shots = buildShots(mc);
            this.shotIndex = 0;
            transition(State.SETUP_SHOT);
            return;
        }
        if (!this.summonSent) {
            this.summonSent = true;
            NumenMod.LOG.info("[NUMEN-DOC-SHOTS] Roster empty, summoning NumenBot");
            NumenNetwork.sendToServer(new SummonRequestPayload("NumenBot", new SummonSetup(false)));
        }
        this.ticks++;
        if (this.ticks >= MAX_COMPANION_WAIT_TICKS) {
            throw new AssertionError("Timed out waiting for summoned companion to enter roster");
        }
    }

    private void stepSetupShot(Minecraft mc) {
        ShotStep step = this.shots.get(this.shotIndex);
        NumenMod.LOG.info(
            "[NUMEN-DOC-SHOTS] Preparing shot {}/{}: {}",
            this.shotIndex + 1,
            this.shots.size(),
            step.fileName());
        step.action().run();
        transition(State.SETTLE_SHOT);
    }

    private void stepSettleShot(Minecraft mc) {
        if (!(mc.currentScreen instanceof NumenScreen)) {
            throw new AssertionError(
                "Expected NumenScreen during " + this.shots.get(this.shotIndex).fileName() + ", got "
                    + mc.currentScreen);
        }
        ShotStep step = this.shots.get(this.shotIndex);
        this.ticks++;
        if ("14b-settings-brain-advanced.png".equals(step.fileName()) && this.ticks == 25) {
            SettingsWindow settings = settingsOf(mc);
            Object brainSection = sectionPage(settings, "brain");
            Object scroller = getField(brainSection, "scroller");
            setField(scroller, "offset", 999.0);
        }
        if (this.ticks >= step.settleTicks() && this.renderFrames >= step.minFrames()) {
            this.pendingShot = step.fileName();
            transition(State.WAIT_SHOT_SAVED);
        }
    }

    private List<ShotStep> buildShots(Minecraft mc) {
        return List.of(
            new ShotStep("01-workspace.png", 35, 12, () -> {
                NumenScreen.open(this.targetCompanion);
                NumenScreen screen = requireScreen(mc);
                ChatPage page = (ChatPage) getField(screen, "page");
                if (!page.paneOpen()) {
                    page.togglePane();
                }
            }),
            new ShotStep("02-companion-summon.png", 28, 10, () -> {
                NumenScreen screen = requireScreen(mc);
                invokeNoArgs(screen, "openSummon");
            }),
            new ShotStep("03-companion-edit.png", 28, 10, () -> {
                NumenScreen screen = requireScreen(mc);
                invokeByName(screen, "editCompanion", new Object[] { this.targetCompanion });
            }),
            new ShotStep("04-skin-picker.png", 28, 10, () -> {
                NumenScreen screen = requireScreen(mc);
                Object skinPanel = invokeNoArgs(screen, "skinPanel");
                invokeByName(screen, "openCard", new Object[] { skinPanel });
            }),
            new ShotStep("05-settings-provider.png", 30, 12, () -> {
                NumenScreen screen = requireScreen(mc);
                dismissModalAndSummon(screen);
                SettingsWindow settings = (SettingsWindow) getField(screen, "settings");
                settings.show("provider");
            }),
            new ShotStep("06-settings-provider-form.png", 75, 18, () -> {
                NumenScreen screen = requireScreen(mc);
                SettingsWindow settings = (SettingsWindow) getField(screen, "settings");
                Object providerSection = sectionPage(settings, "provider");
                ProfileFormPanel.Draft draft = new ProfileFormPanel.Draft();
                draft.name = "OpenAI 示例";
                draft.provider = "openai";
                draft.model = "gpt-4o";
                invokeByName(providerSection, "open", new Object[] { null, draft });
            }),
            new ShotStep("07-settings-provider-custom.png", 40, 12, () -> {
                NumenScreen screen = requireScreen(mc);
                SettingsWindow settings = (SettingsWindow) getField(screen, "settings");
                settings.show("provider");
                Object providerSection = sectionPage(settings, "provider");
                ProfileFormPanel.Draft draft = new ProfileFormPanel.Draft();
                draft.provider = ConnectionProfile.CUSTOM;
                invokeByName(providerSection, "open", new Object[] { null, draft });
            }),
            new ShotStep("08-settings-persona.png", 28, 10, () -> {
                SettingsWindow settings = settingsOf(mc);
                settings.show("persona");
            }),
            new ShotStep("09-settings-skills.png", 28, 10, () -> {
                SettingsWindow settings = settingsOf(mc);
                settings.show("skills");
            }),
            new ShotStep("10-settings-permission.png", 28, 10, () -> {
                SettingsWindow settings = settingsOf(mc);
                settings.show("permission");
            }),
            new ShotStep("11-settings-mcp-client.png", 28, 10, () -> {
                SettingsWindow settings = settingsOf(mc);
                settings.show("mcp");
            }),
            new ShotStep("12-settings-mcp-client-form.png", 28, 10, () -> {
                SettingsWindow settings = settingsOf(mc);
                Object mcpSection = sectionPage(settings, "mcp");
                invokeByName(mcpSection, "open", new Object[] { null, new McpFormPanel.Draft() });
            }),
            new ShotStep("13-settings-plugins.png", 28, 10, () -> {
                SettingsWindow settings = settingsOf(mc);
                settings.show("plugins");
            }),
            new ShotStep("14-settings-brain.png", 35, 12, () -> {
                SettingsWindow settings = settingsOf(mc);
                settings.show("brain");
                Object brainSection = sectionPage(settings, "brain");
                setField(brainSection, "advancedOpen", false);
            }),
            new ShotStep("14b-settings-brain-advanced.png", 45, 15, () -> {
                SettingsWindow settings = settingsOf(mc);
                Object brainSection = sectionPage(settings, "brain");
                setField(brainSection, "advancedOpen", true);
                Object scroller = getField(brainSection, "scroller");
                setField(scroller, "offset", 999.0);
            }),
            new ShotStep("15-settings-theme.png", 28, 10, () -> {
                SettingsWindow settings = settingsOf(mc);
                settings.show("theme");
            }));
    }

    private void stepLeavingWorld(Minecraft mc) {
        if (mc.theWorld != null) {
            mc.theWorld.sendQuittingDisconnectingPacket();
        }
        mc.loadWorld(null);
        mc.displayGuiScreen(new GuiMainMenu());
        this.shutdownTicks = 0;
        transition(State.SHUTDOWN_WAIT);
    }

    private void stepShutdownWait(Minecraft mc) {
        this.shutdownTicks++;
        if (this.shutdownTicks >= SHUTDOWN_WAIT_TICKS) {
            NumenMod.LOG.info("[NUMEN-DOC-SHOTS] ALL {} SCREENSHOTS SAVED", this.shots.size());
            this.state = State.DONE;
            mc.shutdown();
        }
    }

    private static NumenScreen requireScreen(Minecraft mc) {
        if (!(mc.currentScreen instanceof NumenScreen screen)) {
            throw new AssertionError("Expected NumenScreen, got " + mc.currentScreen);
        }
        return screen;
    }

    private static SettingsWindow settingsOf(Minecraft mc) {
        return (SettingsWindow) getField(requireScreen(mc), "settings");
    }

    @SuppressWarnings("unchecked")
    private static Object sectionPage(SettingsWindow settings, String id) {
        Map<String, ?> pages = (Map<String, ?>) getField(settings, "pages");
        Object page = pages.get(id);
        if (page == null) {
            throw new AssertionError("Settings section page not created yet: " + id);
        }
        return page;
    }

    private static void dismissModalAndSummon(NumenScreen screen) {
        if (getField(screen, "modalCard") != null) {
            invokeNoArgs(screen, "closeCard");
            setField(screen, "modalCard", null);
            Object cardBox = getField(screen, "cardBox");
            if (cardBox != null) {
                try {
                    Method snap = cardBox.getClass().getDeclaredMethod("snap", float.class);
                    snap.setAccessible(true);
                    snap.invoke(cardBox, 0f);
                } catch (ReflectiveOperationException ignored) {
                    // cardBox 若无 snap 方法，直接依靠 modalCard = null 与 rebuild 清除
                }
            }
        }
        setField(screen, "summonOpen", false);
        invokeNoArgs(screen, "rebuild");
    }

    private static Object getField(Object target, String name) {
        Class<?> cls = target.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            } catch (IllegalAccessException e) {
                throw new RuntimeException("Cannot read field " + name + " on " + target.getClass().getName(), e);
            }
        }
        throw new IllegalStateException("Field not found: " + name + " on " + target.getClass().getName());
    }

    private static void setField(Object target, String name, Object value) {
        Class<?> cls = target.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            } catch (IllegalAccessException e) {
                throw new RuntimeException("Cannot write field " + name + " on " + target.getClass().getName(), e);
            }
        }
        throw new IllegalStateException("Field not found: " + name + " on " + target.getClass().getName());
    }

    private static Object invokeNoArgs(Object target, String name) {
        return invokeByName(target, name, new Object[0]);
    }

    private static Object invokeByName(Object target, String name, Object[] args) {
        Class<?> cls = target.getClass();
        while (cls != null) {
            for (Method m : cls.getDeclaredMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != args.length) {
                    continue;
                }
                try {
                    m.setAccessible(true);
                    return m.invoke(target, args);
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(
                        "Cannot invoke " + name + " on " + target.getClass().getName(),
                        e);
                }
            }
            cls = cls.getSuperclass();
        }
        throw new IllegalStateException(
            "Method not found: " + name + "/" + args.length + " on " + target.getClass().getName());
    }
}
