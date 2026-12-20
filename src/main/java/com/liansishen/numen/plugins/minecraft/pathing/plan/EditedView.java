package com.liansishen.numen.plugins.minecraft.pathing.plan;

import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;

import net.minecraft.block.Block;
import net.minecraft.block.BlockDoor;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.FluidState17;
import com.liansishen.numen.api.compat.SectionPos17;
import com.liansishen.numen.api.compat.WorldBorder17;
import com.liansishen.numen.plugins.minecraft.pathing.world.Recall;
import com.liansishen.numen.plugins.minecraft.pathing.world.Semantics;

/**
 * 1.7.10 持久叠加改动视图：挖、放、开关门（双半同步翻转下半格开合位）。
 */
public class EditedView implements WorldView, Recall.Source {

    private final WorldView base;
    private Changes changed;

    EditedView(WorldView base) {
        if (base instanceof EditedView under) {
            this.base = under.base;
            this.changed = under.changed;
            if (changed != null) {
                changed.freeze();
            }
        } else {
            this.base = base;
        }
    }

    public static WorldView after(WorldView base, List<Edit> edits) {
        return edits.isEmpty() ? base : over(base, edits);
    }

    public static EditedView over(WorldView base, List<Edit> edits) {
        EditedView view = new EditedView(base);
        view.changed = new Changes(view.changed, edits.size());
        view.apply(edits);
        return view;
    }

    private void apply(List<Edit> edits) {
        for (Edit edit : edits) {
            if (edit instanceof Edit.Dig dig) {
                dig(dig.pos());
            } else if (edit instanceof Edit.Place place) {
                place(place.pos(), place.block());
            } else if (edit instanceof Edit.Door door) {
                toggle(door.pos(), door.state());
            }
        }
    }

    public static final class Reusable extends EditedView {

        public Reusable(WorldView base) {
            super(base);
            if (super.changed != null) {
                throw new IllegalArgumentException("the base must not be another overlay view: " + base);
            }
        }

        public WorldView load(List<Edit> edits) {
            if (edits.isEmpty()) {
                return super.base;
            }
            if (super.changed == null) {
                super.changed = new Changes(null, edits.size());
            } else {
                super.changed.reset(edits.size());
            }
            super.apply(edits);
            return this;
        }
    }

    void dig(BlockPos pos) {
        set(pos, getBlockState(pos).getFluidState().createLegacyBlock());
    }

    void place(BlockPos pos, Block block) {
        set(pos, BlockState17.of(block));
    }

    void pour(BlockPos pos) {
        set(pos, BlockState17.of(Blocks.water));
    }

    /**
     * 1.7.10 {@link BlockDoor} 的开合位 {@code 4} 存在下半格（{@code (meta & 8) == 0}）。
     * 点击上半格时同步翻转下半格的开合位，下半格同步翻转时上半格 metadata 保持不变（依赖下半格读状态）。
     */
    void toggle(BlockPos pos, BlockState17 before) {
        if (before.getBlock() instanceof BlockDoor) {
            BlockPos lowerPos = (before.meta() & 8) == 0 ? pos : pos.below();
            BlockPos upperPos = lowerPos.above();
            BlockState17 lowerBefore = (before.meta() & 8) == 0 ? before : getBlockState(lowerPos);
            if (lowerBefore.getBlock() instanceof BlockDoor && Semantics.openableByHand(lowerBefore)) {
                set(lowerPos, Semantics.toggled(lowerBefore));
            }
            BlockState17 upper = getBlockState(upperPos);
            if (upper.is(before.getBlock())) {
                set(upperPos, upper);
            }
            return;
        }
        set(pos, Semantics.toggled(before));
    }

    final void set(BlockPos pos, BlockState17 state) {
        if (changed == null || changed.frozen()) {
            changed = new Changes(changed, 2);
        }
        changed.put(pos.asLong(), state);
    }

    @Override
    public Recall recall() {
        return base instanceof Recall.Source source ? source.recall() : null;
    }

    @Override
    public boolean changed(int x, int yMin, int yMax, int z) {
        return changed != null && changed.within(x, yMin, yMax, z);
    }

    public void forEachChanged(BiConsumer<BlockPos, BlockState17> visitor) {
        if (changed != null) {
            changed.forEach(visitor);
        }
    }

    boolean changed(BlockPos pos) {
        return changed != null && changed.get(pos.asLong()) != null;
    }

    @Override
    public BlockState17 getBlockState(int x, int y, int z) {
        if (changed == null) {
            return base.getBlockState(x, y, z);
        }
        BlockState17 state = changed.get(BlockPos.asLong(x, y, z));
        return state != null ? state : base.getBlockState(x, y, z);
    }

