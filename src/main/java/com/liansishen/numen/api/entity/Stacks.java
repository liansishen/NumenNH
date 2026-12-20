package com.liansishen.numen.api.entity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.liansishen.numen.api.compat.McRegistries;

/**
 * 1.7.10 物品叠匹配与规范化记号（基于 {@code Item + damage + NBTTagCompound}）。
 */
public final class Stacks {

    private static final int CODE_BYTES = 6;

    private Stacks() {}

    public static boolean isEmpty(ItemStack stack) {
        return stack == null || stack.getItem() == null || stack.stackSize <= 0;
    }

    public static ItemStack copyOne(ItemStack stack) {
        if (isEmpty(stack)) {
            return null;
        }
        ItemStack copy = stack.copy();
        copy.stackSize = 1;
        return copy;
    }

    public static boolean sameKind(ItemStack a, ItemStack b) {
        boolean emptyA = isEmpty(a);
        boolean emptyB = isEmpty(b);
        if (emptyA || emptyB) {
            return emptyA == emptyB;
        }
        return a.getItem() == b.getItem() && a.getItemDamage() == b.getItemDamage()
            && ItemStack.areItemStackTagsEqual(a, b);
    }

    public static String code(ItemStack stack) {
        if (isEmpty(stack)) {
            return "000000000000";
        }
        StringBuilder content = new StringBuilder();
        content.append(McRegistries.itemId(stack.getItem())).append('@').append(stack.getItemDamage());
        if (stack.hasTagCompound()) {
            content.append(canonicalNbt(stack.getTagCompound()));
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(content.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, CODE_BYTES);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String canonicalNbt(NBTBase tag) {
        if (tag == null) {
            return "";
        }
        if (tag instanceof NBTTagCompound compound) {
            TreeSet<String> keys = new TreeSet<>(compound.func_150296_c());
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (String key : keys) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append(key).append(':').append(canonicalNbt(compound.getTag(key)));
            }
            return sb.append('}').toString();
        }
        if (tag instanceof NBTTagList list) {
            int elemType = list.func_150303_d();
            if (elemType == 10) {
                StringBuilder sb = new StringBuilder("[");
                for (int i = 0; i < list.tagCount(); i++) {
                    if (i > 0) {
                        sb.append(',');
                    }
                    sb.append(canonicalNbt(list.getCompoundTagAt(i)));
                }
                return sb.append(']').toString();
            }
            return list.toString();
        }
        return tag.toString();
    }

    public static Optional<ItemStack> carried(InventoryPlayer inventory, Item item, String code) {
        for (ItemStack stack : inventory.mainInventory) {
            if (!isEmpty(stack) && stack.getItem() == item && code(stack).equals(code)) {
                return Optional.of(stack);
            }
        }
        return Optional.empty();
    }

    public record Pick(List<Integer> slots, ItemStack sample, int count) {

        public int slot() {
            return this.slots.get(0);
        }
    }

    public record Which(Item item, Integer meta, ItemStack exact) {

        public Which(Item item, ItemStack exact) {
            this(item, null, exact);
        }

        public static Which of(Item item) {
            return new Which(item, null, null);
        }

        public static Which ofMeta(Item item, int meta) {
            return new Which(item, meta, null);
        }

        public static Which exactly(ItemStack sample) {
            return new Which(sample.getItem(), null, copyOne(sample));
        }

        public boolean matches(ItemStack stack) {
            if (isEmpty(stack)) {
                return false;
            }
            if (this.exact != null) {
                return sameKind(this.exact, stack);
            }
            if (this.meta != null) {
                return stack.getItem() == this.item && stack.getItemDamage() == this.meta;
            }
            return stack.getItem() == this.item;
        }
    }

    public static Optional<Pick> pick(InventoryPlayer inventory, Which which) {
        List<Integer> order = order(inventory);
        for (int first : order) {
            ItemStack chosen = inventory.mainInventory[first];
            if (isEmpty(chosen) || !which.matches(chosen)) {
                continue;
            }
            List<Integer> slots = new ArrayList<>();
            int count = 0;
            for (int slot : order) {
                ItemStack there = inventory.mainInventory[slot];
                if (sameKind(chosen, there)) {
                    slots.add(slot);
                    count += there.stackSize;
                }
            }
            return Optional.of(new Pick(List.copyOf(slots), copyOne(chosen), count));
        }
        return Optional.empty();
    }

    private static List<Integer> order(InventoryPlayer inventory) {
        List<Integer> order = new ArrayList<>(inventory.mainInventory.length);
        int selected = Math.max(0, Math.min(8, inventory.currentItem));
        order.add(selected);
        for (int i = 0; i < inventory.mainInventory.length; i++) {
            if (i != selected) {
                order.add(i);
            }
        }
        return order;
    }

    public record Kind(ItemStack sample, int count) {}

    public static List<Kind> kinds(Iterable<ItemStack> stacks) {
        List<ItemStack> samples = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (isEmpty(stack)) {
                continue;
            }
            int at = 0;
            while (at < samples.size() && !sameKind(samples.get(at), stack)) {
                at++;
            }
            if (at == samples.size()) {
                samples.add(copyOne(stack));
                counts.add(stack.stackSize);
            } else {
                counts.set(at, counts.get(at) + stack.stackSize);
            }
        }
        List<Kind> kinds = new ArrayList<>(samples.size());
        for (int i = 0; i < samples.size(); i++) {
            kinds.add(new Kind(samples.get(i), counts.get(i)));
        }
        return kinds;
    }
}
