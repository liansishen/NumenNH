package com.liansishen.numen.plugins.minecraft.scan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.SectionPos17;
import com.liansishen.numen.api.compat.BlockChangeHooks;
import com.liansishen.numen.api.platform.ServerLifecycle;

/**
 * 1.7.10 共享目标方块搜索出口，自动向 {@link BlockChangeHooks} 注册方块变更监听。
 */
public final class BlockSearch {

    static {
        ServerLifecycle.onStopped(BlockSearch::dropAll);
        BlockChangeHooks.setListener(BlockSearch::onBlockChange);
    }

    public static final int MAX_COLLECT = 8_192;
    private static final int EVICT_SWEEP_TICKS = 200;

    private static final List<BlockSearch> JOBS = new ArrayList<>();
    private static int nextId = 1;
    private static int sweepTimer;

    private final int id = nextId++;
    private final String label;
    private final UUID entityUuid;
    private final SectionWalk walk;
    private final SectionWalk.Reader reader;
    private final Consumer<Coverage> onDone;

    public record ScanResult(List<BlockScanner.Hit> matches, Coverage coverage) {}

    private BlockSearch(UUID entityUuid, WorldServer level, BlockPos center, int radius,
        SectionWalk.Reader reader, String label, Consumer<Coverage> onDone) {
        this.entityUuid = entityUuid;
        this.reader = reader;
        this.label = label;
        this.onDone = onDone;
        this.walk = new SectionWalk(level, center, radius, reader);
    }

    public static int start(UUID entityUuid, WorldServer level, BlockPos center, int radius, int want,
        Set<Block> targets, Consumer<ScanResult> onDone) {
        TargetReader reader = new TargetReader(level.provider.dimensionId, center, radius, want, targets);
        return enqueue(
            new BlockSearch(
                entityUuid,
                level,
                center,
                radius,
                reader,
                describe(targets),
                coverage -> onDone.accept(new ScanResult(reader.matches, coverage))));
    }

    public static int census(UUID entityUuid, WorldServer level, BlockPos center, int radius,
        Consumer<BlockCensus.Result> onDone) {
        BlockCensus.Tally tally = new BlockCensus.Tally(center, radius);
        return enqueue(
            new BlockSearch(
                entityUuid,
                level,
                center,
                radius,
                tally,
                "census",
                coverage -> onDone.accept(tally.result(coverage))));
    }

    private static int enqueue(BlockSearch job) {
        JOBS.add(job);
        return job.id;
    }

    public static void cancel(int id) {
        Iterator<BlockSearch> it = JOBS.iterator();
        while (it.hasNext()) {
            BlockSearch job = it.next();
            if (job.id == id) {
                it.remove();
                job.reader.close();
                return;
            }
        }
    }

    public static void hold(WorldServer level, Set<Block> blocks) {
        TargetIndex.register(level.provider.dimensionId, blocks);
    }

    public static void release(WorldServer level, Set<Block> blocks) {
        TargetIndex.unregister(level.provider.dimensionId, blocks);
    }

    public static void onBlockChange(WorldServer level, BlockPos pos, BlockState17 oldState, BlockState17 newState) {
        TargetIndex.onBlockChange(level, pos, oldState, newState);
    }

    public static void tick(MinecraftServer server) {
        if (!TargetIndex.isEmpty() && ++sweepTimer >= EVICT_SWEEP_TICKS) {
            sweepTimer = 0;
            TargetIndex.sweep(server);
        }
        if (JOBS.isEmpty()) {
            return;
        }
        List<BlockSearch> done = new ArrayList<>();
        try (SearchBudget.Slice ignored = SearchBudget.slice(server)) {
            for (BlockSearch job : JOBS) {
                if (job.walk.step(server)) {
                    job.reader.finish();
                    job.walk.log(server, job.label, job.reader.outcome());
                    done.add(job);
                }
            }
        }
        for (BlockSearch job : done) {
            JOBS.remove(job);
            job.onDone.accept(job.walk.coverage());
            job.reader.close();
        }
    }

    private static final class TargetReader implements SectionWalk.Reader {

        private final int dimension;
        private final BlockPos center;
        private final int radius;
        private final double radiusSq;
        private final Set<Block> targets;
        final List<BlockScanner.Hit> matches = new ArrayList<>();
        private final SearchGeometry.NearestBound bound;
        private int fed;

        TargetReader(int dimension, BlockPos center, int radius, int want, Set<Block> targets) {
            this.dimension = dimension;
            this.center = center;
            this.radius = radius;
            this.radiusSq = (double) radius * radius;
            this.targets = Set.copyOf(targets);
            this.bound = new SearchGeometry.NearestBound(want);
            TargetIndex.register(dimension, this.targets);
        }

        @Override
        public void close() {
            TargetIndex.unregister(this.dimension, this.targets);
        }

        @Override
        public boolean read(ExtendedBlockStorage section, int chunkX, int sectionY, int chunkZ,
            SectionWalk.Permit permit) {
            long key = SectionPos17.asLong(chunkX, sectionY, chunkZ);
            TargetIndex.SectionEntry entry = TargetIndex.cached(this.dimension, section, key, this.targets);
            if (entry == null || entry.saturatedAny(this.targets)) {
                if (!permit.take()) {
                    return false;
                }
                if (entry == null) {
                    entry = TargetIndex.build(this.dimension, section, key);
                }
            }
            TargetIndex.collect(
                entry,
                section,
                chunkX,
                sectionY,
                chunkZ,
                this.targets,
                this.center,
                this.radius,
                this.radiusSq,
                this.matches);
            for (int i = this.fed; i < this.matches.size(); i++) {
                this.bound.offer(this.matches.get(i).distance());
            }
            this.fed = this.matches.size();
            return true;
        }

        @Override
        public boolean provedNearest(int ring) {
            return SearchGeometry.canStop(ring, this.bound);
        }

        @Override
        public boolean full() {
            return this.matches.size() >= MAX_COLLECT;
        }

        @Override
        public void finish() {
            this.matches.sort(Comparator.comparingDouble(BlockScanner.Hit::distance));
        }

        @Override
        public String outcome() {
            return this.matches.size() + " hit(s)"
                + (this.matches.isEmpty() ? "" : String.format(", nearest %.1f", this.matches.get(0).distance()));
        }
    }

    private static String describe(Set<Block> targets) {
        Iterator<Block> it = targets.iterator();
        if (!it.hasNext()) {
            return "nothing";
        }
        String first = McRegistries.blockId(it.next());
        int colon = first.indexOf(':');
        String path = colon >= 0 ? first.substring(colon + 1) : first;
        return targets.size() > 1 ? path + "+" + (targets.size() - 1) : path;
    }

    private static void dropAll() {
        JOBS.clear();
        TargetIndex.dropAll();
        sweepTimer = 0;
    }
}
