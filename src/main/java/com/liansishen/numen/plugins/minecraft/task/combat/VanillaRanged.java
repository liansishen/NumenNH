package com.liansishen.numen.plugins.minecraft.task.combat;

import net.minecraft.init.Items;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.combat.Flight;
import com.liansishen.numen.api.combat.Handling;
import com.liansishen.numen.api.combat.RangedWeapon;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;

/**
 * 1.7.10 原版远程武器提供者（仅弓；1.7.10 无弩）。
 */
public final class VanillaRanged implements RangedWeapon {

    private static final double ARROW_GRAVITY = 0.05;
    private static final double ARROW_DRAG = 0.99;
    private static final double ARROW_HITBOX_RADIUS = 0.5;
    static final double BOW_FULL_SPEED = 3.0;

    public static final Handling HANDLING = new Handling(8.0, 12.0, 32.0);
    public static final VanillaRanged BOW = new VanillaRanged();

    private VanillaRanged() {}

    static Flight.Arc arc(double velocity, boolean crossbow) {
        return new Flight.Arc(velocity, ARROW_GRAVITY, ARROW_DRAG, ARROW_HITBOX_RADIUS, !crossbow);
    }

    @Override
    public String name() {
        return "bow";
    }

    @Override
    public boolean handles(ItemStack stack) {
        return !Stacks.isEmpty(stack) && stack.getItem() instanceof ItemBow;
    }

    @Override
    public Readiness readiness(NumenPlayer body, ItemStack stack) {
        return body.capabilities.isCreativeMode || body.inventory.hasItem(Items.arrow)
            ? Readiness.LOADABLE
            : Readiness.EMPTY;
    }

    @Override
    public Flight flight(NumenPlayer body, ItemStack stack) {
        return arc(BOW_FULL_SPEED * RangedShot.bowPowerForTicks(15), false);
    }

    @Override
    public Handling handling(NumenPlayer body, ItemStack stack) {
        return HANDLING;
    }

    @Override
    public Shot begin(NumenPlayer body, ItemStack stack) {
        return new RangedShot(body, false);
    }

    @Override
    public String misfireText() {
        return "the bow did not launch an arrow";
    }
}
