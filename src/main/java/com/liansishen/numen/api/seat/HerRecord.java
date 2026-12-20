package com.liansishen.numen.api.seat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.llm.Rows;
import com.liansishen.numen.api.db.Reads;
import com.liansishen.numen.api.db.Tx;
import com.liansishen.numen.api.records.StreamBook;
import com.liansishen.numen.api.records.StreamBook.NewRow;
import com.liansishen.numen.api.records.StreamBook.Row;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

public final class HerRecord {

    private static final int CHUNK = 500;

    private HerRecord() {}

    public static NewRow newRow(JsonObject row) {
        return new NewRow(Rows.timeOf(row), row.get("type").getAsString(), Rows.markOf(row), row.toString());
    }

    public static ConversationOpened open(Tx tx, UUID companion, long now) {
        String who = companion.toString();
        if (StreamBook.current(tx, who).isEmpty()) {
            StreamBook.begin(tx, who, UUID.randomUUID().toString(), now);
        }
        return context(tx, companion).orElseThrow();
    }

    public static Optional<ConversationOpened> context(Reads reads, UUID companion) {
        return StreamBook.current(reads, companion.toString()).map(session -> {
            Optional<Row> boundary = StreamBook.lastMarked(reads, session, Rows.MARK_BOUNDARY);
            List<JsonObject> tail = bodies(drain(reads, session, boundary.map(Row::seq).orElse(1L)));
            List<JsonObject> preserved = boundary.isEmpty() ? List.of() : preserved(reads, session, boundary.get());
            Optional<Row> set = StreamBook.lastMarked(reads, session, Rows.MARK_GOAL_SET);
            List<JsonObject> later = set.isEmpty() ? List.of()
                : bodies(StreamBook.marked(reads, session, Rows.MARK_GOAL, set.get().seq() + 1));
            return new ConversationOpened(
                UUID.fromString(session),
                Rows.opening(tail, boundary.isPresent(), preserved, Rows.goalRows(set.map(HerRecord::body).orElse(null), later)));
        });
    }

    private static List<JsonObject> preserved(Reads reads, String session, Row boundary) {
        Rows.Segment segment = Rows.segmentOf(body(boundary));
        if (segment == null) {
            return List.of();
        }
        List<Row> older = new ArrayList<>();
        long before = boundary.seq();
        while (true) {
            List<Row> chunk = StreamBook.before(reads, session, before, CHUNK);
            older.addAll(0, chunk);
            List<JsonObject> found = Rows.preserved(bodies(older), segment);
            if (found != null) {
                return found;
            }
            if (chunk.size() < CHUNK) {
                Constants.LOG.warn(
                    "[numen-convo] the kept segment {}..{} of the compaction in {} is not in the record",
                    segment.head(),
                    segment.tail(),
                    session);
                return List.of();
            }
            before = chunk.get(0).seq();
        }
    }

    public static boolean append(Tx tx, UUID companion, UUID session, List<JsonObject> rows) {
        if (!StreamBook.current(tx, companion.toString()).map(session.toString()::equals).orElse(false)) {
            return false;
        }
        StreamBook.append(tx, session.toString(), rows.stream().map(HerRecord::newRow).toList());
        return true;
    }

    public static void begin(Tx tx, UUID companion, UUID session, long now) {
        StreamBook.begin(tx, companion.toString(), session.toString(), now);
    }

    public static void putPicture(Tx tx, UUID companion, String id, String media, byte[] data, long now) {
        String session = StreamBook.current(tx, companion.toString())
            .orElseThrow(() -> new IllegalArgumentException("Companion " + companion + " has no current session"));
        StreamBook.putPicture(tx, session, id, media, data, now);
    }

    public static void deletePicturesExcept(Tx tx, UUID companion, Collection<String> keep) {
        StreamBook.deletePicturesExcept(tx, companion.toString(), keep);
    }

    public static Optional<StreamBook.Picture> picture(Reads reads, UUID companion, String id) {
        return StreamBook.picture(reads, id)
            .filter(picture -> StreamBook.sessions(reads, companion.toString()).stream()
                .anyMatch(session -> session.id().equals(picture.session())));
    }

    public static Optional<UUID> current(Reads reads, UUID companion) {
        return StreamBook.current(reads, companion.toString()).map(UUID::fromString);
    }

    public static String text(Reads reads, UUID companion) {
        StringBuilder text = new StringBuilder();
        for (String session : StreamBook.current(reads, companion.toString()).stream().toList()) {
            drain(reads, session, 1).forEach(row -> text.append(row.body()).append('\n'));
        }
        return text.toString();
    }

    static List<Row> drain(Reads reads, String session, long fromSeq) {
        List<Row> all = new ArrayList<>();
        long next = fromSeq;
        while (true) {
            List<Row> chunk = StreamBook.from(reads, session, next, CHUNK);
            all.addAll(chunk);
            if (chunk.size() < CHUNK) {
                return all;
            }
            next = chunk.get(chunk.size() - 1).seq() + 1;
        }
    }

    static JsonObject body(Row row) {
        return JsonParser.parseString(row.body()).getAsJsonObject();
    }

    static List<JsonObject> bodies(List<Row> rows) {
        return rows.stream().map(HerRecord::body).toList();
    }
}
