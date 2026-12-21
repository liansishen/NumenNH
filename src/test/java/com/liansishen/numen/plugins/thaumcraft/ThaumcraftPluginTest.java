package com.liansishen.numen.plugins.thaumcraft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.Test;

import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.ApiRegistry;
import com.liansishen.numen.api.sdk.ApiTester;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftLogic.CruciblePlanEstimate;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftResearchSolver.Cell;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftResearchSolver.InfusionStabilityEstimate;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftResearchSolver.SolveResult;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * Thaumcraft 联动插件纯 JUnit 测试：零客户端 / TC4 运行时依赖。
 */
public class ThaumcraftPluginTest {

    @Test
    public void validatesArgumentsAndVisConversion() {
        assertEquals(16, ThaumcraftLogic.normalizeRadius(Optional.empty(), 16, 48));
        assertEquals(48, ThaumcraftLogic.normalizeRadius(Optional.of(48), 16, 48));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizeRadius(Optional.of(0), 16, 48));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizeRadius(Optional.of(49), 16, 48));

        assertEquals(1, ThaumcraftLogic.normalizeMinKeep(Optional.empty()));
        assertEquals(0, ThaumcraftLogic.normalizeMinKeep(Optional.of(0)));
        assertEquals(1000, ThaumcraftLogic.normalizeMinKeep(Optional.of(1000)));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizeMinKeep(Optional.of(-1)));

        assertEquals(0, ThaumcraftLogic.normalizeMaxFlux(Optional.empty()));
        assertEquals(15, ThaumcraftLogic.normalizeMaxFlux(Optional.of(15)));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizeMaxFlux(Optional.of(201)));

        assertEquals("all", ThaumcraftLogic.normalizeRecipeType(Optional.empty()));
        assertEquals("arcane", ThaumcraftLogic.normalizeRecipeType(Optional.of("ARCANE")));
        assertEquals("crucible", ThaumcraftLogic.normalizeRecipeType(Optional.of("crucible")));
        assertEquals("infusion", ThaumcraftLogic.normalizeRecipeType(Optional.of("infusion")));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizeRecipeType(Optional.of("runic")));

        assertEquals(25.0, ThaumcraftLogic.centivisToVis(2500), 0.0001);
        assertEquals(5.25, ThaumcraftLogic.centivisToVis(525), 0.0001);
        assertEquals(1100, ThaumcraftLogic.effectiveCostCentivis(10, 1.1));
        assertEquals(800, ThaumcraftLogic.effectiveCostCentivis(10, 0.8));
        assertEquals("Nitor", ThaumcraftLogic.stripFormatting("\u00a7eNitor\u00a7r"));
    }

    @Test
    public void estimatesCrucibleOverflowAndLeftoverFlux() {
        // 精确配方无残留无溢出
        CruciblePlanEstimate exact = ThaumcraftLogic.estimateCrucibleExcess(
            Map.of(),
            Map.of("ignis", 3, "lux", 3, "potentia", 3),
            Map.of("ignis", 3, "lux", 3, "potentia", 3),
            100);
        assertTrue(exact.canCraft());
        assertEquals(0, exact.overflowTags());
        assertEquals(0, exact.leftoverTotal());
        assertEquals(0, exact.excessRisk());

        // 残留风险计算
        CruciblePlanEstimate leftover = ThaumcraftLogic.estimateCrucibleExcess(
            Map.of("aqua", 2),
            Map.of("ignis", 5, "lux", 4),
            Map.of("ignis", 3, "lux", 3),
            100);
        assertTrue(leftover.canCraft());
        assertEquals(0, leftover.overflowTags());
        assertEquals(5, leftover.leftoverTotal());
        assertEquals(Integer.valueOf(2), leftover.leftoverByAspect().get("aqua"));
        assertEquals(Integer.valueOf(2), leftover.leftoverByAspect().get("ignis"));
        assertEquals(Integer.valueOf(1), leftover.leftoverByAspect().get("lux"));

        // 溢锅检测
        CruciblePlanEstimate overflow = ThaumcraftLogic.estimateCrucibleExcess(
            Map.of("terra", 95),
            Map.of("ignis", 10),
            Map.of("ignis", 3),
            100);
        assertTrue(overflow.canCraft());
        assertEquals(5, overflow.overflowTags());
        assertEquals(105, overflow.afterAddTotal());

        // 源质不足检测
        CruciblePlanEstimate missing = ThaumcraftLogic.estimateCrucibleExcess(
            Map.of(),
            Map.of("ignis", 2),
            Map.of("ignis", 3, "potentia", 2),
            100);
        assertFalse(missing.canCraft());
        assertEquals(Integer.valueOf(1), missing.missingAspects().get("ignis"));
        assertEquals(Integer.valueOf(2), missing.missingAspects().get("potentia"));
    }

    @Test
    public void validatesPhase2Arguments() {
        assertEquals(5, ThaumcraftLogic.normalizeMaxInstability(Optional.empty()));
        assertEquals(0, ThaumcraftLogic.normalizeMaxInstability(Optional.of(0)));
        assertEquals(100, ThaumcraftLogic.normalizeMaxInstability(Optional.of(100)));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizeMaxInstability(Optional.of(-1)));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizeMaxInstability(Optional.of(101)));

        assertEquals(120, ThaumcraftLogic.normalizeTimeoutSeconds(Optional.empty()));
        assertEquals(5, ThaumcraftLogic.normalizeTimeoutSeconds(Optional.of(5)));
        assertEquals(300, ThaumcraftLogic.normalizeTimeoutSeconds(Optional.of(300)));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizeTimeoutSeconds(Optional.of(4)));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizeTimeoutSeconds(Optional.of(301)));

        assertEquals("fill_phial", ThaumcraftLogic.normalizeTransferMode("fill_phial"));
        assertEquals("empty_phial", ThaumcraftLogic.normalizeTransferMode("EMPTY_PHIAL"));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizeTransferMode("teleport"));

        for (String act : List.of(
            "toggle_valve", "open_valve", "close_valve", "set_label", "clear_label", "set_filter", "clear_filter")) {
            assertEquals(act, ThaumcraftLogic.normalizeConfigureAction(act));
        }
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizeConfigureAction("explode"));

        assertEquals("put", ThaumcraftLogic.normalizePedestalAction("put"));
        assertEquals("take", ThaumcraftLogic.normalizePedestalAction("TAKE"));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> ThaumcraftLogic.normalizePedestalAction("eat"));
    }

    @Test
    public void solvesHexGridAndRespectsBudgetAndDiscovery() {
        Map<String, Set<String>> graph = Map.of(
            "ignis", Set.of("lux", "potentia"),
            "aer", Set.of("lux"),
            "ordo", Set.of("potentia"),
            "lux", Set.of("ignis", "aer"),
            "potentia", Set.of("ignis", "ordo"),
            "aqua", Set.of("victus"),
            "victus", Set.of("aqua", "terra"),
            "terra", Set.of("victus"));

        // 1. 2 锚点直连（ignis -- lux -- aer）
        List<Cell> simple = List.of(
            new Cell(0, 0, 1, "ignis"),
            new Cell(1, 0, 0, null),
            new Cell(2, 0, 1, "aer"));
        SolveResult resSimple = ThaumcraftResearchSolver.solve(simple, graph, Map.of("lux", 2, "ignis", 2, "aer", 2));
        assertTrue(resSimple.solved());
        assertEquals(1, resSimple.placements().size());
        assertEquals("lux", resSimple.placements().get(0).aspect());
        assertEquals(Integer.valueOf(1), resSimple.spentAspects().get("lux"));

        // 2. 3 锚点多分量连通 + 绕开不连通障碍（1,0 已被不连通的 terra 占据）
        List<Cell> detourAndMulti = List.of(
            new Cell(0, 0, 1, "ignis"),
            new Cell(1, 0, 2, "terra"),
            new Cell(0, 1, 0, null),
            new Cell(1, 1, 0, null),
            new Cell(2, 0, 1, "aer"),
            new Cell(2, -1, 0, null),
            new Cell(2, -2, 0, null),
            new Cell(1, -1, 0, null),
            new Cell(0, -1, 0, null),
            new Cell(-1, 0, 1, "ordo"));
        SolveResult resMulti = ThaumcraftResearchSolver.solve(
            detourAndMulti,
            graph,
            Map.of("ignis", 5, "aer", 5, "ordo", 5, "lux", 5, "potentia", 5));
        assertTrue("expected 3-anchor detour solve, got: " + resMulti.reason(), resMulti.solved());
        assertTrue(resMulti.placements().size() >= 2);
        assertFalse(resMulti.placements().stream().anyMatch(p -> p.q() == 1 && p.r() == 0));

        // 3. 稀缺预算：路径依赖的 lux 点数为 0 时必须诊断失败
        SolveResult resNoBudget = ThaumcraftResearchSolver.solve(simple, graph, Map.of("ignis", 5, "aer", 5));
        assertFalse(resNoBudget.solved());
        assertTrue(resNoBudget.reason().contains("no valid aspect chain"));

        // 4. 未知锚点要素拒绝求解
        List<Cell> unknownAnchor = List.of(
            new Cell(0, 0, 1, "ignis"),
            new Cell(1, 0, 0, null),
            new Cell(2, 0, 1, "auram"));
        SolveResult resUnknown = ThaumcraftResearchSolver.solve(unknownAnchor, graph, Map.of("ignis", 5, "lux", 5));
        assertFalse(resUnknown.solved());
        assertTrue(resUnknown.reason().contains("not yet discovered"));

        // 5. 已连通锚点返回 0 落子
        List<Cell> already = List.of(
            new Cell(0, 0, 1, "ignis"),
            new Cell(1, 0, 1, "lux"));
        SolveResult resAlready = ThaumcraftResearchSolver.solve(already, graph, Map.of());
        assertTrue(resAlready.solved());
        assertTrue(resAlready.placements().isEmpty());
    }

    @Test
    public void solvesLargeFourAnchorHexGridWithOddCycle() {
        // 模拟 CAP_thaumium 高分支要素图（含奇环，模拟 70 种要素、每系 80 点）
        Map<String, java.util.Set<String>> graph = new java.util.LinkedHashMap<>();
        String[] primals = { "aer", "aqua", "ignis", "ordo", "perditio", "terra" };
        for (String p : primals) {
            graph.put(p, new java.util.LinkedHashSet<>());
        }
        // 构造含奇环骨架：praecantatio - potentia - ignis - lux - aer - motus - ordo - metallum - terra - victus - aqua - praecantatio
        String[][] edges = {
            { "praecantatio", "potentia" }, { "potentia", "ignis" }, { "ignis", "lux" }, { "lux", "aer" },
            { "aer", "motus" }, { "motus", "ordo" }, { "ordo", "metallum" }, { "metallum", "terra" },
            { "terra", "victus" }, { "victus", "aqua" }, { "aqua", "praecantatio" },
            { "praecantatio", "auram" }, { "auram", "aer" }, { "metallum", "vitreus" }, { "vitreus", "ordo" },
            { "ignis", "telum" }, { "telum", "perditio" }, { "perditio", "vacuos" }, { "vacuos", "aer" },
            { "potentia", "ordo" }, { "motus", "terra" } // 奇环捷径
        };
        for (String[] e : edges) {
            graph.computeIfAbsent(e[0], k -> new java.util.LinkedHashSet<>()).add(e[1]);
            graph.computeIfAbsent(e[1], k -> new java.util.LinkedHashSet<>()).add(e[0]);
        }
        // 额外填充干扰复合要素（模拟真实 70 要素高分支因子）
        for (int i = 0; i < 50; i++) {
            String name = "extra_" + i;
            String p1 = primals[i % primals.length];
            String p2 = primals[(i + 1) % primals.length];
            graph.computeIfAbsent(name, k -> new java.util.LinkedHashSet<>()).addAll(List.of(p1, p2));
            graph.get(p1).add(name);
            graph.get(p2).add(name);
        }

        // 构造半径 3 的完整六角棋盘，4 个外圈锚点（间距高达 6 步）
        List<Cell> cells = new java.util.ArrayList<>();
        Map<String, String> anchors = Map.of(
            "-3:0", "auram",
            "3:0", "metallum",
            "0:-3", "praecantatio",
            "0:3", "vitreus");
        for (int q = -3; q <= 3; q++) {
            int r1 = Math.max(-3, -q - 3);
            int r2 = Math.min(3, -q + 3);
            for (int r = r1; r <= r2; r++) {
                String k = q + ":" + r;
                if (anchors.containsKey(k)) {
                    cells.add(new Cell(q, r, 1, anchors.get(k)));
                } else {
                    cells.add(new Cell(q, r, 0, null));
                }
            }
        }
        Map<String, Integer> budget = new java.util.LinkedHashMap<>();
        for (String asp : graph.keySet()) {
            budget.put(asp, 80);
        }

        long t0 = System.nanoTime();
        SolveResult res = ThaumcraftResearchSolver.solve(cells, graph, budget);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        assertTrue("expected 4-anchor solve to succeed, got: " + res.reason(), res.solved());
        assertFalse(res.placements().isEmpty());
        assertTrue("expected solve under 2000ms, took " + ms + "ms", ms < 2000L);
    }

    @Test
    public void evaluatesInfusionStabilityAndAsymmetry() {
        // 完全对称无稳定物
        InfusionStabilityEstimate balanced = ThaumcraftResearchSolver.evaluateInfusionStability(
            0, 4, 0,
            Set.of("2,4,0", "-2,4,0"),
            Set.of("2,4,0", "-2,4,0"),
            Set.of(),
            3);
        assertEquals(0, balanced.symmetry());
        assertEquals(0, balanced.unmatchedPedestals());
        assertEquals(0, balanced.unmatchedPedestalItems());
        assertEquals(3, balanced.effectiveInstability());
        assertTrue(balanced.asymmetricCoords().isEmpty());

        // 单边不对称且含物品基座：+2 (基座) +1 (物品) = +3
        InfusionStabilityEstimate asym = ThaumcraftResearchSolver.evaluateInfusionStability(
            0, 4, 0,
            Set.of("2,4,0"),
            Set.of("2,4,0"),
            Set.of(),
            2);
        assertEquals(3, asym.symmetry());
        assertEquals(1, asym.unmatchedPedestals());
        assertEquals(1, asym.unmatchedPedestalItems());
        assertEquals(5, asym.effectiveInstability());
        assertEquals(List.of("2,4,0"), asym.asymmetricCoords());

        // 12 对对称稳定物（24 个头颅）=> stabilizerDelta = -24 => -24/10 = -2
        Set<String> stabs = new java.util.TreeSet<>();
        for (int i = 1; i <= 12; i++) {
            int dx = 4 + (i % 4);
            int dz = 1 + (i / 4);
            stabs.add(dx + ",4," + dz);
            stabs.add((-dx) + ",4," + (-dz));
        }
        InfusionStabilityEstimate stabilized = ThaumcraftResearchSolver.evaluateInfusionStability(
            0, 4, 0,
            Set.of("2,4,0", "-2,4,0"),
            Set.of("2,4,0", "-2,4,0"),
            stabs,
            3);
        assertEquals(12, stabilized.stabilizerPairs());
        assertEquals(0, stabilized.unmatchedStabilizers());
        assertEquals(-2, stabilized.symmetry());
        assertEquals(1, stabilized.effectiveInstability());
    }

    @Test
    public void registersServerFunctionsAndPassesApiLint() {
        NumenThaumcraft.install();

        List<String> expected = List.of(
            "thaumcraft.knowledge",
            "thaumcraft.aspect_tree",
            "thaumcraft.aspects",
            "thaumcraft.recipes",
            "thaumcraft.scan_nodes",
            "thaumcraft.scan",
            "thaumcraft.charge_wand",
            "thaumcraft.arcane_workbench",
            "thaumcraft.arcane_craft",
            "thaumcraft.crucible",
            "thaumcraft.crucible_fill_water",
            "thaumcraft.crucible_craft",
            "thaumcraft.research_table",
            "thaumcraft.create_research_note",
            "thaumcraft.combine_aspects",
            "thaumcraft.research_solve",
            "thaumcraft.duplicate_research",
            "thaumcraft.essentia_network",
            "thaumcraft.essentia_smelt",
            "thaumcraft.essentia_transfer",
            "thaumcraft.essentia_configure",
            "thaumcraft.infusion_altar",
            "thaumcraft.pedestal",
            "thaumcraft.infusion_start");
        for (String name : expected) {
            ApiFunction fn = ApiRegistry.function(name);
            assertNotNull("missing registered function: " + name, fn);
            assertEquals(name + " should execute on server", ApiFunction.Side.SERVER, fn.side());
        }

        List<ApiTester.Lint> apiLint = ApiTester.lint().stream()
            .filter(l -> l.where().startsWith("thaumcraft."))
            .filter(l -> !l.problem().contains("there is no item "))
            .toList();
        assertTrue("unexpected thaumcraft API lint issues: " + apiLint, apiLint.isEmpty());

        List<ApiTester.Lint> guideLint = ApiTester.lint(List.of(new ApiTester.Text("thaumcraft.guide", ThaumcraftGuide.TEXT)));
        assertTrue("unexpected thaumcraft guide lint issues: " + guideLint, guideLint.isEmpty());
    }

    private static void assertApiError(ErrorKind kind, Runnable action) {
        try {
            action.run();
            fail("expected ApiError(" + kind + ")");
        } catch (ApiError e) {
            assertEquals(kind, e.kind());
        }
    }
}
