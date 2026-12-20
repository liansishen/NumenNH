package com.liansishen.numen.plugins.minecraft.pathing.plan;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.entity.BodyAction;
import com.liansishen.numen.api.entity.DigTime;
import com.liansishen.numen.api.entity.Hotbar;
import com.liansishen.numen.api.entity.Stacks;

/**
 * 挖一种方块用哪件工具（1.7.10 适配版，允许空槽为 {@code null}）。
 */
public final class ToolChoice {

    public record Pick(int slot, ItemStack tool, int floorTicks) {

        public static final int BARE_HAND = -1;
    }

    private final BodySnapshot body;
    private final List<ItemStack> inventory;
    private final ConcurrentHashMap<BlockState17, Pick> picks = new ConcurrentHashMap<>();
    private final Function<BlockState17, Pick> chooser = this::choose;

    public ToolChoice(BodySnapshot body) {
        this.body = body;
        this.inventory = body.inventory();
    }

    public Pick best(BlockState17 state) {
        return picks.computeIfAbsent(state, chooser);
    }

    public Pick best(World world, BlockPos pos, BlockState17 state) {
        if (world == null || pos == null) {
            return best(state);
        }
        return choose(world, pos, state);
    }

    public Optional<BodyAction> take(BlockState17 state, Hotbar hotbar) {
        return hotbar.hold(best(state).slot());
    }

    public Optional<BodyAction> take(World world, BlockPos pos, BlockState17 state, Hotbar hotbar) {
        return hotbar.hold(best(world, pos, state).slot());
    }

    public int ticks(BlockState17 state, boolean eyeInWater, boolean grounded) {
        Pick pick = best(state);
        if (!eyeInWater && grounded) {
            return pick.floorTicks();
        }
        return DigTime.ticks(body.mining(), body.creative(), pick.tool(), state, eyeInWater, grounded);
    }

    private Pick choose(BlockState17 state) {
        return choose(null, null, state);
    }

    private Pick choose(World world, BlockPos pos, BlockState17 state) {
        boolean hasWorldPos = world != null && pos != null;
        int bestSlot = Pick.BARE_HAND;
        ItemStack best = null;
        int bestTicks = hasWorldPos
            ? DigTime.ticks(world, pos, body.mining(), body.creative(), null, state, false, true)
            : DigTime.ticks(body.mining(), body.creative(), null, state, false, true);
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack tool = inventory.get(slot);
            if (Stacks.isEmpty(tool)) {
                continue;
            }
            int ticks = hasWorldPos
                ? DigTime.ticks(world, pos, body.mining(), body.creative(), tool, state, false, true)
                : DigTime.ticks(body.mining(), body.creative(), tool, state, false, true);
            boolean bestDamageable = !Stacks.isEmpty(best) && best.isItemStackDamageable();
            if (ticks < bestTicks || (ticks == bestTicks && bestDamageable && !tool.isItemStackDamageable())) {
                bestSlot = slot;
                best = tool;
                bestTicks = ticks;
            }
        }
        return new Pick(bestSlot, best, bestTicks);
    }
}
