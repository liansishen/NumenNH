package com.liansishen.numen.plugins.gregtech;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.task.Task;
import com.liansishen.numen.api.task.TaskResult;
import com.liansishen.numen.api.task.TaskState;
import com.liansishen.numen.plugins.gregtech.GregTechApi.WaitIdleResult;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/**
 * 非侵入式轮询 GT 机器是否完成当前加工，避免脚本层手写几十次 {@code wait + machine} 占用 {@code ScriptLimits.COMMANDS}。
 */
final class GregTechWaitIdleTask implements Task {

    private final GregTechWaitIdleTaskRecord record;
    private int ticks;
    private WaitIdleResult result;
    private String message = "done";

    GregTechWaitIdleTask(NumenPlayer player, GregTechWaitIdleTaskRecord record) {
        this.record = record;
    }

    @Override
    public String name() {
        return record.describe();
    }

    @Override
    public TaskState tick(NumenPlayer companion) {
        WorldServer world = companion.getServerForPlayer();
        if (ticks > 0 && ticks % record.pollTicks != 0 && ticks < record.timeoutTicks) {
            ticks++;
            return TaskState.RUNNING;
        }
        TileEntity te = world.getTileEntity(record.pos.x(), record.pos.y(), record.pos.z());
        if (!(te instanceof IGregTechTileEntity gtTe) || !gtTe.canAccessData()) {
            message = "no accessible GregTech machine at " + record.pos.x() + "," + record.pos.y() + "," + record.pos.z();
            return TaskState.FAILED;
        }
        boolean active = gtTe.isActive();
        int progress = gtTe.getProgress();
        int maxProgress = gtTe.getMaxProgress();
        long waitedMs = ticks * 50L;
        if (!active && (progress == 0 || progress >= maxProgress)) {
            result = new WaitIdleResult(true, false, false, progress, maxProgress, waitedMs / 1000.0);
            message = "machine idle at " + record.pos.x() + "," + record.pos.y() + "," + record.pos.z()
                + " after " + (waitedMs / 1000.0) + "s";
            return TaskState.SUCCESS;
        }
        if (ticks >= record.timeoutTicks) {
            result = new WaitIdleResult(false, true, active, progress, maxProgress, waitedMs / 1000.0);
            message = "timed out waiting for machine idle at " + record.pos.x() + "," + record.pos.y() + "," + record.pos.z()
                + " (" + progress + "/" + maxProgress + ")";
            return TaskState.SUCCESS;
        }
        ticks++;
        return TaskState.RUNNING;
    }

    @Override
    public void stop(NumenPlayer companion, StopReason why) {}

    @Override
    public TaskResult result(TaskState terminal) {
        if (terminal == TaskState.SUCCESS && result != null) {
            return TaskResult.ok(message, result);
        }
        if (terminal == TaskState.CANCELLED) {
            return TaskResult.cancelled(message);
        }
        return TaskResult.fail(message);
    }
}
