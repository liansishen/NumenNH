package com.liansishen.numen.api.network;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.payload.FragmentPayload;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;

/**
 * 载荷分片切片与收件箱重组（与上游协议完全一致）。
 */
public final class Fragments {

    static final int HEADER_BYTES = 128;

    private static final AtomicInteger NEXT_ID = new AtomicInteger();

    private Fragments() {}

    public static int chunkBytes(Wire direction) {
        return direction.bytes() - HEADER_BYTES;
    }

    static int maxCount(Wire direction) {
        return (Wire.MESSAGE_BYTES + chunkBytes(direction) - 1) / chunkBytes(direction);
    }

    public static <B extends ByteBuf, T extends Payload> List<Payload> packets(Wire direction,
        StreamCodec<? super B, T> codec, T payload, Supplier<B> buffers) {
        if (!(payload instanceof Wire.Fragmentable)) {
            return List.of(direction.fit(codec, payload, buffers));
        }
        byte[] encoded = encode(codec, payload, buffers);
        if (direction.holds(encoded.length)) {
            return List.of(payload);
        }
        return split(direction, NEXT_ID.getAndIncrement(), payload.type().id(), encoded);
    }

    static List<Payload> split(Wire direction, int id, ResourceLocation kind, byte[] encoded) {
        if (!direction.carries(encoded.length)) {
            throw new IllegalStateException(
                kind + " came to " + encoded.length + " bytes, over the " + Wire.MESSAGE_BYTES
                    + " bytes one message " + direction + " carries; whoever sends it checks Wire.carries first");
        }
        int chunk = chunkBytes(direction);
        int count = (encoded.length + chunk - 1) / chunk;
        List<Payload> out = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            byte[] piece = Arrays.copyOfRange(encoded, index * chunk, Math.min(encoded.length, (index + 1) * chunk));
            out.add(
                new FragmentPayload(
                    FragmentPayload.typeOf(direction),
                    id,
                    index,
                    count,
                    index == 0 ? Optional.of(kind) : Optional.empty(),
                    piece));
        }
        return out;
    }

    public static <T extends Payload> T crossed(Wire direction, StreamCodec<ByteBuf, T> codec, T payload) {
        Inbox inbox = new Inbox(direction);
        for (Payload packet : packets(direction, codec, payload, Unpooled::buffer)) {
            if (!(packet instanceof FragmentPayload fragment)) {
                @SuppressWarnings("unchecked")
                T single = (T) packet;
                return decode(codec, encode(codec, single, Unpooled::buffer));
            }
            FragmentPayload arrived = decode(
                FragmentPayload.codecOf(direction),
                encode(FragmentPayload.codecOf(direction), fragment, Unpooled::buffer));
            switch (inbox.accept(arrived)) {
                case Complete whole -> {
                    return decode(codec, whole.bytes());
                }
                case Rejected rejected -> throw new IllegalStateException(rejected.why());
                case Pending pending -> {}
            }
        }
        throw new IllegalStateException(payload.type().id() + " was cut into fragments that never completed");
    }

    private static <B extends ByteBuf, T> byte[] encode(StreamCodec<? super B, T> codec, T payload,
        Supplier<B> buffers) {
        B buf = buffers.get();
        try {
            codec.encode(buf, payload);
            return PacketBuf.toByteArray(buf);
        } finally {
            buf.release();
        }
    }

    public static <T> T decode(StreamCodec<? super ByteBuf, T> codec, byte[] bytes) {
        ByteBuf buf = Unpooled.wrappedBuffer(bytes);
        try {
            T payload = codec.decode(buf);
            if (buf.isReadable()) {
                throw new DecoderException("a fragmented message had " + buf.readableBytes() + " bytes left over");
            }
            return payload;
        } finally {
            buf.release();
        }
    }

    public sealed interface Outcome permits Pending, Complete, Rejected {}

    public record Pending() implements Outcome {}

    public record Complete(ResourceLocation kind, byte[] bytes) implements Outcome {}

    public record Rejected(String why) implements Outcome {}

    public static final class Inbox {

        private static final class Assembly {

            final ResourceLocation kind;
            final int count;
            final List<byte[]> chunks = new ArrayList<>();
            int bytes;

            Assembly(ResourceLocation kind, int count) {
                this.kind = kind;
                this.count = count;
            }
        }

        private final Wire direction;
        private final Map<Integer, Assembly> assembling = new HashMap<>();

        public Inbox(Wire direction) {
            this.direction = direction;
        }

        public Wire direction() {
            return this.direction;
        }

        public synchronized int assembling() {
            return this.assembling.size();
        }

        public synchronized void clear() {
            this.assembling.clear();
        }

        public synchronized Outcome accept(FragmentPayload fragment) {
            int chunk = chunkBytes(this.direction);
            int id = fragment.id();
            int size = fragment.chunk().length;
            if (fragment.count() < 1 || fragment.count() > maxCount(this.direction) || fragment.index() < 0
                || fragment.index() >= fragment.count() || size < 1 || size > chunk) {
                this.assembling.remove(id);
                return new Rejected(
                    "message " + id + " has a fragment " + fragment.index() + " of " + fragment.count()
                        + " that is not one");
            }
            boolean last = fragment.index() == fragment.count() - 1;
            if (!last && size != chunk) {
                this.assembling.remove(id);
                return new Rejected(
                    "message " + id + " has fragment " + fragment.index() + " of " + size + " bytes that is not full ("
                        + chunk + ")");
            }
            Assembly message;
            if (fragment.index() == 0) {
                if (this.assembling.containsKey(id)) {
                    this.assembling.remove(id);
                    return new Rejected("message " + id + " started again before it was complete");
                }
                if (this.assembling.size() >= Wire.ASSEMBLING) {
                    return new Rejected(
                        "message " + id + " would be the " + (this.assembling.size() + 1)
                            + "th being assembled on this connection, over " + Wire.ASSEMBLING);
                }
                message = new Assembly(fragment.inner().orElseThrow(), fragment.count());
                this.assembling.put(id, message);
            } else {
                message = this.assembling.get(id);
                if (message == null) {
                    return new Pending();
                }
                if (fragment.index() != message.chunks.size() || fragment.count() != message.count) {
                    this.assembling.remove(id);
                    return new Rejected(
                        "message " + id + " got fragment " + fragment.index() + " of " + fragment.count() + " after "
                            + message.chunks.size() + " of " + message.count);
                }
            }
            if ((long) message.bytes + size > Wire.MESSAGE_BYTES) {
                this.assembling.remove(id);
                return new Rejected("message " + id + " is over " + Wire.MESSAGE_BYTES + " bytes");
            }
            message.chunks.add(fragment.chunk());
            message.bytes += size;
            if (message.chunks.size() < message.count) {
                return new Pending();
            }
            this.assembling.remove(id);
            byte[] whole = new byte[message.bytes];
            int at = 0;
            for (byte[] piece : message.chunks) {
                System.arraycopy(piece, 0, whole, at, piece.length);
                at += piece.length;
            }
            return new Complete(message.kind, whole);
        }
    }
}
