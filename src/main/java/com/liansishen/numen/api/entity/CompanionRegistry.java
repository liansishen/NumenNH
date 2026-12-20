package com.liansishen.numen.api.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletionException;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.entity.Attendance.Outside;
import com.liansishen.numen.api.entity.Attendance.Why;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.api.records.RosterBook;

/**
 * 同伴名册（持久化到世界数据库 {@link RosterBook}，内存保留不可变快照）。
 */
@com.liansishen.numen.api.Internal
public final class CompanionRegistry {

    public record Entry(String name, UUID owner, String dimension, BlockPos pos, String skinValue, String skinSig,
        String skinRef, Outside outside, long leftAt) {

        public Entry(String name, UUID owner, String dimension, BlockPos pos) {
            this(name, owner, dimension, pos, "", "", "", Outside.NONE, -1L);
        }

        public Entry(String name, UUID owner, int dimensionId, BlockPos pos) {
            this(name, owner, McRegistries.dimensionKey(dimensionId), pos);
        }

        public int dimensionId() {
            return McRegistries.parseDimensionId(this.dimension);
        }

        public Entry movedTo(String nextDimension, BlockPos nextPos) {
            return new Entry(this.name, this.owner, nextDimension, nextPos, this.skinValue, this.skinSig, this.skinRef,
                this.outside, this.leftAt);
        }

        public Entry movedTo(int dimensionId, BlockPos nextPos) {
            return movedTo(McRegistries.dimensionKey(dimensionId), nextPos);
        }

        public Entry withSkin(String value, String sig, String ref) {
            return new Entry(
                this.name,
                this.owner,
                this.dimension,
                this.pos,
                value == null ? "" : value,
                sig == null ? "" : sig,
                ref == null ? "" : ref,
                this.outside,
                this.leftAt);
        }

        Entry outside(Outside next) {
            return new Entry(this.name, this.owner, this.dimension, this.pos, this.skinValue, this.skinSig, this.skinRef,
                next, this.leftAt);
        }

        Entry leftAt(long at) {
            return new Entry(this.name, this.owner, this.dimension, this.pos, this.skinValue, this.skinSig, this.skinRef,
                this.outside, at);
        }

        public String removedFor() {
            return this.outside.server() ? this.outside.reason() : "";
        }
    }

    private record Loaded(MinecraftServer server, CompanionRegistry registry) {}

    private static volatile Loaded current;

    private final Database database;
    private volatile Map<UUID, Entry> entries = Map.of();
    private volatile Map<UUID, Map<String, String>> options = Map.of();
    private final String worldId;

    private CompanionRegistry(Database database, String worldId) {
        this.database = database;
        this.worldId = worldId;
    }

    /** 必须在 {@link WorldDatabase#register()} 之后调用。 */
    public static void register() {
        ServerLifecycle.onStarting(server -> current = new Loaded(server, load(WorldDatabase.of(server))));
        ServerLifecycle.onStopped(() -> current = null);
    }

    private record Stored(List<RosterBook.Row> rows, Optional<String> worldId,
        Map<String, Map<String, String>> options) {}

    public static CompanionRegistry load(Database database) {
        Stored stored;
        String worldId;
        try {
            stored = database
                .read(reads -> new Stored(RosterBook.all(reads), RosterBook.worldId(reads), RosterBook.options(reads)))
                .join();
            worldId = stored.worldId().orElse(null);
            if (worldId == null) {
                String minted = UUID.randomUUID().toString();
                database.write(tx -> {
                    RosterBook.setWorldId(tx, minted);
                    return null;
                }).join();
                worldId = minted;
            }
        } catch (CompletionException e) {
            throw new IllegalStateException("Cannot load the companion roster from the world database", e.getCause());
        }
        CompanionRegistry loaded = new CompanionRegistry(database, worldId);
        Map<UUID, Entry> read = new HashMap<>();
        for (RosterBook.Row row : stored.rows()) {
            read.put(UUID.fromString(row.companion()), entry(row));
        }
        loaded.entries = Map.copyOf(read);
        Map<UUID, Map<String, String>> picked = new HashMap<>();
        stored.options().forEach((companion, byOption) -> picked.put(UUID.fromString(companion), Map.copyOf(byOption)));
        loaded.options = Map.copyOf(picked);
        return loaded;
    }

    public static CompanionRegistry get(MinecraftServer server) {
        Loaded loaded = current;
        if (loaded == null || loaded.server() != server) {
            throw new IllegalStateException("The companion roster is not loaded for this server");
        }
        return loaded.registry();
    }

    public String worldId() {
        return this.worldId;
    }

