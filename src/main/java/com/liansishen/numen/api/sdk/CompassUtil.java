package com.liansishen.numen.api.sdk;

import net.minecraft.entity.Entity;

public final class CompassUtil {

    private CompassUtil() {}

    public static String compass(Entity from, Entity to) {
        return compass((int) Math.round(to.posX - from.posX), (int) Math.round(to.posZ - from.posZ));
    }

    public static String compass(int dx, int dz) {
        if (dx == 0 && dz == 0) {
            return "here";
        }
        String ns = dz < 0 ? "north" : (dz > 0 ? "south" : "");
        String ew = dx < 0 ? "west" : (dx > 0 ? "east" : "");
        if (ns.isEmpty()) {
            return ew;
        }
        if (ew.isEmpty()) {
            return ns;
        }
        if (Math.abs(dz) >= 2 * Math.abs(dx)) {
            return ns;
        }
        if (Math.abs(dx) >= 2 * Math.abs(dz)) {
            return ew;
        }
        return ns + "-" + ew;
    }
}
