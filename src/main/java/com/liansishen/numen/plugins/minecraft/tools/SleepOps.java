package com.liansishen.numen.plugins.minecraft.tools;

import java.util.Locale;

import net.minecraft.block.BlockBed;
import net.minecraft.entity.player.EntityPlayer.EnumStatus;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 1.7.10 睡觉工具（基于 {@code EntityPlayer.sleepInBedAt} 与 {@link BlockBed}）。
 */
public final class SleepOps {

    private static final int REACH_H = 3;
    private static final int REACH_V = 2;

    public record Slept(@Doc("The bed's head.") BlockPos bed, boolean sleeping) {}

    private SleepOps() {}

    public static Slept sleep(BlockPos at, NumenPlayer self) {
        boolean given = at != null;
        BlockPos bedHead = given ? headOf(self.worldObj, at) : nearestBedHeadInReach(self);
        if (bedHead == null) {
            throw noBed(self.inventory, given);
        }
        EnumStatus status = self.sleepInBedAt(bedHead.x(), bedHead.y(), bedHead.z());
        if (status != EnumStatus.OK) {
            throw new ApiError(
                ErrorKind.FAILED,
                explain(status) + " (bed at " + pretty(bedHead) + ")",
                null,
                new Slept(bedHead, false));
        }
        if (!self.isPlayerSleeping()) {
            throw new ApiError(
                ErrorKind.FAILED,
                "the sleep request was accepted but you did not actually enter sleep",
                null,
                new Slept(bedHead, false));
        }
        return new Slept(bedHead, true);
    }

    static String explain(EnumStatus problem) {
        return switch (problem) {
            case NOT_POSSIBLE_NOW -> "you can only sleep at night";
            case TOO_FAR_AWAY -> "the bed is too far away";
            case NOT_SAFE -> "there are monsters nearby";
            case NOT_POSSIBLE_HERE -> "you cannot sleep in this dimension";
            default -> "the bed refused you (" + problem.name().toLowerCase(Locale.ROOT) + ")";
        };
    }

    private static BlockPos nearestBedHeadInReach(NumenPlayer self) {
        World level = self.worldObj;
        BlockPos me = BlockPos.of(self.posX, self.posY, self.posZ);
        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -REACH_H; dx <= REACH_H; dx++) {
            for (int dy = -REACH_V; dy <= REACH_V; dy++) {
                for (int dz = -REACH_H; dz <= REACH_H; dz++) {
                    BlockPos p = me.offset(dx, dy, dz);
                    BlockPos head = headOf(level, p);
                    if (head == null) {
                        continue;
                    }
                    double d = head.distSqr(me);
                    if (d < bestDistSq) {
                        bestDistSq = d;
                        best = head;
                    }
                }
            }
        }
        return best;
    }

    private static BlockPos headOf(World level, BlockPos pos) {
        BlockState17 state = BlockState17.of(level, pos);
        if (!(state.getBlock() instanceof BlockBed)) {
            return null;
        }
        int meta = state.meta();
        if (BlockBed.isBlockHeadOfBed(meta)) {
            return pos.immutable();
        }
        int dir = meta & 3;
        Direction facing = switch (dir) {
            case 0 -> Direction.SOUTH;
            case 1 -> Direction.WEST;
            case 2 -> Direction.NORTH;
            default -> Direction.EAST;
        };
        return pos.relative(facing).immutable();
    }

    static ApiError noBed(InventoryPlayer inventory, boolean coordsGiven) {
        String carried = carriedBed(inventory);
        String base = coordsGiven ? "there is no bed at those coordinates"
            : "there is no bed within reach (you must be standing next to one)";
        String next = carried != null
            ? " You are carrying " + carried + " — place it on flat ground and try again."
            : " `minecraft.find_block(\"minecraft:bed\")` finds the nearest, then walk close and sleep again.";
        return new ApiError(ErrorKind.NOT_FOUND, base + "." + next, null);
    }

    private static String carriedBed(InventoryPlayer inv) {
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (!Stacks.isEmpty(stack) && stack.getItem() instanceof ItemBlock block
                && block.field_150939_a instanceof BlockBed) {
                return McRegistries.itemId(stack.getItem()) + " x" + stack.stackSize;
            }
        }
        return null;
    }

    private static String pretty(BlockPos p) {
        return p.x() + "," + p.y() + "," + p.z();
    }
}
