package com.liansishen.numen.plugins.nei;

/**
 * {@code nei} 命名空间说明文档（Markdown）：由 {@code ApiSearch} 提供给模型。
 */
final class NeiGuide {

    private NeiGuide() {}

    static final String TEXT = """
            # nei

            NotEnoughItems (NEI) on GTNH 1.7.10 knows recipes, machine catalysts, metadata sub-items, fluids, and Information pages from installed mods (including GregTech 5 Unofficial). NEI lives on your owner's client, so every `nei.*` function runs there; if your owner is offline, NEI is not loaded, or the call times out, the call fails and says why.

            ## Recommended Workflow
            1. Call `nei.search` with a name or id fragment (and optional `mod` / `limit`) when you do not know the exact 1.7.10 `mod:item:meta` id or `fluid:<name>`.
            2. Pass the returned `item` directly into `nei.recipes`, `nei.uses`, or `nei.info`.
            3. Use the `category` option (substring match on category id or display name) to narrow down busy items such as iron ingots.

            ## Functions
            - `nei.search` searches your owner's NEI ItemList (including metadata variants and fluid display entries).
            - `nei.recipes` lists recipes that produce an item or fluid, with machine catalysts, fluid amounts, and output chances when exposed.
            - `nei.uses` lists recipes that consume an item or fluid.
            - `nei.info` returns notes from NEI's Information tab.
            - EU/t, voltage tier, coil heat, and recipe duration are not read from NEI; never guess them.

            ## Example
            ```lua
            local hits = nei.search("iron plate", {mod = "gregtech", limit = 10})
            if #hits.items > 0 then
              local made = nei.recipes(hits.items[1].item, {category = "bending"})
              print(#made.recipes)
            end
            ```
            """;
}
