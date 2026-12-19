package com.dwinovo.numen.api.network.payload;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ResourceLocation;

import com.dwinovo.numen.api.Constants;
import com.dwinovo.numen.api.compat.net.ByteBufCodecs;
import com.dwinovo.numen.api.compat.net.Payload;
import com.dwinovo.numen.api.compat.net.PayloadType;
import com.dwinovo.numen.api.compat.net.StreamCodec;
import com.dwinovo.numen.api.owner.Presence;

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
        // 节点 1.1 先直接驱动 Presence 三态机；完整 Replies 与提示文案在节点 1.3 接入。
        if (!Presence.reported(player.getUniqueID(), p.protocol())) {
            player.playerNetServerHandler
                .kickPlayerFromServer("Numen protocol mismatch: client=" + p.protocol() + ", server=" + Presence.PROTOCOL);
        }
    }
}
