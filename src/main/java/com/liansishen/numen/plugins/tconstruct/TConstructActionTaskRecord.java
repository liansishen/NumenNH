package com.liansishen.numen.plugins.tconstruct;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.TaskRecord;

/**
 * 匠魂铸造台/盆、浇筑口与焦黑储罐无 GUI 走近交互任务记录。
 */
final class TConstructActionTaskRecord extends TaskRecord<TConstructApi.ActionResult> {

    private static final long TIMEOUT_TICKS = 90 * 20;

    enum ActionKind {
        PUT_CAST,
        TAKE_CASTING,
        POUR,
        FILL_FUEL
    }

    final ActionKind kind;
    final BlockPos pos;
    final Stacks.Which itemFilter;
    final String takeKind;
    final String fluidQuery;
    final boolean waitPour;
    final boolean stopPour;
    final int count;

    TConstructActionTaskRecord(
        ServerCall source,
        ActionKind kind,
        BlockPos pos,
        Stacks.Which itemFilter,
        String takeKind,
        String fluidQuery,
        boolean waitPour,
        boolean stopPour,
        int count) {
        super(source, source.her().getServerForPlayer().getTotalWorldTime() + TIMEOUT_TICKS);
        this.kind = kind;
        this.pos = pos.immutable();
        this.itemFilter = itemFilter;
        this.takeKind = takeKind;
        this.fluidQuery = fluidQuery;
        this.waitPour = waitPour;
        this.stopPour = stopPour;
        this.count = count;
    }

    @Override
    public String describe() {
        return getToolName() + " " + kind.name().toLowerCase() + " @" + pos.x() + "," + pos.y() + "," + pos.z();
    }

    @Override
    public Activity activity() {
        return Activity.of("numen_minecraft.activity.click_block_right", pos.x(), pos.y(), pos.z());
    }
}
