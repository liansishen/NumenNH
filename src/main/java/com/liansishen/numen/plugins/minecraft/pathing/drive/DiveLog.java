package com.liansishen.numen.plugins.minecraft.pathing.drive;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.plugins.minecraft.pathing.util.Entities17;
import com.liansishen.numen.plugins.minecraft.pathing.world.Semantics;

/**
 * 1.7.10 水下憋气记录。
 */
public final class DiveLog {

    private static final int MAX_AIR_SUPPLY = 300;

    public record Dive(BlockPos from, BlockPos to, int ticks, int lowestAir, int maxAir) {}

    private final List<Dive> dives = new ArrayList<>();
    private BlockPos from;
    private BlockPos last;
    private int ticks;
    private int lowest;

    Dive observe(EntityPlayerMP body) {
        boolean under = Semantics.breathless(new LiveWorld(body.getServerForPlayer()), body.posX,
            Entities17.feetY(body) + body.getEyeHeight(), body.posZ);
        if (under) {
            if (from == null) {
                from = Entities17.cell(body);
                ticks = 0;
                lowest = body.getAir();
            }
            ticks++;
            lowest = Math.min(lowest, body.getAir());
            last = Entities17.cell(body);
            return null;
        }
        if (from == null) {
            return null;
        }
        Dive dive = new Dive(from, Entities17.cell(body), ticks, lowest, MAX_AIR_SUPPLY);
        dives.add(dive);
        from = null;
        return dive;
    }

    List<Dive> dives(EntityPlayerMP body) {
        List<Dive> out = new ArrayList<>(dives);
        if (from != null) {
            out.add(new Dive(from, last, ticks, lowest, MAX_AIR_SUPPLY));
        }
        return out;
    }
}
