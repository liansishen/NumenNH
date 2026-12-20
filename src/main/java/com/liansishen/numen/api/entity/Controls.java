package com.liansishen.numen.api.entity;

import java.util.EnumSet;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.potion.Potion;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.Vec3d;

/**
 * 1.7.10 服务端假人的键盘状态机与物理输入应用层（裁撤鞘翅/爬行/水下疾跑）。
 */
public final class Controls {

    public enum Key {
        FORWARD,
        BACK,
        LEFT,
        RIGHT,
        JUMP,
        SNEAK,
        SPRINT
    }

    private static final float SNEAK_SLOWDOWN = 0.3F;
    private static final double SPRINT_IMPULSE = 0.8;
    private static final float USING_ITEM_SLOWDOWN = 0.2F;
    private static final double SINK = -0.04;
    private static final double PUSH_OUT = 0.1;
    public static final int DOUBLE_TAP = 7;
    public static final float FLY_LIFT = 3.0F;

    private static final EnumSet<Key> MOVING = EnumSet.of(Key.FORWARD, Key.BACK, Key.LEFT, Key.RIGHT, Key.JUMP,
        Key.SPRINT);
    private static final Direction[] SIDES = { Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH };

    private final EnumSet<Key> held = EnumSet.noneOf(Key.class);
    private boolean jumpedBefore;
    private int doubleTap;
    private double impulseX;
    private double impulseZ;
    private Vec3d settled;
    private boolean carried;

    public void press(Key key) {
        this.held.add(key);
    }

    public void release(Key key) {
        this.held.remove(key);
    }

    public void set(Key key, boolean down) {
        if (down) {
            this.held.add(key);
        } else {
            this.held.remove(key);
        }
    }

    public boolean held(Key key) {
        return this.held.contains(key);
    }

    public boolean jumpWouldToggleFlight() {
        return this.doubleTap > 0 && !held(Key.JUMP);
    }

    public void impulse(double x, double z) {
        this.impulseX = x;
        this.impulseZ = z;
    }

    public void releaseAll() {
        this.held.clear();
        impulse(0, 0);
    }

    public void stop() {
        this.held.removeAll(MOVING);
        impulse(0, 0);
    }

    void apply(EntityPlayerMP body) {
        boolean pressed = held(Key.JUMP) && !this.jumpedBefore;
        this.jumpedBefore = held(Key.JUMP);
        push(body);
        pushOutOfBlocks(body);

        float forward = axis(Key.FORWARD, Key.BACK);
        float left = axis(Key.LEFT, Key.RIGHT);
        if (held(Key.SNEAK) && !body.capabilities.isFlying) {
            forward *= SNEAK_SLOWDOWN;
            left *= SNEAK_SLOWDOWN;
        }
        if (body.isUsingItem() && body.ridingEntity == null) {
            forward *= USING_ITEM_SLOWDOWN;
            left *= USING_ITEM_SLOWDOWN;
        }
        body.moveForward = forward;
        body.moveStrafing = left;
        body.setJumping(held(Key.JUMP));
        body.setSneaking(held(Key.SNEAK));

        sprint(body, forward);
        toggleFlight(body, pressed);

        if (body.isInWater() && held(Key.SNEAK)) {
            body.motionY += SINK;
        }
        if (body.capabilities.isFlying) {
            lift(body);
        }
        if (this.doubleTap > 0) {
            this.doubleTap--;
        }
    }

    void afterTick(EntityPlayerMP body) {
        if (body.capabilities.isFlying && body.onGround) {
            new ClientPackets(body).flying(false);
        }
        this.settled = new Vec3d(body.motionX, body.motionY, body.motionZ);
    }

