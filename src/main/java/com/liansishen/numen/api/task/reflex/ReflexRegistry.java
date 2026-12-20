package com.liansishen.numen.api.task.reflex;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.liansishen.numen.api.agent.prompt.NumenPrompts;

/**
 * The reflex roster.
 */
public final class ReflexRegistry {

    private static final Map<String, Reflex> REFLEXES = new LinkedHashMap<>();

    private ReflexRegistry() {}

    public static synchronized void register(Reflex reflex) {
        REFLEXES.putIfAbsent(reflex.id(), reflex);
    }

    public static synchronized List<String> descriptions() {
        List<String> lines = new ArrayList<>();
        for (Reflex r : REFLEXES.values()) {
            lines.add(r.describe());
        }
        return lines;
    }

    public static synchronized String overview() {
        return overview(descriptions());
    }

    public static String overview(List<String> lines) {
        if (lines.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(NumenPrompts.INSTINCTS_INTRO);
        lines.forEach(line -> sb.append("\n- ").append(line));
        return sb.append("\n\n").append(NumenPrompts.INSTINCTS_OUTRO).toString();
    }

    static synchronized void resetForTest() {
        REFLEXES.clear();
    }
}
