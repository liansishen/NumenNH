package com.liansishen.numen.api.seat;

import java.util.ArrayList;
import java.util.List;

import com.liansishen.numen.api.agent.memory.NoteBook;
import com.liansishen.numen.api.task.Schedule;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonObject;

public record Opened(long generation, String catalog, ConversationOpened conversation, List<SeatEvent> queue,
    List<NoteBook.Header> memory, List<Schedule> schedules, int unreadContacts) {

    public Opened {
        queue = List.copyOf(queue);
        memory = List.copyOf(memory);
        schedules = List.copyOf(schedules);
    }

    JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("generation", generation);
        o.addProperty("catalog", catalog);
        o.add("conversation", conversation.toJson());
        JsonArray events = new JsonArray();
        queue.forEach(event -> events.add(event.toJson()));
        o.add("queue", events);
        JsonArray index = new JsonArray();
        memory.forEach(header -> index.add(HerMemory.headerJson(header)));
        o.add("memory", index);
        o.add("schedules", HerSchedules.toJson(schedules));
        o.addProperty("unread_contacts", unreadContacts);
        return o;
    }

    static Opened fromJson(JsonObject o) {
        List<SeatEvent> events = new ArrayList<>();
        o.getAsJsonArray("queue").forEach(e -> events.add(SeatEvent.fromJson(e.getAsJsonObject())));
        List<NoteBook.Header> index = new ArrayList<>();
        o.getAsJsonArray("memory").forEach(h -> index.add(HerMemory.headerOf(h.getAsJsonObject())));
        return new Opened(
            o.get("generation").getAsLong(),
            o.get("catalog").getAsString(),
            ConversationOpened.fromJson(o.getAsJsonObject("conversation")),
            events,
            index,
            HerSchedules.listFrom(o.getAsJsonArray("schedules")),
            o.get("unread_contacts").getAsInt());
    }
}
