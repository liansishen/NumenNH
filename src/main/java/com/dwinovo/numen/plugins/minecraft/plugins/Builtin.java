package com.dwinovo.numen.plugins.minecraft.plugins;

import com.hepdd.numen.NumenMod;
import com.dwinovo.numen.api.platform.Services;

/**
 * 本加载器内嵌的可选模组联动清单。
 *
 * <p>联动的类型只允许出现在私有静态嵌套类里，避免目标模组不在时提前类加载导致 {@code ClassNotFoundException}。
 */
public final class Builtin {

    private Builtin() {}

    public static void registerAll() {
        Gate gate = new Gate(
            Services.platform()::isModLoaded,
            inJar -> Services.platform().modResource(NumenMod.MODID, inJar));
        gate.openClientMod("NotEnoughItems", "nei", () -> NeiOnForge::install);
        gate.open("gregtech", "gregtech", () -> GregTechOnForge::install);
        gate.open("TConstruct", "tconstruct", () -> TConstructOnForge::install);
    }

    private static final class NeiOnForge {

        static void install() {
            com.dwinovo.numen.plugins.nei.NumenNei.install();
        }
    }

    private static final class GregTechOnForge {

        static void install() {
            com.dwinovo.numen.plugins.gregtech.NumenGregTech.install();
        }
    }

    private static final class TConstructOnForge {

        static void install() {
            com.dwinovo.numen.plugins.tconstruct.NumenTConstruct.install();
        }
    }
}
