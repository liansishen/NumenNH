package com.liansishen.numen.api.entity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.describe.AnswerText;
import com.liansishen.numen.api.describe.Descriptions;

/**
 * 一叠物品给模型看的短话：{@code modid:name[@meta]{...}}。
 */
public final class StackLabel {

    private static final List<String> BEE_KEYS = List.of(
        "forestry_bee_type",
        "forestry_analyzed",
        "forestry_species_id",
        "forestry_pristine",
        "forestry_secondary_species_id",
        "forestry_pure_species",
        "forestry_generation",
        "forestry_health",
        "forestry_mate_species_id");

    private static final List<String> SEED_KEYS = List.of(
        "cropsnh_analyzed",
        "cropsnh_crop_id",
        "cropsnh_growth",
        "cropsnh_gain",
        "cropsnh_resistance");

    private static final List<String> WAND_KEYS = List.of(
        "tc_wand_type",
        "tc_wand_rod",
        "tc_wand_cap",
        "tc_vis_max",
        "tc_vis");

    private StackLabel() {}

    public static Map<String, Object> answers(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return Map.of();
        }
        return Descriptions.of(Questions.ITEM, her, stack);
    }

    public static String of(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return McRegistries.AIR_ID;
        }
        return AnswerText.of(McRegistries.itemKey(stack), answers(her, stack));
    }

    /**
     * 用于 {@code <inventory>} 的紧凑摘要：对蜜蜂、作物种子、神秘法杖等高 NBT 物品仅保留关键识别字段，
     * 普通物品剔除扫描要素细节（完整字段仍可经 {@code minecraft.items()} 读取）。
     */
    public static String compactForInventory(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return McRegistries.AIR_ID;
        }
        Map<String, Object> raw = answers(her, stack);
        if (raw.isEmpty()) {
            return McRegistries.itemKey(stack);
        }
        return AnswerText.of(McRegistries.itemKey(stack), compactAnswers(raw));
    }

    public static Map<String, Object> compactAnswers(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        if (raw.containsKey("forestry_bee_type")) {
            copyKeys(raw, out, BEE_KEYS);
            return out;
        }
        if (raw.containsKey("cropsnh_analyzed")) {
            copyKeys(raw, out, SEED_KEYS);
            return out;
        }
        if (raw.containsKey("tc_wand")) {
            copyKeys(raw, out, WAND_KEYS);
            return out;
        }
        raw.forEach((k, v) -> {
            if (!"tc_scanned".equals(k) && !"tc_aspects".equals(k)) {
                out.put(k, v);
            }
        });
        return out;
    }

    private static void copyKeys(Map<String, Object> src, Map<String, Object> dst, List<String> keys) {
        for (String key : keys) {
            if (src.containsKey(key)) {
                dst.put(key, src.get(key));
            }
        }
    }

    public static String brief(NumenPlayer her, ItemStack stack) {
        return brief(stack, answers(her, stack));
    }

    public static String brief(ItemStack stack, Map<String, Object> answers) {
        if (Stacks.isEmpty(stack)) {
            return "air";
        }
        String key = McRegistries.itemKey(stack);
        int colon = key.indexOf(':');
        return AnswerText.of(colon >= 0 ? key.substring(colon + 1) : key, answers);
    }
}
