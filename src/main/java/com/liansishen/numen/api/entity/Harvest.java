package com.liansishen.numen.api.entity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/**
 * 记录假人挖掘过程中生成的掉落物实体。
 */
public final class Harvest {

    public record Drop(EntityItem entity, Item item, int count) {}

    public final class Ledger {

        private final List<Drop> drops = new ArrayList<>();

        private Ledger() {}

        public List<Drop> drops() {
            return List.copyOf(this.drops);
        }

        public void close() {
            Harvest.this.ledgers.remove(this);
        }
    }

    private final List<Ledger> ledgers = new ArrayList<>();

    Harvest() {}

    public Ledger open() {
        Ledger ledger = new Ledger();
        this.ledgers.add(ledger);
        return ledger;
    }

    private void record(List<EntityItem> spawned) {
        if (this.ledgers.isEmpty() || spawned.isEmpty()) {
            return;
        }
        for (EntityItem entity : spawned) {
            ItemStack stack = entity.getEntityItem();
            if (Stacks.isEmpty(stack)) {
                continue;
            }
            Drop drop = new Drop(entity, stack.getItem(), stack.stackSize);
            for (Ledger ledger : this.ledgers) {
                ledger.drops.add(drop);
            }
        }
    }

    private record Breaking(NumenPlayer her, List<EntityItem> drops) {}

    private static final Deque<Breaking> BREAKING = new ArrayDeque<>();

    public static void breakStarts(EntityPlayerMP player) {
        BREAKING.push(player instanceof NumenPlayer her ? new Breaking(her, new ArrayList<>()) : new Breaking(null, null));
    }

    public static void added(Entity entity) {
        if (entity instanceof EntityItem item && !BREAKING.isEmpty() && BREAKING.peek().drops() != null) {
            BREAKING.peek().drops().add(item);
        }
    }

    public static void breakEnds() {
        if (BREAKING.isEmpty()) {
            return;
        }
        Breaking done = BREAKING.pop();
        if (done.her() != null) {
            done.her().harvest().record(done.drops());
        }
    }
}
