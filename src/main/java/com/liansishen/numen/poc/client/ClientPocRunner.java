package com.liansishen.numen.poc.client;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;

import com.liansishen.numen.NumenMod;
import com.liansishen.numen.api.client.agent.ClientCompanions;
import com.liansishen.numen.api.client.agent.NumenRoster;
import com.liansishen.numen.api.client.screen.NumenScreen;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * 仅在客户端 {@code -Dnumen.client.autocheck=true} 时启用的实机进世界自检器。
 * 严格隔离在 {@code poc.client} 包内，仅由 {@code ClientProxy} 引用。
 */
public final class ClientPocRunner {

    private static final String WORLD_FOLDER = "numen_client_poc";
    private static final String WORLD_NAME = "Numen Client PoC";

    private static final long MENU_TIMEOUT_MS = 240_000L;
    private static final long ENTER_TIMEOUT_MS = 180_000L;
    private static final long SHOT_TIMEOUT_MS = 10_000L;
    private static final long NEI_TIMEOUT_MS = 30_000L;
    private static final int MAX_SETTLE_TICKS = 160;
    private static final int MIN_SETTLE_TICKS = 40;
    private static final int MIN_RENDER_FRAMES = 5;
    private static final int MAX_UI_TICKS = 80;
    private static final int MIN_UI_TICKS = 10;
    private static final int MIN_UI_FRAMES = 5;
    private static final int SHUTDOWN_WAIT_TICKS = 15;

    private enum State {
        WAIT_MAIN_MENU,
        ENTERING_WORLD,
        IN_WORLD_SETTLE,
        WAIT_WORLD_SHOT,
        OPEN_NUMEN_UI,
        SETTLE_NUMEN_UI,
        WAIT_UI_SHOT,
        VERIFY_NEI,
        VERIFY_CROPSNH,
        VERIFY_FORESTRY,
        VERIFY_TCONSTRUCT,
        VERIFY_GREGTECH,
        VERIFY_THAUMCRAFT,
        LEAVING_WORLD,
        SHUTDOWN_WAIT,
        STAY_IN_WORLD,
        DONE
    }

    private final boolean stayInWorld;
    private final String worldFolder;
    private final String worldName;
    private final boolean flat;
    private final boolean peaceful;
    private State state = State.WAIT_MAIN_MENU;
    private long stateStartMs = System.currentTimeMillis();
    private int hudFrames;
    private int worldLastFrames;
    private int inWorldTicks;
    private int uiTicks;
    private int uiRenderFrames;
    private int shutdownTicks;
    private String pendingShot;
    private State nextAfterShot;
    private boolean failed;

    public ClientPocRunner() {
        this(false);
    }

    public ClientPocRunner(boolean stayInWorld) {
        this.stayInWorld = stayInWorld;
        String customWorld = System.getProperty("numen.client.world");
        this.worldFolder = (customWorld != null && !customWorld.isBlank()) ? customWorld.trim() : WORLD_FOLDER;
        this.flat = Boolean.getBoolean("numen.client.flat");
        this.peaceful = Boolean.getBoolean("numen.client.peaceful");
        this.worldName = this.flat
            ? "Numen Flat Test"
            : (this.worldFolder.equals(WORLD_FOLDER) ? WORLD_NAME : this.worldFolder);
    }

    private void transition(State next) {
        this.state = next;
        this.stateStartMs = System.currentTimeMillis();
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
        NumenMod.LOG.error("[NUMEN-CLIENT-POC] FAILED", error);
        FMLCommonHandler.instance().exitJava(1, true);
    }

