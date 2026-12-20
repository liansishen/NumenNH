package com.liansishen.numen.api.task;

import com.liansishen.numen.shaded.gson.JsonObject;

/**
 * 一条本能此刻正独占着身体。
 */
public record BodyHold(String reflex, String sentence, Activity activity, long since) {

    private static final String REFLEX = "reflex";
    private static final String SINCE = "since";

    public static JsonObject mark(String reflex, long since) {
        JsonObject fields = new JsonObject();
        fields.addProperty(REFLEX, reflex);
        fields.addProperty(SINCE, since);
        return fields;
    }

    public static long markedSince(JsonObject fields) {
        return fields.get(SINCE).getAsLong();
    }
}
