package com.liansishen.numen.api.client.chat;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiScreen;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.liansishen.numen.api.agent.conversation.Conversation;
import com.liansishen.numen.api.client.NumenKeys;
import com.liansishen.numen.api.client.agent.ConversationStatuses;
import com.liansishen.numen.api.client.agent.Conversations;
import com.liansishen.numen.api.client.agent.NumenRoster;
import com.liansishen.numen.api.client.agent.StatusLine;
import com.liansishen.numen.api.client.data.ClientPrefs;
import com.liansishen.numen.api.client.screen.CrosshairCover;
import com.liansishen.numen.api.client.screen.UiTheme;
import com.liansishen.numen.api.client.ui.Ease;
import com.liansishen.numen.api.client.ui.PanelPalette;
import com.liansishen.numen.api.client.ui.SafeUi;
import com.liansishen.numen.api.client.ui.Tween;
import com.liansishen.numen.api.client.ui.frame.Frame;
import com.liansishen.numen.api.client.ui.mc.McDrawSurface;
import com.liansishen.numen.api.client.ui.part.Wheel;
import com.liansishen.numen.api.compat.client.GuiGraphics;
import com.liansishen.numen.api.client.screen.chat.ContactLook;

/**
 * 1.7.10 同伴轮盘（R 键按住）：利用 {@code allowUserInput = true} 放行原版移动输入（无需 Mixin）。
 */
public class CompanionWheelScreen extends GuiScreen implements CrosshairCover {

    private final Tween crosshair = new Tween(1f);
    private final List<Conversation> entries;
    private final Wheel wheel = new Wheel();
    private final Wheel.Aim aim;
    private final Frame frame = new Frame(ClientPrefs::motion);
    private int pointed;
    private boolean closed;

    public CompanionWheelScreen() {
        this.entries = Conversations.instance().all();
        this.pointed = indexOf(SelectedCompanion.get());
        this.aim = new Wheel.Aim(pointed);
    }

    @Override
    public void initGui() {
        this.allowUserInput = true;
    }

    private int indexOf(Conversation conversation) {
        for (int i = 0; conversation != null && i < entries.size(); i++) {
            if (entries.get(i).id().equals(conversation.id())) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public float crosshairAlpha() {
        long now = System.currentTimeMillis();
        crosshair.to(0f, ClientPrefs.motion(Ease.T2), now);
        return crosshair.at(now);
    }

    private int centerX() {
        return this.width / 2;
    }

    private int centerY() {
        return this.height / 2;
    }

    private boolean isWheelKeyDown() {
        int code = NumenKeys.COMPANION_WHEEL.getKeyCode();
        try {
            if (code < 0) {
                return Mouse.isCreated() && Mouse.isButtonDown(code + 100);
            }
            return Keyboard.isCreated() && Keyboard.isKeyDown(code);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (closed) {
            return;
        }
        if (!isWheelKeyDown()) {
            pick();
            return;
        }
        GuiGraphics g = new GuiGraphics();
        if (!SafeUi.run("wheel-render", () -> renderInner(g, mouseX, mouseY))) {
            closeScreen();
        }
    }

    private void renderInner(GuiGraphics g, int mouseX, int mouseY) {
        if (entries.isEmpty()) {
            closeScreen();
            return;
        }
        long now = System.currentTimeMillis();
        pointed = aim.pointed(mouseX - centerX(), mouseY - centerY(), entries.size());
        frame.begin(new McDrawSurface(g, this.fontRendererObj), palette(), mouseX, mouseY, now);
        wheel.render(frame, slots(now), pointed, centerX(), centerY());
    }

    private static PanelPalette palette() {
        return PanelPalette.of(UiTheme.current().isDark(), PanelPalette.DEFAULT_ACCENT);
    }

    private List<Wheel.Slot> slots(long now) {
        List<Wheel.Slot> out = new ArrayList<>(entries.size());
        for (Conversation c : entries) {
            out.add(new Wheel.Slot(
                c.id(),
                ContactLook.avatar(c, ConversationStatuses.of(c, false)),
                c.displayName(NumenRoster.instance()::name),
                StatusLine.of(Conversations.instance().soloOf(c), now).text()));
        }
        return out;
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (button == 0) {
            pick();
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheelDelta = Mouse.getEventDWheel();
        if (wheelDelta != 0 && this.mc != null && this.mc.displayWidth > 0 && this.mc.displayHeight > 0) {
            int mx = Mouse.getEventX() * this.width / this.mc.displayWidth;
            int my = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
            aim.scroll(wheelDelta > 0 ? 1.0 : -1.0, mx - centerX(), my - centerY(), entries.size());
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            closeScreen();
        }
    }

    private void pick() {
        if (pointed >= 0 && pointed < entries.size()) {
            SelectedCompanion.set(entries.get(pointed));
        }
        closeScreen();
    }

    private void closeScreen() {
        if (closed) {
            return;
        }
        closed = true;
        if (this.mc != null) {
            this.mc.displayGuiScreen(null);
            this.mc.setIngameFocus();
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
