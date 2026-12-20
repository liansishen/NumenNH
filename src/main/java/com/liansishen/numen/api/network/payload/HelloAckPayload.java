package com.liansishen.numen.api.network.payload;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.ClientPayloadSink;

import io.netty.buffer.ByteBuf;

public record HelloAckPayload() implements Payload {

    public static final PayloadType<HelloAckPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "hello_ack"));

    public static final StreamCodec<ByteBuf, HelloAckPayload> STREAM_CODEC = StreamCodec.unit(new HelloAckPayload());

    @Override
    public PayloadType<? extends Payload> type() {
        return TYPE;
    }

    public static void handle(HelloAckPayload p) {
        ClientPayloadSink.helloAck.accept(p);
    }
}
