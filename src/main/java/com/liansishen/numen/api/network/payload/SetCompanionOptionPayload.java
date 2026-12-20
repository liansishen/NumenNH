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
import com.liansishen.numen.api.entity.CompanionOptions;
import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.entity.Companions;
import com.liansishen.numen.api.network.Wire;

import io.netty.buffer.ByteBuf;

public record SetCompanionOptionPayload(UUID uuid, String option, String choice) implements Payload {

    public static final PayloadType<SetCompanionOptionPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "set_companion_option"));

    public static final StreamCodec<ByteBuf, SetCompanionOptionPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            PacketBuf.writeUUID(buf, p.uuid());
            Wire.TO_SERVER.text().encode(buf, p.option());
            Wire.TO_SERVER.text().encode(buf, p.choice());
        },
        buf -> new SetCompanionOptionPayload(
            PacketBuf.readUUID(buf),
            Wire.TO_SERVER.text().decode(buf),
            Wire.TO_SERVER.text().decode(buf)));

    @Override
    public PayloadType<SetCompanionOptionPayload> type() {
        return TYPE;
    }

    public static void handle(SetCompanionOptionPayload p, EntityPlayerMP owner) {
        MinecraftServer server = owner.mcServer;
        if (server == null || p.uuid() == null) {
            return;
        }
        CompanionRegistry.Entry entry = CompanionRegistry.get(server).find(p.uuid());
        if (entry == null || !entry.owner().equals(owner.getUniqueID())) {
            return;
        }
        if (CompanionOptions.set(server, p.uuid(), p.option(), p.choice())) {
            Companions.syncRosterToOwner(server, owner);
        }
    }
}
