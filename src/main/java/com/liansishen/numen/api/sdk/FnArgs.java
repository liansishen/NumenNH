package com.liansishen.numen.api.sdk;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;

public final class FnArgs {

    private final Map<String, Object> values;

    FnArgs(Map<String, Object> values) {
        this.values = Collections.unmodifiableMap(values);
    }

    public Map<String, Object> values() {
        return this.values;
    }

    @SuppressWarnings("unchecked")
    public <T> T get(String name) {
        Object value = this.values.get(name);
        if (value == null) {
            throw new IllegalArgumentException(
                "the argument '" + name + "' is not given: it is not a required argument of this function "
                    + "(use option(\"" + name + "\") for one that may be left out)");
        }
        return (T) value;
    }

    @SuppressWarnings("unchecked")
    public <T> Optional<T> option(String name) {
        return Optional.ofNullable((T) this.values.get(name));
    }
}