    private boolean toggleFlight(EntityPlayerMP body, boolean pressed) {
        if (!body.capabilities.allowFlying || !pressed) {
            return false;
        }
        if (this.doubleTap == 0) {
            this.doubleTap = DOUBLE_TAP;
            return false;
        }
        boolean nextFlying = !body.capabilities.isFlying;
        new ClientPackets(body).flying(nextFlying);
        if (nextFlying && body.onGround) {
            body.motionY = 0.42D;
        }
        this.doubleTap = 0;
        return true;
    }

    private void push(EntityPlayerMP body) {
        double x = this.impulseX;
        double z = this.impulseZ;
        this.impulseX = 0;
        this.impulseZ = 0;
        Vec3d current = new Vec3d(body.motionX, body.motionY, body.motionZ);
        if (this.settled != null && !this.settled.equals(current)) {
            this.carried = true;
            return;
        }
        if (this.carried) {
            if (!body.onGround && !body.isInWater() && !body.isOnLadder()) {
                return;
            }
            this.carried = false;
        }
        if (x != 0 || z != 0) {
            body.motionX += x;
            body.motionZ += z;
        }
    }

    private void lift(EntityPlayerMP body) {
        int direction = (held(Key.JUMP) ? 1 : 0) - (held(Key.SNEAK) ? 1 : 0);
        if (direction != 0) {
            body.motionY += direction * body.capabilities.getFlySpeed() * FLY_LIFT;
        }
    }

    /** 1.7.10 无鞘翅系统，固定返回 false。 */
    public boolean unfurl(EntityPlayerMP body) {
        return false;
    }

    private float axis(Key positive, Key negative) {
        boolean p = held(positive);
        boolean n = held(negative);
        return p == n ? 0.0F : p ? 1.0F : -1.0F;
    }

    private void sprint(EntityPlayerMP body, float forward) {
        boolean forwardImpulse = forward > 1.0E-5F;
        boolean fed = body.getFoodStats().getFoodLevel() > 6 || body.capabilities.allowFlying;
        if (!body.isSprinting()) {
            if (held(Key.SPRINT) && forward >= SPRINT_IMPULSE && fed && !body.isUsingItem()
                && !body.isPotionActive(Potion.blindness) && body.ridingEntity == null && !body.isInWater()) {
                body.setSprinting(true);
            }
            return;
        }
        if (!held(Key.SPRINT) || !forwardImpulse || !fed || body.isCollidedHorizontally || body.isInWater()) {
            body.setSprinting(false);
        }
    }

    private static void pushOutOfBlocks(EntityPlayerMP body) {
        if (body.noClip) {
            return;
        }
        double reach = body.width * 0.35;
        pushOut(body, body.posX - reach, body.posZ + reach);
        pushOut(body, body.posX - reach, body.posZ - reach);
        pushOut(body, body.posX + reach, body.posZ - reach);
        pushOut(body, body.posX + reach, body.posZ + reach);
    }

    private static void pushOut(EntityPlayerMP body, double x, double z) {
        BlockPos cell = BlockPos.of(x, body.boundingBox.minY, z);
        if (!suffocatesAt(body, cell)) {
            return;
        }
        double inX = x - cell.x();
        double inZ = z - cell.z();
        Direction best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Direction side : SIDES) {
            double along = side.axis().choose(inX, 0.0, inZ);
            double distance = side.axisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 - along : along;
            if (distance < bestDistance && !suffocatesAt(body, cell.relative(side))) {
                bestDistance = distance;
                best = side;
            }
        }
        if (best != null) {
            if (best.axis() == Direction.Axis.X) {
                body.motionX = PUSH_OUT * best.stepX();
            } else {
                body.motionZ = PUSH_OUT * best.stepZ();
            }
        }
    }

    private static boolean suffocatesAt(EntityPlayerMP body, BlockPos cell) {
        Block feet = body.worldObj.getBlock(cell.x(), cell.y(), cell.z());
        Block head = body.worldObj.getBlock(cell.x(), cell.y() + 1, cell.z());
        return feet.isNormalCube() || head.isNormalCube();
    }
}
