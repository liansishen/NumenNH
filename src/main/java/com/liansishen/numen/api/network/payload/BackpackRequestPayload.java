package com.liansishen.numen.api.network.payload;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.entity.Backpacks;
import com.liansishen.numen.api.entity.NumenPlayer;

import io.netty.buffer.ByteBuf;

public record BackpackRequestPayload(UUID uuid) implements Payload {

    public static final PayloadType<BackpackRequestPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "backpack_request"));

    public static final StreamCodec<ByteBuf, BackpackRequestPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> PacketBuf.writeUUID(buf, p.uuid()),
        buf -> new BackpackRequestPayload(PacketBuf.readUUID(buf)));

    @Override
    public PayloadType<BackpackRequestPayload> type() {
        return TYPE;
    }

    public static void handle(BackpackRequestPayload p, EntityPlayerMP owner) {
        NumenPlayer her = NumenPlayer.findByUuid(owner.mcServer, p.uuid());
        if (her == null || !her.isOwnedByPlayer(owner.getUniqueID())) {
            return;
        }
        Backpacks.open(owner, her);
    }
}
