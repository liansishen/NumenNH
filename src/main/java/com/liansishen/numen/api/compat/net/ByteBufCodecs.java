package com.liansishen.numen.api.compat.net;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.compat.BlockPos;

import io.netty.buffer.ByteBuf;

/**
 * 常用 {@link StreamCodec} 常量与组合器，替代 1.20.5+ {@code ByteBufCodecs}。
 */
public final class ByteBufCodecs {

    public static final StreamCodec<ByteBuf, Integer> VAR_INT = StreamCodec.of(PacketBuf::writeVarInt,
        PacketBuf::readVarInt);
    public static final StreamCodec<ByteBuf, Long> VAR_LONG = StreamCodec.of(PacketBuf::writeVarLong,
        PacketBuf::readVarLong);
    public static final StreamCodec<ByteBuf, Boolean> BOOL = StreamCodec.of(ByteBuf::writeBoolean,
        ByteBuf::readBoolean);
    public static final StreamCodec<ByteBuf, Integer> INT = StreamCodec.of(ByteBuf::writeInt, ByteBuf::readInt);
    public static final StreamCodec<ByteBuf, Float> FLOAT = StreamCodec.of(ByteBuf::writeFloat, ByteBuf::readFloat);
    public static final StreamCodec<ByteBuf, Double> DOUBLE = StreamCodec.of(ByteBuf::writeDouble, ByteBuf::readDouble);
    public static final StreamCodec<ByteBuf, String> STRING_UTF8 = stringUtf8(32767);
    public static final StreamCodec<ByteBuf, java.util.UUID> UUID = StreamCodec.of(PacketBuf::writeUUID,
        PacketBuf::readUUID);
    public static final StreamCodec<ByteBuf, ResourceLocation> RESOURCE_LOCATION = StreamCodec
        .of(PacketBuf::writeResourceLocation, PacketBuf::readResourceLocation);
    public static final StreamCodec<ByteBuf, BlockPos> BLOCK_POS = StreamCodec.of(PacketBuf::writeBlockPos,
        PacketBuf::readBlockPos);

    private ByteBufCodecs() {}

    public static StreamCodec<ByteBuf, String> stringUtf8(int maxChars) {
        return StreamCodec.of((buf, val) -> PacketBuf.writeUtf(buf, val, maxChars), buf -> PacketBuf.readUtf(buf, maxChars));
    }

    public static StreamCodec<ByteBuf, byte[]> byteArray(int maxBytes) {
        return StreamCodec.of((buf, val) -> PacketBuf.writeByteArray(buf, val), buf -> PacketBuf.readByteArray(buf, maxBytes));
    }

    public static <B extends ByteBuf, T> StreamCodec<B, Optional<T>> optional(StreamCodec<? super B, T> inner) {
        return StreamCodec.of((buf, opt) -> {
            if (opt.isPresent()) {
                buf.writeBoolean(true);
                inner.encode(buf, opt.get());
            } else {
                buf.writeBoolean(false);
            }
        }, buf -> buf.readBoolean() ? Optional.of(inner.decode(buf)) : Optional.empty());
    }

    public static <B extends ByteBuf, T> StreamCodec<B, List<T>> list(StreamCodec<? super B, T> element) {
        return StreamCodec.of((buf, list) -> {
            PacketBuf.writeVarInt(buf, list.size());
            for (T item : list) {
                element.encode(buf, item);
            }
        }, buf -> {
            int size = PacketBuf.readVarInt(buf);
            if (size < 0) {
                throw new io.netty.handler.codec.DecoderException("Negative list size: " + size);
            }
            List<T> out = new ArrayList<>(Math.min(size, 64));
            for (int i = 0; i < size; i++) {
                out.add(element.decode(buf));
            }
            return out;
        });
    }

    public static <B extends ByteBuf, T> StreamCodec<B, Set<T>> set(StreamCodec<? super B, T> element) {
        return StreamCodec.of((buf, set) -> {
            PacketBuf.writeVarInt(buf, set.size());
            for (T item : set) {
                element.encode(buf, item);
            }
        }, buf -> {
            int size = PacketBuf.readVarInt(buf);
            if (size < 0) {
                throw new io.netty.handler.codec.DecoderException("Negative set size: " + size);
            }
            Set<T> out = new LinkedHashSet<>(Math.min(size, 64));
            for (int i = 0; i < size; i++) {
                out.add(element.decode(buf));
            }
            return out;
        });
    }
}
