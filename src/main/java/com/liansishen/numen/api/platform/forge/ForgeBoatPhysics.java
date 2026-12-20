package com.liansishen.numen.api.platform.forge;

import net.minecraft.entity.item.EntityBoat;

import com.liansishen.numen.api.platform.services.IBoatPhysics;

/**
 * 1.7.10 船桨物理骨架（节点 1.2 将接通完整假人划船控制）。
 */
public final class ForgeBoatPhysics implements IBoatPhysics {

    @Override
    public void paddle(EntityBoat boat) {
        if (boat == null || boat.riddenByEntity == null) {
            return;
        }
        boat.onUpdate();
    }
}
