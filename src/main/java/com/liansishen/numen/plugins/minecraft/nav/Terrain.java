package com.liansishen.numen.plugins.minecraft.nav;

import java.util.List;
import java.util.Set;

import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.permission.Listing;
import com.liansishen.numen.plugins.minecraft.pathing.api.Snapshots;
import com.liansishen.numen.plugins.minecraft.pathing.drive.LiveWorld;
import com.liansishen.numen.plugins.minecraft.pathing.plan.CostModel;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Reason;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Stance;
import com.liansishen.numen.plugins.minecraft.pathing.search.Goals;
import com.liansishen.numen.plugins.minecraft.pathing.spec.RouteSpec;
import com.liansishen.numen.plugins.minecraft.pathing.world.BodyStats;
import com.liansishen.numen.plugins.minecraft.pathing.world.Clearance;
import com.liansishen.numen.plugins.minecraft.pathing.world.Footing;
import com.liansishen.numen.plugins.minecraft.pathing.world.Semantics;
import com.liansishen.numen.api.entity.Sight;

import com.liansishen.numen.api.compat.BlockPos;
import net.minecraft.entity.player.EntityPlayerMP;
import com.liansishen.numen.api.compat.BlockState17;
import net.minecraft.util.AxisAlignedBB;

/**
 * 她身边的地形:寻路模块第 0 层的几何与语义,按她的身体、在活世界上回答——只读已经加载的区块,没加载的列读作虚空,
 * 不触发加载或生成。任务与感知要问"这一格待不待得住、能不能站着、身体放不放得下、是什么种类、托着她的是哪几格、
 * 从这一列迈不迈得进那一列",都问这里,与寻路规划、执行判一步用的是同一份几何,不另判。
 *
 * <p>只在世界所在的线程上用;每次要问时取一份,不留着过刻。
 */
public final class Terrain {

    private final LiveWorld world;
    private final BodyStats body;

    private Terrain(LiveWorld world, BodyStats body) {
        this.world = world;
        this.body = body;
    }

    /** {@code player} 此刻所在的世界,按她的身体尺寸与能力。 */
    public static Terrain of(EntityPlayerMP player) {
        return new Terrain(new LiveWorld(player.getServerForPlayer()), Snapshots.stats(player));
    }

    /** {@code (x, z)} 这一列所在的区块已经加载。 */
    public boolean loaded(int x, int z) {
        return world.isLoaded(x, z);
    }

    /** 这一格的方块;没加载是虚空空气。 */
    public BlockState17 state(BlockPos pos) {
        return BlockState17.of(world, pos);
    }

    /** 这一格是不是 {@code kind} 这一种。 */
    public boolean is(BlockPos pos, Semantics.Kind kind) {
        return Semantics.is(world, pos, kind);
    }

    /** 这一格是 {@code kinds} 里的任何一种。 */
    public boolean isAny(BlockPos pos, Set<Semantics.Kind> kinds) {
        return Semantics.isAny(world, pos, kinds);
    }

    /** 她的身体在节点 {@code cell} 上待得住(站着、攀着或浮着)。 */
    public boolean standable(BlockPos cell) {
        return Stance.at(world, body, cell) != null;
    }

    /** 这一格有没有轮廓({@link Sight#clickable}):空气、流体没有,那里没有东西可点、可挖。 */
    public boolean clickable(BlockPos pos) {
        return Sight.clickable(world, pos);
    }

    /** 此刻她站在 {@code block} 上时脚所在的节点({@link Goals#standingOn});站不上去为 null。 */
    public BlockPos standingOn(BlockPos block) {
        return Goals.standingOn(world, body, block);
    }

    /** 落到 {@code cell} 那一列里她待得住的节点({@link Stance#settle});那一列都待不住就是它自己。 */
    public BlockPos settle(BlockPos cell) {
        return Stance.settle(world, body, cell);
    }

    /**
     * 按 {@code spec} 走的路线会不会让她在节点 {@code pos} 上站着:身体站得住、是站着({@link Stance}),脚所在、头所在、脚下那一格
     * 都不是这份规格排除的种类。找一处站着干活的地方(钓鱼)、给主人画周围哪儿能站(环视)问的都是它。
     */
    public boolean standingSpot(BlockPos pos, RouteSpec spec) {
        Stance stance = Stance.at(world, body, pos);
        if (stance == null || !stance.grounded()) {
            return false;
        }
        return !spec.excludes(world, pos) && !spec.excludes(world, pos.above())
                && !spec.excludes(world, stance.support(pos.x(), pos.z()));
    }

    /** 她站直的身体放得进脚在 {@code (x, feetY, z)} 这一格的那个位置。 */
    public boolean fits(int x, int feetY, int z) {
        return Clearance.fits(world, body, x, feetY, z);
    }

    /** 身体盒子是 {@code box} 时,此刻托着她的方块。 */
    public Set<BlockPos> supports(AxisAlignedBB box) {
        return Footing.supports(world, body, box);
    }

    /**
     * 精确单格目标 {@code at(cell)} 确定不可达时返回英文缘由;可能可达(含未加载区块)返回 {@code null}。
     * 与 {@code Goals.Position.protection()} 保持一致:禁止往 {@code cell}/{@code cell.above()} 放方块,
     * 禁止挖 {@code cell.below()}。
     */
    public static String unreachableAt(NumenPlayer player, BlockPos cell, RouteSpec spec, boolean flying) {
        LiveWorld world = new LiveWorld(player.getServerForPlayer());
        if (!world.isLoaded(cell.getX(), cell.getZ())) {
            return null;
        }
        BodyStats stats = Snapshots.stats(player);
        Stance stance = Stance.at(world, stats, cell, flying);
        if (stance != null
            && !spec.excludes(world, cell)
            && !spec.excludes(world, cell.above())
            && (!stance.grounded() || !spec.excludes(world, stance.support(cell.x(), cell.z())))) {
            return null;
        }
        CostModel model = CompanionPorts.model(player, spec);
        List<BlockPos> blockers = Clearance.blockers(world, stats, cell.getX(), cell.getY(), cell.getZ());
        for (BlockPos pos : new BlockPos[] { cell, cell.above() }) {
            BlockState17 st = BlockState17.of(world, pos);
            if (spec.excludes(world, pos)) {
                if (st.liquid()) {
                    return NavText.name(st) + " at " + Listing.coords(pos) + " is excluded";
                }
                CostModel.Admission adm = model.admitDig(world, pos, st);
                if (!adm.ok()) {
                    return NavText.name(st) + " at " + Listing.coords(pos) + " is excluded and can't be removed: "
                        + NavText.refused(adm.refused(), adm.detail());
                }
            } else if (!st.isAir() && !st.liquid() && blockers.contains(pos)) {
                CostModel.Admission adm = model.admitDig(world, pos, st);
                // 保留 WOULD_COLLAPSE:上方落沙可能先挖掉,避免误杀。
                if (!adm.ok() && adm.refused() != Reason.WOULD_COLLAPSE) {
                    return NavText.refused(adm.refused(), adm.detail());
                }
            }
        }
        if (!flying && stance == null) {
            BlockPos below = cell.below();
            BlockState17 under = BlockState17.of(world, below);
            BlockState17 feetState = BlockState17.of(world, cell);
            if (spec.excludes(world, below)
                && !model.admitPlace(world, below, under).ok()
                && !Semantics.is(world, cell, Semantics.Kind.CLIMBABLE)
                && !feetState.getFluidState().isWater()) {
                return NavText.name(under) + " at " + Listing.coords(below) + " can't be stood on or replaced";
            }
        }
        return null;
    }
}
