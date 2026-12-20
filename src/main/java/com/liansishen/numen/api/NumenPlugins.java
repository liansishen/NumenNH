package com.liansishen.numen.api;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.agent.inbox.EventTypes;
import com.liansishen.numen.api.agent.scope.Handle;
import com.liansishen.numen.api.agent.scope.Scope;
import com.liansishen.numen.api.combat.RangedWeapon;
import com.liansishen.numen.api.combat.RangedWeapons;
import com.liansishen.numen.api.entity.CompanionEvents;
import com.liansishen.numen.api.entity.CompanionOption;
import com.liansishen.numen.api.entity.CompanionOptions;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.event.NumenEvents;
import com.liansishen.numen.api.gear.GearSlot;
import com.liansishen.numen.api.gear.GearSource;
import com.liansishen.numen.api.library.Shipped;
import com.liansishen.numen.api.plugin.ClientMods;
import com.liansishen.numen.api.plugin.PluginRoster;
import com.liansishen.numen.api.plugin.PluginRoster.Source;
import com.liansishen.numen.api.plugin.PluginRoster.Unloading;
import com.liansishen.numen.api.plugin.PluginSwitches;
import com.liansishen.numen.api.script.BuiltinModules;
import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.ApiRegistry;
import com.liansishen.numen.api.sdk.Codec;
import com.liansishen.numen.api.sdk.LuaCodecs;
import com.liansishen.numen.api.task.TaskFactory;
import com.liansishen.numen.api.task.TaskRecord;

public final class NumenPlugins {

    public static final String NUMEN = "numen";

    @FunctionalInterface
    public interface ClientInput {

        Delivery emit(UUID companion, String type, String text);
    }

    private static volatile ClientInput clientInput;
    private static volatile boolean clientReady;
    private static final Scope HOST = new Scope();
    private static volatile PluginRoster ROSTER = new PluginRoster(PluginSwitches::onDisk, PluginRoster::platformMeta);
    private static final List<GearSource> GEAR = new CopyOnWriteArrayList<>();
    private static final List<NumenApi.SubCommand> COMMANDS = new CopyOnWriteArrayList<>();
    private static final List<Runnable> PENDING = new CopyOnWriteArrayList<>();

    private NumenPlugins() {}

    public static void register(String namespace, NumenPlugin plugin) {
        register(namespace, Unloading.LIVE, plugin);
    }

    public static void register(String namespace, Unloading unloading, NumenPlugin plugin) {
        if (plugin == null) {
            return;
        }
        ApiRegistry.checkNamespace(namespace);
        ROSTER.run(namespace, plugin, unloading, scope -> new Impl(namespace, scope));
    }

    public static void registerForClientMod(String namespace, String targetMod, NumenPlugin plugin) {
        ApiRegistry.checkNamespace(namespace);
        ClientMods.declare(namespace, targetMod);
        register(namespace, plugin);
    }

    public static void registerHost(NumenPlugin plugin) {
        plugin.setup(new Impl(NUMEN, HOST));
    }

    public static boolean admit(Source source, String id, String targetMod) {
        return ROSTER.admit(source, id, targetMod);
    }

    public static void failed(String id, Throwable cause) {
        ROSTER.failed(id, cause);
    }

    public static PluginRoster roster() {
        return ROSTER;
    }

    public static void useRoster(PluginRoster roster) {
        ROSTER = roster;
    }

    public static void bindClient(ClientInput input) {
        clientInput = input;
        clientReady = true;
        for (Runnable r : PENDING) {
            runClientBlock(r);
        }
        PENDING.clear();
    }

    public static List<NumenApi.SubCommand> pluginCommands() {
        return List.copyOf(COMMANDS);
    }

    public static List<GearSlot> gearSlots(NumenPlayer body) {
        List<GearSlot> out = new ArrayList<>();
        for (GearSource source : GEAR) {
            out.addAll(source.slots(body));
        }
        return out;
    }

    public static Set<String> gearKinds(NumenPlayer body, ItemStack stack) {
        Set<String> out = new LinkedHashSet<>();
        for (GearSource source : GEAR) {
            out.addAll(source.kindsOf(body, stack));
        }
        return out;
    }

