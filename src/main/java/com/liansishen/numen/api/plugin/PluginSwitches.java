package com.liansishen.numen.api.plugin;

import java.util.LinkedHashSet;
import java.util.Set;

import com.liansishen.numen.api.home.Homes;
import com.liansishen.numen.api.store.JsonDoc;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonElement;
import com.liansishen.numen.shaded.gson.JsonObject;

public final class PluginSwitches {

    public static final String FILE = "plugins.json";

    private final JsonDoc doc;

    public PluginSwitches(JsonDoc doc) {
        this.doc = doc;
    }

    public static PluginSwitches onDisk() {
        var server = Homes.serverHome();
        return new PluginSwitches(new JsonDoc(server.file(FILE), JsonDoc.Format.of(1), server.io()));
    }

    public Set<String> disabled() {
        Set<String> out = new LinkedHashSet<>();
        JsonObject root = this.doc.read().orElse(null);
        if (root != null && root.get("disabled") instanceof JsonArray ids) {
            for (JsonElement id : ids) {
                out.add(id.getAsString());
            }
        }
        return out;
    }

    public void write(Set<String> disabled) {
        JsonArray ids = new JsonArray();
        disabled.forEach(ids::add);
        JsonObject root = new JsonObject();
        root.add("disabled", ids);
        this.doc.write(root);
    }
}
