package com.liansishen.numen.plugins.cropsnh;

/**
 * {@code cropsnh} 命名空间说明文档（Markdown）：由 {@code ApiSearch} 提供给模型。
 */
final class CropsNHGuide {

    private CropsNHGuide() {}

    static final String TEXT = """
            # cropsnh

            CropsNH 2.1.x integration for GTNH 1.7.10.

            ## Strict Unanalyzed Protection
            - **Never peeks hidden genetics**: Both `minecraft.items` and `cropsnh.inspect`, `cropsnh.scan`, and `minecraft.block` redact species id/name, tier, Growth/Gain/Resistance stats, exact growth progress, and failed growth requirements whenever a seed or planted crop has `analyzed == false`.
            - **Plant Lens required**: Use `cropsnh.scan_lens` while carrying `cropsnh:plantLens` to legally analyze a planted crop on sticks.
            - **Inventory seed bags**: `cropsnh.plant` with `crop` skips unanalyzed `cropsnh:genericSeed` bags to avoid side-channel peeking. To plant an unanalyzed bag so you can scan it on sticks, pass `unanalyzed = true` or an explicit `slot`.
            - **Real tools & consumables**: `cropsnh.weed` requires `cropsnh:reinforcedSpade` or `cropsnh:spade`; `cropsnh.apply` consumes real fertilizer items or `cropsnh:weedEX` / `cropsnh:plantCure` durability.
            - **No breeding tree solver**: `cropsnh.crop_info` exposes only single-step NEI-equivalent direct mutations and pools.

            ## Automatically Exposed Fields
            - **Items (`minecraft.items` / `<inventory>`)**: `cropsnh_analyzed`, `cropsnh_tool_role`, and (when analyzed) `cropsnh_crop_id`, `cropsnh_crop_name`, `cropsnh_tier`, `cropsnh_growth`, `cropsnh_gain`, `cropsnh_resistance`, `cropsnh_can_breed_on_sticks`, `cropsnh_can_cross`.
            - **Blocks (`minecraft.block`)**: `cropsnh_cross_crop`, `cropsnh_has_crop`, `cropsnh_weed`, `cropsnh_sick`, `cropsnh_mature`, `cropsnh_fertilizer`, `cropsnh_water`, `cropsnh_weed_ex`, `cropsnh_analyzed`, and (when analyzed) crop id/name/tier/stats, `cropsnh_growth_percent`, `cropsnh_can_harvest`, `cropsnh_can_breed`, `cropsnh_can_cross`, `cropsnh_failed_requirements`.

            ## Functions
            - `cropsnh.inspect` inspects one crop stick tile (redacted if unanalyzed).
            - `cropsnh.scan` scans loaded chunks for crop sticks with summary counts (`filter`: `all`, `unanalyzed`, `weeds`, `mature`, `sick`, `empty`, `cross`, `crop`).
            - `cropsnh.crop_info` returns single-step NEI-equivalent crop info (soils, sub-soils, liked biomes, growth requirements, alternate seeds, drops, direct mutations, and mutation pools).
            - `cropsnh.search_crops` searches public CropsNH crops by id, name, alternate seed, or drop.
            - `cropsnh.place_sticks` places single or double cross crop sticks (upgrades empty single sticks when `cross = true`).
            - `cropsnh.plant` plants a seed on empty single crop sticks (`item`, `crop`, `slot`, `unanalyzed`, `prefer`).
            - `cropsnh.scan_lens` scans crop sticks with `cropsnh:plantLens` to analyze the planted crop and return lens messages plus updated status.
            - `cropsnh.harvest` harvests a mature crop (prefers `cropsnh:reinforcedSpade` / `cropsnh:spade`, or empty hand if none).
            - `cropsnh.weed` clears weeds with a CropsNH spade while preserving the sticks.
            - `cropsnh.uproot` safely left-clicks to remove a planted crop or downgrade cross sticks without breaking the single crop sticks block.
            - `cropsnh.apply` applies `fertilizer`, `weed_ex`, or `cure` (up to 10 times).

            ## Typical Breeding Loop
            1. Check soils, sub-soils (`y-2`), requirements, and single-step parents with `cropsnh.search_crops` and `cropsnh.crop_info`.
            2. Place sticks via `cropsnh.place_sticks` and plant parent seeds via `cropsnh.plant`. Keep from sprinting or falling on sticks to prevent trampling.
            3. Apply fertilizer via `cropsnh.apply` on Tier 5+ crops or breeding parents, and spray `weed_ex` on cross sticks.
            4. Poll `cropsnh.scan`: clear weeds with `cropsnh.weed`, cure sick crops with `cropsnh.apply`, and scan every `needs_lens` sprout with `cropsnh.scan_lens`.
            5. Keep desired or higher-stat sprouts and harvest mature crops with `cropsnh.harvest`; clear unwanted sprouts with `cropsnh.uproot` and re-upgrade to cross sticks.

            ## Example
            ```lua
            local scan = cropsnh.scan({radius = 12, filter = "unanalyzed"})
            for _, s in ipairs(scan.sticks) do
              local res = cropsnh.scan_lens(s.pos)
              print(res.status.crop_id, res.status.growth, res.status.gain, res.status.resistance)
            end
            ```
            """;
}
