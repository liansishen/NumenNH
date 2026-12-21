package com.liansishen.numen.api.sdk;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.agent.scope.Handle;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.describe.Describer;
import com.liansishen.numen.api.describe.Descriptions;
import com.liansishen.numen.api.describe.Subject;
import com.liansishen.numen.script.JsonValues;
import com.liansishen.numen.script.ScriptEngine;
import com.liansishen.numen.script.ScriptType;

public final class LuaCodecs {

    private LuaCodecs() {}

    private static final Map<Class<?>, Codec<?>> BY_CLASS = new ConcurrentHashMap<>();
    private static final Map<String, ScriptType.Class> CLASSES = new TreeMap<>();
    private static final Map<String, Subject> ASKED = new TreeMap<>();
    private static final Map<String, Class<?>> NAMED = new TreeMap<>();

    static final ScriptType TABLE = new ScriptType.Simple("table");

    private static final Codec<Map<String, Object>> PLAIN_TABLE = new Codec<>() {

        @Override
        public ScriptType type() {
            return TABLE;
        }

        @Override
        public Map<String, Object> decode(Object given) {
            Map<String, Object> table = table(given);
            if (table == null) {
                throw new BadValue("expected a table; got " + BadValue.given(given));
            }
            return table;
        }

        @Override
        public Object encode(Map<String, Object> map) {
            return LuaCodecs.encode(map);
        }
    };

    public static final ScriptType.Class POS = new ScriptType.Class(
        "Pos",
        "A position. A cell's x, y, z are whole numbers; a body's or an entity's are decimals. "
            + "p + q and p - q add and subtract, p == q compares, p:offset(dx, dy, dz) moves it and p:dist(q) "
            + "measures the distance; numen.geometry.pos(x, y, z) makes one.",
        null,
        List.of(
            ScriptType.field("x", ScriptType.NUMBER, null),
            ScriptType.field("y", ScriptType.NUMBER, null),
            ScriptType.field("z", ScriptType.NUMBER, null)))
        .methodsIn("numen.geometry");

    public static final ScriptType.Class ERROR = new ScriptType.Class(
        "Error",
        "What a failed call raises. local ok, err = pcall(plugin.work.dig, b) catches it; tostring(err) reads it.",
        null,
        List.of(
            ScriptType.field(
                "kind",
                ScriptType.STRING,
                "bad_argument, no_function, not_found, out_of_reach, no_path, no_material, needs_consent, denied, interrupted, timeout or failed."),
            ScriptType.field("message", ScriptType.STRING, "What went wrong."),
            ScriptType.optional("hint", ScriptType.STRING, "A next line to run."),
            ScriptType.optional("fn", ScriptType.STRING, "The function that failed."),
            ScriptType.optional("data", TABLE, "What the call knew when it failed.")));

    public static final int MAX_CELLS = 16384;

    static {
        declare(POS, LuaCodecs.class, null);
        declare(ERROR, LuaCodecs.class, null);
        BY_CLASS.put(String.class, Builtin.STRING);
        BY_CLASS.put(Integer.class, Builtin.INTEGER);
        BY_CLASS.put(int.class, Builtin.INTEGER);
        BY_CLASS.put(Long.class, Builtin.LONG);
        BY_CLASS.put(long.class, Builtin.LONG);
        BY_CLASS.put(Double.class, Builtin.DOUBLE);
        BY_CLASS.put(double.class, Builtin.DOUBLE);
        BY_CLASS.put(Boolean.class, Builtin.BOOLEAN);
        BY_CLASS.put(boolean.class, Builtin.BOOLEAN);
        BY_CLASS.put(Void.class, Builtin.NOTHING);
        BY_CLASS.put(void.class, Builtin.NOTHING);
        BY_CLASS.put(ResourceLocation.class, Builtin.ID);
        BY_CLASS.put(Item.class, Builtin.ITEM);
        BY_CLASS.put(Block.class, Builtin.BLOCK);
        BY_CLASS.put(BlockPos.class, Positions.CELL);
        BY_CLASS.put(Vec3d.class, Positions.EXACT);
        BY_CLASS.put(EntityRef.class, EntityRef.CODEC);
        BY_CLASS.put(StackRef.class, StackRef.CODEC);
        BY_CLASS.put(Place.class, Place.CODEC);
        BY_CLASS.put(Target.class, Target.CODEC);
        BY_CLASS.put(CellOrEntity.class, CellOrEntity.CODEC);
        BY_CLASS.put(BlockAt.class, record(BlockAt.class, "Block"));
        BY_CLASS.put(EntityInfo.class, record(EntityInfo.class, "Entity"));
        BY_CLASS.put(ItemInfo.class, record(ItemInfo.class, "Item"));
        BY_CLASS.put(StackInfo.class, record(StackInfo.class, "Stack"));
    }

