package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.liansishen.numen.script.ScriptEngine;

public final class Call {

    private Call() {}

    public static String of(String fn, Object... args) {
        List<Object> values = new ArrayList<>();
        for (Object a : args) {
            values.add(LuaCodecs.encode(a));
        }
        return ScriptEngine.IN_USE.call(fn, values, Map.of());
    }

    public static String of(ApiFunction fn, FnArgs args) {
        Map<String, Object> named = fn.encode(args);
        List<Object> objects = new ArrayList<>();
        Map<String, Object> options = new LinkedHashMap<>();
        for (ApiFunction.Param p : fn.params()) {
            if (!named.containsKey(p.name())) {
                continue;
            }
            Object v = named.get(p.name());
            switch (p.role()) {
                case REST -> objects.addAll((List<?>) v);
                case OPTION -> options.put(p.name(), v);
                default -> objects.add(v);
            }
        }
        return ScriptEngine.IN_USE.call(fn.fullName(), objects, options);
    }

    public static String help(String name) {
        return ScriptEngine.lookUp(name);
    }
}
