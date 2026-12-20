package com.liansishen.numen.api.entity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.network.NumenNetwork;
import com.liansishen.numen.api.network.payload.NumenStatePayload;
import com.liansishen.numen.api.network.payload.RequestStatePayload;
import com.liansishen.numen.api.owner.Presence;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.api.task.BodyHold;
import com.liansishen.numen.api.task.CompanionTickDispatcher;

public final class CompanionStateWatch {

    private static final int MIN_INTERVAL_TICKS = 10;
    private static final Item[] EMPTY_ITEMS = new Item[0];
    private static final int[] EMPTY_COUNTS = new int[0];

    private static final Map<UUID, CompanionStateWatch> WATCHES = new HashMap<>();

    static {
        ServerLifecycle.onStopped(CompanionStateWatch::dropAll);
    }

    private Item[] lastItem = EMPTY_ITEMS;
    private int[] lastCount = EMPTY_COUNTS;
    private int lastSelected = -1;
    private BodyHold lastHold;
    private long lastSentTick;
    private boolean everSent;

    CompanionStateWatch() {}

    public static void tick(NumenPlayer companion, long serverTick) {
        WATCHES.computeIfAbsent(companion.getUniqueID(), ignored -> new CompanionStateWatch())
            .tickOne(companion, serverTick);
    }

    public static void forget(UUID companionUuid) {
        WATCHES.remove(companionUuid);
    }

    public static void dropAll() {
        WATCHES.clear();
    }

    private void tickOne(NumenPlayer companion, long serverTick) {
        EntityPlayerMP owner = companion.resolveOwnerPlayer();
        if (owner == null || !Presence.hasClient(owner.getUniqueID())) {
            return;
        }
        if (everSent && serverTick - lastSentTick < MIN_INTERVAL_TICKS) {
            return;
        }
        boolean invChanged = changedSince(companion.inventory);
        boolean holdChanged = holdChangedSince(CompanionTickDispatcher.holdOf(companion));
        if (!invChanged && !holdChanged) {
            return;
        }
        lastSentTick = serverTick;
        boolean first = !everSent;
        everSent = true;
        NumenStatePayload payload = RequestStatePayload.snapshot(companion);
        NumenNetwork.sendToPlayer(owner, payload);
        Constants.LOG.info(
            "[numen-state] {} → {} item kind(s) / {} slot(s), main hand {}, off hand {}{}",
            companion.getCommandSenderName(),
            kinds(payload),
            usedSlots(payload),
            slotName(payload.selectedSlot(), payload.items()),
            name(payload.offhand()),
            first ? " (first)" : "");
    }

    private boolean changedSince(InventoryPlayer inv) {
        int size = inv.getSizeInventory();
        if (lastItem.length != size) {
            lastItem = new Item[size];
            lastCount = new int[size];
        }
        boolean changed = false;
        for (int i = 0; i < size; i++) {
            ItemStack stack = inv.getStackInSlot(i);
            Item item = Stacks.isEmpty(stack) ? null : stack.getItem();
            int count = Stacks.isEmpty(stack) ? 0 : stack.stackSize;
            if (lastItem[i] != item || lastCount[i] != count) {
                lastItem[i] = item;
                lastCount[i] = count;
                changed = true;
            }
        }
        if (inv.currentItem != lastSelected) {
            lastSelected = inv.currentItem;
            changed = true;
        }
        return changed;
    }

    boolean holdChangedSince(BodyHold now) {
        if (Objects.equals(now, lastHold)) {
            return false;
        }
        lastHold = now;
        return true;
    }

    private static int kinds(NumenStatePayload p) {
        return (int) p.items().stream().filter(s -> !Stacks.isEmpty(s)).map(ItemStack::getItem).distinct().count();
    }

    private static int usedSlots(NumenStatePayload p) {
        return (int) p.items().stream().filter(s -> !Stacks.isEmpty(s)).count();
    }

    private static String slotName(int selected, List<ItemStack> items) {
        return selected < 0 || selected >= items.size() ? "empty hand" : name(items.get(selected));
    }

    private static String name(ItemStack stack) {
        return Stacks.isEmpty(stack) ? "empty hand" : McRegistries.itemId(stack.getItem());
    }
}
