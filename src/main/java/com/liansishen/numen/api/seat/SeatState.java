package com.liansishen.numen.api.seat;

import com.liansishen.numen.shaded.gson.JsonObject;

public record SeatState(String text, BodyTask task, long gameTime, long dayTime) {

    JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("state", text);
        if (task != null) {
            o.add("task", task.toJson());
        }
        o.addProperty("game_time", gameTime);
        o.addProperty("day_time", dayTime);
        return o;
    }

    static SeatState fromJson(JsonObject o) {
        return new SeatState(
            o.get("state").getAsString(),
            o.has("task") ? BodyTask.fromJson(o.getAsJsonObject("task")) : null,
            o.get("game_time").getAsLong(),
            o.get("day_time").getAsLong());
    }
}
