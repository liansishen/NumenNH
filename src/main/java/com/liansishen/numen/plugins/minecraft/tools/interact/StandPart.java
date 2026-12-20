package com.liansishen.numen.plugins.minecraft.tools.interact;

import com.liansishen.numen.api.compat.Vec3d;

/**
 * 1.7.10 无原版盔甲架，保留枚举签名以兼容工具定义；调用时由 {@link UseApi#useEntity} 返回明确不支持错误。
 */
public enum StandPart {
    HEAD(1.7, 2.0), CHEST(1.2, 1.5), LEGS(0.7, 1.0), FEET(0.3, 0.3), HAND(0.0, 0.0), OFFHAND(0.0, 0.0);

    private final double regular;
    private final double small;

    StandPart(double regular, double small) {
        this.regular = regular;
        this.small = small;
    }

    public Vec3d pointOn(boolean isSmall) {
        return new Vec3d(0.0, isSmall ? small : regular, 0.0);
    }
}
