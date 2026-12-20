package com.liansishen.numen.poc;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;

import com.liansishen.numen.NumenMod;
import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.agent.scope.Handle;
import com.liansishen.numen.api.block.Touch;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.FluidState17;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.compat.WorldBorder17;
import com.liansishen.numen.api.entity.DigTime;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.plugins.minecraft.pathing.api.Snapshots;
import com.liansishen.numen.plugins.minecraft.pathing.api.VanillaTouch;
import com.liansishen.numen.plugins.minecraft.pathing.drive.LiveWorld;
import com.liansishen.numen.plugins.minecraft.pathing.plan.BodySnapshot;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Breath;
import com.liansishen.numen.plugins.minecraft.pathing.plan.CostModel;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Edit;
import com.liansishen.numen.plugins.minecraft.pathing.plan.EditedView;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Mobility;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Permit;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Threats;
import com.liansishen.numen.plugins.minecraft.pathing.plan.WorldView;
import com.liansishen.numen.plugins.minecraft.pathing.search.AStar;
import com.liansishen.numen.plugins.minecraft.pathing.search.Favoring;
import com.liansishen.numen.plugins.minecraft.pathing.search.Goals;
import com.liansishen.numen.plugins.minecraft.pathing.search.Origin;
import com.liansishen.numen.plugins.minecraft.pathing.search.Route;
import com.liansishen.numen.plugins.minecraft.pathing.search.Search;
import com.liansishen.numen.plugins.minecraft.pathing.search.SearchResult;
import com.liansishen.numen.plugins.minecraft.pathing.search.SearchView;
import com.liansishen.numen.plugins.minecraft.pathing.search.WorldSnapshot;
import com.liansishen.numen.plugins.minecraft.pathing.spec.BlockBans;
import com.liansishen.numen.plugins.minecraft.pathing.spec.PositionCosts;
import com.liansishen.numen.plugins.minecraft.pathing.spec.PositionCosts.Use;
import com.liansishen.numen.plugins.minecraft.pathing.spec.RouteSpec;
import com.liansishen.numen.plugins.minecraft.pathing.util.Entities17;
import com.liansishen.numen.plugins.minecraft.pathing.world.BodyStats;
import com.liansishen.numen.plugins.minecraft.pathing.world.CellFlags;
import com.liansishen.numen.plugins.minecraft.pathing.world.Clearance;
import com.liansishen.numen.plugins.minecraft.pathing.world.Footing;
import com.liansishen.numen.plugins.minecraft.pathing.world.Semantics;
import com.liansishen.numen.plugins.minecraft.pathing.world.Stepping;

/**
 * 阶段 2.1 寻路实机回归套件（在真实 GTNH 2.9 LaunchClassLoader 与完整方块注册表下运行）。
 */
final class PathingPocSuite {

    private static final BodyStats PLAYER = new BodyStats(
        BodyStats.Dims.PLAYER,
        0.5D,
        0.42D,
        0.08D,
        0.1D,
        4.5D,
        false,
        false);

    private PathingPocSuite() {}

    static void verify(WorldServer overworld, NumenPlayer body) {
        Handle touchHandle = Questions.BLOCK_TOUCH.register("poc_vanilla_touch", new VanillaTouch());
        try {
            verifyLiveWorldSnapshot(overworld, body);
            verifyGeometrySemanticsFluidAndTouch();
            verifyEditedViewAndDoorDoubleHalfToggle();
            verifyAStarScenarios();
            verifyPositionCostsAndBlockBans();
            NumenMod.LOG.info(
                "[NUMEN-POC] PathingPocSuite (WorldSnapshot + geometry + wood door + 6 A* scenarios) OK");
        } finally {
            touchHandle.close();
        }
    }

