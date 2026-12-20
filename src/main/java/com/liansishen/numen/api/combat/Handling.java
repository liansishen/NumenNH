package com.liansishen.numen.api.combat;

/**
 * 远程武器站位环参数。
 */
public record Handling(double innerRing, double outerRing, double maxRange) {

    public Handling {
        if (innerRing < 0 || outerRing < innerRing || maxRange < outerRing) {
            throw new IllegalArgumentException(
                "a ranged weapon's handling needs 0 <= innerRing <= outerRing <= maxRange, got " + innerRing + ", "
                    + outerRing + ", " + maxRange);
        }
    }
}
