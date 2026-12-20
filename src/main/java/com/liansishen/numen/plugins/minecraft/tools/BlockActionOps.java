package com.liansishen.numen.plugins.minecraft.tools;

import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.api.area.Cells;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Call;
import com.liansishen.numen.api.sdk.EntityRef;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.sdk.Target;
import com.liansishen.numen.plugins.minecraft.task.MouseButton;
import com.liansishen.numen.plugins.minecraft.task.dig.DigCompanionTask;
import com.liansishen.numen.plugins.minecraft.task.dig.DigTaskRecord;
import com.liansishen.numen.plugins.minecraft.task.interact.InteractAtTaskRecord;
import com.liansishen.numen.plugins.minecraft.task.interact.InteractEntityTaskRecord;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.McRegistries;
import net.minecraft.world.World;
import net.minecraft.block.Block;
import com.liansishen.numen.api.compat.BlockState17;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 按键与挖的活:{@code minecraft.dig} 与 {@code minecraft.use_block/item/entity/hit} 各自认参数、造一件活,活的名字、调用 id 与期限的起点
 * 取自那次调用({@link ServerCall})。
 */
public final class BlockActionOps {

    /** dig 一次至多挖几格:帮助与快捷工具的 schema 写的范围就是它;读参数不查范围,受理时按它夹。 */
    public static final int MAX_DIG_COUNT = 256;

    /**
     * {@code dig}:挖点名的几格里要挖的,她站在原地手够得着的那些;{@code count} 可选,至多挖几格。点名的 Block 带着当时那里的方块,
     * 那一格换了别的就不挖;一格要挖的都没有(都是空气流体,或点名的方块都变了)当场拒收,工具结果直接说明——不先回"已受理"再在后台
     * 失败。手够不够得着在任务受理之前的准备里判({@link DigCompanionTask})。
     *
     * @param targets 点名的几格
     */
    public static DigTaskRecord dig(ServerCall src, List<Target> targets, Integer count) {
        NumenPlayer her = src.her();
        World level = her.getServerForPlayer();
        List<BlockPos> plain = new ArrayList<>();
        Map<BlockPos, BlockState17> named = new LinkedHashMap<>();
        for (Target target : targets) {
            if (target.block() == null) {
                plain.add(target.cell());
            } else {
                named.put(target.cell(), com.liansishen.numen.api.compat.BlockState17.of(target.block()));
            }
        }
        Cells cells = Cells.of(plain).union(Cells.seen(named, level.getTotalWorldTime()));
        String what = targets.size() == 1 ? com.liansishen.numen.api.sdk.LuaCodecs.literal(targets.get(0))
                : "the " + targets.size() + " given";
        Set<Block> kinds = new LinkedHashSet<>();
        Set<Block> scannedKinds = new LinkedHashSet<>();
        cells.forEach((x, y, z, seen) -> {
            BlockState17 now = BlockState17.of(level, new BlockPos(x, y, z));
            if (seen != null) {
                scannedKinds.add(seen.state().getBlock());
            }
            if (DigTaskRecord.wants(seen, now)) {
                kinds.add(now.getBlock());
            }
        });
        // 点名的格里已经没有要挖的了:不是写错,是那些东西不在了
        if (kinds.isEmpty()) {
            if (!scannedKinds.isEmpty()) {
                throw new ApiError(ErrorKind.NOT_FOUND, "the blocks given are all gone or have changed since they were "
                        + "seen, so I did not start", Call.of("minecraft.find_blocks", ids(scannedKinds).toArray()));
            }
            throw new ApiError(ErrorKind.NOT_FOUND, "the " + cells.size() + " cell(s) given hold nothing to dig — air "
                    + "or fluid — so I did not start", null);
        }
        int until = count == null ? DigTaskRecord.ALL : Math.clamp(count, 1, MAX_DIG_COUNT);
        return new DigTaskRecord(src, level.getTotalWorldTime(), cells, kinds, until, labelFor(kinds), what);
    }

    /** 方块 id。 */
    private static List<String> ids(Set<Block> blocks) {
        return blocks.stream().map(b -> McRegistries.blockId(b).toString()).toList();
    }

    /** Short label for messages: the first target's path (e.g. "iron_ore"), "+N" if more. */
    private static String labelFor(Set<Block> targets) {
        Block first = targets.iterator().next();
        String path = McRegistries.blockId(first).replace("minecraft:", "");
        return targets.size() == 1 ? path : path + "+" + (targets.size() - 1);
    }

    /**
     * {@code use block}({@code aim} 是那一格)与 {@code use item}({@code aim} 为 null,朝她此刻面对的方向)。
     *
     * @param holdTicks 按住几刻;0 是按一下
     * @param which     先拿到手上的那一种;用手上的为 null
     * @param sneak     按住潜行再点
     */
    public static InteractAtTaskRecord interactAt(ServerCall source, MouseButton button, BlockPos aim, int holdTicks,
                                                  Stacks.Which which, boolean sneak) {
        return interactAt(source, button, aim, holdTicks, which, sneak, null);
    }

    public static InteractAtTaskRecord interactAt(ServerCall source, MouseButton button, BlockPos aim, int holdTicks,
                                                  Stacks.Which which, boolean sneak, Direction face) {
        String bodyBound = InteractAtTaskRecord.bodyBoundReason(which == null ? null : which.item());
        if (bodyBound != null) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, bodyBound, null);
        }
        return new InteractAtTaskRecord(source, button, aim, holdTicks, which, sneak, false, face);
    }

    /** {@code use entity}:参数同 {@link #interactAt},按的是那一只实体;{@code at} 是点在它身上的哪一点(相对位置),不指定为 null。 */
    public static InteractEntityTaskRecord interactEntity(ServerCall source, MouseButton button, EntityRef entity,
                                                          int holdTicks, Stacks.Which which, boolean sneak,
                                                          com.liansishen.numen.api.compat.Vec3d at) {
        return new InteractEntityTaskRecord(source, button, entity, holdTicks, which, sneak, at, false);
    }
}
