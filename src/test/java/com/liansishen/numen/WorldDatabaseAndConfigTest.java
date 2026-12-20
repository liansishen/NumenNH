package com.liansishen.numen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import com.liansishen.numen.api.config.ConfigMigrations;
import com.liansishen.numen.api.config.ServerSettings;
import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.home.Home;
import com.liansishen.numen.api.keys.Keychain;
import com.liansishen.numen.api.library.EntryId;
import com.liansishen.numen.api.library.Library;
import com.liansishen.numen.api.library.Provenance;
import com.liansishen.numen.api.library.Shelf;
import com.liansishen.numen.api.library.Switches;
import com.liansishen.numen.api.persona.PersonaLibrary;
import com.liansishen.numen.api.records.PeopleBook;
import com.liansishen.numen.api.records.RosterBook;
import com.liansishen.numen.api.store.Io;

public class WorldDatabaseAndConfigTest {

    @Test
    public void worldDatabaseMigratesAllEightSchemasAndPersists() throws Exception {
        Path root = Files.createTempDirectory("numen-worlddb-test");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Database db = null;
        try {
            db = WorldDatabase.openAt(root.resolve("numen.db"), root.resolve("natives"), executor)
                .get(15, TimeUnit.SECONDS);
            assertEquals(8, WorldDatabase.schemas().size());

            RosterBook.Row row = new RosterBook.Row(
                "c-1",
                "o-1",
                "Alice",
                "minecraft:overworld",
                1,
                64,
                2,
                "",
                "",
                "",
                Optional.empty(),
                "",
                OptionalLong.empty());
            db.write(tx -> {
                RosterBook.setWorldId(tx, "world-1");
                RosterBook.put(tx, row);
                PeopleBook.put(tx, "o-1", "OwnerName", 100L);
                return null;
            }).get(10, TimeUnit.SECONDS);

            assertEquals(Optional.of("world-1"), db.read(RosterBook::worldId).get(10, TimeUnit.SECONDS));
            assertEquals(1, db.read(RosterBook::all).get(10, TimeUnit.SECONDS).size());
            Map<String, String> names = db.read(r -> PeopleBook.names(r, List.of("o-1"))).get(10, TimeUnit.SECONDS);
            assertEquals("OwnerName", names.get("o-1"));

            db.settle().get(10, TimeUnit.SECONDS);
        } finally {
            if (db != null) {
                db.close().get(10, TimeUnit.SECONDS);
            }
            executor.shutdownNow();
            deleteTree(root);
        }
    }

    @Test
    public void serverSettingsAndMigrationsWork() throws Exception {
        Path root = Files.createTempDirectory("numen-config-test");
        try {
            Home home = new Home(root.resolve("server"), Io.direct(e -> {
                throw new AssertionError("Unexpected IO error", e);
            }));
            ServerSettings settings = new ServerSettings(home);
            assertEquals(0, settings.maxCompanions());
            assertTrue(Files.isRegularFile(home.file(ServerSettings.FILE)));

            settings.setMaxCompanions(5);
            ServerSettings reloaded = new ServerSettings(home);
            assertEquals(5, reloaded.maxCompanions());

            Path legacy = root.resolve("providers.json");
            Files.writeString(legacy, "{\"providers\":[]}", StandardCharsets.UTF_8);
            ConfigMigrations.run(root);
            assertFalse(Files.exists(legacy));
            assertTrue(Files.exists(root.resolve("providers.json.bak")));
            // 幂等重复执行
            ConfigMigrations.run(root);
            assertTrue(Files.exists(root.resolve("providers.json.bak")));
        } finally {
            deleteTree(root);
        }
    }

    @Test
    public void keychainAndPersonaLibraryReadWrite() throws Exception {
        Path root = Files.createTempDirectory("numen-lib-test");
        try {
            Home home = new Home(root, Io.direct(e -> {
                throw new AssertionError("Unexpected IO error", e);
            }));
            Keychain keychain = new Keychain(home);
            keychain.put("openai", "sk-test-123");
            assertEquals("sk-test-123", keychain.get("openai"));
            Keychain reloadedKeys = new Keychain(home);
            assertEquals("sk-test-123", reloadedKeys.get("openai"));

            Shelf shelf = new Shelf(PersonaLibrary.KIND, home);
            EntryId id = EntryId.parse("user:helper");
            shelf.write(id, "---\nname: Helper\n---\nAlways cheerful.");
            Library library = new Library(PersonaLibrary.KIND, shelf, Switches.inMemory(), Provenance.Source.NONE);
            PersonaLibrary personas = new PersonaLibrary(library);
            PersonaLibrary.Persona persona = personas.get("user:helper");
            assertNotNull(persona);
            assertEquals("Helper", persona.name());
            assertEquals("Always cheerful.", persona.text());
        } finally {
            deleteTree(root);
        }
    }

    private static void deleteTree(Path root) {
        try (var stream = Files.walk(root)) {
            stream.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {}
    }
}
