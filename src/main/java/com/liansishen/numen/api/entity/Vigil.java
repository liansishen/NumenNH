package com.liansishen.numen.api.entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;

/**
 * 她留意的对象消失看护。节点 1.3 接入 {@code NumenEvents.gone} 与 {@code CompanionTickDispatcher.engagedBy}。
 */
public final class Vigil {

    @FunctionalInterface
    public interface GoneSink {

        void onGone(NumenPlayer her, Entity entity, EntityLivingBase killer);
    }

    static final int FOCUS_CAP = 16;

    private static volatile Function<NumenPlayer, Iterable<Entity>> engagedProvider = her -> Collections.emptyList();
    private static volatile GoneSink goneSink = (her, entity, killer) -> {};

    private final Map<UUID, Entity> focus = new LinkedHashMap<>(16, 0.75f, true) {

        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Entity> eldest) {
            return size() > FOCUS_CAP;
        }
    };

    public static void setEngagedProvider(Function<NumenPlayer, Iterable<Entity>> provider) {
        engagedProvider = provider != null ? provider : her -> Collections.emptyList();
    }

    public static void setGoneSink(GoneSink sink) {
        goneSink = sink != null ? sink : (her, entity, killer) -> {};
    }

    public void follow(Entity entity) {
        if (entity != null && !(entity instanceof EntityPlayer)) {
            this.focus.put(entity.getUniqueID(), entity);
        }
    }

    public void poll(NumenPlayer her, long now) {
        for (Entity engaged : engagedProvider.apply(her)) {
            follow(engaged);
        }
        List<Entity> gone = new ArrayList<>();
        for (Iterator<Entity> it = this.focus.values().iterator(); it.hasNext();) {
            Entity entity = it.next();
            if (entity.isDead) {
                gone.add(entity);
                it.remove();
            }
        }
        for (Entity entity : gone) {
            goneSink.onGone(her, entity, killerOf(entity));
        }
    }

    private static EntityLivingBase killerOf(Entity entity) {
        return entity instanceof EntityLivingBase living ? living.func_94060_bK() : null;
    }
}
