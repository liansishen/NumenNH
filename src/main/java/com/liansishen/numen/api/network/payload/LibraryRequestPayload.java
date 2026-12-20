package com.liansishen.numen.api.network.payload;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.Wire;
import com.liansishen.numen.api.owner.Replies;

import io.netty.buffer.ByteBuf;

public record LibraryRequestPayload(String kind, String op, String json, long request)
    implements Payload, Wire.Fragmentable {

    public LibraryRequestPayload(String kind, String op, String json) {
        this(kind, op, json, 0);
    }

    public static final PayloadType<LibraryRequestPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "library_request"));

    public static final StreamCodec<ByteBuf, LibraryRequestPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            Wire.TO_SERVER.text().encode(buf, p.kind());
            Wire.TO_SERVER.text().encode(buf, p.op());
            Wire.TO_SERVER.text().encode(buf, p.json());
            PacketBuf.writeVarLong(buf, p.request());
        },
        buf -> new LibraryRequestPayload(
            Wire.TO_SERVER.text().decode(buf),
            Wire.TO_SERVER.text().decode(buf),
            Wire.TO_SERVER.text().decode(buf),
            PacketBuf.readVarLong(buf)));

    @Override
    public PayloadType<LibraryRequestPayload> type() {
        return TYPE;
    }

    public static void handle(LibraryRequestPayload p, EntityPlayerMP player) {
        Replies.library(player, p.kind(), p.op(), p.json(), p.request());
    }
}