    @SubscribeEvent
    public void onRenderOverlayPost(RenderGameOverlayEvent.Post event) {
        if (this.failed || this.state == State.DONE) {
            return;
        }
        if (event.type == RenderGameOverlayEvent.ElementType.ALL
            && (this.state == State.IN_WORLD_SETTLE || this.state == State.WAIT_WORLD_SHOT)) {
            this.hudFrames++;
        }
    }

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        if (this.failed || this.state == State.DONE) {
            return;
        }
        if (this.state == State.IN_WORLD_SETTLE || this.state == State.WAIT_WORLD_SHOT) {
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
            if (this.state == State.SETTLE_NUMEN_UI && mc.currentScreen instanceof NumenScreen) {
                this.uiRenderFrames++;
            }
            if (this.pendingShot != null) {
                String shotName = this.pendingShot;
                State next = this.nextAfterShot;
                this.pendingShot = null;
                this.nextAfterShot = null;
                File baseDir = screenshotDir(mc);
                IChatComponent result = ScreenShotHelper.saveScreenshot(
                    baseDir,
                    shotName,
                    mc.displayWidth,
                    mc.displayHeight,
                    mc.getFramebuffer());
                File expected = new File(new File(baseDir, "screenshots"), shotName);
                NumenMod.LOG.info(
                    "[NUMEN-CLIENT-POC] Saved screenshot {} -> {} ({})",
                    shotName,
                    expected.getAbsolutePath(),
                    result == null ? "null" : result.getUnformattedText());
                if (next == State.LEAVING_WORLD || next == State.VERIFY_NEI) {
                    mc.displayGuiScreen(null);
                    transition(next);
                } else if (next != null) {
                    transition(next);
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
            switch (this.state) {
                case WAIT_MAIN_MENU -> stepWaitMainMenu(mc);
                case ENTERING_WORLD -> stepEnteringWorld(mc);
                case IN_WORLD_SETTLE -> stepInWorldSettle(mc);
                case WAIT_WORLD_SHOT -> {
                    if (elapsedMs() > SHOT_TIMEOUT_MS) {
                        throw new AssertionError("Timed out waiting for world_entered.png screenshot");
                    }
                }
                case OPEN_NUMEN_UI -> stepOpenNumenUi(mc);
                case SETTLE_NUMEN_UI -> stepSettleNumenUi(mc);
                case WAIT_UI_SHOT -> {
                    if (elapsedMs() > SHOT_TIMEOUT_MS) {
                        throw new AssertionError("Timed out waiting for numen_workspace.png screenshot");
                    }
                }
                case VERIFY_NEI -> stepVerifyNei();
                case VERIFY_CROPSNH -> stepVerifyCropsNH(mc);
                case VERIFY_FORESTRY -> stepVerifyForestry(mc);
                case VERIFY_TCONSTRUCT -> stepVerifyTConstruct(mc);
                case VERIFY_GREGTECH -> stepVerifyGregTech(mc);
                case VERIFY_THAUMCRAFT -> stepVerifyThaumcraft(mc);
                case LEAVING_WORLD -> stepLeavingWorld(mc);
                case SHUTDOWN_WAIT -> stepShutdownWait(mc);
                case STAY_IN_WORLD -> stepStayInWorld(mc);
                case DONE -> {}
            }
        } catch (Throwable t) {
            fail(t);
        }
    }

    private static boolean isMainMenuScreen(GuiScreen screen) {
        return screen instanceof GuiMainMenu
            || (screen != null && "lumien.custommainmenu.gui.GuiCustom".equals(screen.getClass().getName()));
    }

    private void stepWaitMainMenu(Minecraft mc) {
        if (isMainMenuScreen(mc.currentScreen)) {
            NumenMod.LOG.info("[NUMEN-CLIENT-POC] Reached main menu ({})", mc.currentScreen.getClass().getName());
            if (mc.gameSettings != null) {
                mc.gameSettings.pauseOnLostFocus = false;
                if (this.peaceful) {
                    mc.gameSettings.difficulty = EnumDifficulty.PEACEFUL;
                }
            }
            WorldSettings settings = new WorldSettings(
                12345L,
                WorldSettings.GameType.CREATIVE,
                !this.flat,
                false,
                this.flat ? WorldType.FLAT : WorldType.DEFAULT);
            settings.enableCommands();
            transition(State.ENTERING_WORLD);
            mc.launchIntegratedServer(this.worldFolder, this.worldName, settings);
            return;
        }
        if (elapsedMs() > MENU_TIMEOUT_MS) {
            throw new AssertionError(
                "Timed out waiting for GuiMainMenu after " + MENU_TIMEOUT_MS + "ms; currentScreen="
                    + mc.currentScreen);
        }
    }

    private void stepEnteringWorld(Minecraft mc) {
        if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) {
            mc.displayGuiScreen(null);
        }
        if (mc.theWorld != null
            && mc.thePlayer != null
            && mc.isSingleplayer()
            && mc.getIntegratedServer() != null
            && mc.getIntegratedServer().isServerRunning()
            && mc.currentScreen == null) {
            if (this.peaceful) {
                if (mc.gameSettings != null) {
                    mc.gameSettings.difficulty = EnumDifficulty.PEACEFUL;
                }
                mc.getIntegratedServer().func_147139_a(EnumDifficulty.PEACEFUL);
                mc.theWorld.difficultySetting = EnumDifficulty.PEACEFUL;
            }
            this.hudFrames = 0;
            this.worldLastFrames = 0;
            this.inWorldTicks = 0;
            int px = MathHelper.floor_double(mc.thePlayer.posX);
            int py = MathHelper.floor_double(mc.thePlayer.posY);
            int pz = MathHelper.floor_double(mc.thePlayer.posZ);
            boolean chunkLoaded = mc.theWorld.blockExists(px, 64, pz);
            NumenMod.LOG.info(
                "[NUMEN-CLIENT-POC] Entered world (dim={}, pos=({},{},{}), chunkLoaded={}, served={}, worldType={}, difficulty={}, forestryLoaded={}, cropsnhLoaded={})",
                mc.thePlayer.dimension,
                px,
                py,
                pz,
                chunkLoaded,
                ClientCompanions.served(),
                mc.theWorld.getWorldInfo().getTerrainType().getWorldTypeName(),
                mc.theWorld.difficultySetting,
                Loader.isModLoaded("Forestry"),
                Loader.isModLoaded("cropsnh"));
            transition(State.IN_WORLD_SETTLE);
            return;
        }
        if (elapsedMs() > ENTER_TIMEOUT_MS) {
            throw new AssertionError(
                "Timed out entering singleplayer world after " + ENTER_TIMEOUT_MS + "ms (world="
                    + (mc.theWorld != null) + ", player=" + (mc.thePlayer != null) + ", screen="
                    + mc.currentScreen + ")");
        }
    }

