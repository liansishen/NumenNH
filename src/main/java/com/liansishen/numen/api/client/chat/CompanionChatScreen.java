package com.liansishen.numen.api.client.chat;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.GuiScreen;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.liansishen.numen.api.agent.conversation.Conversation;
import com.liansishen.numen.api.client.agent.ClientCompanions;
import com.liansishen.numen.api.client.agent.CompanionView;
import com.liansishen.numen.api.client.agent.ConversationStatuses;
import com.liansishen.numen.api.client.agent.Conversations;
import com.liansishen.numen.api.client.agent.NumenRoster;
import com.liansishen.numen.api.client.consent.ConsentCards;
import com.liansishen.numen.api.client.data.ClientPrefs;
import com.liansishen.numen.api.client.hud.TalkHint;
import com.liansishen.numen.api.client.hud.WorldPlace;
import com.liansishen.numen.api.client.screen.HoverTip;
import com.liansishen.numen.api.client.screen.UiTheme;
import com.liansishen.numen.api.client.screen.chat.ChatCards;
import com.liansishen.numen.api.client.screen.chat.ChatInputBar;
import com.liansishen.numen.api.client.screen.chat.ContactLook;
import com.liansishen.numen.api.client.screen.settings.HostThemeColors;
import com.liansishen.numen.api.client.ui.IDrawSurface;
import com.liansishen.numen.api.client.ui.KeyCodes;
import com.liansishen.numen.api.client.ui.PanelPalette;
import com.liansishen.numen.api.client.ui.frame.Frame;
import com.liansishen.numen.api.client.ui.mc.LwjglKeyMap;
import com.liansishen.numen.api.client.ui.mc.McDrawSurface;
import com.liansishen.numen.api.client.ui.mc.McTextInput;
import com.liansishen.numen.api.client.ui.mc.NumenSpace;
import com.liansishen.numen.api.client.ui.part.AskCards;
import com.liansishen.numen.api.client.ui.part.PageKit;
import com.liansishen.numen.api.client.ui.part.QuickPill;
import com.liansishen.numen.api.client.ui.part.Reveal;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.GuiGraphics;
import com.liansishen.numen.api.data.ModLanguageData.Keys;

/**
 * 1.7.10 快捷对话胶囊屏（Y 键）。保留 {@code GuiScreen.width/height} 为真实 GUI 像素，
 * 单独以 {@code vWidth/vHeight} 保存 {@link NumenSpace} 虚拟尺寸以免破坏 1.7.10 鼠标坐标换算。
 */
public class CompanionChatScreen extends GuiScreen {

    private static final int CARD_PAD_X = 4, CARD_PAD_Y = 2, CARD_GAP = 4;
    private static final float CARD_R = 5f;

    private Conversation conv;
    private NumenSpace space;
    private int vWidth, vHeight;
    private ChatInputBar inputBar;
    private final Frame frame = new Frame(ClientPrefs::motion);
    private final QuickPill pill = new QuickPill();
    private final Reveal reveal = new Reveal();
    private final AskCards cards = new AskCards(ChatCards.EVENTS, () -> null, HostThemeColors::current);
    private ConsentCards.Card shownCard;
    private final com.liansishen.numen.api.client.ui.mc.Lwjgl3ifyIme.Session ime =
        new com.liansishen.numen.api.client.ui.mc.Lwjgl3ifyIme.Session();
    private boolean ignoreTextInput;

    public CompanionChatScreen(Conversation conv) {
        this.conv = conv;
    }

    public static AbstractClientPlayer crosshairCompanion() {
        return ClientMc.crosshairCompanion();
    }

    private UUID her() {
        return Conversations.instance().soloOf(conv);
    }

    private String name() {
        return conv.displayName(NumenRoster.instance()::name);
    }

    private void retarget(Conversation next) {
        conv = next;
        shownCard = null;
        cards.reset();
    }

