package com.liansishen.numen.plugins.minecraft.task.chain;

import net.minecraft.block.Block;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

import com.liansishen.numen.api.compat.BlockHit;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.BodyHold;
import com.liansishen.numen.api.task.ReflexAccount;
import com.liansishen.numen.api.task.Task;
import com.liansishen.numen.api.task.TaskState;
import com.liansishen.numen.api.task.reflex.Reflex;
import com.liansishen.numen.plugins.minecraft.WorkProfile;
import com.liansishen.numen.plugins.minecraft.act.Interaction;
import com.liansishen.numen.plugins.minecraft.nav.Trip;
import com.liansishen.numen.plugins.minecraft.task.survival.SurvivalDecisions;

/**
 * 1.7.10 摔落缓冲本能（优先级 10）：使用水桶或干草块缓冲，落地后回收水源。
 */
public final class MLGChain implements Task, Reflex {

    private static final double PROBE_DEPTH = 40.0;
    private static final int RECLAIM_TICKS = 20;

    private BlockPos placed;
    private int reclaimTicks;
    private long heldSince = -1;
    private String savedWith;

    public MLGChain() {}

    @Override
    public boolean canRun(NumenPlayer companion) {
        if (WorkProfile.of(companion).fearless()) {
            return false;
        }
        boolean run = falling(companion) || reclaiming(companion);
        if (!run && heldSince >= 0) {
            finished(companion);
        }
        return run;
    }

    private static boolean falling(NumenPlayer companion) {
        Trip trip = Trip.current(companion);
        if (trip != null && trip.plannedFall()) {
            return false;
        }
        boolean grounded = companion.onGround || companion.isInWater() || companion.isOnLadder();
        boolean canSave = carries(companion, Items.water_bucket) || softBlock(companion) != null;
        return SurvivalDecisions.mlgTriggered(grounded, companion.motionY, canSave);
    }

    private boolean reclaiming(NumenPlayer companion) {
        if (placed == null || reclaimTicks <= 0) {
            return false;
        }
        if (!carries(companion, Items.bucket) || carries(companion, Items.water_bucket)) {
            return false;
        }
        Block b = companion.worldObj.getBlock(placed.x(), placed.y(), placed.z());
        int meta = companion.worldObj.getBlockMetadata(placed.x(), placed.y(), placed.z());
        return (b == Blocks.water || b == Blocks.flowing_water) && meta == 0;
    }

    @Override
    public TaskState tick(NumenPlayer companion) {
        if (heldSince < 0) {
            heldSince = companion.getServerForPlayer().getTotalWorldTime();
        }
        if (falling(companion)) {
            return clutch(companion);
        }
        if (placed != null) {
            if (--reclaimTicks <= 0 || !reclaiming(companion)) {
                placed = null;
                return TaskState.RUNNING;
            }
            return reclaim(companion);
        }
        return TaskState.RUNNING;
    }

    private TaskState clutch(NumenPlayer companion) {
        BlockPos ground = groundBelow(companion);
        if (ground == null) {
            companion.rotationPitch = 90.0f;
            return TaskState.RUNNING;
        }
        companion.look().at(Vec3d.atCenterOf(ground));
        BlockHit aim = rayOn(companion, ground, false);
        if (aim == null) {
            return TaskState.RUNNING;
        }
        boolean ultraWarm = companion.worldObj.provider != null && companion.worldObj.provider.isHellWorld;
        if (!ultraWarm && carries(companion, Items.water_bucket)) {
            companion.hotbar().grip(Stacks.Which.of(Items.water_bucket));
            placed = aim.pos().relative(aim.face());
            reclaimTicks = RECLAIM_TICKS;
            Interaction.useInAir(companion, Interaction.Timing.once()).tick();
            savedWith = "a water bucket";
            return TaskState.RUNNING;
        }
        Item block = softBlock(companion);
        if (block != null) {
            companion.hotbar().grip(Stacks.Which.of(block));
            Interaction.useBlock(companion, aim).tick();
            savedWith = "a soft block";
        }
        return TaskState.RUNNING;
    }

