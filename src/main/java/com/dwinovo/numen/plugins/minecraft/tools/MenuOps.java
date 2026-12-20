package com.dwinovo.numen.plugins.minecraft.tools;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;

import com.dwinovo.numen.api.entity.Stacks;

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
        for (int i = 0; i < drops; i++) {
            menu.slotClick(to, 1, 0, who);
        }
        if (!Stacks.isEmpty(who.inventory.getItemStack())) {
            menu.slotClick(from, 0, 0, who);
        }
    }
}
