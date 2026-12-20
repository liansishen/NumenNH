package com.liansishen.numen.api.network.payload;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.ByteBufCodecs;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.ClientPayloadSink;

import io.netty.buffer.ByteBuf;

public record ServerHelloPayload(int protocol) implements Payload {

    public static final PayloadType<ServerHelloPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "server_hello"));

    public static final StreamCodec<ByteBuf, ServerHelloPayload> STREAM_CODEC = StreamCodec
        .composite(ByteBufCodecs.VAR_INT, ServerHelloPayload::protocol, ServerHelloPayload::new);

    @Override
    public PayloadType<? extends Payload> type() {
        return TYPE;
    }

    public static void handle(ServerHelloPayload p) {
        ClientPayloadSink.serverHello.accept(p);
    }
}
