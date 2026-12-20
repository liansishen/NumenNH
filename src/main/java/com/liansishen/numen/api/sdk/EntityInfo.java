package com.liansishen.numen.api.sdk;

import java.util.Map;
import java.util.Optional;

import net.minecraft.entity.Entity;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.describe.Subject;

@Doc("An entity near you. A close look at one adds what is known about it as fields of the same table.")
public record EntityInfo(
    @Doc("Its id, kind@code like zombie@3f9a1c (player@ab12cd for a player).") String id,
    @Doc("Its type id, minecraft:zombie.") String type, @Doc("Where it is (decimals).") Vec3d pos,
    @Doc("Its name, when it has one.") Optional<String> name,
    @Doc("hostile, passive, player or item.") Optional<String> category,
    @Doc("Blocks from you.") Optional<Double> distance,
    @Doc("Whose it is, for a tamed one: you, your owner, or another player's name.") Optional<String> owner,
    @Flatten @Asked(Subject.ENTITY) Map<String, Object> asked) implements Seen {

    public static EntityInfo of(Entity entity) {
        String name = EntityLabel.name(entity);
        return new EntityInfo(
            EntityLabel.of(entity),
            McRegistries.entityId(entity),
            new Vec3d(entity.posX, entity.posY, entity.posZ),
            name.isEmpty() ? Optional.empty() : Optional.of(name),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Map.of());
    }

    public EntityInfo seen(Optional<String> category, Optional<Double> distance, Optional<String> owner) {
        return new EntityInfo(this.id, this.type, this.pos, this.name, category, distance, owner, this.asked);
    }

    public EntityInfo answered(Map<String, Object> asked) {
        return new EntityInfo(this.id, this.type, this.pos, this.name, this.category, this.distance, this.owner, asked);
    }
}
