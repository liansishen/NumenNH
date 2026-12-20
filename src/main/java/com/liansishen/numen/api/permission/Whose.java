package com.liansishen.numen.api.permission;

import java.util.List;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;

import com.liansishen.numen.api.compat.BlockPos;

enum Whose {

    SELF,
    OWNER,
    OTHER,
    NATURE;

    static Whose ofBlock(BlockPos pos, Facts facts) {
        return strictest(facts.owners().at(pos), facts.actor());
    }

    static Whose ofEntity(Entity entity, Facts facts) {
        List<UUID> owners = Owners.of(entity);
        if (owners.isEmpty()) {
            return entity instanceof EntityPlayerMP player ? ofPerson(player.getUniqueID(), facts.actor()) : NATURE;
        }
        return strictest(owners, facts.actor());
    }

    private static Whose strictest(List<UUID> owners, Actor actor) {
        Whose out = NATURE;
        for (UUID who : owners) {
            Whose said = ofPerson(who, actor);
            if (said == OTHER) {
                return OTHER;
            }
            if (said == OWNER || out == NATURE) {
                out = said;
            }
        }
        return out;
    }

    private static Whose ofPerson(UUID who, Actor actor) {
        if (who.equals(actor.id())) {
            return SELF;
        }
        if (actor.owner() == null) {
            return OTHER;
        }
        return who.equals(actor.owner()) || actor.siblings().contains(who) ? OWNER : OTHER;
    }
}
