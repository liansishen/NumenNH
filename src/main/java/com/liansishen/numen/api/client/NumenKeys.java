package com.liansishen.numen.api.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;

import com.liansishen.numen.api.agent.conversation.Conversation;
import com.liansishen.numen.api.client.agent.Conversations;
import com.liansishen.numen.api.client.agent.NumenRoster;
import com.liansishen.numen.api.client.chat.CompanionChatScreen;
import com.liansishen.numen.api.client.chat.CompanionWheelScreen;
import com.liansishen.numen.api.client.chat.QuickVoice;
import com.liansishen.numen.api.client.chat.SelectedCompanion;
import com.liansishen.numen.api.client.consent.ConsentCards;
import com.liansishen.numen.api.client.hud.TalkHint;
import com.liansishen.numen.api.client.screen.NumenScreen;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.data.ModLanguageData.Keys;

import cpw.mods.fml.client.registry.ClientRegistry;

/**
 * 1.7.10 共享按键映射：G 打开面板、R 按住同伴轮盘、Y 快捷对话、V 按住快捷语音（当前禁用态提示）。
 */
public final class NumenKeys {

    public static final String CATEGORY = Keys.KEY_CATEGORY_NUMEN;

    public static final KeyBinding OPEN_ROSTER = new KeyBinding(Keys.KEY_OPEN_ROSTER, Keyboard.KEY_G, CATEGORY);
    public static final KeyBinding COMPANION_WHEEL = new KeyBinding(Keys.KEY_COMPANION_WHEEL, Keyboard.KEY_R, CATEGORY);
    public static final KeyBinding TALK_COMPANION = new KeyBinding(Keys.KEY_TALK_COMPANION, Keyboard.KEY_Y, CATEGORY);
    public static final KeyBinding QUICK_VOICE = new KeyBinding(Keys.KEY_QUICK_VOICE, Keyboard.KEY_V, CATEGORY);

    private static boolean registered;
    private static boolean voiceWasDown;

    private NumenKeys() {}

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ClientRegistry.registerKeyBinding(OPEN_ROSTER);
        ClientRegistry.registerKeyBinding(COMPANION_WHEEL);
        ClientRegistry.registerKeyBinding(TALK_COMPANION);
        ClientRegistry.registerKeyBinding(QUICK_VOICE);
    }

    public static String keyName(KeyBinding binding) {
        if (binding == null) {
            return "?";
        }
        int code = binding.getKeyCode();
        if (code < 0) {
            return "MOUSE" + (code + 101);
        }
        try {
            String name = Keyboard.getKeyName(code);
            return name != null && !name.isBlank() ? name : String.valueOf(code);
        } catch (Throwable ignored) {
            return binding == OPEN_ROSTER ? "G"
                : binding == COMPANION_WHEEL ? "R"
                    : binding == TALK_COMPANION ? "Y"
                        : binding == QUICK_VOICE ? "V" : String.valueOf(code);
        }
    }

    public static void tick() {
        Minecraft mc = ClientMc.mc();
        if (mc == null) {
            return;
        }
        while (OPEN_ROSTER.isPressed()) {
            if (mc.thePlayer != null && mc.currentScreen == null) {
                NumenScreen.openWorkspace();
            }
        }
        while (COMPANION_WHEEL.isPressed()) {
            if (mc.thePlayer == null || mc.currentScreen != null) {
                continue;
            }
            if (NumenRoster.instance().entries().isEmpty()) {
                TalkHint.flash(ClientMc.i18n(Keys.KEYS_NO_COMPANION), 3000L);
                continue;
            }
            mc.displayGuiScreen(new CompanionWheelScreen());
        }
        while (TALK_COMPANION.isPressed()) {
            if (mc.thePlayer == null || mc.currentScreen != null) {
                continue;
            }
            ConsentCards.Card asking = ConsentCards.first();
            if (asking != null) {
                mc.displayGuiScreen(new CompanionChatScreen(Conversations.instance().of(asking.companion())));
                continue;
            }
            Conversation target = SelectedCompanion.resolveTarget();
            if (target == null) {
                TalkHint.flash(ClientMc.i18n(Keys.KEYS_PICK_FIRST, keyName(COMPANION_WHEEL)), 3000L);
                continue;
            }
            mc.displayGuiScreen(new CompanionChatScreen(target));
        }
        boolean voiceDown = QUICK_VOICE.getIsKeyPressed() && mc.thePlayer != null && mc.currentScreen == null;
        if (voiceDown && !voiceWasDown) {
            QuickVoice.press();
        } else if (!voiceDown && voiceWasDown) {
            QuickVoice.release();
        }
        voiceWasDown = voiceDown;
    }
}
