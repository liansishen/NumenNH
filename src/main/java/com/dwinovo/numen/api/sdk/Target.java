package com.dwinovo.numen.api.sdk;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.util.ResourceLocation;

import com.dwinovo.numen.api.compat.BlockPos;
import com.dwinovo.numen.api.compat.McRegistries;
import com.dwinovo.numen.script.ScriptType;

import cpw.mods.fml.common.registry.GameData;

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
            ResourceLocation id = Builtin.parseId(name);
            if (id == null || !GameData.getBlockRegistry().containsKey(id.toString())) {
                throw new BadValue("expected a Block's name to be a block id; got " + BadValue.given(value));
            }
            return new Target(cell, GameData.getBlockRegistry().getObject(id.toString()));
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