    private static void runClientBlock(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            Constants.LOG.error("[numen] a plugin's client initialization failed", e);
        }
    }

    private static final class Impl implements NumenApi {

        private final String namespace;
        private final Scope scope;

        Impl(String namespace, Scope scope) {
            this.namespace = namespace;
            this.scope = scope;
        }

        private Scope open() {
            if (this.scope.closed()) {
                throw new IllegalStateException(
                    "the door of plugin '" + this.namespace
                        + "' is stale: the plugin was withdrawn (switched off or reloaded)");
            }
            return this.scope;
        }

        @Override
        public <T> void on(CompanionEvent<T> event, Consumer<T> handler) {
            open().add(CompanionEvents.subscribe(event, handler));
        }

        @Override
        public void api(Class<?> functions) {
            open().add(ApiRegistry.register(this.namespace, functions));
        }

        @Override
        public void api(List<ApiFunction> functions) {
            open().add(ApiRegistry.register(this.namespace, functions));
        }

        @Override
        public void library(String name, String summary, Class<?> functions) {
            open().add(ApiRegistry.registerLibrary(this.namespace, name, summary, functions));
        }

        @Override
        public void library(String name, String summary, List<ApiFunction> functions) {
            open().add(ApiRegistry.registerLibrary(this.namespace, name, summary, functions));
        }

        @Override
        public void guide(String markdown) {
            open().add(ApiRegistry.registerGuide(this.namespace, markdown));
        }

        @Override
        public void module(String name, String code) {
            String fullName = name.equals(this.namespace) ? this.namespace : this.namespace + "." + name;
            open().add(BuiltinModules.register(fullName, code));
        }

        @Override
        public <R extends TaskRecord<?>> void taskRunner(Class<R> record, TaskFactory.Runner<R> runner) {
            open().add(TaskFactory.register(record, runner));
        }

        @Override
        public <T> void answer(Question<T> question, String name, T answerer) {
            open().add(question.register(name, answerer));
        }

        @Override
        public void rangedWeapon(RangedWeapon weapon) {
            open().add(RangedWeapons.register(weapon));
        }

        @Override
        public <T> void codec(Class<T> type, Codec<T> codec) {
            open().add(LuaCodecs.register(type, codec));
        }

        @Override
        public void bundleContent(Path root) {
            if (root == null) {
                return;
            }
            Scope active = open();
            Path modules = root.resolve(BuiltinModules.DIR);
            Optional<Handle> bundled = Shipped.bundle(this.namespace, root);
            bundled.ifPresent(active::add);
            if (bundled.isPresent() && Files.isDirectory(modules)) {
                active.add(BuiltinModules.bundle(modules));
            }
        }

        @Override
        public void command(SubCommand verb) {
            if (verb == null) {
                return;
            }
            COMMANDS.add(verb);
            open().add(Handle.once(() -> COMMANDS.remove(verb)));
        }

        @Override
        public void onClient(Runnable clientOnly) {
            if (clientOnly == null) {
                return;
            }
            Scope active = open();
            if (clientReady) {
                runClientBlock(clientOnly);
            } else {
                PENDING.add(clientOnly);
                active.add(Handle.once(() -> PENDING.remove(clientOnly)));
            }
        }

        @Override
        public void companionOption(CompanionOption option) {
            if (!option.id().startsWith(this.namespace + ".")) {
                throw new IllegalArgumentException(
                    "companion option id " + option.id() + " must start with the plugin's namespace '" + this.namespace
                        + ".'");
            }
            open().add(CompanionOptions.declare(option));
        }

        @Override
        public void registerGear(GearSource source) {
            if (source == null) {
                return;
            }
            GEAR.add(source);
            open().add(Handle.once(() -> GEAR.remove(source)));
        }

        @Override
        public Path configDir() {
            return NumenPaths.config();
        }

        @Override
        public void registerEventType(String type, boolean alwaysUrgent) {
            open().add(EventTypes.register(EventTypes.event(type, alwaysUrgent)));
        }

        @Override
        public void emit(NumenPlayer companion, String type, Map<String, String> attrs, String text, boolean urgent) {
            open();
            NumenEvents.emit(companion, type, attrs, text, urgent);
        }

        @Override
        public Delivery emit(UUID companion, String type, String text) {
            open();
            NumenEvents.requireClientInput(type);
            ClientInput input = clientInput;
            return input == null ? Delivery.REJECTED : input.emit(companion, type, text);
        }
    }
}
