package com.liansishen.numen.api.client.chat;

import java.util.UUID;

import net.minecraft.client.entity.AbstractClientPlayer;

import com.liansishen.numen.api.agent.conversation.Conversation;
import com.liansishen.numen.api.client.agent.Conversations;
import com.liansishen.numen.api.client.agent.NumenRoster;
import com.liansishen.numen.api.compat.client.ClientMc;

/**
 * 当前交互对象：面板切换或轮盘选中时更新；Y/V 快捷交互优先准星指着的同伴。
 */
public final class SelectedCompanion {

    private static Conversation current;

    private SelectedCompanion() {}

    public static void set(Conversation conversation) {
        current = conversation;
    }

    public static Conversation get() {
        if (current != null) {
            UUID solo = Conversations.instance().soloOf(current);
            if (solo != null && NumenRoster.instance().entry(solo) == null) {
                current = null;
            }
        }
        return current;
    }

    public static Conversation resolveTarget() {
        AbstractClientPlayer aimed = ClientMc.crosshairCompanion();
        if (aimed != null) {
            return Conversations.instance().of(aimed.getUniqueID());
        }
        Conversation picked = get();
        if (picked != null) {
            return picked;
        }
        var entries = NumenRoster.instance().entries();
        return entries.isEmpty() ? null : Conversations.instance().of(entries.get(0).uuid());
    }
}
