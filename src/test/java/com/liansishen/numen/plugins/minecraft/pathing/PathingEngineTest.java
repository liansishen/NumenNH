package com.liansishen.numen.plugins.minecraft.pathing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.FluidState17;
import com.liansishen.numen.api.compat.SectionPos17;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.compat.WorldBorder17;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Breath;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Mobility;
import com.liansishen.numen.plugins.minecraft.pathing.search.Goal;
import com.liansishen.numen.plugins.minecraft.pathing.search.Goals;
import com.liansishen.numen.plugins.minecraft.pathing.spec.PositionCosts;
import com.liansishen.numen.plugins.minecraft.pathing.spec.PositionCosts.Use;
import com.liansishen.numen.plugins.minecraft.pathing.spec.RouteSpec;
import com.liansishen.numen.plugins.minecraft.pathing.util.HashCommon;
import com.liansishen.numen.plugins.minecraft.pathing.util.Long2DoubleMap;
import com.liansishen.numen.plugins.minecraft.pathing.util.Long2DoubleMaps;
import com.liansishen.numen.plugins.minecraft.pathing.util.Long2DoubleOpenHashMap;
import com.liansishen.numen.plugins.minecraft.pathing.util.Long2ObjectOpenHashMap;
import com.liansishen.numen.plugins.minecraft.pathing.util.LongArrayList;
import com.liansishen.numen.plugins.minecraft.pathing.util.LongOpenHashSet;
import com.liansishen.numen.plugins.minecraft.pathing.util.LongSet;
import com.liansishen.numen.plugins.minecraft.pathing.util.LongSets;
import com.liansishen.numen.plugins.minecraft.pathing.world.BodyStats;
import com.liansishen.numen.plugins.minecraft.pathing.world.Kinematics;
import com.liansishen.numen.plugins.minecraft.pathing.world.Semantics.Kind;

/**
 * 阶段 2.1 纯 JUnit 无头单元测试（零 Forge 类加载器 / {@code Blocks} 注册表依赖）。
 * 依赖真实 1.7.10 方块注册表的几何/木门/6 大 A* 场景回归套件见 {@code PathingPocSuite}（于 {@code runServer21} 实机执行）。
 */
public class PathingEngineTest {

    private static final BodyStats PLAYER = new BodyStats(
        BodyStats.Dims.PLAYER,
        0.5D,
        0.42D,
        0.08D,
        0.1D,
        4.5D,
        false,
        false);

    @Test
    public void testPrimitiveLongCollections() {
        assertEquals(16, HashCommon.nextPowerOfTwo(9));
        assertTrue(HashCommon.mix(12345L) != HashCommon.mix(12346L));

        LongOpenHashSet set = new LongOpenHashSet(4);
        assertTrue(set.add(0L));
        assertFalse(set.add(0L));
        assertTrue(set.contains(0L));
        for (int i = -100; i <= 100; i++) {
            long packed = BlockPos.asLong(i, 64, -i * 2);
            assertTrue(set.add(packed));
            assertEquals(i, BlockPos.getX(packed));
            assertEquals(64, BlockPos.getY(packed));
            assertEquals(-i * 2, BlockPos.getZ(packed));
        }
        assertEquals(202, set.size());
        assertTrue(set.remove(0L));
        assertFalse(set.contains(0L));

        LongOpenHashSet retained = new LongOpenHashSet(new long[] { 1L, 2L, 3L, 4L });
        assertTrue(retained.retainAll(new LongOpenHashSet(new long[] { 2L, 4L, 9L })));
        assertEquals(2, retained.size());
        assertTrue(retained.contains(2L) && retained.contains(4L));

        LongSet single = LongSet.of(42L);
        assertTrue(single.contains(42L));
        assertEquals(1, single.size());
        assertTrue(LongSets.EMPTY_SET.isEmpty());

        Long2DoubleOpenHashMap map = new Long2DoubleOpenHashMap(4);
        map.defaultReturnValue(-1.0D);
        assertEquals(-1.0D, map.get(0L), 1e-9);
        map.put(0L, 1.5D);
        map.addTo(0L, 2.5D);
        assertEquals(4.0D, map.get(0L), 1e-9);
        map.put(99L, 7.0D);
        assertTrue(map.keySet().contains(0L) && map.keySet().contains(99L));
        Long2DoubleMap ro = Long2DoubleMaps.unmodifiable(map);
        assertEquals(7.0D, ro.get(99L), 1e-9);

        Long2ObjectOpenHashMap<String> objMap = new Long2ObjectOpenHashMap<>(2);
        objMap.put(0L, "zero");
        objMap.computeIfAbsent(1L, k -> "one");
        assertEquals("zero", objMap.get(0L));
        assertEquals("one", objMap.get(1L));
        assertEquals(2, objMap.values().size());

        LongArrayList list = new LongArrayList(2);
        list.add(10L);
        list.add(20L);
        list.add(30L);
        assertEquals(3, list.size());
        assertEquals(20L, list.getLong(1));
        assertTrue(list.contains(30L));
    }

