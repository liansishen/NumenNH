package com.liansishen.numen.api.sdk;

import java.util.List;

import com.liansishen.numen.script.ScriptType;

public interface Codec<T> {

    ScriptType type();

    T decode(Object value);

    Object encode(T value);

    default List<ScriptType.Class> classes() {
        return List.of();
    }
}
