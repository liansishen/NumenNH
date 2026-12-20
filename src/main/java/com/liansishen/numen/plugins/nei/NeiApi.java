package com.liansishen.numen.plugins.nei;

import com.liansishen.numen.api.knowledge.InfoPage;
import com.liansishen.numen.api.knowledge.RecipePage;
import com.liansishen.numen.api.sdk.ClientCall;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Note;
import com.liansishen.numen.api.sdk.SeeAlso;

/** {@code nei.recipes}、{@code nei.uses}、{@code nei.info}、{@code nei.search}：均在主人客户端主线程执行。 */
public final class NeiApi {

    private NeiApi() {}

    @Fn("Recipes that make an item or fluid, from your owner's NEI (including modded machines and fluids).")
    @Example("for _, r in ipairs(nei.recipes(\"minecraft:iron_pickaxe\").recipes) do print(r.category, r.item) end")
    @Example("nei.recipes(\"gregtech:gt.metaitem.01:17032\", {category = \"bending\"})")
    @Note("Accepts \"mod:item\", \"mod:item:meta\" (or separate meta option) and \"fluid:<name>\". "
        + "Returns machine catalysts, category name in your owner's language, fluid amounts and output chances when NEI exposes them. "
        + "EU/t, voltage tier, heat and processing duration are not read from NEI.")
    @Note("At most 40 recipes are returned; omitted says how many more matched.")
    @SeeAlso({"nei.uses", "nei.search", "nei.info"})
    public static RecipePage recipes(ClientCall call, NeiQuery args) {
        return NeiLookups.recipes(args.item(), args.meta(), args.category());
    }

    @Fn("Recipes that use an item or fluid as an input, from your owner's NEI.")
    @Example("for _, r in ipairs(nei.uses(\"minecraft:iron_ingot\").recipes) do print(r.category, r.item) end")
    @Note("Same input format (item, mod:item:meta, fluid:<name>), category filter and 40-recipe cap as nei.recipes.")
    @SeeAlso({"nei.recipes", "nei.search", "nei.info"})
    public static RecipePage uses(ClientCall call, NeiQuery args) {
        return NeiLookups.uses(args.item(), args.meta(), args.category());
    }

    @Fn("Description pages written for an item or fluid in your owner's NEI Information tab.")
    @Example("for _, n in ipairs(nei.info(\"minecraft:iron_ingot\").notes) do print(n) end")
    @Note("Only returns NEI Information notes (stripped of formatting codes); vanilla stats are in minecraft.item_info.")
    @SeeAlso({"nei.recipes", "nei.uses", "nei.search"})
    public static InfoPage info(ClientCall call, NeiInfoQuery args) {
        return NeiLookups.info(args.item(), args.meta());
    }

    @Fn("Search items and fluids in your owner's NEI ItemList by display name or id, including metadata variants.")
    @Example("for _, e in ipairs(nei.search(\"iron\", {mod = \"gregtech\", limit = 10}).items) do print(e.item, e.name) end")
    @Note("Returns identifiers like \"gregtech:gt.metaitem.01:17032\" or \"fluid:water\" that can be passed straight into "
        + "nei.recipes, nei.uses and nei.info. Use mod to narrow results (e.g. \"gregtech\", \"IC2\", \"appliedenergistics2\").")
    @SeeAlso({"nei.recipes", "nei.uses", "nei.info"})
    public static NeiSearchResult search(ClientCall call, NeiSearchQuery args) {
        return NeiLookups.search(args.query(), args.limit(), args.mod());
    }
}
