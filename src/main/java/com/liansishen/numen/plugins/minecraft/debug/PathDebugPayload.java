package com.liansishen.numen.plugins.minecraft.debug;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.compat.net.ByteBufCodecs;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.plugins.minecraft.Constants;

import io.netty.buffer.ByteBuf;

/**
 * 服务端 → 客户端：同伴寻路调试快照载荷（1.7.10 单信封网络传输）。
 */
public record PathDebugPayload(
    UUID companionId,
    List<Long> currentPath,
    List<Long> nextPath,
    List<Long> bestPath,
    List<Long> toBreak,
    List<Long> toPlace,
    List<Long> toWalkInto,
    List<Long> goalBoxes,
    List<Long> goalColumns) implements Payload {

    public static final PayloadType<PathDebugPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "path_debug"));

    private static final StreamCodec<ByteBuf, List<Long>> LONGS = ByteBufCodecs.list(
        StreamCodec.of(ByteBuf::writeLong, ByteBuf::readLong));

    public static final StreamCodec<ByteBuf, PathDebugPayload> STREAM_CODEC = StreamCodec.of(
        PathDebugPayload::write,
        PathDebugPayload::read);

    private static void write(ByteBuf buf, PathDebugPayload p) {
        PacketBuf.writeUUID(buf, p.companionId);
        LONGS.encode(buf, p.currentPath);
        LONGS.encode(buf, p.nextPath);
        LONGS.encode(buf, p.bestPath);
        LONGS.encode(buf, p.toBreak);
        LONGS.encode(buf, p.toPlace);
        LONGS.encode(buf, p.toWalkInto);
        LONGS.encode(buf, p.goalBoxes);
        LONGS.encode(buf, p.goalColumns);
    }

    private static PathDebugPayload read(ByteBuf buf) {
        return new PathDebugPayload(
            PacketBuf.readUUID(buf),
            LONGS.decode(buf),
            LONGS.decode(buf),
            LONGS.decode(buf),
            LONGS.decode(buf),
            LONGS.decode(buf),
            LONGS.decode(buf),
            LONGS.decode(buf),
            LONGS.decode(buf));
    }

    @Override
    public PayloadType<? extends Payload> type() {
        return TYPE;
    }

    public static volatile Consumer<PathDebugPayload> onClient = p -> {};

    public static void handle(PathDebugPayload payload) {
        onClient.accept(payload);
    }
}
