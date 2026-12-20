package com.liansishen.numen.plugins.gregtech;

/**
 * {@code gregtech} 命名空间说明文档（Markdown）：由 {@code ApiSearch} 提供给模型。
 */
final class GregTechGuide {

    private GregTechGuide() {}

    static final String TEXT = """
            # gregtech

            GregTech 5 Unofficial (GT5u) integration for GTNH 1.7.10.

            ## What Works Automatically
            - **GT item metadata & tools**: Items like `gregtech:gt.metaitem.03@5535` expose `gt_name`, `gt_material`, `gt_tool_mode`, `gt_eu_stored`, `gt_eu_max`, and `gt_fluid` directly in `minecraft.items()` and `<inventory>`. GT tool durability (`MetaGeneratedTool`) is reported in standard `durability_used`, `durability_max`, `durability_remaining`, and `broken` fields.
            - **GT blocks, ores & pipes**: `minecraft.block(pos)` exposes ore fields (`gt_ore_material`, `gt_ore_stone`, `gt_ore_small`, `gt_ore_harvest_level`), machine fields (`gt_machine`, `gt_meta_id`, `gt_tier`, `gt_facing`, `gt_output_facing`, `gt_active`, `gt_allowed_to_work`, `gt_progress_percent`, `gt_eu_stored`, `gt_eu_capacity`, `gt_steam_stored`, `gt_steam_capacity`, `gt_needs_venting`, `gt_circuit`, `gt_multiblock_formed`, `gt_maintenance_issues`, `gt_shutdown_reason`), and pipe `gt_connections`.
            - **ModularUI slot priority**: `minecraft.put` / `minecraft.take` follow ModularUI 1/2 shift-click priority (automatically skipping `special`, `charger`, `circuit`, and `output` slots on default `put`), support `{slot = ...}` targeting by underlying inventory index, and accept `mod:item:meta` / `mod:item@meta` for metadata variants.
            - **Singleblock facing**: On `MTEBasicMachine`, `front_facing` is the screen face (`mMainFacing`, Shift+wrench) and `output_facing` is the output face (`getFrontFacing()`, wrench).

            ## Functions
            - `gregtech.machine(pos)` — full inspection of a GT machine, pipe, or multiblock: complete slot layout (including empty slots) with roles (`input`/`output`/`special`/`charger`/`circuit`/`display`), fluids with roles and capacity, EU/steam, EU/t, auto-output flags, `disable_filter`, `muffled`, covers, pipe `connections`, virtual `circuit` number, maintenance issues, multiblock hatches, and scanner info lines.
            - `gregtech.put(pos, item, [count], [{role = "input"|"special"|"charger", slot = ...}])` — put items into machine slots by semantic role (default `input`; use `special` for molds/lenses or `charger` for batteries) or explicit slot index.
            - `gregtech.take(pos, [count], [{role = "output"|"input"|"special"|"charger", item = ..., slot = ...}])` — pull items from machine slots by role, optional `mod:item:meta` filter, or explicit slot index.
            - `gregtech.take_output(pos, [count])` — shorthand to pull all output items into your inventory.
            - `gregtech.fill_fluid(pos, item, [count], [{tank = ...}])` — empty Oxygen Cell, bucket, IC2 cell, or Universal Fluid Cell from your inventory into a machine/hatch input tank (returns empty containers).
            - `gregtech.drain_fluid(pos, item, [count], [{slot = "output"|"input", tank = ...}])` — fill Empty Cell, bucket, or Universal Fluid Cell from a machine/hatch fluid tank.
            - `gregtech.set_circuit(pos, number)` — set the virtual programmed circuit (`1`-`24`, or `0` to clear).
            - `gregtech.set_auto_output(pos, {item = true/false, fluid = true/false})` — toggle item/fluid auto-output on singleblock machines.
            - `gregtech.use_tool(pos, tool, [{side = ..., click_face = ..., sneak = ...}])` — equip a matching GT tool (`wrench`, `screwdriver`, `wire_cutter`, `soft_mallet`, `hard_hammer`, `crowbar`, `soldering_iron`, or explicit item id), right-click the exact GT 3x3 grid point for `side`, and return updated machine/pipe state.
            - `gregtech.scan_ores([material], [{radius = ...}])` — scan loaded chunks for GT ores grouped by material, stone type, and small/normal (default radius 16, max 32).
            - `gregtech.scan_machines([name], [{radius = ...}])` — find nearby GT machines and flag issues (default radius 16, max 48).

            ## Typical Recipe Automation Flow
            1. Query `nei.recipes` / `nei.uses` to get required inputs, mold/circuit number, and fluid amount.
            2. Inspect machine slots/fluids with `gregtech.machine(pos)`.
            3. Configure with `gregtech.set_circuit(pos, n)` and `gregtech.put(pos, mold, 1, {role = "special"})` if needed.
            4. Load fluids via `gregtech.fill_fluid(pos, cell, count)` and items via `gregtech.put(pos, item, count)` (or `minecraft.put`).
            5. Collect products via `gregtech.take_output(pos)` and `gregtech.drain_fluid(pos, emptyCell)`.
            6. Configure sides/cables with `gregtech.use_tool`: e.g. `use_tool(m, "wrench", {side = "east"})`, `use_tool(m, "wrench", {side = "north", sneak = true})`, `use_tool(m, "screwdriver")`, `use_tool(cable, "wire_cutter", {side = "west"})`.
            """;
}
