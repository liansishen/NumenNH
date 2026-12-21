package com.liansishen.numen.plugins.thaumcraft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 神秘时代（Thaumcraft 4）插件纯 Java 逻辑与参数校验工具。
 *
 * <p>严格不引用任何 Minecraft / Thaumcraft 类，供纯 JUnit 单元测试直接验证。
 */
final class ThaumcraftLogic {

    static final int DEFAULT_SCAN_RADIUS = 16;
    static final int MAX_SCAN_RADIUS = 48;
    static final int DEFAULT_LIMIT = 20;
    static final int MAX_LIMIT = 50;
    static final int DEFAULT_COUNT = 1;
    static final int MAX_COUNT = 64;
    static final int DEFAULT_MIN_KEEP = 1;
    static final int MAX_MIN_KEEP = 1000;
    static final int DEFAULT_MAX_FLUX = 0;
    static final int MAX_MAX_FLUX = 200;
    static final int DEFAULT_MAX_INSTABILITY = 5;
    static final int MAX_MAX_INSTABILITY = 100;
    static final int DEFAULT_TIMEOUT_SECONDS = 120;
    static final int MIN_TIMEOUT_SECONDS = 5;
    static final int MAX_TIMEOUT_SECONDS = 300;
    static final int CRUCIBLE_MAX_TAGS = 100;
    static final int CRUCIBLE_BOIL_HEAT = 151;
    static final int CRUCIBLE_WATER_PER_CRAFT_MB = 50;

    private static final Set<String> RECIPE_TYPES = Set.of("all", "arcane", "crucible", "infusion");
    private static final Set<String> TRANSFER_MODES = Set.of("fill_phial", "empty_phial");
    private static final Set<String> CONFIGURE_ACTIONS = Set.of(
        "toggle_valve", "open_valve", "close_valve",
        "set_label", "clear_label",
        "set_filter", "clear_filter");
    private static final Set<String> PEDESTAL_ACTIONS = Set.of("put", "take");

    private ThaumcraftLogic() {}

