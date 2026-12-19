package com.dwinovo.numen.api.network.payload;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ResourceLocation;

import com.dwinovo.numen.api.Constants;
import com.dwinovo.numen.api.compat.net.PacketBuf;
import com.dwinovo.numen.api.compat.net.Payload;
import com.dwinovo.numen.api.compat.net.PayloadType;
import com.dwinovo.numen.api.compat.net.StreamCodec;
import com.dwinovo.numen.api.entity.Companions;
import com.dwinovo.numen.api.entity.SummonSetup;
import com.dwinovo.numen.api.network.Wire;

import io.netty.buffer.ByteBuf;

public record SummonRequestPayload(String name, SummonSetup setup) implements Payload, Wire.Fragmentable {

    public static final int MAX_NAME = 16;

    public static final PayloadType<SummonRequestPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "summon_request"));

    public static final StreamCodec<ByteBuf, SummonRequestPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            PacketBuf.writeUtf(buf, p.name(), MAX_NAME);
            SummonSetup.STREAM_CODEC.encode(buf, p.setup());
        },
        buf -> new SummonRequestPayload(
            PacketBuf.readUtf(buf, MAX_NAME),
            SummonSetup.STREAM_CODEC.decode(buf)));

    @Override
    public PayloadType<SummonRequestPayload> type() {
        return TYPE;
    }

    public static void handle(SummonRequestPayload p, EntityPlayerMP owner) {
        Companions.Summoned summoned = Companions.summonFor(owner, p.name() == null ? "" : p.name().trim(), p.setup());
        if (summoned.problem() != null) {
            owner.addChatMessage(summoned.problem());
        }
    }
}
