package com.liansishen.numen.api.network.payload;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.ClientPayloadSink;
import com.liansishen.numen.api.network.Wire;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.BodyHold;

import io.netty.buffer.ByteBuf;

/**
 * S2C：同伴的 36 格主背包、2x2 合成格、选中槽、副手（1.7.10 恒 {@code null}）及本能占用状态。
 * 1.7.10 中空槽为 {@code null}，严禁对 {@code items}/{@code craft} 使用 {@code List.of}/{@code List.copyOf}。
 */
public record NumenStatePayload(UUID uuid, boolean loaded, List<ItemStack> items,
    List<ItemStack> craft, int selectedSlot, ItemStack offhand, BodyHold hold)
    implements Payload, Wire.Oversized<NumenStatePayload> {

    public static final PayloadType<NumenStatePayload> TYPE = new PayloadType<>(new ResourceLocation(Constants.MOD_ID, "numen_state"));

    public static final StreamCodec<ByteBuf, NumenStatePayload> STREAM_CODEC =
        StreamCodec.of(NumenStatePayload::write, NumenStatePayload::read);

    public NumenStatePayload {
        items = items == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(items));
        craft = craft == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(craft));
    }

    private static void write(ByteBuf buf, NumenStatePayload p) {
        PacketBuf.writeUUID(buf, p.uuid());
        buf.writeBoolean(p.loaded());
        writeStackList(buf, p.items());
        writeStackList(buf, p.craft());
        PacketBuf.writeVarInt(buf, p.selectedSlot());
        PacketBuf.writeItemStack(buf, p.offhand());
        buf.writeBoolean(p.hold() != null);
        if (p.hold() != null) {
            Wire.TO_CLIENT.text().encode(buf, p.hold().reflex());
            Wire.TO_CLIENT.text().encode(buf, p.hold().sentence());
            Wire.TO_CLIENT.text().encode(buf, p.hold().activity().key());
            PacketBuf.writeVarInt(buf, p.hold().activity().args().size());
            for (String arg : p.hold().activity().args()) {
                Wire.TO_CLIENT.text().encode(buf, arg);
            }
            PacketBuf.writeVarLong(buf, p.hold().since());
        }
    }

    private static NumenStatePayload read(ByteBuf buf) {
        UUID uuid = PacketBuf.readUUID(buf);
        boolean loaded = buf.readBoolean();
        List<ItemStack> items = readStackList(buf);
        List<ItemStack> craft = readStackList(buf);
        int selectedSlot = PacketBuf.readVarInt(buf);
        ItemStack offhand = PacketBuf.readItemStack(buf);
        BodyHold hold = null;
        if (buf.readBoolean()) {
            String reflex = Wire.TO_CLIENT.text().decode(buf);
            String sentence = Wire.TO_CLIENT.text().decode(buf);
            String key = Wire.TO_CLIENT.text().decode(buf);
            int argCount = PacketBuf.readVarInt(buf);
            List<String> args = new ArrayList<>(argCount);
            for (int i = 0; i < argCount; i++) {
                args.add(Wire.TO_CLIENT.text().decode(buf));
            }
            hold = new BodyHold(reflex, sentence, new Activity(key, args), PacketBuf.readVarLong(buf));
        }
        return new NumenStatePayload(uuid, loaded, items, craft, selectedSlot, offhand, hold);
    }

    private static void writeStackList(ByteBuf buf, List<ItemStack> stacks) {
        PacketBuf.writeVarInt(buf, stacks.size());
        for (ItemStack stack : stacks) {
            PacketBuf.writeItemStack(buf, stack);
        }
    }

    private static List<ItemStack> readStackList(ByteBuf buf) {
        int count = PacketBuf.readVarInt(buf);
        List<ItemStack> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            out.add(PacketBuf.readItemStack(buf));
        }
        return out;
    }

    @Override
    public NumenStatePayload shrunk(Predicate<NumenStatePayload> fits, int bytes, int budget) {
        return new NumenStatePayload(
            uuid,
            loaded,
            Collections.nCopies(items.size(), null),
            Collections.nCopies(craft.size(), null),
            selectedSlot,
            null,
            hold);
    }

    @Override
    public PayloadType<NumenStatePayload> type() {
        return TYPE;
    }

    public static void handle(NumenStatePayload p) {
        ClientPayloadSink.state.accept(p);
    }
}
