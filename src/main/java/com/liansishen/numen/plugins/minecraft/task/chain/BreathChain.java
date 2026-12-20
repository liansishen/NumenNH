package com.liansishen.numen.plugins.minecraft.task.chain;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.world.World;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.entity.Controls;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.BodyHold;
import com.liansishen.numen.api.task.CompanionTickDispatcher;
import com.liansishen.numen.api.task.ReflexAccount;
import com.liansishen.numen.api.task.Task;
import com.liansishen.numen.api.task.TaskRecord;
import com.liansishen.numen.api.task.TaskState;
import com.liansishen.numen.api.task.reflex.Reflex;
import com.liansishen.numen.plugins.minecraft.nav.Trip;
import com.liansishen.numen.plugins.minecraft.pathing.api.Snapshots;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Breath;
import com.liansishen.numen.plugins.minecraft.task.reflex.NumenReflexes;

/**
 * 1.7.10 换气本能（优先级 20）：眼睛在水下且氧气余量不足以上浮时抢占并向最近透气口游去。
 */
public final class BreathChain implements Task, Reflex {

    private static final int CEILING_PROBE = 16;
    private static final int AIR_SEARCH_BUDGET = 400;
    private static final int AIR_SEARCH_RADIUS = 16;
    private static final int RETARGET_TICKS = 20;

    private record Opening(BlockPos column, int steps, boolean found, double ticks) {}

    private boolean active;
    private long heldSince;
    private Opening opening;
    private long locatedAt;

    public BreathChain() {}

    static boolean mustSurface(Breath breath, double swimTicks) {
        return !breath.lasts(breath.after(breath.now(), true, swimTicks));
    }

    @Override
    public boolean canRun(NumenPlayer companion) {
        if (active) {
            if (stillSurfacing(companion)) {
                return true;
            }
            finished(companion);
            return false;
        }
        if (!companion.isInsideOfMaterial(Material.water)) {
            opening = null;
            return false;
        }
        Trip trip = Trip.current(companion);
        if (trip != null && trip.plannedDive()) {
            return false;
        }
        return mustSurface(Snapshots.breath(companion), locate(companion).ticks());
    }

    private static boolean stillSurfacing(NumenPlayer companion) {
        if (companion.isInsideOfMaterial(Material.water)) {
            return true;
        }
        boolean onDryGround = companion.onGround && !companion.isInWater();
        return !onDryGround && companion.getAir() < 300;
    }

    @Override
    public TaskState tick(NumenPlayer companion) {
        if (!active) {
            active = true;
            heldSince = companion.getServerForPlayer().getTotalWorldTime();
            tell(companion, locate(companion));
        }
        companion.controls().releaseAll();
        if (companion.isInsideOfMaterial(Material.water)) {
            Opening toward = locate(companion);
            if (toward.column() != null) {
                companion.look().faceToward(toward.column().x() + 0.5, toward.column().z() + 0.5);
                companion.controls().press(Controls.Key.FORWARD);
            }
        }
        companion.controls().press(Controls.Key.JUMP);
        return TaskState.RUNNING;
    }

    private Opening locate(NumenPlayer companion) {
        long now = companion.getServerForPlayer().getTotalWorldTime();
        if (opening == null || now - locatedAt >= RETARGET_TICKS
            || (opening.column() != null && !breathableAbove(companion.getServerForPlayer(), opening.column()))) {
            opening = search(companion);
            locatedAt = now;
        }
        return opening;
    }

    private static boolean isWater(World level, BlockPos pos) {
        return level.getBlock(pos.x(), pos.y(), pos.z()).getMaterial() == Material.water;
    }