    static String stripFormatting(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u00a7' && i + 1 < s.length()) {
                i++;
                continue;
            }
            out.append(c);
        }
        return out.toString().trim();
    }

    static int normalizeRadius(Optional<Integer> raw, int defaultValue, int maxValue) {
        int val = raw.orElse(defaultValue);
        if (val < 1 || val > maxValue) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "radius must be between 1 and " + maxValue + "; got " + val,
                null);
        }
        return val;
    }

    static int normalizeLimit(Optional<Integer> raw, int defaultValue, int maxValue) {
        int val = raw.orElse(defaultValue);
        if (val < 1 || val > maxValue) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "limit must be between 1 and " + maxValue + "; got " + val,
                null);
        }
        return val;
    }

    static int normalizeCount(Optional<Integer> raw, int defaultValue, int maxValue) {
        int val = raw.orElse(defaultValue);
        if (val < 1 || val > maxValue) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "count must be between 1 and " + maxValue + "; got " + val,
                null);
        }
        return val;
    }

    static int normalizeMinKeep(Optional<Integer> raw) {
        int val = raw.orElse(DEFAULT_MIN_KEEP);
        if (val < 0 || val > MAX_MIN_KEEP) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "min_keep must be between 0 and " + MAX_MIN_KEEP + "; got " + val,
                null);
        }
        return val;
    }

    static int normalizeMaxFlux(Optional<Integer> raw) {
        int val = raw.orElse(DEFAULT_MAX_FLUX);
        if (val < 0 || val > MAX_MAX_FLUX) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "max_flux must be between 0 and " + MAX_MAX_FLUX + "; got " + val,
                null);
        }
        return val;
    }

    static int normalizeMaxInstability(Optional<Integer> raw) {
        int val = raw.orElse(DEFAULT_MAX_INSTABILITY);
        if (val < 0 || val > MAX_MAX_INSTABILITY) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "max_instability must be between 0 and " + MAX_MAX_INSTABILITY + "; got " + val,
                null);
        }
        return val;
    }

    static int normalizeTimeoutSeconds(Optional<Integer> raw) {
        int val = raw.orElse(DEFAULT_TIMEOUT_SECONDS);
        if (val < MIN_TIMEOUT_SECONDS || val > MAX_TIMEOUT_SECONDS) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "timeout_seconds must be between " + MIN_TIMEOUT_SECONDS + " and " + MAX_TIMEOUT_SECONDS + "; got " + val,
                null);
        }
        return val;
    }

    static String normalizeTransferMode(String raw) {
        String v = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!TRANSFER_MODES.contains(v)) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid transfer mode \"" + raw + "\": expected fill_phial or empty_phial",
                null);
        }
        return v;
    }

    static String normalizeConfigureAction(String raw) {
        String v = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!CONFIGURE_ACTIONS.contains(v)) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid configure action \"" + raw + "\": expected one of " + CONFIGURE_ACTIONS,
                null);
        }
        return v;
    }

    static String normalizePedestalAction(String raw) {
        String v = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!PEDESTAL_ACTIONS.contains(v)) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid pedestal action \"" + raw + "\": expected put or take",
                null);
        }
        return v;
    }

    static String normalizeRecipeType(Optional<String> raw) {
        String v = raw.orElse("all").trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) {
            return "all";
        }
        if (!RECIPE_TYPES.contains(v)) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "invalid recipe type \"" + v + "\": expected one of all, arcane, crucible, infusion",
                null);
        }
        return v;
    }

    static double centivisToVis(int centivis) {
        return Math.round((centivis / 100.0) * 100.0) / 100.0;
    }

    static int effectiveCostCentivis(int baseVis, double consumptionModifier) {
        if (baseVis <= 0) {
            return 0;
        }
        double mod = Math.max(0.0, consumptionModifier);
        return (int) Math.ceil(baseVis * 100.0 * mod);
    }

    record CruciblePlanEstimate(
        int beforeTotal,
        int afterAddTotal,
        int overflowTags,
        int leftoverTotal,
        Map<String, Integer> leftoverByAspect,
        Map<String, Integer> missingAspects,
        boolean canCraft,
        int excessRisk) {}

    /**
     * 预估在当前坩埚源质上投入若干源质物品并执行目标坩埚配方后的溢出与残留风险。
     */
    static CruciblePlanEstimate estimateCrucibleExcess(
        Map<String, Integer> currentAspects,
        Map<String, Integer> addedAspects,
        Map<String, Integer> recipeAspects,
        int maxTags) {
        Map<String, Integer> pool = new LinkedHashMap<>();
        int beforeTotal = 0;
        if (currentAspects != null) {
            for (Map.Entry<String, Integer> e : currentAspects.entrySet()) {
                int v = e.getValue() == null ? 0 : Math.max(0, e.getValue());
                if (v > 0) {
                    pool.merge(e.getKey(), v, Integer::sum);
                    beforeTotal += v;
                }
            }
        }
        int afterAddTotal = beforeTotal;
        if (addedAspects != null) {
            for (Map.Entry<String, Integer> e : addedAspects.entrySet()) {
                int v = e.getValue() == null ? 0 : Math.max(0, e.getValue());
                if (v > 0) {
                    pool.merge(e.getKey(), v, Integer::sum);
                    afterAddTotal += v;
                }
            }
        }
        int effectiveMax = maxTags > 0 ? maxTags : CRUCIBLE_MAX_TAGS;
        int overflowTags = Math.max(0, afterAddTotal - effectiveMax);

        Map<String, Integer> missing = new LinkedHashMap<>();
        if (recipeAspects != null) {
            for (Map.Entry<String, Integer> e : recipeAspects.entrySet()) {
                int need = e.getValue() == null ? 0 : Math.max(0, e.getValue());
                if (need <= 0) {
                    continue;
                }
                int have = pool.getOrDefault(e.getKey(), 0);
                if (have < need) {
                    missing.put(e.getKey(), need - have);
                } else {
                    int rem = have - need;
                    if (rem == 0) {
                        pool.remove(e.getKey());
                    } else {
                        pool.put(e.getKey(), rem);
                    }
                }
            }
        }

        int leftoverTotal = 0;
        List<String> keys = new ArrayList<>(pool.keySet());
        Map<String, Integer> leftover = new LinkedHashMap<>();
        for (String k : keys) {
            int v = pool.get(k);
            if (v > 0) {
                leftover.put(k, v);
                leftoverTotal += v;
            }
        }
        boolean canCraft = missing.isEmpty();
        return new CruciblePlanEstimate(
            beforeTotal,
            afterAddTotal,
            overflowTags,
            leftoverTotal,
            leftover,
            missing,
            canCraft,
            overflowTags + leftoverTotal);
    }

    static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    static boolean matchesQuery(String query, String... candidates) {
        if (query == null || query.isBlank()) {
            return true;
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (String c : candidates) {
            if (c != null && stripFormatting(c).toLowerCase(Locale.ROOT).contains(q)) {
                return true;
            }
        }
        return false;
    }
}
