package com.liansishen.numen.api.sdk;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import net.minecraft.entity.Entity;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.script.ScriptType;

public record EntityRef(String label) {

    public EntityRef {
        if (!EntityLabel.valid(label)) {
            throw new IllegalArgumentException("not an entity label: " + label);
        }
    }

    public static EntityRef of(Entity entity) {
        return new EntityRef(EntityLabel.of(entity));
    }

    public Entity in(WorldServer level) {
        return switch (EntityLabel.find(level, this.label)) {
            case EntityLabel.Match.Found<Entity> found -> found.entity();
            case EntityLabel.Match.None<Entity> none -> null;
            case EntityLabel.Match.Ambiguous<Entity> clash -> throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                clashed(this.label, clash.candidates()),
                null);
        };
    }

    public static String clashed(String label, List<Entity> candidates) {
        return label + " names " + candidates.size() + " entities at once (same short code): "
            + candidates.stream()
                .map(e -> EntityLabel.of(e) + " at " + Positions.literal(BlockPos.of(e.posX, e.posY, e.posZ)))
                .collect(Collectors.joining("; "))
            + " — act on them by where they stand, or wait for one to move away";
    }

    @Override
    public String toString() {
        return this.label;
    }

    static final Codec<EntityRef> CODEC = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.union(ScriptType.STRING, new ScriptType.Named("Entity"));
        }

        @Override
        public EntityRef decode(Object value) {
            Object id = value instanceof Map<?, ?> table ? table.get("id") : value;
            if (id instanceof String s && EntityLabel.valid(s)) {
                return new EntityRef(s);
            }
            throw new BadValue(
                "expected an entity: its id as the entity listing gives it (\"zombie@3f9a1c\", a player is "
                    + "\"player@ab12cd\": kind@ and 6 hex digits), or the Entity itself; got " + BadValue.given(value));
        }

        @Override
        public Object encode(EntityRef value) {
            return value.label;
        }
    };
}
