package com.liansishen.numen.api.network.payload;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.ClientPayloadSink;

import io.netty.buffer.ByteBuf;

public record ClientUiActionPayload(Action action) implements Payload {

    public enum Action {
        OPEN_SETTINGS,
        DEBUG_TEXT_ON,
        DEBUG_TEXT_OFF
    }

    public static final PayloadType<ClientUiActionPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "client_ui_action"));

    public static final StreamCodec<ByteBuf, ClientUiActionPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> PacketBuf.writeVarInt(buf, p.action().ordinal()),
        buf -> new ClientUiActionPayload(Action.values()[PacketBuf.readVarInt(buf)]));

    @Override
    public PayloadType<ClientUiActionPayload> type() {
        return TYPE;
    }

    public static void handle(ClientUiActionPayload p) {
        ClientPayloadSink.uiAction.accept(p);
    }
}
