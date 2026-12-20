package com.liansishen.numen.api.entity;

import net.minecraft.entity.player.EntityPlayerMP;

/**
 * 1.7.10 服务端假人物理步进：按键盘输入显式驱动 {@code onUpdateEntity}、摔落、移动统计与区块追踪。
 */
public final class Physics {

    private Physics() {}

    public static void step(EntityPlayerMP entity, Controls controls) {
        controls.apply(entity);
        double beforeX = entity.posX;
        double beforeY = entity.posY;
        double beforeZ = entity.posZ;
        entity.onUpdateEntity();
        controls.afterTick(entity);
        double dx = entity.posX - beforeX;
        double dy = entity.posY - beforeY;
        double dz = entity.posZ - beforeZ;
        entity.handleFalling(dy, entity.onGround);
        entity.addMovementStat(dx, dy, dz);
        entity.mcServer.getConfigurationManager().updatePlayerPertinentChunks(entity);
    }
}
