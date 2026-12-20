package com.liansishen.numen.api.sdk;

import java.util.LinkedHashMap;
import java.util.Map;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.script.ScriptType;

public record Place(Integer x, Integer y, Integer z) {

    public Place {
        if ((x == null) != (z == null) || (x == null && y == null)) {
            throw new IllegalArgumentException("coordinates are x y z (a cell), x z (a column) or y (a height)");
        }
    }

    public static Place cell(BlockPos pos) {
        return new Place(pos.x(), pos.y(), pos.z());
    }

    public BlockPos cell() {
        return this.x != null && this.y != null ? new BlockPos(this.x, this.y, this.z) : null;
    }

    @Override
    public String toString() {
        return LuaCodecs.literal(this);
    }

    static final Codec<Place> CODEC = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.union(
                LuaCodecs.POS.type(),
                ScriptType.table(
                    ScriptType.field("x", ScriptType.NUMBER, null),
                    ScriptType.field("z", ScriptType.NUMBER, null)),
                ScriptType.table(ScriptType.field("y", ScriptType.NUMBER, null)));
        }

        @Override
        public Place decode(Object value) {
            Map<String, Object> t = value instanceof Map<?, ?> ? LuaCodecs.table(value) : null;
            if (t != null) {
                if (t.get("pos") instanceof Map<?, ?>) {
                    return Place.cell(Positions.cell(value));
                }
                Double x = Positions.number(t, "x");
                Double y = Positions.number(t, "y");
                Double z = Positions.number(t, "z");
                if (x != null && z != null) {
                    return y != null ? Place.cell(BlockPos.of(x, y, z))
                        : new Place((int) Math.floor(x), null, (int) Math.floor(z));
                }
                if (x == null && z == null && y != null) {
                    return new Place(null, (int) Math.floor(y), null);
                }
            }
            Map<String, Object> instead = t == null ? Positions.coordinates(value) : null;
            String shape = "expected a place: " + Positions.POS_SHAPE
                + ", a column {x = ..., z = ...} or a height {y = ...}; got " + BadValue.given(value);
            throw instead == null ? new BadValue(shape)
                : new BadValue(
                    "a place given by coordinates is a table with named fields; got " + BadValue.given(value),
                    instead);
        }

        @Override
        public Object encode(Place value) {
            Map<String, Object> out = new LinkedHashMap<>();
            if (value.x != null) {
                out.put("x", (long) value.x);
            }
            if (value.y != null) {
                out.put("y", (long) value.y);
            }
            if (value.z != null) {
                out.put("z", (long) value.z);
            }
            return out;
        }
    };
}
