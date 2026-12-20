package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.liansishen.numen.script.ScriptCatalog;
import com.liansishen.numen.script.ScriptType;

public final class ApiFunction {

    public enum Side {
        SERVER,
        CLIENT
    }

    public enum Role {
        REQUIRED,
        OPTIONAL,
        REST,
        OPTION
    }

    public record Param(String name, Role role, Codec<Object> codec, String doc, String omitted) {

        public ScriptType type() {
            return this.role == Role.REST ? ScriptType.union(this.codec.type(), ScriptType.listOf(this.codec.type()))
                : this.codec.type();
        }

        public String explained() {
            String said = this.doc == null ? "" : this.doc;
            if (this.omitted != null) {
                said = (said.isEmpty() ? "" : said + " ") + "Omit to " + this.omitted + ".";
            }
            return said.isEmpty() ? null : said;
        }
    }

    public static final class BadArgument extends RuntimeException {

        private final transient Param param;
        private final transient Object instead;

        BadArgument(Param param, String message, Object instead) {
            super(message, null, false, false);
            this.param = param;
            this.instead = instead;
        }

        public Param param() {
            return this.param;
        }

        public Object instead() {
            return this.instead;
        }
    }

    @FunctionalInterface
    public interface Handler {

        Object invoke(Object call, FnArgs args);

        default void check(FnArgs args) {}
    }

    private final String namespace;
    private final String library;
    private final String name;
    private final String summary;
    private final Side side;
    private final ScriptCatalog.Kind kind;
    private final List<Param> params;
    private final Codec<Object> returns;
    private final List<String> examples;
    private final List<String> notes;
    private final List<String> seeAlso;
    private final Handler handler;

    ApiFunction(String namespace, String library, String name, String summary, Side side, ScriptCatalog.Kind kind,
        List<Param> params, Codec<Object> returns, List<String> examples, List<String> notes, List<String> seeAlso,
        Handler handler) {
        String bad = Binder.badName(name);
        if (bad != null) {
            throw new IllegalArgumentException(name + ": " + bad);
        }
        boolean lastPositional = false;
        for (Param p : params) {
            bad = Binder.badName(p.name());
            if (bad != null) {
                throw new IllegalArgumentException(name + ": argument " + bad);
            }
            if (p.role() != Role.OPTION && lastPositional) {
                throw new IllegalArgumentException(
                    name + ": " + p.name()
                        + " comes after the argument that may be left out or takes the rest; that one is the last object");
            }
            lastPositional |= p.role() == Role.OPTIONAL || p.role() == Role.REST;
        }
        if (side == Side.CLIENT && kind != ScriptCatalog.Kind.VALUE) {
            throw new IllegalArgumentException(
                name + ": a function on the owner's client answers at once; Pending and Job are for the server");
        }
        this.namespace = namespace;
        this.library = library;
        this.name = name;
        this.summary = summary;
        this.side = side;
        this.kind = kind;
        this.params = List.copyOf(params);
        this.returns = returns;
        this.examples = List.copyOf(examples);
        this.notes = List.copyOf(notes);
        this.seeAlso = List.copyOf(seeAlso);
        this.handler = handler;
    }

    ApiFunction in(String namespace, String library) {
        return new ApiFunction(
            namespace,
            library,
            this.name,
            this.summary,
            this.side,
            this.kind,
            this.params,
            this.returns,
            this.examples,
            this.notes,
            this.seeAlso,
            this.handler);
    }

    public static FunctionBuilder builder(String name) {
        return new FunctionBuilder(name);
    }

    public String namespace() {
        return this.namespace;
    }

    public String library() {
        return this.library;
    }

    public String name() {
        return this.name;
    }

    public String table() {
        if (this.namespace == null) {
            throw new IllegalStateException(this.name + " is not registered yet");
        }
        return this.library == null ? this.namespace : this.namespace + "." + this.library;
    }

    public String fullName() {
        return table() + "." + this.name;
    }

    public String summary() {
        return this.summary;
    }

    public Side side() {
        return this.side;
    }

    public ScriptCatalog.Kind kind() {
        return this.kind;
    }

    public List<Param> params() {
        return this.params;
    }

    public Codec<Object> returns() {
        return this.returns;
    }

    public List<String> examples() {
        return this.examples;
    }

    public List<String> notes() {
        return this.notes;
    }

    public List<String> seeAlso() {
        return this.seeAlso;
    }