    private static void verifyLiveWorldSnapshot(WorldServer overworld, NumenPlayer body) {
        BlockPos from = Entities17.cell(body);
        WorldSnapshot snapshot = WorldSnapshot.around(overworld, from, WorldSnapshot.SEARCH_RADIUS);
        assertTrue(snapshot.isLoaded(from.x(), from.z()),
            "WorldSnapshot did not mark companion column loaded at " + from);

        BodySnapshot bodySnap = Snapshots.of(body).afoot();
        LiveWorld live = new LiveWorld(overworld);
        BlockPos start = Origin.of(live, bodySnap.stats(), body.posX, Entities17.feetY(body), body.posZ)
            .orElse(from);
        CostModel model = CostModel.of(
            RouteSpec.defaults(),
            bodySnap,
            (change, pos, state, view) -> Permit.ALLOW,
            Optional::empty,
            Threats.NONE);
        Search search = new Search(snapshot, model, start, Goals.at(start), 256, Favoring.NONE);
        SearchResult result = AStar.run(search, () -> false);
        assertTrue(result != null && result.route() != null,
            "AStar.run returned null route for self goal at " + start + ": " + result);
    }

    private static void verifyGeometrySemanticsFluidAndTouch() {
        TestWorld17 world = flatWorld(-5, 5, -5, 5, 63);
        assertClose(64.0D, Footing.height(world, PLAYER, 0, 64, 0), 1e-5, "stone footing");
        assertTrue(Clearance.fits(world, PLAYER, 0, 64.0D, 0), "stone clearance");
        assertTrue(Clearance.solid(BlockState17.of(Blocks.stone)), "stone solid");
        assertEquals(Stepping.Step.WALK, Stepping.between(world, PLAYER, 0, 64.0D, 0, 1, 0, 64.0D), "flat walk");

        world.set(1, 64, 0, Blocks.stone, 0);
        assertEquals(Stepping.Step.JUMP, Stepping.between(world, PLAYER, 0, 64.0D, 0, 1, 0, 65.0D), "1-block jump");

        world.set(2, 64, 0, Blocks.stone_slab, 0);
        assertClose(64.5D, Footing.height(world, PLAYER, 2, 64, 0), 1e-5, "bottom slab footing");
        assertEquals(Stepping.Step.WALK, Stepping.between(world, PLAYER, 0, 64.0D, 0, -1, 0, 64.0D), "slab walk");

        world.set(-2, 64, 0, Blocks.fence, 0);
        assertEquals(Stepping.Step.BLOCKED, Stepping.between(world, PLAYER, -1, 64.0D, 0, -1, 0, 65.0D), "fence blocked");

        world.set(0, 63, 2, Blocks.soul_sand, 0);
        assertClose(63.875D, Footing.height(world, PLAYER, 0, 63, 2), 1e-5, "soul sand footing");
        assertClose(0.4D, Semantics.speedFactor(BlockState17.of(Blocks.soul_sand)), 1e-5, "soul sand speedFactor");

        double[] stairTops = Footing.tops(PLAYER, BlockState17.of(Blocks.oak_stairs, 0));
        assertEquals(2, stairTops.length, "stairs box count");
        assertClose(0.5D, stairTops[0], 1e-5, "stairs lower top");
        assertClose(1.0D, stairTops[1], 1e-5, "stairs upper top");

        assertTrue(!Semantics.isOpenMeta(BlockState17.of(Blocks.trapdoor, 0)), "trapdoor closed");
        assertTrue(Semantics.isOpenMeta(Semantics.toggled(BlockState17.of(Blocks.trapdoor, 0))), "trapdoor opened");
        assertTrue(!Semantics.isOpenMeta(BlockState17.of(Blocks.fence_gate, 0)), "fence_gate closed");
        assertTrue(Semantics.isOpenMeta(Semantics.toggled(BlockState17.of(Blocks.fence_gate, 0))), "fence_gate opened");

        world.set(3, 64, 3, Blocks.water, 0);
        world.set(4, 64, 3, Blocks.flowing_water, 1);
        FluidState17 srcWater = world.getFluidState(3, 64, 3);
        assertTrue(srcWater.isWater() && srcWater.isSource(), "water source");
        Vec3d flow = world.getFluidState(4, 64, 3).getFlow(world, new BlockPos(4, 64, 3));
        assertTrue(flow.x() > 0.0D, "water flow +X");

        VanillaTouch touch = new VanillaTouch();
        assertTrue(touch.touches(BlockState17.of(Blocks.lava)).contains(Touch.HURTS), "lava hurts");
        assertTrue(touch.touches(BlockState17.of(Blocks.cactus)).contains(Touch.HURTS), "cactus hurts");
        assertTrue(touch.touches(BlockState17.of(Blocks.farmland)).contains(Touch.BREAKS_ON_LANDING), "farmland trample");
        assertTrue((CellFlags.of(BlockState17.of(Blocks.lava)) & CellFlags.HARMFUL) != 0, "lava cell flag harmful");
    }

