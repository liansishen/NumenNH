package com.liansishen.numen.api.talk;

import java.util.UUID;

import com.liansishen.numen.api.agent.inbox.EventQueue;
import com.liansishen.numen.api.agent.inbox.EventTypes;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.sdk.EntityLabel;
import com.liansishen.numen.api.seat.ServerSeats;

public final class Hearing {

    private Hearing() {}

    public static void whisper(NumenPlayer companion, UUID sender, String senderName, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        String who = EntityLabel.shown(sender, senderName);
        if (companion.isOwnedByPlayer(sender)) {
            ServerSeats.hear(
                companion.getUniqueID(),
                EventQueue.said(text, ServerSeats.dayTime(), who, null, System.currentTimeMillis()));
        } else {
            ServerSeats.tell(
                companion.getUniqueID(),
                EventTypes.TALK,
                "[" + who + " → " + companion.getCommandSenderName() + "] " + text);
        }
    }
}
