package com.liansishen.numen.api.permission;

import java.util.List;
import java.util.function.Function;

import com.liansishen.numen.api.compat.BlockPos;

public final class Listing {

    public static final int COORDS_NAMED = 6;

    private Listing() {}

    public static String part(String name, int count, List<BlockPos> cells) {
        return part(name, count, cells, Listing::coords);
    }

    public static String part(String name, int count, List<BlockPos> cells, Function<BlockPos, String> naming) {
        StringBuilder sb = new StringBuilder().append(count).append(' ').append(name);
        if (cells.isEmpty()) {
            return sb.toString();
        }
        sb.append(" (");
        for (int i = 0; i < Math.min(COORDS_NAMED, cells.size()); i++) {
            if (i > 0) {
                sb.append("; ");
            }
            sb.append(naming.apply(cells.get(i)));
        }
        if (cells.size() > COORDS_NAMED) {
            sb.append("; +").append(cells.size() - COORDS_NAMED).append(" more");
        }
        return sb.append(')').toString();
    }

    public static String coords(BlockPos p) {
        return p.x() + "," + p.y() + "," + p.z();
    }
}
