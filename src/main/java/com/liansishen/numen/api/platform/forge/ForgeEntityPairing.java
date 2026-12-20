package com.liansishen.numen.api.platform.forge;

import java.util.function.Consumer;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.Packet;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.platform.services.IEntityPairing;

/**
 * 1.7.10 实体视野同步包查询骨架（节点 1.2 接通 {@code EntityTrackerEntry} 完整同步包提取）。
 */
public final class ForgeEntityPairing implements IEntityPairing {

    @Override
    public void send(Entity entity, EntityPlayerMP to, Consumer<Packet> out) {
        if (entity == null || to == null || out == null || !(entity.worldObj instanceof WorldServer worldServer)) {
            return;
        }
        if (worldServer.getEntityTracker() == null) {
            return;
        }
        // 骨架实现：节点 1.2 通过 EntityTrackerAccessor 提取完整 spawn/metadata/equipment 包。
    }
}
