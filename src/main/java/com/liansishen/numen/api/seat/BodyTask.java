package com.liansishen.numen.api.seat;

import java.util.ArrayList;
import java.util.List;

import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonObject;

public record BodyTask(String id, String tool, boolean standing, String activityKey, List<String> activityArgs) {

    public BodyTask {
        activityArgs = List.copyOf(activityArgs);
    }

    JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("tool", tool);
        o.addProperty("standing", standing);
        o.addProperty("activity_key", activityKey);
        JsonArray args = new JsonArray();
        activityArgs.forEach(args::add);
        o.add("activity_args", args);
        return o;
    }

    static BodyTask fromJson(JsonObject o) {
        List<String> args = new ArrayList<>();
        o.getAsJsonArray("activity_args").forEach(a -> args.add(a.getAsString()));
        return new BodyTask(
            o.get("id").getAsString(),
            o.get("tool").getAsString(),
            o.get("standing").getAsBoolean(),
            o.get("activity_key").getAsString(),
            args);
    }
}
