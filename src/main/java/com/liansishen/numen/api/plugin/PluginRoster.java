package com.liansishen.numen.api.plugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.NumenPlugin;
import com.liansishen.numen.api.agent.scope.Scope;
import com.liansishen.numen.api.platform.Services;

public final class PluginRoster {

    public enum Source {
        BUNDLED,
        JAR,
        SCRIPT
    }

    public enum Status {
        LOADED,
        DISABLED,
        FAILED
    }

    public enum Unloading {
        LIVE,
        NEEDS_RESTART
    }

    public enum Kind {
        API,
        MODULE,
        SKILL,
        COMMAND,
        EVENT_LISTENER,
        EVENT_TYPE,
        GEAR_SOURCE,
        RANGED_WEAPON,
        ANSWER,
        COMPANION_OPTION
    }

    public record Meta(String name, String version, List<String> authors) {

        public static final Meta NONE = new Meta("", "", List.of());
    }

    public record Plugin(String id, String name, String version, List<String> authors, String target, Source source,
        Status status, String reason, boolean disabled, boolean pending, Map<Kind, Integer> adds) {}

    private static final class Entry {

        Source source;
        String target = "";
        Status status = Status.LOADED;
        String reason = "";
        final Map<Kind, Integer> adds = new EnumMap<>(Kind.class);
        final List<NumenPlugin> setups = new ArrayList<>();
        Unloading unloading = Unloading.LIVE;
        Function<Scope, NumenApi> doors;
        Scope scope;

        Entry(Source source) {
            this.source = source;
        }
    }

    private final Supplier<PluginSwitches> switches;
    private final Function<String, Meta> metaOf;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private Set<String> disabledIds;
    private final Object lifecycle = new Object();

    public PluginRoster(Supplier<PluginSwitches> switches, Function<String, Meta> metaOf) {
        this.switches = switches;
        this.metaOf = metaOf;
    }

    public static Meta platformMeta(String modId) {
        var platform = Services.platform();
        String name = platform.modName(modId);
        return name == null ? Meta.NONE : new Meta(name, platform.modVersion(modId), platform.modAuthors(modId));
    }

    public synchronized boolean admit(Source source, String id, String target) {
        Entry entry = entry(id, source);
        if (!entry.setups.isEmpty() && entry.source != source) {
            throw new IllegalArgumentException(
                "the plugin id '" + id + "' is already used by a " + entry.source + " plugin; a " + source
                    + " plugin cannot add to it");
        }
        entry.source = source;
        entry.target = target;
        return begin(id, entry);
    }

    public void run(String id, NumenPlugin plugin, Unloading unloading, Function<Scope, NumenApi> doors) {
        synchronized (this.lifecycle) {
            boolean enabled;
            Scope active;
            synchronized (this) {
                Entry entry = entry(id, null);
                entry.setups.add(plugin);
                entry.doors = doors;
                if (unloading == Unloading.NEEDS_RESTART) {
                    entry.unloading = Unloading.NEEDS_RESTART;
                }
                enabled = begin(id, entry);
                active = entry.scope;
            }
            if (!enabled) {
                return;
            }
            try {
                if (active != null) {
                    runSetups(id, active, List.of(plugin));
                } else {
                    activate(id);
                }
            } catch (Throwable t) {
                synchronized (this) {
                    entry(id, null).setups.remove(plugin);
                }
                Registrations.changed();
                throw t;
            }
        }
        Registrations.changed();
    }

    public synchronized void failed(String id, Throwable cause) {
        Entry entry = entry(id, null);
        entry.status = Status.FAILED;
        entry.reason = cause.toString();
    }

    private boolean begin(String id, Entry entry) {
        if (disabledIds().contains(id)) {
            entry.status = Status.DISABLED;
            return false;
        }
        return true;
    }

    private synchronized void count(String id, Kind kind, int n) {
        if (n > 0) {
            entry(id, null).adds.merge(kind, n, Integer::sum);
        }
    }

    private Entry entry(String id, Source source) {
        return this.entries.computeIfAbsent(id, key -> new Entry(source != null ? source : Source.JAR));
    }

