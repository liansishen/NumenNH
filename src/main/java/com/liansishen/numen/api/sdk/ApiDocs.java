package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;

import com.liansishen.numen.api.NumenPlugins;
import com.liansishen.numen.api.plugin.ClientMods;
import com.liansishen.numen.api.script.Modules;
import com.liansishen.numen.script.FunctionDoc;
import com.liansishen.numen.script.ScriptEngine;
import com.liansishen.numen.script.ScriptType;
import com.liansishen.numen.shaded.gson.Gson;
import com.liansishen.numen.shaded.gson.GsonBuilder;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonObject;

public final class ApiDocs {

    private ApiDocs() {}

    private record LibraryLine(String name, String summary, List<String> functions) {}

    private static List<LibraryLine> libraries(String namespace, Map<String, Written> written, Modules modules) {
        Map<String, LibraryLine> out = new TreeMap<>();
        for (ApiRegistry.Library library : ApiRegistry.librariesIn(namespace)) {
            List<String> names = new ArrayList<>();
            library.functions().forEach(f -> names.add(f.name()));
            names.addAll(writtenIn(library.fullName(), written));
            out.put(library.fullName(), new LibraryLine(library.fullName(), library.summary(), names));
        }
        modules.all().forEach((name, module) -> {
            if (name.startsWith(namespace + ".") && !out.containsKey(name)) {
                out.put(
                    name,
                    new LibraryLine(name, module.summary() == null ? "" : module.summary(), writtenIn(name, written)));
            }
        });
        return List.copyOf(out.values());
    }

    static String namespaceTable(String namespace, Map<String, Written> written, Modules modules) {
        return ScriptEngine.IN_USE.tableText(namespace, "", namespaceLines(namespace, written, modules));
    }

    private static List<String> namespaceLines(String namespace, Map<String, Written> written, Modules modules) {
        ScriptEngine engine = ScriptEngine.IN_USE;
        List<String> lines = new ArrayList<>();
        ApiRegistry.functionsIn(namespace).forEach(fn -> lines.add(engine.functionLine(doc(fn))));
        written.forEach((name, fn) -> {
            if (fn.module().equals(namespace)) {
                lines.add(engine.definedLine(fn.defined()));
            }
        });
        for (LibraryLine library : libraries(namespace, written, modules)) {
            lines.add(
                engine.tableLine(
                    library.name().substring(namespace.length() + 1),
                    library.name(),
                    (library.summary() + " " + String.join(", ", library.functions())).strip()));
        }
        return lines;
    }

    static String namespace(String namespace, Map<String, Written> written, Modules modules) {
        String guide = ApiRegistry.guide(namespace);
        List<String> lines = namespaceLines(namespace, written, modules);
        if (guide != null && lines.isEmpty()) {
            return guide;
        }
        String table = ScriptEngine.IN_USE.tableText(namespace, "", lines);
        return guide == null ? table : guide + "\n\n" + table;
    }

    static String library(String name, Map<String, Written> written, Modules modules, boolean sharedClasses) {
        return library(name, written, modules, sharedClasses, null);
    }

    static String library(String name, Map<String, Written> written, Modules modules, boolean sharedClasses,
        Set<String> emittedClasses) {
        ScriptEngine engine = ScriptEngine.IN_USE;
        ApiRegistry.Library host = ApiRegistry.library(name);
        List<String> lines = new ArrayList<>();
        Set<String> named = new LinkedHashSet<>();
        if (host != null) {
            for (ApiFunction fn : host.functions()) {
                FunctionDoc doc = doc(fn);
                lines.add(engine.functionLine(doc));
                named.addAll(named(doc));
            }
        }
        written.forEach((fnName, fn) -> {
            if (fn.module().equals(name)) {
                lines.add(engine.definedLine(fn.defined()));
            }
        });
        Modules.Module module = modules.get(name);
        String summary = host != null ? host.summary()
            : module == null || module.summary() == null ? "" : module.summary();
        String ns = name.contains(".") ? name.substring(0, name.indexOf('.')) : name;
        return engine.tableText(name, summary, lines) + classes(named, modules, sharedClasses, ns, emittedClasses);
    }

    static String function(ApiFunction fn, Modules modules) {
        return function(fn, modules, null);
    }

    static String function(ApiFunction fn, Modules modules, Set<String> emittedClasses) {
        FunctionDoc doc = doc(fn);
        String full = fn.fullName();
        String ns = full.contains(".") ? full.substring(0, full.indexOf('.')) : null;
        return ScriptEngine.IN_USE.functionText(doc) + classes(named(doc), modules, true, ns, emittedClasses);
    }

    static String classDoc(String name, Modules modules) {
        return classDoc(name, modules, null);
    }

