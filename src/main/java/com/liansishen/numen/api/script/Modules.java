package com.liansishen.numen.api.script;

import java.util.Collections;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;

import com.liansishen.numen.api.plugin.ClientMods;
import com.liansishen.numen.script.ScriptCatalog;
import com.liansishen.numen.script.ScriptEngine;

public final class Modules implements ScriptCatalog.ModuleSource {

    public record Module(String name, String code, String summary) {}

    private final UUID companion;

    private Modules(UUID companion) {
        this.companion = companion;
    }

    public static Modules of(UUID companion) {
        return new Modules(companion);
    }

    public static Modules factory() {
        return new Modules(null);
    }

    public UUID companion() {
        return this.companion;
    }

    public static String problem(String name) {
        return ScriptEngine.IN_USE.moduleName(name);
    }

    public Module get(String name) {
        BuiltinModules.Builtin builtin = BuiltinModules.get(name);
        return builtin == null ? null : new Module(name, builtin.code(), builtin.summary());
    }

    @Override
    public String code(String name) {
        BuiltinModules.Builtin builtin = BuiltinModules.get(name);
        return builtin == null ? null : builtin.code();
    }

    @Override
    public List<String> names() {
        return BuiltinModules.all().keySet().stream()
            .filter(n -> problem(n) == null)
            .filter(
                n -> this.companion == null
                    || ClientMods.offered(this.companion, n.contains(".") ? n.substring(0, n.indexOf('.')) : n))
            .toList();
    }

    public SortedMap<String, Module> all() {
        SortedMap<String, Module> out = new TreeMap<>();
        for (String name : names()) {
            Module m = get(name);
            if (m != null) {
                out.put(name, m);
            }
        }
        return Collections.unmodifiableSortedMap(out);
    }
}
