package com.liansishen.numen.api.entity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockHit;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.Vec3d;

/**
 * 1.7.10 服务端假人的鼠标（左键挖掘/攻击、右键方块/实体/物品自用）。
 */
public class Mouse {

    public sealed interface Refusal {

        record Denied(Object verdict, String detail) implements Refusal {}

        record Asks(Object verdict, Object consentItem, String detail) implements Refusal {}

        record Server() implements Refusal {}

        Refusal SERVER = new Server();

        static Refusal check(NumenPlayer companion, WorldServer world, ActionGate.Request request) {
            ActionGate.Decision decision = ActionGate.current().check(companion, world, request);
            if (decision instanceof ActionGate.Decision.Allow) {
                return null;
            }
            if (decision instanceof ActionGate.Decision.Deny deny) {
                return new Denied(deny.verdict(), deny.reason());
            }
            if (decision instanceof ActionGate.Decision.Ask ask) {
                return new Asks(ask.verdict(), ask.consentItem(), ask.reason());
            }
            return null;
        }
    }

    public sealed interface Strike {

        record Swinging() implements Strike {}

        record Broke(BlockPos pos, BlockState17 before) implements Strike {}

        record Refused(BlockPos pos, Refusal reason) implements Strike {}

        record Missed() implements Strike {}

        Strike SWINGING = new Swinging();
        Strike MISSED = new Missed();
    }

    public sealed interface Blow {

        record Landed(Entity target) implements Blow {}

        record Refused(Entity target, Refusal reason) implements Blow {}

        record Missed() implements Blow {}

        Blow MISSED = new Missed();
    }

    public sealed interface Use {

        record Waiting() implements Use {}

        record Pressed(Answer answer, List<Change> changes, boolean opened) implements Use {

            public Pressed {
                changes = List.copyOf(changes);
            }
        }

        record Refused(BlockPos pos, Refusal reason) implements Use {}

        enum Answer {
            TAKEN,
            FAILED,
            IGNORED
        }

        Use WAITING = new Waiting();
    }

    public record Change(BlockPos pos, BlockState17 before, BlockState17 after) {}

    private final EntityPlayerMP body;
    private final ClientPackets packets;
    private BlockPos destroying;
    private ItemStack destroyingItem;
    private float progress;
    private BlockPos stopped;
    private BlockState17 stoppedState;

    public Mouse(EntityPlayerMP body) {
        this.body = body;
        this.packets = new ClientPackets(body);
    }

    public boolean reaches(BlockPos pos) {
        double range = this.body.theItemInWorldManager.getBlockReachDistance() + 1.0D;
        return Reach.reaches(NumenPlayer.eyePosition(this.body), pos, range);
    }

    public boolean reaches(Entity target) {
        if (target == null || target.isDead || !target.isEntityAlive()) {
            return false;
        }
        double range = this.body.theItemInWorldManager.isCreative() ? 6.0D : 4.0D;
        return Reach.reaches(NumenPlayer.eyePosition(this.body), target.boundingBox, range);
    }

    public BlockHit aim(BlockPos pos, Direction face) {
        Direction side = face != null ? face : Faces.toward(this.body.worldObj, NumenPlayer.eyePosition(this.body), pos);
        return BlockHit.hit(pos, side, Faces.point(this.body.worldObj, pos, side));
    }

