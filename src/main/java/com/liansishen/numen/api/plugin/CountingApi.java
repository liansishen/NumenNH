package com.liansishen.numen.api.plugin;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.liansishen.numen.api.CompanionEvent;
import com.liansishen.numen.api.Delivery;
import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.Question;
import com.liansishen.numen.api.agent.skill.SkillRegistry;
import com.liansishen.numen.api.combat.RangedWeapon;
import com.liansishen.numen.api.entity.CompanionOption;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.gear.GearSource;
import com.liansishen.numen.api.library.LibraryKind;
import com.liansishen.numen.api.script.BuiltinModules;
import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.Codec;
import com.liansishen.numen.api.task.TaskFactory;
import com.liansishen.numen.api.task.TaskRecord;

final class CountingApi implements NumenApi {

    private final NumenApi door;
    private final BiConsumer<PluginRoster.Kind, Integer> ledger;

    CountingApi(NumenApi door, BiConsumer<PluginRoster.Kind, Integer> ledger) {
        this.door = door;
        this.ledger = ledger;
    }

    private void one(PluginRoster.Kind kind) {
        this.ledger.accept(kind, 1);
    }

    @Override
    public <T> void on(CompanionEvent<T> event, Consumer<T> handler) {
        this.door.on(event, handler);
        one(PluginRoster.Kind.EVENT_LISTENER);
    }

    @Override
    public void api(Class<?> functions) {
        this.door.api(functions);
        one(PluginRoster.Kind.API);
    }

    @Override
    public void api(List<ApiFunction> functions) {
        this.door.api(functions);
        one(PluginRoster.Kind.API);
    }

    @Override
    public void library(String name, String summary, Class<?> functions) {
        this.door.library(name, summary, functions);
        one(PluginRoster.Kind.API);
    }

    @Override
    public void library(String name, String summary, List<ApiFunction> functions) {
        this.door.library(name, summary, functions);
        one(PluginRoster.Kind.API);
    }

    @Override
    public void guide(String markdown) {
        this.door.guide(markdown);
    }

    @Override
    public void module(String name, String code) {
        this.door.module(name, code);
        one(PluginRoster.Kind.MODULE);
    }

    @Override
    public <R extends TaskRecord<?>> void taskRunner(Class<R> record, TaskFactory.Runner<R> runner) {
        this.door.taskRunner(record, runner);
    }

    @Override
    public <T> void answer(Question<T> question, String name, T answerer) {
        this.door.answer(question, name, answerer);
        one(PluginRoster.Kind.ANSWER);
    }

    @Override
    public void rangedWeapon(RangedWeapon weapon) {
        this.door.rangedWeapon(weapon);
        one(PluginRoster.Kind.RANGED_WEAPON);
    }

    @Override
    public <T> void codec(Class<T> type, Codec<T> codec) {
        this.door.codec(type, codec);
    }

    @Override
    public void bundleContent(Path root) {
        this.door.bundleContent(root);
        if (root != null) {
            this.ledger.accept(PluginRoster.Kind.SKILL, entries(root, SkillRegistry.KIND));
            this.ledger.accept(PluginRoster.Kind.MODULE, entries(root, BuiltinModules.KIND));
        }
    }

    @Override
    public void command(SubCommand verb) {
        this.door.command(verb);
        if (verb != null) {
            one(PluginRoster.Kind.COMMAND);
        }
    }

    @Override
    public void onClient(Runnable clientOnly) {
        this.door.onClient(clientOnly);
    }

    @Override
    public Path configDir() {
        return this.door.configDir();
    }

    @Override
    public void companionOption(CompanionOption option) {
        this.door.companionOption(option);
        one(PluginRoster.Kind.COMPANION_OPTION);
    }

    @Override
    public void registerGear(GearSource source) {
        this.door.registerGear(source);
        if (source != null) {
            one(PluginRoster.Kind.GEAR_SOURCE);
        }
    }

    @Override
    public void registerEventType(String type, boolean alwaysUrgent) {
        this.door.registerEventType(type, alwaysUrgent);
        one(PluginRoster.Kind.EVENT_TYPE);
    }

    @Override
    public void emit(NumenPlayer companion, String type, Map<String, String> attrs, String text, boolean urgent) {
        this.door.emit(companion, type, attrs, text, urgent);
    }

    @Override
    public Delivery emit(UUID companion, String type, String text) {
        return this.door.emit(companion, type, text);
    }

    private static int entries(Path root, LibraryKind kind) {
        Path dir = root.resolve(kind.dir());
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        int n = 0;
        try (Stream<Path> spaces = Files.list(dir)) {
            for (Path space : spaces.filter(Files::isDirectory).toList()) {
                try (Stream<Path> items = Files.list(space)) {
                    n += (int) items.filter(
                        item -> kind.isDirectory() ? Files.isRegularFile(item.resolve(kind.marker()))
                            : item.getFileName().toString().endsWith(kind.suffix()))
                        .count();
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return n;
    }
}
