package com.liansishen.numen.api.network.payload;

import java.io.IOException;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.ClientPayloadSink;
import com.liansishen.numen.api.network.Wire;
import com.liansishen.numen.mcp.rpc.MessageTooBig;
import com.liansishen.numen.mcp.rpc.RpcException;
import com.liansishen.numen.mcp.rpc.RpcMessage;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public record SeatPayload(PayloadType<SeatPayload> type, String json) implements Payload, Wire.Fragmentable {

    public static final PayloadType<SeatPayload> TO_SERVER = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "seat_to_server"));
    public static final PayloadType<SeatPayload> TO_CLIENT = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "seat_to_client"));

    public static final StreamCodec<ByteBuf, SeatPayload> TO_SERVER_CODEC = codec(TO_SERVER, Wire.TO_SERVER);
    public static final StreamCodec<ByteBuf, SeatPayload> TO_CLIENT_CODEC = codec(TO_CLIENT, Wire.TO_CLIENT);

    private static StreamCodec<ByteBuf, SeatPayload> codec(PayloadType<SeatPayload> type, Wire direction) {
        return StreamCodec.of(
            (buf, payload) -> direction.text().encode(buf, payload.json()),
            buf -> new SeatPayload(type, direction.text().decode(buf)));
    }

    public static PayloadType<SeatPayload> typeOf(Wire direction) {
        return direction == Wire.TO_SERVER ? TO_SERVER : TO_CLIENT;
    }

    public static StreamCodec<ByteBuf, SeatPayload> codecOf(Wire direction) {
        return direction == Wire.TO_SERVER ? TO_SERVER_CODEC : TO_CLIENT_CODEC;
    }

    public static SeatPayload frame(Wire direction, RpcMessage message) throws IOException {
        SeatPayload payload = new SeatPayload(typeOf(direction), message.encode());
        int size = Wire.size(codecOf(direction), payload, Unpooled::buffer);
        if (!direction.carries(size)) {
            throw new MessageTooBig(
                direction.tooBigMessage("This message", size)
                    + ", so it was not sent. Ask for less of it at a time.");
        }
        return payload;
    }

    public RpcMessage message() throws RpcException {
        return RpcMessage.decode(json);
    }

    @Override
    public PayloadType<SeatPayload> type() {
        return type;
    }

    public static void handle(SeatPayload p) {
        ClientPayloadSink.seat.accept(p);
    }
}
