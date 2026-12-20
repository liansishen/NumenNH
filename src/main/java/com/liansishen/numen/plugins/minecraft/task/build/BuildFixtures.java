package com.liansishen.numen.plugins.minecraft.task.build;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 1.7.10 收工阶段的善后：给紧贴工地外围一圈的水重排方块更新。
 */
final class BuildFixtures {

    private final NumenPlayer player;
    private final BuildTaskRecord r;

    BuildFixtures(NumenPlayer player, BuildTaskRecord r) {
        this.player = player;
        this.r = r;
    }

    void nudgeSurroundingWater(BlockPos siteMin, BlockPos siteMax) {
        if (r.targets.stream().noneMatch(t -> t.mode() == ReplaceMode.REPLACE_EMPTY)) {
            return;
        }
        WorldServer level = player.getServerForPlayer();
        for (int x = siteMin.x() - 1; x <= siteMax.x() + 1; x++) {
            for (int y = siteMin.y() - 1; y <= siteMax.y() + 1; y++) {
                for (int z = siteMin.z() - 1; z <= siteMax.z() + 1; z++) {
                    if (x >= siteMin.x() && x <= siteMax.x()
                        && y >= siteMin.y() && y <= siteMax.y()
                        && z >= siteMin.z() && z <= siteMax.z()) {
                        continue;
                    }
                    if (!level.blockExists(x, y, z)) {
                        continue;
                    }
                    Block b = level.getBlock(x, y, z);
                    if (b.getMaterial() == Material.water) {
                        level.scheduleBlockUpdate(x, y, z, b, b.tickRate(level));
                    }
                }
            }
        }
    }
}
