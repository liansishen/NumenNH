package com.liansishen.numen.api.network.payload;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.entity.CompanionSpeech;
import com.liansishen.numen.api.entity.NumenPlayer;

import io.netty.buffer.ByteBuf;

public record SpeakingStatePayload(UUID entityUuid, boolean speaking) implements Payload {

    public static final PayloadType<SpeakingStatePayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "speaking_state"));

    public static final StreamCodec<ByteBuf, SpeakingStatePayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            PacketBuf.writeUUID(buf, p.entityUuid());
            buf.writeBoolean(p.speaking());
        },
        buf -> new SpeakingStatePayload(PacketBuf.readUUID(buf), buf.readBoolean()));

    @Override
    public PayloadType<SpeakingStatePayload> type() {
        return TYPE;
    }

    public static void handle(SpeakingStatePayload p, EntityPlayerMP sender) {
        NumenPlayer companion = NumenPlayer.findByUuid(sender.mcServer, p.entityUuid());
        if (companion == null || !companion.isOwnedByPlayer(sender.getUniqueID())) {
            return;
        }
        CompanionSpeech.setSpeaking(p.entityUuid(), p.speaking());
    }
}
