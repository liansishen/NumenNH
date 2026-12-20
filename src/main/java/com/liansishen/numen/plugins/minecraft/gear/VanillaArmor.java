package com.liansishen.numen.plugins.minecraft.gear;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.gear.GearSlot;
import com.liansishen.numen.api.gear.GearSource;

/**
 * 1.7.10 原版四件甲（{@code armorInventory[3]=head, [2]=chest, [1]=legs, [0]=feet}）。
 */
public final class VanillaArmor implements GearSource {

    private static final String[] SLOT_NAMES = { "head", "chest", "legs", "feet" };
    private static final int[] ARMOR_INDEX = { 3, 2, 1, 0 };
    private static final int[] VALID_ARMOR_TYPE = { 0, 1, 2, 3 };

    public static final List<String> NAMES = List.of(SLOT_NAMES);

    @Override
    public List<GearSlot> slots(NumenPlayer body) {
        List<GearSlot> out = new ArrayList<>(SLOT_NAMES.length);
        for (int i = 0; i < SLOT_NAMES.length; i++) {
            out.add(new Piece(SLOT_NAMES[i], ARMOR_INDEX[i], VALID_ARMOR_TYPE[i], body));
        }
        return out;
    }

    @Override
    public Set<String> kindsOf(NumenPlayer body, ItemStack stack) {
        Set<String> kinds = new LinkedHashSet<>();
        if (Stacks.isEmpty(stack)) {
            return kinds;
        }
        for (int i = 0; i < SLOT_NAMES.length; i++) {
            if (stack.getItem().isValidArmor(stack, VALID_ARMOR_TYPE[i], body)) {
                kinds.add(SLOT_NAMES[i]);
            }
        }
        return kinds;
    }

    private record Piece(String name, int armorIndex, int armorType, NumenPlayer body) implements GearSlot {

        @Override
        public ItemStack worn() {
            return body.inventory.armorInventory[armorIndex];
        }

        @Override
        public Optional<String> refuseWear(ItemStack one) {
            if (Stacks.isEmpty(one) || !one.getItem().isValidArmor(one, armorType, body)) {
                return Optional.of(id(one) + " can't be worn on " + name);
            }
            return Optional.empty();
        }

        @Override
        public Optional<String> refuseRemove() {
            return Optional.empty();
        }

        @Override
        public ItemStack swap(ItemStack in) {
            ItemStack old = body.inventory.armorInventory[armorIndex];
            body.inventory.armorInventory[armorIndex] = Stacks.isEmpty(in) ? null : in;
            body.inventory.markDirty();
            return old;
        }

        private static String id(ItemStack stack) {
            return Stacks.isEmpty(stack) ? "air" : McRegistries.itemId(stack.getItem());
        }
    }
}