    public static final List<String> SHARED = List.of("Pos", "Block", "Entity", "Item", "Stack", "Error");

    public static synchronized <T> Handle register(Class<T> type, Codec<T> codec) {
        if (BY_CLASS.containsKey(type)) {
            throw new IllegalArgumentException(type.getName() + " already has a codec");
        }
        for (ScriptType.Class c : codec.classes()) {
            declare(c, type, null);
        }
        BY_CLASS.put(type, codec);
        return Handle.once(() -> {
            synchronized (LuaCodecs.class) {
                if (BY_CLASS.get(type) == codec) {
                    BY_CLASS.remove(type);
                    for (ScriptType.Class c : codec.classes()) {
                        NAMED.remove(c.name(), type);
                        CLASSES.remove(c.name(), c);
                    }
                }
            }
        });
    }

    static synchronized void declare(ScriptType.Class c, Class<?> owner, Subject asked) {
        Class<?> had = NAMED.putIfAbsent(c.name(), owner);
        if (had != null && had != owner) {
            throw new IllegalArgumentException(
                "the Lua class name " + c.name() + " is taken by " + had.getName() + "; " + owner.getName()
                    + " cannot have it too");
        }
        CLASSES.put(c.name(), c);
        if (asked != null) {
            ASKED.put(c.name(), asked);
        }
    }

    public static synchronized Map<String, ScriptType.Class> classes() {
        Map<String, ScriptType.Class> out = new TreeMap<>();
        CLASSES.forEach((name, c) -> out.put(name, shown(c, null)));
        return Map.copyOf(out);
    }

    public static synchronized ScriptType.Class classNamed(String name) {
        return classNamed(name, null);
    }

    public static synchronized ScriptType.Class classNamed(String name, String contextNamespace) {
        ScriptType.Class c = CLASSES.get(name);
        return c == null ? null : shown(c, contextNamespace);
    }

    private static ScriptType.Class shown(ScriptType.Class c, String contextNamespace) {
        Subject asked = ASKED.get(c.name());
        if (asked == null) {
            return c;
        }
        List<Describer.Field> allFields = Descriptions.declared(asked.question());
        List<Describer.Field> selected = contextNamespace == null
            ? allFields
            : Descriptions.declaredForNamespace(asked.question(), contextNamespace);
        List<ScriptType.Field> fields = new ArrayList<>(c.fields());
        for (Describer.Field field : selected) {
            fields.add(ScriptType.optional(field.name(), field.type(), field.doc()));
        }
        String doc = c.doc();
        if (contextNamespace != null && selected.size() < allFields.size()) {
            String note = "(Other mod fields omitted; call ApiSearch(\"select:" + c.name() + "\") for all.)";
            doc = (doc == null || doc.isBlank()) ? note : doc + " " + note;
        }
        return new ScriptType.Class(c.name(), doc, c.parent(), fields, c.items(), c.home());
    }

    public static <R extends Record> RecordFields<R> fieldsOf(Class<R> type, String namespace) {
        return new RecordFields<>(new RecordCodec<>(type, className(type, namespace), false));
    }

