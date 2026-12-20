package com.liansishen.numen.api.seat;

import java.util.ArrayList;
import java.util.List;

import com.liansishen.numen.api.task.Schedule;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonObject;

final class HerSchedules {

    private HerSchedules() {}

    static JsonObject toJson(Schedule schedule) {
        JsonObject o = new JsonObject();
        o.addProperty("id", schedule.id());
        o.addProperty("words", schedule.words());
        o.addProperty("every", schedule.every());
        o.addProperty("due", schedule.due());
        return o;
    }

    static Schedule fromJson(JsonObject o) {
        return new Schedule(
            o.get("id").getAsString(),
            o.get("words").getAsString(),
            o.get("every").getAsLong(),
            o.get("due").getAsLong());
    }

    static JsonArray toJson(List<Schedule> schedules) {
        JsonArray array = new JsonArray();
        schedules.forEach(schedule -> array.add(toJson(schedule)));
        return array;
    }

    static List<Schedule> listFrom(JsonArray array) {
        List<Schedule> out = new ArrayList<>();
        array.forEach(e -> out.add(fromJson(e.getAsJsonObject())));
        return out;
    }
}
