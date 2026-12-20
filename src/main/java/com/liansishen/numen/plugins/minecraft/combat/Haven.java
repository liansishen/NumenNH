package com.liansishen.numen.plugins.minecraft.combat;

import java.util.List;
import java.util.Random;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;

/**
 * 1.7.10 逃跑落点挑选（在背离威胁重心的 ±90° 扇形内取已加载的可站格）。
 */
public final class Haven {

    private static final double REACH_OUT = Menace.FLEE_DISTANCE;
    private static final double SPREAD = Math.PI / 2.0;
    private static final int TRIES = 8;
    private static final int MAX_DROP = 4;

    private Haven() {}

    public static BlockPos awayFrom(EntityLivingBase self, List<? extends Entity> threats) {
        if (threats.isEmpty() || !(self.worldObj instanceof WorldServer level)) {
            return null;
        }
        double cx = 0.0;
        double cz = 0.0;
        for (Entity t : threats) {
            cx += t.posX;
            cz += t.posZ;
        }
        cx /= threats.size();
        cz /= threats.size();

        double awayX = self.posX - cx;
        double awayZ = self.posZ - cz;
        double len = Math.sqrt(awayX * awayX + awayZ * awayZ);
        if (len < 1.0e-4) {
            awayX = 1.0;
            awayZ = 0.0;
            len = 1.0;
        }
        double baseAngle = Math.atan2(awayZ / len, awayX / len);

        Random random = self.getRNG();
        int aroundY = (int) Math.floor(self.posY);
        for (int i = 0; i < TRIES; i++) {
            double angle = baseAngle + (random.nextDouble() * 2.0 - 1.0) * SPREAD;
            int x = (int) Math.round(self.posX + Math.cos(angle) * REACH_OUT);
            int z = (int) Math.round(self.posZ + Math.sin(angle) * REACH_OUT);
            BlockPos landing = standableNear(level, x, aroundY, z);
            if (landing != null) {
                return landing;
            }
        }
        return null;
    }

    private static BlockPos standableNear(WorldServer level, int x, int aroundY, int z) {
        if (!level.theChunkProviderServer.chunkExists(x >> 4, z >> 4)) {
            return null;
        }
        for (int dy = 0; dy <= MAX_DROP; dy++) {
            for (int sign : new int[] { 1, -1 }) {
                int y = aroundY + dy * sign;
                if (y <= 1 || y >= 254) {
                    continue;
                }
                BlockPos feet = new BlockPos(x, y, z);
                if (standable(level, feet)) {
                    return feet;
                }
                if (dy == 0) {
                    break;
                }
            }
        }
        return null;
    }

    private static boolean standable(WorldServer level, BlockPos feet) {
        BlockState17 ground = BlockState17.of(level, feet.below());
        BlockState17 body = BlockState17.of(level, feet);
        BlockState17 head = BlockState17.of(level, feet.above());
        return !ground.isAir() && !ground.isLiquid() && body.isAir() && head.isAir();
    }
}
