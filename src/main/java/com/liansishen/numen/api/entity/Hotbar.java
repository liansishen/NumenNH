package com.liansishen.numen.api.entity;

import java.util.Optional;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;

/**
 * 1.7.10 单手快捷栏控制器（无副手）。
 */
public final class Hotbar {

    private final EntityPlayerMP body;
    private final ClientPackets packets;

    public Hotbar(EntityPlayerMP body) {
        this.body = body;
        this.packets = new ClientPackets(body);
    }

    public Optional<BodyAction> hold(int slot) {
        InventoryPlayer inventory = this.body.inventory;
        if (slot < 0) {
            int empty = emptyHand(inventory);
            if (empty < 0 || empty == inventory.currentItem) {
                return Optional.empty();
            }
            boolean wasEmpty = Stacks.isEmpty(inventory.getCurrentItem());
            BodyAction action = select(empty, null);
            return wasEmpty ? Optional.empty() : Optional.of(action);
        }
        if (slot >= inventory.mainInventory.length || slot == inventory.currentItem) {
            return Optional.empty();
        }
        ItemStack stack = Stacks.copyOne(inventory.mainInventory[slot]);
        if (slot < 9) {
            return Optional.of(select(slot, stack));
        }
        this.packets.pickItem(slot);
        return Optional.of(new BodyAction.Held(stack, slot, inventory.currentItem));
    }

    public Grip grip(Stacks.Which which) {
        InventoryPlayer inventory = this.body.inventory;
        if (which.matches(inventory.getCurrentItem())) {
            return new Grip(true, null);
        }
        Optional<Stacks.Pick> pick = Stacks.pick(inventory, which);
        if (pick.isPresent()) {
            return new Grip(true, hold(pick.get().slot()).orElse(null));
        }
        if (which.exact() == null && this.body.theItemInWorldManager.isCreative()) {
            int target = inventory.currentItem;
            inventory.mainInventory[target] = new ItemStack(which.item(), 1);
            this.body.inventoryContainer.detectAndSendChanges();
            return new Grip(true, new BodyAction.Conjured(which.item(), target));
        }
        return new Grip(false, null);
    }

    public int count(Stacks.Which which) {
        int n = 0;
        for (ItemStack stack : this.body.inventory.mainInventory) {
            if (which.matches(stack)) {
                n += stack.stackSize;
            }
        }
        return n;
    }

    public record Grip(boolean ready, BodyAction action) {}

    private static int emptyHand(InventoryPlayer inventory) {
        int first = inventory.getFirstEmptyStack();
        if (Stacks.isEmpty(inventory.getCurrentItem()) && inventory.currentItem != first) {
            return inventory.currentItem;
        }
        for (int i = 8; i >= 0; i--) {
            if (Stacks.isEmpty(inventory.mainInventory[i]) && i != first) {
                return i;
            }
        }
        return first >= 0 && first < 9 ? first : -1;
    }

    private BodyAction select(int slot, ItemStack stack) {
        this.packets.setCarriedItem(slot);
        return new BodyAction.Held(stack, slot, slot);
    }
}
