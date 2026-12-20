package com.liansishen.numen.plugins.nei;

import java.util.Optional;

import com.liansishen.numen.NumenMod;
import com.liansishen.numen.api.knowledge.InfoPage;
import com.liansishen.numen.api.knowledge.RecipePage;
import com.liansishen.numen.api.plugin.ClientMods;

/**
 * 客户端自动验证 NEI 联动插件的辅助类，仅在 {@code ClientPocRunner} 的 {@code autocheck} 模式下调用。
 */
public final class NeiSelfCheck {

    private NeiSelfCheck() {}

    public static boolean isReady() {
        return NeiLookups.isReady() && NeiLookups.isItemListReady();
    }

    public static void verify() {
        if (!ClientMods.provided().contains("nei")) {
            throw new AssertionError("ClientMods.provided() missing 'nei': " + ClientMods.provided());
        }

        RecipePage pickaxe = NeiLookups.recipes("minecraft:iron_pickaxe", Optional.empty(), Optional.empty());
        if (pickaxe.recipes().isEmpty()) {
            throw new AssertionError("nei.recipes('minecraft:iron_pickaxe') returned empty");
        }
        boolean hasCatalyst = pickaxe.recipes().stream().anyMatch(r -> !r.catalysts().isEmpty());
        if (!hasCatalyst) {
            throw new AssertionError("nei.recipes('minecraft:iron_pickaxe') had no catalysts: " + pickaxe.recipes());
        }

        RecipePage ironIngotRecipes = NeiLookups.recipes("minecraft:iron_ingot", Optional.empty(), Optional.empty());
        if (ironIngotRecipes.recipes().isEmpty()) {
            throw new AssertionError("nei.recipes('minecraft:iron_ingot') returned empty");
        }

        RecipePage ironIngotUses = NeiLookups.uses("minecraft:iron_ingot", Optional.empty(), Optional.empty());
        if (ironIngotUses.recipes().isEmpty()) {
            throw new AssertionError("nei.uses('minecraft:iron_ingot') returned empty");
        }
        boolean hasGtOrMeta = ironIngotUses.recipes().stream().anyMatch(r ->
            r.item().indexOf(':', r.item().indexOf(':') + 1) > 0
                || !r.category().startsWith("crafting") && !r.category().startsWith("smelting"));
        if (!hasGtOrMeta) {
            throw new AssertionError(
                "nei.uses('minecraft:iron_ingot') did not contain any meta item or non-vanilla category: "
                    + ironIngotUses.recipes());
        }

        RecipePage waterUses = NeiLookups.uses("fluid:water", Optional.empty(), Optional.empty());
        RecipePage waterRecipes = NeiLookups.recipes("fluid:water", Optional.empty(), Optional.empty());
        if (waterUses.recipes().isEmpty() && waterRecipes.recipes().isEmpty()) {
            throw new AssertionError("both nei.uses('fluid:water') and nei.recipes('fluid:water') returned empty");
        }

        NeiSearchResult gtMeta = NeiLookups.search("gt.metaitem.01", Optional.of(10), Optional.of("gregtech"));
        if (gtMeta.items().isEmpty()) {
            throw new AssertionError("nei.search('gt.metaitem.01', mod='gregtech') returned empty");
        }
        NeiSearchResult.Entry firstMeta = gtMeta.items().stream().filter(e -> e.meta() > 0).findFirst().orElse(null);
        if (firstMeta == null || firstMeta.item().indexOf(':', firstMeta.item().indexOf(':') + 1) <= 0) {
            throw new AssertionError("nei.search('gt.metaitem.01') missing meta entry: " + gtMeta.items());
        }

        InfoPage info = NeiLookups.info("minecraft:iron_ingot", Optional.empty());
        if (info == null || info.notes() == null) {
            throw new AssertionError("nei.info('minecraft:iron_ingot') returned null");
        }

        NumenMod.LOG.info(
            "[NUMEN-CLIENT-POC] NEI plugin verified (pickaxeRecipes={}, ironRecipes={}, ironUses={}, waterUses={}, waterRecipes={}, gtMetaSample={}, infoNotes={})",
            pickaxe.recipes().size(),
            ironIngotRecipes.recipes().size(),
            ironIngotUses.recipes().size(),
            waterUses.recipes().size(),
            waterRecipes.recipes().size(),
            firstMeta.item() + " [" + firstMeta.name() + "]",
            info.notes().size());
    }
}
