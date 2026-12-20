package com.liansishen.numen.api.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.shaded.gson.JsonParser;

/**
 * 配置目录的幂等迁移台账。
 */
public final class ConfigMigrations {

    private ConfigMigrations() {}

    public static void run(Path numenConfigDir) {
        step("park-dead-site-catalog", () -> parkDeadSiteCatalog(numenConfigDir));
    }

    private static void parkDeadSiteCatalog(Path dir) throws IOException {
        park(dir.resolve("models.json"));
        park(dir.resolve("providers.json"));
    }

    private static void park(Path file) throws IOException {
        if (!Files.exists(file) || !isSiteCatalog(file)) {
            return;
        }
        Path bak = file.resolveSibling(file.getFileName() + ".bak");
        if (Files.exists(bak)) {
            Files.delete(file);
        } else {
            Files.move(file, bak);
        }
        Constants.LOG.info(
            "[numen] the site catalogue is built in now; moved the old file {} away",
            file.getFileName());
    }

    private static boolean isSiteCatalog(Path file) {
        try {
            var root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            return root.isJsonObject() && root.getAsJsonObject().has("providers")
                && root.getAsJsonObject().get("providers").isJsonArray();
        } catch (Exception e) {
            return false;
        }
    }

    private static void step(String name, ThrowingRunnable body) {
        try {
            body.run();
        } catch (Exception e) {
            Constants.LOG.warn("[numen] config migration '{}' failed — continuing with defaults", name, e);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
