package com.liansishen.numen.plugins.minecraft.tools.station;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.potion.Potion;
import net.minecraft.tileentity.TileEntityBeacon;

/**
 * 1.7.10 信标按金字塔层数能选哪些效果，直接读取 {@link TileEntityBeacon#effectsList}。
 */
public final class BeaconEffects {

    /** 副效果要的层数。 */
    public static final int SECONDARY_LEVELS = 4;

    private static final Map<Integer, String> NAMES = Map.of(
        Potion.moveSpeed.id, "speed",
        Potion.digSpeed.id, "haste",
        Potion.resistance.id, "resistance",
        Potion.jump.id, "jump_boost",
        Potion.damageBoost.id, "strength",
        Potion.regeneration.id, "regeneration");

    private BeaconEffects() {}

    /** 这个层数下能选的主效果,按原版的先后。 */
    public static List<Potion> primaries(int levels) {
        List<Potion> out = new ArrayList<>();
        int maxTier = Math.min(levels, TileEntityBeacon.effectsList.length - 1);
        for (int tier = 0; tier < maxTier; tier++) {
            for (Potion p : TileEntityBeacon.effectsList[tier]) {
                if (p != null) {
                    out.add(p);
                }
            }
        }
        return out;
    }

    /** 这个层数下除了"和主效果一样"之外能选的副效果。 */
    public static List<Potion> secondaries(int levels) {
        if (levels < SECONDARY_LEVELS) {
            return List.of();
        }
        List<Potion> out = new ArrayList<>();
        for (Potion p : TileEntityBeacon.effectsList[TileEntityBeacon.effectsList.length - 1]) {
            if (p != null) {
                out.add(p);
            }
        }
        return out;
    }

    /** 效果的名字:{@code haste}。 */
    public static String name(Potion effect) {
        if (effect == null) {
            return "?";
        }
        String mapped = NAMES.get(effect.id);
        if (mapped != null) {
            return mapped;
        }
        String raw = effect.getName();
        return raw.startsWith("potion.") ? raw.substring("potion.".length()) : raw;
    }

    public static List<String> names(List<Potion> effects) {
        return effects.stream().map(BeaconEffects::name).toList();
    }
}
