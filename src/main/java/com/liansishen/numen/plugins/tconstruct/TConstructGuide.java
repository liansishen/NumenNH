package com.liansishen.numen.plugins.tconstruct;

/**
 * {@code tconstruct} 命名空间说明文档（Markdown）：由 {@code ApiSearch} 提供给模型。
 */
final class TConstructGuide {

    private TConstructGuide() {}

    static final String TEXT = """
            # tconstruct

            Tinkers' Construct tools store their true durability inside the `InfiTool` NBT tag rather than vanilla item damage. This integration reads the real durability automatically so `minecraft.items()` and `<inventory>` report accurate `durability_used`, `durability_max`, `durability_remaining`, and `broken` fields (instead of vanilla's normalized `/ 100` bar).

            ## Item & Block Fields
            - Every Tinkers tool carries concise `tinker_*` fields on its item entry: `tinker_unbreakable`, `tinker_harvest_level`, `tinker_mining_speed`, `tinker_modifiers_left`, `tinker_ammo`, `tinker_energy`, and `tinker_energy_max` (each present only when applicable).
            - Smeltery controllers expose `smeltery_valid`, `smeltery_temp`, `smeltery_layers`, `smeltery_fuel_mb`, `smeltery_fuel_capacity_mb`, `smeltery_liquid_mb`, `smeltery_liquid_capacity_mb`, and `smeltery_molten` via `minecraft.block(pos)`.
            - Casting tables and basins expose `casting_fluid`, `casting_delay`, and `casting_max_delay` via `minecraft.block(pos)`.

            ## Functions
            - `tconstruct.inspect_tool([item])` returns full stats for a Tinkers tool (defaulting to the main hand): real durability, broken/unbreakable flags, reinforced level, harvest level, mining speed, attack damage, part materials, modifiers, ammo, and Flux RF energy.

            ## Example
            ```lua
            local info = tconstruct.inspect_tool()
            print(info.name, info.durability_remaining .. "/" .. info.durability_max, info.broken)
            ```
            """;
}
