package com.liansishen.numen.plugins.minecraft.task;

import net.minecraft.util.ResourceLocation;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * "Did you mean…" for registry ids — the reactive half of the world-atlas
 * skill. The classic traps (woodland_mansion → mansion, ocean_monument →
 * monument, jungle_temple → jungle_pyramid) are one edit-distance lookup away
 * from self-healing instead of a dead "unknown structure".
 */
public final class IdSuggest {

    private IdSuggest() {}

    /**
     * The candidate whose PATH is closest to the input's path, or null when
     * nothing is plausibly close (threshold scales with input length, plus a
     * containment shortcut so {@code ocean_monument} finds {@code monument}).
     */
    public static String closest(Stream<String> candidates, String input) {
        String want = pathOf(input);
        String best = null;
        int bestDist = Integer.MAX_VALUE;
        for (String id : (Iterable<String>) candidates::iterator) {
            String path = pathOf(id);
            int dist;
            if (want.contains(path) || path.contains(want)) {
                dist = 1;
            } else if (sharesMeaningfulToken(want, path)) {
                dist = 2;
            } else {
                dist = levenshtein(want, path);
            }
            if (dist < bestDist) {
                bestDist = dist;
                best = id;
            }
        }
        int threshold = Math.max(2, want.length() / 3);
        return (best != null && bestDist <= threshold) ? best : null;
    }

    public static List<String> containing(Stream<String> candidates, String input, int limit) {
        String want = pathOf(input);
        if (want.isEmpty()) {
            return List.of();
        }
        return candidates.filter(id -> pathOf(id).contains(want))
                .sorted(Comparator.comparingInt((String id) -> pathOf(id).length())
                        .thenComparing(String::compareTo))
                .limit(limit).toList();
    }

    /** Do the two paths share an underscore-token of 5+ chars ("jungle", "village")? */
    private static boolean sharesMeaningfulToken(String a, String b) {
        for (String ta : a.split("_")) {
            if (ta.length() < 5) continue;
            for (String tb : b.split("_")) {
                if (ta.equals(tb)) return true;
            }
        }
        return false;
    }

    private static String pathOf(String input) {
        int colon = input.indexOf(':');
        return (colon >= 0 ? input.substring(colon + 1) : input.startsWith("#") ? input.substring(1) : input)
                .toLowerCase();
    }

    static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int sub = prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                cur[j] = Math.min(sub, Math.min(prev[j] + 1, cur[j - 1] + 1));
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }
}