    private static void verifyEditedViewAndDoorDoubleHalfToggle() {
        TestWorld17 world = flatWorld(-2, 2, -2, 2, 63);
        world.set(0, 64, 0, Blocks.wooden_door, 0);
        world.set(0, 65, 0, Blocks.wooden_door, 8);

        WorldView afterDoor = EditedView.after(world,
            List.of(new Edit.Door(new BlockPos(0, 65, 0), BlockState17.of(Blocks.wooden_door, 8))));
        assertEquals(4, afterDoor.getBlockState(0, 64, 0).meta(), "door lower meta flipped to open");
        assertTrue(Semantics.isOpen(afterDoor, new BlockPos(0, 64, 0), afterDoor.getBlockState(0, 64, 0)),
            "door lower isOpen");
        assertTrue(Semantics.isOpen(afterDoor, new BlockPos(0, 65, 0), afterDoor.getBlockState(0, 65, 0)),
            "door upper isOpen");

        EditedView.Reusable reusable = new EditedView.Reusable(world);
        WorldView dug = reusable.load(List.of(new Edit.Dig(new BlockPos(0, 63, 0),
            BlockState17.of(Blocks.stone), Permit.ALLOW, false, true)));
        assertTrue(dug.getBlockState(0, 63, 0).isAir(), "reusable dig");

        WorldView placed = reusable.load(List.of(new Edit.Place(new BlockPos(1, 64, 0),
            BlockState17.AIR, Blocks.cobblestone, Permit.ALLOW)));
        assertEquals(Blocks.stone, placed.getBlockState(0, 63, 0).getBlock(), "reusable reset stone");
        assertEquals(Blocks.cobblestone, placed.getBlockState(1, 64, 0).getBlock(), "reusable place cobble");
    }

