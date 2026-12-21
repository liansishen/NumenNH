package com.liansishen.numen.plugins.thaumcraft;

import java.util.List;
import java.util.Optional;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.TaskRecord;

/**
 * 神秘时代（Thaumcraft 4）Phase 2 长时交互任务记录：
 * 研究台（生成笔记、合成要素、解谜、复制）、源质蒸馏/转移/配置与注魔祭坛。
 */
final class ThaumcraftPhase2TaskRecord extends TaskRecord<ThaumcraftPhase2Lookups.Phase2ActionResult> {

    private static final long DEFAULT_TIMEOUT_TICKS = 120 * 20L;

    enum ActionKind {
        CREATE_RESEARCH_NOTE,
        COMBINE_ASPECTS,
        RESEARCH_SOLVE,
        DUPLICATE_RESEARCH,
        ESSENTIA_SMELT,
        ESSENTIA_TRANSFER,
        ESSENTIA_CONFIGURE,
        PEDESTAL_OP,
        INFUSION_START
    }

    record HexPlacement(int q, int r, String aspect) {}

    final ActionKind kind;
    final BlockPos pos;
    final String researchKey;
    final String aspect1;
    final String aspect2;
    final int count;
    final int fuelCount;
    final Optional<Stacks.Which> itemFilter;
    final Optional<Stacks.Which> fuelFilter;
    final List<HexPlacement> placements;
    final boolean autoSolve;
    final boolean takeNote;
    final String mode;
    final Optional<Stacks.Which> wandFilter;
    final Optional<String> wandQuery;
    final boolean activateOnly;
    final int maxInstability;
    final boolean ignoreEssentiaCheck;
    final boolean waitCompletion;
    final int timeoutSeconds;

    ThaumcraftPhase2TaskRecord(
        ServerCall source,
        ActionKind kind,
        BlockPos pos,
        String researchKey,
        String aspect1,
        String aspect2,
        int count,
        int fuelCount,
        Optional<Stacks.Which> itemFilter,
        Optional<Stacks.Which> fuelFilter,
        List<HexPlacement> placements,
        boolean autoSolve,
        boolean takeNote,
        String mode,
        Optional<Stacks.Which> wandFilter,
        Optional<String> wandQuery,
        boolean activateOnly,
        int maxInstability,
        boolean ignoreEssentiaCheck,
        boolean waitCompletion,
        int timeoutSeconds) {
        super(
            source,
            source.her().getServerForPlayer().getTotalWorldTime()
                + Math.max(DEFAULT_TIMEOUT_TICKS, (timeoutSeconds + 30L) * 20L));
        this.kind = kind;
        this.pos = pos == null ? null : pos.immutable();
        this.researchKey = researchKey;
        this.aspect1 = aspect1;
        this.aspect2 = aspect2;
        this.count = count;
        this.fuelCount = fuelCount;
        this.itemFilter = itemFilter == null ? Optional.empty() : itemFilter;
        this.fuelFilter = fuelFilter == null ? Optional.empty() : fuelFilter;
        this.placements = placements == null ? List.of() : placements;
        this.autoSolve = autoSolve;
        this.takeNote = takeNote;
        this.mode = mode;
        this.wandFilter = wandFilter == null ? Optional.empty() : wandFilter;
        this.wandQuery = wandQuery == null ? Optional.empty() : wandQuery;
        this.activateOnly = activateOnly;
        this.maxInstability = maxInstability;
        this.ignoreEssentiaCheck = ignoreEssentiaCheck;
        this.waitCompletion = waitCompletion;
        this.timeoutSeconds = timeoutSeconds;
    }

    @Override
    public String describe() {
        String loc = pos != null ? (" @" + pos.x() + "," + pos.y() + "," + pos.z()) : "";
        return getToolName() + " " + kind.name().toLowerCase() + loc;
    }

    @Override
    public Activity activity() {
        if (pos != null) {
            return Activity.of("numen_minecraft.activity.click_block_right", pos.x(), pos.y(), pos.z());
        }
        return Activity.of("numen_minecraft.activity.use_item");
    }
}
