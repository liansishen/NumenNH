package com.liansishen.numen.api.network.payload;

import java.util.Optional;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.ByteBufCodecs;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.Wire;

import io.netty.buffer.ByteBuf;

public record FragmentPayload(PayloadType<FragmentPayload> type, int id, int index, int count,
    Optional<ResourceLocation> inner, byte[] chunk) implements Payload {

    public static final PayloadType<FragmentPayload> TO_SERVER = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "fragment_to_server"));
    public static final PayloadType<FragmentPayload> TO_CLIENT = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "fragment_to_client"));

    public static final StreamCodec<ByteBuf, FragmentPayload> TO_SERVER_CODEC = codec(TO_SERVER, Wire.TO_SERVER_PACKET);
    public static final StreamCodec<ByteBuf, FragmentPayload> TO_CLIENT_CODEC = codec(TO_CLIENT, Wire.TO_CLIENT_PACKET);

    public static PayloadType<FragmentPayload> typeOf(Wire direction) {
        return direction == Wire.TO_SERVER ? TO_SERVER : TO_CLIENT;
    }

    public static StreamCodec<ByteBuf, FragmentPayload> codecOf(Wire direction) {
        return direction == Wire.TO_SERVER ? TO_SERVER_CODEC : TO_CLIENT_CODEC;
    }

    private static StreamCodec<ByteBuf, FragmentPayload> codec(PayloadType<FragmentPayload> type, int maxChunk) {
        StreamCodec<ByteBuf, byte[]> bytes = ByteBufCodecs.byteArray(maxChunk);
        return StreamCodec.of((buf, p) -> {
            PacketBuf.writeVarInt(buf, p.id);
            PacketBuf.writeVarInt(buf, p.index);
            PacketBuf.writeVarInt(buf, p.count);
            if (p.index == 0) {
                PacketBuf.writeResourceLocation(buf, p.inner.orElseThrow());
            }
            bytes.encode(buf, p.chunk);
        }, buf -> {
            int id = PacketBuf.readVarInt(buf);
            int index = PacketBuf.readVarInt(buf);
            int count = PacketBuf.readVarInt(buf);
            Optional<ResourceLocation> inner = index == 0 ? Optional.of(PacketBuf.readResourceLocation(buf))
                : Optional.empty();
            return new FragmentPayload(type, id, index, count, inner, bytes.decode(buf));
        });
    }
}
