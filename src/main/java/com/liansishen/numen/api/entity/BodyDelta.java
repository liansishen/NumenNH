package com.liansishen.numen.api.entity;

import java.util.ArrayList;
import java.util.List;

import com.liansishen.numen.api.compat.EquipSlot;
import com.liansishen.numen.api.compat.McRegistries;

/**
 * 一件活从开始到现在，她身上用坏了哪些装备。
 */
public final class BodyDelta {

    private final long brokenMark;

    private BodyDelta(NumenPlayer her) {
        this.brokenMark = her.brokenGearMark();
    }

    public static BodyDelta open(NumenPlayer her) {
        return new BodyDelta(her);
    }

    public String broken(NumenPlayer her) {
        List<NumenPlayer.BrokenGear> gone = her.brokenGearSince(this.brokenMark);
        if (gone.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        for (NumenPlayer.BrokenGear g : gone) {
            parts.add("your " + McRegistries.itemId(g.item()) + " broke while it was " + where(g.slot()));
        }
        return "(" + String.join("; ", parts) + "; check your inventory for what you still carry)";
    }

    private static String where(EquipSlot slot) {
        if (slot == EquipSlot.MAINHAND) {
            return "in your main hand";
        }
        return "on your " + slot.getName();
    }
}