    public static BlockHit itemRay(EntityPlayerMP body, boolean stopOnLiquid) {
        Vec3d eye = NumenPlayer.eyePosition(body);
        Vec3d look = Vec3d.fromMc(body.getLook(1.0F));
        double reach = body.theItemInWorldManager.getBlockReachDistance();
        Vec3d end = eye.add(look.scale(reach));
        MovingObjectPosition mop = body.worldObj.func_147447_a(eye.toMc(), end.toMc(), stopOnLiquid, !stopOnLiquid,
            false);
        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            return BlockHit.missed(end, Direction.UP, BlockPos.of(end));
        }
        return BlockHit.hit(
            new BlockPos(mop.blockX, mop.blockY, mop.blockZ),
            Direction.fromIndex(mop.sideHit),
            Vec3d.fromMc(mop.hitVec));
    }

    public BlockHit itemRayOn(boolean stopOnLiquid, BlockPos pos) {
        BlockHit hit = itemRay(this.body, stopOnLiquid);
        return hit.isHit() && hit.pos().equals(pos) ? hit : null;
    }

    public boolean digging() {
        return this.destroying != null;
    }

    public float progress() {
        return this.progress;
    }

    public boolean stopSent() {
        return this.stopped != null;
    }

    public BlockPos pressing() {
        return this.destroying;
    }

    public Strike dig(BlockPos target) {
        WorldServer world = this.body.getServerForPlayer();
        if (this.stopped != null && !sameBlock(BlockState17.of(world, this.stopped), this.stoppedState)) {
            BlockPos pos = this.stopped;
            BlockState17 before = this.stoppedState;
            forget();
            return new Strike.Broke(pos, before);
        }
        if (!reaches(target)) {
            release();
            return Strike.MISSED;
        }
        BlockHit hit = aim(target, null);
        BlockPos pos = hit.pos();
        BlockState17 state = BlockState17.of(world, pos);
        if (!pos.equals(this.destroying)) {
            Refusal refusal = refusal(ActionGate.Request.breakBlock(pos, state));
            if (refusal != null) {
                release();
                return new Strike.Refused(pos, refusal);
            }
        }
        if (this.body.theItemInWorldManager.isCreative()) {
            this.body.swingItem();
            this.packets.startDestroyBlock(pos, hit.face());
            return landed(world, pos, state);
        }
        ItemStack held = this.body.getCurrentEquippedItem();
        if (this.destroying == null || !this.destroying.equals(pos) || !Stacks.sameKind(held, this.destroyingItem)) {
            return start(world, pos, hit.face(), state, held);
        }
        if (state.isAir()) {
            forget();
            return Strike.SWINGING;
        }
        this.progress += state.block().getPlayerRelativeBlockHardness(this.body, world, pos.x(), pos.y(), pos.z());
        this.body.swingItem();
        if (this.progress < 1.0F) {
            return Strike.SWINGING;
        }
        this.progress = 0.0F;
        this.packets.stopDestroyBlock(pos);
        if (!sameBlock(BlockState17.of(world, pos), state)) {
            forget();
            return new Strike.Broke(pos, state);
        }
        if (this.stopped != null) {
            forget();
            return new Strike.Refused(pos, Refusal.SERVER);
        }
        this.stopped = pos;
        this.stoppedState = state;
        return Strike.SWINGING;
    }

    private void forget() {
        this.destroying = null;
        this.destroyingItem = null;
        this.progress = 0.0F;
        this.stopped = null;
        this.stoppedState = null;
    }

    private Strike start(WorldServer world, BlockPos pos, Direction face, BlockState17 state, ItemStack held) {
        release();
        this.body.swingItem();
        float step = state.isAir() ? 0.0F
            : state.block().getPlayerRelativeBlockHardness(this.body, world, pos.x(), pos.y(), pos.z());
        boolean instant = !state.isAir() && step >= 1.0F;
        this.packets.startDestroyBlock(pos, face);
        if (instant) {
            return landed(world, pos, state);
        }
        this.destroying = pos;
        this.destroyingItem = Stacks.copyOne(held);
        this.progress = 0.0F;
        return Strike.SWINGING;
    }

    private static Strike landed(WorldServer world, BlockPos pos, BlockState17 before) {
        return !sameBlock(BlockState17.of(world, pos), before) ? new Strike.Broke(pos, before)
            : new Strike.Refused(pos, Refusal.SERVER);
    }

    public void release() {
        if (this.destroying != null && this.stopped == null) {
            this.packets.abortDestroyBlock(this.destroying);
        }
        forget();
    }

    public Blow attack(Entity target) {
        if (!reaches(target)) {
            return Blow.MISSED;
        }
        Refusal refusal = refusal(ActionGate.Request.attackEntity(target, BlockPos.of(target.posX, target.posY, target.posZ)));
        if (refusal != null) {
            return new Blow.Refused(target, refusal);
        }
        this.body.setSprinting(false);
        this.body.attackTargetEntityWithCurrentItem(target);
        this.body.swingItem();
        return new Blow.Landed(target);
    }

    public Use use(BlockPos pos, Direction face, boolean itemFallthrough) {
        if (digging() || !reaches(pos)) {
            return Use.WAITING;
        }
        return use(aim(pos, face), itemFallthrough);
    }

    public Use use(BlockHit hit, boolean itemFallthrough) {
        if (hit == null || digging() || !reaches(hit.pos())) {
            return Use.WAITING;
        }
        WorldServer world = this.body.getServerForPlayer();
        BlockPos pos = hit.pos();
        BlockState17 state = BlockState17.of(world, pos);
        Refusal useBlockRefusal = refusal(ActionGate.Request.useBlock(pos, state));
        if (useBlockRefusal != null) {
            return new Use.Refused(pos, useBlockRefusal);
        }
        return pressBlock(world, hit, itemFallthrough);
    }

    public Use use(Entity target, boolean itemFallthrough) {
        if (digging() || !reaches(target)) {
            return Use.WAITING;
        }
        BlockPos pos = BlockPos.of(target.posX, target.posY, target.posZ);
        Refusal useEntityRefusal = refusal(ActionGate.Request.useEntity(target, pos));
        if (useEntityRefusal != null) {
            return new Use.Refused(pos, useEntityRefusal);
        }
        Container menuBefore = this.body.openContainer;
        Use.Answer answer = Use.Answer.IGNORED;
        if (this.body.interactWith(target)) {
            answer = Use.Answer.TAKEN;
        } else if (itemFallthrough && !Stacks.isEmpty(this.body.getCurrentEquippedItem())) {
            Refusal heldRefusal = useHeldItem(pos);
            if (heldRefusal != null) {
                return new Use.Refused(pos, heldRefusal);
            }
            if (tryUseCurrentItem(this.body.getServerForPlayer())) {
                answer = Use.Answer.TAKEN;
            }
        }
        boolean opened = this.body.openContainer != menuBefore && this.body.openContainer != this.body.inventoryContainer;
        return new Use.Pressed(answer, List.of(), opened);
    }

    public Use useItem() {
        if (digging()) {
            return Use.WAITING;
        }
        ItemStack held = this.body.getCurrentEquippedItem();
        if (Stacks.isEmpty(held)) {
            return new Use.Pressed(Use.Answer.IGNORED, List.of(), false);
        }
        BlockPos pos = BlockPos.of(this.body.posX, this.body.posY, this.body.posZ);
        Refusal heldRefusal = useHeldItem(pos);
        if (heldRefusal != null) {
            return new Use.Refused(pos, heldRefusal);
        }
        Container menuBefore = this.body.openContainer;
        boolean ok = tryUseCurrentItem(this.body.getServerForPlayer());
        boolean opened = this.body.openContainer != menuBefore && this.body.openContainer != this.body.inventoryContainer;
        return new Use.Pressed(ok ? Use.Answer.TAKEN : Use.Answer.IGNORED, List.of(), opened);
    }

    public void stopUse() {
        if (this.body.isUsingItem()) {
            this.body.stopUsingItem();
        }
    }

    public void releaseAll() {
        release();
        stopUse();
    }

    private Use pressBlock(WorldServer world, BlockHit hit, boolean itemFallthrough) {
        Container menuBefore = this.body.openContainer;
        Map<BlockPos, BlockState17> before = around(world, hit);
        ItemStack held = this.body.getCurrentEquippedItem();
        BlockPos pos = hit.pos();
        float hitX = (float) (hit.location().x() - pos.x());
        float hitY = (float) (hit.location().y() - pos.y());
        float hitZ = (float) (hit.location().z() - pos.z());
        Use.Answer answer = Use.Answer.IGNORED;
        if (this.body.theItemInWorldManager.activateBlockOrUseItem(
            this.body,
            world,
            held,
            pos.x(),
            pos.y(),
            pos.z(),
            hit.face().index(),
            hitX,
            hitY,
            hitZ)) {
            cleanupDepletedHeld();
            this.body.swingItem();
            answer = Use.Answer.TAKEN;
        } else if (itemFallthrough && !Stacks.isEmpty(this.body.getCurrentEquippedItem())) {
            cleanupDepletedHeld();
            Refusal heldRefusal = useHeldItem(pos);
            if (heldRefusal != null) {
                return new Use.Refused(pos, heldRefusal);
            }
            if (tryUseCurrentItem(world)) {
                answer = Use.Answer.TAKEN;
            }
        } else {
            cleanupDepletedHeld();
        }

        List<Change> changes = new ArrayList<>();
        before.forEach((p, was) -> {
            BlockState17 now = BlockState17.of(world, p);
            if (!was.equals(now)) {
                changes.add(new Change(p, was, now));
            }
        });
        boolean opened = this.body.openContainer != menuBefore && this.body.openContainer != this.body.inventoryContainer;
        return new Use.Pressed(answer, changes, opened);
    }

    private Refusal useHeldItem(BlockPos pos) {
        ItemStack held = this.body.getCurrentEquippedItem();
        if (Stacks.isEmpty(held)) {
            return null;
        }
        return refusal(ActionGate.Request.useItem(held.getItem(), pos));
    }

    private boolean tryUseCurrentItem(WorldServer world) {
        ItemStack held = this.body.getCurrentEquippedItem();
        if (Stacks.isEmpty(held)) {
            return false;
        }
        boolean used = this.body.theItemInWorldManager.tryUseItem(this.body, world, held);
        cleanupDepletedHeld();
        if (used) {
            this.body.swingItem();
        }
        return used;
    }

    private void cleanupDepletedHeld() {
        ItemStack current = this.body.inventory.getCurrentItem();
        if (current != null && current.stackSize <= 0) {
            this.body.inventory.mainInventory[this.body.inventory.currentItem] = null;
        }
    }

    private static Map<BlockPos, BlockState17> around(WorldServer world, BlockHit hit) {
        Map<BlockPos, BlockState17> out = new LinkedHashMap<>();
        for (BlockPos center : new BlockPos[] { hit.pos(), hit.pos().relative(hit.face()) }) {
            for (int dy = -1; dy <= 1; dy++) {
                BlockPos p = center.offset(0, dy, 0);
                out.putIfAbsent(p, BlockState17.of(world, p));
            }
        }
        return out;
    }

    private static boolean sameBlock(BlockState17 a, BlockState17 b) {
        return a.equals(b);
    }

    private Refusal refusal(ActionGate.Request request) {
        if (!(this.body instanceof NumenPlayer companion)) {
            return null;
        }
        return Refusal.check(companion, companion.getServerForPlayer(), request);
    }
}
