package com.liansishen.numen.plugins.minecraft.task.build;

import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.util.Vec3;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 1.7.10 施工演出：转头、挥手、音效（粒子改为服务端轻量播发）。
 */
final class BuildShowmanship {

    private static final int SWING_PERIOD_TICKS = 6;
    private static final int CONJURE_TRAIL_SAMPLES = 6;
    private static final int PARTICLE_BUDGET_PER_BATCH = 3;

    private final NumenPlayer player;
    private final BuildInventory inv;
    private int swingCooldown;

    BuildShowmanship(NumenPlayer player, BuildInventory inv) {
        this.player = player;
        this.inv = inv;
    }

    void stand() {
        player.controls().stop();
    }

    void performWork(List<BlockPos> landed, BlockState17 sample) {
        Vec3d centre = center(landed);
        player.look().at(centre);
        boolean swung = --swingCooldown <= 0;
        if (swung) {
            player.swingItem();
            swingCooldown = SWING_PERIOD_TICKS;
        }
        if (sample != null) {
            Item item = Item.getItemFromBlock(sample.getBlock());
            if (item != null) {
                inv.pick(item).ifPresent(pick -> player.hotbar().hold(pick.slot()));
            }
        }
        WorldServer level = player.getServerForPlayer();
        if (level == null || sample == null) {
            return;
        }
        if (swung) {
            emitConjureTrail(level, centre);
        }
        int spouts = Math.min(PARTICLE_BUDGET_PER_BATCH, landed.size());
        int step = Math.max(1, landed.size() / spouts);
        int id = Block.getIdFromBlock(sample.getBlock());
        for (int i = 0; i < landed.size(); i += step) {
            BlockPos pos = landed.get(i);
            level.func_147487_a("blockcrack_" + id + "_" + sample.meta(),
                pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5, 4, 0.28, 0.28, 0.28, 0.0);
        }
        Block.SoundType sound = sample.getBlock().stepSound;
        if (sound != null) {
            BlockPos at = landed.get(landed.size() / 2);
            level.playSoundEffect(at.x() + 0.5, at.y() + 0.5, at.z() + 0.5,
                sound.func_150496_b(), 0.7f, 0.9f + level.rand.nextFloat() * 0.2f);
        }
    }

    private static Vec3d center(List<BlockPos> cells) {
        Vec3d sum = Vec3d.ZERO;
        for (BlockPos pos : cells) {
            sum = sum.add(pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5);
        }
        return sum.scale(1.0 / cells.size());
    }

    void celebrate(BlockPos siteMin, BlockPos siteMax) {
        WorldServer level = player.getServerForPlayer();
        if (level != null) {
            level.func_147487_a("happyVillager",
                (siteMin.x() + siteMax.x()) / 2.0 + 0.5,
                siteMax.y() + 1.0,
                (siteMin.z() + siteMax.z()) / 2.0 + 0.5,
                24, (siteMax.x() - siteMin.x()) / 3.0 + 1.0, 1.0,
                (siteMax.z() - siteMin.z()) / 3.0 + 1.0, 0.0);
        }
    }

    private void emitConjureTrail(WorldServer level, Vec3d to) {
        Vec3 look = player.getLook(1.0f);
        Vec3d from = new Vec3d(player.posX, player.posY + player.getEyeHeight(), player.posZ)
            .add(look.xCoord * 0.6, look.yCoord * 0.6 - 0.3, look.zCoord * 0.6);
        Vec3d step = to.subtract(from).scale(1.0 / (CONJURE_TRAIL_SAMPLES + 1));
        for (int i = 1; i <= CONJURE_TRAIL_SAMPLES; i++) {
            Vec3d p = from.add(step.scale(i));
            level.func_147487_a("fireworksSpark", p.x(), p.y(), p.z(), 1, 0.0, 0.0, 0.0, 0.0);
        }
    }
}