    private void activate(String id) {
        Scope scope = new Scope();
        List<NumenPlugin> setups;
        synchronized (this) {
            Entry entry = entry(id, null);
            setups = List.copyOf(entry.setups);
            entry.scope = scope;
            entry.adds.clear();
            entry.status = Status.LOADED;
            entry.reason = "";
        }
        runSetups(id, scope, setups);
    }

    private void runSetups(String id, Scope scope, List<NumenPlugin> setups) {
        Function<Scope, NumenApi> doors;
        synchronized (this) {
            doors = entry(id, null).doors;
        }
        NumenApi door = new CountingApi(doors.apply(scope), (kind, n) -> count(id, kind, n));
        try {
            for (NumenPlugin setup : setups) {
                setup.setup(door);
            }
        } catch (Throwable t) {
            deactivate(id);
            failed(id, t);
            throw t;
        }
    }

    private void deactivate(String id) {
        Scope scope;
        synchronized (this) {
            Entry entry = entry(id, null);
            scope = entry.scope;
            entry.scope = null;
            entry.adds.clear();
            entry.status = Status.DISABLED;
        }
        if (scope != null) {
            scope.close();
        }
    }

    public void withdraw(String id) {
        synchronized (this.lifecycle) {
            requireUnloadable(id);
            deactivate(id);
            synchronized (this) {
                this.entries.remove(id);
            }
        }
        Registrations.changed();
    }

    public void reload(String id) {
        synchronized (this.lifecycle) {
            requireUnloadable(id);
            deactivate(id);
            if (!disabled(id)) {
                activate(id);
            }
        }
        Registrations.changed();
    }

    private synchronized void requireUnloadable(String id) {
        Entry entry = this.entries.get(id);
        if (entry == null) {
            throw new IllegalArgumentException("no such plugin: " + id);
        }
        if (entry.unloading == Unloading.NEEDS_RESTART && entry.scope != null) {
            throw new IllegalStateException(
                "plugin '" + id + "' changed things outside the door (a Mixin, a loader listener, a client block); "
                    + "unloading it needs a restart");
        }
    }

    private synchronized Set<String> disabledIds() {
        if (this.disabledIds == null) {
            this.disabledIds = new LinkedHashSet<>(this.switches.get().disabled());
        }
        return this.disabledIds;
    }

    private synchronized boolean disabled(String id) {
        return disabledIds().contains(id);
    }

    public String setDisabled(String id, boolean disabled) {
        String problem = null;
        synchronized (this.lifecycle) {
            synchronized (this) {
                if (!this.entries.containsKey(id)) {
                    return "no such plugin";
                }
                if (disabled ? disabledIds().add(id) : disabledIds().remove(id)) {
                    this.switches.get().write(this.disabledIds);
                }
            }
            if (disabled) {
                if (isActive(id) && !needsRestart(id)) {
                    deactivate(id);
                }
            } else if (canActivate(id)) {
                try {
                    activate(id);
                } catch (Throwable t) {
                    problem = t.toString();
                }
            }
        }
        Registrations.changed();
        return problem;
    }

    private synchronized boolean isActive(String id) {
        return this.entries.get(id).scope != null;
    }

    private synchronized boolean needsRestart(String id) {
        return this.entries.get(id).unloading == Unloading.NEEDS_RESTART;
    }

    private synchronized boolean canActivate(String id) {
        Entry entry = this.entries.get(id);
        return entry.scope == null && entry.status == Status.DISABLED && !entry.setups.isEmpty();
    }

    public synchronized List<Plugin> plugins() {
        List<Plugin> out = new ArrayList<>();
        this.entries.forEach((id, entry) -> out.add(plugin(id, entry)));
        return out;
    }

    private Plugin plugin(String id, Entry e) {
        Meta carrier = this.metaOf.apply(e.source == Source.BUNDLED ? Constants.MOD_ID : id);
        Meta named = e.source == Source.BUNDLED && !e.target.isEmpty() ? this.metaOf.apply(e.target) : carrier;
        boolean off = disabled(id);
        boolean mismatch = e.status != Status.FAILED && off == (e.status == Status.LOADED);
        return new Plugin(
            id,
            named.name().isEmpty() ? id : named.name(),
            carrier.version(),
            carrier.authors(),
            e.target,
            e.source,
            e.status,
            e.reason,
            off,
            mismatch,
            Collections.unmodifiableMap(new EnumMap<>(e.adds)));
    }
}
