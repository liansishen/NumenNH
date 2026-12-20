package com.liansishen.numen.api.network.payload;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.permission.ConsentAnswer;
import com.liansishen.numen.api.permission.ConsentDesk;

import io.netty.buffer.ByteBuf;

public record ConsentReplyPayload(UUID companion, long id, ConsentAnswer.Decision decision, String note)
    implements Payload {

    public static final int MAX_NOTE_LENGTH = 512;

    public static final PayloadType<ConsentReplyPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "consent_reply"));

    public static final StreamCodec<ByteBuf, ConsentReplyPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            PacketBuf.writeUUID(buf, p.companion());
            PacketBuf.writeVarLong(buf, p.id());
            PacketBuf.writeVarInt(buf, p.decision().ordinal());
            PacketBuf.writeUtf(buf, p.note(), MAX_NOTE_LENGTH);
        },
        buf -> new ConsentReplyPayload(
            PacketBuf.readUUID(buf),
            PacketBuf.readVarLong(buf),
            ConsentAnswer.Decision.values()[PacketBuf.readVarInt(buf)],
            PacketBuf.readUtf(buf, MAX_NOTE_LENGTH)));

    @Override
    public PayloadType<ConsentReplyPayload> type() {
        return TYPE;
    }

    public static void handle(ConsentReplyPayload p, EntityPlayerMP player) {
        NumenPlayer companion = NumenPlayer.findByUuid(player.mcServer, p.companion());
        if (companion == null) {
            Constants.LOG.debug("[numen-net] consent_reply for unknown companion {}", p.companion());
            return;
        }
        switch (ConsentDesk.reply(player, companion, p.id(), p.decision(), p.note())) {
            case NOT_OWNER -> Constants.LOG.warn(
                "[numen-net] ✗ consent_reply rejected from {}: not the owner",
                player.getCommandSenderName());
            case NOT_PENDING -> Constants.LOG.info(
                "[numen-net] consent_reply #{} for {} no longer pending",
                p.id(),
                p.companion());
            case ANSWERED -> {}
        }
    }
}
