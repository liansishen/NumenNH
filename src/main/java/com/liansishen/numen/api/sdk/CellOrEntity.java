package com.liansishen.numen.api.sdk;

import java.util.Map;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.script.ScriptType;

public record CellOrEntity(BlockPos cell, EntityRef entity) {

    public CellOrEntity {
        if ((cell == null) == (entity == null)) {
            throw new IllegalArgumentException("a cell or an entity, exactly one of them");
        }
        cell = cell == null ? null : cell.immutable();
    }

    static final Codec<CellOrEntity> CODEC = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.union(LuaCodecs.POS.type(), new ScriptType.Named("Entity"));
        }

        @Override
        public CellOrEntity decode(Object value) {
            boolean entity = value instanceof String s && Positions.coordinates(s) == null
                || value instanceof Map<?, ?> table && table.containsKey("id");
            return entity ? new CellOrEntity(null, EntityRef.CODEC.decode(value))
                : new CellOrEntity(Positions.cell(value), null);
        }

        @Override
        public Object encode(CellOrEntity value) {
            return value.cell != null ? Positions.value(value.cell) : EntityRef.CODEC.encode(value.entity);
        }
    };
}
