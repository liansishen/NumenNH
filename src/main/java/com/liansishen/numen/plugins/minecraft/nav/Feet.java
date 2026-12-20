package com.liansishen.numen.plugins.minecraft.nav;

import com.liansishen.numen.plugins.minecraft.pathing.api.Snapshots;
import com.liansishen.numen.plugins.minecraft.pathing.drive.LiveWorld;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Stance;
import com.liansishen.numen.plugins.minecraft.pathing.search.Goal;
import com.liansishen.numen.plugins.minecraft.pathing.search.Origin;
import com.liansishen.numen.plugins.minecraft.pathing.world.Footing;

import com.liansishen.numen.api.compat.BlockPos;
import net.minecraft.entity.player.EntityPlayerMP;

/**
 * 她此刻在哪个节点上、怎么待着——与寻路定起点、认步用的是同一条规则({@link Origin}、{@link Stance}),任务问"我是不是已经
 * 站在该站的地方"时也问这里,不另判。飞着(创造飞行)时空中的格也待得住。
 *
 * @param node   脚所在的节点(身体站在边沿时是托着它的那一列)
 * @param stance 在那个节点上怎么待着
 */
public record Feet(BlockPos node, Stance stance) {

    /** 她此刻的节点;悬在半空、卡在方块里时为 null。 */
    public static Feet of(EntityPlayerMP body) {
        LiveWorld world = new LiveWorld(body.getServerForPlayer());
        var stats = Snapshots.stats(body);
        boolean flying = Snapshots.flying(body);
        BlockPos node = Origin.of(world, stats, body.posX, body.posY, body.posZ, flying).orElse(null);
        if (node == null) {
            return null;
        }
        Stance stance = Stance.at(world, stats, node, flying);
        return stance == null ? null : new Feet(node, stance);
    }

    /** 脚的高度归在的那一格(不管待不待得住)。 */
    public static BlockPos cell(EntityPlayerMP body) {
        return BlockPos.containing(body.posX, Footing.cellOf(body.posY), body.posZ);
    }

    /** 站在这里算不算到了 {@code goal}。 */
    public boolean in(Goal goal) {
        return goal.contains(node.x(), node.y(), node.z(), stance);
    }
}
