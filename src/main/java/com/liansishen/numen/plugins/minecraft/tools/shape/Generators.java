package com.liansishen.numen.plugins.minecraft.tools.shape;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.sdk.BlockAt;
import com.liansishen.numen.api.sdk.Call;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 1.7.10 记录式世界生成器：提供内置橡树/松树、森林、花草与南瓜田，所有写入落在 {@link RecordedLevel} 内存中。
 */
final class Generators {

    static final String DEFAULT_TREE = "minecraft:oak";
    static final String RANDOM_TREE = "worldedit:random";
    static final String PINE_TREE = "worldedit:pine";
    private static final int TREE_TRIES = 10;

    private Generators() {}

    record Grown(List<BlockAt> blocks, List<RecordedLevel.Lost> lost) {

        static Grown of(RecordedLevel level) {
            return new Grown(level.blocks(), level.lost());
        }
    }

    static Grown feature(LoadedBlocks w, BlockPos at, String text) {
        String id = text.trim().toLowerCase(java.util.Locale.ROOT);
        RecordedLevel recorded = new RecordedLevel(w);
        boolean ok = switch (id) {
            case "minecraft:oak", "oak", "minecraft:oak_checked" -> recorded.attempt(() -> oak(recorded, at));
            case PINE_TREE, "minecraft:spruce", "spruce", "minecraft:pine" -> recorded.attempt(() -> pine(recorded, at));
            default -> throw new ApiError(ErrorKind.NOT_FOUND,
                "feature \"" + text + "\" is not available in 1.7.10 recorded generation (supported: minecraft:oak, worldedit:pine)",
                Call.help("minecraft.shape.feature"));
        };
        if (!ok) {
            throw new ApiError(ErrorKind.FAILED, "the feature " + id + " found no place to grow at " + at.toShortString(), null);
        }
        return Grown.of(recorded);
    }

    static Grown structure(LoadedBlocks w, BlockPos at, String text) {
        throw new ApiError(ErrorKind.NOT_FOUND,
            "structure preview generation \"" + text + "\" is not supported in 1.7.10",
            Call.help("minecraft.shape.structure"));
    }

    interface Ground {

        void apply(RecordedLevel level, BlockPos ground);
    }

    private static void eachColumn(RecordedLevel level, List<BlockPos> columns, int minY, int maxY, double density, Ground ground) {
        LoadedBlocks w = level.real();
        int top = Math.min(maxY, w.maxY());
        int bottom = Math.max(minY, w.minY());
        for (BlockPos column : columns) {
            if (level.random().nextDouble() > density) {
                continue;
            }
            if (top + 1 <= w.maxY() && !level.at(new BlockPos(column.x(), top + 1, column.z())).isAir()) {
                continue;
            }
            for (int y = top; y >= bottom; y--) {
                BlockPos pos = new BlockPos(column.x(), y, column.z());
                if (!level.at(pos).isAir()) {
                    ground.apply(level, pos);
                    break;
                }
            }
        }
    }

    static Grown forest(LoadedBlocks w, List<BlockPos> columns, int minY, int maxY, String treeText, double density) {
        RecordedLevel recorded = new RecordedLevel(w);
        TerrainReads.requireAround(w, columns, 0);
        String key = treeText.trim().toLowerCase(java.util.Locale.ROOT);
        Ground ground = (rec, pos) -> {
            BlockPos above = pos.above();
            for (int i = 0; i < TREE_TRIES; i++) {
                boolean usePine = key.equals(PINE_TREE) || key.contains("spruce") || key.contains("pine")
                    || (key.equals(RANDOM_TREE) && rec.random().nextBoolean());
                if (rec.attempt(() -> usePine ? pine(rec, above) : oak(rec, above))) {
                    return;
                }
            }
        };
        eachColumn(recorded, columns, minY, maxY, density, ground);
        return Grown.of(recorded);
    }