    @Test
    public void testCompatCoordsBorderAndFluidEmpty() {
        long p = BlockPos.asLong(-17, 72, 33);
        long moved = BlockPos.offset(p, 5, -2, -3);
        assertEquals(new BlockPos(-12, 70, 30), BlockPos.of(moved));
        assertEquals(10, new BlockPos(0, 0, 0).distManhattan(new BlockPos(3, -4, 3)));

        BlockPos.Mutable mut = new BlockPos.Mutable().set(p).setY(64).move(2, 1, -1);
        assertEquals(new BlockPos(-15, 65, 32), mut.immutable());

        Vec3d a = new Vec3d(1.0D, 2.0D, 3.0D);
        Vec3d b = new Vec3d(5.0D, 6.0D, 11.0D);
        assertEquals(new Vec3d(2.0D, 6.0D, 9.0D), a.multiply(2.0D, 3.0D, 3.0D));
        assertEquals(5.0D, new Vec3d(3.0D, 10.0D, 4.0D).horizontalDistance(), 1e-9);
        assertEquals(new Vec3d(3.0D, 4.0D, 7.0D), a.lerp(b, 0.5D));

        assertEquals(4, Direction.HORIZONTAL.length);
        long sec = SectionPos17.blockToSection(BlockPos.asLong(-32, 65, 48));
        assertEquals(-2, SectionPos17.x(sec));
        assertEquals(4, SectionPos17.y(sec));
        assertEquals(3, SectionPos17.z(sec));

        assertTrue(WorldBorder17.DEFAULT.isWithinBounds(0, 0));
        WorldBorder17 border = WorldBorder17.of(10.0D, -10.0D, 50.0D);
        assertTrue(border.isWithinBounds(10, -10));
        assertFalse(border.isWithinBounds(100, -10));
        assertEquals(50.0D, border.getDistanceToBorder(10.0D, -10.0D), 1e-9);
        assertEquals(new BlockPos(60, 64, -60), border.clampToBounds(999.0D, 64.0D, -999.0D));

        assertTrue(FluidState17.EMPTY.isEmpty());
        assertFalse(FluidState17.EMPTY.isWater());
        assertEquals(0, FluidState17.EMPTY.getAmount());
        assertEquals(Vec3d.ZERO, FluidState17.EMPTY.getFlow(null, BlockPos.ZERO));
    }

    @Test
    public void testKinematicsPhysicsFormulas() {
        double walk = Kinematics.walkSpeed(PLAYER);
        double sprint = Kinematics.sprintSpeed(PLAYER);
        assertTrue("walk speed should be positive", walk > 0.1D);
        assertTrue("sprint should be faster than walk", sprint > walk);
        assertTrue("wade should be slower than walk", Kinematics.wadeTicksPerBlock(PLAYER, 0.0D) > Kinematics.walkTicksPerBlock(PLAYER));

        double jumpH = Kinematics.jumpHeight(PLAYER, 1.0D);
        assertEquals(1.252D, jumpH, 0.02D);
        assertTrue(Kinematics.landTicks(PLAYER, 1.0D, 1.0D) < 20.0D);
        assertTrue(Kinematics.jumpCycleTicks(PLAYER, 1.0D, 1.0D) >= Kinematics.JUMP_DELAY);
        assertTrue(Kinematics.fallTicks(PLAYER.gravity(), 4.0D) > Kinematics.fallTicks(PLAYER.gravity(), 1.0D));
        assertTrue(Kinematics.ticksToLand(10.0D, 0.0D, 0.0D, PLAYER.gravity(), 100) >= 1);
        assertTrue(Kinematics.climbUpTicksPerBlock(PLAYER) > 0.0D);
        assertTrue(Kinematics.climbDownTicksPerBlock() > 0.0D);

        Kinematics.Motion start = new Kinematics.Motion(Vec3d.ZERO, Vec3d.ZERO);
        Kinematics.Motion afterFly = Kinematics.fly(start, new Kinematics.Keys(1, 0, true, false, true, 0.0F, 0.0F, false), 0.05F);
        assertTrue(afterFly.pos().z() > 0.0D && afterFly.pos().y() > 0.0D);
        Kinematics.Stop stop = Kinematics.flyStop(0.05F, Kinematics.flySpeed(0.05F, true));
        assertTrue(stop.ticks() > 0 && stop.distance() > 0.0D);

        Kinematics.Motion afterGlide = Kinematics.glide(
            new Kinematics.Motion(new Vec3d(0.0D, 100.0D, 0.0D), new Vec3d(0.0D, -0.1D, 0.5D)),
            Kinematics.Keys.idle(0.0F, 5.0F),
            0.08D);
        assertTrue(afterGlide.pos().z() > 0.0D);
    }

