package com.liansishen.numen.api.sdk;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.liansishen.numen.api.describe.Subject;
import com.liansishen.numen.script.JsonValues;
import com.liansishen.numen.script.ScriptType;

final class RecordCodec<R extends Record> implements Codec<R> {

    private record Field(RecordComponent component, String name, Codec<Object> codec, boolean optional, boolean folded,
        boolean flatten, boolean flatTable, boolean countdown, String doc) {}

    private final Class<R> type;
    private final ScriptType.Class declared;
    private final Subject asked;
    private final List<Field> fields = new ArrayList<>();
    private final Constructor<R> constructor;

    RecordCodec(Class<R> type, String name) {
        this(type, name, true);
    }

    @SuppressWarnings("unchecked")
    RecordCodec(Class<R> type, String name, boolean declare) {
        this.type = type;
        String namespace = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : "numen";
        RecordComponent[] components = type.getRecordComponents();
        List<ScriptType.Field> declaredFields = new ArrayList<>();
        String parent = null;
        Subject foundAsked = null;
        for (int i = 0; i < components.length; i++) {
            RecordComponent c = components[i];
            boolean flatten = c.isAnnotationPresent(Flatten.class);
            Type t = c.getGenericType();
            boolean optional = t instanceof ParameterizedType p && p.getRawType() == Optional.class;
            Type inner = optional ? ((ParameterizedType) t).getActualTypeArguments()[0] : t;
            Codec<Object> codec = (Codec<Object>) LuaCodecs.of(inner, namespace);
            Doc doc = c.getAnnotation(Doc.class);
            boolean flatTable = flatten && !(codec instanceof RecordCodec<?>);
            if (flatTable) {
                if (optional || !LuaCodecs.TABLE.equals(codec.type())) {
                    throw new IllegalArgumentException(
                        type.getName() + "." + c.getName() + ": a @Flatten that is not a record must be a Map<String, Object>");
                }
                Asked source = c.getAnnotation(Asked.class);
                if (source != null) {
                    foundAsked = source.value();
                }
            } else if (flatten) {
                if (i != 0) {
                    throw new IllegalArgumentException(
                        type.getName() + "." + c.getName() + ": only the first component may be a @Flatten record");
                }
                parent = ((RecordCodec<?>) codec).declared.name();
            }
            boolean countdown = c.isAnnotationPresent(Countdown.class);
            if (countdown && inner != int.class && inner != Integer.class) {
                throw new IllegalArgumentException(
                    type.getName() + "." + c.getName() + ": a @Countdown is an int (or Optional<Integer>)");
            }
            Field f = new Field(
                c,
                LuaCodecs.snake(c.getName()),
                codec,
                optional,
                c.isAnnotationPresent(Folded.class),
                flatten,
                flatTable,
                countdown,
                doc == null ? null : doc.value());
            this.fields.add(f);
            if (!flatten) {
                declaredFields.add(
                    optional ? ScriptType.optional(f.name, codec.type(), f.doc)
                        : ScriptType.field(f.name, codec.type(), f.doc));
            }
        }
        this.asked = foundAsked;
        Doc classDoc = type.getAnnotation(Doc.class);
        Methods methods = type.getAnnotation(Methods.class);
        ScriptType.Class c = new ScriptType.Class(
            name,
            classDoc == null ? null : classDoc.value(),
            parent,
            declaredFields);
        this.declared = methods == null ? c : c.methodsIn(methods.value());
        if (declare) {
            LuaCodecs.declare(this.declared, type, this.asked);
        }
        try {
            Class<?>[] types = new Class<?>[components.length];
            for (int i = 0; i < components.length; i++) {
                types[i] = components[i].getType();
            }
            this.constructor = type.getDeclaredConstructor(types);
            this.constructor.setAccessible(true);
        } catch (NoSuchMethodException | RuntimeException e) {
            throw new IllegalArgumentException(
                type.getName() + ": its canonical constructor cannot be used: " + e.getMessage(),
                e);
        }
    }

    @Override
    public ScriptType type() {
        return this.declared.type();
    }

    List<ScriptType.Field> declaredFields() {
        return this.declared.fields();
    }

    @Override
    public List<ScriptType.Class> classes() {
        return List.of(this.declared);
    }

