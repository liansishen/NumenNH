package com.liansishen.numen.plugins.minecraft.pathing.drive;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;

import com.liansishen.numen.api.compat.BlockHit;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.Faces;
import com.liansishen.numen.api.entity.Hotbar;
import com.liansishen.numen.api.entity.Mouse;
import com.liansishen.numen.api.entity.Replaceable;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.plugins.minecraft.pathing.drive.Blockage.Hitch;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Edit;
import com.liansishen.numen.plugins.minecraft.pathing.plan.MoveKind;
import com.liansishen.numen.plugins.minecraft.pathing.plan.ToolChoice;
import com.liansishen.numen.plugins.minecraft.pathing.util.Entities17;

/**
 * 1.7.10 执行改动控制器：挖、放、开门、倒水/收水。
 */
final class Work {

    private final Rig rig;
    private final MoveKind move;
    private Edit current;
    private boolean poured;
    private boolean scooped;

    Work(Rig rig, MoveKind move) {
        this.rig = rig;
        this.move = move;
    }

    Edit current() {
        return current;
    }

    boolean done(Edit edit) {
        BlockState17 now = rig.world().getBlockState(edit.pos());
        return switch (edit) {
            case Edit.Dig dig -> now.getBlock() != dig.state().getBlock();
            case Edit.Place place -> now.is(place.block());
            case Edit.Door door -> DoorOpener.opened(rig.world(), door, now);
            case Edit.Catch caught -> scooped;
        };
    }

    boolean poured() {
        return poured;
    }

    Beat tick(Edit edit) {
        if (edit != current) {
            current = edit;
            if (edit instanceof Edit.Dig dig) {
                BlockState17 state = rig.world().getBlockState(dig.pos());
                rig.act(new ToolChoice(rig.snapshot()).take(rig.world().rawWorld(), dig.pos(), state, rig.hotbar).orElse(null));
            }
        }
        return switch (edit) {
            case Edit.Dig dig -> dig(dig);
            case Edit.Place place -> place(place);
            case Edit.Door door -> DoorOpener.tick(rig, door);
            case Edit.Catch caught -> poured ? scoop(caught) : pour(caught);
        };
    }

    private Beat dig(Edit.Dig edit) {
        BlockPos pos = edit.pos();
        rig.look.at(Vec3d.atCenterOf(pos));
        return switch (rig.dig(pos)) {
            case Mouse.Strike.Swinging s -> Beat.WORKED;
            case Mouse.Strike.Missed m -> Beat.IDLE;
            case Mouse.Strike.Broke broke -> {
                rig.ledger.dug(broke.pos(), broke.before());
                if (PathLog.debugging()) {
                    PathLog.debug("{} dug {} {}{}", rig.who, PathLog.pos(broke.pos()), PathLog.block(broke.before()),
                        broke.pos().equals(pos) ? "" : " (meant to dig " + PathLog.pos(pos) + ")");
                }
                yield Beat.WORKED;
            }
            case Mouse.Strike.Refused refused -> refused(rig, "dig", refused.pos(), refused.reason());
        };
    }

    private Beat place(Edit.Place edit) {
        EntityPlayerMP body = rig.entity;
        BlockPos pos = edit.pos();
        Item item = Item.getItemFromBlock(edit.block());
        if (item == null) {
            return new Beat.Blocked(new Blockage(pos, rig.world().getBlockState(pos), move, null, Hitch.NO_MATERIALS));
        }
        Hotbar.Grip grip = rig.hotbar.grip(Stacks.Which.of(item));
        rig.act(grip.action());
        if (!grip.ready()) {
            return new Beat.Blocked(new Blockage(pos, rig.world().getBlockState(pos), move, null, Hitch.NO_MATERIALS));
        }
        Faces.Face face = Faces.against(rig.world(), pos, edit.block());
        if (face == null || !pos.equals(Replaceable.landing(rig.world(), face.clicked(), face.side(), edit.block()))) {
            return new Beat.Blocked(new Blockage(pos, rig.world().getBlockState(pos), move, null, Hitch.NO_FACE));
        }
        rig.look.at(Faces.point(rig.world(), face.clicked(), face.side()));
        boolean sneaking = body.isSneaking();
        body.setSneaking(true);
        Mouse.Use use = rig.use(face.clicked(), face.side());
        body.setSneaking(sneaking);
        return switch (use) {
            case Mouse.Use.Pressed pressed when !pressed.changes().isEmpty() -> {
                rig.ledger.used(pressed.changes());
                if (PathLog.debugging()) {
                    PathLog.debug("{} placed {} {}", rig.who, PathLog.pos(pos), changes(pressed));
                }
                yield Beat.WORKED;
            }
            case Mouse.Use.Refused refused -> refused(rig, "place", refused.pos(), refused.reason());
            case Mouse.Use.Pressed pressed -> Beat.IDLE;
            case Mouse.Use.Waiting waiting -> Beat.IDLE;
        };
    }