    private TaskState reclaim(NumenPlayer companion) {
        if (companion.motionY < SurvivalDecisions.MLG_SETTLED_SPEED) {
            return TaskState.RUNNING;
        }
        companion.look().at(Vec3d.atCenterOf(placed));
        if (rayOn(companion, placed, true) == null) {
            return TaskState.RUNNING;
        }
        if (carries(companion, Items.bucket)) {
            companion.hotbar().grip(Stacks.Which.of(Items.bucket));
            Interaction.useInAir(companion, Interaction.Timing.once()).tick();
        }
        return TaskState.RUNNING;
    }

    private static BlockHit rayOn(NumenPlayer companion, BlockPos target, boolean liquids) {
        double reach = companion.theItemInWorldManager.getBlockReachDistance();
        Vec3 from = Vec3.createVectorHelper(companion.posX, companion.posY + companion.getEyeHeight(), companion.posZ);
        Vec3 look = companion.getLook(1.0f);
        Vec3 to = from.addVector(look.xCoord * reach, look.yCoord * reach, look.zCoord * reach);
        MovingObjectPosition hit = companion.worldObj.rayTraceBlocks(from, to, liquids);
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            return null;
        }
        if (hit.blockX != target.x() || hit.blockY != target.y() || hit.blockZ != target.z()) {
            return null;
        }
        Direction dir = Direction.fromIndex(hit.sideHit);
        return BlockHit.hit(target, dir, Vec3d.fromMc(hit.hitVec));
    }

    @Override
    public BodyHold hold(NumenPlayer companion) {
        return heldSince < 0 ? null : new BodyHold(id(), "Your body is breaking a fall on its own.",
            Activity.of("numen_minecraft.activity.fall_save"), heldSince);
    }

    private void finished(NumenPlayer companion) {
        BodyHold held = hold(companion);
        String how = savedWith == null ? "" : " and broke it with " + savedWith;
        heldSince = -1;
        savedWith = null;
        ReflexAccount.finished(companion, held, "down", Activity.of("numen_minecraft.reflex.landed"),
            "Your body braced for a fall on its own" + how + ".");
    }

    @Override
    public void stop(NumenPlayer companion, StopReason why) {
        companion.rotationPitch = 0.0f;
        placed = null;
        reclaimTicks = 0;
        if (why == StopReason.BODY_GONE) {
            heldSince = -1;
            savedWith = null;
        }
    }

    @Override
    public String name() {
        return "mlg";
    }

    @Override
    public String id() {
        return name();
    }

    @Override
    public String describe() {
        return "falling from a height you save yourself with a water bucket or a soft block, and take the water back after landing";
    }

    private static BlockPos groundBelow(NumenPlayer companion) {
        AxisAlignedBB box = companion.boundingBox;
        double y = companion.posY;
        double[][] origins = {
            {companion.posX, y, companion.posZ},
            {box.minX, y, box.minZ}, {box.maxX, y, box.minZ},
            {box.minX, y, box.maxZ}, {box.maxX, y, box.maxZ},
        };
        BlockPos best = null;
        double bestDrop = Double.MAX_VALUE;
        for (double[] o : origins) {
            Vec3 from = Vec3.createVectorHelper(o[0], o[1], o[2]);
            Vec3 to = Vec3.createVectorHelper(o[0], o[1] - PROBE_DEPTH, o[2]);
            MovingObjectPosition hit = companion.worldObj.rayTraceBlocks(from, to, false);
            if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
                continue;
            }
            double drop = y - hit.hitVec.yCoord;
            if (drop < bestDrop) {
                bestDrop = drop;
                best = new BlockPos(hit.blockX, hit.blockY, hit.blockZ);
            }
        }
        return best;
    }

    private static boolean carries(NumenPlayer companion, Item item) {
        InventoryPlayer inv = companion.inventory;
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!Stacks.isEmpty(s) && s.getItem() == item) {
                return true;
            }
        }
        return false;
    }

    private static Item softBlock(NumenPlayer companion) {
        Item hay = Item.getItemFromBlock(Blocks.hay_block);
        InventoryPlayer inv = companion.inventory;
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!Stacks.isEmpty(s) && s.getItem() == hay) {
                return s.getItem();
            }
        }
        return null;
    }
}