    public Set<String> options() {
        return this.params.stream().filter(p -> p.role() == Role.OPTION).map(Param::name)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public List<Param> positionals() {
        return this.params.stream().filter(p -> p.role() != Role.OPTION).toList();
    }

    public ScriptCatalog.Function script() {
        List<Param> positionals = positionals();
        boolean rest = !positionals.isEmpty() && positionals.getLast().role() == Role.REST;
        return new ScriptCatalog.Function(
            rest ? Integer.MAX_VALUE : positionals.size(),
            options(),
            this.kind,
            this.returns.type(),
            ScriptType.sample(this.returns.type(), LuaCodecs::classNamed));
    }

    public Map<String, Object> named(List<Object> objects, Map<String, Object> options) {
        List<Param> positionals = positionals();
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < positionals.size() && i < objects.size(); i++) {
            Param p = positionals.get(i);
            if (p.role() == Role.REST) {
                List<Object> rest = objects.subList(i, objects.size());
                out.put(
                    p.name(),
                    rest.size() == 1 && rest.getFirst() instanceof List<?> list && Positions.coordinates(list) == null
                        ? list
                        : new ArrayList<>(rest));
                break;
            }
            out.put(p.name(), objects.get(i));
        }
        boolean rest = !positionals.isEmpty() && positionals.getLast().role() == Role.REST;
        if (!rest && objects.size() > positionals.size()) {
            throw new BadArgument(
                null,
                "takes " + (positionals.isEmpty() ? "no objects" : positionals.size() + " object(s)") + ", got "
                    + objects.size() + "; a position is one table {x = ..., y = ..., z = ...}",
                null);
        }
        for (Map.Entry<String, Object> option : options.entrySet()) {
            Param p = this.params.stream().filter(q -> q.name().equals(option.getKey())).findFirst().orElse(null);
            if (p == null) {
                throw new BadArgument(
                    null,
                    "unknown option '" + option.getKey() + "'; the options are: "
                        + (options().isEmpty() ? "none" : String.join(", ", options())),
                    null);
            }
            if (p.role() != Role.OPTION) {
                throw new BadArgument(
                    p,
                    "'" + p.name() + "' is an object, not an option: give it in order before the options table",
                    null);
            }
            out.put(p.name(), option.getValue());
        }
        return out;
    }

    public FnArgs decode(Map<String, Object> named) {
        if (this.params.isEmpty() && !named.isEmpty()) {
            throw new BadArgument(null, "takes no arguments, got " + String.join(", ", named.keySet()), null);
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (Param p : this.params) {
            Object given = named.get(p.name());
            if (given == null) {
                if (p.role() == Role.REQUIRED || p.role() == Role.REST) {
                    throw new BadArgument(p, "argument '" + p.name() + "' is missing (or nil)", null);
                }
                continue;
            }
            try {
                if (p.role() == Role.REST) {
                    List<Object> items = Positions.items(given);
                    List<Object> out = new ArrayList<>(items.size());
                    for (int k = 0; k < items.size(); k++) {
                        try {
                            out.add(p.codec().decode(items.get(k)));
                        } catch (BadValue bad) {
                            throw items.size() == 1 ? bad : bad.in("item " + (k + 1));
                        }
                    }
                    values.put(p.name(), List.copyOf(out));
                } else {
                    values.put(p.name(), p.codec().decode(given));
                }
            } catch (BadValue bad) {
                throw new BadArgument(p, "argument '" + p.name() + "': " + bad.getMessage(), bad.instead());
            }
        }
        FnArgs args = new FnArgs(values);
        try {
            this.handler.check(args);
        } catch (IllegalArgumentException wrong) {
            throw new BadArgument(null, wrong.getMessage(), null);
        }
        return args;
    }

    public Map<String, Object> encode(FnArgs values) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Param p : this.params) {
            Object v = values.values().get(p.name());
            if (v == null) {
                continue;
            }
            if (p.role() == Role.REST) {
                List<Object> items = new ArrayList<>();
                ((List<?>) v).forEach(item -> items.add(p.codec().encode(item)));
                out.put(p.name(), items);
            } else {
                out.put(p.name(), p.codec().encode(v));
            }
        }
        return out;
    }

    Object invoke(Object call, FnArgs values) {
        return this.handler.invoke(call, values);
    }

    @Override
    public String toString() {
        return fullName();
    }
}
