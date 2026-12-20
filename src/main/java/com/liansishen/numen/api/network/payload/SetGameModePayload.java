package com.liansishen.numen.api.network.payload;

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
import com.liansishen.numen.api.entity.NumenPlayer;

import io.netty.buffer.ByteBuf;

public record SetGameModePayload(UUID uuid, boolean creative) implements Payload {

    public static final PayloadType<SetGameModePayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "set_game_mode"));

    public static final StreamCodec<ByteBuf, SetGameModePayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            PacketBuf.writeUUID(buf, p.uuid());
            buf.writeBoolean(p.creative());
        },
        buf -> new SetGameModePayload(PacketBuf.readUUID(buf), buf.readBoolean()));

    @Override
    public PayloadType<SetGameModePayload> type() {
        return TYPE;
    }

    public static void handle(SetGameModePayload p, EntityPlayerMP owner) {
        MinecraftServer server = owner.mcServer;
        if (server == null || p.uuid() == null) {
            return;
        }
        NumenPlayer body = NumenPlayer.findByUuid(server, p.uuid());
        if (body == null || !body.isOwnedByPlayer(owner.getUniqueID())) {
            return;
        }
        Companions.applyGameMode(owner, body, p.creative());
        Companions.syncRosterToOwner(server, owner);
    }
}
