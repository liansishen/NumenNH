package com.liansishen.numen.api.network.payload;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.network.NumenNetwork;

import io.netty.buffer.ByteBuf;

public record LocateNumenPayload(List<UUID> entityUuids) implements Payload {

    public static final int MAX_UUIDS = 16;

    public static final PayloadType<LocateNumenPayload> TYPE = new PayloadType<>(new ResourceLocation(Constants.MOD_ID, "locate_numen"));

    public static final StreamCodec<ByteBuf, LocateNumenPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            PacketBuf.writeVarInt(buf, p.entityUuids().size());
            for (UUID uuid : p.entityUuids()) {
                PacketBuf.writeUUID(buf, uuid);
            }
        },
        buf -> {
            int count = Math.min(MAX_UUIDS, PacketBuf.readVarInt(buf));
            List<UUID> ids = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                ids.add(PacketBuf.readUUID(buf));
            }
            return new LocateNumenPayload(ids);
        });

    @Override
    public PayloadType<LocateNumenPayload> type() {
        return TYPE;
    }

    public static void handle(LocateNumenPayload p, EntityPlayerMP player) {
        List<NumenLocationsPayload.Snapshot> out = new ArrayList<>(p.entityUuids().size());
        CompanionRegistry registry = CompanionRegistry.get(player.mcServer);
        for (UUID uuid : p.entityUuids()) {
            NumenPlayer numen = NumenPlayer.findByUuid(player.mcServer, uuid);
            if (numen != null && numen.isOwnedByPlayer(player.getUniqueID())) {
                out.add(NumenLocationsPayload.Snapshot.live(
                    uuid,
                    numen.posX,
                    numen.posY,
                    numen.posZ,
                    McRegistries.dimensionKey(numen.worldObj),
                    numen.getHealth(),
                    numen.getMaxHealth()));
                continue;
            }
            CompanionRegistry.Entry entry = registry.find(uuid);
            if (numen == null && entry != null && entry.owner().equals(player.getUniqueID())) {
                BlockPos pos = entry.pos();
                out.add(NumenLocationsPayload.Snapshot.lastSeen(uuid, pos.x(), pos.y(), pos.z(), entry.dimension()));
                continue;
            }
            out.add(NumenLocationsPayload.Snapshot.notFound(uuid));
        }
        NumenNetwork.sendToPlayer(player, new NumenLocationsPayload(out));
    }
}
