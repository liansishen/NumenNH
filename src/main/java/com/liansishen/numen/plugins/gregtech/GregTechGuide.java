package com.liansishen.numen.plugins.gregtech;

/**
 * {@code gregtech} 命名空间说明文档（Markdown）：由 {@code ApiSearch} 提供给模型。
 */
final class GregTechGuide {

    private GregTechGuide() {}

    static final String TEXT = """
            # gregtech

            GregTech 5 Unofficial (GT5u) integration for GTNH 1.7.10, including multiblock hatch topology, circuit-aware input bus routing, steam multiblocks, Bricked Blast Furnace, and real-tool maintenance repair.

            ## What Works Automatically
            - **GT item metadata & tools**: Items like `gregtech:gt.metaitem.03@5535` expose `gt_name`, `gt_material`, `gt_tool_mode`, `gt_eu_stored`, `gt_eu_max`, and `gt_fluid` directly in `minecraft.items` and `<inventory>`. GT tool durability (`MetaGeneratedTool`) is reported in standard `durability_used`, `durability_max`, `durability_remaining`, and `broken` fields.
            - **GT blocks, ores & pipes**: `minecraft.block` exposes ore fields (`gt_ore_material`, `gt_ore_stone`, `gt_ore_small`, `gt_ore_harvest_level`), machine fields (`gt_machine`, `gt_meta_id`, `gt_tier`, `gt_facing`, `gt_output_facing`, `gt_active`, `gt_allowed_to_work`, `gt_progress_percent`, `gt_eu_stored`, `gt_eu_capacity`, `gt_steam_stored`, `gt_steam_capacity`, `gt_needs_venting`, `gt_circuit`, `gt_multiblock_formed`, `gt_io_mode`, `gt_maintenance_issues`, `gt_shutdown_reason`), and pipe `gt_connections`.
            - **Multiblock I/O modes**:
              - `io_mode = "hatches"` (EBF, GT++ steam multis, etc.): inputs and outputs live on attached hatches/buses, NOT on the controller. Passing the controller position to `gregtech.put`, `gregtech.take`, `gregtech.take_output`, `gregtech.fill_fluid`, `gregtech.drain_fluid`, or `gregtech.set_circuit` automatically resolves and walks to the matching hatch/bus (or refuses to guess when multiple input buses hold different circuits).
              - `io_mode = "controller"` (e.g. Bricked Blast Furnace): inputs (slots 0-2) and outputs (slots 3-5) sit directly on the controller block.
            - **Singleblock facing**: On `MTEBasicMachine`, `front_facing` is the screen face (`mMainFacing`, Shift+wrench) and `output_facing` is the output face (`getFrontFacing`, wrench).

            ## Functions
            - `gregtech.machine` — full inspection of a GT machine, hatch, pipe, or multiblock (`pos`), including `io_mode`, `controller_pos`, `locked_item`, `locked_fluid`, slots, fluids, EU/steam, covers, connections, circuit, maintenance issues, and info lines.
            - `gregtech.multiblock` — full multiblock topology from either a controller or any attached hatch (`pos`): `io_mode`, `formed`, energy/steam totals, coil heating capacity, separation/batch/voiding modes, maintenance issues, muffler obstruction, and every hatch with coordinates, 1-based `index`, `is_me_hatch`, `circuit`, locks, items, and fluids.
            - `gregtech.maintain` — walk to a multiblock's maintenance hatch (`pos`, optional `duct_tape` = `"auto"`, `"always"`, or `"never"`) and repair missing maintenance checks using real GT tools/solder (or duct tape) from your inventory.
            - `gregtech.put` — put items into a machine/bus slot by role (`input`, `special`, `charger`, `controller`) or explicit `slot`. On hatch-based multiblock controllers, supports `circuit` and `bus` to route accurately to the right input bus.
            - `gregtech.take` — pull items from a machine/bus by role (`output`, `input`, `special`, `charger`, `controller`), optional `item` filter, explicit `slot`, or multiblock `bus` index.
            - `gregtech.take_output` — shorthand to pull all finished output items from a machine or multiblock output bus (`pos`, optional `count`, optional `bus`).
            - `gregtech.fill_fluid` — empty filled fluid containers into a singleblock tank, multi-input hatch, steam input hatch, or auto-routed multiblock input hatch (`pos`, `item`, optional `count`, `tank`, `hatch`).
            - `gregtech.drain_fluid` — fill empty fluid containers from a machine/hatch fluid tank (`pos`, `item`, optional `count`, `slot` = `"output"`/`"input"`, `tank`, `hatch`, `fluid`).
            - `gregtech.set_circuit` — set the virtual programmed circuit (`1`-`24`, or `0` to clear). On multiblock controllers, routes to the input bus (requires `bus` if multiple input buses exist).
            - `gregtech.set_auto_output` — toggle item/fluid auto-output on singleblock machines (`pos`, `item`, `fluid`).
            - `gregtech.use_tool` — equip a matching GT tool (`wrench`, `screwdriver`, `wire_cutter`, `soft_mallet`, `hard_hammer`, `crowbar`, `soldering_iron`, or item id), right-click the GT 3x3 grid point for `side`, and return updated state.
            - `gregtech.scan_ores` — scan loaded chunks for GT ores grouped by material, stone type, and small/normal (`material`, `radius`).
            - `gregtech.scan_machines` — find nearby GT machines sorted nearest first (`name`, `radius`, `kind` = `"all"`/`"multiblock"`/`"singleblock"`/`"hatch"`/`"pipe"`).

            ## Typical Multiblock Workflow
            1. Locate controllers with `gregtech.scan_machines` using `{kind = "multiblock", radius = 24}` so hatches do not drown out controllers.
            2. Inspect topology and hatch coordinates with `gregtech.multiblock` (pass either controller or any hatch position). Check `formed`, `io_mode`, `maintenance_issues`, `muffler_obstructed`, energy/steam totals, `heating_capacity`, and every input bus's `circuit`.
            3. If `maintenance_issues` is non-empty, call `gregtech.maintain` with real GT tools (plus soldering material for `soldering_iron`, or duct tape). If a prior fault shutdown left `allowed_to_work = false` after maintenance finishes, re-enable the controller with `gregtech.use_tool` passing the controller position and `"soft_mallet"`.
            4. For hatch-based multiblocks with multiple input buses holding different circuits, ALWAYS pass `{circuit = N}` or `{bus = idx}` (or pass the exact input bus position) when calling `gregtech.put`.
            5. For controller-I/O multiblocks like the Bricked Blast Furnace (`io_mode = "controller"`), call `gregtech.put` and `gregtech.take` / `gregtech.take_output` directly on the controller position.

            ## Example
            ```lua
            local multis = gregtech.scan_machines({radius = 24, kind = "multiblock"})
            for _, m in ipairs(multis) do
              local info = gregtech.multiblock(m.pos)
              print(info.name, info.io_mode, info.formed, #info.hatches)
            end
            ```
            """;
}