    @Override
    public BlockState17 getBlockState(BlockPos pos) {
        if (changed == null) {
            return base.getBlockState(pos);
        }
        BlockState17 state = changed.get(pos.asLong());
        return state != null ? state : base.getBlockState(pos);
    }

    @Override
    public boolean airSection(int x, int y, int z) {
        if (changed != null) {
            long section = SectionPos17.asLong(SectionPos17.blockToSectionCoord(x),
                SectionPos17.blockToSectionCoord(y), SectionPos17.blockToSectionCoord(z));
            if (changed.within(section)) {
                return false;
            }
        }
        return base.airSection(x, y, z);
    }

    @Override
    public FluidState17 getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public TileEntity getBlockEntity(BlockPos pos) {
        return changed(pos) ? null : base.getBlockEntity(pos);
    }

    @Override
    public int getHeight() {
        return base.getHeight();
    }

    @Override
    public int getMinBuildHeight() {
        return base.getMinBuildHeight();
    }

    @Override
    public WorldBorder17 border() {
        return base.border();
    }

    @Override
    public boolean ultraWarm() {
        return base.ultraWarm();
    }

    private static final class Changes {

        private static final long GOLDEN = 0x9E3779B97F4A7C15L;

        private final Changes parent;
        private boolean frozen;
        private long[] cells;
        private BlockState17[] states;
        private int size;

        Changes(Changes parent, int expected) {
            this.parent = parent;
            int capacity = 4;
            while (capacity < 2 * expected) {
                capacity <<= 1;
            }
            this.cells = new long[capacity];
            this.states = new BlockState17[capacity];
        }

        void freeze() {
            frozen = true;
        }

        void reset(int expected) {
            int capacity = 4;
            while (capacity < 2 * expected) {
                capacity <<= 1;
            }
            if (capacity > cells.length) {
                cells = new long[capacity];
                states = new BlockState17[capacity];
            } else {
                Arrays.fill(states, null);
            }
            size = 0;
            frozen = false;
        }

        boolean frozen() {
            return frozen;
        }

        private static int slot(long cell, int mask) {
            return (int) ((cell * GOLDEN) >>> 32) & mask;
        }

        void forEach(BiConsumer<BlockPos, BlockState17> visitor) {
            for (Changes layer = this; layer != null; layer = layer.parent) {
                for (int i = 0; i < layer.cells.length; i++) {
                    if (layer.states[i] != null && get(layer.cells[i]) == layer.states[i]) {
                        visitor.accept(BlockPos.of(layer.cells[i]), layer.states[i]);
                    }
                }
            }
        }

        BlockState17 get(long cell) {
            for (Changes layer = this; layer != null; layer = layer.parent) {
                if (layer.size == 0) {
                    continue;
                }
                int mask = layer.cells.length - 1;
                for (int i = slot(cell, mask); layer.states[i] != null; i = (i + 1) & mask) {
                    if (layer.cells[i] == cell) {
                        return layer.states[i];
                    }
                }
            }
            return null;
        }

        void put(long cell, BlockState17 state) {
            int mask = cells.length - 1;
            int i = slot(cell, mask);
            while (states[i] != null) {
                if (cells[i] == cell) {
                    states[i] = state;
                    return;
                }
                i = (i + 1) & mask;
            }
            if (2 * (size + 1) > cells.length) {
                grow();
                put(cell, state);
                return;
            }
            cells[i] = cell;
            states[i] = state;
            size++;
        }

        private void grow() {
            long[] oldCells = cells;
            BlockState17[] oldStates = states;
            cells = new long[oldCells.length * 2];
            states = new BlockState17[oldStates.length * 2];
            size = 0;
            for (int i = 0; i < oldCells.length; i++) {
                if (oldStates[i] != null) {
                    put(oldCells[i], oldStates[i]);
                }
            }
        }

        boolean within(int x, int yMin, int yMax, int z) {
            for (Changes layer = this; layer != null; layer = layer.parent) {
                for (int i = 0; i < layer.cells.length; i++) {
                    if (layer.states[i] == null) {
                        continue;
                    }
                    long cell = layer.cells[i];
                    int y = BlockPos.getY(cell);
                    if (y >= yMin && y <= yMax && BlockPos.getX(cell) == x && BlockPos.getZ(cell) == z) {
                        return true;
                    }
                }
            }
            return false;
        }

        boolean within(long section) {
            for (Changes layer = this; layer != null; layer = layer.parent) {
                for (int i = 0; i < layer.cells.length; i++) {
                    if (layer.states[i] != null && SectionPos17.blockToSection(layer.cells[i]) == section) {
                        return true;
                    }
                }
            }
            return false;
        }
    }
}
