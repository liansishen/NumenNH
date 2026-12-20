package com.liansishen.numen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import com.liansishen.lua.LuaSandbox;
import com.liansishen.numen.api.ai.AiLog;
import com.liansishen.numen.api.db.sqlite.SqliteBackend;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

public class CoreBundleSmokeTest {

    @Test
    public void relocatedGson210WorksAlongsideMcGson() {
        JsonObject parsed = JsonParser.parseString("{\"ok\":true,\"n\":42}")
            .getAsJsonObject();
        JsonObject copy = parsed.deepCopy();
        assertTrue(copy.get("ok").getAsBoolean());
        assertEquals(42, copy.get("n").getAsInt());

        // Verify vanilla MC 1.7.10 Gson 2.2.4 is still on the classpath untouched.
        com.google.gson.JsonObject legacy = new com.google.gson.JsonParser().parse("{\"legacy\":true}")
            .getAsJsonObject();
        assertTrue(legacy.get("legacy").getAsBoolean());
    }

    @Test
    public void slf4jBridgeRoutesToLog4j2NotNop() {
        assertNotNull(AiLog.LOG);
        assertFalse(
            "Expected Log4j2LoggerAdapter, got " + AiLog.LOG.getClass().getName(),
            AiLog.LOG.getClass().getName().contains("NOP"));
        AiLog.LOG.info("CoreBundleSmokeTest SLF4J bridge check: {}", "ok");
    }

    @Test
    public void luaSandboxRunsOnVirtualThread() throws Exception {
        LuaSandbox sandbox = LuaSandbox
            .builder(new LuaSandbox.Limits(10_000, 100_000, 1024 * 1024, Duration.ofSeconds(5)))
            .build();
        CompletableFuture<LuaSandbox.Outcome> done = new CompletableFuture<>();
        LuaSandbox.Running running = sandbox.start("smoke.lua", "return 1 + 2", List.of(), done::complete);
        LuaSandbox.Outcome outcome = running.await();
        assertEquals(LuaSandbox.Ending.FINISHED, outcome.ending());
        assertEquals(3L, outcome.value());
        assertEquals(LuaSandbox.Ending.FINISHED, done.get(1, TimeUnit.SECONDS).ending());
    }

    @Test
    public void sqliteNativeLibraryLoadsAndPersists() throws Exception {
        Path tempRoot = Files.createTempDirectory("numen-sqlite-smoke");
        Path dbFile = tempRoot.resolve("test.db");
        Path nativeDir = tempRoot.resolve("natives");
        SqliteBackend backend = new SqliteBackend(dbFile, nativeDir);
        try (Connection conn = backend.open(); Statement st = conn.createStatement()) {
            st.execute("CREATE TABLE kv (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
            st.execute("INSERT INTO kv (k, v) VALUES ('hello', 'gtnh29')");
            try (ResultSet rs = st.executeQuery("SELECT v FROM kv WHERE k = 'hello'")) {
                assertTrue(rs.next());
                assertEquals("gtnh29", rs.getString("v"));
            }
            backend.settle(conn);
        } finally {
            try (var stream = Files.walk(tempRoot)) {
                stream.sorted((a, b) -> b.compareTo(a))
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (Exception ignored) {}
                    });
            }
        }
    }
}