    public static final class RecordFields<R extends Record> {

        private final RecordCodec<R> codec;

        private RecordFields(RecordCodec<R> codec) {
            this.codec = codec;
        }

        public List<ScriptType.Field> declared() {
            return this.codec.declaredFields();
        }

        @SuppressWarnings("unchecked")
        public Map<String, Object> write(R value) {
            return (Map<String, Object>) this.codec.encode(value);
        }
    }

    public static Codec<Map<String, Object>> table() {
        return PLAIN_TABLE;
    }

    public static <T> Codec<List<T>> listOf(Codec<T> item) {
        return new ListCodec<>(item);
    }

    public static Codec<?> of(Type type, String namespace) {
        if (type instanceof Class<?> c) {
            Codec<?> known = BY_CLASS.get(c);
            if (known != null) {
                return known;
            }
            if (c.isEnum()) {
                return BY_CLASS.computeIfAbsent(c, LuaCodecs::enumCodec);
            }
            if ((c.isSealed() && c.isInterface()) || c.isRecord()) {
                synchronized (LuaCodecs.class) {
                    Codec<?> made = BY_CLASS.get(c);
                    if (made == null) {
                        made = c.isRecord() ? record(c.asSubclass(Record.class), className(c, namespace))
                            : new SealedCodec(c, namespace);
                        BY_CLASS.put(c, made);
                    }
                    return made;
                }
            }
        }
        if (type instanceof ParameterizedType p && p.getRawType() instanceof Class<?> raw) {
            Type[] args = p.getActualTypeArguments();
            if (raw == List.class) {
                return new ListCodec<>(of(args[0], namespace));
            }
            if (raw == Map.class && args[0] == String.class) {
                return args[1] == Object.class ? PLAIN_TABLE : new MapCodec<>(of(args[1], namespace));
            }
            if (raw == Optional.class) {
                throw new IllegalArgumentException(
                    "Optional is only for a record component, not " + type.getTypeName());
            }
        }
        throw new IllegalArgumentException(
            "no codec for " + type.getTypeName()
                + ": use a record, an enum, a List or Map<String, ...>, a built-in value, or register one with numen.codec");
    }

    private static String className(Class<?> c, String namespace) {
        return namespace.equals("numen") ? c.getSimpleName() : namespace + "." + c.getSimpleName();
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static Codec<?> enumCodec(Class<?> c) {
        return new EnumCodec(c);
    }

    private static <R extends Record> RecordCodec<R> record(Class<R> type, String name) {
        return new RecordCodec<>(type, name);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    public static Object encode(Object value) {
        return switch (value) {
            case null -> null;
            case String s -> s;
            case Boolean b -> b;
            case Double d -> d;
            case Float f -> (double) f;
            case Number n -> n.longValue();
            case Enum<?> e -> e.name().toLowerCase(Locale.ROOT);
            case JsonValues.Folded f -> f;
            case List<?> list -> {
                List<Object> out = new ArrayList<>(list.size());
                list.forEach(v -> out.add(encode(v)));
                yield out;
            }
            case Map<?, ?> map -> {
                Map<String, Object> out = map instanceof LinkedHashMap<?, ?> || map instanceof SortedMap<?, ?>
                    ? new LinkedHashMap<>()
                    : new TreeMap<>();
                map.forEach((k, v) -> out.put(String.valueOf(k), encode(v)));
                yield out;
            }
            default -> {
                Codec codec = null;
                for (Class<?> c = value.getClass(); codec == null && c != null; c = c.getSuperclass()) {
                    codec = BY_CLASS.get(c);
                }
                if (codec == null) {
                    throw new IllegalStateException(
                        value.getClass().getName()
                            + " has no codec yet: return it from an API function or register one with numen.codec");
                }
                yield codec.encode(value);
            }
        };
    }

    public static String literal(Object value) {
        return ScriptEngine.IN_USE.value(encode(value));
    }

    static String snake(String camel) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < camel.length(); i++) {
            char ch = camel.charAt(i);
            if (Character.isUpperCase(ch)) {
                sb.append('_').append(Character.toLowerCase(ch));
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    static Map<String, Object> table(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> out.put(String.valueOf(k), v));
            return out;
        }
        if (value instanceof List<?> list && list.isEmpty()) {
            return new LinkedHashMap<>();
        }
        return null;
    }

    private record ListCodec<T>(Codec<T> item) implements Codec<List<T>> {

        @Override
        public ScriptType type() {
            return ScriptType.listOf(this.item.type());
        }

        @Override
        public List<T> decode(Object value) {
            if (!(value instanceof List<?> list)) {
                throw new BadValue(
                    "expected a list " + ScriptEngine.IN_USE.typeText(type()) + "; got " + BadValue.given(value));
            }
            List<T> out = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                try {
                    out.add(this.item.decode(list.get(i)));
                } catch (BadValue bad) {
                    throw bad.in("item " + (i + 1));
                }
            }
            return List.copyOf(out);
        }

        @Override
        public Object encode(List<T> value) {
            List<Object> out = new ArrayList<>(value.size());
            value.forEach(v -> out.add(this.item.encode(v)));
            return out;
        }
    }

