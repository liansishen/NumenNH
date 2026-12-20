package com.liansishen.numen.plugins.minecraft.act;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MovingObjectPosition;

import com.liansishen.numen.api.compat.BlockHit;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.Controls;
import com.liansishen.numen.api.entity.Mouse;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.permission.Verdict;
import com.liansishen.numen.plugins.minecraft.FailureType;
import com.liansishen.numen.plugins.minecraft.combat.Swing;

/**
 * 1.7.10 假人底层按键原语（攻击/使用/按住）。
 */
public final class Interaction {

    public enum Status { RUNNING, DONE, FAILED }

    public enum Button { ATTACK, USE }

    public static final class Timing {

        final boolean hold;
        final int limit;
        final int interval;
        final int maxHold;

        private Timing(boolean hold, int limit, int interval, int maxHold) {
            this.hold = hold;
            this.limit = limit;
            this.interval = interval;
            this.maxHold = maxHold;
        }

        public static Timing once() {
            return new Timing(false, 1, 1, 0);
        }

        public static Timing repeat(int times, int interval) {
            return new Timing(false, Math.max(1, times), Math.max(1, interval), 0);
        }

        public static Timing hold() {
            return new Timing(true, -1, 1, 0);
        }

        public static Timing hold(int maxTicks) {
            return new Timing(true, -1, 1, Math.max(1, maxTicks));
        }
    }

    private static final int CONTINUOUS = 1_000_000;

    private final NumenPlayer player;
    private final Button button;
    private final BlockPos block;
    private final Direction face;
    private final BlockHit hit;
    private final Entity entity;
    private final Timing timing;
    private final Vec3d lookAt;

    private boolean itemFallthrough;
    private boolean sneak;
    private boolean crouchSettled;
    private int fires;
    private int cooldown;
    private boolean started;
    private int held;
    private boolean hardFail;
    private boolean opened;
    private Mouse.Use.Answer answer;
    private boolean broke;
    private String failReason = "interaction failed";
    private FailureType failType = FailureType.UNKNOWN;

    private Interaction(NumenPlayer player, Button button, BlockHit block, Entity entity, Vec3d lookAt, Timing timing) {
        this.player = player;
        this.button = button;
        this.block = block == null ? null : block.pos().immutable();
        this.face = block == null ? null : block.face();
        this.hit = block;
        this.entity = entity;
        this.lookAt = lookAt;
        this.timing = timing;
    }

    public static Interaction attackBlock(NumenPlayer p, BlockHit hit, boolean hold) {
        return new Interaction(p, Button.ATTACK, hit, null, hit.location(), hold ? Timing.hold() : Timing.once());
    }

    public static Interaction attackEntity(NumenPlayer p, Entity target) {
        return attackEntity(p, target, Timing.once());
    }

    public static Interaction attackEntity(NumenPlayer p, Entity target, Timing timing) {
        return new Interaction(
            p,
            Button.ATTACK,
            null,
            target,
            new Vec3d(target.posX, target.posY + target.getEyeHeight(), target.posZ),
            timing);
    }

    public static Interaction useBlock(NumenPlayer p, BlockHit hit) {
        return new Interaction(p, Button.USE, hit, null, hit.location(), Timing.once());
    }

    public static Interaction useInAir(NumenPlayer p, Timing timing) {
        return new Interaction(p, Button.USE, null, null, null, timing);
    }

    public static Interaction forBlockHit(NumenPlayer p, BlockHit hit, Button button, int holdTicks,
        boolean itemFallthrough, boolean sneak) {
        boolean hold = holdTicks != 0;
        Interaction i;
        if (hit == null) {
            if (button == Button.ATTACK) {
                return null;
            }
            Timing t = hold ? (holdTicks > 0 ? Timing.hold(holdTicks) : Timing.hold()) : Timing.once();
            i = useInAir(p, t);
        } else if (button == Button.ATTACK) {
            i = attackBlock(p, hit, hold);
        } else {
            i = new Interaction(p, Button.USE, hit, null, hit.location(), hold ? Timing.repeat(CONTINUOUS, 1) : Timing.once());
            i.itemFallthrough = itemFallthrough;
        }
        i.sneak = sneak;
        return i;
    }

