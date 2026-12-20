package com.liansishen.numen.api.compat.net;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.compat.BlockPos;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;

/**
 * 1.7.10 网络字节缓冲读写助手，统一实现 VarInt/VarLong/UTF-8/byte[]/UUID/ResourceLocation/BlockPos/ItemStack。
 */
public final class PacketBuf {

    public static final int MAX_VARINT_BYTES = 5;
    public static final int MAX_VARLONG_BYTES = 10;

    private PacketBuf() {}

    public static void writeVarInt(ByteBuf buf, int value) {
        while ((value & -128) != 0) {
            buf.writeByte(value & 127 | 128);
            value >>>= 7;
        }
        buf.writeByte(value);
    }

    public static int readVarInt(ByteBuf buf) {
        int result = 0;
        int bytes = 0;
        byte b;
        do {
            b = buf.readByte();
            result |= (b & 127) << (bytes++ * 7);
            if (bytes > MAX_VARINT_BYTES) {
                throw new DecoderException("VarInt too big");
            }
        } while ((b & 128) == 128);
        return result;
    }

    public static void writeVarLong(ByteBuf buf, long value) {
        while ((value & -128L) != 0L) {
            buf.writeByte((int) (value & 127L) | 128);
            value >>>= 7;
        }
        buf.writeByte((int) value);
    }

    public static long readVarLong(ByteBuf buf) {
        long result = 0L;
        int bytes = 0;
        byte b;
        do {
            b = buf.readByte();
            result |= (long) (b & 127) << (bytes++ * 7);
            if (bytes > MAX_VARLONG_BYTES) {
                throw new DecoderException("VarLong too big");
            }
        } while ((b & 128) == 128);
        return result;
    }

    public static void writeUtf(ByteBuf buf, String value, int maxChars) {
        String s = value == null ? "" : value;
        if (s.length() > maxChars) {
            throw new EncoderException("String too big (was " + s.length() + " characters, max " + maxChars + ")");
        }
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        int maxBytes = maxUtf8Bytes(maxChars);
        if (bytes.length > maxBytes) {
            throw new EncoderException("String too big (was " + bytes.length + " bytes encoded, max " + maxBytes + ")");
        }
        writeVarInt(buf, bytes.length);
        buf.writeBytes(bytes);
    }

    public static String readUtf(ByteBuf buf, int maxChars) {
        int maxBytes = maxUtf8Bytes(maxChars);
        int length = readVarInt(buf);
        if (length > maxBytes) {
            throw new DecoderException(
                "The received encoded string buffer length is longer than maximum allowed (" + length + " > "
                    + maxBytes + ")");
        }
        if (length < 0) {
            throw new DecoderException("The received encoded string buffer length is less than zero!");
        }
        if (length > buf.readableBytes()) {
            throw new DecoderException(
                "Truncated UTF-8 string (expected " + length + " bytes, remaining " + buf.readableBytes() + ")");
        }
        byte[] bytes = new byte[length];
        buf.readBytes(bytes);
        String decoded = new String(bytes, StandardCharsets.UTF_8);
        if (decoded.length() > maxChars) {
            throw new DecoderException(
                "The received string length is longer than maximum allowed (" + decoded.length() + " > " + maxChars
                    + ")");
        }
        return decoded;
    }

    public static void writeByteArray(ByteBuf buf, byte[] bytes) {
        byte[] data = bytes == null ? new byte[0] : bytes;
        writeVarInt(buf, data.length);
        buf.writeBytes(data);
    }

    public static byte[] readByteArray(ByteBuf buf, int maxBytes) {
        int length = readVarInt(buf);
        if (length < 0 || length > maxBytes) {
            throw new DecoderException("ByteArray length out of bounds: " + length + " (max " + maxBytes + ")");
        }
        if (length > buf.readableBytes()) {
            throw new DecoderException(
                "Truncated byte array (expected " + length + " bytes, remaining " + buf.readableBytes() + ")");
        }
        byte[] bytes = new byte[length];
        buf.readBytes(bytes);
        return bytes;
    }

    public static void writeUUID(ByteBuf buf, UUID uuid) {
        buf.writeLong(uuid.getMostSignificantBits());
        buf.writeLong(uuid.getLeastSignificantBits());
    }

    public static UUID readUUID(ByteBuf buf) {
        return new UUID(buf.readLong(), buf.readLong());
    }

    public static void writeResourceLocation(ByteBuf buf, ResourceLocation location) {
        writeUtf(buf, location.toString(), 32767);
    }

    public static ResourceLocation readResourceLocation(ByteBuf buf) {
        return new ResourceLocation(readUtf(buf, 32767));
    }

    public static void writeBlockPos(ByteBuf buf, BlockPos pos) {
        buf.writeLong(pos.asLong());
    }

    public static BlockPos readBlockPos(ByteBuf buf) {
        return BlockPos.of(buf.readLong());
    }

    public static void writeItemStack(ByteBuf buf, ItemStack stack) {
        PacketBuffer pb = buf instanceof PacketBuffer existing ? existing : new PacketBuffer(buf);
        try {
            pb.writeItemStackToBuffer(stack);
        } catch (IOException e) {
            throw new EncoderException("Failed to encode ItemStack", e);
        }
    }

    public static ItemStack readItemStack(ByteBuf buf) {
        PacketBuffer pb = buf instanceof PacketBuffer existing ? existing : new PacketBuffer(buf);
        try {
            return pb.readItemStackFromBuffer();
        } catch (IOException e) {
            throw new DecoderException("Failed to decode ItemStack", e);
        }
    }

    public static byte[] toByteArray(ByteBuf buf) {
        byte[] out = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), out);
        return out;
    }

    private static int maxUtf8Bytes(int maxChars) {
        long scaled = (long) maxChars * 3L;
        return scaled > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) scaled;
    }
}