    private void stepInWorldSettle(Minecraft mc) {
        if (mc.theWorld == null || mc.thePlayer == null) {
            throw new AssertionError("World or player became null while settling in world");
        }
        if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) {
            mc.displayGuiScreen(null);
        }
        this.inWorldTicks++;
        int px = MathHelper.floor_double(mc.thePlayer.posX);
        int pz = MathHelper.floor_double(mc.thePlayer.posZ);
        boolean chunkLoaded = mc.theWorld.blockExists(px, 64, pz);
        boolean served = ClientCompanions.served();
        String worldId = NumenRoster.instance().worldId();
        boolean rosterReady = worldId != null && !worldId.isBlank();
        if (this.inWorldTicks >= MIN_SETTLE_TICKS
            && chunkLoaded
            && this.hudFrames >= MIN_RENDER_FRAMES
            && this.worldLastFrames >= MIN_RENDER_FRAMES
            && served
            && rosterReady) {
            if (this.stayInWorld) {
                NumenMod.LOG.info(
                    "[NUMEN-CLIENT-POC] Auto-join ready; staying in world (dim={}, pos=({}, {}, {}), served={}, worldId={})",
                    mc.thePlayer.dimension,
                    String.format("%.2f", mc.thePlayer.posX),
                    String.format("%.2f", mc.thePlayer.posY),
                    String.format("%.2f", mc.thePlayer.posZ),
                    served,
                    worldId);
                this.inWorldTicks = 0;
                transition(State.STAY_IN_WORLD);
                return;
            }
            NumenMod.LOG.info(
                "[NUMEN-CLIENT-POC] World settled (dim={}, pos=({}, {}, {}), hudFrames={}, worldLastFrames={}, served={}, worldId={})",
                mc.thePlayer.dimension,
                String.format("%.2f", mc.thePlayer.posX),
                String.format("%.2f", mc.thePlayer.posY),
                String.format("%.2f", mc.thePlayer.posZ),
                this.hudFrames,
                this.worldLastFrames,
                served,
                worldId);
            this.pendingShot = "world_entered.png";
            this.nextAfterShot = State.OPEN_NUMEN_UI;
            transition(State.WAIT_WORLD_SHOT);
            return;
        }
        if (this.inWorldTicks >= MAX_SETTLE_TICKS) {
            throw new AssertionError(
                "World settle timed out after " + MAX_SETTLE_TICKS + " ticks (chunkLoaded=" + chunkLoaded
                    + ", hudFrames=" + this.hudFrames + ", worldLastFrames=" + this.worldLastFrames
                    + ", served=" + served + ", worldId=" + worldId + ")");
        }
    }

    private void stepOpenNumenUi(Minecraft mc) {
        NumenScreen.openWorkspace();
        if (!(mc.currentScreen instanceof NumenScreen)) {
            throw new AssertionError(
                "NumenScreen.openWorkspace() did not open NumenScreen; currentScreen=" + mc.currentScreen);
        }
        this.uiTicks = 0;
        this.uiRenderFrames = 0;
        transition(State.SETTLE_NUMEN_UI);
    }

    private void stepSettleNumenUi(Minecraft mc) {
        if (!(mc.currentScreen instanceof NumenScreen)) {
            throw new AssertionError("NumenScreen closed unexpectedly; currentScreen=" + mc.currentScreen);
        }
        this.uiTicks++;
        if (this.uiTicks >= MIN_UI_TICKS && this.uiRenderFrames >= MIN_UI_FRAMES) {
            NumenMod.LOG.info(
                "[NUMEN-CLIENT-POC] NumenScreen workspace rendered OK (uiTicks={}, uiRenderFrames={})",
                this.uiTicks,
                this.uiRenderFrames);
            this.pendingShot = "numen_workspace.png";
            this.nextAfterShot = (!this.stayInWorld && Loader.isModLoaded("NotEnoughItems"))
                ? State.VERIFY_NEI
                : nextCheckAfter(State.VERIFY_NEI);
            transition(State.WAIT_UI_SHOT);
            return;
        }
        if (this.uiTicks >= MAX_UI_TICKS) {
            throw new AssertionError(
                "NumenScreen settle timed out after " + MAX_UI_TICKS + " ticks (uiRenderFrames="
                    + this.uiRenderFrames + ")");
        }
    }

    private State nextCheckAfter(State current) {
        if (this.stayInWorld) {
            return State.LEAVING_WORLD;
        }
        if (current == State.VERIFY_NEI && Loader.isModLoaded("cropsnh")) {
            CropsNHCheckBridge.reset();
            return State.VERIFY_CROPSNH;
        }
        if ((current == State.VERIFY_NEI || current == State.VERIFY_CROPSNH) && Loader.isModLoaded("Forestry")) {
            ForestryCheckBridge.reset();
            return State.VERIFY_FORESTRY;
        }
        if ((current == State.VERIFY_NEI || current == State.VERIFY_CROPSNH || current == State.VERIFY_FORESTRY)
            && Loader.isModLoaded("TConstruct")) {
            TConstructCheckBridge.reset();
            return State.VERIFY_TCONSTRUCT;
        }
        if ((current == State.VERIFY_NEI || current == State.VERIFY_CROPSNH
            || current == State.VERIFY_FORESTRY || current == State.VERIFY_TCONSTRUCT)
            && Loader.isModLoaded("gregtech")) {
            GregTechCheckBridge.reset();
            return State.VERIFY_GREGTECH;
        }
        if ((current == State.VERIFY_NEI || current == State.VERIFY_CROPSNH
            || current == State.VERIFY_FORESTRY || current == State.VERIFY_TCONSTRUCT
            || current == State.VERIFY_GREGTECH)
            && Loader.isModLoaded("Thaumcraft")) {
            ThaumcraftCheckBridge.reset();
            return State.VERIFY_THAUMCRAFT;
        }
        return State.LEAVING_WORLD;
    }

    private void stepVerifyNei() {
        if (NeiCheckBridge.isReady()) {
            NeiCheckBridge.verify();
            transition(nextCheckAfter(State.VERIFY_NEI));
            return;
        }
        if (elapsedMs() > NEI_TIMEOUT_MS) {
            throw new AssertionError("Timed out waiting for NEI ItemList and handlers after " + NEI_TIMEOUT_MS + "ms");
        }
    }

    private void stepVerifyCropsNH(Minecraft mc) {
        if (mc.gameSettings != null) {
            mc.gameSettings.pauseOnLostFocus = false;
        }
        if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) {
            mc.displayGuiScreen(null);
        }
        if (CropsNHCheckBridge.step()) {
            transition(nextCheckAfter(State.VERIFY_CROPSNH));
        }
    }

    private void stepVerifyForestry(Minecraft mc) {
        if (mc.gameSettings != null) {
            mc.gameSettings.pauseOnLostFocus = false;
        }
        if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) {
            mc.displayGuiScreen(null);
        }
        if (ForestryCheckBridge.step()) {
            transition(nextCheckAfter(State.VERIFY_FORESTRY));
        }
    }

    private void stepVerifyTConstruct(Minecraft mc) {
        if (mc.gameSettings != null) {
            mc.gameSettings.pauseOnLostFocus = false;
        }
        if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) {
            mc.displayGuiScreen(null);
        }
        if (TConstructCheckBridge.step()) {
            transition(nextCheckAfter(State.VERIFY_TCONSTRUCT));
        }
    }

    private void stepVerifyGregTech(Minecraft mc) {
        if (mc.gameSettings != null) {
            mc.gameSettings.pauseOnLostFocus = false;
        }
        if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) {
            mc.displayGuiScreen(null);
        }
        if (GregTechCheckBridge.step()) {
            transition(nextCheckAfter(State.VERIFY_GREGTECH));
        }
    }

    private void stepVerifyThaumcraft(Minecraft mc) {
        if (mc.gameSettings != null) {
            mc.gameSettings.pauseOnLostFocus = false;
        }
        if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) {
            mc.displayGuiScreen(null);
        }
        if (ThaumcraftCheckBridge.step()) {
            transition(State.LEAVING_WORLD);
        }
    }

    private static final class NeiCheckBridge {

        static boolean isReady() {
            return com.liansishen.numen.plugins.nei.NeiSelfCheck.isReady();
        }

        static void verify() {
            com.liansishen.numen.plugins.nei.NeiSelfCheck.verify();
        }
    }

    private static final class CropsNHCheckBridge {

        static void reset() {
            com.liansishen.numen.plugins.cropsnh.CropsNHSelfCheck.reset();
        }

        static boolean step() {
            return com.liansishen.numen.plugins.cropsnh.CropsNHSelfCheck.step();
        }
    }

    private static final class ForestryCheckBridge {

        static void reset() {
            com.liansishen.numen.plugins.forestry.ForestrySelfCheck.reset();
        }

        static boolean step() {
            return com.liansishen.numen.plugins.forestry.ForestrySelfCheck.step();
        }
    }

    private static final class TConstructCheckBridge {

        static void reset() {
            com.liansishen.numen.plugins.tconstruct.TConstructSelfCheck.reset();
        }

        static boolean step() {
            return com.liansishen.numen.plugins.tconstruct.TConstructSelfCheck.step();
        }
    }

    private static final class GregTechCheckBridge {

        static void reset() {
            com.liansishen.numen.plugins.gregtech.GregTechSelfCheck.reset();
        }

        static boolean step() {
            return com.liansishen.numen.plugins.gregtech.GregTechSelfCheck.step();
        }
    }

    private static final class ThaumcraftCheckBridge {

        static void reset() {
            com.liansishen.numen.plugins.thaumcraft.ThaumcraftSelfCheck.reset();
        }

        static boolean step() {
            return com.liansishen.numen.plugins.thaumcraft.ThaumcraftSelfCheck.step();
        }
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

    private void stepStayInWorld(Minecraft mc) {
        if (mc.gameSettings != null) {
            mc.gameSettings.pauseOnLostFocus = false;
        }
        this.inWorldTicks++;
        if (this.inWorldTicks <= 200 && mc.currentScreen instanceof GuiIngameMenu) {
            mc.displayGuiScreen(null);
        }
        if (this.pendingShot != null) {
            return;
        }
        String custom = System.getProperty("numen.client.screenshotDir");
        if (custom == null || custom.isBlank()) {
            return;
        }
        File req = new File(custom, "capture.request");
        if (!req.isFile()) {
            return;
        }
        try {
            String content = Files.readString(req.toPath(), StandardCharsets.UTF_8);
            String firstLine = content.lines().findFirst().orElse("").trim();
            Files.deleteIfExists(req.toPath());
            String shotName = firstLine.isEmpty() ? "mcp_action.png" : firstLine;
            this.pendingShot = shotName;
            this.nextAfterShot = State.STAY_IN_WORLD;
            NumenMod.LOG.info("[NUMEN-CLIENT-POC] Queued on-demand screenshot {}", shotName);
        } catch (Throwable t) {
            NumenMod.LOG.warn("[NUMEN-CLIENT-POC] Failed to read capture.request", t);
        }
    }

    private void stepShutdownWait(Minecraft mc) {
        this.shutdownTicks++;
        if (this.shutdownTicks >= SHUTDOWN_WAIT_TICKS) {
            if (ClientCompanions.served()) {
                throw new AssertionError("ClientCompanions.served() remained true after leaving world");
            }
            NumenMod.LOG.info("[NUMEN-CLIENT-POC] ALL CHECKS PASSED");
            this.state = State.DONE;
            mc.shutdown();
        }
    }
}