    @Override
    public R decode(Object value) {
        Map<String, Object> table = LuaCodecs.table(value);
        if (table == null) {
            throw new BadValue("expected a " + this.declared.name() + " table; got " + BadValue.given(value));
        }
        List<String> known = new ArrayList<>();
        Object[] args = new Object[this.fields.size()];
        int flatTable = -1;
        for (int i = 0; i < this.fields.size(); i++) {
            Field f = this.fields.get(i);
            if (f.flatTable) {
                flatTable = i;
                continue;
            }
            if (f.flatten) {
                RecordCodec<?> up = (RecordCodec<?>) f.codec;
                up.names(known);
                args[i] = f.optional && !table.keySet().containsAll(up.requiredNames()) ? Optional.empty()
                    : f.optional ? Optional.of(f.codec.decode(table)) : f.codec.decode(table);
                continue;
            }
            known.add(f.name);
            Object given = table.get(f.name);
            if (given == null) {
                if (!f.optional) {
                    throw new BadValue("field '" + f.name + "' is missing");
                }
                args[i] = Optional.empty();
                continue;
            }
            Object read;
            try {
                read = f.codec.decode(given);
            } catch (BadValue bad) {
                throw bad.in("field '" + f.name + "'");
            }
            args[i] = f.optional ? Optional.of(read) : read;
        }
        if (flatTable >= 0) {
            Map<String, Object> rest = new LinkedHashMap<>();
            table.forEach((key, v) -> {
                if (!known.contains(key)) {
                    rest.put(key, v);
                }
            });
            args[flatTable] = rest;
        } else {
            for (String key : table.keySet()) {
                if (!known.contains(key)) {
                    throw new BadValue(
                        "unknown field '" + key + "'; a " + this.declared.name() + " has: " + String.join(", ", known));
                }
            }
        }
        return construct(args);
    }

    private void names(List<String> into) {
        for (Field f : this.fields) {
            if (f.flatTable) {
                continue;
            }
            if (f.flatten) {
                ((RecordCodec<?>) f.codec).names(into);
            } else {
                into.add(f.name);
            }
        }
    }

    private List<String> requiredNames() {
        List<String> out = new ArrayList<>();
        for (Field f : this.fields) {
            if (f.flatTable) {
                continue;
            }
            if (f.flatten) {
                out.addAll(((RecordCodec<?>) f.codec).requiredNames());
            } else if (!f.optional) {
                out.add(f.name);
            }
        }
        return out;
    }

    @Override
    public Object encode(R value) {
        Map<String, Object> shown = new LinkedHashMap<>();
        Map<String, Object> folded = new LinkedHashMap<>();
        for (Field f : this.fields) {
            Object v = read(f.component, value);
            if (f.flatten) {
                if (f.optional) {
                    if (!(v instanceof Optional<?> o)) {
                        throw new IllegalStateException(
                            this.type.getName() + "." + f.component.getName()
                                + " is null; an Optional field is Optional.empty() when it has nothing");
                    }
                    if (o.isEmpty()) {
                        continue;
                    }
                    v = o.get();
                }
                if (f.codec.encode(v) instanceof Map<?, ?> up) {
                    up.forEach((k, x) -> shown.put(String.valueOf(k), x));
                }
                continue;
            }
            if (f.optional) {
                if (!(v instanceof Optional<?> o)) {
                    throw new IllegalStateException(
                        this.type.getName() + "." + f.component.getName()
                            + " is null; an Optional field is Optional.empty() when it has nothing");
                }
                if (o.isEmpty()) {
                    continue;
                }
                v = o.get();
            } else if (v == null) {
                throw new IllegalStateException(
                    this.type.getName() + "." + f.component.getName()
                        + " is null; make it Optional if it may have nothing");
            }
            Object written = f.countdown ? (Object) (long) Countdowns.seconds((Integer) v) : f.codec.encode(v);
            (f.folded ? folded : shown).put(f.name, written);
        }
        return folded.isEmpty() ? shown : new JsonValues.Folded(shown, folded);
    }

    private static Object read(RecordComponent component, Record value) {
        try {
            Method accessor = component.getAccessor();
            accessor.setAccessible(true);
            return accessor.invoke(value);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException("cannot read " + component, e);
        }
    }

    private R construct(Object[] args) {
        try {
            return this.constructor.newInstance(args);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof BadValue bad) {
                throw bad;
            }
            if (e.getCause() instanceof IllegalArgumentException wrong) {
                throw new BadValue(wrong.getMessage());
            }
            throw new IllegalStateException("cannot make a " + this.type.getName(), e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot make a " + this.type.getName(), e);
        }
    }
}
