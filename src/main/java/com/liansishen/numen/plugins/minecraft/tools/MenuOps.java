package com.liansishen.numen.plugins.minecraft.tools;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.entity.Stacks;

/**
 * 1.7.10 菜单点击原语（{@code slotClick(slot, button, mode, player)}：{@code mode=0} 普通拾放）。
 */
public final class MenuOps {

    private MenuOps() {}

    public static void dripInto(Container menu, EntityPlayer who, int from, int to, int count) {
        menu.slotClick(from, 0, 0, who);
        ItemStack held = who.inventory.getItemStack();
        if (Stacks.isEmpty(held)) {
            return;
        }
        int drops = Math.min(count, held.stackSize);
        Slot dst = to >= 0 && to < menu.inventorySlots.size() ? menu.getSlot(to) : null;
        if (dst != null && drops >= held.stackSize
            && (Stacks.isEmpty(dst.getStack()) || Stacks.sameKind(dst.getStack(), held))) {
            menu.slotClick(to, 0, 0, who);
        } else {
            for (int i = 0; i < drops; i++) {
                menu.slotClick(to, 1, 0, who);
            }
        }
        if (!Stacks.isEmpty(who.inventory.getItemStack())) {
            menu.slotClick(from, 0, 0, who);
        }
    }
}
