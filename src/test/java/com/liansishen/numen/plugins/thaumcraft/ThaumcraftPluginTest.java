package com.liansishen.numen.plugins.thaumcraft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.Test;

import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.ApiRegistry;
import com.liansishen.numen.api.sdk.ApiTester;
import com.liansishen.numen.plugins.thaumcraft.ThaumcraftLogic.CruciblePlanEstimate;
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
            "thaumcraft.crucible_craft");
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
