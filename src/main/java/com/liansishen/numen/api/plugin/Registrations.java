package com.liansishen.numen.api.plugin;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.scope.Handle;

public final class Registrations {

    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private Registrations() {}

    public static Handle onChanged(Runnable listener) {
        LISTENERS.add(listener);
        return () -> LISTENERS.remove(listener);
    }

    public static void changed() {
        for (Runnable listener : LISTENERS) {
            try {
                listener.run();
            } catch (RuntimeException e) {
                Constants.LOG.error("[numen] one follow-up failed after the registrations changed; the rest go on", e);
            }
        }
    }
}
