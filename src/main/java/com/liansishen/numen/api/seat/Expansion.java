package com.liansishen.numen.api.seat;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.liansishen.numen.api.contact.Contacts;
import com.liansishen.numen.api.contact.Roster;
import com.liansishen.numen.api.db.Reads;
import com.liansishen.numen.api.social.Party;

final class Expansion {

    private Expansion() {}

    static SeatEvent unfold(Reads reads, Roster roster, UUID companion, List<SeatEvent> queue, SeatEvent event) {
        if (event.message() == null) {
            return event;
        }
        Long floor = null;
        for (SeatEvent earlier : queue) {
            if (earlier.seq() >= event.seq()) {
                break;
            }
            if (earlier.message() != null && earlier.message().chat().equals(event.message().chat())) {
                floor = earlier.message().seq();
            }
        }
        Contacts.Unfolded unfolded = Contacts.unfold(
            reads,
            roster,
            Party.companion(companion.toString()),
            event.message().ref(),
            floor);
        return event.unfold(unfolded.text(), unfolded.chatName(), unfolded.author());
    }

    static List<SeatEvent> unfold(Reads reads, Roster roster, UUID companion, List<SeatEvent> queue) {
        return queue.stream().map(event -> unfold(reads, roster, companion, queue, event)).toList();
    }

    static Set<String> waiting(List<SeatEvent> queue) {
        return queue.stream()
            .filter(event -> event.message() != null)
            .map(event -> event.message().chat())
            .collect(Collectors.toSet());
    }

    static int unreadChats(Reads reads, UUID companion, List<SeatEvent> queue) {
        return Contacts.unreadChats(reads, Party.companion(companion.toString()), waiting(queue));
    }
}
