package com.liansishen.numen.plugins.gregtech;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.TaskRecord;

/**
 * 等待 GT5u 单方块机器或多方块主机变为非活跃状态（空闲）的轻量任务记录。
 */
final class GregTechWaitIdleTaskRecord extends TaskRecord<GregTechApi.WaitIdleResult> {

    final BlockPos pos;
    final int timeoutTicks;
    final int pollTicks;

    GregTechWaitIdleTaskRecord(ServerCall source, BlockPos pos, int timeoutSeconds, int pollSeconds) {
        super(source, source.her().getServerForPlayer().getTotalWorldTime() + (timeoutSeconds + 10L) * 20L);
        this.pos = pos.immutable();
        this.timeoutTicks = Math.max(20, timeoutSeconds * 20);
        this.pollTicks = Math.max(5, pollSeconds * 20);
    }

    @Override
    public String describe() {
        return getToolName() + " @" + pos.x() + "," + pos.y() + "," + pos.z();
    }

    @Override
    public Activity activity() {
        return Activity.of("numen_minecraft.activity.wait");
    }
}
