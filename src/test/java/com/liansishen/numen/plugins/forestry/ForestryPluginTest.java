package com.liansishen.numen.plugins.forestry;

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
 * Forestry 联动插件纯 JUnit 测试：零客户端 / Forestry 运行时依赖。
 */
public class ForestryPluginTest {

    @Test
    public void validatesFiltersRolesKindsAndNumericArgs() {
        assertEquals("all", ForestryLookups.parseScanFilter(Optional.empty()));
        assertEquals("all", ForestryLookups.parseScanFilter(Optional.of("  ")));
        assertEquals("working", ForestryLookups.parseScanFilter(Optional.of("WORKING")));
        assertEquals("error", ForestryLookups.parseScanFilter(Optional.of("error")));
        assertEquals("needs_bee", ForestryLookups.parseScanFilter(Optional.of("needs_bee")));
        assertEquals("has_products", ForestryLookups.parseScanFilter(Optional.of("has_products")));
        assertEquals("ready_mate", ForestryLookups.parseScanFilter(Optional.of("ready_mate")));
        assertBadArgument(() -> ForestryLookups.parseScanFilter(Optional.of("unknown")));

        assertEquals("auto", ForestryLookups.parsePutRole(Optional.empty()));
        assertEquals("queen", ForestryLookups.parsePutRole(Optional.of("QUEEN")));
        assertEquals("princess", ForestryLookups.parsePutRole(Optional.of("princess")));
        assertEquals("drone", ForestryLookups.parsePutRole(Optional.of("drone")));
        assertBadArgument(() -> ForestryLookups.parsePutRole(Optional.of("larvae")));

        assertEquals("all", ForestryLookups.parseTakeKind(Optional.empty()));
        assertEquals("bees", ForestryLookups.parseTakeKind(Optional.of("BEES")));
        assertEquals("items", ForestryLookups.parseTakeKind(Optional.of("items")));
        assertEquals("princess", ForestryLookups.parseTakeKind(Optional.of("princess")));
        assertEquals("drone", ForestryLookups.parseTakeKind(Optional.of("drone")));
        assertEquals("queen", ForestryLookups.parseTakeKind(Optional.of("queen")));
        assertEquals("drone_slot", ForestryLookups.parseTakeKind(Optional.of("drone_slot")));
        assertEquals("frame", ForestryLookups.parseTakeKind(Optional.of("frame")));
        assertBadArgument(() -> ForestryLookups.parseTakeKind(Optional.of("comb")));

        assertEquals("auto", ForestryLookups.parseAnalyzeFuel(Optional.empty()));
        assertEquals("honey_drop", ForestryLookups.parseAnalyzeFuel(Optional.of("HONEY_DROP")));
        assertEquals("honeydew", ForestryLookups.parseAnalyzeFuel(Optional.of("honeydew")));
        assertBadArgument(() -> ForestryLookups.parseAnalyzeFuel(Optional.of("royal_jelly")));

        assertEquals("all", ForestryLookups.parseBeeTypeFilter(Optional.empty()));
        assertEquals("princess", ForestryLookups.parseBeeTypeFilter(Optional.of("PRINCESS")));
        assertEquals("drone", ForestryLookups.parseBeeTypeFilter(Optional.of("drone")));
        assertEquals("queen", ForestryLookups.parseBeeTypeFilter(Optional.of("queen")));
        assertEquals("larvae", ForestryLookups.parseBeeTypeFilter(Optional.of("larvae")));
        assertBadArgument(() -> ForestryLookups.parseBeeTypeFilter(Optional.of("comb")));

        assertEquals(16, ForestryLookups.normalizeRadius(Optional.empty(), 16, 48));
        assertEquals(48, ForestryLookups.normalizeRadius(Optional.of(48), 16, 48));
        assertBadArgument(() -> ForestryLookups.normalizeRadius(Optional.of(0), 16, 48));
        assertBadArgument(() -> ForestryLookups.normalizeRadius(Optional.of(49), 16, 48));

        assertEquals(20, ForestryLookups.normalizeLimit(Optional.empty(), 20, 40));
        assertBadArgument(() -> ForestryLookups.normalizeLimit(Optional.of(0), 20, 40));
        assertBadArgument(() -> ForestryLookups.normalizeLimit(Optional.of(41), 20, 40));

        assertEquals(1, ForestryLookups.normalizeCount(Optional.empty(), 1, 3));
        assertEquals(3, ForestryLookups.normalizeCount(Optional.of(3), 1, 3));
        assertBadArgument(() -> ForestryLookups.normalizeCount(Optional.of(0), 1, 3));
        assertBadArgument(() -> ForestryLookups.normalizeCount(Optional.of(4), 1, 3));

        assertEquals(0, ForestryLookups.normalizeInventorySlot(0));
        assertEquals(35, ForestryLookups.normalizeInventorySlot(35));
        assertBadArgument(() -> ForestryLookups.normalizeInventorySlot(-1));
        assertBadArgument(() -> ForestryLookups.normalizeInventorySlot(36));
    }