    private Beat pour(Edit.Catch caught) {
        EntityPlayerMP body = rig.entity;
        Hotbar.Grip grip = rig.hotbar.grip(Stacks.Which.of(Items.water_bucket));
        rig.act(grip.action());
        if (!grip.ready()) {
            return new Beat.Blocked(new Blockage(caught.pos(), rig.world().getBlockState(caught.pos()), move, null,
                Hitch.NO_MATERIALS));
        }
        Faces.Face face = Faces.against(rig.world(), caught.pos(), Blocks.water);
        if (face == null) {
            return Beat.IDLE;
        }
        rig.look.at(Faces.point(rig.world(), face.clicked(), face.side()));
        BlockHit ray = rig.mouse.itemRayOn(false, face.clicked());
        if (ray == null || ray.face() != face.side()) {
            return Beat.IDLE;
        }
        return switch (rig.use(face.clicked(), face.side())) {
            case Mouse.Use.Pressed pressed when !pressed.changes().isEmpty() -> {
                rig.ledger.used(pressed.changes());
                poured = rig.world().getBlockState(caught.pos()).getFluidState().isWater();
                PathLog.info("{} poured water to break the fall {} feet {} blocks above the landing{}", rig.who,
                    changes(pressed), PathLog.num(Entities17.feetY(body) - caught.pos().getY()),
                    poured ? "" : ", the water did not land on the landing " + PathLog.pos(caught.pos()));
                yield Beat.WORKED;
            }
            case Mouse.Use.Refused refused -> refused(rig, "pour water", refused.pos(), refused.reason());
            default -> Beat.IDLE;
        };
    }

    private Beat scoop(Edit.Catch caught) {
        BlockPos pos = caught.pos();
        if (!rig.world().getBlockState(pos).getFluidState().isWater()) {
            scooped = true;
            return Beat.WORKED;
        }
        Hotbar.Grip grip = rig.hotbar.grip(Stacks.Which.of(Items.bucket));
        rig.act(grip.action());
        if (!grip.ready()) {
            return new Beat.Blocked(new Blockage(pos, rig.world().getBlockState(pos), move, null, Hitch.NO_MATERIALS));
        }
        rig.look.at(new Vec3d(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
        if (rig.mouse.itemRayOn(true, pos) == null) {
            return Beat.IDLE;
        }
        return switch (rig.use(pos.below(), Direction.UP)) {
            case Mouse.Use.Pressed pressed when !pressed.changes().isEmpty() -> {
                rig.ledger.used(pressed.changes());
                scooped = !rig.world().getBlockState(pos).getFluidState().isWater();
                PathLog.info("{} took the water back {}{}", rig.who, changes(pressed),
                    scooped ? "" : ", " + PathLog.pos(pos) + " is still water");
                yield Beat.WORKED;
            }
            case Mouse.Use.Refused refused -> refused(rig, "take water back", refused.pos(), refused.reason());
            default -> Beat.IDLE;
        };
    }

    static Beat refused(Rig rig, String what, BlockPos pos, Mouse.Refusal reason) {
        PathLog.info("{} refused: {} {} {}: {}", rig.who, what, PathLog.pos(pos),
            PathLog.block(rig.world().getBlockState(pos)), reason);
        return new Beat.Denied(pos, reason);
    }

    static String changes(Mouse.Use.Pressed pressed) {
        StringBuilder out = new StringBuilder();
        for (Mouse.Change c : pressed.changes()) {
            out.append(out.isEmpty() ? "" : "; ").append(PathLog.pos(c.pos())).append(' ').append(PathLog.block(c.before()))
                .append(" -> ").append(PathLog.block(c.after()));
        }
        return out.toString();
    }
}
