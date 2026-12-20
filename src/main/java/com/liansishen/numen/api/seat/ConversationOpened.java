package com.liansishen.numen.api.seat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.liansishen.numen.api.agent.llm.Rows;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonObject;

public record ConversationOpened(UUID conversation, Rows.Opening opening) {

    JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("conversation", conversation.toString());
        o.add("rows", array(opening.rows()));
        if (opening.last() != null) {
            o.addProperty("last", opening.last());
        }
        o.add("goal", array(opening.goal()));
        return o;
    }

    static ConversationOpened fromJson(JsonObject o) {
        return new ConversationOpened(
            UUID.fromString(o.get("conversation").getAsString()),
            new Rows.Opening(
                objects(o.getAsJsonArray("rows")),
                o.has("last") ? o.get("last").getAsString() : null,
                objects(o.getAsJsonArray("goal"))));
    }

    static JsonArray array(List<JsonObject> rows) {
        JsonArray a = new JsonArray();
        rows.forEach(a::add);
        return a;
    }

    static List<JsonObject> objects(JsonArray a) {
        List<JsonObject> out = new ArrayList<>();
        a.forEach(e -> out.add(e.getAsJsonObject()));
        return out;
    }
}
