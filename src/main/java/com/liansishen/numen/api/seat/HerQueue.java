package com.liansishen.numen.api.seat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.liansishen.numen.api.agent.inbox.EventQueue;
import com.liansishen.numen.api.agent.inbox.EventTypes;
import com.liansishen.numen.api.agent.llm.PictureRef;
import com.liansishen.numen.api.db.Reads;
import com.liansishen.numen.api.db.Tx;
import com.liansishen.numen.api.records.QueueBook;
import com.liansishen.numen.shaded.gson.JsonParser;

final class HerQueue {

    record Pushed(List<SeatEvent> stored, List<Long> evicted) {}

    private HerQueue() {}

    static Pushed push(Tx tx, UUID companion, SeatEvent event) {
        String who = companion.toString();
        SeatEvent effective = event.effective();
        long seq = QueueBook.push(tx, who, effective.type(), effective.toBody().toString());
        List<SeatEvent> stored = new ArrayList<>(List.of(effective.withSeq(seq)));
        List<Long> evicted = new ArrayList<>();
        if (QueueBook.count(tx, who) > EventQueue.DEFAULT_CAP) {
            trim(tx, companion, effective, stored, evicted);
        }
        return new Pushed(List.copyOf(stored), List.copyOf(evicted));
    }

    private static void trim(Tx tx, UUID companion, SeatEvent last, List<SeatEvent> stored, List<Long> evicted) {
        String who = companion.toString();
        List<SeatEvent> all = snapshot(tx, companion);
        SeatEvent note = all.stream().filter(e -> EventTypes.DROPPED.equals(e.type())).findFirst().orElse(null);
        List<SeatEvent> others = new ArrayList<>(all);
        others.remove(note);
        int dropped = 0;
        while (others.size() > EventQueue.DEFAULT_CAP - 1) {
            SeatEvent gone = others.remove(EventQueue.evictee(others.stream().map(SeatEvent::entry).toList()));
            evicted.add(gone.seq());
            dropped++;
        }
        QueueBook.remove(tx, who, evicted);
        stored.removeIf(e -> evicted.contains(e.seq()));
        if (note != null) {
            QueueBook.remove(tx, who, List.of(note.seq()));
            evicted.add(note.seq());
        }
        int total = (note == null ? 0 : EventQueue.droppedCount(note.text())) + dropped;
        EventQueue.Entry entry = new EventQueue.Entry(
            EventTypes.DROPPED,
            EventQueue.droppedNote(total, last.dayTime()),
            last.entry().ts(),
            false);
        SeatEvent fresh = SeatEvent.of(companion, last.generation(), entry, last.gameTime(), last.dayTime()).effective();
        long seq = QueueBook.push(tx, who, fresh.type(), fresh.toBody().toString());
        stored.add(fresh.withSeq(seq));
    }

    static List<SeatEvent> snapshot(Reads reads, UUID companion) {
        return QueueBook.all(reads, companion.toString()).stream()
            .map(row -> SeatEvent.fromBody(companion, row.seq(), JsonParser.parseString(row.body()).getAsJsonObject()))
            .toList();
    }

    static Set<String> pictureIds(Reads reads, UUID companion) {
        return snapshot(reads, companion).stream()
            .flatMap(event -> event.entry().pictures().stream())
            .map(PictureRef::id)
            .collect(Collectors.toSet());
    }

    static List<SeatEvent> entries(Reads reads, UUID companion, Collection<Long> seqs) {
        Map<Long, SeatEvent> queued = new HashMap<>();
        snapshot(reads, companion).forEach(event -> queued.put(event.seq(), event));
        return seqs.stream().map(queued::get).filter(Objects::nonNull).toList();
    }

    static void consume(Tx tx, UUID companion, Collection<Long> seqs) {
        QueueBook.remove(tx, companion.toString(), seqs);
    }
}