    public static Interaction forEntity(NumenPlayer p, Entity target, Button button, int holdTicks,
        boolean itemFallthrough, boolean sneak) {
        boolean hold = holdTicks != 0;
        Vec3d center = new Vec3d(target.posX, target.posY + target.height * 0.5, target.posZ);
        Interaction i;
        if (button == Button.ATTACK) {
            i = new Interaction(p, Button.ATTACK, null, target, center, hold ? Timing.repeat(CONTINUOUS, 1) : Timing.once());
        } else {
            i = new Interaction(p, Button.USE, null, target, null, hold ? Timing.repeat(CONTINUOUS, 1) : Timing.once());
            i.itemFallthrough = itemFallthrough;
        }
        i.sneak = sneak;
        return i;
    }

    public static Interaction forHit(NumenPlayer p, MovingObjectPosition hit, Button button, int holdTicks,
        boolean itemFallthrough, boolean sneak) {
        if (hit == null || hit.typeOfHit == MovingObjectPosition.MovingObjectType.MISS) {
            return forBlockHit(p, null, button, holdTicks, itemFallthrough, sneak);
        }
        if (hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && hit.entityHit != null) {
            return forEntity(p, hit.entityHit, button, holdTicks, itemFallthrough, sneak);
        }
        Direction dir = Direction.fromForge(net.minecraftforge.common.util.ForgeDirection.getOrientation(hit.sideHit));
        Vec3d loc = hit.hitVec != null ? Vec3d.fromMc(hit.hitVec) : new BlockPos(hit.blockX, hit.blockY, hit.blockZ).center();
        return forBlockHit(p, BlockHit.hit(new BlockPos(hit.blockX, hit.blockY, hit.blockZ), dir, loc),
            button, holdTicks, itemFallthrough, sneak);
    }

    public Interaction pointing(Vec3d at) {
        return this;
    }

    public String failReason() {
        return this.failReason;
    }

    public boolean opened() {
        return this.opened;
    }

    public Mouse.Use.Answer answer() {
        return this.answer;
    }

    public Button button() {
        return this.button;
    }

    public boolean onEntity() {
        return this.entity != null;
    }

    public boolean accepted() {
        if (this.button == Button.USE) {
            return this.answer == Mouse.Use.Answer.TAKEN;
        }
        return this.entity != null ? this.fires > 0 : this.broke;
    }

    public FailureType failType() {
        return this.failType;
    }

    public Status tick() {
        if (!crouched()) {
            return Status.RUNNING;
        }
        if (this.button == Button.ATTACK && this.block != null) {
            return breakBlock();
        }
        if (this.button == Button.USE && this.block == null && this.entity == null) {
            return useAir();
        }
        return discrete();
    }

    private boolean crouched() {
        if (!this.sneak) {
            return true;
        }
        this.player.controls().press(Controls.Key.SNEAK);
        if (!this.player.isSneaking()) {
            this.crouchSettled = false;
            return false;
        }
        if (!this.crouchSettled) {
            this.crouchSettled = true;
            return false;
        }
        return true;
    }

    private Status breakBlock() {
        if (BlockState17.of(this.player.getServerForPlayer(), this.block).isAir()) {
            return Status.DONE;
        }
        this.player.controls().stop();
        if (this.lookAt != null) {
            this.player.look().at(this.lookAt);
        }
        return switch (this.player.mouse().dig(this.block)) {
            case Mouse.Strike.Swinging ignored -> this.timing.hold ? Status.RUNNING : Status.DONE;
            case Mouse.Strike.Broke ignored -> {
                this.broke = true;
                yield Status.DONE;
            }
            case Mouse.Strike.Missed ignored -> Status.RUNNING;
            case Mouse.Strike.Refused refused -> {
                Verdict verdict = extractVerdict(refused.reason());
                this.failReason = "cannot break that block: " + (verdict != null ? verdict.reason() : BlockDigger.SERVER_REFUSED);
                this.failType = FailureType.REFUSED;
                this.hardFail = true;
                yield Status.FAILED;
            }
        };
    }

