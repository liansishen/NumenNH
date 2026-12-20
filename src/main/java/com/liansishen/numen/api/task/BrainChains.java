package com.liansishen.numen.api.task;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

/**
 * 链登记口:内容包把自己的竞价链工厂注册进来。
 */
public final class BrainChains {

    private record Entry(int order, Supplier<Task> factory) {}

    private static final List<Entry> ENTRIES = new ArrayList<>();

    private BrainChains() {}

    public static synchronized void register(int order, Supplier<Task> factory) {
        ENTRIES.add(new Entry(order, factory));
    }

    static synchronized List<Task> build() {
        List<Task> out = new ArrayList<>();
        ENTRIES.stream()
            .sorted(Comparator.comparingInt(Entry::order))
            .forEach(e -> out.add(e.factory().get()));
        return out;
    }

    public static synchronized int size() {
        return ENTRIES.size();
    }
}
