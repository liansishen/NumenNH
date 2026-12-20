package com.liansishen.numen.api.combat;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.agent.scope.Handle;

/**
 * 远程武器提供者登记表。
 */
public final class RangedWeapons {

    private static final List<RangedWeapon> WEAPONS = new CopyOnWriteArrayList<>();

    private RangedWeapons() {}

    public static Handle register(RangedWeapon weapon) {
        WEAPONS.add(weapon);
        return Handle.once(() -> WEAPONS.removeIf(w -> w == weapon));
    }

    public static Optional<RangedWeapon> of(ItemStack stack) {
        for (RangedWeapon weapon : WEAPONS) {
            if (weapon.handles(stack)) {
                return Optional.of(weapon);
            }
        }
        return Optional.empty();
    }

    public static List<RangedWeapon> all() {
        return List.copyOf(WEAPONS);
    }
}