    private record MapCodec<T>(Codec<T> value) implements Codec<Map<String, T>> {

        @Override
        public ScriptType type() {
            return ScriptType.mapOf(this.value.type());
        }

        @Override
        public Map<String, T> decode(Object given) {
            Map<String, Object> table = table(given);
            if (table == null) {
                throw new BadValue("expected a table of names to values; got " + BadValue.given(given));
            }
            Map<String, T> out = new LinkedHashMap<>();
            table.forEach((k, v) -> {
                try {
                    out.put(k, this.value.decode(v));
                } catch (BadValue bad) {
                    throw bad.in("field '" + k + "'");
                }
            });
            return out;
        }

        @Override
        public Object encode(Map<String, T> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> out.put(k, this.value.encode(v)));
            return out;
        }
    }

    private static final class SealedCodec implements Codec<Object> {

        private final List<Codec<Object>> options = new ArrayList<>();
        private final Map<Class<?>, Codec<Object>> byClass = new LinkedHashMap<>();

        @SuppressWarnings("unchecked")
        SealedCodec(Class<?> sealed, String namespace) {
            for (Class<?> permitted : sealed.getPermittedSubclasses()) {
                Codec<Object> codec = (Codec<Object>) of(permitted, namespace);
                this.options.add(codec);
                this.byClass.put(permitted, codec);
            }
        }

        @Override
        public ScriptType type() {
            return new ScriptType.Union(this.options.stream().map(Codec::type).toList());
        }

        @Override
        public Object decode(Object value) {
            BadValue last = null;
            for (Codec<Object> codec : this.options) {
                try {
                    return codec.decode(value);
                } catch (BadValue bad) {
                    last = bad;
                }
            }
            throw last;
        }

        @Override
        public Object encode(Object value) {
            return this.byClass.get(value.getClass()).encode(value);
        }
    }

    private static final class EnumCodec<E extends Enum<E>> implements Codec<E> {

        private final Class<E> type;
        private final List<String> names = new ArrayList<>();

        EnumCodec(Class<E> type) {
            this.type = type;
            for (E e : type.getEnumConstants()) {
                this.names.add(e.name().toLowerCase(Locale.ROOT));
            }
        }

        @Override
        public ScriptType type() {
            return ScriptType.choice(this.names);
        }

        @Override
        public E decode(Object value) {
            int at = value instanceof String s ? this.names.indexOf(s) : -1;
            if (at < 0) {
                throw new BadValue(
                    "expected one of " + String.join(", ", this.names) + "; got " + BadValue.given(value));
            }
            return this.type.getEnumConstants()[at];
        }

        @Override
        public Object encode(E value) {
            return this.names.get(value.ordinal());
        }
    }
}
