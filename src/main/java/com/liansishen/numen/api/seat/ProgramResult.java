package com.liansishen.numen.api.seat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.script.ScriptCall;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonElement;
import com.liansishen.numen.shaded.gson.JsonObject;

public record ProgramResult(String program, Program.Outcome outcome, long generation, SeatState state) {

    public JsonObject toJson() {
        JsonObject o = outcomeJson(outcome);
        o.addProperty("program", program);
        o.addProperty("generation", generation);
        state.toJson().asMap().forEach(o::add);
        return o;
    }

    public static ProgramResult fromJson(JsonObject o) {
        return new ProgramResult(
            o.get("program").getAsString(),
            outcomeOf(o),
            o.get("generation").getAsLong(),
            SeatState.fromJson(o));
    }

    public static JsonObject outcomeJson(Program.Outcome outcome) {
        JsonObject o = new JsonObject();
        o.addProperty("receipt", outcome.receipt());
        JsonObject ending = new JsonObject();
        ending.addProperty("status", outcome.ending().status().wire());
        if (outcome.ending().errorKind() != null) {
            ending.addProperty("error_kind", outcome.ending().errorKind());
        }
        o.add("ending", ending);
        JsonArray calls = new JsonArray();
        for (ScriptCall.Called called : outcome.calls()) {
            JsonObject c = new JsonObject();
            c.addProperty("function", called.function());
            c.addProperty("call", called.call());
            if (called.first() != null) {
                c.addProperty("first", called.first());
            }
            if (called.kind() != null) {
                c.addProperty("kind", called.kind());
            }
            calls.add(c);
        }
        o.add("calls", calls);
        return o;
    }

    public static Program.Outcome outcomeOf(JsonObject o) {
        JsonObject ending = o.getAsJsonObject("ending");
        List<ScriptCall.Called> calls = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("calls")) {
            JsonObject c = e.getAsJsonObject();
            calls.add(new ScriptCall.Called(
                c.get("function").getAsString(),
                c.get("call").getAsString(),
                text(c, "first"),
                text(c, "kind")));
        }
        return new Program.Outcome(
            o.get("receipt").getAsString(),
            new ScriptCall.Ending(
                ScriptCall.Status.valueOf(ending.get("status").getAsString().toUpperCase(Locale.ROOT)),
                text(ending, "error_kind")),
            List.copyOf(calls));
    }

    private static String text(JsonObject o, String name) {
        return o.has(name) ? o.get(name).getAsString() : null;
    }
}
