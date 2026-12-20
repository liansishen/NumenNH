package com.liansishen.numen.api.entity;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityBoat;

import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.platform.Services;

/**
 * 1.7.10 同伴载具驾驶辅助。
 */
public final class InputDriver {

    private InputDriver() {}

    public static void steerVehicle(NumenPlayer p, Vec3d target) {
        Entity vehicle = p.ridingEntity;
        p.look().faceToward(target.x(), target.z());
        p.controls().press(Controls.Key.FORWARD);
        if (vehicle instanceof EntityBoat boat) {
            Services.boats().paddle(boat);
        }
    }

    public static void haltVehicle(NumenPlayer p) {
        p.controls().stop();
    }
}
