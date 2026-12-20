package com.liansishen.numen.api.client.chat;

import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.client.ui.SafeUi;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.data.ModLanguageData.Keys;

/**
 * 聊天栏出样口（1.7.10 原生无 Mixin 实现）：
 * 流式打字机行复用 {@link GuiNewChat#printChatMessageWithOptionalDeletion(IChatComponent, int)}，
 * 完成后调用 {@link GuiNewChat#deleteChatLine(int)} 并补一条定格消息。
 */
public final class ChatLines {

    private ChatLines() {}

    public static void owner(String companionName, String text, boolean voice) {
        IChatComponent line = McText.translatable(
            voice ? Keys.CHAT_OWNER_VOICE : Keys.CHAT_OWNER,
            companionName,
            text);
        line.setChatStyle(new ChatStyle().setColor(EnumChatFormatting.GRAY));
        ClientMc.sendChat(line);
    }

    public static void companion(String companionName, String text) {
        String flat = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        if (flat.isEmpty()) {
            return;
        }
        IChatComponent body = McText.literal(flat);
        body.setChatStyle(new ChatStyle().setColor(EnumChatFormatting.WHITE));
        ClientMc.sendChat(name(companionName).appendSibling(body));
    }

    public static void notice(String companionName, String text) {
        IChatComponent prefix = McText.literal("⚠ " + companionName + ":");
        prefix.setChatStyle(new ChatStyle().setColor(EnumChatFormatting.GOLD));
        IChatComponent body = McText.literal(text == null ? "" : text);
        body.setChatStyle(new ChatStyle().setColor(EnumChatFormatting.GRAY));
        ClientMc.sendChat(prefix.appendSibling(body));
    }

    public static void streaming(UUID companion, String companionName, String partial) {
        SafeUi.run("chat-streaming", () -> {
            GuiNewChat chat = chat();
            if (chat == null) {
                return;
            }
            IChatComponent body = McText.literal(partial == null ? "" : partial);
            body.setChatStyle(new ChatStyle().setColor(EnumChatFormatting.WHITE));
            IChatComponent cursor = McText.literal("▌");
            cursor.setChatStyle(new ChatStyle().setColor(EnumChatFormatting.GRAY));
            IChatComponent line = name(companionName).appendSibling(body).appendSibling(cursor);
            chat.printChatMessageWithOptionalDeletion(line, streamLineId(companion));
        });
    }

    public static void streamingDone(UUID companion) {
        SafeUi.run("chat-streaming", () -> {
            GuiNewChat chat = chat();
            if (chat != null) {
                chat.deleteChatLine(streamLineId(companion));
            }
        });
    }

    public static void clearLive() {
        // 1.7.10 聊天栏随会话重建，无持久句柄
    }

    private static int streamLineId(UUID companion) {
        int h = companion == null ? 0 : companion.hashCode();
        // 固定映射到正的特殊区间，避免与 0（普通永久消息）冲突
        return (h & 0x3FFFFFFF) | 0x20000000;
    }

    private static GuiNewChat chat() {
        Minecraft mc = ClientMc.mc();
        return mc != null && mc.ingameGUI != null ? mc.ingameGUI.getChatGUI() : null;
    }

    private static IChatComponent name(String companionName) {
        IChatComponent prefix = McText.literal(companionName + ":");
        prefix.setChatStyle(new ChatStyle().setColor(EnumChatFormatting.AQUA).setBold(Boolean.TRUE));
        return prefix;
    }
}
