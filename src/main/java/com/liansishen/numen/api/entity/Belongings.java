package com.liansishen.numen.api.entity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.compat.McRegistries;

/**
 * 某一刻她身上有什么：背包每格的物品与数量，加上经验。
 */
public final class Belongings {

    private final Item[] items;
    private final int[] counts;
    private int level;
    private int points;

    public Belongings(int slots) {
        this.items = new Item[slots];
        this.counts = new int[slots];
    }

    public static Belongings of(EntityPlayer body) {
        Belongings now = new Belongings(body.inventory.getSizeInventory());
        now.copyFrom(body);
        return now;
    }

    public void copyFrom(EntityPlayer body) {
        copyItems(body.inventory);
        this.level = body.experienceLevel;
        this.points = body.experienceTotal;
    }

    void copyItems(IInventory inv) {
        for (int i = 0; i < this.items.length; i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (Stacks.isEmpty(stack)) {
                this.items[i] = null;
                this.counts[i] = 0;
            } else {
                this.items[i] = stack.getItem();
                this.counts[i] = stack.stackSize;
            }
        }
    }

    public String changeTo(EntityPlayer body) {
        String itemDiff = itemChange(body);
        String xpDiff = experienceChange(body);
        return xpDiff.isEmpty() ? itemDiff : itemDiff.isEmpty() ? xpDiff : itemDiff + "; " + xpDiff;
    }

    public String itemChange(EntityPlayer body) {
        return itemChange(body.inventory);
    }

    String itemChange(IInventory now) {
        Map<Item, Integer> delta = new LinkedHashMap<>();
        for (int i = 0; i < this.items.length; i++) {
            if (this.items[i] != null && this.counts[i] != 0) {
                delta.merge(this.items[i], -this.counts[i], Integer::sum);
            }
        }
        for (int i = 0; i < this.items.length; i++) {
            ItemStack stack = now.getStackInSlot(i);
            if (!Stacks.isEmpty(stack)) {
                delta.merge(stack.getItem(), stack.stackSize, Integer::sum);
            }
        }
        List<String> parts = new ArrayList<>();
        delta.forEach((item, n) -> {
            if (n != 0) {
                parts.add(signed(n) + " " + McRegistries.itemId(item));
            }
        });
        return String.join(", ", parts);
    }

    public String experienceChange(EntityPlayer body) {
        List<String> xp = new ArrayList<>();
        if (body.experienceTotal != this.points) {
            xp.add(signed(body.experienceTotal - this.points) + " points");
        }
        if (body.experienceLevel != this.level) {
            xp.add("level " + this.level + " -> " + body.experienceLevel);
        }
        return xp.isEmpty() ? "" : "experience " + String.join(", ", xp);
    }

    private static String signed(int n) {
        return (n > 0 ? "+" : "") + n;
    }
}
