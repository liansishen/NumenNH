package com.liansishen.numen.plugins.minecraft.task.move;

import com.liansishen.numen.plugins.minecraft.pathing.plan.Stance;
import com.liansishen.numen.plugins.minecraft.pathing.search.Goal;
import com.liansishen.numen.plugins.minecraft.pathing.world.Kinematics;

import com.liansishen.numen.plugins.minecraft.pathing.util.LongOpenHashSet;
import com.liansishen.numen.plugins.minecraft.pathing.util.LongSet;
import com.liansishen.numen.api.compat.BlockPos;
import net.minecraft.util.AxisAlignedBB;
import com.liansishen.numen.api.compat.Vec3d;

/**
 * 掉在地上的东西"走到旁边"是走到身体捡得到它的地方:原版玩家每刻拿自己的碰撞盒各向外放 {@value #GROW_XZ}(水平)、{@value #GROW_Y}(竖直)
 * 去碰物品的盒子,碰上了就捡。判据与原版是同一个,所以不必估"离它几格":贴着台沿的东西坐标取整落在悬空的格里,那一格站不进去,
 * 可从旁边一格就捡得到。
 *
 * <p>身体不必停在格中心:到了这一格之后朝物品走({@link MoveToCompanionTask} 收场的最后一段),走到碰上物品、或被碰撞挡住为止
 * (玩家、mineflayer-collectblock 的 {@code GoalFollow(物品, 0)}、Baritone 把目标设在掉落物所在处,都是这样让身体往里走)。
 * 被挡住时身体半宽贴墙,位置由几何定死:朝物品偏出格中心 {@link #LEAN}(半格减半个身宽),不靠停点的精度。{@link #contains}
 * 认的就是这一点,所以物品落在只有一格高、头顶是石头的坑里,从坑边那一格就捡得到,不必挖坑顶。
 */
final class ItemReach implements Goal {

    /** 原版捡东西时玩家盒子向外放的量。 */
    static final double GROW_XZ = 1.0;
    static final double GROW_Y = 0.5;
    private static final double PLAYER_WIDTH = 0.6;
    private static final double PLAYER_HEIGHT = 1.8;
    /** 站在一格里朝一侧走到被挡住,身体偏出格中心的量:半格减半个身宽。 */
    static final double LEAN = 0.5 - PLAYER_WIDTH / 2;

    private final AxisAlignedBB item;

    ItemReach(AxisAlignedBB item) {
        this.item = item;
    }

    /** 节点这一格里朝物品走到被挡住那一点({@link #LEAN})捡得到,竖直上按脚底的高度(落脚的格定了高度)。 */
    @Override
    public boolean contains(int x, int y, int z, Stance stance) {
        return touches(x, z, stance.feetY(), stance.feetY());
    }

    /**
     * 脚底在 {@code [feetLo, feetHi]} 之间时,{@code (x, z)} 这一列的格里捡不捡得到:{@link #contains} 与 {@link #endCells}
     * 共用这一个判据,前者给确切的脚底,后者给"脚在一格里任何高度"。
     */
    private boolean touches(int x, int z, double feetLo, double feetHi) {
        Vec3d c = center();
        return gap(x, c.x()) <= reachX() && gap(z, c.z()) <= reachZ()
                && feetLo - GROW_Y <= item.maxY && feetHi + PLAYER_HEIGHT + GROW_Y >= item.minY;
    }

    /** 这一列的格(坐标 {@code cell})里,朝物品走到头,身体中心离物品中心还剩多远。 */
    private static double gap(int cell, double center) {
        return Math.max(0, Math.abs(cell + 0.5 - center) - LEAN);
    }

    /** 身体的盒子此刻碰得上物品:原版每刻捡东西的判据。 */
    boolean reaches(AxisAlignedBB body) {
        return body.expand(GROW_XZ, GROW_Y, GROW_XZ).intersectsWith(item);
    }

    /** 物品的中心:朝它走。 */
    Vec3d center() {
        return new Vec3d((item.minX + item.maxX) * 0.5, (item.minY + item.maxY) * 0.5, (item.minZ + item.maxZ) * 0.5);
    }

    /** 脚在一格里任何高度时捡得到的格:水平、竖直各枚举到判据外一格为止,再逐格问 {@link #touches}。 */
    @Override
    public Anchor anchor(com.liansishen.numen.api.compat.Vec3d from) {
        Vec3d c = center();
        return new Anchor(c.x(), c.z());
    }

    @Override
    public LongSet endCells() {
        Vec3d c = center();
        LongSet cells = new LongOpenHashSet();
        for (int x = (int) Math.floor(c.x() - reachX() - LEAN); x <= Math.ceil(c.x() + reachX() + LEAN); x++) {
            for (int z = (int) Math.floor(c.z() - reachZ() - LEAN); z <= Math.ceil(c.z() + reachZ() + LEAN); z++) {
                for (int y = (int) Math.floor(item.minY - PLAYER_HEIGHT - GROW_Y) - 1; y <= Math.ceil(item.maxY + GROW_Y); y++) {
                    if (touches(x, z, y, y + 1)) {
                        cells.add(BlockPos.asLong(x, y, z));
                    }
                }
            }
        }
        return cells;
    }

    @Override
    public Heights heights() {
        return Goal.heightsOf(endCells());
    }

    /** 水平底价:节点中心离"能算到了的那一圈"的水平距离乘疾跑一格;欧氏距离不超过任何走法的格数。 */
    @Override
    public double estimate(int x, int y, int z, Kinematics.Pace pace) {
        Vec3d c = center();
        double dx = Math.max(0, Math.abs(x + 0.5 - c.x()) - (reachX() + LEAN));
        double dz = Math.max(0, Math.abs(z + 0.5 - c.z()) - (reachZ() + LEAN));
        return pace.sprint() * Math.hypot(dx, dz);
    }

    /** 水平上物品盒的中心到身体中心多远以内碰得上:身体半宽加向外放的量加物品半宽。 */
    private double reachX() {
        return PLAYER_WIDTH / 2 + GROW_XZ + (item.maxX - item.minX) / 2;
    }

    private double reachZ() {
        return PLAYER_WIDTH / 2 + GROW_XZ + (item.maxZ - item.minZ) / 2;
    }

    @Override
    public String toString() {
        return "pickUp(" + item + ")";
    }
}
