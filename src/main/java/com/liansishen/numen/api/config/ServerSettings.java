package com.liansishen.numen.api.config;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.home.Home;
import com.liansishen.numen.api.store.JsonDoc;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonPrimitive;

/**
 * 服主管的服务器设置：{@code config/numen/server/server.json}。
 */
public final class ServerSettings {

    public static final String FILE = "server.json";

    private final JsonDoc doc;
    private volatile int maxCompanions;

    public ServerSettings(Home server) {
        this.doc = new JsonDoc(server.file(FILE), JsonDoc.Format.of(1), server.io());
        reload();
    }

    public synchronized void reload() {
        this.maxCompanions = 0;
        try {
            JsonObject root = this.doc.read().orElse(null);
            if (root == null) {
                this.doc.write(toJson());
                return;
            }
            if (root.get("maxCompanions") instanceof JsonPrimitive max && max.isNumber()) {
                this.maxCompanions = Math.max(0, max.getAsInt());
            }
        } catch (RuntimeException unreadable) {
            Constants.LOG.warn(
                "[numen-server] {} cannot be read, using default settings: {}",
                this.doc.file(),
                unreadable.toString());
        }
    }

    public int maxCompanions() {
        return this.maxCompanions;
    }

    public synchronized void setMaxCompanions(int max) {
        this.maxCompanions = Math.max(0, max);
        this.doc.write(toJson());
    }

    private JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("maxCompanions", this.maxCompanions);
        return root;
    }
}