    private Status useAir() {
        this.player.controls().stop();
        if (!this.started) {
            Mouse.Use used = this.player.mouse().useItem();
            if (used instanceof Mouse.Use.Refused refused) {
                Verdict verdict = extractVerdict(refused.reason());
                this.failReason = "cannot use what you hold: "
                    + (verdict != null ? verdict.reason() : "the server would not let it happen");
                this.failType = FailureType.REFUSED;
                this.hardFail = true;
                return Status.FAILED;
            }
            if (!(used instanceof Mouse.Use.Pressed pressed)) {
                return Status.RUNNING;
            }
            landed(pressed);
            this.started = true;
            if (!this.timing.hold) {
                return Status.DONE;
            }
        }
        if (!this.player.isUsingItem()) {
            return Status.DONE;
        }
        if (this.timing.maxHold > 0 && ++this.held >= this.timing.maxHold) {
            this.player.mouse().stopUse();
            return Status.DONE;
        }
        return Status.RUNNING;
    }

    private Status discrete() {
        if (this.cooldown > 0) {
            this.cooldown--;
            return Status.RUNNING;
        }
        boolean fired = this.button == Button.ATTACK ? fireAttackEntity() : fireUse();
        if (this.hardFail) {
            return Status.FAILED;
        }
        if (!fired) {
            return Status.RUNNING;
        }
        if (++this.fires >= this.timing.limit) {
            return Status.DONE;
        }
        this.cooldown = this.timing.interval;
        return Status.RUNNING;
    }

    private boolean fireAttackEntity() {
        if (this.entity == null || !this.entity.isEntityAlive()) {
            return false;
        }
        this.player.controls().stop();
        if (this.entity.boundingBox != null) {
            this.player.look().atNearest(this.entity.boundingBox);
        }
        boolean recovering = this.entity instanceof EntityLivingBase living && living.hurtTime > 0;
        if (!Swing.mayStrike(false, recovering, 1.0F)) {
            return false;
        }
        return switch (this.player.mouse().attack(this.entity)) {
            case Mouse.Blow.Landed ignored -> true;
            case Mouse.Blow.Missed ignored -> false;
            case Mouse.Blow.Refused refused -> {
                Verdict verdict = extractVerdict(refused.reason());
                this.failReason = "cannot attack " + refused.target().getCommandSenderName() + ": "
                    + (verdict != null ? verdict.reason() : "refused");
                this.failType = FailureType.REFUSED;
                this.hardFail = true;
                yield false;
            }
        };
    }

    private boolean fireUse() {
        if (this.entity != null && !this.entity.isEntityAlive()) {
            this.failReason = "the entity is gone";
            this.failType = FailureType.TARGET_LOST;
            this.hardFail = true;
            return false;
        }
        this.player.controls().stop();
        if (this.entity != null && this.entity.boundingBox != null) {
            this.player.look().atNearest(this.entity.boundingBox);
        } else if (this.lookAt != null) {
            this.player.look().at(this.lookAt);
        }
        Mouse.Use result = this.entity != null
            ? this.player.mouse().use(this.entity, this.itemFallthrough)
            : (this.hit != null
                ? this.player.mouse().use(this.hit, this.itemFallthrough)
                : this.player.mouse().use(this.block, this.face, this.itemFallthrough));
        return switch (result) {
            case Mouse.Use.Waiting ignored -> false;
            case Mouse.Use.Refused refused -> {
                Verdict verdict = extractVerdict(refused.reason());
                this.failReason = "cannot use that: "
                    + (verdict != null ? verdict.reason() : "the server would not let it happen");
                this.failType = FailureType.REFUSED;
                this.hardFail = true;
                yield false;
            }
            case Mouse.Use.Pressed pressed -> {
                landed(pressed);
                yield true;
            }
        };
    }

    private void landed(Mouse.Use.Pressed pressed) {
        if (this.answer == null || pressed.answer().compareTo(this.answer) < 0) {
            this.answer = pressed.answer();
        }
        if (pressed.opened()) {
            this.opened = true;
        }
    }

    public void stop() {
        if (this.button == Button.ATTACK && this.block != null) {
            this.player.mouse().release();
        }
        this.player.mouse().stopUse();
        this.player.controls().stop();
        if (this.sneak) {
            this.player.controls().release(Controls.Key.SNEAK);
        }
    }

    private static Verdict extractVerdict(Mouse.Refusal refusal) {
        if (refusal instanceof Mouse.Refusal.Denied d && d.verdict() instanceof Verdict v) {
            return v;
        }
        if (refusal instanceof Mouse.Refusal.Asks a && a.verdict() instanceof Verdict v) {
            return v;
        }
        return null;
    }
}