    static String classDoc(String name, Modules modules, Set<String> emittedClasses) {
        if (emittedClasses != null) {
            String key = LuaCodecs.SHARED.contains(name) ? name + "@*" : name;
            if (!emittedClasses.add(key)) {
                return "";
            }
        }
        ScriptType.Class c = LuaCodecs.classNamed(name);
        return c == null ? "" : classText(c, modules);
    }

    static String written(Written fn) {
        ScriptEngine engine = ScriptEngine.IN_USE;
        return engine.definedText(fn.defined()) + "\n"
            + engine.comment("Written in " + engine.language() + " in the module " + fn.module() + ".");
    }

    public static String usage(ApiFunction fn) {
        List<String> parts = new ArrayList<>();
        List<String> options = new ArrayList<>();
        for (ApiFunction.Param p : fn.params()) {
            switch (p.role()) {
                case REQUIRED -> parts.add(p.name());
                case OPTIONAL -> parts.add("[" + p.name() + "]");
                case REST -> parts.add(p.name() + "...");
                case OPTION -> options.add(p.name() + "=" + (p.codec().type() == ScriptType.BOOLEAN ? "true" : "..."));
            }
        }
        if (!options.isEmpty()) {
            parts.add("{" + String.join(", ", options) + "}");
        }
        StringBuilder sb = new StringBuilder(fn.fullName()).append('(').append(String.join(", ", parts)).append(')');
        for (String example : fn.examples()) {
            sb.append("\n  e.g. ").append(example);
        }
        return sb.toString();
    }

    static FunctionDoc doc(ApiFunction fn) {
        List<FunctionDoc.Param> out = new ArrayList<>();
        List<ScriptType.Field> options = new ArrayList<>();
        for (ApiFunction.Param p : fn.params()) {
            switch (p.role()) {
                case OPTION -> options.add(ScriptType.optional(p.name(), p.codec().type(), p.explained()));
                case REST -> out.add(new FunctionDoc.Param(p.name(), p.codec().type(), true, false, p.explained()));
                default -> out.add(
                    new FunctionDoc.Param(
                        p.name(),
                        p.codec().type(),
                        false,
                        p.role() == ApiFunction.Role.OPTIONAL,
                        p.explained()));
            }
        }
        if (!options.isEmpty()) {
            out.add(new FunctionDoc.Param("opts", new ScriptType.Table(options), false, true, null));
        }
        return new FunctionDoc(
            fn.fullName(),
            fn.summary(),
            out,
            fn.returns().type(),
            fn.examples(),
            fn.notes(),
            fn.seeAlso());
    }

    private static String classes(Set<String> named, Modules modules, boolean sharedClasses,
        String contextNamespace, Set<String> emittedClasses) {
        StringBuilder sb = new StringBuilder();
        Set<String> shared = sharedClasses ? Set.of() : sharedWithTheirs();
        for (String name : named) {
            if (contextNamespace != null && "Pos".equals(name)) {
                if (!shared.contains(name) && (emittedClasses == null || emittedClasses.add("Pos"))) {
                    sb.append("\n\n").append(ScriptEngine.IN_USE.comment("Pos = {x: number, y: number, z: number}"));
                }
                continue;
            }
            if (shared.contains(name)) {
                continue;
            }
            if (emittedClasses != null) {
                if (LuaCodecs.SHARED.contains(name)) {
                    String scopedKey = name + "@" + (contextNamespace == null ? "*" : contextNamespace);
                    if (emittedClasses.contains(name + "@*") || !emittedClasses.add(scopedKey)) {
                        continue;
                    }
                } else if (!emittedClasses.add(name)) {
                    continue;
                }
            }
            ScriptType.Class c = LuaCodecs.classNamed(name, contextNamespace);
            if (c != null) {
                sb.append("\n\n").append(classText(c, modules));
            }
        }
        return sb.toString();
    }

    private static Set<String> sharedWithTheirs() {
        Set<String> out = new LinkedHashSet<>();
        for (String shared : LuaCodecs.SHARED) {
            collect(new ScriptType.Named(shared), out);
        }
        return out;
    }

    static String classText(ScriptType.Class c, Modules modules) {
        ScriptEngine engine = ScriptEngine.IN_USE;
        Modules.Module home = c.home() == null ? null : modules.get(c.home());
        String simple = c.name().substring(c.name().lastIndexOf('.') + 1);
        return engine.classText(c, home == null ? List.of() : engine.methods(simple, home.code()));
    }

    static Set<String> named(FunctionDoc fn) {
        Set<String> out = new LinkedHashSet<>();
        fn.params().forEach(p -> collect(p.type(), out));
        collect(fn.returns(), out);
        return out;
    }