    @Test
    public void stripsFormattingMapsHivesAndRanksSpeciesQueries() {
        assertEquals("Common", ForestryLookups.stripFormatting(" §eCommon §r "));
        assertEquals("", ForestryLookups.stripFormatting(null));

        assertEquals("forest", ForestryLookups.hiveTypeName(1));
        assertEquals("meadows", ForestryLookups.hiveTypeName(2));
        assertEquals("swamp", ForestryLookups.hiveTypeName(7));
        assertEquals("swarm", ForestryLookups.hiveTypeName(8));

        assertEquals(0, ForestryLookups.rankSpeciesQuery("forestry.speciesCommon", "forestry.speciesCommon", "Common", "vulgaris"));
        assertEquals(1, ForestryLookups.rankSpeciesQuery("common", "forestry.speciesCommon", "Common", "vulgaris"));
        assertEquals(1, ForestryLookups.rankSpeciesQuery("vulgaris", "forestry.speciesCommon", "Common", "vulgaris"));
        assertEquals(2, ForestryLookups.rankSpeciesQuery("comm", "forestry.speciesCommon", "Common", "vulgaris"));
        assertEquals(3, ForestryLookups.rankSpeciesQuery("ommo", "forestry.speciesCommon", "Common", "vulgaris"));
        assertEquals(-1, ForestryLookups.rankSpeciesQuery("forest", "forestry.speciesCommon", "Common", "vulgaris"));
        assertEquals(-1, ForestryLookups.rankSpeciesQuery("", "forestry.speciesCommon", "Common", "vulgaris"));
    }

    @Test
    public void registersServerFunctionsAndPassesApiLint() {
        NumenForestry.install();

        List<String> expected = List.of(
            "forestry.inspect_housing",
            "forestry.scan_housings",
            "forestry.species_info",
            "forestry.search_species",
            "forestry.list_bees",
            "forestry.inspect_bee",
            "forestry.analyze_bee",
            "forestry.put_bee",
            "forestry.put_frame",
            "forestry.take_products");
        for (String name : expected) {
            ApiFunction fn = ApiRegistry.function(name);
            assertNotNull("missing registered function: " + name, fn);
            assertEquals(name + " should execute on server", ApiFunction.Side.SERVER, fn.side());
        }

        List<ApiTester.Lint> apiLint = ApiTester.lint().stream()
            .filter(l -> l.where().startsWith("forestry."))
            .toList();
        assertTrue("unexpected forestry API lint issues: " + apiLint, apiLint.isEmpty());

        List<ApiTester.Lint> guideLint = ApiTester.lint(List.of(new ApiTester.Text("forestry.guide", ForestryGuide.TEXT)));
        assertTrue("unexpected forestry guide lint issues: " + guideLint, guideLint.isEmpty());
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
