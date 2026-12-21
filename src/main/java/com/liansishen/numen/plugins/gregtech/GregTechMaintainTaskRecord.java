package com.liansishen.numen.plugins.gregtech;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.TaskRecord;

/**
 * GT5u 多方块维护仓修护任务记录（支持传入控制器或维护仓坐标）。
 */
final class GregTechMaintainTaskRecord extends TaskRecord<GregTechApi.MaintainResult> {

    private static final long TIMEOUT_TICKS = 30 * 20;

    final BlockPos pos;
    final String ductTapeMode;

    GregTechMaintainTaskRecord(ServerCall source, BlockPos pos, String ductTapeMode) {
        super(source, source.her().getServerForPlayer().getTotalWorldTime() + TIMEOUT_TICKS);
        this.pos = pos.immutable();
        this.ductTapeMode = ductTapeMode;
    }

    @Override
    public String describe() {
        return getToolName() + " @" + pos.x() + "," + pos.y() + "," + pos.z() + " duct_tape=" + ductTapeMode;
    }

    @Override
    public Activity activity() {
        return Activity.of("numen_minecraft.activity.click_block_right", pos.x(), pos.y(), pos.z());
    }
}
