package com.liansishen.numen.plugins.nei;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * NEI 插件的纯 Java 参数解析、格式化与排序工具；零 NEI / 客户端类引用，便于单测直接覆盖。
 */
public final class NeiSpec {

    public static final int WILDCARD_META = 32767;
    public static final int MAX_META = 32767;

    private static final Pattern FORMATTING = Pattern.compile("§.");
    private static final Pattern ID_PART = Pattern.compile("[A-Za-z0-9_./-]+");
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");

    public record ParsedSpec(boolean fluid, String registryId, int meta, String fluidName, boolean explicitMeta) {

        public ParsedSpec(boolean fluid, String registryId, int meta, String fluidName) {
            this(fluid, registryId, meta, fluidName, false);
        }
    }

    private NeiSpec() {}

    /**
     * 解析物品标识（如 {@code iron_pickaxe}、{@code minecraft:planks:1}、{@code gregtech:gt.metaitem.01:17032}、
     * {@code IC2:itemPlates:1}）或流体标识（{@code fluid:water}）。
     */
    public static ParsedSpec parse(String raw, Optional<Integer> explicitMeta) {
        if (raw == null) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "item must not be blank", null);
        }
        String trimmed = raw.strip();
        if (trimmed.isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "item must not be blank", null);
        }
        if (trimmed.regionMatches(true, 0, "fluid:", 0, 6)) {
            String fluidName = trimmed.substring(6).strip();
            if (fluidName.isEmpty()) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "fluid name must not be empty in \"" + raw + "\"",
                    "write a fluid name like \"fluid:water\"");
            }
            if (explicitMeta != null && explicitMeta.isPresent() && explicitMeta.get() != 0) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "fluids do not have metadata: " + raw,
                    "omit meta when querying a fluid");
            }
            return new ParsedSpec(true, "", 0, fluidName);
        }

        String work = trimmed;
        Integer atMeta = null;
        int at = trimmed.lastIndexOf('@');
        if (at >= 0) {
            String metaPart = trimmed.substring(at + 1).strip();
            if (!DIGITS.matcher(metaPart).matches()) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT,
                    "invalid metadata in \"" + raw + "\"",
                    "write \"mod:item@meta\" or \"mod:item:meta\" with a non-negative integer meta (0-" + MAX_META + ")");
            }
            atMeta = parseMeta(metaPart, raw);
            work = trimmed.substring(0, at).strip();
        }

        String[] parts = work.split(":", -1);
        String namespace;
        String path;
        Integer parsedMeta = null;

        if (parts.length == 1) {
            namespace = "minecraft";
            path = parts[0];
        } else if (parts.length == 2) {
            if (atMeta == null && DIGITS.matcher(parts[1]).matches()) {
                namespace = "minecraft";
                path = parts[0];
                parsedMeta = parseMeta(parts[1], raw);
            } else {
                namespace = parts[0];
                path = parts[1];
            }
        } else if (parts.length == 3 && atMeta == null) {
            if (!DIGITS.matcher(parts[2]).matches()) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT,
                    "invalid metadata in \"" + raw + "\"",
                    "write \"mod:item:meta\" with a non-negative integer meta (0-" + MAX_META + ")");
            }
            namespace = parts[0];
            path = parts[1];
            parsedMeta = parseMeta(parts[2], raw);
        } else {
            throw new ApiError(ErrorKind.BAD_ARGUMENT,
                "invalid item spec \"" + raw + "\"",
                "use \"item\", \"mod:item\", \"mod:item@meta\", \"mod:item:meta\" or \"fluid:<name>\"");
        }

        if (namespace.isEmpty() || path.isEmpty()
            || !ID_PART.matcher(namespace).matches()
            || !ID_PART.matcher(path).matches()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT,
                "invalid item id \"" + raw + "\"",
                "use \"mod:item\", \"mod:item@meta\" or \"mod:item:meta\" with letters, digits, _ - . /");
        }

        if (atMeta != null) {
            parsedMeta = atMeta;
        }

        boolean hasExplicitMeta = (explicitMeta != null && explicitMeta.isPresent()) || parsedMeta != null;
        int finalMeta = 0;
        if (explicitMeta != null && explicitMeta.isPresent()) {
            int ext = explicitMeta.get();
            if (ext < 0 || ext > MAX_META) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT,
                    "meta out of range (0-" + MAX_META + "): " + ext, null);
            }
            if (parsedMeta != null && parsedMeta != ext) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT,
                    "conflicting metadata for \"" + raw + "\": meta=" + ext + " vs " + parsedMeta,
                    "pass meta in only one place");
            }
            finalMeta = ext;
        } else if (parsedMeta != null) {
            finalMeta = parsedMeta;
        }

        return new ParsedSpec(false, namespace + ":" + path, finalMeta, "", hasExplicitMeta);
    }

    private static int parseMeta(String text, String raw) {
        try {
            int value = Integer.parseInt(text);
            if (value < 0 || value > MAX_META) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT,
                    "meta out of range (0-" + MAX_META + ") in \"" + raw + "\"", null);
            }
            return value;
        } catch (NumberFormatException e) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT,
                "invalid metadata in \"" + raw + "\"", null);
        }
    }

    public static String stripFormatting(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        return FORMATTING.matcher(s).replaceAll("").strip();
    }

    public static String formatItemId(String registryId, int meta) {
        return meta > 0 && meta != WILDCARD_META ? registryId + ":" + meta : registryId;
    }

    public static String formatFluid(String fluidName, long amountMb) {
        return amountMb > 0 ? amountMb + "mB " + fluidName : fluidName;
    }

    public static String formatChance(int chance, int fullChance) {
        if (fullChance <= 0 || chance <= 0 || chance >= fullChance) {
            return "";
        }
        BigDecimal pct = BigDecimal.valueOf(chance)
            .multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(fullChance))
            .stripTrailingZeros();
        return " (" + pct.toPlainString() + "%)";
    }

    public static String formatItemText(String registryId, int meta, int count, String displayName,
        boolean includeNameForMeta, int chance, int fullChance) {
        String base = meta == WILDCARD_META ? registryId + "(any)" : formatItemId(registryId, meta);
        StringBuilder sb = new StringBuilder();
        if (count > 1) {
            sb.append(count).append("x ");
        }
        sb.append(base);
        if (includeNameForMeta && meta > 0 && meta != WILDCARD_META
            && displayName != null && !displayName.isBlank()) {
            sb.append(" (").append(displayName).append(')');
        }
        sb.append(formatChance(chance, fullChance));
        return sb.toString();
    }

    public static List<String> listed(List<String> all, int max) {
        if (all.size() <= max) {
            return all;
        }
        List<String> out = new ArrayList<>(all.subList(0, max));
        out.add("+" + (all.size() - max) + " more");
        return out;
    }

    public static int rankSearch(String wantedLower, String nameLower, String itemLower) {
        if (wantedLower == null || wantedLower.isEmpty()) {
            return -1;
        }
        if (nameLower.equals(wantedLower)) {
            return 0;
        }
        if (nameLower.startsWith(wantedLower)) {
            return 1;
        }
        if (nameLower.contains(wantedLower)) {
            return 2;
        }
        return itemLower.contains(wantedLower) ? 3 : -1;
    }

    public static String modOf(String registryId) {
        if (registryId == null || registryId.isEmpty()) {
            return "minecraft";
        }
        int colon = registryId.indexOf(':');
        return colon > 0 ? registryId.substring(0, colon) : "minecraft";
    }
}
