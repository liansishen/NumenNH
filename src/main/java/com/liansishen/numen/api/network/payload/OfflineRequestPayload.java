package com.liansishen.numen.api.network.payload;

import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.entity.Companions;

import io.netty.buffer.ByteBuf;

public record OfflineRequestPayload(UUID uuid) implements Payload {

    public static final PayloadType<OfflineRequestPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "offline_request"));

    public static final StreamCodec<ByteBuf, OfflineRequestPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> PacketBuf.writeUUID(buf, p.uuid()),
        buf -> new OfflineRequestPayload(PacketBuf.readUUID(buf)));

    @Override
    public PayloadType<OfflineRequestPayload> type() {
        return TYPE;
    }

    public static void handle(OfflineRequestPayload p, EntityPlayerMP owner) {
        MinecraftServer server = owner.mcServer;
        if (server == null || p.uuid() == null) {
            return;
        }
        if (!Companions.owns(server, owner.getUniqueID(), p.uuid())) {
            return;
        }
        Companions.offline(server, List.of(p.uuid()));
    }
}
