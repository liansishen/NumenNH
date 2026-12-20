package com.liansishen.numen.api.seat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.liansishen.numen.api.agent.conversation.Transcript;
import com.liansishen.numen.api.agent.llm.Rows;
import com.liansishen.numen.api.db.Reads;
import com.liansishen.numen.api.records.StreamBook;
import com.liansishen.numen.api.records.StreamBook.Row;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonElement;
import com.liansishen.numen.shaded.gson.JsonObject;

public final class History {

    public static final int PAGE = 60;
    private static final int CHUNK = 500;

    public record Page(List<Transcript.Entry> entries, String cursor, boolean more, UUID conversation) {

        public JsonObject toJson() {
            JsonArray list = new JsonArray();
            for (Transcript.Entry entry : entries) {
                JsonObject o = new JsonObject();
                o.addProperty("ts", entry.ts());
                o.addProperty("companion", entry.companion().toString());
                o.addProperty("id", entry.id());
                JsonArray rows = new JsonArray();
                entry.rows().forEach(rows::add);
                o.add("rows", rows);
                list.add(o);
            }
            JsonObject o = new JsonObject();
            o.add("entries", list);
            o.addProperty("cursor", cursor);
            o.addProperty("more", more);
            if (conversation != null) {
                o.addProperty("conversation", conversation.toString());
            }
            return o;
        }

        public static Page fromJson(JsonObject o) {
            List<Transcript.Entry> entries = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("entries")) {
                JsonObject entry = e.getAsJsonObject();
                List<JsonObject> rows = new ArrayList<>();
                entry.getAsJsonArray("rows").forEach(r -> rows.add(r.getAsJsonObject()));
                entries.add(new Transcript.Entry(
                    entry.get("ts").getAsLong(),
                    UUID.fromString(entry.get("companion").getAsString()),
                    Rows.lines(rows).get(0).msg(),
                    entry.get("id").getAsString(),
                    rows));
            }
            UUID now = o.has("conversation") ? UUID.fromString(o.get("conversation").getAsString()) : null;
            return new Page(List.copyOf(entries), o.get("cursor").getAsString(), o.get("more").getAsBoolean(), now);
        }
    }

    private History() {}

    public static Page page(Reads reads, UUID companion, String cursor, int limit) {
        UUID session = HerRecord.current(reads, companion).orElse(null);
        if (session == null) {
            return new Page(List.of(), "", false, null);
        }
        Older read = older(reads, session.toString(), readCursor(cursor), limit + 1);
        List<Rows.Line> chosen = read.lines().subList(Math.max(0, read.lines().size() - limit), read.lines().size());
        List<Transcript.Entry> entries = new ArrayList<>();
        for (Rows.Line line : chosen) {
            entries.add(new Transcript.Entry(line.ts(), companion, line.msg(), line.id(), line.rows()));
        }
        Long next = chosen.isEmpty() ? readCursor(cursor) : read.seqs().get(chosen.get(0).id());
        boolean more = read.lines().stream().anyMatch(line -> next == null || read.seqs().get(line.id()) < next);
        return new Page(List.copyOf(entries), next == null ? "" : next.toString(), more, session);
    }

    private record Older(List<Rows.Line> lines, Map<String, Long> seqs) {}

    private static Older older(Reads reads, String session, Long beforeSeq, int want) {
        List<Row> rows = new ArrayList<>();
        long before = beforeSeq == null ? Long.MAX_VALUE : beforeSeq;
        boolean whole = false;
        List<Rows.Line> lines = List.of();
        Map<String, Long> seqs = new HashMap<>();
        while (!whole) {
            List<Row> chunk = StreamBook.before(reads, session, before, CHUNK);
            whole = chunk.size() < CHUNK;
            rows.addAll(0, chunk);
            if (!chunk.isEmpty()) {
                before = chunk.get(0).seq();
            }
            Map<String, Long> byUuid = new HashMap<>();
            rows.forEach(row -> byUuid.putIfAbsent(Rows.uuidOf(HerRecord.body(row)), row.seq()));
            List<Rows.Line> all = Rows.lines(HerRecord.bodies(rows));
            lines = whole || all.isEmpty() ? all : all.subList(1, all.size());
            seqs = byUuid;
            if (lines.size() >= want) {
                break;
            }
        }
        List<Rows.Line> newest = lines.subList(Math.max(0, lines.size() - want), lines.size());
        Map<String, Long> known = seqs;
        Map<String, Long> firstSeq = new HashMap<>();
        newest.forEach(line -> firstSeq.put(line.id(), known.get(line.id())));
        return new Older(newest, firstSeq);
    }

    private static Long readCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(cursor);
        } catch (NumberFormatException unreadable) {
            return null;
        }
    }
}
