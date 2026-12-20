package com.dwinovo.numen.plugins.minecraft.tools;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;

import com.dwinovo.numen.api.compat.McRegistries;
import com.dwinovo.numen.plugins.minecraft.init.InitTag;
import com.dwinovo.numen.plugins.minecraft.task.IdSuggest;
import com.dwinovo.numen.script.ApiError;
import com.dwinovo.numen.script.ErrorKind;

/**
 * 1.7.10 工具参数解析件：将方块 ID 与常见 {@code #tag}（如 {@code #minecraft:beds}、{@code #minecraft:logs} 等）展开为方块集合。
 */
public final class ToolParse {

    private static final int CLOSE_NAMES = 8;

    private static final Map<String, List<Block>> BLOCK_TAGS = buildBlockTags();

    private ToolParse() {}

    private static Map<String, List<Block>> buildBlockTags() {
        Map<String, List<Block>> map = new LinkedHashMap<>();
        map.put("minecraft:beds", List.of(Blocks.bed));
        map.put("minecraft:logs", List.of(Blocks.log, Blocks.log2));
        map.put("minecraft:planks", List.of(Blocks.planks));
        map.put("minecraft:leaves", List.of(Blocks.leaves, Blocks.leaves2));
        map.put("minecraft:ores", List.of(
            Blocks.coal_ore, Blocks.iron_ore, Blocks.gold_ore, Blocks.diamond_ore,
            Blocks.emerald_ore, Blocks.lapis_ore, Blocks.redstone_ore, Blocks.quartz_ore));
        map.put("minecraft:wool", List.of(Blocks.wool));
        map.put("minecraft:stone", List.of(Blocks.stone, Blocks.cobblestone, Blocks.stonebrick));
        map.put("minecraft:sand", List.of(Blocks.sand));
        map.put("minecraft:dirt", List.of(Blocks.dirt, Blocks.grass));
        map.put("minecraft:glass", List.of(Blocks.glass, Blocks.stained_glass));
        map.put("minecraft:wooden_doors", List.of(Blocks.wooden_door));
        map.put("minecraft:doors", List.of(Blocks.wooden_door, Blocks.iron_door));
        map.put("minecraft:fences", List.of(Blocks.fence, Blocks.nether_brick_fence));
        map.put("minecraft:chests", List.of(Blocks.chest, Blocks.trapped_chest));
        map.put("minecraft:crops", List.of(Blocks.wheat, Blocks.carrots, Blocks.potatoes));
        return map;
    }

    public static Set<Block> parseBlocks(List<String> ids) {
        Set<Block> out = new LinkedHashSet<>();
        for (String raw : ids) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            if (raw.startsWith(InitTag.TAG_PREFIX)) {
                String tagKey = raw.substring(InitTag.TAG_PREFIX.length()).toLowerCase(Locale.ROOT);
                if (!tagKey.contains(":")) {
                    tagKey = "minecraft:" + tagKey;
                }
                List<Block> members = BLOCK_TAGS.get(tagKey);
                if (members != null) {
                    for (Block b : members) {
                        if (b != null && b != Blocks.air) {
                            out.add(b);
                        }
                    }
                }
                continue;
            }
            Block b = blockById(raw);
            if (b != null && b != Blocks.air) {
                out.add(b);
            }
        }
        if (out.isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "none of " + ids + " is a block id or a #tag of blocks"
                + closeNames(ids), null);
        }
        return out;
    }

    private static String closeNames(List<String> ids) {
        List<String> tags = new ArrayList<>();
        List<String> blocks = new ArrayList<>();
        List<String> allBlockIds = allBlockIds();
        for (String raw : ids) {
            List<String> tagsHolding = IdSuggest.containing(BLOCK_TAGS.keySet().stream(), raw, CLOSE_NAMES);
            List<String> blocksHolding = IdSuggest.containing(allBlockIds.stream(), raw, CLOSE_NAMES);
            tagsHolding.forEach(tag -> tags.add(InitTag.TAG_PREFIX + tag));
            blocks.addAll(blocksHolding);
            if (tagsHolding.isEmpty() && blocksHolding.isEmpty()) {
                String closest = IdSuggest.closest(allBlockIds.stream(), raw);
                if (closest != null) {
                    blocks.add(closest);
                }
            }
        }
        List<String> shown = Stream.concat(tags.stream(), blocks.stream()).distinct().limit(CLOSE_NAMES).toList();
        return shown.isEmpty() ? "" : "; close names: " + String.join(", ", shown);
    }

    private static Block blockById(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        String key = raw.indexOf(':') >= 0 ? raw : "minecraft:" + raw;
        Object obj = cpw.mods.fml.common.registry.GameData.getBlockRegistry().getObject(key);
        return obj instanceof Block b ? b : null;
    }

    @SuppressWarnings("unchecked")
    private static List<String> allBlockIds() {
        List<String> out = new ArrayList<>();
        for (Object key : cpw.mods.fml.common.registry.GameData.getBlockRegistry().getKeys()) {
            if (key != null) {
                out.add(String.valueOf(key));
            }
        }
        return out;
    }
}
