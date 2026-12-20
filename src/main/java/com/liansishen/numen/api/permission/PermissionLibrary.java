package com.liansishen.numen.api.permission;

import java.util.Map;
import java.util.UUID;

import com.liansishen.numen.permission.Edit;
import com.liansishen.numen.permission.Preset;
import com.liansishen.numen.permission.Settings;
import com.liansishen.numen.permission.Tier;
import com.liansishen.numen.permission.Verb;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonElement;
import com.liansishen.numen.shaded.gson.JsonObject;

public final class PermissionLibrary {

    public static final String TIER = "tier";
    public static final String PRESET = "preset";
    public static final String DELETE = "delete";

    public interface Ground {

        PermissionStore store();

        Map<UUID, String> companions();
    }

    public record Outcome(String problem) {

        static final Outcome DONE = new Outcome(null);

        static Outcome problem(String problem) {
            return new Outcome(problem);
        }
    }

    private PermissionLibrary() {}

    public static JsonArray view(Ground ground) {
        JsonArray out = new JsonArray();
        ground.companions().forEach((uuid, name) -> {
            Settings settings = ground.store().settingsOf(uuid);
            for (Verb verb : Verb.values()) {
                JsonObject row = row("tier", uuid, name, verb);
                row.addProperty("tier", settings.tier(verb).word());
                out.add(row);
            }
            for (Settings.Entry entry : settings.entries()) {
                JsonObject row = row("listed", uuid, name, entry.verb());
                row.addProperty("entry", entry.name());
                out.add(row);
            }
        });
        return out;
    }

    private static JsonObject row(String kind, UUID companion, String name, Verb verb) {
        JsonObject row = new JsonObject();
        row.addProperty("row", kind);
        row.addProperty("companion", companion.toString());
        row.addProperty("name", name);
        row.addProperty("verb", verb.word());
        return row;
    }

    public static Outcome write(Ground ground, String op, JsonObject body) {
        UUID companion = uuid(text(body, "companion"));
        if (companion == null || !ground.companions().containsKey(companion)) {
            return Outcome.problem("not one of your companions");
        }
        PermissionStore store = ground.store();
        switch (op) {
            case TIER: {
                Verb verb = Verb.byWord(text(body, "verb"));
                Tier tier = Tier.byWord(text(body, "tier"));
                if (verb == null || tier == null) {
                    return Outcome.problem("a tier is allow, ask or deny, for one of the eight verbs");
                }
                store.edit(companion, new Edit.SetTier(verb, tier));
                return Outcome.DONE;
            }
            case PRESET: {
                Preset preset = Preset.byWord(text(body, "preset"));
                if (preset == null) {
                    return Outcome.problem("a preset is observe, bypass or factory");
                }
                store.preset(companion, preset);
                return Outcome.DONE;
            }
            case DELETE: {
                Verb verb = Verb.byWord(text(body, "verb"));
                String entry = text(body, "entry");
                if (verb == null || entry == null) {
                    return Outcome.problem("name a verb and an entry on its list");
                }
                if (!store.settingsOf(companion).listed(verb, entry)) {
                    return Outcome.problem("no such entry on the list of " + verb.word());
                }
                store.edit(companion, new Edit.Remove(verb, entry));
                return Outcome.DONE;
            }
            default:
                return Outcome.problem("unknown operation");
        }
    }

    private static UUID uuid(String text) {
        try {
            return text == null ? null : UUID.fromString(text);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private static String text(JsonObject body, String key) {
        JsonElement e = body == null ? null : body.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }
}
