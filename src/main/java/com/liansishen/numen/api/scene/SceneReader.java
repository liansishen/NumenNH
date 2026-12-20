package com.liansishen.numen.api.scene;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.biome.WorldChunkManager;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.sdk.EntityLabel;

/**
 * 1.7.10 服务端场景读取器：仅扫描已加载区块（{@code chunkExists}），高度裁剪到 {@code [0, 255]}。
 */
public final class SceneReader {

    public static final int MIN_Y = 0;
    public static final int MAX_Y = 255;

    public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

        public int sizeX() {
            return maxX - minX + 1;
        }

        public int sizeY() {
            return maxY - minY + 1;
        }

        public int sizeZ() {
            return maxZ - minZ + 1;
        }

        public boolean isInside(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }
    }

    private SceneReader() {}

    public static Optional<Box> box(WorldServer level, BlockPos center, int range) {
        int minY = Math.max(MIN_Y, center.y() - range);
        int maxY = Math.min(MAX_Y, center.y() + range);
        if (minY > maxY) {
            return Optional.empty();
        }
        return Optional.of(new Box(
            center.x() - range,
            minY,
            center.z() - range,
            center.x() + range,
            maxY,
            center.z() + range));
    }

    public static Scene read(WorldServer level, EntityPlayerMP viewer, NumenPlayer her, Box box, BlockPos center,
        Scene.Focus focus) {
        int sizeX = box.sizeX();
        int sizeY = box.sizeY();
        int sizeZ = box.sizeZ();
        int[] cells = new int[sizeX * sizeY * sizeZ];
        int[] columns = new int[sizeX * sizeZ];
        Scene.BlockState17 air = new Scene.BlockState17(McRegistries.AIR_ID, 0);
        List<Scene.BlockState17> blocks = new ArrayList<>(List.of(air));
        Map<Scene.BlockState17, Integer> blockIndex = new HashMap<>();
        blockIndex.put(air, 0);
        List<Integer> biomes = new ArrayList<>();
        Map<Integer, Integer> biomeIndex = new HashMap<>();
        List<Scene.BlockEntry> blockEntities = new ArrayList<>();
        WorldChunkManager chunkManager = level.getWorldChunkManager();
        boolean partlyUnloaded = false;

        for (int chunkX = box.minX() >> 4; chunkX <= box.maxX() >> 4; chunkX++) {
            for (int chunkZ = box.minZ() >> 4; chunkZ <= box.maxZ() >> 4; chunkZ++) {
                if (!level.getChunkProvider().chunkExists(chunkX, chunkZ)) {
                    partlyUnloaded = true;
                    continue;
                }
                Chunk chunk = level.getChunkFromChunkCoords(chunkX, chunkZ);
                int x0 = Math.max(box.minX(), chunkX << 4);
                int x1 = Math.min(box.maxX(), (chunkX << 4) + 15);
                int z0 = Math.max(box.minZ(), chunkZ << 4);
                int z1 = Math.min(box.maxZ(), (chunkZ << 4) + 15);

                ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
                for (ExtendedBlockStorage section : sections) {
                    if (section == null || section.isEmpty()) {
                        continue;
                    }
                    int sectionMinY = section.getYLocation();
                    int y0 = Math.max(box.minY(), sectionMinY);
                    int y1 = Math.min(box.maxY(), sectionMinY + 15);
                    for (int y = y0; y <= y1; y++) {
                        int localY = y & 15;
                        for (int z = z0; z <= z1; z++) {
                            int localZ = z & 15;
                            for (int x = x0; x <= x1; x++) {
                                int localX = x & 15;
                                Block block = section.getBlockByExtId(localX, localY, localZ);
                                int meta = section.getExtBlockMetadata(localX, localY, localZ);
                                Scene.BlockState17 state = new Scene.BlockState17(McRegistries.blockId(block), meta);
                                int index = blockIndex.computeIfAbsent(state, key -> {
                                    int next = blocks.size();
                                    blocks.add(key);
                                    return next;
                                });
                                cells[((y - box.minY()) * sizeZ + (z - box.minZ())) * sizeX + (x - box.minX())] = index;
                            }
                        }
                    }
                }

                for (int z = z0; z <= z1; z++) {
                    int localZ = z & 15;
                    for (int x = x0; x <= x1; x++) {
                        int localX = x & 15;
                        BiomeGenBase biome = chunk.getBiomeGenForWorldCoords(localX, localZ, chunkManager);
                        int biomeId = biome != null ? biome.biomeID : 0;
                        int index = biomeIndex.computeIfAbsent(biomeId, key -> {
                            int next = biomes.size();
                            biomes.add(key);
                            return next;
                        });
                        columns[(z - box.minZ()) * sizeX + (x - box.minX())] = index;
                    }
                }

                for (TileEntity te : chunk.chunkTileEntityMap.values()) {
                    if (!box.isInside(te.xCoord, te.yCoord, te.zCoord)) {
                        continue;
                    }
                    NBTTagCompound tag = readTileTag(te);
                    if (tag != null && !tag.hasNoTags()) {
                        blockEntities.add(new Scene.BlockEntry(new BlockPos(te.xCoord, te.yCoord, te.zCoord), tag));
                    }
                }
            }
        }

        AxisAlignedBB bounds = AxisAlignedBB.getBoundingBox(
            box.minX(),
            box.minY(),
            box.minZ(),
            box.maxX() + 1,
            box.maxY() + 1,
            box.maxZ() + 1);
        Vec3d middle = Vec3d.ofCenter(center);
        List<Entity> seen = new ArrayList<>();
        List<?> raw = level.getEntitiesWithinAABB(Entity.class, bounds);
        for (int i = 0; i < raw.size(); i++) {
            Entity entity = (Entity) raw.get(i);
            if (!entity.isDead) {
                seen.add(entity);
            }
        }
        seen.sort(Comparator.comparingDouble(entity -> {
            double dx = entity.posX - middle.x();
            double dy = entity.posY - middle.y();
            double dz = entity.posZ - middle.z();
            return dx * dx + dy * dy + dz * dz;
        }));
        int take = Math.min(seen.size(), Scene.MAX_ENTITIES);
        List<Scene.EntityEntry> entities = new ArrayList<>(take);
        for (int i = 0; i < take; i++) {
            Entity entity = seen.get(i);
            float headYaw = entity instanceof EntityLivingBase living ? living.rotationYawHead : entity.rotationYaw;
            entities.add(new Scene.EntityEntry(
                EntityLabel.of(entity),
                EntityLabel.name(entity),
                McRegistries.entityId(entity),
                entity.posX,
                entity.posY,
                entity.posZ,
                entity.rotationYaw,
                entity.rotationPitch,
                headYaw,
                new NBTTagCompound()));
        }

        Vec3d eyes = NumenPlayer.eyePosition(her);
        return new Scene(
            level.provider.dimensionId,
            new BlockPos(box.minX(), box.minY(), box.minZ()),
            sizeX,
            sizeY,
            sizeZ,
            blocks,
            cells,
            biomes,
            columns,
            blockEntities,
            entities,
            seen.size() - entities.size(),
            new Scene.Viewpoint(her.getEntityId(), eyes.x(), eyes.y(), eyes.z(), her.rotationYaw, her.rotationPitch),
            focus,
            partlyUnloaded);
    }

    private static NBTTagCompound readTileTag(TileEntity te) {
        Packet packet = te.getDescriptionPacket();
        if (packet instanceof S35PacketUpdateTileEntity s35) {
            return s35.func_148857_g();
        }
        NBTTagCompound tag = new NBTTagCompound();
        te.writeToNBT(tag);
        return tag;
    }
}
