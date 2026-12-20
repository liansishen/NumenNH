package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.liansishen.numen.api.agent.scope.Handle;
import com.liansishen.numen.script.ScriptCatalog;
import com.liansishen.numen.script.ScriptEngine;

public final class ApiRegistry {

    private ApiRegistry() {}

    public record Library(String namespace, String name, String summary, List<ApiFunction> functions) {

        public String fullName() {
            return this.namespace + "." + this.name;
        }

        public ApiFunction function(String fn) {
            return this.functions.stream().filter(f -> f.name().equals(fn)).findFirst().orElse(null);
        }
    }

    private static final Map<String, ApiFunction> FUNCTIONS = new TreeMap<>();
    private static final Map<String, Library> LIBRARIES = new TreeMap<>();
    private static final Map<String, String> GUIDES = new TreeMap<>();
    private static final List<String> ENGINE_GLOBALS = List.of("raise", "require");

    public static void checkNamespace(String namespace) {
        String bad = Binder.badName(namespace);
        if (bad == null && ENGINE_GLOBALS.contains(namespace)) {
            bad = "'" + namespace + "' is a global the engine already uses";
        }
        if (bad == null) {
            bad = ScriptEngine.IN_USE.moduleName(namespace);
        }
        if (bad != null) {
            throw new IllegalArgumentException("namespace " + bad);
        }
    }

    public static Handle register(String namespace, Class<?> functions) {
        return register(namespace, Binder.bind(namespace, null, functions));
    }

    public static Handle register(String namespace, List<ApiFunction> functions) {
        return add(namespace, null, "", functions);
    }

    public static Handle registerLibrary(String namespace, String name, String summary, Class<?> functions) {
        return registerLibrary(namespace, name, summary, Binder.bind(namespace, name, functions));
    }

    public static Handle registerLibrary(String namespace, String name, String summary, List<ApiFunction> functions) {
        return add(namespace, name, summary == null ? "" : summary, functions);
    }

    private static synchronized Handle add(String namespace, String library, String summary,
        List<ApiFunction> functions) {
        checkNamespace(namespace);
        String where = library == null ? namespace : namespace + "." + library;
        if (library != null) {
            String bad = Binder.badName(library);
            if (bad != null) {
                throw new IllegalArgumentException("library " + where + ": " + bad);
            }
            claim(where);
        }
        if (functions.isEmpty()) {
            throw new IllegalArgumentException(where + " has no function");
        }
        List<ApiFunction> owned = new ArrayList<>();
        for (ApiFunction fn : functions.stream().sorted(Comparator.comparing(ApiFunction::name)).toList()) {
            if (!owned.isEmpty() && owned.getLast().name().equals(fn.name())) {
                throw new IllegalArgumentException(where + " has the function " + fn.name() + " twice");
            }
            ApiFunction mine = fn.in(namespace, library);
            if (library == null) {
                claim(mine.fullName());
            }
            owned.add(mine);
        }
        if (library != null) {
            Library made = new Library(namespace, library, summary, List.copyOf(owned));
            LIBRARIES.put(where, made);
            return Handle.once(() -> {
                synchronized (ApiRegistry.class) {
                    if (LIBRARIES.get(where) == made) {
                        LIBRARIES.remove(where);
                    }
                }
            });
        }
        owned.forEach(fn -> FUNCTIONS.put(fn.fullName(), fn));
        return Handle.once(() -> {
            synchronized (ApiRegistry.class) {
                owned.forEach(fn -> FUNCTIONS.remove(fn.fullName(), fn));
            }
        });
    }

    private static void claim(String fullName) {
        if (FUNCTIONS.containsKey(fullName) || LIBRARIES.containsKey(fullName)) {
            throw new IllegalArgumentException(
                fullName + " already has an owner: a function or library name is used once in its namespace");
        }
    }

    public static synchronized Handle registerGuide(String namespace, String guide) {
        checkNamespace(namespace);
        if (guide == null || guide.isBlank()) {
            throw new IllegalArgumentException("the guide of " + namespace + " is empty");
        }
        if (GUIDES.containsKey(namespace)) {
            throw new IllegalArgumentException("the namespace " + namespace + " already has a guide");
        }
        String made = guide.strip();
        GUIDES.put(namespace, made);
        return Handle.once(() -> {
            synchronized (ApiRegistry.class) {
                if (GUIDES.get(namespace) == made) {
                    GUIDES.remove(namespace);
                }
            }
        });
    }

    public static synchronized String guide(String namespace) {
        return GUIDES.get(namespace);
    }

    public static synchronized List<String> guideNamespaces() {
        return List.copyOf(GUIDES.keySet());
    }

    public static synchronized List<ApiFunction> functions() {
        List<ApiFunction> out = new ArrayList<>(FUNCTIONS.values());
        LIBRARIES.values().forEach(library -> out.addAll(library.functions()));
        out.sort(Comparator.comparing(ApiFunction::fullName));
        return out;
    }

    public static synchronized List<ApiFunction> functionsIn(String namespace) {
        return FUNCTIONS.values().stream().filter(f -> f.namespace().equals(namespace)).toList();
    }

    public static synchronized List<Library> libraries() {
        return List.copyOf(LIBRARIES.values());
    }

    public static synchronized List<Library> librariesIn(String namespace) {
        return LIBRARIES.values().stream().filter(l -> l.namespace().equals(namespace)).toList();
    }

    public static synchronized Library library(String fullName) {
        return LIBRARIES.get(fullName);
    }

    public static synchronized ApiFunction function(String fullName) {
        ApiFunction fn = FUNCTIONS.get(fullName);
        if (fn != null) {
            return fn;
        }
        int dot = fullName.lastIndexOf('.');
        Library library = dot < 0 ? null : LIBRARIES.get(fullName.substring(0, dot));
        return library == null ? null : library.function(fullName.substring(dot + 1));
    }

    public static synchronized List<String> namespaces() {
        Set<String> out = new TreeSet<>();
        FUNCTIONS.values().forEach(f -> out.add(f.namespace()));
        LIBRARIES.values().forEach(l -> out.add(l.namespace()));
        return List.copyOf(out);
    }

    public static ScriptCatalog catalog(ScriptCatalog.ModuleSource modules) {
        Map<String, Map<String, ScriptCatalog.Function>> tables = new TreeMap<>();
        for (ApiFunction fn : functions()) {
            tables.computeIfAbsent(fn.table(), t -> new TreeMap<>()).put(fn.name(), fn.script());
        }
        return new ScriptCatalog(tables, modules, LuaCodecs.classes());
    }
}
