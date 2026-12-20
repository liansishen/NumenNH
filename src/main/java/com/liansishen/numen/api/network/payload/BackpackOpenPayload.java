package com.liansishen.numen.api.network.payload;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.ClientPayloadSink;

import io.netty.buffer.ByteBuf;

public record BackpackOpenPayload(int containerId, int entityId) implements Payload {

    public static final PayloadType<BackpackOpenPayload> TYPE = new PayloadType<>(new ResourceLocation(Constants.MOD_ID, "backpack_open"));

    public static final StreamCodec<ByteBuf, BackpackOpenPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            PacketBuf.writeVarInt(buf, p.containerId());
            PacketBuf.writeVarInt(buf, p.entityId());
        },
        buf -> new BackpackOpenPayload(PacketBuf.readVarInt(buf), PacketBuf.readVarInt(buf)));

    @Override
    public PayloadType<BackpackOpenPayload> type() {
        return TYPE;
    }

    public static void handle(BackpackOpenPayload p) {
        ClientPayloadSink.backpack.accept(p);
    }
}
