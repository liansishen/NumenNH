package com.liansishen.numen.api.network.payload;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.ClientPayloadSink;
import com.liansishen.numen.api.network.Wire;

import io.netty.buffer.ByteBuf;

public record LibraryPayload(String kind, String entries, String problem, long request)
    implements Payload, Wire.Fragmentable {

    public LibraryPayload(String kind, String entries, String problem) {
        this(kind, entries, problem, 0);
    }

    public static final PayloadType<LibraryPayload> TYPE = new PayloadType<>(new ResourceLocation(Constants.MOD_ID, "library"));

    public static final StreamCodec<ByteBuf, LibraryPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            Wire.TO_CLIENT.text().encode(buf, p.kind());
            Wire.TO_CLIENT.text().encode(buf, p.entries());
            Wire.TO_CLIENT.text().encode(buf, p.problem());
            PacketBuf.writeVarLong(buf, p.request());
        },
        buf -> new LibraryPayload(
            Wire.TO_CLIENT.text().decode(buf),
            Wire.TO_CLIENT.text().decode(buf),
            Wire.TO_CLIENT.text().decode(buf),
            PacketBuf.readVarLong(buf)));

    @Override
    public PayloadType<LibraryPayload> type() {
        return TYPE;
    }

    public static void handle(LibraryPayload p) {
        ClientPayloadSink.library.accept(p);
    }
}
