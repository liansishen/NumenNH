package com.liansishen.numen.plugins.minecraft.tools.shape;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;

import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.plugins.minecraft.build.BuildStates;

/**
 * 1.7.10 图案文字解析：支持权重逗号分隔({@code 50%stone,50%cobblestone})、
 * 常见方块族标签({@code ##logs}、{@code ##planks}、{@code ##stone}、{@code ##leaves}、{@code ##ores}、{@code ##wool} 等)，
 * 以及 {@link BuildStates#parse} 支持的方块名与可选 metadata。
 */
final class BlockPatterns {

    private static final Pattern WEIGHTED = Pattern.compile("([0-9]+(?:\\.[0-9]*)?)%(.*)", Pattern.DOTALL);

    private static volatile Map<String, List<Block>> familiesCache;

    private BlockPatterns() {}

    private static Map<String, List<Block>> families() {
        Map<String, List<Block>> cached = familiesCache;
        if (cached != null) {
            return cached;
        }
        synchronized (BlockPatterns.class) {
            if (familiesCache == null) {
                Map<String, List<Block>> map = new LinkedHashMap<>();
                map.put("logs", List.of(Blocks.log, Blocks.log2));
                map.put("planks", List.of(Blocks.planks));
                map.put("stone", List.of(Blocks.stone, Blocks.cobblestone, Blocks.stonebrick));
                map.put("leaves", List.of(Blocks.leaves, Blocks.leaves2));
                map.put("ores", List.of(
                    Blocks.coal_ore, Blocks.iron_ore, Blocks.gold_ore, Blocks.diamond_ore,
                    Blocks.emerald_ore, Blocks.lapis_ore, Blocks.redstone_ore, Blocks.quartz_ore));
                map.put("wool", List.of(Blocks.wool));
                map.put("sand", List.of(Blocks.sand));
                map.put("dirt", List.of(Blocks.dirt, Blocks.grass));
                map.put("beds", List.of(Blocks.bed));
                map.put("glass", List.of(Blocks.glass, Blocks.stained_glass));
                familiesCache = map;
            }
            return familiesCache;
        }
    }

    /** @throws IllegalArgumentException 读不通 */
    static List<ShapeApi.PatternChoice> parse(String text) {
        List<String> parts = split(text);
        if (parts.size() == 1) {
            return List.of(new ShapeApi.PatternChoice(1, blocks(parts.get(0))));
        }
        List<ShapeApi.PatternChoice> out = new ArrayList<>();
        for (String part : parts) {
            Matcher weighted = WEIGHTED.matcher(part);
            if (weighted.matches()) {
                String body = weighted.group(2).trim();
                if (body.isEmpty()) {
                    throw new IllegalArgumentException("'" + part + "' has a weight but no block after the %");
                }
                out.add(new ShapeApi.PatternChoice(Double.parseDouble(weighted.group(1)), blocks(body)));
            } else {
                out.add(new ShapeApi.PatternChoice(1, blocks(part)));
            }
        }
        return out;
    }

    /** 按逗号切开,方括号与花括号里的逗号不切。 */
    static List<String> split(String text) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int from = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '[' || c == '{') {
                depth++;
            } else if (c == ']' || c == '}') {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(text.substring(from, i).trim());
                from = i + 1;
            }
        }
        parts.add(text.substring(from).trim());
        return parts;
    }

    private static List<String> blocks(String body) {
        if (body.startsWith("##")) {
            return tagged(body.substring(2));
        }
        if (body.startsWith("*")) {
            String rest = body.substring(1);
            BlockState17 parsed = BuildStates.parse(rest, true).blockState();
            return List.of(BuildStates.written(parsed));
        }
        BuildStates.parse(body, true);
        return List.of(body);
    }

    private static List<String> tagged(String written) {
        String key = written.startsWith("*") ? written.substring(1) : written;
        List<Block> list = tag(key);
        List<String> out = new ArrayList<>();
        for (Block b : list) {
            out.add(BuildStates.written(BlockState17.of(b, 0)));
        }
        return out;
    }

    /** 1.7.10 常见方块族查找（支持带或不带 {@code minecraft:} 前缀）。 */
    static List<Block> tag(String written) {
        String id = written.toLowerCase(Locale.ROOT);
        if (id.startsWith("minecraft:")) {
            id = id.substring("minecraft:".length());
        }
        Map<String, List<Block>> families = families();
        List<Block> found = families.get(id);
        if (found == null || found.isEmpty()) {
            throw new IllegalArgumentException("'" + written + "' is not a supported 1.7.10 block family; known: "
                + String.join(", ", families.keySet()));
        }
        return found;
    }
}
