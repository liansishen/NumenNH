package com.dwinovo.numen.api.network.payload;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ResourceLocation;

import com.dwinovo.numen.api.Constants;
import com.dwinovo.numen.api.compat.net.ByteBufCodecs;
import com.dwinovo.numen.api.compat.net.Payload;
import com.dwinovo.numen.api.compat.net.PayloadType;
import com.dwinovo.numen.api.compat.net.StreamCodec;
import com.dwinovo.numen.api.owner.Replies;

import io.netty.buffer.ByteBuf;

public record HelloPayload(int protocol) implements Payload {

    public static final PayloadType<HelloPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "hello"));

    public static final StreamCodec<ByteBuf, HelloPayload> STREAM_CODEC = StreamCodec
        .composite(ByteBufCodecs.VAR_INT, HelloPayload::protocol, HelloPayload::new);

    @Override
    public PayloadType<? extends Payload> type() {
        return TYPE;
    }

    public static void handle(HelloPayload p, EntityPlayerMP player) {
        Replies.reported(player, p.protocol());
    }
}