    private static void collect(ScriptType type, Set<String> out) {
        switch (type) {
            case ScriptType.Named n -> {
                if (out.add(n.name())) {
                    ScriptType.Class c = LuaCodecs.classNamed(n.name());
                    if (c != null) {
                        if (c.parent() != null) {
                            collect(new ScriptType.Named(c.parent()), out);
                        }
                        c.fields().forEach(f -> collect(f.type(), out));
                        if (c.items() != null) {
                            collect(c.items(), out);
                        }
                    }
                }
            }
            case ScriptType.ListOf l -> collect(l.item(), out);
            case ScriptType.MapOf m -> collect(m.value(), out);
            case ScriptType.Union u -> u.options().forEach(o -> collect(o, out));
            case ScriptType.Table t -> t.fields().forEach(f -> collect(f.type(), out));
            case ScriptType.Simple s -> {}
            case ScriptType.Choice c -> {}
        }
    }

    record Written(String module, ScriptEngine.Defined defined) {}

    static Map<String, Written> written(Modules modules) {
        Map<String, Written> out = new LinkedHashMap<>();
        modules.all().forEach((name, module) -> {
            for (ScriptEngine.Defined fn : ScriptEngine.IN_USE.functions(name, module.code())) {
                out.put(fn.name(), new Written(name, fn));
            }
        });
        return out;
    }

    private static List<String> writtenIn(String module, Map<String, Written> written) {
        List<String> names = new ArrayList<>();
        String prefix = module + ".";
        written.forEach((name, fn) -> {
            if (fn.module().equals(module)) {
                names.add(name.substring(prefix.length()));
            }
        });
        return names;
    }

    public static String stubs(Modules modules) {
        ScriptEngine engine = ScriptEngine.IN_USE;
        Map<String, Written> written = written(modules);
        StringBuilder sb = new StringBuilder(engine.comment("Numen API — generated from the registry; do not edit."));
        sb.append("\n").append(engine.comment("@meta"));
        for (String shared : sharedWithTheirs()) {
            sb.append("\n\n").append(classText(LuaCodecs.classNamed(shared), modules));
        }
        for (String namespace : namespaces(modules.companion())) {
            sb.append("\n\n").append(namespaceTable(namespace, written, modules));
            for (ApiFunction fn : ApiRegistry.functionsIn(namespace)) {
                sb.append("\n\n").append(engine.functionText(doc(fn)));
            }
            for (LibraryLine library : libraries(namespace, written, modules)) {
                sb.append("\n\n").append(library(library.name(), written, modules, false));
                ApiRegistry.Library host = ApiRegistry.library(library.name());
                for (ApiFunction fn : host == null ? List.<ApiFunction>of() : host.functions()) {
                    sb.append("\n\n").append(engine.functionText(doc(fn)));
                }
            }
        }
        return sb.toString();
    }

    public static String metadata() {
        JsonArray functions = new JsonArray();
        for (ApiFunction fn : ApiRegistry.functions()) {
            functions.add(functionJson(fn));
        }
        JsonObject out = new JsonObject();
        out.add("functions", functions);
        out.add("classes", classesJson());
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(out);
    }

    public static List<String> namespaces(UUID companion) {
        return Stream.concat(ApiRegistry.namespaces().stream(), ApiRegistry.guideNamespaces().stream())
            .filter(n -> ClientMods.offered(companion, n))
            .distinct()
            .sorted(
                Comparator.comparing((String n) -> !n.equals(NumenPlugins.NUMEN))
                    .thenComparing(Comparator.naturalOrder()))
            .toList();
    }

    private static JsonObject functionJson(ApiFunction fn) {
        ScriptEngine engine = ScriptEngine.IN_USE;
        JsonObject o = new JsonObject();
        o.addProperty("name", fn.fullName());
        o.addProperty("summary", fn.summary());
        o.addProperty("side", fn.side().name().toLowerCase(Locale.ROOT));
        o.addProperty("kind", fn.kind().name().toLowerCase(Locale.ROOT));
        JsonArray params = new JsonArray();
        for (ApiFunction.Param p : fn.params()) {
            JsonObject param = new JsonObject();
            param.addProperty("name", p.name());
            param.addProperty("role", p.role().name().toLowerCase(Locale.ROOT));
            param.addProperty("type", engine.typeText(p.codec().type()));
            if (p.doc() != null) {
                param.addProperty("doc", p.doc());
            }
            if (p.omitted() != null) {
                param.addProperty("omitted", p.omitted());
            }
            params.add(param);
        }
        o.add("params", params);
        o.addProperty("returns", engine.typeText(fn.returns().type()));
        o.add("examples", new Gson().toJsonTree(fn.examples()));
        o.add("notes", new Gson().toJsonTree(fn.notes()));
        o.add("see_also", new Gson().toJsonTree(fn.seeAlso()));
        return o;
    }

    private static JsonObject classesJson() {
        ScriptEngine engine = ScriptEngine.IN_USE;
        JsonObject classes = new JsonObject();
        LuaCodecs.classes().forEach((name, c) -> classes.addProperty(name, classText(c, Modules.factory())));
        return classes;
    }
}
