package com.liansishen.numen.api.combat;

import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 远程武器提供者接口。
 */
public interface RangedWeapon {

    enum Readiness {
        READY,
        LOADABLE,
        EMPTY
    }

    String name();

    boolean handles(ItemStack stack);

    Readiness readiness(NumenPlayer body, ItemStack stack);

    Flight flight(NumenPlayer body, ItemStack stack);

    Handling handling(NumenPlayer body, ItemStack stack);

    Shot begin(NumenPlayer body, ItemStack stack);

    String misfireText();

    interface Shot {

        Flight flight();

        boolean aboutToRelease();

        boolean tick(Aim aim, Entity target);

        boolean fired();

        void abort();
    }
}
