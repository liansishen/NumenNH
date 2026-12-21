package com.liansishen.numen.plugins.minecraft.plugins;

import java.nio.file.Path;

import com.liansishen.numen.NumenMod;
import com.liansishen.numen.api.platform.Services;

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
        gate.openClientMod("NotEnoughItems", "nei", content -> () -> NeiOnForge.install(content));
        gate.open("gregtech", "gregtech", content -> () -> GregTechOnForge.install(content));
        gate.open("TConstruct", "tconstruct", content -> () -> TConstructOnForge.install(content));
        gate.open("cropsnh", "cropsnh", content -> () -> CropsNHOnForge.install(content));
        gate.open("Forestry", "forestry", content -> () -> ForestryOnForge.install(content));
        gate.open("Thaumcraft", "thaumcraft", content -> () -> ThaumcraftOnForge.install(content));
    }

    private static final class NeiOnForge {

        static void install(Path content) {
            com.liansishen.numen.plugins.nei.NumenNei.install(content);
        }
    }

    private static final class GregTechOnForge {

        static void install(Path content) {
            com.liansishen.numen.plugins.gregtech.NumenGregTech.install(content);
        }
    }

    private static final class TConstructOnForge {

        static void install(Path content) {
            com.liansishen.numen.plugins.tconstruct.NumenTConstruct.install(content);
        }
    }

    private static final class CropsNHOnForge {

        static void install(Path content) {
            com.liansishen.numen.plugins.cropsnh.NumenCropsNH.install(content);
        }
    }

    private static final class ForestryOnForge {

        static void install(Path content) {
            com.liansishen.numen.plugins.forestry.NumenForestry.install(content);
        }
    }

    private static final class ThaumcraftOnForge {

        static void install(Path content) {
            com.liansishen.numen.plugins.thaumcraft.NumenThaumcraft.install(content);
        }
    }
}
