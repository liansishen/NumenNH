package com.liansishen.numen.plugins.minecraft.tools.shape;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BooleanSupplier;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.sdk.BlockAt;
import com.liansishen.numen.plugins.minecraft.build.BuildStates;

/**
 * 1.7.10 记录式世界覆盖层：只读取已加载区块，所有写入仅记录在内存中，不触碰真实世界。
 */
final class RecordedLevel {

    record Lost(String kind, String name, BlockPos pos) {

        static final String ENTITY = "entity";
        static final String BLOCK_ENTITY = "block_entity";
    }

    private record Undo(BlockPos pos, BlockState17 before) {}

    private final LoadedBlocks real;
    private final Random random = ShapeRandom.next();
    private final Map<BlockPos, BlockState17> written = new LinkedHashMap<>();
    private final List<Lost> entities = new ArrayList<>();
    private final List<Undo> journal = new ArrayList<>();

    RecordedLevel(LoadedBlocks real) {
        this.real = real;
    }

    Random random() {
        return random;
    }

    LoadedBlocks real() {
        return real;
    }

    BlockState17 at(BlockPos pos) {
        BlockState17 set = written.get(pos);
        return set != null ? set : real.at(pos);
    }

    boolean attempt(BooleanSupplier body) {
        int mark = journal.size();
        int lostMark = entities.size();
        boolean placed;
        try {
            placed = body.getAsBoolean();
        } catch (RuntimeException e) {
            rollBack(mark, lostMark);
            throw e;
        }
        if (!placed) {
            rollBack(mark, lostMark);
        }
        return placed;
    }

    private void rollBack(int mark, int lostMark) {
        for (int i = journal.size() - 1; i >= mark; i--) {
            Undo undo = journal.remove(i);
            if (undo.before() == null) {
                written.remove(undo.pos());
            } else {
                written.put(undo.pos(), undo.before());
            }
        }
        while (entities.size() > lostMark) {
            entities.remove(entities.size() - 1);
        }
    }

    boolean set(BlockPos pos, BlockState17 state) {
        real.requireLoaded(pos);
        BlockPos key = pos.immutable();
        journal.add(new Undo(key, written.get(key)));
        written.put(key, state);
        return true;
    }

    List<BlockAt> blocks() {
        List<BlockAt> out = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState17> e : written.entrySet()) {
            if (!real.at(e.getKey()).equals(e.getValue())) {
                out.add(new BlockAt(BuildStates.written(e.getValue()), e.getKey()));
            }
        }
        return out;
    }

    List<Lost> lost() {
        return List.copyOf(entities);
    }
}
