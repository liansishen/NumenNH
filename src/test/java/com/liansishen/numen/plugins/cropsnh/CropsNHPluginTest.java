package com.liansishen.numen.plugins.cropsnh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;
import java.util.Optional;

import org.junit.Test;

import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.ApiRegistry;
import com.liansishen.numen.api.sdk.ApiSearch;
import com.liansishen.numen.api.sdk.ApiTester;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * CropsNH 联动插件纯 JUnit 测试：零客户端 / CropsNH 运行时依赖。
 */
public class CropsNHPluginTest {

    @Test
    public void validatesFiltersKindsAndNumericArgs() {
        assertEquals("all", CropsNHLookups.parseScanFilter(Optional.empty()));
        assertEquals("all", CropsNHLookups.parseScanFilter(Optional.of("  ")));
        assertEquals("unanalyzed", CropsNHLookups.parseScanFilter(Optional.of("UNANALYZED")));
        assertEquals("weeds", CropsNHLookups.parseScanFilter(Optional.of("weeds")));
        assertEquals("mature", CropsNHLookups.parseScanFilter(Optional.of("mature")));
        assertEquals("sick", CropsNHLookups.parseScanFilter(Optional.of("sick")));
        assertEquals("empty", CropsNHLookups.parseScanFilter(Optional.of("empty")));
        assertEquals("cross", CropsNHLookups.parseScanFilter(Optional.of("cross")));
        assertEquals("crop", CropsNHLookups.parseScanFilter(Optional.of("crop")));
        assertBadArgument(() -> CropsNHLookups.parseScanFilter(Optional.of("unknown")));

        assertEquals("fertilizer", CropsNHLookups.parseApplyKind("Fertilizer"));
        assertEquals("weed_ex", CropsNHLookups.parseApplyKind("weed_ex"));
        assertEquals("weed_ex", CropsNHLookups.parseApplyKind("weedex"));
        assertEquals("cure", CropsNHLookups.parseApplyKind("CURE"));
        assertBadArgument(() -> CropsNHLookups.parseApplyKind(""));
        assertBadArgument(() -> CropsNHLookups.parseApplyKind("water"));

        assertEquals("best", CropsNHLookups.parseSeedPrefer(Optional.empty()));
        assertEquals("worst", CropsNHLookups.parseSeedPrefer(Optional.of("WORST")));
        assertEquals("any", CropsNHLookups.parseSeedPrefer(Optional.of("any")));
        assertBadArgument(() -> CropsNHLookups.parseSeedPrefer(Optional.of("random")));

        assertEquals(12, CropsNHLookups.normalizeRadius(Optional.empty(), 12, 32));
        assertEquals(32, CropsNHLookups.normalizeRadius(Optional.of(32), 12, 32));
        assertBadArgument(() -> CropsNHLookups.normalizeRadius(Optional.of(0), 12, 32));
        assertBadArgument(() -> CropsNHLookups.normalizeRadius(Optional.of(33), 12, 32));

        assertEquals(1, CropsNHLookups.normalizeTimes(Optional.empty(), 10));
        assertEquals(10, CropsNHLookups.normalizeTimes(Optional.of(10), 10));
        assertBadArgument(() -> CropsNHLookups.normalizeTimes(Optional.of(0), 10));
        assertBadArgument(() -> CropsNHLookups.normalizeTimes(Optional.of(11), 10));

        assertEquals(20, CropsNHLookups.normalizeLimit(Optional.empty(), 20, 30));
        assertBadArgument(() -> CropsNHLookups.normalizeLimit(Optional.of(0), 20, 30));
        assertBadArgument(() -> CropsNHLookups.normalizeLimit(Optional.of(31), 20, 30));
    }

    @Test
    public void stripsFormattingAndRanksQueries() {
        assertEquals("Wheat", CropsNHLookups.stripFormatting(" §aWheat §r "));
        assertEquals("", CropsNHLookups.stripFormatting(null));

        assertEquals(0, CropsNHLookups.rankCropQuery("cropsnh:wheat", "cropsnh:wheat", "wheat"));
        assertEquals(0, CropsNHLookups.rankCropQuery("wheat", "cropsnh:wheat", "wheat"));
        assertEquals(1, CropsNHLookups.rankCropQuery("wheat", "cropsnh:wheat", "小麦"));
        assertEquals(2, CropsNHLookups.rankCropQuery("whe", "cropsnh:wheat", "小麦"));
        assertEquals(3, CropsNHLookups.rankCropQuery("heat", "cropsnh:wheat", "小麦"));
        assertEquals(-1, CropsNHLookups.rankCropQuery("carrot", "cropsnh:wheat", "小麦"));
        assertEquals(-1, CropsNHLookups.rankCropQuery("", "cropsnh:wheat", "小麦"));
    }

    @Test
    public void registersServerFunctionsAndPassesApiLint() {
        NumenCropsNH.install();

        List<String> expected = List.of(
            "cropsnh.inspect",
            "cropsnh.scan",
            "cropsnh.crop_info",
            "cropsnh.search_crops",
            "cropsnh.place_sticks",
            "cropsnh.plant",
            "cropsnh.scan_lens",
            "cropsnh.harvest",
            "cropsnh.weed",
            "cropsnh.uproot",
            "cropsnh.apply");
        for (String name : expected) {
            ApiFunction fn = ApiRegistry.function(name);
            assertNotNull("missing registered function: " + name, fn);
            assertEquals(name + " should execute on server", ApiFunction.Side.SERVER, fn.side());
        }

        List<ApiTester.Lint> apiLint = ApiTester.lint().stream()
            .filter(l -> l.where().startsWith("cropsnh."))
            .toList();
        assertTrue("unexpected cropsnh API lint issues: " + apiLint, apiLint.isEmpty());

        List<ApiTester.Lint> guideLint = ApiTester.lint(List.of(new ApiTester.Text("cropsnh.guide", CropsNHGuide.TEXT)));
        assertTrue("unexpected cropsnh guide lint issues: " + guideLint, guideLint.isEmpty());

        String batchDoc = ApiSearch.search(
            "cropsnh.inspect,cropsnh.plant,cropsnh.place_sticks,cropsnh.scan_lens,cropsnh.uproot,cropsnh.weed,cropsnh.harvest,cropsnh.apply",
            10,
            null);
        assertEquals("CropStickStatus should appear once", 1, countOccurrences(batchDoc, "---@class cropsnh.CropStickStatus"));
        assertEquals("ActionResult should appear once", 1, countOccurrences(batchDoc, "---@class cropsnh.ActionResult"));
        assertTrue("deduplicated batch doc should stay compact (< 12000 chars), got " + batchDoc.length(), batchDoc.length() < 12000);
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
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