    private static boolean oak(RecordedLevel level, BlockPos base) {
        Random random = level.random();
        BlockState17 log = BlockState17.of(Blocks.log, 0);
        BlockState17 leaves = BlockState17.of(Blocks.leaves, 4);
        int height = 4 + random.nextInt(3);
        for (int i = 0; i < height; i++) {
            if (!ifAir(level, base.above(i), log)) {
                return false;
            }
        }
        for (int dy = -2; dy <= 1; dy++) {
            int radius = dy == 1 ? 1 : 2;
            int y = base.y() + height + dy - 1;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx == 0 && dz == 0 && dy < 0) {
                        continue;
                    }
                    if (Math.abs(dx) == radius && Math.abs(dz) == radius && random.nextBoolean()) {
                        continue;
                    }
                    ifAir(level, new BlockPos(base.x() + dx, y, base.z() + dz), leaves);
                }
            }
        }
        return true;
    }

    private static boolean pine(RecordedLevel level, BlockPos base) {
        Random random = level.random();
        BlockState17 log = BlockState17.of(Blocks.log, 1);
        BlockState17 leaves = BlockState17.of(Blocks.leaves, 5);
        int trunk = 3 + random.nextInt(2);
        int crown = 8 + random.nextInt(5);
        for (int i = 0; i < trunk; i++) {
            if (!ifAir(level, base.above(i), log)) {
                return false;
            }
        }
        BlockPos top = base.above(trunk);
        for (int i = 0; i < crown; i++) {
            BlockPos center = top.above(i);
            ifAir(level, center, log);
            boolean edge = i == 0 || i == crown - 1;
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    int ring = Math.max(Math.abs(dx), Math.abs(dz));
                    if (ring == 1) {
                        byChance(level, center.offset(dx, 0, dz), leaves, edge ? 0.6 : 1.0);
                    } else if (ring == 2 && !edge) {
                        int tries = Math.abs(dx) == 2 && Math.abs(dz) == 2 ? 2 : 1;
                        for (int t = 0; t < tries; t++) {
                            byChance(level, center.offset(dx, 0, dz), leaves, 0.6);
                        }
                    }
                }
            }
        }
        ifAir(level, top.above(crown), leaves);
        return true;
    }

    private static boolean ifAir(RecordedLevel level, BlockPos pos, BlockState17 state) {
        if (!level.at(pos).isAir()) {
            return false;
        }
        level.set(pos, state);
        return true;
    }

    private static void byChance(RecordedLevel level, BlockPos pos, BlockState17 state, double chance) {
        if (level.random().nextDouble() <= chance) {
            ifAir(level, pos, state);
        }
    }

    static List<BlockAt> flora(LoadedBlocks w, List<BlockPos> columns, int minY, int maxY, double density) {
        RecordedLevel recorded = new RecordedLevel(w);
        TerrainReads.requireAround(w, columns, 0);
        eachColumn(recorded, columns, minY, maxY, density, (rec, pos) -> {
            BlockState17 ground = rec.at(pos);
            if (ground.getBlock() == Blocks.grass) {
                rec.set(pos.above(), weighted(rec.random(),
                    new BlockState17[] {
                        BlockState17.of(Blocks.tallgrass, 1),
                        BlockState17.of(Blocks.red_flower, 0),
                        BlockState17.of(Blocks.yellow_flower, 0)
                    },
                    new int[] {300, 5, 5}));
            } else if (ground.getBlock() == Blocks.sand) {
                rec.set(pos.above(), weighted(rec.random(),
                    new BlockState17[] {
                        BlockState17.of(Blocks.deadbush, 0),
                        BlockState17.of(Blocks.cactus, 0),
                        BlockState17.of(Blocks.air, 0)
                    },
                    new int[] {30, 20, 300}));
            }
        });
        return recorded.blocks();
    }

    private static BlockState17 weighted(Random random, BlockState17[] states, int[] weights) {
        int total = 0;
        for (int weight : weights) {
            total += weight;
        }
        int pick = random.nextInt(total);
        for (int i = 0; i < states.length; i++) {
            pick -= weights[i];
            if (pick < 0) {
                return states[i];
            }
        }
        return states[states.length - 1];
    }

    static List<BlockAt> pumpkins(LoadedBlocks w, BlockPos at, int apothem) {
        List<BlockPos> columns = new ArrayList<>();
        for (int x = at.x() - apothem; x <= at.x() + apothem; x++) {
            for (int z = at.z() - apothem; z <= at.z() + apothem; z++) {
                columns.add(new BlockPos(x, at.y(), z));
            }
        }
        TerrainReads.requireAround(w, columns, 0);
        RecordedLevel recorded = new RecordedLevel(w);
        BlockState17 leaf = BlockState17.of(Blocks.leaves, 4);
        eachColumn(recorded, columns, at.y() - 5, at.y() + 10, 0.02, (rec, ground) -> {
            BlockPos patch = rec.at(ground).isAir() ? ground : ground.above();
            if (rec.at(patch.below()).getBlock() != Blocks.grass) {
                return;
            }
            rec.set(patch, leaf);
            vine(rec, patch, patch.south(), leaf);
            vine(rec, patch, patch.north(), leaf);
            vine(rec, patch, patch.east(), leaf);
            vine(rec, patch, patch.west(), leaf);
        });
        return recorded.blocks();
    }

    private static final int[][][] VINE_TURNS = {
        {{1, 0, 0}, {1, 0, -1}, {0, 0, -1}},
        {{0, 0, 1}, {1, 0, 0}, {1, 0, 1}},
        {{0, 0, -1}, {-1, 0, 0}, {-1, 0, 1}},
        {{-1, 0, 0}, {-1, 0, -1}, {-1, 0, -1}},
    };

    private static void vine(RecordedLevel level, BlockPos base, BlockPos start, BlockState17 leaf) {
        if (start.distSqr(base) > 16 || !level.at(start).isAir()) {
            return;
        }
        BlockPos at = start;
        for (int i = 0; i < 2 && level.at(at.below()).isAir(); i++) {
            at = at.below();
        }
        ifAir(level, at, leaf);
        Random random = level.random();
        int[][] turn = VINE_TURNS[random.nextInt(4)];
        int h = random.nextInt(3) - 1;
        if (random.nextBoolean()) {
            vine(level, base, at.offset(turn[0][0], turn[0][1], turn[0][2]), leaf);
        }
        if (random.nextBoolean()) {
            ifAir(level, at.offset(turn[1][0], h, turn[1][2]), BlockState17.of(Blocks.log, 0));
        }
        ifAir(level, at.offset(turn[2][0], turn[2][1], turn[2][2]), BlockState17.of(Blocks.pumpkin, 0));
    }
}
