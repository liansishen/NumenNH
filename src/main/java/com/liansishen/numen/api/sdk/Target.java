package com.liansishen.numen.api.sdk;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.block.Block;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.script.ScriptType;

public record Target(BlockPos cell, Block block) {

    public Target {
        cell = cell.immutable();
    }

    @Override
    public String toString() {
        return LuaCodecs.literal(this);
    }

    static final Codec<Target> CODEC = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.union(LuaCodecs.POS.type(), new ScriptType.Named("Block"));
        }

        @Override
        public Target decode(Object value) {
            BlockPos cell = Positions.cell(value);
            Map<String, Object> t = LuaCodecs.table(value);
            if (t == null || t.containsKey("id") || !(t.get("name") instanceof String name)) {
                return new Target(cell, null);
            }
            String key = Builtin.validateId(name);
            Block block = key == null ? null : McRegistries.findBlock(key);
            if (block == null) {
                throw new BadValue("expected a Block's name to be a block id; got " + BadValue.given(value));
            }
            return new Target(cell, block);
        }

        @Override
        public Object encode(Target value) {
            if (value.block == null) {
                return Positions.value(value.cell);
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("name", McRegistries.blockId(value.block));
            out.put("pos", Positions.value(value.cell));
            return out;
        }
    };
}
