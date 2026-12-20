package com.liansishen.numen.plugins.gregtech;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.TaskRecord;

/**
 * 使用 GT 工具在指定逻辑方向（九宫格）右键 GT 机器或管道的任务记录。
 */
final class GregTechToolTaskRecord extends TaskRecord<GregTechApi.ToolActionResult> {

    private static final long TIMEOUT_TICKS = 30 * 20;

    final BlockPos pos;
    final String toolLabel;
    final Stacks.Which toolWhich;
    final Direction targetSide;
    final Direction clickFace;
    final boolean sneak;
    final boolean screwdriverAutoFace;

    GregTechToolTaskRecord(
        ServerCall source,
        BlockPos pos,
        String toolLabel,
        Stacks.Which toolWhich,
        Direction targetSide,
        Direction clickFace,
        boolean sneak,
        boolean screwdriverAutoFace) {
        super(source, source.her().getServerForPlayer().getTotalWorldTime() + TIMEOUT_TICKS);
        this.pos = pos.immutable();
        this.toolLabel = toolLabel;
        this.toolWhich = toolWhich;
        this.targetSide = targetSide;
        this.clickFace = clickFace;
        this.sneak = sneak;
        this.screwdriverAutoFace = screwdriverAutoFace;
    }

    @Override
    public String describe() {
        return getToolName() + " " + toolLabel + " @" + pos.x() + "," + pos.y() + "," + pos.z()
            + (targetSide != null ? " side=" + targetSide.getName() : "")
            + (sneak ? " sneak" : "");
    }

    @Override
    public Activity activity() {
        return Activity.of("numen_minecraft.activity.click_block_right", pos.x(), pos.y(), pos.z());
    }
}
