package com.liansishen.numen.api.sdk;

import com.liansishen.numen.script.ScriptEngine;

public final class BadValue extends RuntimeException {

    private final transient Object instead;

    public BadValue(String message) {
        this(message, null);
    }

    public BadValue(String message, Object instead) {
        super(message, null, false, false);
        this.instead = instead;
    }

    public Object instead() {
        return this.instead;
    }

    public BadValue in(String where) {
        return new BadValue(where + ": " + getMessage());
    }

    public static String given(Object value) {
        return ScriptEngine.IN_USE.value(value);
    }
}
