package com.liansishen.numen.api.entity;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.compat.EquipSlot;

/**
 * 1.7.10 翻看同伴背包的容器（4 护甲 + 27 主背包 + 9 快捷栏，无副手）。
 */
public final class BackpackMenu extends Container {

    public static final int CELL = 18;
    public static final int WIDTH = 178, HEIGHT = 227;
    public static final int LEFT = 8;
    public static final int HEAD_Y = 6, WORN_Y = 24, HER_MAIN_Y = 45, HER_HOTBAR_Y = 102, RULE_Y = 126, LABEL_Y = 130,
        OWN_MAIN_Y = 144, OWN_HOTBAR_Y = 201;
    public static final int HEAD_H = 14, LABEL_H = 11;

    private static final List<EquipSlot> ARMOR = List.of(EquipSlot.HEAD, EquipSlot.CHEST, EquipSlot.LEGS, EquipSlot.FEET);
    private static final int COLUMNS = 9, MAIN_ROWS = 3;

    private final EntityPlayer wearer;
    private final Runnable closed;
    private final int hers;
    private final int worn;

    public BackpackMenu(InventoryPlayer own, IInventory hers, EntityPlayer wearer, Runnable closed) {
        this.wearer = wearer;
        this.closed = closed != null ? closed : () -> {};
        for (int i = 0; i < ARMOR.size(); i++) {
            EquipSlot at = ARMOR.get(i);
            addSlotToContainer(new Worn(hers, wearer, at, at.playerInventorySlot(), cellX(i), WORN_Y + 1));
        }
        this.worn = this.inventorySlots.size();
        storage(hers, HER_MAIN_Y, HER_HOTBAR_Y);
        this.hers = this.inventorySlots.size();
        storage(own, OWN_MAIN_Y, OWN_HOTBAR_Y);
    }

    private void storage(IInventory inventory, int mainY, int hotbarY) {
        for (int row = 0; row < MAIN_ROWS; row++) {
            for (int col = 0; col < COLUMNS; col++) {
                addSlotToContainer(new Slot(inventory, COLUMNS + row * COLUMNS + col, cellX(col), mainY + row * CELL + 1));
            }
        }
        for (int col = 0; col < COLUMNS; col++) {
            addSlotToContainer(new Slot(inventory, col, cellX(col), hotbarY + 1));
        }
    }

    private static int cellX(int column) {
        return LEFT + column * CELL + 1;
    }

    public static boolean reachable(EntityPlayer viewer, EntityPlayer her) {
        return her.isEntityAlive() && her.worldObj == viewer.worldObj && viewer.getDistanceSqToEntity(her) <= 64.0D;
    }

    public boolean hers(Slot slot) {
        return slot.slotNumber < this.hers;
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return reachable(player, this.wearer);
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        Slot from = (Slot) this.inventorySlots.get(index);
        if (from == null || !from.getHasStack()) {
            return null;
        }
        ItemStack stack = from.getStack();
        ItemStack before = stack.copy();
        boolean moved = index < this.hers ? mergeItemStack(stack, this.hers, this.inventorySlots.size(), true)
            : toHer(stack);
        if (!moved) {
            return null;
        }
        if (stack.stackSize == 0) {
            from.putStack(null);
        } else {
            from.onSlotChanged();
        }
        return before;
    }

    private boolean toHer(ItemStack stack) {
        EquipSlot place = EquipSlot.forItem(stack);
        if (place != null) {
            for (int i = 0; i < this.worn; i++) {
                if (((Worn) this.inventorySlots.get(i)).equipment == place && mergeItemStack(stack, i, i + 1, false)) {
                    return true;
                }
            }
        }
        return mergeItemStack(stack, this.worn, this.hers, false);
    }

    @Override
    public void onContainerClosed(EntityPlayer player) {
        super.onContainerClosed(player);
        this.closed.run();
    }

    public static final class Worn extends Slot {

        private final EntityPlayer wearer;
        private final EquipSlot equipment;

        Worn(IInventory container, EntityPlayer wearer, EquipSlot equipment, int slot, int x, int y) {
            super(container, slot, x, y);
            this.wearer = wearer;
            this.equipment = equipment;
        }

        public EquipSlot equipment() {
            return this.equipment;
        }

        @Override
        public int getSlotStackLimit() {
            return this.equipment.isArmor() ? 1 : super.getSlotStackLimit();
        }

        @Override
        public boolean isItemValid(ItemStack stack) {
            if (!this.equipment.isArmor()) {
                return true;
            }
            if (Stacks.isEmpty(stack)) {
                return false;
            }
            return stack.getItem().isValidArmor(stack, this.equipment.itemArmorType(), this.wearer);
        }
    }
}
