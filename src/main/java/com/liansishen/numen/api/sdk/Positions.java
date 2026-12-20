package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.script.ScriptType;

public final class Positions {

    public static final String POS_SHAPE = "a Pos {x = ..., y = ..., z = ...} or anything with a pos (a Block, an Entity, an Item)";

    private Positions() {}

    static final Codec<BlockPos> CELL = new Codec<>() {

        @Override
        public ScriptType type() {
            return LuaCodecs.POS.type();
        }

        @Override
        public BlockPos decode(Object value) {
            return cell(value);
        }

        @Override
        public Object encode(BlockPos value) {
            return value(value);
        }
    };

    static final Codec<Vec3d> EXACT = new Codec<>() {

        @Override
        public ScriptType type() {
            return LuaCodecs.POS.type();
        }

        @Override
        public Vec3d decode(Object value) {
            Map<String, Object> t = LuaCodecs.table(value);
            if (t != null && t.get("pos") != null) {
                return decode(t.get("pos"));
            }
            Double x = t == null ? null : number(t, "x");
            Double y = t == null ? null : number(t, "y");
            Double z = t == null ? null : number(t, "z");
            if (x == null || y == null || z == null) {
                throw new BadValue("expected " + POS_SHAPE + "; got " + BadValue.given(value));
            }
            return new Vec3d(x, y, z);
        }

        @Override
        public Object encode(Vec3d value) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("x", truncate(value.x()));
            out.put("y", truncate(value.y()));
            out.put("z", truncate(value.z()));
            return out;
        }
    };

    public static BlockPos cell(Object value) {
        Map<String, Object> t = value instanceof Map<?, ?> ? LuaCodecs.table(value) : null;
        if (t != null) {
            if (t.get("pos") instanceof Map<?, ?> pos) {
                return cell(pos);
            }
            Double x = number(t, "x");
            Double y = number(t, "y");
            Double z = number(t, "z");
            if (x != null && y != null && z != null) {
                return BlockPos.of(x, y, z);
            }
            throw new BadValue(
                "expected " + POS_SHAPE + "; got " + BadValue.given(value)
                    + (x != null && z != null ? ", which has no y" : ""));
        }
        Object instead = coordinates(value);
        if (instead instanceof Map<?, ?> pos && pos.size() == 3) {
            throw new BadValue("a cell is a Pos with named fields; got " + BadValue.given(value), instead);
        }
        throw new BadValue("expected " + POS_SHAPE + "; got " + BadValue.given(value));
    }

    public static List<Object> items(Object value) {
        return value instanceof List<?> list ? new ArrayList<>(list) : new ArrayList<>(List.of(value));
    }

    public static Map<String, Object> value(BlockPos cell) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("x", (long) cell.x());
        out.put("y", (long) cell.y());
        out.put("z", (long) cell.z());
        return out;
    }

    public static String literal(BlockPos cell) {
        return LuaCodecs.literal(cell);
    }

    static Double number(Map<String, Object> t, String key) {
        return t.get(key) instanceof Number n ? n.doubleValue() : null;
    }

    static double truncate(double v) {
        return Math.floor(v * 100.0) / 100.0;
    }

    public static Map<String, Object> coordinates(Object value) {
        List<Long> numbers = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object e : list) {
                if (!(e instanceof Number n)) {
                    return null;
                }
                numbers.add((long) Math.floor(n.doubleValue()));
            }
        } else if (value instanceof String s) {
            String text = s.strip();
            if (!text.matches("-?\\d+(\\.\\d+)?([ ,]+-?\\d+(\\.\\d+)?)*")) {
                return null;
            }
            for (String part : text.split("[ ,]+")) {
                numbers.add((long) Math.floor(Double.parseDouble(part)));
            }
        }
        if (numbers.isEmpty() || numbers.size() > 3) {
            return null;
        }
        Map<String, Object> pos = new LinkedHashMap<>();
        switch (numbers.size()) {
            case 3 -> {
                pos.put("x", numbers.get(0));
                pos.put("y", numbers.get(1));
                pos.put("z", numbers.get(2));
            }
            case 2 -> {
                pos.put("x", numbers.get(0));
                pos.put("z", numbers.get(1));
            }
            default -> pos.put("y", numbers.get(0));
        }
        return pos;
    }
}