    @Test
    public void testPositionCostsRouteSpecBreathAndMobility() {
        long p1 = BlockPos.asLong(1, 64, 1);
        long p2 = BlockPos.asLong(2, 64, 2);
        long p3 = BlockPos.asLong(3, 64, 3);
        PositionCosts c1 = PositionCosts.builder()
            .forbid(Use.PASS, p1)
            .forbid(Use.DIG, cell -> BlockPos.getX(cell) >= 100)
            .add(Use.PASS, p2, 12.0D)
            .confine(Use.PLACE, new LongOpenHashSet(new long[] { p1, p2 }))
            .build();
        PositionCosts c2 = PositionCosts.builder()
            .add(Use.PASS, p2, 8.0D)
            .confine(Use.PLACE, new LongOpenHashSet(new long[] { p2, p3 }))
            .build();
        PositionCosts merged = c1.plus(c2);
        assertTrue(merged.forbids(Use.PASS, p1));
        assertTrue(merged.forbids(Use.DIG, BlockPos.asLong(105, 64, 0)));
        assertFalse(merged.forbids(Use.DIG, p2));
        assertEquals(20.0D, merged.extra(Use.PASS, p2), 1e-9);
        assertFalse(merged.forbids(Use.PLACE, p2));
        assertTrue(merged.forbids(Use.PLACE, p1));
        assertTrue(merged.forbids(Use.PLACE, p3));

        RouteSpec defaults = RouteSpec.defaults();
        assertFalse(defaults.dig());
        assertFalse(defaults.place());
        assertTrue(defaults.excluded().contains(Kind.LAVA));
        RouteSpec custom = defaults.edit().dig(true).allow(Kind.FLOWING_WATER).build();
        assertTrue(custom.dig());
        assertFalse(custom.excluded().contains(Kind.FLOWING_WATER));

        Breath breath = new Breath(300, 300, 0.0D, 0.0D, false);
        Breath.Air drained = breath.after(breath.now(), true, 100.0D);
        assertEquals(200.0D, drained.left(), 1e-9);
        Breath.Air refilled = breath.after(drained, false, 10.0D);
        assertEquals(240.0D, refilled.left(), 1e-9);

        Mobility flying = new Mobility(true, true, 0.05F, 0, 0, 0);
        assertFalse(flying.afoot().mayFly());
        assertFalse(flying.afoot().flying());
    }

    @Test
    public void testGoalsEstimatesAndBounds() {
        Goals.Position target = Goals.at(new BlockPos(10, 64, 0));
        assertTrue(target.contains(10, 64, 0, null));
        assertFalse(target.contains(9, 64, 0, null));
        assertEquals(new Goal.Heights(64, 64), target.heights());
        assertNotNull(target.endCells());
        assertTrue(target.endCells().contains(BlockPos.asLong(10, 64, 0)));
        assertNotNull(target.anchor(Vec3d.ZERO));
        assertEquals(Math.hypot(10.5D, 0.5D), target.anchor(Vec3d.ZERO).distance(Vec3d.ZERO), 1e-9);
        assertTrue(target.estimate(0, 64, 0, Kinematics.pace(PLAYER)) > 0.0D);

        Goals.Position col = Goals.column(5, -5);
        assertTrue(col.contains(5, 10, -5, null));
        assertNull(col.heights());

        Goals.Position lvl = Goals.level(70);
        assertTrue(lvl.contains(100, 70, -200, null));
        assertEquals(new Goal.Heights(70, 70), lvl.heights());

        Goal ring = Goals.within(Goals.at(new BlockPos(0, 64, 0)), 2.0D, 4.0D);
        assertFalse(ring.contains(0, 64, 0, null));
        assertTrue(ring.contains(3, 64, 0, null));
        assertFalse(ring.contains(6, 64, 0, null));
    }

    @Test
    public void testFlightKinematicsMatches1710() {
        double sprintFly = Kinematics.flySpeed(0.05F, true);
        double normalFly = Kinematics.flySpeed(0.05F, false);
        double expected = (0.05D * 0.98D) / (1.0D - 0.91D);
        assertEquals(normalFly, sprintFly, 1e-6);
        assertEquals(expected, sprintFly, 1e-6);
        assertEquals(0.005D, Kinematics.REST, 1e-9);

        Kinematics.Motion start = new Kinematics.Motion(Vec3d.ZERO, Vec3d.ZERO);
        Kinematics.Motion sprinting = Kinematics.fly(start,
            new Kinematics.Keys(1, 0, false, false, true, 0.0F, 0.0F, false), 0.05F);
        Kinematics.Motion normal = Kinematics.fly(start,
            new Kinematics.Keys(1, 0, false, false, false, 0.0F, 0.0F, false), 0.05F);
        assertEquals(normal.pos().z(), sprinting.pos().z(), 1e-9);
        assertEquals(normal.pos().x(), sprinting.pos().x(), 1e-9);
    }
}