    private static void verifyAStarScenarios() {
        // 1. 平地直达
        TestWorld17 flat = flatWorld(-2, 8, -2, 2, 63);
        SearchResult r1 = AStar.run(
            new Search(flat, model(RouteSpec.defaults(), survivalBody()),
                new BlockPos(0, 64, 0), Goals.at(new BlockPos(6, 64, 0)), 1000, Favoring.NONE),
            () -> false);
        assertEquals(SearchResult.Stop.ARRIVED, r1.stop(), "flat arrived");
        assertEquals(new BlockPos(6, 64, 0), r1.route().end(), "flat end");

        // 2. 绕墙
        TestWorld17 walled = flatWorld(-2, 8, -4, 4, 63);
        for (int z = -2; z <= 2; z++) {
            walled.set(3, 64, z, Blocks.stone, 0);
            walled.set(3, 65, z, Blocks.stone, 0);
        }
        SearchResult r2 = AStar.run(
            new Search(walled, model(RouteSpec.defaults(), survivalBody()),
                new BlockPos(0, 64, 0), Goals.at(new BlockPos(6, 64, 0)), 2000, Favoring.NONE),
            () -> false);
        assertEquals(SearchResult.Stop.ARRIVED, r2.stop(), "walled arrived");

        // 3. 跳上 1 格台阶
        TestWorld17 step = flatWorld(-1, 5, -1, 1, 63);
        for (int x = 3; x <= 5; x++) {
            for (int z = -1; z <= 1; z++) {
                step.set(x, 64, z, Blocks.stone, 0);
            }
        }
        SearchResult r3 = AStar.run(
            new Search(step, model(RouteSpec.defaults(), survivalBody()),
                new BlockPos(0, 64, 0), Goals.at(new BlockPos(4, 65, 0)), 1000, Favoring.NONE),
            () -> false);
        assertEquals(SearchResult.Stop.ARRIVED, r3.stop(), "step arrived");

        // 4. 梯子垂直攀爬
        TestWorld17 ladderWorld = flatWorld(-1, 4, -1, 1, 63);
        for (int y = 64; y <= 67; y++) {
            ladderWorld.set(1, y, 0, Blocks.stone, 0);
            ladderWorld.set(0, y, 0, Blocks.ladder, 4);
        }
        ladderWorld.set(2, 67, 0, Blocks.stone, 0);
        SearchResult r4 = AStar.run(
            new Search(ladderWorld, model(RouteSpec.defaults(), survivalBody()),
                new BlockPos(0, 64, 0), Goals.at(new BlockPos(1, 68, 0)), 1500, Favoring.NONE),
            () -> false);
        assertEquals(SearchResult.Stop.ARRIVED, r4.stop(), "ladder arrived");

        // 5. 穿过关闭的 2 格高木门：仅产生 1 个 Edit.Door，且落在下半格
        TestWorld17 doorWorld = flatWorld(-1, 5, -1, 1, 63);
        for (int z = -1; z <= 1; z++) {
            if (z != 0) {
                doorWorld.set(2, 64, z, Blocks.stone, 0);
                doorWorld.set(2, 65, z, Blocks.stone, 0);
            }
        }
        doorWorld.set(2, 64, 0, Blocks.wooden_door, 0);
        doorWorld.set(2, 65, 0, Blocks.wooden_door, 8);
        for (int x = -1; x <= 5; x++) {
            doorWorld.set(x, 64, -2, Blocks.stone, 0);
            doorWorld.set(x, 65, -2, Blocks.stone, 0);
            doorWorld.set(x, 64, 2, Blocks.stone, 0);
            doorWorld.set(x, 65, 2, Blocks.stone, 0);
        }
        SearchResult r5 = AStar.run(
            new Search(doorWorld, model(RouteSpec.defaults(), survivalBody()),
                new BlockPos(0, 64, 0), Goals.at(new BlockPos(4, 64, 0)), 1500, Favoring.NONE),
            () -> false);
        assertEquals(SearchResult.Stop.ARRIVED, r5.stop(), "door arrived");
        List<Edit.Door> doorEdits = r5.route().legs().stream()
            .flatMap(leg -> leg.maneuver().edits().stream())
            .filter(Edit.Door.class::isInstance)
            .map(Edit.Door.class::cast)
            .toList();
        assertEquals(1, doorEdits.size(), "expected exactly 1 Edit.Door, got " + doorEdits);
        assertEquals(new BlockPos(2, 64, 0), doorEdits.get(0).pos(), "door edit normalized to lower half");

        // 6. 封闭房间：禁挖不可达，许挖可破墙直达
        TestWorld17 sealed = flatWorld(-2, 6, -2, 2, 63);
        for (int x = 1; x <= 5; x++) {
            for (int z = -2; z <= 2; z++) {
                if (x == 1 || x == 5 || z == -2 || z == 2) {
                    sealed.set(x, 64, z, Blocks.stone, 0);
                    sealed.set(x, 65, z, Blocks.stone, 0);
                }
            }
        }
        for (int z = -1; z <= 1; z++) {
            for (int x = 2; x <= 4; x++) {
                sealed.set(x, 66, z, Blocks.stone, 0);
            }
        }
        SearchResult noDig = AStar.run(
            new Search(sealed, model(RouteSpec.defaults(), survivalBody(new ItemStack(Items.iron_pickaxe))),
                new BlockPos(0, 64, 0), Goals.at(new BlockPos(3, 64, 0)), 1500, Favoring.NONE),
            () -> false);
        assertEquals(SearchResult.Stop.EXHAUSTED, noDig.stop(), "sealed without dig exhausted");
        assertTrue(noDig.route() == null, "sealed without dig null route");

        RouteSpec digSpec = RouteSpec.defaults().edit().dig(true).build();
        SearchResult withDig = AStar.run(
            new Search(sealed, model(digSpec, survivalBody(new ItemStack(Items.iron_pickaxe))),
                new BlockPos(0, 64, 0), Goals.at(new BlockPos(3, 64, 0)), 2000, Favoring.NONE),
            () -> false);
        assertEquals(SearchResult.Stop.ARRIVED, withDig.stop(), "sealed with dig arrived");
        assertTrue(withDig.route().alterations() >= 1, "sealed with dig altered terrain");
    }

