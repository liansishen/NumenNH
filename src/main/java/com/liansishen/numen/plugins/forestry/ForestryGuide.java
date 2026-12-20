package com.liansishen.numen.plugins.forestry;

/**
 * {@code forestry} 命名空间说明文档（Markdown）：由 {@code ApiSearch} 提供给模型。
 */
final class ForestryGuide {

    private ForestryGuide() {}

    static final String TEXT = """
            # forestry

            ForestryMC 4.12.x beekeeping integration for GTNH 1.7.10 (compatible with addon bees registered via `IBeeRoot`).

            ## Strict Unanalyzed Protection
            - **Never peeks hidden genetics**: Both `minecraft.items`, `minecraft.block`, `forestry.inspect_bee`, `forestry.inspect_housing`, and `forestry.scan_housings` only expose visible fields on unanalyzed bees (`bee_type`, `analyzed = false`, primary `species_id` / `species_name`, `pristine` for princess/queen, and `health` / `max_health` for queens).
            - **Hidden fields withheld**: `secondary_species_id`, `pure_species`, `generation`, `active_traits`, `inactive_traits`, and queen `mate` remain absent until analyzed.
            - **No side-channel filtering**: `forestry.put_bee` skips unanalyzed bees whenever `secondary`, `pure_only = true`, or `analyzed_only = true` is set.
            - **Real Beealyzer and honey cost**: `forestry.analyze_bee` requires `Forestry:beealyzer` in your inventory and consumes 1 `Forestry:honeyDrop` or `Forestry:honeydew` per unanalyzed bee.
            - **No breeding tree solver**: `forestry.species_info` returns only single-step NEI-equivalent direct mutations (`direct_mutations_to` and `direct_mutations_from`), skipping secret mutations and blacklisted species.

            ## Automatically Exposed Fields
            - **Items (`minecraft.items` / `<inventory>`)**: `forestry_bee_type`, `forestry_analyzed`, `forestry_species_id`, `forestry_species_name`, `forestry_pristine`, `forestry_health`, `forestry_max_health`, `forestry_tool_role`, and (when analyzed) secondary species, `forestry_pure_species`, `forestry_generation`, core active traits, and queen mate primary species.
            - **Blocks (`minecraft.block`)**: `forestry_block_type`, `forestry_assembled`, `forestry_temperature`, `forestry_humidity`, `forestry_progress_percent`, `forestry_errors`, `forestry_queen_species`, `forestry_queen_analyzed`, `forestry_drone_species`, `forestry_product_count`, `forestry_frame_count` (or Analyzer honey/specimen fields, or wild beehive type + `forestry_requires_scoop`).

            ## Functions
            - `forestry.inspect_housing` inspects an Apiary, Bee House, Alveary, or addon `IBeeHousing` in full (climate, sky/light, errors, progress, queen/drone, products, frames).
            - `forestry.scan_housings` scans loaded chunks for bee housings (`filter`: `all`, `working`, `error`, `needs_bee`, `has_products`, `ready_mate`).
            - `forestry.species_info` returns single-step public species details, products, specialties, default traits, and direct mutations.
            - `forestry.search_species` searches public bee species by UID, display name, binomial, or product item/name.
            - `forestry.list_bees` lists bees in your inventory (slots 0-35) with exact slot indices, filtering by `bee_type` and `analyzed` (unanalyzed bees remain redacted).
            - `forestry.inspect_bee` inspects one inventory bee slot (redacted if unanalyzed; full active/inactive traits and mate if analyzed).
            - `forestry.analyze_bee` analyzes a bee using your portable `Forestry:beealyzer`, consuming 1 `Forestry:honeyDrop` or `Forestry:honeydew`.
            - `forestry.put_bee` walks to a bee housing and places a matching queen/princess (slot 0) or drone (slot 1).
            - `forestry.put_frame` walks to an Apiary and installs hive frames into empty frame slots (9-11).
            - `forestry.take_products` walks to a bee housing and takes products/offspring from slots 2-8 (or `queen`, `drone_slot`, `frame` when explicitly requested).

            ## Typical Breeding Loop
            1. Check target species single-step parents, products, and climate via `forestry.search_species` and `forestry.species_info`.
            2. Place Apiaries in open air (clear sky overhead to avoid `noSky`) with matching flowers nearby (to avoid `noFlower`). Use `forestry.list_bees` to read exact inventory slots, then populate princess (`role = "princess"`) and drone (`role = "drone"`) with `forestry.put_bee` and install frames via `forestry.put_frame` (e.g., `{count = 3}`).
            3. Check `forestry.inspect_housing` or `forestry.scan_housings` for blocking errors (`noFlower`, `noSky`, `isRaining`, `notDay`, `tooHot`, `tooCold`, `tooHumid`, `tooArid`, `noSpace`). Bees with `nocturnal = false` normally pause with `notDay` at night and resume next morning.
            4. While polling progress in `Lua`, keep total `minecraft.wait` time under 60-90 seconds per call so external MCP clients do not hit their 3-minute per-call timeout.
            5. Collect offspring and combs with `forestry.take_products`. Analyze newly bred bees selectively with `forestry.analyze_bee` to read active/inactive chromosomes and pick the best pair for the next generation.

            ## Example
            ```lua
            local info = forestry.species_info("forestry.speciesCommon")
            print(info.name, #info.direct_mutations_to)
            local scan = forestry.scan_housings({radius = 16, filter = "has_products"})
            for _, h in ipairs(scan.housings) do
              forestry.take_products(h.pos, {kind = "all"})
            end
            ```
            """;
}
