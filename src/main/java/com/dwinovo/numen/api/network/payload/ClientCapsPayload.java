package com.dwinovo.numen.api.network.payload;

import java.util.List;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ResourceLocation;

import com.dwinovo.numen.api.Constants;
import com.dwinovo.numen.api.compat.net.ByteBufCodecs;
import com.dwinovo.numen.api.compat.net.Payload;
import com.dwinovo.numen.api.compat.net.PayloadType;
import com.dwinovo.numen.api.compat.net.StreamCodec;
import com.dwinovo.numen.api.network.NumenNetwork;
import com.dwinovo.numen.api.owner.Presence;

import io.netty.buffer.ByteBuf;

public record ClientCapsPayload(List<String> provided) implements Payload {

    public static final PayloadType<ClientCapsPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "client_caps"));

    public static final StreamCodec<ByteBuf, ClientCapsPayload> STREAM_CODEC = StreamCodec
        .composite(ByteBufCodecs.list(ByteBufCodecs.STRING_UTF8), ClientCapsPayload::provided, ClientCapsPayload::new);

    @Override
    public PayloadType<? extends Payload> type() {
        return TYPE;
    }

    public static void handle(ClientCapsPayload p, EntityPlayerMP player) {
        if (Presence.ready(player.getUniqueID(), Set.copyOf(p.provided()))) {
            NumenNetwork.sendToPlayer(player, new HelloAckPayload());
        }
    }
}
