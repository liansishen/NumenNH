package com.liansishen.numen.plugins.minecraft.pathing.world;

import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.plugins.minecraft.pathing.world.Semantics.Kind;

/**
 * 每种方块状态一个预先算好的标志字（1.7.10 版：使用 {@link Semantics#speedFactor(BlockState17)} 与 {@link Semantics#jumpFactor(BlockState17)}）。
 */
public final class CellFlags {

    public static final int PASS = 1;
    public static final int WHOLE = 2;
    public static final int FALLING = 4;
    public static final int UNLOADED = 8;
    public static final int WET = 16;
    public static final int CLIMBISH = 32;
    public static final int HARMFUL = 64;
    public static final int FLUID = 128;

    public static final int AIR = PASS;

    private static final int FALLING_KIND = Semantics.bit(Kind.FALLING);
    private static final int HARMFUL_KINDS = Semantics.bit(Kind.LAVA) | Semantics.bit(Kind.HAZARD);

    private static final StateTable<Integer> FLAGS = new StateTable<>(CellFlags::compute, Semantics::revision);

    private CellFlags() {}

    public static int of(BlockState17 state) {
        return state == null || state.isAir() ? AIR : FLAGS.of(state);
    }

    private static int compute(BlockState17 state) {
        int flags = 0;
        if (Semantics.wet(state)) {
            flags |= WET;
        }
        if (Semantics.mayClimb(state)) {
            flags |= CLIMBISH;
        }
        int kinds = Semantics.stateMask(state);
        if ((kinds & HARMFUL_KINDS) != 0) {
            flags |= HARMFUL;
        }
        boolean fluid = !state.getFluidState().isEmpty();
        if (fluid) {
            flags |= FLUID;
        }
        boolean plain = !fluid && Semantics.speedFactor(state) == 1.0F && Semantics.jumpFactor(state) == 1.0F;
        if (plain && kinds == 0 && Boxes.empty(state)) {
            flags |= PASS;
        } else if (plain && (kinds & ~FALLING_KIND) == 0 && Boxes.whole(state)) {
            flags |= WHOLE | ((kinds & FALLING_KIND) != 0 ? FALLING : 0);
        }
        return flags;
    }
}
