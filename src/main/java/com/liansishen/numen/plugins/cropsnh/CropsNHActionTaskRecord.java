package com.liansishen.numen.plugins.cropsnh;

import com.gtnewhorizon.cropsnh.api.ICropCard;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.TaskRecord;

/**
 * CropsNH 作物架走近交互异步任务记录。
 */
final class CropsNHActionTaskRecord extends TaskRecord<CropsNHApi.ActionResult> {

    private static final long TIMEOUT_TICKS = 35 * 20;

    enum ActionKind {
        PLACE_STICKS,
        PLANT,
        SCAN_LENS,
        HARVEST,
        WEED,
        UPROOT,
        APPLY
    }

    final ActionKind kind;
    final BlockPos pos;
    final boolean cross;
    final Integer seedSlot;
    final Stacks.Which itemFilter;
    final ICropCard wantedCrop;
    final boolean unanalyzedOnly;
    final String prefer;
    final boolean useSpade;
    final String applyKind;
    final int times;

    CropsNHActionTaskRecord(
        ServerCall source,
        ActionKind kind,
        BlockPos pos,
        boolean cross,
        Integer seedSlot,
        Stacks.Which itemFilter,
        ICropCard wantedCrop,
        boolean unanalyzedOnly,
        String prefer,
        boolean useSpade,
        String applyKind,
        int times) {
        super(source, source.her().getServerForPlayer().getTotalWorldTime() + TIMEOUT_TICKS);
        this.kind = kind;
        this.pos = pos.immutable();
        this.cross = cross;
        this.seedSlot = seedSlot;
        this.itemFilter = itemFilter;
        this.wantedCrop = wantedCrop;
        this.unanalyzedOnly = unanalyzedOnly;
        this.prefer = prefer;
        this.useSpade = useSpade;
        this.applyKind = applyKind;
        this.times = times;
    }

    @Override
    public String describe() {
        return getToolName() + " " + kind.name().toLowerCase() + " @" + pos.x() + "," + pos.y() + "," + pos.z();
    }

    @Override
    public Activity activity() {
        String key = kind == ActionKind.UPROOT
            ? "numen_minecraft.activity.click_block_left"
            : "numen_minecraft.activity.click_block_right";
        return Activity.of(key, pos.x(), pos.y(), pos.z());
    }
}
