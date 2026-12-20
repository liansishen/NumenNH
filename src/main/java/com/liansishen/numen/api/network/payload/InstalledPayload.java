package com.liansishen.numen.api.network.payload;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;

import io.netty.buffer.ByteBuf;

public record InstalledPayload() implements Payload {

    public static final PayloadType<InstalledPayload> TYPE = new PayloadType<>(new ResourceLocation(Constants.MOD_ID, "installed"));

    public static final StreamCodec<ByteBuf, InstalledPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {},
        buf -> new InstalledPayload());

    @Override
    public PayloadType<InstalledPayload> type() {
        return TYPE;
    }
}
