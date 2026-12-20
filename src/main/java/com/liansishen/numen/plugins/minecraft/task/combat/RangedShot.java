package com.liansishen.numen.plugins.minecraft.task.combat;

import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Vec3;

import com.liansishen.numen.api.combat.Aim;
import com.liansishen.numen.api.combat.Flight;
import com.liansishen.numen.api.combat.RangedWeapon;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.plugins.minecraft.Constants;
import com.liansishen.numen.plugins.minecraft.act.Ballistics;

/**
 * 1.7.10 弓箭射击状态机（1.7.10 无弩，保留 {@code crossbow} 构造参数兼容，实际仅使用弓路径）。
 */
final class RangedShot implements RangedWeapon.Shot {

    private static final int BOW_RELEASE_TICKS = 15;
    private static final int BOW_MAX_DRAW_TICKS = 40;
    private static final int SETTLE_TICKS = 4;
    static final double AIM_THRESHOLD_DEGREES = Aim.THRESHOLD_DEGREES;

    private enum State { USING, SETTLING, DONE, MISFIRE }

    private final NumenPlayer player;
    private State state = State.USING;
    private int drawn;
    private int settle;
    private boolean fired;

    RangedShot(NumenPlayer player, boolean ignoredCrossbow) {
        this.player = player;
        ItemStack held = player.getHeldItem();
        if (held != null) {
            player.theItemInWorldManager.tryUseItem(player, player.worldObj, held);
        }
    }

    static double bowPowerForTicks(int ticks) {
        double draw = ticks / 20.0;
        double power = (draw * draw + draw * 2.0) / 3.0;
        return Math.min(1.0, Math.max(0.0, power));
    }

    static boolean canRelease(double angleDegrees, int heldTicks, int releaseTicks) {
        return angleDegrees <= AIM_THRESHOLD_DEGREES && heldTicks >= releaseTicks;
    }

    @Override
    public Flight flight() {
        return VanillaRanged.arc(projectileVelocity(VanillaRanged.BOW_FULL_SPEED, VanillaRanged.BOW_FULL_SPEED), false);
    }

    double projectileVelocity(double bowFullSpeed, double unusedCrossbowSpeed) {
        return bowFullSpeed * bowPowerForTicks(Math.max(BOW_RELEASE_TICKS, player.getItemInUseDuration()));
    }

    @Override
    public boolean tick(Aim aim, Entity target) {
        switch (state) {
            case USING -> tickUsing(aim, target);
            case SETTLING -> tickSettling();
            default -> {
                return true;
            }
        }
        return state == State.DONE || state == State.MISFIRE;
    }

    @Override
    public boolean fired() {
        return fired;
    }

    @Override
    public boolean aboutToRelease() {
        return player.getItemInUseDuration() >= BOW_RELEASE_TICKS - 1;
    }

    @Override
    public void abort() {
        if (player.isUsingItem()) {
            player.clearItemInUse();
        }
    }

    private void tickUsing(Aim aim, Entity target) {
        if (!player.isUsingItem()) {
            state = State.SETTLING;
            return;
        }
        drawn = player.getItemInUseDuration();
        Vec3 look = player.getLook(1.0f);
        double angle = Ballistics.angleDegrees(new Vec3d(look.xCoord, look.yCoord, look.zCoord), aim.direction());
        if (canRelease(angle, drawn, BOW_RELEASE_TICKS) || drawn >= BOW_MAX_DRAW_TICKS) {
            player.stopUsingItem();
            markFired(aim, target);
        }
    }

    private void tickSettling() {
        if (++settle >= SETTLE_TICKS) {
            state = State.MISFIRE;
        }
    }

    private void markFired(Aim aim, Entity target) {
        fired = true;
        if (target != null) {
            Constants.LOG.info("[numen-attack] shot target={} weapon=bow drawn={} dist={} eta={}",
                target.getEntityId(), drawn,
                String.format("%.1f", player.getDistanceToEntity(target)), Math.ceil(aim.travelTicks()));
        }
        state = State.DONE;
    }
}
