package com.liansishen.numen.api.seat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.liansishen.numen.api.agent.memory.NoteBook;
import com.liansishen.numen.api.db.Reads;
import com.liansishen.numen.api.db.Tx;
import com.liansishen.numen.api.records.MemoryBook;
import com.liansishen.numen.shaded.gson.JsonObject;

final class HerMemory {

    private HerMemory() {}

    static List<NoteBook.Header> index(Reads reads, UUID companion) {
        return MemoryBook.index(reads, companion.toString()).stream()
            .map(h -> new NoteBook.Header(h.name(), h.description(), h.type(), h.day()))
            .toList();
    }

    static void put(Tx tx, UUID companion, NoteBook.Note note, long now) {
        MemoryBook.put(
            tx,
            companion.toString(),
            new MemoryBook.Memory(note.name(), note.description(), note.type(), note.day(), note.content()),
            now);
    }

    static void forget(Tx tx, UUID companion, String name) {
        MemoryBook.remove(tx, companion.toString(), name);
    }

    static void clear(Tx tx, UUID companion) {
        MemoryBook.forget(tx, companion.toString());
    }

    static Optional<NoteBook.Note> get(Reads reads, UUID companion, String name) {
        return MemoryBook.get(reads, companion.toString(), name).map(HerMemory::note);
    }

    static List<NoteBook.Note> all(Reads reads, UUID companion) {
        return MemoryBook.all(reads, companion.toString()).stream().map(HerMemory::note).toList();
    }

    static int handover(Tx tx, UUID companion, List<NoteBook.Note> notes, long now) {
        if (MemoryBook.count(tx, companion.toString()) > 0) {
            return 0;
        }
        notes.forEach(note -> put(tx, companion, note, now));
        return notes.size();
    }

    private static NoteBook.Note note(MemoryBook.Memory memory) {
        return new NoteBook.Note(memory.name(), memory.description(), memory.type(), memory.day(), memory.content());
    }

    static JsonObject toJson(NoteBook.Note note) {
        JsonObject o = headerJson(note.header());
        o.addProperty("content", note.content());
        return o;
    }

    static NoteBook.Note noteOf(JsonObject o) {
        return new NoteBook.Note(
            o.get("name").getAsString(),
            o.get("description").getAsString(),
            o.get("type").getAsString(),
            o.get("day").getAsInt(),
            o.get("content").getAsString());
    }

    static JsonObject headerJson(NoteBook.Header header) {
        JsonObject o = new JsonObject();
        o.addProperty("name", header.name());
        o.addProperty("description", header.description());
        o.addProperty("type", header.type());
        o.addProperty("day", header.day());
        return o;
    }

    static NoteBook.Header headerOf(JsonObject o) {
        return new NoteBook.Header(
            o.get("name").getAsString(),
            o.get("description").getAsString(),
            o.get("type").getAsString(),
            o.get("day").getAsInt());
    }
}
