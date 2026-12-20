package com.liansishen.numen.api.scene;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.StreamCodec;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;

/**
 * 1.7.10 轻量场景协议：使用 {@code dimensionId}、{@code BlockState17(blockId, meta)}、群系 ID、TileEntity 压缩 NBT 与实体快照。
 * 与上游一致使用 Deflate({@code BEST_SPEED}) + Base64 编解码，且受 {@link #MAX_SIDE} 与 {@link #MAX_RAW_BYTES} 保护。
 */
public record Scene(int dimensionId, BlockPos min, int sizeX, int sizeY, int sizeZ,
    List<BlockState17> blocks, int[] cells, List<Integer> biomes, int[] columns,
    List<BlockEntry> blockEntities, List<EntityEntry> entities, int omitted, Viewpoint her, Focus focus,
    boolean partlyUnloaded) {

    public static final int MAX_ENTITIES = 256;
    private static final int MAX_SIDE = 2 * SceneRequest.MAX_RANGE + 1;
    private static final int MAX_RAW_BYTES = 32 << 20;
    private static final int MAX_NBT_BYTES = 2 << 20;

    public record BlockState17(String blockId, int meta) {}

    public record BlockEntry(BlockPos pos, NBTTagCompound tag) {}

    public record EntityEntry(String id, String name, String kind, double x, double y, double z,
        float yaw, float pitch, float headYaw, NBTTagCompound tag) {}

    public record Viewpoint(int entityId, double x, double y, double z, float yaw, float pitch) {}

    public sealed interface Focus {

        record None() implements Focus {}

        record OnEntity(int entityId) implements Focus {}

        record OnCell(BlockPos pos) implements Focus {}
    }

    public static final StreamCodec<ByteBuf, Scene> STREAM_CODEC = StreamCodec.of(Scene::write, Scene::read);

    public BlockState17 blockAt(BlockPos pos) {
        int x = pos.x() - min.x();
        int y = pos.y() - min.y();
        int z = pos.z() - min.z();
        if (x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ) {
            return blocks.get(0);
        }
        return blocks.get(cells[(y * sizeZ + z) * sizeX + x]);
    }

    private static void write(ByteBuf buf, Scene scene) {
        PacketBuf.writeVarInt(buf, scene.dimensionId);
        PacketBuf.writeBlockPos(buf, scene.min);
        PacketBuf.writeVarInt(buf, scene.sizeX);
        PacketBuf.writeVarInt(buf, scene.sizeY);
        PacketBuf.writeVarInt(buf, scene.sizeZ);
        PacketBuf.writeVarInt(buf, scene.blocks.size());
        for (BlockState17 state : scene.blocks) {
            PacketBuf.writeUtf(buf, state.blockId(), 256);
            PacketBuf.writeVarInt(buf, state.meta());
        }
        for (int index : scene.cells) {
            PacketBuf.writeVarInt(buf, index);
        }
        PacketBuf.writeVarInt(buf, scene.biomes.size());
        for (int biome : scene.biomes) {
            PacketBuf.writeVarInt(buf, biome);
        }
        for (int index : scene.columns) {
            PacketBuf.writeVarInt(buf, index);
        }
        PacketBuf.writeVarInt(buf, scene.blockEntities.size());
        for (BlockEntry entry : scene.blockEntities) {
            PacketBuf.writeBlockPos(buf, entry.pos());
            writeNbt(buf, entry.tag());
        }
        PacketBuf.writeVarInt(buf, scene.entities.size());
        for (EntityEntry entity : scene.entities) {
            PacketBuf.writeUtf(buf, entity.id(), 256);
            PacketBuf.writeUtf(buf, entity.name(), 256);
            PacketBuf.writeUtf(buf, entity.kind(), 256);
            buf.writeDouble(entity.x());
            buf.writeDouble(entity.y());
            buf.writeDouble(entity.z());
            buf.writeFloat(entity.yaw());
            buf.writeFloat(entity.pitch());
            buf.writeFloat(entity.headYaw());
            writeNbt(buf, entity.tag());
        }
        PacketBuf.writeVarInt(buf, scene.omitted);
        Viewpoint her = scene.her;
        PacketBuf.writeVarInt(buf, her.entityId());
        buf.writeDouble(her.x());
        buf.writeDouble(her.y());
        buf.writeDouble(her.z());
        buf.writeFloat(her.yaw());
        buf.writeFloat(her.pitch());
        if (scene.focus instanceof Focus.None) {
            buf.writeByte(0);
        } else if (scene.focus instanceof Focus.OnEntity entity) {
            buf.writeByte(1);
            PacketBuf.writeVarInt(buf, entity.entityId());
        } else if (scene.focus instanceof Focus.OnCell cell) {
            buf.writeByte(2);
            PacketBuf.writeBlockPos(buf, cell.pos());
        }
        buf.writeBoolean(scene.partlyUnloaded);
    }

    private static Scene read(ByteBuf buf) {
        int dimensionId = PacketBuf.readVarInt(buf);
        BlockPos min = PacketBuf.readBlockPos(buf);
        int sizeX = readSize(buf);
        int sizeY = readSize(buf);
        int sizeZ = readSize(buf);
        int cellCount = sizeX * sizeY * sizeZ;
        int blockCount = readCount(buf, cellCount);
        List<BlockState17> blocks = new ArrayList<>(blockCount);
        for (int i = 0; i < blockCount; i++) {
            String blockId = PacketBuf.readUtf(buf, 256);
            int meta = PacketBuf.readVarInt(buf);
            blocks.add(new BlockState17(blockId, meta));
        }
        int[] cells = readIndices(buf, cellCount, blockCount);
        int columnCount = sizeX * sizeZ;
        int biomeCount = readCount(buf, columnCount);
        List<Integer> biomes = new ArrayList<>(biomeCount);
        for (int i = 0; i < biomeCount; i++) {
            biomes.add(PacketBuf.readVarInt(buf));
        }
        int[] columns = readIndices(buf, columnCount, biomeCount);
        int blockEntityCount = readCount(buf, cellCount);
        List<BlockEntry> blockEntities = new ArrayList<>(blockEntityCount);
        for (int i = 0; i < blockEntityCount; i++) {
            blockEntities.add(new BlockEntry(PacketBuf.readBlockPos(buf), readNbt(buf)));
        }
        int entityCount = readCount(buf, MAX_ENTITIES);
        List<EntityEntry> entities = new ArrayList<>(entityCount);
        for (int i = 0; i < entityCount; i++) {
            String id = PacketBuf.readUtf(buf, 256);
            String name = PacketBuf.readUtf(buf, 256);
            String kind = PacketBuf.readUtf(buf, 256);
            double x = buf.readDouble();
            double y = buf.readDouble();
            double z = buf.readDouble();
            float yaw = buf.readFloat();
            float pitch = buf.readFloat();
            float headYaw = buf.readFloat();
            NBTTagCompound tag = readNbt(buf);
            entities.add(new EntityEntry(id, name, kind, x, y, z, yaw, pitch, headYaw, tag));
        }
        int omitted = PacketBuf.readVarInt(buf);
        Viewpoint her = new Viewpoint(
            PacketBuf.readVarInt(buf),
            buf.readDouble(),
            buf.readDouble(),
            buf.readDouble(),
            buf.readFloat(),
            buf.readFloat());
        Focus focus = switch (buf.readByte()) {
            case 0 -> new Focus.None();
            case 1 -> new Focus.OnEntity(PacketBuf.readVarInt(buf));
            case 2 -> new Focus.OnCell(PacketBuf.readBlockPos(buf));
            default -> throw new DecoderException("the scene has a focus this game does not know");
        };
        boolean partlyUnloaded = buf.readBoolean();
        return new Scene(
            dimensionId,
            min,
            sizeX,
            sizeY,
            sizeZ,
            blocks,
            cells,
            biomes,
            columns,
            blockEntities,
            entities,
            omitted,
            her,
            focus,
            partlyUnloaded);
    }

    private static void writeNbt(ByteBuf buf, NBTTagCompound tag) {
        if (tag == null || tag.hasNoTags()) {
            PacketBuf.writeVarInt(buf, 0);
            return;
        }
        try {
            byte[] bytes = CompressedStreamTools.compress(tag);
            PacketBuf.writeByteArray(buf, bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static NBTTagCompound readNbt(ByteBuf buf) {
        byte[] bytes = PacketBuf.readByteArray(buf, MAX_NBT_BYTES);
        if (bytes.length == 0) {
            return new NBTTagCompound();
        }
        try {
            return CompressedStreamTools.func_152457_a(bytes, new net.minecraft.nbt.NBTSizeTracker(MAX_NBT_BYTES));
        } catch (IOException e) {
            throw new DecoderException("failed to decode scene NBT", e);
        }
    }

    private static int readSize(ByteBuf buf) {
        int size = PacketBuf.readVarInt(buf);
        if (size < 1 || size > MAX_SIDE) {
            throw new DecoderException("the scene has a box side of " + size + " blocks, outside 1 to " + MAX_SIDE);
        }
        return size;
    }

    private static int readCount(ByteBuf buf, int limit) {
        int count = PacketBuf.readVarInt(buf);
        if (count < 0 || count > limit) {
            throw new DecoderException("the scene has a count of " + count + ", outside 0 to " + limit);
        }
        return count;
    }

    private static int[] readIndices(ByteBuf buf, int count, int palette) {
        int[] indices = new int[count];
        for (int i = 0; i < count; i++) {
            int index = PacketBuf.readVarInt(buf);
            if (index < 0 || index >= palette) {
                throw new DecoderException("the scene has an index " + index + " into a palette of " + palette);
            }
            indices[i] = index;
        }
        return indices;
    }

    public static String encode(Scene scene) {
        ByteBuf buf = Unpooled.buffer();
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try {
            STREAM_CODEC.encode(buf, scene);
            ByteArrayOutputStream packed = new ByteArrayOutputStream(buf.readableBytes() / 4 + 64);
            try (DeflaterOutputStream out = new DeflaterOutputStream(packed, deflater)) {
                buf.readBytes(out, buf.readableBytes());
            }
            return Base64.getEncoder().encodeToString(packed.toByteArray());
        } catch (IOException inMemory) {
            throw new UncheckedIOException(inMemory);
        } finally {
            deflater.end();
            buf.release();
        }
    }

    public static Scene decode(String text) {
        byte[] packed = Base64.getDecoder().decode(text);
        Inflater inflater = new Inflater();
        byte[] raw;
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(packed), inflater)) {
            raw = in.readNBytes(MAX_RAW_BYTES + 1);
        } catch (IOException notCompressed) {
            throw new IllegalArgumentException("the scene is not compressed data", notCompressed);
        } finally {
            inflater.end();
        }
        if (raw.length > MAX_RAW_BYTES) {
            throw new IllegalArgumentException("the scene is over " + MAX_RAW_BYTES + " bytes once unpacked");
        }
        ByteBuf buf = Unpooled.wrappedBuffer(raw);
        try {
            return STREAM_CODEC.decode(buf);
        } finally {
            buf.release();
        }
    }
}
