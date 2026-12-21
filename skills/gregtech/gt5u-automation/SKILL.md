---
name: gt5u-automation
description: GregTech 5 Unofficial (GT5u) 单方块与多方块机器交互、仓室拓扑识别、多电路输入总线精准路由、维护仓真工具修护、流体灌装抽液、虚拟编程电路、九宫格真工具配置与安全防爆守则。
---

# GT5u 自动化与多方块操作指南

本技能适用于已安装 **GregTech 5 Unofficial (`gregtech`)** 联动的 GTNH 1.7.10 环境。

## 自动暴露的方块与物品字段

- **物品（`minecraft.items` / `<inventory>`）**：GT 元物品附加 `gt_name`、`gt_material`、`gt_tool_mode`、`gt_eu_stored`、`gt_eu_max`、`gt_fluid`；GT 工具（`MetaGeneratedTool`）自动暴露真实耐久（`durability_used`、`durability_max`、`durability_remaining`、`broken`）。
- **方块（`minecraft.block`）**：
  - 矿石：`gt_ore_material`、`gt_ore_stone`、`gt_ore_small`、`gt_ore_harvest_level`。
  - 机器/多方块：`gt_machine`、`gt_meta_id`、`gt_tier`、`gt_facing`（单方块屏幕正面）、`gt_output_facing`（单方块输出面）、`gt_active`、`gt_allowed_to_work`、`gt_progress_percent`、`gt_eu_stored`、`gt_eu_capacity`、`gt_steam_stored`、`gt_steam_capacity`、`gt_needs_venting`、`gt_circuit`、`gt_multiblock_formed`、`gt_io_mode`（`"hatches"` 仓室型 / `"controller"` 主机直连型）、`gt_maintenance_issues`、`gt_shutdown_reason`。
  - 管道/线缆：`gt_connections`。

## 常用函数速查

| 函数 | 用途 |
| :--- | :--- |
| `gregtech.scan_machines([name], [{radius, kind}])` | 扫描附近 GT 机器并标记异常；`kind` 支持 `"all"` / `"multiblock"` / `"singleblock"` / `"hatch"` / `"pipe"` |
| `gregtech.multiblock(pos)` | 从控制器或任一附属仓室坐标读取完整多方块拓扑（`io_mode`、成型、电压/蒸汽、线圈炉温、输入隔离、消声仓堵塞、维护问题与全部仓室坐标/电路/锁定/内容） |
| `gregtech.maintain(pos, [{duct_tape}])` | 走近维护仓用背包里的真实 GT 工具与焊料（或胶带）修护维护问题；`duct_tape` 支持 `"auto"`（默认）/ `"always"` / `"never"` |
| `gregtech.machine(pos)` | 完整查看单个机器、仓室、管道或控制器（含所属主机 `controller_pos`、槽位角色、流体、覆板、`connections` 与锁定状态） |
| `gregtech.wait_idle(pos, [{timeout_seconds, poll_seconds}])` | 服务端等待单方块或多方块空闲（不占脚本循环调用配额，默认 60s） |
| `gregtech.put(pos, item, [count], [{role, slot, circuit, bus}])` | 投料；对仓室型多方块主机自动路由到匹配输入总线，**多总线不同电路时必须传 `circuit` 或 `bus`** |
| `gregtech.take(pos, [count], [{role, item, slot, bus}])` | 按角色/物品过滤/槽位或 `bus` 序号取出物品；仓室型主机自动路由到输出/输入总线 |
| `gregtech.take_output(pos, [count], [{bus}])` | 快捷从机器或输出总线取走成品 |
| `gregtech.fill_fluid(pos, item, [count], [{tank, hatch}])` | 向单方块、多重输入仓、蒸汽输入仓或自动路由的多方块输入仓灌液并退还空容器 |
| `gregtech.drain_fluid(pos, item, [count], [{slot, tank, hatch, fluid}])` | 从单方块或自动路由的多方块流体仓抽液 |
| `gregtech.set_circuit(pos, number, [{bus}])` | 设置虚拟编程电路（`1`～`24`，`0` 清除）；多输入总线主机需传 `bus` |
| `gregtech.set_auto_output(pos, {item, fluid})` | 开关单方块机器自动输出 |
| `gregtech.use_tool(pos, tool, [{side, click_face, sneak}])` | 切换 GT 工具并在目标面九宫格精确子坐标右键交互 |
| `gregtech.scan_ores([material], [{radius}])` | 扫描已加载区块内的 GT 矿石 |

