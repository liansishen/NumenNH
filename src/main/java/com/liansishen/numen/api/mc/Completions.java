package com.liansishen.numen.api.mc;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;

/**
 * 1.7.10 基于 {@code ICommandManager.getPossibleCommands} 的补全候选与拼写建议。
 */
public final class Completions {

    static final int NEAREST = 3;
    static final String DID_YOU_MEAN = "Did you mean: ";
    private static final String VANILLA = "minecraft:";

    private Completions() {}

    public static List<String> texts(MinecraftServer server, ICommandSender sender, String input) {
        if (server == null || sender == null) {
            return List.of();
        }
        String typed = input == null ? "" : input;
        if (typed.startsWith("/")) {
            typed = typed.substring(1);
        }
        List<String> found = server.getCommandManager().getPossibleCommands(sender, typed);
        return found == null ? List.of() : List.copyOf(found);
    }

    public static String didYouMean(String written, Collection<String> candidates) {
        List<String> near = nearest(written, candidates);
        return near.isEmpty() ? "" : DID_YOU_MEAN + String.join(", ", near) + "?";
    }

    static List<String> nearest(String written, Collection<String> candidates) {
        if (written == null || written.isEmpty()) {
            return List.of();
        }
        int best = written.length() <= 5 ? 1 : 2;
        List<String> out = new ArrayList<>();
        for (String candidate : candidates) {
            int d = distance(written, candidate);
            if (!written.contains(":") && candidate.startsWith(VANILLA)) {
                d = Math.min(d, distance(written, candidate.substring(VANILLA.length())));
            }
            if (d == 0 || d > best) {
                continue;
            }
            if (d < best) {
                best = d;
                out.clear();
            }
            if (out.size() < NEAREST) {
                out.add(candidate);
            }
        }
        return out;
    }

    static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            d[i][0] = i;
        }
        for (int j = 0; j <= b.length(); j++) {
            d[0][j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
                }
            }
        }
        return d[a.length()][b.length()];
    }
}
