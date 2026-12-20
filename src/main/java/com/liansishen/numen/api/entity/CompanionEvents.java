package com.liansishen.numen.api.entity;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import com.liansishen.numen.api.CompanionEvent;
import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.scope.Handle;

/**
 * 同伴生命周期事件总线。
 */
public final class CompanionEvents {

    private static final Map<CompanionEvent<?>, List<Consumer<?>>> BUCKETS = new ConcurrentHashMap<>();

    private CompanionEvents() {}

    public static <T> Handle subscribe(CompanionEvent<T> event, Consumer<T> handler) {
        if (event == null || handler == null) {
            return () -> {};
        }
        Consumer<T> entry = handler::accept;
        BUCKETS.computeIfAbsent(event, e -> new CopyOnWriteArrayList<>()).add(entry);
        return Handle.once(() -> BUCKETS.get(event).remove(entry));
    }

    @SuppressWarnings("unchecked")
    public static <T> void fire(CompanionEvent<T> event, T payload) {
        List<Consumer<?>> handlers = BUCKETS.get(event);
        if (handlers == null) {
            return;
        }
        for (Consumer<?> h : handlers) {
            try {
                ((Consumer<T>) h).accept(payload);
            } catch (RuntimeException e) {
                Constants.LOG.error("[numen] a plugin failed handling the {} event", event, e);
            }
        }
    }
}