## 多方块标准工作流

1. **只扫主机**：用 `gregtech.scan_machines({kind = "multiblock", radius = 24})` 先定位所有多方块控制器，避免被大量仓室淹没。
2. **查拓扑与 I/O 模式**：对每台控制器调用 `gregtech.multiblock(pos)`：
   - **`io_mode = "hatches"`（如 EBF、GT++ 蒸汽粉碎机）**：输入输出都在仓室上，不在主机。查看 `hatches` 中各 `input_bus` 的 `index`、`pos`、`circuit`、`is_me_hatch`，以及 `input_hatch`、`output_bus`、`maintenance_hatch`、`muffler_hatch`、`energy_hatch`。
   - **`io_mode = "controller"`（如砖砌高炉/土高炉）**：输入槽 `0..2` 与输出槽 `3..5` 直接在主机上，直接对主机坐标调用 `gregtech.put` / `gregtech.take_output` 即可。
3. **先修护与排查**：
   - 若 `maintenance_issues` 非空，调用 `gregtech.maintain(ctrl)` 消耗真实工具耐久（若缺 `soldering_iron` 需背包有电烙铁及锡/焊锡合金细线等焊料）或胶带修护。若先前故障停机导致修护后 `allowed_to_work == false`，需再调用 `gregtech.use_tool(ctrl, "soft_mallet")` 真实开机。
   - 核对 `muffler_obstructed == false`（消声仓排气面无遮挡）、能源仓电量/电压或蒸汽仓蒸汽量充足、EBF 的 `heating_capacity` 足够。
4. **多电路输入总线精准投料**：
   - 当一台多方块（如 EBF）拥有多个不同虚拟电路的输入总线（例如 `bus #1` 为 `#1`、`bus #2` 为 `#11`）时，**不带参数直接投主机将被插件拦截报错以防错投**。
   - 务必使用 `gregtech.put(ctrl, item, count, {circuit = 11})` 或 `{bus = 2}`（或直接传该总线坐标）；需要跨总线查当前内容时看 `gregtech.multiblock(ctrl).hatches`。
   - **ME 仓**（`is_me_hatch = true`）不可手动装卸。
5. **流体与取货**：
   - 蒸汽多方块灌蒸汽单元直接 `gregtech.fill_fluid(ctrl, steamCell, count)`，插件自动路由至 `subtype = "steam"` 的蒸汽输入仓。
   - 多重输入仓（四重/九重仓）支持按 `{tank = ...}` 读写对应流体槽。
   - 加工完成后用 `gregtech.take_output(ctrl)`（或指定 `{bus = idx}`）从输出总线收货。
6. **防超时提醒**：在 `Lua` 里用 `minecraft.wait` 等待冶炼/粉碎时，单次 `Lua` 总等待时间请控制在 **60–90 秒**以内并先启动耗时长的主机（如土高炉）再并行操作其他机器。

## 机器安全铁律（防炸机）

- **严防超压爆炸**：核对机器 `gt_tier` / 多方块 `voltage_tier` 与电源电压匹配。
- **严防雨淋爆炸**：电力机器、电池箱与裸露接口必须放在密封屋顶下，禁止露天运行。
- **蒸汽机器排气**：发现 `gt_needs_venting` 为真时，清理排气口空间或用扳手调整排气朝向。
- **多方块检查**：运行失败时优先读 `gregtech.multiblock(pos)` 与 `gt_shutdown_reason` 排查未成型、维护问题、缺电/缺蒸汽、炉温不足或消声仓堵塞。
