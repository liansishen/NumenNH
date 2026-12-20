package com.liansishen.numen.plugins.minecraft.rule;

import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.IEntityOwnable;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.Questions;

/**
 * 1.7.10 实体归属回答者：驯服宠物（{@link IEntityOwnable}）与鱼漂抛出者（{@link EntityFishHook#field_146042_b}）。
 */
public final class VanillaOwners {

    private VanillaOwners() {}

    public static void install(NumenApi numen) {
        numen.answer(Questions.ENTITY_OWNER, "tame", VanillaOwners::tamer);
        numen.answer(Questions.ENTITY_OWNER, "line", VanillaOwners::angler);
    }

    static UUID angler(Entity entity) {
        return entity instanceof EntityFishHook hook && hook.field_146042_b != null
            ? hook.field_146042_b.getUniqueID()
            : null;
    }

    static UUID tamer(Entity entity) {
        if (!(entity instanceof IEntityOwnable tamed)) {
            return null;
        }
        String raw = tamed.func_152113_b();
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        UUID recorded;
        try {
            recorded = UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        if (entity.worldObj instanceof WorldServer world) {
            Entity owner = tamed.getOwner();
            if (owner != null && !(owner instanceof EntityPlayer)) {
                return null;
            }
            for (Object obj : world.loadedEntityList) {
                if (obj instanceof Entity candidate && recorded.equals(candidate.getUniqueID())) {
                    return candidate instanceof EntityPlayer ? recorded : null;
                }
            }
        }
        return recorded;
    }
}
