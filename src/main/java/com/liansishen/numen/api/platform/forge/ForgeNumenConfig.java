package com.liansishen.numen.api.platform.forge;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.NumenPaths;
import com.liansishen.numen.api.platform.services.INumenConfig;
import com.liansishen.numen.shaded.gson.Gson;
import com.liansishen.numen.shaded.gson.GsonBuilder;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

/**
 * 服务端配置持久化实现：{@code config/numen/numen.json}（使用 relocated Gson 2.10）。
 */
public final class ForgeNumenConfig implements INumenConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "numen.json";

    private volatile boolean loaded;
    private volatile String proxy = "";

    private synchronized void ensureLoaded() {
        if (this.loaded) {
            return;
        }
        this.loaded = true;
        Path file = configFile();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
            if (obj.has("proxy") && obj.get("proxy").isJsonPrimitive()) {
                this.proxy = obj.get("proxy").getAsString().trim();
            }
        } catch (Exception e) {
            Constants.LOG.warn("[numen-config] failed to read {}; using defaults", file, e);
        }
    }

    @Override
    public String getProxy() {
        ensureLoaded();
        return this.proxy;
    }

    @Override
    public synchronized void setProxy(String value) {
        ensureLoaded();
        this.proxy = value == null ? "" : value.trim();
    }

    @Override
    public synchronized void save() {
        ensureLoaded();
        Path file = configFile();
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            JsonObject obj = new JsonObject();
            obj.addProperty("proxy", this.proxy);
            Files.writeString(file, GSON.toJson(obj), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Constants.LOG.warn("[numen-config] failed to save {}", file, e);
        }
    }

    private static Path configFile() {
        return NumenPaths.config().resolve(FILE_NAME);
    }
}
