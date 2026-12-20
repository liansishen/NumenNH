package com.liansishen.numen.api.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.inventory.Slot;

import com.liansishen.numen.api.agent.request.BodySnapshot;
import com.liansishen.numen.api.client.agent.KnownSkins;
import com.liansishen.numen.api.client.agent.NumenRoster;
import com.liansishen.numen.api.client.data.ClientNumenState;
import com.liansishen.numen.api.client.data.ClientPrefs;
import com.liansishen.numen.api.client.screen.settings.HostThemeColors;
import com.liansishen.numen.api.client.skin.CompanionFace;
import com.liansishen.numen.api.client.skin.PlayerFace;
import com.liansishen.numen.api.client.ui.IDrawSurface;
import com.liansishen.numen.api.client.ui.PanelPalette;
import com.liansishen.numen.api.client.ui.frame.Frame;
import com.liansishen.numen.api.client.ui.mc.McDrawSurface;
import com.liansishen.numen.api.client.ui.part.SlotWindow;
import com.liansishen.numen.api.compat.EquipSlot;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.GuiGraphics;
import com.liansishen.numen.api.data.ModLanguageData.Keys;
import com.liansishen.numen.api.entity.BackpackMenu;
import com.liansishen.numen.api.network.payload.BackpackOpenPayload;

/**
 * 1.7.10 同伴背包容器界面（4 护甲槽 + 27 主背包 + 9 快捷栏，无副手槽）。
 */
public final class BackpackScreen extends GuiContainer implements CrosshairCover {

    private static final int HOTBAR_CLEAR = 26;
    private static final Map<EquipSlot, String> EMPTY_WORN = Map.of(
        EquipSlot.HEAD, "helmet",
        EquipSlot.CHEST, "chestplate",
        EquipSlot.LEGS, "leggings",
        EquipSlot.FEET, "boots");

    private final UUID her;
    private final BackpackMenu menu;
    private final Frame frame = new Frame(ClientPrefs::motion);
    private boolean closingBack;

    private BackpackScreen(BackpackMenu menu, UUID her) {
        super(menu);
        this.menu = menu;
        this.her = her;
        this.xSize = BackpackMenu.WIDTH;
        this.ySize = BackpackMenu.HEIGHT;
    }

    public static void open(BackpackOpenPayload p) {
        Minecraft mc = ClientMc.mc();
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        EntityClientPlayerMP me = mc.thePlayer;
        Entity entity = mc.theWorld.getEntityByID(p.entityId());
        if (!(entity instanceof EntityPlayer body)) {
            return;
        }
        InventoryBasic placeholder = new InventoryBasic(body.getCommandSenderName(), false, body.inventory.getSizeInventory());
        BackpackMenu menu = new BackpackMenu(me.inventory, placeholder, body, () -> {});
        menu.windowId = p.containerId();
        me.openContainer = menu;
        mc.displayGuiScreen(new BackpackScreen(menu, body.getUniqueID()));
    }

    @Override
    public void initGui() {
        super.initGui();
        this.guiTop = Math.max(2, Math.min(this.guiTop, this.height - HOTBAR_CLEAR - this.ySize));
    }

    @Override
    public void drawDefaultBackground() {
        // 不压暗世界
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        // 标题与标签随 SlotWindow 绘制
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        GuiGraphics g = new GuiGraphics();
        IDrawSurface s = new McDrawSurface(g, this.fontRendererObj);
        frame.begin(s, PanelPalette.of(UiTheme.current().isDark(), PanelPalette.DEFAULT_ACCENT), mouseX, mouseY,
            System.currentTimeMillis());
        SlotWindow.render(frame, window(), this.guiLeft, this.guiTop, this::closeToCompanion);
    }

    @SuppressWarnings("unchecked")
    private List<SlotWindow.Cell> cells() {
        int held = ClientNumenState.get(her).map(BodySnapshot::selectedSlot).orElse(-1);
        List<Slot> slots = (List<Slot>) this.menu.inventorySlots;
        List<SlotWindow.Cell> cells = new ArrayList<>(slots.size());
        for (Slot slot : slots) {
            boolean worn = slot instanceof BackpackMenu.Worn;
            cells.add(new SlotWindow.Cell(
                slot.xDisplayPosition - 1,
                slot.yDisplayPosition - 1,
                worn && !slot.getHasStack() ? EMPTY_WORN.get(((BackpackMenu.Worn) slot).equipment()) : null,
                !worn && menu.hers(slot) && slot.getSlotIndex() == held));
        }
        return cells;
    }

    private SlotWindow.Model window() {
        EntityPlayer me = this.mc.thePlayer;
        String name = NumenRoster.instance().name(her);
        return new SlotWindow.Model(
            her.toString(),
            this.xSize,
            this.ySize,
            BackpackMenu.HEAD_Y,
            BackpackMenu.HEAD_H,
            CompanionFace.face(her, KnownSkins.of(her)),
            name == null ? "" : name,
            ClientMc.i18n(Keys.PANE_BACKPACK),
            ClientMc.i18n(Keys.PANE_CLOSE),
            BackpackMenu.CELL,
            cells(),
            BackpackMenu.RULE_Y,
            new SlotWindow.Label(
                PlayerFace.of(KnownSkins.of(me.getUniqueID())),
                ClientMc.i18n(Keys.BACKPACK_YOU),
                BackpackMenu.LABEL_Y,
                BackpackMenu.LABEL_H));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        super.drawScreen(mouseX, mouseY, partialTicks);
        String tip = frame.tipAt(mouseX, mouseY);
        if (tip != null) {
            GuiGraphics g = new GuiGraphics();
            HoverTip.draw(g, new McDrawSurface(g, this.fontRendererObj), HostThemeColors.current(),
                this.fontRendererObj, List.of(McText.literal(tip)), mouseX, mouseY, this.width, this.height);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (button == 0 && frame.click(mouseX, mouseY)) {
            return;
        }
        super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public float crosshairAlpha() {
        return 0f;
    }

    private void closeToCompanion() {
        if (closingBack) {
            return;
        }
        closingBack = true;
        if (this.mc != null && this.mc.thePlayer != null) {
            this.mc.thePlayer.closeScreen();
        }
        NumenScreen.open(her);
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1 || keyCode == this.mc.gameSettings.keyBindInventory.getKeyCode()) {
            closeToCompanion();
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
