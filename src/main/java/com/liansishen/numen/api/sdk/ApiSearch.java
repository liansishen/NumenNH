package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import com.liansishen.numen.api.script.Modules;
import com.liansishen.numen.script.ScriptEngine;

public final class ApiSearch {

    public static final int DEFAULT_RESULTS = 5;
    public static final int MAX_RESULTS = 25;
    private static final String SELECT = "select:";

    private ApiSearch() {}

    private record Entry(Kind kind, String name, String summary, String detail,
        Function<Set<String>, String> selectText,
        Function<Set<String>, String> compactSelectText) {

        Entry(Kind kind, String name, String summary, String detail, Supplier<String> text) {
            this(kind, name, summary, detail, emitted -> text.get(), emitted -> text.get());
        }

        Entry(Kind kind, String name, String summary, String detail,
            Function<Set<String>, String> text) {
            this(kind, name, summary, detail, text, text);
        }
    }

    private enum Kind {
        NAMESPACE,
        LIBRARY,
        FUNCTION,
        CLASS
    }

    public static String search(String query, int maxResults, UUID companion) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("query is empty: give names as select:a,b or keywords");
        }
        String q = query.strip();
        Modules modules = Modules.of(companion);
        List<Entry> entries = entries(modules, companion);
        if (q.regionMatches(true, 0, SELECT, 0, SELECT.length())) {
            return select(q.substring(SELECT.length()), entries, companion);
        }
        if (isExactSelection(q, entries)) {
            return select(q, entries, companion);
        }
        return keywords(q, maxResults <= 0 ? DEFAULT_RESULTS : Math.min(maxResults, MAX_RESULTS), entries, companion);
    }

    private static boolean isExactSelection(String query, List<Entry> entries) {
        ScriptEngine engine = ScriptEngine.IN_USE;
        java.util.Set<String> known = new java.util.HashSet<>();
        for (Entry e : entries) {
            known.add(e.name().toLowerCase(Locale.ROOT));
            known.add(engine.pathName(e.name()).toLowerCase(Locale.ROOT));
        }
        int parts = 0;
        for (String raw : query.split(",")) {
            String name = raw.strip();
            if (name.isEmpty()) {
                continue;
            }
            if (!known.contains(name.toLowerCase(Locale.ROOT))) {
                return false;
            }
            parts++;
        }
        return parts > 0;
    }

    private static String select(String names, List<Entry> entries, UUID companion) {
        ScriptEngine engine = ScriptEngine.IN_USE;
        Map<String, Entry> byName = new LinkedHashMap<>();
        for (Entry e : entries) {
            byName.putIfAbsent(e.name(), e);
            byName.putIfAbsent(engine.pathName(e.name()), e);
        }
        List<String> texts = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        Set<String> emittedClasses = new LinkedHashSet<>();
        for (String raw : names.split(",")) {
            String name = raw.strip();
            if (name.isEmpty()) {
                continue;
            }
            Entry found = byName.get(name);
            if (found == null) {
                found = byName.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(name))
                    .map(Map.Entry::getValue).findFirst().orElse(null);
            }
            if (found == null) {
                unknown.add(name);
            } else {
                String rendered = found.selectText().apply(emittedClasses);
                if (!rendered.isEmpty() && !texts.contains(rendered)) {
                    texts.add(rendered);
                }
            }
        }
        if (texts.isEmpty()) {
            return noMatch(SELECT + names, companion);
        }
        if (!unknown.isEmpty()) {
            texts.add("No namespace, library or function is named " + String.join(", ", unknown) + ".");
        }
        return String.join("\n\n", texts);
    }

    private static String keywords(String query, int max, List<Entry> entries, UUID companion) {
        List<String> required = new ArrayList<>();
        List<String> terms = new ArrayList<>();
        for (String word : query.toLowerCase(Locale.ROOT).split("\\s+")) {
            if (word.startsWith("+")) {
                if (word.length() > 1) {
                    required.add(word.substring(1));
                }
            } else {
                terms.add(word);
            }
        }
        record Scored(Entry entry, int score) {}
        List<Scored> hits = new ArrayList<>();
        for (Entry e : entries) {
            String name = e.name().toLowerCase(Locale.ROOT);
            if (!required.stream().allMatch(name::contains)) {
                continue;
            }
            int score = terms.isEmpty() ? 1 : terms.stream().mapToInt(t -> score(t, e)).sum();
            if (score > 0) {
                hits.add(new Scored(e, score));
            }
        }
        if (hits.isEmpty()) {
            return noMatch(query, companion);
        }
        hits.sort(
            Comparator.<Scored>comparingInt(h -> -h.score()).thenComparing(h -> h.entry().kind())
                .thenComparing(h -> h.entry().name()));
        List<String> texts = new ArrayList<>();
        Set<String> emittedClasses = new LinkedHashSet<>();
        for (Scored hit : hits.subList(0, Math.min(max, hits.size()))) {
            String rendered = hit.entry().compactSelectText().apply(emittedClasses);
            if (!rendered.isEmpty()) {
                texts.add(rendered);
            }
        }
        if (hits.size() > max) {
            texts.add(
                ScriptEngine.IN_USE.comment(
                    (hits.size() - max) + " more match: "
                        + String.join(", ", hits.subList(max, hits.size()).stream().map(h -> h.entry().name()).toList())
                        + ". Raise max_results or narrow the query to read them."));
        }
        return String.join("\n\n", texts);
    }

    private static int score(String term, Entry e) {
        String name = e.name().toLowerCase(Locale.ROOT);
        for (String part : name.split("[._]")) {
            if (part.equals(term)) {
                return 12;
            }
        }
        if (name.contains(term)) {
            return 8;
        }
        if (e.summary().toLowerCase(Locale.ROOT).contains(term)) {
            return 4;
        }
        return e.detail().toLowerCase(Locale.ROOT).contains(term) ? 1 : 0;
    }

    private static String noMatch(String query, UUID companion) {
        List<String> namespaces = ApiDocs.namespaces(companion);
        return "No match for \"" + query + "\". "
            + (namespaces.isEmpty() ? "There is no Lua API namespace right now."
                : "The Lua API namespaces right now: " + String.join(", ", namespaces) + ".");
    }

    private static List<Entry> entries(Modules modules, UUID companion) {
        Map<String, ApiDocs.Written> written = ApiDocs.written(modules);
        List<Entry> out = new ArrayList<>();
        for (String namespace : ApiDocs.namespaces(companion)) {
            String guide = ApiRegistry.guide(namespace);
            out.add(
                new Entry(
                    Kind.NAMESPACE,
                    namespace,
                    guide == null ? "" : firstLine(guide),
                    guide == null ? "" : guide,
                    emitted -> ApiDocs.namespace(namespace, written, modules),
                    emitted -> ApiDocs.namespaceTable(namespace, written, modules)));
            List<String> libraries = new ArrayList<>();
            ApiRegistry.librariesIn(namespace).forEach(l -> libraries.add(l.fullName()));
            modules.all().keySet().stream().filter(n -> n.startsWith(namespace + ".") && !libraries.contains(n))
                .forEach(libraries::add);
            for (String library : libraries) {
                ApiRegistry.Library host = ApiRegistry.library(library);
                Modules.Module module = modules.get(library);
                String summary = host != null ? host.summary()
                    : module == null || module.summary() == null ? "" : module.summary();
                out.add(
                    new Entry(
                        Kind.LIBRARY,
                        library,
                        summary,
                        "",
                        emitted -> ApiDocs.library(library, written, modules, true, emitted)));
            }
            for (ApiFunction fn : ApiRegistry.functionsIn(namespace)) {
                out.add(
                    new Entry(
                        Kind.FUNCTION,
                        fn.fullName(),
                        fn.summary(),
                        detail(fn),
                        emitted -> ApiDocs.function(fn, modules, emitted)));
            }
            for (ApiRegistry.Library library : ApiRegistry.librariesIn(namespace)) {
                for (ApiFunction fn : library.functions()) {
                    out.add(
                        new Entry(
                            Kind.FUNCTION,
                            fn.fullName(),
                            fn.summary(),
                            detail(fn),
                            emitted -> ApiDocs.function(fn, modules, emitted)));
                }
            }
        }
        written.forEach(
            (name, fn) -> out.add(
                new Entry(
                    Kind.FUNCTION,
                    name,
                    ScriptEngine.IN_USE.summaryOf(fn.defined()),
                    String.join(" ", fn.defined().doc()),
                    () -> ApiDocs.written(fn))));
        LuaCodecs.classes().forEach(
            (name, cls) -> out.add(
                new Entry(
                    Kind.CLASS,
                    name,
                    cls.doc() == null ? "" : cls.doc(),
                    cls.fields().stream().map(f -> f.name() + " " + (f.doc() == null ? "" : f.doc()))
                        .reduce("", (a, b) -> a + " " + b),
                    emitted -> ApiDocs.classDoc(name, modules, emitted))));
        return out;
    }

    private static String detail(ApiFunction fn) {
        List<String> parts = new ArrayList<>();
        fn.params().forEach(p -> {
            parts.add(p.name());
            if (p.doc() != null) {
                parts.add(p.doc());
            }
        });
        parts.addAll(fn.notes());
        return String.join(" ", parts);
    }

    private static String firstLine(String text) {
        String line = text.strip().lines().filter(l -> !l.isBlank() && !l.startsWith("#")).findFirst().orElse("");
        return line.strip();
    }
}
