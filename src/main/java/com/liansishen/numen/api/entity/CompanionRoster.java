package com.liansishen.numen.api.entity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 名册的纯决策层：排序与幂等名称查找。
 */
public final class CompanionRoster {

    private CompanionRoster() {}

    public record Row(UUID uuid, String name) {}

    public static List<Row> build(Collection<Row> rows) {
        List<Row> out = new ArrayList<>(rows);
        out.sort(Comparator.comparing(Row::name).thenComparing(r -> r.uuid().toString()));
        return out;
    }

    public static UUID findByName(Collection<Row> rows, String name) {
        if (name == null) {
            return null;
        }
        UUID best = null;
        for (Row r : rows) {
            if (!name.equalsIgnoreCase(r.name())) {
                continue;
            }
            if (best == null || r.uuid().toString().compareTo(best.toString()) < 0) {
                best = r.uuid();
            }
        }
        return best;
    }
}
