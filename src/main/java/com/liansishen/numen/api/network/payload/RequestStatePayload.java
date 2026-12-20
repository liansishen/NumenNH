package com.liansishen.numen.api.network.payload;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.network.NumenNetwork;
import com.liansishen.numen.api.task.CompanionTickDispatcher;

import io.netty.buffer.ByteBuf;

/**
 * C2S：请求同伴背包快照；1.7.10 空槽为 {@code null}，副手恒 {@code null}。
 */
public record RequestStatePayload(UUID uuid) implements Payload {

    public static final int MAIN_SLOTS = 36;

    public static final PayloadType<RequestStatePayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "request_state"));

    public static final StreamCodec<ByteBuf, RequestStatePayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> PacketBuf.writeUUID(buf, p.uuid()),
        buf -> new RequestStatePayload(PacketBuf.readUUID(buf)));

    @Override
    public PayloadType<RequestStatePayload> type() {
        return TYPE;
    }

    public static void handle(RequestStatePayload p, EntityPlayerMP player) {
        NumenPlayer numen = NumenPlayer.findByUuid(player.mcServer, p.uuid());
        if (numen == null || !numen.isOwnedByPlayer(player.getUniqueID())) {
            NumenNetwork.sendToPlayer(player, absent(p.uuid()));
            return;
        }
        NumenNetwork.sendToPlayer(player, snapshot(numen));
    }

    public static NumenStatePayload absent(UUID uuid) {
        return new NumenStatePayload(uuid, false, List.of(), List.of(), 0, null, null);
    }

    public static NumenStatePayload snapshot(NumenPlayer numen) {
        InventoryPlayer inv = numen.inventory;
        List<ItemStack> items = new ArrayList<>(MAIN_SLOTS);
        for (int i = 0; i < MAIN_SLOTS; i++) {
            items.add(copyOrNull(inv.getStackInSlot(i)));
        }
        // 1.7.10 ContainerPlayer: slot 0 = result, slots 1-4 = 2x2 grid.
        List<ItemStack> craft = new ArrayList<>(5);
        for (int i = 1; i <= 4; i++) {
            craft.add(copyOrNull(numen.inventoryContainer.getSlot(i).getStack()));
        }
        craft.add(copyOrNull(numen.inventoryContainer.getSlot(0).getStack()));
        return new NumenStatePayload(
            numen.getUniqueID(),
            true,
            items,
            craft,
            inv.currentItem,
            null,
            CompanionTickDispatcher.holdOf(numen));
    }

    private static ItemStack copyOrNull(ItemStack stack) {
        return Stacks.isEmpty(stack) ? null : stack.copy();
    }
}
