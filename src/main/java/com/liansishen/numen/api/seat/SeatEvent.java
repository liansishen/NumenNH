package com.liansishen.numen.api.seat;

import java.util.UUID;

import com.liansishen.numen.api.agent.inbox.EventQueue;
import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.api.social.MessageRef;
import com.liansishen.numen.shaded.gson.JsonObject;

public record SeatEvent(UUID companion, long seq, long generation, EventQueue.Entry entry, Program.Outcome outcome,
    long gameTime, long dayTime, Pointer message) {

    public record Pointer(String chat, long seq, String chatName, String author) {

        public Pointer(MessageRef ref) {
            this(ref.chat(), ref.seq(), null, null);
        }

        public MessageRef ref() {
            return new MessageRef(chat, seq);
        }

        JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("chat", chat);
            o.addProperty("seq", seq);
            if (chatName != null) {
                o.addProperty("chat_name", chatName);
                o.addProperty("author", author);
            }
            return o;
        }

        static Pointer fromJson(JsonObject o) {
            return new Pointer(
                o.get("chat").getAsString(),
                o.get("seq").getAsLong(),
                o.has("chat_name") ? o.get("chat_name").getAsString() : null,
                o.has("author") ? o.get("author").getAsString() : null);
        }
    }

    static SeatEvent of(UUID companion, long generation, EventQueue.Entry entry, long gameTime, long dayTime) {
        return new SeatEvent(companion, 0, generation, entry, null, gameTime, dayTime, null);
    }

    static SeatEvent ofOutcome(UUID companion, long generation, EventQueue.Entry entry, Program.Outcome outcome,
        long gameTime, long dayTime) {
        return new SeatEvent(companion, 0, generation, entry, outcome, gameTime, dayTime, null);
    }

    static SeatEvent ofMessage(UUID companion, long generation, EventQueue.Entry entry, MessageRef message,
        long gameTime, long dayTime) {
        return new SeatEvent(companion, 0, generation, entry, null, gameTime, dayTime, new Pointer(message));
    }

    SeatEvent withSeq(long seq) {
        return new SeatEvent(companion, seq, generation, entry.withSeq(seq), outcome, gameTime, dayTime, message);
    }

    SeatEvent effective() {
        return new SeatEvent(companion, seq, generation, EventQueue.effective(entry), outcome, gameTime, dayTime, message);
    }

    SeatEvent unfold(String text, String chatName, String author) {
        return new SeatEvent(
            companion,
            seq,
            generation,
            new EventQueue.Entry(entry.type(), text, entry.ts(), entry.urgent(), entry.result(), entry.seq(),
                entry.speaker()),
            outcome,
            gameTime,
            dayTime,
            new Pointer(message.chat(), message.seq(), chatName, author));
    }

    JsonObject toBody() {
        JsonObject o = toJson();
        o.remove("companion");
        o.remove("seq");
        return o;
    }

    static SeatEvent fromBody(UUID companion, long seq, JsonObject body) {
        JsonObject o = body.deepCopy();
        o.addProperty("companion", companion.toString());
        o.addProperty("seq", seq);
        return fromJson(o);
    }

    public String type() {
        return entry.type();
    }

    public String text() {
        return entry.text();
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("companion", companion.toString());
        o.addProperty("seq", seq);
        o.addProperty("generation", generation);
        o.add("entry", entry.toJson());
        if (outcome != null) {
            o.add("outcome", ProgramResult.outcomeJson(outcome));
        }
        if (message != null) {
            o.add("message", message.toJson());
        }
        o.addProperty("game_time", gameTime);
        o.addProperty("day_time", dayTime);
        return o;
    }

    public static SeatEvent fromJson(JsonObject o) {
        long seq = o.get("seq").getAsLong();
        return new SeatEvent(
            UUID.fromString(o.get("companion").getAsString()),
            seq,
            o.get("generation").getAsLong(),
            EventQueue.Entry.fromJson(o.getAsJsonObject("entry")).withSeq(seq),
            o.has("outcome") ? ProgramResult.outcomeOf(o.getAsJsonObject("outcome")) : null,
            o.get("game_time").getAsLong(),
            o.get("day_time").getAsLong(),
            o.has("message") ? Pointer.fromJson(o.getAsJsonObject("message")) : null);
    }
}
