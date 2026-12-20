package com.liansishen.numen.api.network;

import java.util.function.Predicate;
import java.util.function.Supplier;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.StreamCodec;

import io.netty.buffer.ByteBuf;

/**
 * 1.7.10 安全线与整条消息上限配置。
 * 1.7.10 的 C17/S3F 自定义载荷长度字段为 signed short（上限 32,767），此处双方向均收紧到 30,000 字节以留出信封头余量。
 */
public enum Wire {

    TO_CLIENT(Wire.TO_CLIENT_PACKET, "your client"),
    TO_SERVER(Wire.TO_SERVER_PACKET, "the server");

    public static final int TO_CLIENT_PACKET = 30_000;
    public static final int TO_SERVER_PACKET = 30_000;
    public static final int MESSAGE_BYTES = 8 << 20;
    public static final int ASSEMBLING = 8;
    public static final int UPLINK_BYTES_PER_SECOND = 3 << 20;
    public static final int FRAME_BYTES = (1 << 21) - 1;

    private static final int UNCAPPED = Integer.MAX_VALUE / 3;

    private final int bytes;
    private final String to;
    private final StreamCodec<ByteBuf, String> text;

    Wire(int bytes, String to) {
        this.bytes = bytes;
        this.to = to;
        this.text = StreamCodec.of(
            (buf, value) -> PacketBuf.writeUtf(buf, value, UNCAPPED),
            buf -> PacketBuf.readUtf(buf, MESSAGE_BYTES));
    }

    public int bytes() {
        return this.bytes;
    }

    public StreamCodec<ByteBuf, String> text() {
        return this.text;
    }

    public String tooBigMessage(String what, int size) {
        return what + " came to " + size + " bytes, more than the " + MESSAGE_BYTES + " bytes one message to "
            + this.to + " can carry";
    }

    public boolean holds(int size) {
        return size <= this.bytes;
    }

    public boolean carries(int size) {
        return size <= MESSAGE_BYTES;
    }

    public static <B extends ByteBuf, T> int size(StreamCodec<? super B, T> codec, T payload, Supplier<B> buffers) {
        B buf = buffers.get();
        try {
            codec.encode(buf, payload);
            return buf.readableBytes();
        } finally {
            buf.release();
        }
    }

    public <B extends ByteBuf, T extends Payload> T fit(StreamCodec<? super B, T> codec, T payload,
        Supplier<B> buffers) {
        int size = size(codec, payload, buffers);
        if (holds(size)) {
            return payload;
        }
        if (!(payload instanceof Oversized<?> oversized)) {
            throw new IllegalStateException(
                payload.type().id() + " came to " + size + " bytes, over the " + this.bytes + " bytes one payload "
                    + name() + " carries; its content is bounded, so whatever filled it is wrong");
        }
        @SuppressWarnings("unchecked")
        T shrunk = ((Oversized<T>) oversized).shrunk(p -> holds(size(codec, p, buffers)), size, this.bytes);
        int after = size(codec, shrunk, buffers);
        if (!holds(after)) {
            throw new IllegalStateException(
                payload.type().id() + " shrunk from " + size + " to " + after + " bytes, still over the " + this.bytes
                    + " bytes one payload " + name() + " carries");
        }
        Constants.LOG.warn(
            "[numen-net] {} came to {} bytes, over the {} bytes one payload {} carries; sent its shrunk form ({} bytes)",
            payload.type().id(),
            size,
            this.bytes,
            name(),
            after);
        return shrunk;
    }

    public interface Fragmentable {}

    public interface Oversized<P extends Payload> {

        P shrunk(Predicate<P> fits, int bytes, int budget);
    }
}
