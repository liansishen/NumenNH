package com.liansishen.numen.api.describe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;

import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.sdk.Codec;
import com.liansishen.numen.api.sdk.Countdowns;
import com.liansishen.numen.api.sdk.LuaCodecs;
import com.liansishen.numen.script.ScriptType;

/**
 * “这是什么”的一个回答者：声明它负责的字段，再说怎么读。
 */
public final class Describer<T> {

    public record Field(String name, ScriptType type, String doc, String namespace) {

        public Field(String name, ScriptType type, String doc) {
            this(name, type, doc, null);
        }
    }

    @FunctionalInterface
    public interface Reader<T, R extends Record> {

        R read(NumenPlayer her, T target);
    }

    @FunctionalInterface
    public interface Values<T> {

        Map<String, Object> read(NumenPlayer her, T target);
    }

    private final List<Field> fields;
    private final boolean everyTurn;
    private final BiFunction<NumenPlayer, T, Map<String, Object>> reader;

    private Describer(List<Field> fields, boolean everyTurn, BiFunction<NumenPlayer, T, Map<String, Object>> reader) {
        this.fields = List.copyOf(fields);
        this.everyTurn = everyTurn;
        this.reader = reader;
    }

    public static <T, R extends Record> Describer<T> of(String namespace, Class<R> fields, Reader<T, R> reader) {
        Objects.requireNonNull(reader, "reader");
        LuaCodecs.RecordFields<R> declared = LuaCodecs.fieldsOf(fields, namespace);
        List<Field> list = new ArrayList<>();
        for (ScriptType.Field f : declared.declared()) {
            list.add(new Field(f.name(), f.type(), f.doc(), namespace));
        }
        return new Describer<>(list, false, (her, target) -> {
            R said = reader.read(her, target);
            return said == null ? Map.of() : declared.write(said);
        });
    }

    public static <T> Builder<T> builder() {
        return new Builder<>();
    }

    public Describer<T> everyTurn() {
        return new Describer<>(this.fields, true, this.reader);
    }

    public List<Field> fields() {
        return this.fields;
    }

    public Set<String> names() {
        Set<String> out = new LinkedHashSet<>();
        this.fields.forEach(f -> out.add(f.name()));
        return out;
    }

    public boolean isEveryTurn() {
        return this.everyTurn;
    }

    public Map<String, Object> describe(NumenPlayer her, T target) {
        Map<String, Object> said = this.reader.apply(her, target);
        if (said == null || said.isEmpty()) {
            return Map.of();
        }
        for (String name : said.keySet()) {
            if (this.fields.stream().noneMatch(f -> f.name().equals(name))) {
                throw new IllegalStateException(
                    "it says '" + name + "', which it did not declare; it declares " + names());
            }
        }
        return said;
    }

    public static final class Builder<T> {

        private final List<Field> fields = new ArrayList<>();
        private final Set<String> countdown = new LinkedHashSet<>();
        private boolean everyTurn;

        private Builder() {}

        public Builder<T> field(String name, Codec<?> type, String doc) {
            this.fields.add(new Field(name, type.type(), doc));
            return this;
        }

        public Builder<T> countdownField(String name, Codec<?> type, String doc) {
            this.fields.add(new Field(name, type.type(), doc));
            this.countdown.add(name);
            return this;
        }

        public Builder<T> everyTurn() {
            this.everyTurn = true;
            return this;
        }

        public Describer<T> read(Values<T> values) {
            Objects.requireNonNull(values, "values");
            return new Describer<>(this.fields, this.everyTurn, (her, target) -> {
                Map<String, Object> said = values.read(her, target);
                if (said == null || said.isEmpty()) {
                    return Map.of();
                }
                if (!this.countdown.isEmpty()) {
                    said = new LinkedHashMap<>(said);
                    said.replaceAll(
                        (name, value) -> this.countdown.contains(name) && value != null
                            ? Countdowns.seconds(((Number) value).intValue())
                            : value);
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> encoded = (Map<String, Object>) LuaCodecs.encode(said);
                return encoded;
            });
        }
    }
}