    private void cycle() {
        List<Conversation> all = Conversations.instance().all();
        if (all.size() < 2) {
            return;
        }
        int at = 0;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(conv.id())) {
                at = i;
            }
        }
        Conversation next = all.get((at + 1) % all.size());
        SelectedCompanion.set(next);
        retarget(next);
    }

    private void closeScreen() {
        if (this.mc != null) {
            this.mc.displayGuiScreen(null);
            this.mc.setIngameFocus();
        }
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        ime.begin();
        space = NumenSpace.now();
        vWidth = space.frame().virtualW();
        vHeight = space.frame().virtualH();
        String kept = inputBar != null ? inputBar.text() : "";
        inputBar = new ChatInputBar(new BarHost(), EnumSet.of(ChatInputBar.Key.SEND, ChatInputBar.Key.STOP), QuickPill.LOOK);
        inputBar.build(pillX(), pillY(), QuickPill.W, QuickPill.H);
        if (!kept.isEmpty()) {
            inputBar.setText(kept);
        }
        cards.inputRoot().setClipboard(ClientMc::clipboard, ClientMc::setClipboard);
        cards.inputRoot().setInputFactory(McTextInput.factory());
        cards.onTyping(typing -> inputBar.setFocused(!typing));
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        ime.end();
        super.onGuiClosed();
    }

    private int pillX() {
        return Math.round(WorldPlace.in(space).cx() - QuickPill.W / 2f);
    }

    private int pillY() {
        return WorldPlace.in(space).bottom() - QuickPill.H;
    }

    private final class BarHost implements ChatInputBar.Host {

        @Override
        public boolean onSend(String text) {
            boolean reached = Conversations.instance().say(conv, text);
            if (reached) {
                ChatLines.owner(name(), text, false);
            } else {
                TalkHint.flash(ClientMc.i18n(Keys.CHAT_NOT_RECEIVED, name()), 3000L);
            }
            closeScreen();
            return reached;
        }

        @Override
        public void onAbort() {
            Conversations.instance().abort(conv);
        }

        @Override
        public boolean canAbort() {
            return Conversations.instance().canAbort(conv);
        }

        @Override
        public String hint() {
            return ClientMc.i18n("numen.chat.hint", name());
        }

        @Override
        public CompanionView loop() {
            return ClientCompanions.getOrCreate(her());
        }

        @Override
        public void onConsentSettled() {
            ConsentCards.Card next = ConsentCards.first();
            if (next != null) {
                retarget(Conversations.instance().of(next.companion()));
            } else if (inputBar.text().isEmpty()) {
                closeScreen();
            }
        }

        @Override
        public void onCommandReply(String reply) {
            if (reply == null || reply.isBlank()) {
                return;
            }
            long life = 4000L + reply.split("\n").length * 600L;
            TalkHint.flash(reply, life);
            closeScreen();
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (space == null) {
            return;
        }
        GuiGraphics g = new GuiGraphics();
        int vx = (int) Math.floor(space.virtual(mouseX));
        int vy = (int) Math.floor(space.virtual(mouseY));
        long now = System.currentTimeMillis();
        draw(g, vx, vy, now);
        String tip = inputBar.tooltipAt(vx, vy);
        if (tip != null) {
            space.enter(g);
            try {
                HoverTip.draw(g, new McDrawSurface(g, this.fontRendererObj), HostThemeColors.current(),
                    this.fontRendererObj, List.of(McText.literal(tip)), vx, vy, vWidth, vHeight);
            } finally {
                space.exit(g);
            }
        }
    }

    private void draw(GuiGraphics g, int vx, int vy, long now) {
        space.enter(g);
        try {
            IDrawSurface s = new McDrawSurface(g, this.fontRendererObj);
            PanelPalette pal = PanelPalette.of(UiTheme.current().isDark(), PanelPalette.DEFAULT_ACCENT);
            frame.begin(s, pal, vx, vy, now);
            WorldPlace at = WorldPlace.in(space);
            int x = pillX();
            int y = pillY();
            reveal.push(frame, at.cx(), at.bottom());
            drawCard(x, y);
            pill.render(frame, new QuickPill.Model(conv.id(), ContactLook.avatar(conv, ConversationStatuses.of(conv, false))),
                x, y, () -> inputBar.render(g, vx, vy, now, HostThemeColors.current()));
            reveal.pop(frame);
        } finally {
            space.exit(g);
        }
    }

    private void drawCard(int x, int pillTop) {
        cards.beginFrame();
        ConsentCards.Card pending = ConsentCards.pending(her());
        if (pending != null) {
            shownCard = pending;
        }
        if (shownCard == null) {
            return;
        }
        AskCards.Model card = ChatCards.permission(shownCard);
        int w = QuickPill.W - CARD_PAD_X * 2;
        int h = cards.height(frame, card, w) + CARD_PAD_Y * 2;
        int top = pillTop - CARD_GAP - h;
        frame.surface().roundRect(x, top, QuickPill.W, h, CARD_R, frame.pal().panel(), PageKit.outline(frame.pal()),
            frame.hairline());
        cards.draw(frame, card, x + CARD_PAD_X, top + CARD_PAD_Y, w);
    }

    @Override
    protected void keyTyped(char typedChar, int lwjglKey) {
        if (lwjglKey == 0) {
            if (ignoreTextInput) {
                ignoreTextInput = false;
                return;
            }
            if (typedChar >= 32 && typedChar != 127) {
                if (!cards.charTyped(typedChar)) {
                    inputBar.charTyped(typedChar);
                }
            }
            return;
        }
        ignoreTextInput = false;
        int keyCode = LwjglKeyMap.canonicalFromLwjgl(lwjglKey);
        int mods = LwjglKeyMap.currentModifiers();
        boolean cardWasTyping = cards.typing();
        if (cards.keyPressed(keyCode, mods, inputBar.text().isEmpty())) {
            ignoreTextInput = !cardWasTyping;
            return;
        }
        if (inputBar.keyPressed(keyCode, mods)) {
            return;
        }
        if (keyCode == KeyCodes.TAB) {
            cycle();
            return;
        }
        if (keyCode == KeyCodes.ESCAPE) {
            closeScreen();
            return;
        }
        if (!ime.isActive() && !KeyCodes.ctrl(mods) && !KeyCodes.alt(mods) && typedChar >= 32 && typedChar != 127) {
            if (cards.charTyped(typedChar)) {
                return;
            }
            inputBar.charTyped(typedChar);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        double vx = space.virtual(mouseX);
        double vy = space.virtual(mouseY);
        if (cards.clickField(vx, vy) || (button == 0 && frame.click(vx, vy))) {
            return;
        }
        inputBar.mouseClicked(vx, vy, button);
        if (!cards.typing()) {
            inputBar.setFocused(true);
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        // 消耗滚轮事件以免穿透
        Mouse.getEventDWheel();
    }

    @Override
    public void updateScreen() {
        if (inputBar != null) {
            inputBar.tick();
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
