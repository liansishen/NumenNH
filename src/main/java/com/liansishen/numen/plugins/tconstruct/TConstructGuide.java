package com.liansishen.numen.plugins.tconstruct;

/**
 * {@code tconstruct} 命名空间说明文档（Markdown）：由 {@code ApiSearch} 提供给模型。
 */
final class TConstructGuide {

    private TConstructGuide() {}

    static final String TEXT = """
            # tconstruct

            Tinkers' Construct integration for GTNH 1.7.10: true `InfiTool` tool durability & stats, smeltery inspection, multi-fluid selection, fuel filling, ore/ingot melting, casting table/basin operations, and recipe/alloy lookups.

            ## Automatically Exposed Fields
            - **Tools (`minecraft.items` / `<inventory>`)**: accurate `durability_used`, `durability_max`, `durability_remaining`, `broken`, plus `tinker_unbreakable`, `tinker_harvest_level`, `tinker_mining_speed`, `tinker_modifiers_left`, `tinker_ammo`, `tinker_energy`, and `tinker_energy_max`.
            - **Blocks (`minecraft.block`)**: smeltery controllers expose `smeltery_valid`, `smeltery_temp`, `smeltery_layers`, `smeltery_fuel_mb`, `smeltery_fuel_capacity_mb`, `smeltery_liquid_mb`, `smeltery_liquid_capacity_mb`, `smeltery_selected_fluid`, `smeltery_molten`; casting blocks expose `casting_type`, `casting_cast`, `casting_output`, `casting_fluid`, `casting_delay`, `casting_max_delay`; faucets expose `faucet_active`, `faucet_facing`, `faucet_fluid`; seared lava tanks expose `tank_fluid`, `tank_amount_mb`, `tank_capacity_mb`.

            ## Functions
            - `tconstruct.inspect_tool` returns full stats for a Tinkers tool (optional `item`, defaults to main hand).
            - `tconstruct.scan_smelteries` scans loaded chunks for smeltery controllers and their linked tanks, drains, and faucets (`radius`, `limit`).
            - `tconstruct.inspect_smeltery` inspects a smeltery from its controller or any linked drain, tank, faucet, or casting block (`pos`).
            - `tconstruct.inspect_casting` inspects a casting table or basin: cast slot, output slot, fluid, cooling progress, and faucet above (`pos`).
            - `tconstruct.casting_recipes` queries table and basin casting recipes (`fluid`, `output`, `cast`, `kind`, `limit`).
            - `tconstruct.melting_info` looks up smeltery melting outputs and temperatures (`query`, `limit`).
            - `tconstruct.alloys` queries smeltery alloy mixing recipes so you avoid accidentally alloying metals (`fluid`, `limit`).
            - `tconstruct.fill_fuel` pours valid fuel containers (e.g. `minecraft:lava_bucket`) into a seared lava tank and returns empty containers (`pos`, `item`, `count`).
            - `tconstruct.smelt` inserts meltable items, 1 per empty smeltery slot (`pos`, `item`, `count`).
            - `tconstruct.take_smeltery_items` extracts unmelted items from the smeltery (`pos`, `item`, `count`).
            - `tconstruct.select_fluid` reorders the requested molten fluid to the bottom drain slot (index 0) so faucets pour it next (`pos`, `fluid`, `to_top`).
            - `tconstruct.put_cast` places a cast or input item into slot 0 of a casting table or basin (`pos`, `item`).
            - `tconstruct.pour` activates (or stops) a faucet, optionally selecting the target fluid first and waiting for cooling to finish (`pos`, `fluid`, `wait_done`, `stop`).
            - `tconstruct.take_casting` removes finished output while keeping the cast in slot 0 by default (`pos`, `kind` = `"output"`, `"cast"`, or `"all"`).

            ## Typical Smeltery Casting Workflow
            1. Locate smelteries with `tconstruct.scan_smelteries` and inspect fluids, slots, tanks, and faucets with `tconstruct.inspect_smeltery`. All position arguments take a single table `{x = ..., y = ..., z = ...}`.
            2. Check `tconstruct.alloys` before melting multiple metals together (iron + gold do not alloy; copper + tin make bronze).
            3. Fill fuel via `tconstruct.fill_fuel`, then insert items via `tconstruct.smelt`. Poll `tconstruct.inspect_smeltery` in batches keeping total `minecraft.wait` under 60-90 seconds per `Lua` call.
            4. Place a cast via `tconstruct.put_cast`, pour a specific metal via `tconstruct.pour` with `{fluid = "gold.molten", wait_done = true}` (or call `tconstruct.select_fluid` first), and take only the finished item via `tconstruct.take_casting` with `{kind = "output"}` to keep the cast in place.
            5. Repeat on the same casting table with `{fluid = "iron.molten", wait_done = true}`, or pour directly into a casting basin (no cast) for full blocks.

            ## Example
            ```lua
            local scan = tconstruct.scan_smelteries({radius = 16})
            for _, sm in ipairs(scan.smelteries) do
              tconstruct.select_fluid(sm.pos, "gold.molten")
              for _, f in ipairs(sm.faucets) do
                if f.target_kind == "casting_table" then
                  tconstruct.pour(f.target_pos, {fluid = "iron.molten", wait_done = true})
                  tconstruct.take_casting(f.target_pos, {kind = "output"})
                end
              end
            end
            ```
            """;
}