    private static void verifyPositionCostsAndBlockBans() {
        TestWorld17 world = flatWorld(0, 5, -1, 1, 63);
        long blockedCell = BlockPos.asLong(2, 64, 0);
        PositionCosts costs = PositionCosts.builder()
            .forbid(Use.PASS, blockedCell)
            .add(Use.PASS, BlockPos.asLong(2, 64, -1), 100.0D)
            .build();
        RouteSpec spec = RouteSpec.defaults().edit().positions(costs)
            .bans(new BlockBans(java.util.Set.of(Blocks.chest), java.util.Set.of(), java.util.Set.of()))
            .build();
        SearchResult result = AStar.run(
            new Search(world, model(spec, survivalBody()),
                new BlockPos(0, 64, 0), Goals.at(new BlockPos(4, 64, 0)), 1000, Favoring.NONE),
            () -> false);
        assertEquals(SearchResult.Stop.ARRIVED, result.stop(), "cost avoidance arrived");
        Route route = result.route();
        assertTrue(route.legs().stream().noneMatch(leg -> leg.maneuver().to().equals(new BlockPos(2, 64, 0))),
            "route avoided forbidden cell");
        assertTrue(route.legs().stream().anyMatch(leg -> leg.maneuver().to().equals(new BlockPos(2, 64, 1))),
            "route chose cheaper side");
    }

    private static BodySnapshot survivalBody(ItemStack... items) {
        return new BodySnapshot(
            PLAYER,
            GameType.SURVIVAL,
            20.0F,
            3.0D,
            1.0D,
            20,
            0.0D,
            List.of(items),
            new DigTime.Mining(-1, -1, false),
            new Breath(300, 300, 0, 0.0D, false),
            new Mobility(false, false, 0.05F, 0, 0, 0));
    }

    private static CostModel model(RouteSpec spec, BodySnapshot body) {
        return CostModel.of(spec, body, (c, p, s, v) -> Permit.ALLOW, Optional::empty, Threats.NONE);
    }

    private static TestWorld17 flatWorld(int minX, int maxX, int minZ, int maxZ, int floorY) {
        TestWorld17 world = new TestWorld17();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                world.set(x, floorY, z, Blocks.stone, 0);
            }
        }
        return world;
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("PathingPocSuite failed: " + msg);
        }
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError("PathingPocSuite failed (" + msg + "): expected=" + expected + ", actual=" + actual);
        }
    }

    private static void assertClose(double expected, double actual, double eps, String msg) {
        if (Math.abs(expected - actual) > eps) {
            throw new AssertionError("PathingPocSuite failed (" + msg + "): expected=" + expected + ", actual=" + actual);
        }
    }

    private static final class TestWorld17 implements SearchView {

        private final Map<Long, BlockState17> blocks = new HashMap<>();

        void set(int x, int y, int z, Block block, int meta) {
            BlockState17 st = BlockState17.of(block, meta);
            long key = BlockPos.asLong(x, y, z);
            if (st.isAir()) {
                blocks.remove(key);
            } else {
                blocks.put(key, st);
            }
        }

        @Override
        public boolean isLoaded(int x, int z) {
            return x >= -16 && x <= 16 && z >= -16 && z <= 16;
        }

        @Override
        public BlockState17 getBlockState(int x, int y, int z) {
            return blocks.getOrDefault(BlockPos.asLong(x, y, z), BlockState17.AIR);
        }

        @Override
        public BlockState17 loadedBlockState(BlockPos pos) {
            return isLoaded(pos.x(), pos.z()) ? getBlockState(pos.x(), pos.y(), pos.z()) : null;
        }

        @Override
        public void forEachBlock(int fromY, int toY, Predicate<BlockState17> wanted,
            ObjIntConsumer<BlockState17> visitor) {
            for (Map.Entry<Long, BlockState17> entry : blocks.entrySet()) {
                int y = BlockPos.getY(entry.getKey());
                if (y >= fromY && y < toY && wanted.test(entry.getValue())) {
                    visitor.accept(entry.getValue(), y);
                }
            }
        }

        @Override
        public WorldBorder17 border() {
            return WorldBorder17.DEFAULT;
        }

        @Override
        public boolean ultraWarm() {
            return false;
        }

        @Override
        public boolean airSection(int x, int y, int z) {
            return false;
        }
    }
}
