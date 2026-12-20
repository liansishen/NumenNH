package com.liansishen.numen.api.agent.request;

import java.util.List;

import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.network.payload.NumenStatePayload;
import com.liansishen.numen.api.task.BodyHold;

/**
 * 同伴身体状态快照（1.7.10 空槽为 {@code null}，副手恒 {@code null}）。
 */
public record BodySnapshot(boolean loaded, List<ItemStack> items, List<ItemStack> craft,
    int selectedSlot, ItemStack offhand, BodyHold hold,
    long receivedAtMs, Nearby nearby) {

    public static BodySnapshot of(NumenStatePayload p, long receivedAtMs) {
        return new BodySnapshot(
            p.loaded(),
            p.items(),
            p.craft(),
            p.selectedSlot(),
            p.offhand(),
            p.hold(),
            receivedAtMs,
            Nearby.NONE);
    }

    public BodySnapshot withNearby(Nearby nearby) {
        return new BodySnapshot(loaded, items, craft, selectedSlot, offhand, hold, receivedAtMs, nearby);
    }

    public ItemStack mainHand() {
        return selectedSlot >= 0 && selectedSlot < items.size() ? items.get(selectedSlot) : null;
    }
}
