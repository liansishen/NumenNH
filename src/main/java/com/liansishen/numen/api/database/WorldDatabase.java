package com.liansishen.numen.api.database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.NumenIo;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.db.Schema;
import com.liansishen.numen.api.db.Tx;
import com.liansishen.numen.api.db.sqlite.SqliteBackend;
import com.liansishen.numen.api.entity.RosterLegacy;
import com.liansishen.numen.api.home.Homes;
import com.liansishen.numen.api.permission.PermissionLegacy;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.api.records.MemoryBook;
import com.liansishen.numen.api.records.PeopleBook;
import com.liansishen.numen.api.records.QueueBook;
import com.liansishen.numen.api.records.RosterBook;
import com.liansishen.numen.api.records.StreamBook;
import com.liansishen.numen.api.records.TimerBook;
import com.liansishen.numen.api.seat.LegacyConversations;
import com.liansishen.numen.api.social.Social;
import com.liansishen.numen.api.task.TimerLegacy;
import com.liansishen.numen.permission.PermissionBook;

/**
 * 世界级 SQLite 数据库：{@code <world>/numen/numen.db}，管理全部 8 张核心表。
 */
public final class WorldDatabase {

    private static final String FILE = "numen.db";
    private static final String NATIVE_DIR = "native";

    public static List<Schema> schemas() {
        return List.of(
            StreamBook.schema(tx -> {}),
            MemoryBook.SCHEMA,
            QueueBook.SCHEMA,
            RosterBook.schema(tx -> {}),
            TimerBook.schema(tx -> {}),
            PermissionBook.schema(tx -> {}),
            Social.SCHEMA,
            PeopleBook.SCHEMA);
    }

    public static List<Schema> schemas(LegacySavedData legacy) {
        return List.of(
            StreamBook.schema(tx -> {}),
            MemoryBook.SCHEMA,
            QueueBook.SCHEMA,
            RosterBook.schema(RosterLegacy.importFrom(legacy)),
            TimerBook.schema(TimerLegacy.importFrom(legacy)),
            PermissionBook.schema(PermissionLegacy.importFrom(legacy)),
            Social.SCHEMA,
            PeopleBook.SCHEMA);
    }

    public static List<Schema> schemas(LegacySavedData legacy, Path numenDir) {
        return List.of(
            StreamBook.schema(new LegacyConversations(legacy, numenDir)),
            MemoryBook.SCHEMA,
            QueueBook.SCHEMA,
            RosterBook.schema(RosterLegacy.importFrom(legacy)),
            TimerBook.schema(TimerLegacy.importFrom(legacy)),
            PermissionBook.schema(PermissionLegacy.importFrom(legacy)),
            Social.SCHEMA,
            PeopleBook.SCHEMA);
    }

    private record Open(MinecraftServer server, Database database) {}

    private static volatile Open current;

    private WorldDatabase() {}

    public static void register() {
        ServerLifecycle.onStarting(WorldDatabase::open);
        ServerLifecycle.onSaved(WorldDatabase::settle);
        ServerLifecycle.afterStopped(WorldDatabase::close);
    }

    /**
     * 在指定路径直接打开 8 张生产表，便于无头单元测试复用。
     */
    public static CompletableFuture<Database> openAt(Path dbFile, Path nativeDir, Executor executor) {
        return openAt(dbFile, nativeDir, schemas(), executor);
    }

    private static CompletableFuture<Database> openAt(Path dbFile, Path nativeDir, List<Schema> schemas,
        Executor executor) {
        try {
            if (dbFile.getParent() != null) {
                Files.createDirectories(dbFile.getParent());
            }
            Files.createDirectories(nativeDir);
        } catch (IOException e) {
            return CompletableFuture.failedFuture(new IllegalStateException("Cannot prepare db dirs for " + dbFile, e));
        }
        return Database.open(new SqliteBackend(dbFile, nativeDir), schemas, executor);
    }

    public static void keep(Database database, String what, Consumer<Tx> change) {
        database.write(tx -> {
            change.accept(tx);
            return null;
        }).whenComplete((done, error) -> {
            if (error != null) {
                Constants.LOG.error(
                    "[numen-db] {} failed; the change is kept in memory but lost at the next restart",
                    what,
                    error);
            }
        });
    }

    public static Database of(MinecraftServer server) {
        Open open = current;
        if (open == null || open.server() != server) {
            throw new IllegalStateException("The world database is not open for this server");
        }
        return open.database();
    }

    public static String busy() {
        Open open = current;
        return open == null || open.database().idle() ? null : "the world database lane is still working";
    }

    private static void open(MinecraftServer server) {
        Homes homes = Homes.of(server);
        Path file = homes.world().resolve(FILE);
        Path nativeDir = homes.server().dir().resolve(NATIVE_DIR);
        try {
            Database database = openAt(file, nativeDir, schemas(LegacySavedData.of(server), homes.world()),
                NumenIo.executor()).join();
            current = new Open(server, database);
        } catch (CompletionException e) {
            throw new IllegalStateException("Cannot open the world database " + file, e.getCause());
        }
        Constants.LOG.info("[numen-db] opened {}", file.toAbsolutePath().normalize());
    }

    private static void settle(MinecraftServer server) {
        Open open = current;
        if (open == null || open.server() != server) {
            return;
        }
        open.database().settle().whenComplete((ignored, error) -> {
            if (error != null) {
                Constants.LOG.warn("[numen-db] settling the database after a world save failed", error);
            }
        });
    }

    private static void close() {
        Open open = current;
        current = null;
        if (open == null) {
            return;
        }
        try {
            open.database().close().get(NumenIo.DRAIN_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            Constants.LOG.warn(
                "[numen-db] the database did not close within {} seconds; the last few writes may not have landed",
                NumenIo.DRAIN_SECONDS);
        } catch (ExecutionException e) {
            Constants.LOG.warn("[numen-db] closing the database failed", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Constants.LOG.warn(
                "[numen-db] waiting for the database to close was interrupted; the last few writes may not have landed");
        }
    }
}
