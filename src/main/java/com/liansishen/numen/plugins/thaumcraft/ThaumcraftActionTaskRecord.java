package com.liansishen.numen.plugins.thaumcraft;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.TaskRecord;

/**
 * 神秘时代第一阶段长时交互任务记录。
 */
final class ThaumcraftActionTaskRecord extends TaskRecord<NumenThaumcraftApi.ActionResult> {

    private static final long TIMEOUT_TICKS = 90 * 20;

    enum ActionKind {
        SCAN_BLOCK,
        SCAN_ENTITY,
        SCAN_ITEM,
        CHARGE_WAND,
        ARCANE_CRAFT,
        CRUCIBLE_FILL_WATER,
        CRUCIBLE_CRAFT
    }

    final ActionKind kind;
    final BlockPos pos;
    final UUID entityUuid;
    final Stacks.Which itemFilter;
    final Optional<Stacks.Which> wandFilter;
    final Optional<String> wandQuery;
    final Optional<String> aspectFilter;
    final int minKeep;
    final int count;
    final Map<Integer, Stacks.Which> gridSlots;
    final String recipeQuery;
    final List<Stacks.Which> crucibleInputs;
    final Optional<Stacks.Which> catalystFilter;
    final int maxFlux;

    ThaumcraftActionTaskRecord(
        ServerCall source,
        ActionKind kind,
        BlockPos pos,
        UUID entityUuid,
        Stacks.Which itemFilter,
        Optional<Stacks.Which> wandFilter,
        Optional<String> wandQuery,
        Optional<String> aspectFilter,
        int minKeep,
        int count,
        Map<Integer, Stacks.Which> gridSlots,
        String recipeQuery,
        List<Stacks.Which> crucibleInputs,
        Optional<Stacks.Which> catalystFilter,
        int maxFlux) {
        super(source, source.her().getServerForPlayer().getTotalWorldTime() + TIMEOUT_TICKS);
        this.kind = kind;
        this.pos = pos == null ? null : pos.immutable();
        this.entityUuid = entityUuid;
        this.itemFilter = itemFilter;
        this.wandFilter = wandFilter == null ? Optional.empty() : wandFilter;
        this.wandQuery = wandQuery == null ? Optional.empty() : wandQuery;
        this.aspectFilter = aspectFilter == null ? Optional.empty() : aspectFilter;
        this.minKeep = minKeep;
        this.count = count;
        this.gridSlots = gridSlots == null ? Map.of() : gridSlots;
        this.recipeQuery = recipeQuery;
        this.crucibleInputs = crucibleInputs == null ? List.of() : crucibleInputs;
        this.catalystFilter = catalystFilter == null ? Optional.empty() : catalystFilter;
        this.maxFlux = maxFlux;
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