    public void put(UUID companionUuid, Entry entry) {
        if (entry.equals(this.entries.get(companionUuid))) {
            return;
        }
        Map<UUID, Entry> next = new HashMap<>(this.entries);
        next.put(companionUuid, entry);
        this.entries = Map.copyOf(next);
        WorldDatabase.keep(
            this.database,
            "saving the roster entry of companion " + companionUuid,
            tx -> RosterBook.put(tx, row(companionUuid, entry)));
    }

    public Entry find(UUID companionUuid) {
        return this.entries.get(companionUuid);
    }

    public void remove(UUID companionUuid) {
        if (dismissed(companionUuid)) {
            WorldDatabase.keep(
                this.database,
                "removing the roster entry of companion " + companionUuid,
                tx -> RosterBook.remove(tx, companionUuid.toString()));
        }
    }

    public boolean dismissed(UUID companionUuid) {
        if (!this.entries.containsKey(companionUuid)) {
            return false;
        }
        Map<UUID, Entry> next = new HashMap<>(this.entries);
        next.remove(companionUuid);
        this.entries = Map.copyOf(next);
        Map<UUID, Map<String, String>> nextOptions = new HashMap<>(this.options);
        nextOptions.remove(companionUuid);
        this.options = Map.copyOf(nextOptions);
        return true;
    }

    public String optionOf(UUID companionUuid, String optionId) {
        Map<String, String> picked = this.options.get(companionUuid);
        return picked == null ? null : picked.get(optionId);
    }

    public void setOption(UUID companionUuid, String optionId, String choiceId) {
        if (choiceId.equals(optionOf(companionUuid, optionId))) {
            return;
        }
        Map<String, String> byOption = new HashMap<>(this.options.getOrDefault(companionUuid, Map.of()));
        byOption.put(optionId, choiceId);
        Map<UUID, Map<String, String>> next = new HashMap<>(this.options);
        next.put(companionUuid, Map.copyOf(byOption));
        this.options = Map.copyOf(next);
        WorldDatabase.keep(
            this.database,
            "saving the setting " + optionId + " of companion " + companionUuid,
            tx -> RosterBook.setOption(tx, companionUuid.toString(), optionId, choiceId));
    }

    public List<UUID> all() {
        return new ArrayList<>(this.entries.keySet());
    }

    public List<Map.Entry<UUID, Entry>> ownedBy(UUID ownerUuid) {
        List<Map.Entry<UUID, Entry>> out = new ArrayList<>();
        for (Map.Entry<UUID, Entry> e : this.entries.entrySet()) {
            if (e.getValue().owner().equals(ownerUuid)) {
                out.add(e);
            }
        }
        return out;
    }

    public void markOutside(UUID uuid, Outside outside) {
        Entry e = this.entries.get(uuid);
        if (e == null) {
            return;
        }
        put(uuid, e.outside(outside));
    }

    public void markReturned(UUID uuid) {
        Entry e = this.entries.get(uuid);
        if (e == null || !e.outside().isOutside()) {
            return;
        }
        put(uuid, e.outside(Outside.NONE));
    }

    public void markLeftAt(UUID uuid, long gameTime) {
        Entry e = this.entries.get(uuid);
        if (e == null) {
            return;
        }
        put(uuid, e.leftAt(gameTime));
    }

    static RosterBook.Row row(UUID companion, Entry e) {
        return new RosterBook.Row(
            companion.toString(),
            e.owner().toString(),
            e.name(),
            e.dimension(),
            e.pos().x(),
            e.pos().y(),
            e.pos().z(),
            e.skinValue(),
            e.skinSig(),
            e.skinRef(),
            e.outside().isOutside() ? Optional.of(e.outside().why().name().toLowerCase(Locale.ROOT)) : Optional.empty(),
            e.outside().reason(),
            e.leftAt() < 0 ? OptionalLong.empty() : OptionalLong.of(e.leftAt()));
    }

    private static Entry entry(RosterBook.Row row) {
        Outside outside = row.outsideWhy().map(why -> new Outside(whyOf(why), row.outsideReason())).orElse(Outside.NONE);
        return new Entry(
            row.name(),
            UUID.fromString(row.owner()),
            row.dimension(),
            new BlockPos(row.x(), row.y(), row.z()),
            row.skinValue(),
            row.skinSig(),
            row.skinRef(),
            outside,
            row.leftAt().orElse(-1L));
    }

    private static Why whyOf(String name) {
        for (Why why : Why.values()) {
            if (why != Why.NONE && why.name().equalsIgnoreCase(name)) {
                return why;
            }
        }
        throw new IllegalStateException("The roster has an unknown reason for being left outside: " + name);
    }
}
