package com.liansishen.numen.plugins.minecraft.pathing.drive;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.Mouse;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Edit;
import com.liansishen.numen.plugins.minecraft.pathing.world.Semantics;

/**
 * 1.7.10 开关门子控制器：使用 metadata 开合位判定。
 */
final class DoorOpener {

    private DoorOpener() {}

    static boolean opened(LiveWorld world, Edit.Door door, BlockState17 now) {
        if (!now.is(door.state().getBlock()) || !Semantics.openableByHand(now)) {
            return false;
        }
        return Semantics.isOpen(world, door.pos(), now) != Semantics.isOpenMeta(door.state());
    }

    static Beat tick(Rig rig, Edit.Door door) {
        BlockPos pos = door.pos();
        rig.look.at(Vec3d.atCenterOf(pos));
        boolean sneaking = rig.entity.isSneaking();
        rig.entity.setSneaking(false);
        Mouse.Use use = rig.use(pos, null);
        rig.entity.setSneaking(sneaking);
        return switch (use) {
            case Mouse.Use.Pressed pressed when !pressed.changes().isEmpty() -> {
                rig.ledger.used(pressed.changes());
                if (PathLog.debugging()) {
                    PathLog.debug("{} door {}", rig.who, Work.changes(pressed));
                }
                yield Beat.WORKED;
            }
            case Mouse.Use.Refused refused -> Work.refused(rig, "door", refused.pos(), refused.reason());
            case Mouse.Use.Pressed pressed -> Beat.IDLE;
            case Mouse.Use.Waiting waiting -> Beat.IDLE;
        };
    }
}
