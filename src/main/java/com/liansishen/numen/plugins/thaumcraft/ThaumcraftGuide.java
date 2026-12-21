package com.liansishen.numen.plugins.thaumcraft;

/**
 * {@code thaumcraft} 命名空间说明文档（Markdown）：由 {@code ApiSearch} 提供给模型。
 */
final class ThaumcraftGuide {

    private ThaumcraftGuide() {}

    static final String TEXT = """
            # thaumcraft

            Thaumcraft 4 Phase 1 + Phase 2 integration for GTNH 1.7.10: redacted perception, Thaumometer scanning, safe aura node wand charging, arcane workbench crafting, flux-safe crucible alchemy, research table solving and duplication, essentia distillation and piping, and stability-checked infusion altars.

            ## Automatically Exposed Fields
            - **Items (`minecraft.items` / `<inventory>`)**: wands expose `tc_wand`, `tc_wand_type`, `tc_wand_rod`, `tc_wand_cap`, `tc_vis_max`, `tc_vis` (converted from centivis to Vis); phials and jars expose `tc_essentia` / `tc_essentia_filter`; research notes expose `tc_note_key`, `tc_note_complete`, `tc_note_copies`; tools expose `tc_tool_role` / `tc_uses_left`; Tome of Knowledge Sharing exposes `tc_share_book_player`. Item aspects (`tc_aspects`) are hidden until scanned.
            - **Blocks (`minecraft.block`)**: aura nodes stay completely hidden unless holding a Thaumometer or wearing a Revealer/Goggles, and exact node aspect values require Goggles of Revealing; arcane workbenches expose `tc_has_wand` / `tc_result`; crucibles expose `tc_water_mb`, `tc_heat`, `tc_boiling` (exact dissolved aspects require Goggles); research tables expose `tc_scribe_uses_left`, `tc_note_key`, `tc_note_complete`; jars, reservoirs, alchemy furnaces, and alembics expose metadata (exact essentia amounts require Goggles); tubes expose `tc_allow_flow` and `tc_venting`.

            ## Phase 1 Functions
            - `thaumcraft.knowledge` lists completed research, aspect research points, warp totals, and scan counts.
            - `thaumcraft.aspect_tree` lists discovered aspects (and primals), points, and direct parent combinations.
            - `thaumcraft.aspects` reads aspects of a carried item (hidden until scanned with a Thaumometer).
            - `thaumcraft.recipes` searches arcane, crucible, and infusion recipes with research unlock status.
            - `thaumcraft.scan_nodes` finds aura nodes within range (visibility and aspect details follow equipment rules).
            - `thaumcraft.scan` scans a block/node, entity UUID, or carried item using a real Thaumometer.
            - `thaumcraft.charge_wand` walks to an aura node and charges a wand while keeping every aspect >= `min_keep` (default 1).
            - `thaumcraft.arcane_workbench` inspects an arcane workbench (wand Vis, 3x3 grid, matched recipe).
            - `thaumcraft.arcane_craft` places ingredients into slots 0-8, borrows a wand if needed, and crafts with real Vis consumption.
            - `thaumcraft.crucible` inspects water, heat source, boiling state, and (with Goggles) dissolved aspects.
            - `thaumcraft.crucible_fill_water` fills a crucible using real water containers and returns empty containers.
            - `thaumcraft.crucible_craft` performs crucible alchemy safely after checking research unlock, heat, boiling, water, overflow, and `max_flux`.

            ## Phase 2 Functions
            - `thaumcraft.research_table` inspects a research table (scribing tools ink, note key/completion/copies, bonus aspects, hex grid).
            - `thaumcraft.create_research_note` drafts an incomplete research note using carried paper and scribing tools ink (prerequisites must be met).
            - `thaumcraft.combine_aspects` combines two discovered aspects at a research table using real aspect points (or table bonus aspects).
            - `thaumcraft.research_solve` solves a research note hex grid manually (`place`) or automatically (`auto_solve = true`) using only discovered aspects and real aspect points.
            - `thaumcraft.duplicate_research` duplicates a completed research note (damage 64) using real paper, black ink sac (`minecraft:dye@0`), and pack rules.
            - `thaumcraft.essentia_network` scans alchemy furnaces, alembics, jars, void jars, reservoirs, and tubes (exact amounts require Goggles of Revealing).
            - `thaumcraft.essentia_smelt` loads aspect-bearing items and/or valid fuel into an alchemy furnace.
            - `thaumcraft.essentia_transfer` fills or pours real glass phials (8 essentia per phial) between alembics, jars, or reservoirs.
            - `thaumcraft.essentia_configure` controls valve tubes (`toggle_valve`, `open_valve`, `close_valve`), jar labels (`set_label`, `clear_label`), and filter tubes (`set_filter`, `clear_filter`).
            - `thaumcraft.infusion_altar` inspects a Runic Matrix (multiblock validity, active/crafting state, symmetry, stabilizer pairs, asymmetric positions, pedestals, matched recipe, and Goggles-gated nearby essentia).
            - `thaumcraft.pedestal` places one item from inventory onto an empty pedestal (`put`) or retrieves it (`take`).
            - `thaumcraft.infusion_start` activates a Runic Matrix with a real wand, checks `max_instability` (default 5) and nearby essentia within 12 blocks, starts infusion, and optionally waits for completion (`wait_done`).

            ## Key Notes
            - All position arguments take a single table `{x = ..., y = ..., z = ...}`.
            - Completed research notes (`tc_note_complete = true`) are not bound to a specific player in Thaumcraft 4; right-clicking one unlocks the research if prerequisites are met. Tome of Knowledge Sharing (`ThaumicTinkerer`) can also transfer research between players via right-click.
            - Crucible alchemy requires a heat source directly beneath (lava, fire, or Nitor), water >= 50 mB, boiling heat >= 151, unlocked research, and staying within `max_flux`.
            - Infusion stability checks symmetry around `(x, z)` for pedestals, pedestal items, and stabilizers (such as skulls/candles within `dx/dz=-12..12, dy=-5..10`); keep `asymmetric_positions` empty and pair stabilizers symmetrically before high-instability infusions.
            """;
}
