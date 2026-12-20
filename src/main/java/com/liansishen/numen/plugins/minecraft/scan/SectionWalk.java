package com.liansishen.numen.plugins.minecraft.scan;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.SectionPos17;
import com.liansishen.numen.plugins.minecraft.Constants;

/**
 * 1.7.10 球形范围逐环扫描推进器（兼容 {@link ExtendedBlockStorage} 与 EndlessIDs）。
 */
final class SectionWalk {

    static final int MAX_SECTIONS = 32_768;

    interface Permit {

        boolean take();
    }

    interface Reader {

        boolean read(ExtendedBlockStorage section, int chunkX, int sectionY, int chunkZ, Permit permit);

        default boolean provedNearest(int ring) {
            return false;
        }

        default boolean full() {
            return false;
        }

        void finish();

        String outcome();

        default void close() {}
    }

    private final int dimension;
    private final BlockPos center;
    private final int radius;
    private final double radiusSq;
    private final Reader reader;
    private final int centerChunkX;
    private final int centerChunkZ;
    private final int maxRing;
    private final int[] sectionOrder;
    private final int columnsTotal;

    private int startTick = -1;
    private int ring;
    private int perimIdx;
    private int columnsScanned;
    private int columnsUnloaded;
    private int sectionsRead;
    private int sectionsVisited;
    private boolean stoppedEarly;
    private boolean sectionCapHit;
    private boolean done;
    private final Permit permit = () -> {
        if (!SearchBudget.trySectionRead()) {
            return false;
        }
        this.sectionsRead++;
        return true;
    };

    private Chunk currentChunk;
    private int currentChunkX;
    private int currentChunkZ;
    private int sectionCursor;

    SectionWalk(WorldServer level, BlockPos center, int radius, Reader reader) {
        this.dimension = level.provider.dimensionId;
        this.center = center;
        this.radius = radius;
        this.radiusSq = (double) radius * radius;
        this.reader = reader;
        this.centerChunkX = SectionPos17.blockToSectionCoord(center.x());
        this.centerChunkZ = SectionPos17.blockToSectionCoord(center.z());
        this.maxRing = SearchGeometry.maxRing(center.x(), center.z(), radius);
        this.sectionOrder = SearchGeometry.sectionOrder(
            SectionPos17.blockToSectionCoord(Math.max(center.y() - radius, 0)),
            SectionPos17.blockToSectionCoord(Math.min(center.y() + radius, 255)),
            SectionPos17.blockToSectionCoord(center.y()));
        int side = 2 * this.maxRing + 1;
        this.columnsTotal = side * side;
    }

    Coverage coverage() {
        return new Coverage(
            this.columnsScanned,
            this.columnsUnloaded,
            this.columnsTotal,
            this.sectionCapHit,
            this.stoppedEarly,
            this.reader.full());
    }

    void log(MinecraftServer server, String label, String outcome) {
        Constants.LOG.info(
            "[numen-scan] {} r={} -> {} | {} | {}/{} columns read, {} not loaded, {} section(s) visited, {} read | {} tick(s)",
            label,
            this.radius,
            outcome,
            stopReason(),
            this.columnsScanned,
            this.columnsTotal,
            this.columnsUnloaded,
            this.sectionsVisited,
            this.sectionsRead,
            this.startTick < 0 ? 0 : server.getTickCounter() - this.startTick);
    }

    private String stopReason() {
        if (this.sectionCapHit) {
            return "section cap";
        }
        if (this.stoppedEarly) {
            return "proved nearest at ring " + this.ring;
        }
        if (this.reader.full()) {
            return "collect cap";
        }
        return "covered the whole radius";
    }

    boolean step(MinecraftServer server) {
        if (this.done) {
            return true;
        }
        WorldServer level = server.worldServerForDimension(this.dimension);
        if (level == null) {
            return this.done = true;
        }
        if (this.startTick < 0) {
            this.startTick = server.getTickCounter();
        }
        while (true) {
            if (this.currentChunk == null && !nextColumn(level)) {
                return this.done = true;
            }
            while (this.sectionCursor < this.sectionOrder.length) {
                if (!SearchBudget.withinTime()) {
                    return false;
                }
                Read read = readSection(this.sectionOrder[this.sectionCursor]);
                if (read == Read.CAPPED) {
                    this.sectionCapHit = true;
                    return this.done = true;
                }
                if (read == Read.NO_PERMIT) {
                    return false;
                }
                this.sectionCursor++;
                if (this.reader.full()) {
                    return this.done = true;
                }
            }
            this.currentChunk = null;
            this.columnsScanned++;
        }
    }

    private enum Read {
        DONE,
        NO_PERMIT,
        CAPPED
    }

    private Read readSection(int sectionY) {
        ExtendedBlockStorage[] arr = this.currentChunk.getBlockStorageArray();
        if (sectionY < 0 || sectionY >= arr.length || !touchesSphere(sectionY)) {
            return Read.DONE;
        }
        if (this.sectionsVisited >= MAX_SECTIONS) {
            return Read.CAPPED;
        }
        if (!this.reader.read(arr[sectionY], this.currentChunkX, sectionY, this.currentChunkZ, this.permit)) {
            return Read.NO_PERMIT;
        }
        this.sectionsVisited++;
        return Read.DONE;
    }

    private boolean touchesSphere(int sectionY) {
        double dx = axisGap(this.center.x(), SectionPos17.sectionToBlockCoord(this.currentChunkX));
        double dy = axisGap(this.center.y(), SectionPos17.sectionToBlockCoord(sectionY));
        double dz = axisGap(this.center.z(), SectionPos17.sectionToBlockCoord(this.currentChunkZ));
        return dx * dx + dy * dy + dz * dz <= this.radiusSq;
    }

    private static double axisGap(int c, int base) {
        return c < base ? base - c : Math.max(0, c - (base + 15));
    }

    private boolean nextColumn(WorldServer level) {
        while (this.ring <= this.maxRing) {
            if (this.perimIdx >= RingSpiral.perimeter(this.ring)) {
                if (this.reader.provedNearest(this.ring)) {
                    this.stoppedEarly = true;
                    return false;
                }
                this.ring++;
                this.perimIdx = 0;
                continue;
            }
            int[] d = RingSpiral.offset(this.ring, this.perimIdx++);
            int cx = this.centerChunkX + d[0];
            int cz = this.centerChunkZ + d[1];
            Chunk chunk = BlockScanner.loadedChunk(level, cx, cz);
            if (chunk == null) {
                this.columnsUnloaded++;
                continue;
            }
            this.currentChunk = chunk;
            this.currentChunkX = cx;
            this.currentChunkZ = cz;
            this.sectionCursor = 0;
            return true;
        }
        return false;
    }
}
