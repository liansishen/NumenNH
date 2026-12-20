package com.liansishen.numen.api.permission;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.permission.Edit;
import com.liansishen.numen.permission.PermissionBook;
import com.liansishen.numen.permission.Preset;
import com.liansishen.numen.permission.Settings;

public final class PermissionStore {

    private record Loaded(MinecraftServer server, Map<UUID, PermissionStore> stores) {}

    private static volatile Loaded current;

    private final UUID owner;
    private final Database database;
    private final Map<UUID, Settings> settings;

    public PermissionStore(UUID owner, Database database, Map<UUID, Settings> loaded) {
        this.owner = owner;
        this.database = database;
        this.settings = new HashMap<>(loaded);
    }

    public static void register() {
        ServerLifecycle.onStarting(PermissionStore::load);
        ServerLifecycle.onStopped(() -> current = null);
    }

    private static void load(MinecraftServer server) {
        current = new Loaded(server, new ConcurrentHashMap<>(readStores(WorldDatabase.of(server))));
    }

    static Map<UUID, PermissionStore> readStores(Database database) {
        Map<String, Map<String, Settings>> all;
        try {
            all = database.read(PermissionBook::readAll).join();
        } catch (CompletionException e) {
            throw new IllegalStateException("Cannot load the permission settings from the world database", e.getCause());
        }
        Map<UUID, PermissionStore> stores = new HashMap<>();
        all.forEach((owner, companions) -> {
            Map<UUID, Settings> byCompanion = new HashMap<>();
            companions.forEach((companion, one) -> byCompanion.put(UUID.fromString(companion), one));
            stores.put(UUID.fromString(owner), new PermissionStore(UUID.fromString(owner), database, byCompanion));
        });
        return stores;
    }

    public static PermissionStore of(MinecraftServer server, UUID owner) {
        Loaded loaded = current;
        if (loaded == null || loaded.server() != server) {
            throw new IllegalStateException("The permission settings are not loaded for this server");
        }
        return loaded.stores().computeIfAbsent(owner, o -> new PermissionStore(o, WorldDatabase.of(server), Map.of()));
    }

    public static void dismissed(MinecraftServer server, UUID companion) {
        Loaded loaded = current;
        if (loaded == null || loaded.server() != server) {
            throw new IllegalStateException("The permission settings are not loaded for this server");
        }
        for (PermissionStore store : loaded.stores().values()) {
            if (store.settings.remove(companion) != null) {
                PermissionFeed.changed(store.owner);
            }
        }
    }

    public Settings settingsOf(UUID companion) {
        return this.settings.getOrDefault(companion, Settings.FACTORY);
    }

    public void edit(UUID companion, Edit edit) {
        put(companion, edit.applyTo(settingsOf(companion)));
    }

    public void preset(UUID companion, Preset preset) {
        put(companion, settingsOf(companion).with(preset));
    }

    public void remember(UUID companion, List<Settings.Entry> entries) {
        Settings now = settingsOf(companion);
        for (Settings.Entry entry : entries) {
            now = now.withName(entry.verb(), entry.name());
        }
        put(companion, now);
    }

    private void put(UUID companion, Settings next) {
        if (!next.equals(settingsOf(companion))) {
            this.settings.put(companion, next);
            PermissionFeed.changed(this.owner);
            WorldDatabase.keep(
                this.database,
                "saving the settings of companion " + companion + " for owner " + this.owner,
                tx -> PermissionBook.replace(tx, this.owner.toString(), companion.toString(), next));
        }
    }
}
