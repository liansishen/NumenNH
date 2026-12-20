package com.liansishen.numen.api.sdk;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import com.liansishen.numen.script.ScriptCatalog;
import com.liansishen.numen.script.ScriptEngine;
import com.liansishen.numen.script.ScriptType;

public final class Binder {

    static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]{0,47}");

    private Binder() {}

    public static List<ApiFunction> bind(String namespace, String library, Class<?> functions) {
        List<Method> methods = Arrays.stream(functions.getDeclaredMethods())
            .filter(m -> m.isAnnotationPresent(Fn.class))
            .sorted(Comparator.comparing(Binder::nameOf))
            .toList();
        if (methods.isEmpty()) {
            throw new IllegalArgumentException(
                functions.getName() + " has no @Fn method for "
                    + (library == null ? namespace : namespace + "." + library));
        }
        List<ApiFunction> out = new ArrayList<>();
        for (Method m : methods) {
            out.add(bind(namespace, library, m));
        }
        return out;
    }

    private static String nameOf(Method m) {
        String declared = m.getAnnotation(Fn.class).name();
        return declared.isEmpty() ? LuaCodecs.snake(m.getName()) : declared;
    }

    public static String badName(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            return "'" + name + "' is not a name a script can write (a lowercase letter, then [a-z0-9_])";
        }
        if (!ScriptEngine.IN_USE.isKey(name) || !ScriptEngine.IN_USE.functionName(name).equals(name)) {
            return "'" + name + "' is a name " + ScriptEngine.IN_USE.language() + " already uses";
        }
        return null;
    }

    private static ApiFunction bind(String namespace, String library, Method m) {
        String name = nameOf(m);
        String where = namespace + (library == null ? "" : "." + library) + "." + name + " ("
            + m.getDeclaringClass().getSimpleName() + "." + m.getName() + ")";
        if (!Modifier.isStatic(m.getModifiers()) || !Modifier.isPublic(m.getModifiers())
            || !Modifier.isPublic(m.getDeclaringClass().getModifiers())) {
            throw new IllegalArgumentException(where + ": an @Fn method is public static, in a public class");
        }
        Class<?>[] types = m.getParameterTypes();
        if (types.length == 0 || types.length > 2 || (types[0] != ServerCall.class && types[0] != ClientCall.class)) {
            throw new IllegalArgumentException(
                where + ": an @Fn method takes (ServerCall call) or (ClientCall call), then optionally one record of arguments");
        }
        ApiFunction.Side side = types[0] == ServerCall.class ? ApiFunction.Side.SERVER : ApiFunction.Side.CLIENT;
        RecordArgs record = null;
        List<ApiFunction.Param> params = List.of();
        if (types.length == 2) {
            if (!types[1].isRecord()) {
                throw new IllegalArgumentException(where + ": its arguments are a record, not " + types[1].getName());
            }
            @SuppressWarnings("unchecked")
            Class<? extends Record> type = (Class<? extends Record>) types[1];
            params = params(where, namespace, type);
            record = new RecordArgs(type, constructor(where, type), params);
        }
        Type returned = m.getGenericReturnType();
        ScriptCatalog.Kind kind = ScriptCatalog.Kind.VALUE;
        Type value = returned;
        if (returned instanceof ParameterizedType p && (p.getRawType() == Pending.class || p.getRawType() == Job.class)) {
            kind = p.getRawType() == Pending.class ? ScriptCatalog.Kind.PENDING : ScriptCatalog.Kind.JOB;
            value = p.getActualTypeArguments()[0];
        } else if (returned == Pending.class || returned == Job.class) {
            throw new IllegalArgumentException(where + ": say what it returns, Pending<R> or Job<R>");
        }
        Codec<Object> returns;
        try {
            returns = value instanceof ParameterizedType o && o.getRawType() == Optional.class
                ? new Maybe(codec(o.getActualTypeArguments()[0], namespace))
                : codec(value, namespace);
        } catch (IllegalArgumentException none) {
            throw new IllegalArgumentException(where + ": what it returns: " + none.getMessage());
        }
        m.setAccessible(true);
        try {
            return new ApiFunction(
                null,
                null,
                name,
                m.getAnnotation(Fn.class).value(),
                side,
                kind,
                params,
                returns,
                Arrays.stream(m.getAnnotationsByType(Example.class)).map(Example::value).toList(),
                Arrays.stream(m.getAnnotationsByType(Note.class)).map(Note::value).toList(),
                m.isAnnotationPresent(SeeAlso.class) ? List.of(m.getAnnotation(SeeAlso.class).value()) : List.of(),
                new MethodHandler(where, m, record));
        } catch (IllegalArgumentException contradictory) {
            throw new IllegalArgumentException(where + ": " + contradictory.getMessage(), contradictory);
        }
    }

    private record MethodHandler(String where, Method method, RecordArgs record) implements ApiFunction.Handler {

        @Override
        public void check(FnArgs args) {
            if (this.record != null) {
                this.record.make(args);
            }
        }

        @Override
        public Object invoke(Object call, FnArgs args) {
            try {
                return this.record == null ? this.method.invoke(null, call)
                    : this.method.invoke(null, call, this.record.make(args));
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof RuntimeException thrown) {
                    throw thrown;
                }
                throw new IllegalStateException(this.where + " threw", e.getCause());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(this.where + " cannot be called", e);
            }
        }
    }

    private record RecordArgs(Class<? extends Record> type, Constructor<? extends Record> constructor,
        List<ApiFunction.Param> params) {

        Record make(FnArgs args) {
            Object[] values = new Object[this.params.size()];
            for (int i = 0; i < values.length; i++) {
                ApiFunction.Param p = this.params.get(i);
                Object value = args.values().get(p.name());
                values[i] = p.role() == ApiFunction.Role.REQUIRED || p.role() == ApiFunction.Role.REST ? value
                    : Optional.ofNullable(value);
            }
            try {
                return this.constructor.newInstance(values);
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof IllegalArgumentException wrong) {
                    throw wrong;
                }
                throw new IllegalStateException(this.type.getName() + ": cannot make its arguments", e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(this.type.getName() + ": cannot make its arguments", e);
            }
        }
    }

    private static List<ApiFunction.Param> params(String where, String namespace, Class<? extends Record> record) {
        List<ApiFunction.Param> out = new ArrayList<>();
        for (RecordComponent c : record.getRecordComponents()) {
            String name = LuaCodecs.snake(c.getName());
            Type t = c.getGenericType();
            boolean optional = t instanceof ParameterizedType p && p.getRawType() == Optional.class;
            Type inner = optional ? ((ParameterizedType) t).getActualTypeArguments()[0] : t;
            ApiFunction.Role role;
            if (c.isAnnotationPresent(Rest.class)) {
                if (optional || !(inner instanceof ParameterizedType p && p.getRawType() == List.class)) {
                    throw new IllegalArgumentException(
                        where + ": the @Rest argument " + name + " is a List (not Optional)");
                }
                inner = ((ParameterizedType) inner).getActualTypeArguments()[0];
                role = ApiFunction.Role.REST;
            } else if (c.isAnnotationPresent(Positional.class)) {
                if (!optional) {
                    throw new IllegalArgumentException(
                        where + ": @Positional is for an Optional argument; " + name + " is not Optional");
                }
                role = ApiFunction.Role.OPTIONAL;
            } else {
                role = optional ? ApiFunction.Role.OPTION : ApiFunction.Role.REQUIRED;
            }
            Codec<Object> codec;
            try {
                codec = codec(inner, namespace);
            } catch (IllegalArgumentException none) {
                throw new IllegalArgumentException(where + ": argument " + name + ": " + none.getMessage());
            }
            Doc doc = c.getAnnotation(Doc.class);
            Omitted omitted = c.getAnnotation(Omitted.class);
            out.add(
                new ApiFunction.Param(
                    name,
                    role,
                    codec,
                    doc == null ? null : doc.value(),
                    omitted == null ? null : omitted.value()));
        }
        return out;
    }

    private record Maybe(Codec<Object> inner) implements Codec<Object> {

        @Override
        public ScriptType type() {
            return ScriptType.union(this.inner.type(), ScriptType.NOTHING);
        }

        @Override
        public Object decode(Object value) {
            return Optional.ofNullable(value == null ? null : this.inner.decode(value));
        }

        @Override
        public Object encode(Object value) {
            return ((Optional<?>) value).map(this.inner::encode).orElse(null);
        }

        @Override
        public List<ScriptType.Class> classes() {
            return this.inner.classes();
        }
    }

    @SuppressWarnings("unchecked")
    private static Codec<Object> codec(Type type, String namespace) {
        return (Codec<Object>) LuaCodecs.of(type, namespace);
    }

    private static Constructor<? extends Record> constructor(String where, Class<? extends Record> record) {
        Class<?>[] types = Arrays.stream(record.getRecordComponents()).map(RecordComponent::getType)
            .toArray(Class<?>[]::new);
        try {
            Constructor<? extends Record> c = record.getDeclaredConstructor(types);
            c.setAccessible(true);
            return c;
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException(where + ": its arguments record has no canonical constructor", e);
        }
    }
}
