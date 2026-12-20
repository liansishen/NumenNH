package com.liansishen.numen.plugins.minecraft.scan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.SectionPos17;

/**
 * 1.7.10 球形方块普查（通过 {@link ExtendedBlockStorage#getBlockByExtId} 读取，兼容 EndlessIDs）。
 */
public final class BlockCensus {

    private BlockCensus() {}

    public record Kind(Block block, int count, BlockPos nearest, BlockState17 state, double distance) {}

    public record Result(List<Kind> kinds, Coverage coverage) {}

    private static final class Acc {

        int count;
        long nearestSq = Long.MAX_VALUE;
        BlockPos nearest;
        BlockState17 state;
    }

    static final class Tally implements SectionWalk.Reader {

        private final BlockPos center;
        private final int radius;
        private final long radiusSq;
        private final Map<Block, Acc> byBlock = new HashMap<>();

        Tally(BlockPos center, int radius) {
            this.center = center;
            this.radius = radius;
            this.radiusSq = (long) radius * radius;
        }

        @Override
        public boolean read(ExtendedBlockStorage section, int chunkX, int sectionY, int chunkZ,
            SectionWalk.Permit permit) {
            if (section == null || section.isEmpty()) {
                return true;
            }
            if (!permit.take()) {
                return false;
            }
            int baseX = SectionPos17.sectionToBlockCoord(chunkX);
            int baseY = SectionPos17.sectionToBlockCoord(sectionY);
            int baseZ = SectionPos17.sectionToBlockCoord(chunkZ);
            for (int y = 0; y < 16; y++) {
                long dy = baseY + y - this.center.y();
                if (dy < -this.radius || dy > this.radius) {
                    continue;
                }
                for (int z = 0; z < 16; z++) {
                    long dz = baseZ + z - this.center.z();
                    if (dz < -this.radius || dz > this.radius) {
                        continue;
                    }
                    for (int x = 0; x < 16; x++) {
                        Block block = section.getBlockByExtId(x, y, z);
                        if (block == null || block == Blocks.air) {
                            continue;
                        }
                        long dx = baseX + x - this.center.x();
                        long distSq = dx * dx + dy * dy + dz * dz;
                        if (distSq > this.radiusSq) {
                            continue;
                        }
                        Acc acc = this.byBlock.computeIfAbsent(block, b -> new Acc());
                        acc.count++;
                        if (distSq < acc.nearestSq) {
                            acc.nearestSq = distSq;
                            acc.nearest = new BlockPos(baseX + x, baseY + y, baseZ + z);
                            acc.state = BlockState17.of(block, section.getExtBlockMetadata(x, y, z));
                        }
                    }
                }
            }
            return true;
        }

        @Override
        public void finish() {}

        @Override
        public String outcome() {
            return this.byBlock.size() + " block type(s)";
        }

        Result result(Coverage coverage) {
            List<Kind> kinds = new ArrayList<>(this.byBlock.size());
            this.byBlock.forEach(
                (block, acc) -> kinds.add(new Kind(block, acc.count, acc.nearest, acc.state, Math.sqrt(acc.nearestSq))));
            kinds.sort(
                Comparator.comparingDouble(Kind::distance)
                    .thenComparing(k -> McRegistries.blockId(k.block())));
            return new Result(List.copyOf(kinds), coverage);
        }
    }
}
