package com.liansishen.numen.plugins.minecraft.tools.shape;

import java.util.Random;
import java.util.function.Supplier;

/**
 * 造形(minecraft.shape)掷骰子用的随机数从哪来。
 */
public final class ShapeRandom {

    private static volatile Supplier<Random> source = Random::new;

    private ShapeRandom() {}

    /** 从此每次调用用 {@code next} 给的随机数:测试接缝。 */
    public static void use(Supplier<Random> next) {
        source = next;
    }

    /** 这一次调用的随机数。 */
    static Random next() {
        return source.get();
    }
}