    private static Opening search(NumenPlayer companion) {
        double perBlock = Snapshots.swimTicksPerBlock(companion);
        World level = companion.getServerForPlayer();
        BlockPos eye = BlockPos.of(companion.posX, companion.posY + companion.getEyeHeight(), companion.posZ);
        BlockPos p = eye;
        for (int i = 1; i <= CEILING_PROBE; i++) {
            p = p.above();
            if (isWater(level, p)) {
                continue;
            }
            if (breathable(level, p)) {
                return new Opening(null, i, true, i * perBlock);
            }
            return seek(level, companion, perBlock);
        }
        return new Opening(null, CEILING_PROBE, true, CEILING_PROBE * perBlock);
    }

    private static Opening seek(World level, NumenPlayer companion, double perBlock) {
        BlockPos start = BlockPos.of(companion.posX, companion.posY + companion.getEyeHeight(), companion.posZ);
        if (!isWater(level, start)) {
            start = BlockPos.of(companion.posX, companion.posY, companion.posZ);
        }
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Map<Long, Integer> steps = new HashMap<>();
        queue.add(start);
        steps.put(start.asLong(), 0);
        int budget = AIR_SEARCH_BUDGET;
        while (!queue.isEmpty() && budget-- > 0) {
            BlockPos cell = queue.poll();
            int here = steps.get(cell.asLong());
            if (breathableAbove(level, cell)) {
                return new Opening(cell, here + 1, true, (here + 1) * perBlock);
            }
            for (Direction d : Direction.values()) {
                BlockPos n = cell.relative(d);
                if (Math.abs(n.x() - start.x()) > AIR_SEARCH_RADIUS
                    || Math.abs(n.z() - start.z()) > AIR_SEARCH_RADIUS) {
                    continue;
                }
                if (!isWater(level, n)) {
                    continue;
                }
                if (steps.putIfAbsent(n.asLong(), here + 1) == null) {
                    queue.add(n);
                }
            }
        }
        return new Opening(null, AIR_SEARCH_RADIUS, false, AIR_SEARCH_RADIUS * perBlock);
    }

    private static boolean breathable(World level, BlockPos pos) {
        Block b = level.getBlock(pos.x(), pos.y(), pos.z());
        return !b.getMaterial().isLiquid() && b.getCollisionBoundingBoxFromPool(level, pos.x(), pos.y(), pos.z()) == null;
    }

    private static boolean breathableAbove(World level, BlockPos waterCell) {
        if (!isWater(level, waterCell)) {
            return false;
        }
        return breathable(level, waterCell.above());
    }

    private void tell(NumenPlayer companion, Opening toward) {
        if (!toward.found()) {
            TaskRecord<?> paused = CompanionTickDispatcher.currentTaskFor(companion.getUniqueID());
            String air = Math.max(0, companion.getAir() / 20) + "s of air";
            String interrupted = paused == null ? "I was idle under water" : "I paused \"" + paused.describe() + "\"";
            NumenReflexes.alert(companion, this, interrupted + ": drowning under a sealed ceiling with " + air
                + " left and no opening within " + AIR_SEARCH_RADIUS
                + " blocks of connected water; I need an air hole dug or a way out");
        }
    }

    @Override
    public BodyHold hold(NumenPlayer companion) {
        return active ? new BodyHold(id(), "Your body is swimming up for air on its own.",
            Activity.of("numen_minecraft.activity.breathing"), heldSince) : null;
    }

    private void finished(NumenPlayer companion) {
        BodyHold held = hold(companion);
        active = false;
        opening = null;
        ReflexAccount.finished(companion, held, "up", Activity.of("numen_minecraft.reflex.breathed"),
            "Your body swam up for air on its own and your lungs are full again.");
    }

    @Override
    public void stop(NumenPlayer companion, StopReason why) {
        if (why == StopReason.BODY_GONE) {
            active = false;
            opening = null;
        }
    }

    @Override
    public String name() {
        return "breath";
    }

    @Override
    public String id() {
        return name();
    }

    @Override
    public String describe() {
        return "in water you come up for air on your own when reaching the nearest breathable spot would take almost as long as your air lasts, then let your job carry on once your lungs are full; when ice or rock seals the surface above you, you swim to the nearest opening";
    }
}
