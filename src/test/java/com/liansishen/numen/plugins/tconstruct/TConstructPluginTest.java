package com.liansishen.numen.plugins.tconstruct;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;
import java.util.Optional;

import org.junit.Test;

import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.ApiRegistry;
import com.liansishen.numen.api.sdk.ApiTester;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * TConstruct 联动插件纯 JUnit 测试：零客户端 / TConstruct 运行时依赖。
 */
public class TConstructPluginTest {

    @Test
    public void validatesKindsAndNumericArgs() {
        assertEquals("output", TConstructLookups.parseTakeCastingKind(Optional.empty()));
        assertEquals("output", TConstructLookups.parseTakeCastingKind(Optional.of("  ")));
        assertEquals("output", TConstructLookups.parseTakeCastingKind(Optional.of("OUTPUT")));
        assertEquals("cast", TConstructLookups.parseTakeCastingKind(Optional.of("cast")));
        assertEquals("all", TConstructLookups.parseTakeCastingKind(Optional.of("ALL")));
        assertBadArgument(() -> TConstructLookups.parseTakeCastingKind(Optional.of("fluid")));

        assertEquals("all", TConstructLookups.parseRecipeKind(Optional.empty()));
        assertEquals("table", TConstructLookups.parseRecipeKind(Optional.of("TABLE")));
        assertEquals("basin", TConstructLookups.parseRecipeKind(Optional.of("basin")));
        assertBadArgument(() -> TConstructLookups.parseRecipeKind(Optional.of("faucet")));

        assertEquals(16, TConstructLookups.normalizeRadius(Optional.empty(), 16, 48));
        assertEquals(48, TConstructLookups.normalizeRadius(Optional.of(48), 16, 48));
        assertBadArgument(() -> TConstructLookups.normalizeRadius(Optional.of(0), 16, 48));
        assertBadArgument(() -> TConstructLookups.normalizeRadius(Optional.of(49), 16, 48));

        assertEquals(20, TConstructLookups.normalizeLimit(Optional.empty(), 20, 50));
        assertBadArgument(() -> TConstructLookups.normalizeLimit(Optional.of(0), 20, 50));
        assertBadArgument(() -> TConstructLookups.normalizeLimit(Optional.of(51), 20, 50));

        assertEquals(1, TConstructLookups.normalizeCount(Optional.empty(), 1, 64));
        assertEquals(64, TConstructLookups.normalizeCount(Optional.of(64), 1, 64));
        assertBadArgument(() -> TConstructLookups.normalizeCount(Optional.of(0), 1, 64));
        assertBadArgument(() -> TConstructLookups.normalizeCount(Optional.of(65), 1, 64));
    }

    @Test
    public void stripsFormattingAndRanksFluidQueries() {
        assertEquals("Molten Iron", TConstructLookups.stripFormatting(" §fMolten Iron §r "));
        assertEquals("", TConstructLookups.stripFormatting(null));

        assertEquals("iron", TConstructLookups.coreFluidName("iron.molten"));
        assertEquals("gold", TConstructLookups.coreFluidName("molten.gold"));
        assertEquals("copper", TConstructLookups.coreFluidName("molten_copper"));

        assertEquals(0, TConstructLookups.rankFluidQuery("iron.molten", "iron.molten", "Molten Iron"));
        assertEquals(0, TConstructLookups.rankFluidQuery("iron", "iron.molten", "Molten Iron"));
        assertEquals(0, TConstructLookups.rankFluidQuery("GOLD", "gold.molten", "熔融金"));
        assertEquals(1, TConstructLookups.rankFluidQuery("熔融金", "gold.molten", "熔融金"));
        assertEquals(2, TConstructLookups.rankFluidQuery("gol", "gold.molten", "熔融金"));
        assertEquals(3, TConstructLookups.rankFluidQuery("olte", "gold.molten", "Molten Gold"));
        assertEquals(-1, TConstructLookups.rankFluidQuery("copper", "iron.molten", "Molten Iron"));
        assertEquals(-1, TConstructLookups.rankFluidQuery("   ", "iron.molten", "Molten Iron"));
    }

    @Test
    public void registersServerFunctionsAndPassesApiLint() {
        NumenTConstruct.install();

        List<String> expected = List.of(
            "tconstruct.inspect_tool",
            "tconstruct.scan_smelteries",
            "tconstruct.inspect_smeltery",
            "tconstruct.inspect_casting",
            "tconstruct.casting_recipes",
            "tconstruct.melting_info",
            "tconstruct.alloys",
            "tconstruct.select_fluid",
            "tconstruct.smelt",
            "tconstruct.take_smeltery_items",
            "tconstruct.put_cast",
            "tconstruct.pour",
            "tconstruct.take_casting",
            "tconstruct.fill_fuel");
        for (String name : expected) {
            ApiFunction fn = ApiRegistry.function(name);
            assertNotNull("missing registered function: " + name, fn);
            assertEquals(name + " should execute on server", ApiFunction.Side.SERVER, fn.side());
        }

        // 纯 JUnit 未引导 MC 物品注册表，仅放行 StackRef 示例的注册表查找提示，其余签名/参数/文档错误全部拦截
        List<ApiTester.Lint> apiLint = ApiTester.lint().stream()
            .filter(l -> l.where().startsWith("tconstruct."))
            .filter(l -> !l.problem().contains("there is no item "))
            .toList();
        assertTrue("unexpected tconstruct API lint issues: " + apiLint, apiLint.isEmpty());

        List<ApiTester.Lint> guideLint = ApiTester.lint(List.of(new ApiTester.Text("tconstruct.guide", TConstructGuide.TEXT)));
        assertTrue("unexpected tconstruct guide lint issues: " + guideLint, guideLint.isEmpty());
    }

    private static void assertBadArgument(Runnable action) {
        try {
            action.run();
            fail("expected ApiError(BAD_ARGUMENT)");
        } catch (ApiError e) {
            assertEquals(ErrorKind.BAD_ARGUMENT, e.kind());
        }
    }
}
