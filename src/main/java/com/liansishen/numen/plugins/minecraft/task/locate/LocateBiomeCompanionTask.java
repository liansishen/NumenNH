package com.liansishen.numen.plugins.minecraft.task.locate;

import java.util.Locale;
import java.util.function.Predicate;

import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.biome.WorldChunkManager;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.sdk.CompassUtil;
import com.liansishen.numen.api.sdk.Place;
import com.liansishen.numen.api.task.TaskState;
import com.liansishen.numen.plugins.minecraft.FailureType;
import com.liansishen.numen.plugins.minecraft.nav.NavText;
import com.liansishen.numen.plugins.minecraft.scan.RingSpiral;
import com.liansishen.numen.plugins.minecraft.scan.SearchBudget;
import com.liansishen.numen.plugins.minecraft.task.base.AbstractCompanionTask;

/**
 * 1.7.10 生物群系分片定位任务（基于 {@link WorldChunkManager#getBiomesForGeneration} / {@link BiomeGenBase#biomeName}，不加载区块）。
 */
public final class LocateBiomeCompanionTask extends AbstractCompanionTask<LocateBiomeTaskRecord, Located> {

    private static final int SAMPLE_STEP_BLOCKS = 64;
    private static final int SEARCH_RADIUS_RINGS = 100;

    private Predicate<BiomeGenBase> match;
    private WorldChunkManager chunkManager;
    private int centerX;
    private int centerZ;
    private int probeY;
    private int ring;
    private int perimIdx;
    private boolean exhausted;
    private BlockPos best;
    private String failReason = "not on a server level";

    public LocateBiomeCompanionTask(NumenPlayer player, LocateBiomeTaskRecord record) {
        super(player, record);
    }

    @Override
    protected void onStart() {
        this.match = null;
        this.best = null;
        this.ring = 0;
        this.perimIdx = 0;
        this.exhausted = false;

        WorldServer sl = this.player.getServerForPlayer();
        if (sl == null || sl.getWorldChunkManager() == null) {
            fail("not on a server level", FailureType.UNKNOWN);
            return;
        }
        this.match = resolveBiomePredicate(this.r.biome.trim());
        if (this.match == null) {
            fail(this.failReason, FailureType.UNKNOWN);
            return;
        }
        this.chunkManager = sl.getWorldChunkManager();
        this.centerX = (int) Math.floor(this.player.posX);
        this.centerZ = (int) Math.floor(this.player.posZ);
        this.probeY = (int) Math.floor(this.player.posY);
    }

    private Predicate<BiomeGenBase> resolveBiomePredicate(String arg) {
        String lower = arg.toLowerCase(Locale.ROOT);
        if (lower.startsWith("#")) {
            String family = lower.substring(1).replace("minecraft:", "");
            return switch (family) {
                case "is_forest" -> b -> nameOf(b).contains("forest") || nameOf(b).contains("taiga");
                case "is_ocean" -> b -> nameOf(b).contains("ocean");
                case "is_mountain", "is_hill" -> b -> nameOf(b).contains("hill") || nameOf(b).contains("mountain");
                case "is_jungle" -> b -> nameOf(b).contains("jungle");
                case "is_badlands" -> b -> nameOf(b).contains("mesa");
                case "is_river" -> b -> nameOf(b).contains("river");
                case "is_beach" -> b -> nameOf(b).contains("beach");
                case "is_nether" -> b -> nameOf(b).contains("hell");
                case "is_end" -> b -> nameOf(b).contains("sky");
                default -> {
                    this.failReason = "unknown biome tag on 1.7.10: " + arg;
                    yield null;
                }
            };
        }
        String wanted = lower.replace("minecraft:", "");
        boolean anyExists = false;
        for (BiomeGenBase b : BiomeGenBase.getBiomeGenArray()) {
            if (b != null && normalize(b.biomeName).equals(wanted)) {
                anyExists = true;
                break;
            }
        }
        if (!anyExists) {
            this.failReason = "unknown biome on 1.7.10: " + arg
                + " — try minecraft:plains, minecraft:desert, minecraft:forest, minecraft:ocean, or #minecraft:is_forest";
            return null;
        }
        return b -> normalize(b.biomeName).equals(wanted);
    }

    private static String nameOf(BiomeGenBase biome) {
        return biome == null || biome.biomeName == null ? "" : normalize(biome.biomeName);
    }

    private static String normalize(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
    }

    @Override
    protected TaskState onTick() {
        WorldServer sl = this.player.getServerForPlayer();
        if (sl == null || this.chunkManager == null) {
            fail("not on a server level", FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        try (SearchBudget.Slice ignored = SearchBudget.slice(sl.func_73046_m())) {
            while (true) {
                if (this.exhausted) {
                    return TaskState.SUCCESS;
                }
                if (!SearchBudget.tryBiomeSample()) {
                    awaitSearch();
                    return TaskState.RUNNING;
                }
                BlockPos hit = sampleNext();
                if (hit != null) {
                    this.best = hit;
                    return TaskState.SUCCESS;
                }
            }
        }
    }

    private BlockPos sampleNext() {
        while (this.perimIdx >= RingSpiral.perimeter(this.ring)) {
            this.ring++;
            this.perimIdx = 0;
            if (this.ring > SEARCH_RADIUS_RINGS) {
                this.exhausted = true;
                return null;
            }
        }
        int[] d = RingSpiral.offset(this.ring, this.perimIdx++);
        int x = this.centerX + d[0] * SAMPLE_STEP_BLOCKS;
        int z = this.centerZ + d[1] * SAMPLE_STEP_BLOCKS;
        BiomeGenBase[] arr = this.chunkManager.getBiomesForGeneration(null, x >> 2, z >> 2, 1, 1);
        if (arr != null && arr.length > 0 && arr[0] != null && this.match.test(arr[0])) {
            return new BlockPos(x, this.probeY, z);
        }
        return null;
    }

    @Override
    protected void cleanup() {}

    @Override
    protected Located value() {
        String dim = McRegistries.dimensionKey(this.player.worldObj);
        BlockPos me = BlockPos.of(this.player.posX, this.player.posY, this.player.posZ);
        return this.best != null ? Located.at(this.best, me, dim)
            : Located.none(Math.min(this.ring, SEARCH_RADIUS_RINGS) * SAMPLE_STEP_BLOCKS, dim);
    }

    @Override
    protected String successMessage() {
        if (this.best != null) {
            BlockPos me = BlockPos.of(this.player.posX, this.player.posY, this.player.posZ);
            int dx = this.best.x() - me.x();
            int dz = this.best.z() - me.z();
            int dist = (int) Math.sqrt((double) dx * dx + (double) dz * dz);
            String dir = CompassUtil.compass(dx, dz);
            return "nearest " + this.r.biome + " around " + this.best.x() + "," + this.best.y() + "," + this.best.z()
                + " (" + dir + ", ~" + dist + " blocks; accurate to ~" + SAMPLE_STEP_BLOCKS + "). "
                + NavText.gotoCall(new Place(this.best.x(), null, this.best.z()))
                + " goes there, then confirm with `minecraft.find_blocks` or `minecraft.entities`.";
        }
        String dim = McRegistries.dimensionKey(this.player.worldObj);
        int searched = Math.min(this.ring, SEARCH_RADIUS_RINGS) * SAMPLE_STEP_BLOCKS;
        return "no " + this.r.biome + " within ~" + searched + " blocks in " + dim;
    }

    @Override
    protected String cancelledMessage() {
        return this.r.getToolName() + " interrupted";
    }
}
