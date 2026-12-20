package com.liansishen.numen.api.platform.services;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.platform.services.BlockStorageReading.Exposed;

/**
 * 合并无指定面与六个面的相同存储视图。
 */
public final class Exposures<V> {

    public static final String ALL = "all";

    private final Map<V, List<String>> sidesOf = new LinkedHashMap<>();

    public Exposures<V> probe(Function<Direction, V> read) {
        add(ALL, read.apply(null));
        for (Direction d : Direction.values()) {
            add(d.getName(), read.apply(d));
        }
        return this;
    }

    private void add(String side, V reading) {
        if (reading == null) {
            return;
        }
        this.sidesOf.computeIfAbsent(reading, r -> new ArrayList<>()).add(side);
    }

    public List<Exposed<V>> found() {
        List<Exposed<V>> out = new ArrayList<>();
        this.sidesOf.forEach((reading, sides) -> out.add(new Exposed<>(sides, reading)));
        return out;
    }
}
