package com.liansishen.numen.api.entity;

import net.minecraft.entity.player.EntityPlayerMP;

import com.liansishen.numen.api.event.NumenEvents;
import com.liansishen.numen.api.network.NumenNetwork;
import com.liansishen.numen.api.network.payload.BackpackOpenPayload;

/**
 * 玩家翻开同伴背包：在 1.7.10 直接通过 {@code EntityPlayerMP.getNextWindowId()} / {@code currentWindowId}
 * 与 4 参 {@link BackpackMenu} 挂接容器并下发 {@link BackpackOpenPayload}。
 */
public final class Backpacks {

    private Backpacks() {}

    public static void open(EntityPlayerMP viewer, NumenPlayer her) {
        if (!BackpackMenu.reachable(viewer, her)) {
            return;
        }
        if (viewer.openContainer != viewer.inventoryContainer) {
            viewer.closeScreen();
        }
        viewer.getNextWindowId();
        int id = viewer.currentWindowId;
        NumenNetwork.sendToPlayer(viewer, new BackpackOpenPayload(id, her.getEntityId()));
        Belongings before = Belongings.of(her);
        viewer.openContainer = new BackpackMenu(viewer.inventory, her.inventory, her, () -> {
            String change = before.itemChange(her);
            if (!change.isEmpty()) {
                NumenEvents.backpackHandled(her, viewer, change);
            }
        });
        viewer.openContainer.windowId = id;
        viewer.openContainer.addCraftingToCrafters(viewer);
    }
}
