---
name: gt5u-automation
description: GregTech 5 Unofficial (GT5u) 机器交互、槽位角色、流体灌装抽液、虚拟编程电路、九宫格真工具配置（扳手/螺丝刀/软锤/剪线钳）、矿脉与机器扫描及安全防爆守则。
---

# GT5u 自动化与机器操作指南

本技能适用于已安装 **GregTech 5 Unofficial (`gregtech`)** 联动的 GTNH 1.7.10 环境。

## 自动暴露的方块与物品字段

- **物品（`minecraft.items()` / `<inventory>`）**：GT 元物品附加 `gt_name`、`gt_material`、`gt_tool_mode`、`gt_eu_stored`、`gt_eu_max`、`gt_fluid`；GT 工具（`MetaGeneratedTool`）自动暴露真实耐久（`durability_used`、`durability_max`、`durability_remaining`、`broken`）。
- **方块（`minecraft.block(pos)`）**：
  - 矿石：`gt_ore_material`、`gt_ore_stone`、`gt_ore_small`、`gt_ore_harvest_level`。
  - 机器/多方块：`gt_machine`、`gt_meta_id`、`gt_tier`、`gt_facing`（正面屏幕，`mMainFacing`）、`gt_output_facing`（输出面，`getFrontFacing()`）、`gt_active`、`gt_allowed_to_work`、`gt_progress_percent`、`gt_eu_stored`、`gt_eu_capacity`、`gt_steam_stored`、`gt_steam_capacity`、`gt_needs_venting`、`gt_circuit`、`gt_multiblock_formed`、`gt_maintenance_issues`、`gt_shutdown_reason`。
  - 管道/线缆：`gt_connections`。

## 常用函数速查

| 函数 | 用途 |
| :--- | :--- |
| `gregtech.machine(pos)` | 完整查看机器/管道/多方块状态、全部槽位（含空槽及角色 `input`/`output`/`special`/`charger`/`circuit`/`display`）、流体、自动输出、覆板、`connections` 与虚拟电路号 `circuit` |
| `gregtech.put(pos, item, [count], [{role, slot}])` | 按角色（默认 `input`，模具/透镜用 `special`，电池用 `charger`）或底层 `slot` 索引放入物品；支持 `mod:item:meta` |
| `gregtech.take(pos, [count], [{role, item, slot}])` | 按角色、可选物品/meta 过滤或底层 `slot` 索引取出物品 |
| `gregtech.take_output(pos, [count])` | 快捷取走全部输出产物 |
| `gregtech.fill_fluid(pos, item, [count], [{tank}])` | 用氧气单元/桶/IC2 单元/通用流体单元向机器输入槽灌液并收回空容器 |
| `gregtech.drain_fluid(pos, item, [count], [{slot, tank}])` | 用空单元/桶向机器输出或输入槽抽液 |
| `gregtech.set_circuit(pos, number)` | 设置虚拟编程电路（`1`～`24`，传 `0` 清除） |
| `gregtech.set_auto_output(pos, {item, fluid})` | 开关单方块机器的物品/流体自动输出 |
| `gregtech.use_tool(pos, tool, [{side, click_face, sneak}])` | 自动切换 GT 工具并在目标面的九宫格精确子坐标右键交互（支持 `wrench`、`screwdriver`、`wire_cutter`、`soft_mallet`、`hard_hammer`、`crowbar`、`soldering_iron` 或指定物品 ID） |
| `gregtech.scan_ores([material], [{radius}])` | 扫描已加载区块内的 GT 矿石（默认半径 16，最大 32） |
| `gregtech.scan_machines([name], [{radius}])` | 扫描附近 GT 机器并标记异常状态（默认半径 16，最大 48） |

## 标准配方自动化流程

1. 先用 `nei.recipes` / `nei.uses` 确认所需原料、模具/透镜、编程电路号与流体用量。
2. 用 `gregtech.machine(pos)` 查看槽位布局、流体容量、当前电路与电压等级。
3. 需要模具/电路时：`gregtech.set_circuit(pos, n)` 或 `gregtech.put(pos, mold, 1, {role = "special"})`。
4. 装入流体与原料：`gregtech.fill_fluid(pos, cell, count)`、`gregtech.put(pos, item, count)`（默认 `minecraft.put` 也已遵循 ModularUI 1/2 优先级避开特殊槽）。
5. 加工完成后调用 `gregtech.take_output(pos)` 与 `gregtech.drain_fluid(pos, emptyCell)` 收集产物。
6. 配置朝向与线缆：
   - 调输出面：`gregtech.use_tool(m, "wrench", {side = "east"})`
   - 调屏幕正面：`gregtech.use_tool(m, "wrench", {side = "north", sneak = true})`
   - 切换输出口允许输入等模式：`gregtech.use_tool(m, "screwdriver")`
   - 连接/断开线缆或管道：`gregtech.use_tool(cable, "wire_cutter", {side = "west"})`
   - 启停机器：`gregtech.use_tool(m, "soft_mallet")`

## 机器安全铁律（防炸机）

- **严防超压爆炸**：接入线缆或放置机器前，必须核对机器 `gt_tier`（如 LV=32、MV=128、HV=512 EU/t）与电源电压匹配。
- **严防雨淋爆炸**：电力机器、电池箱与裸露接口必须放在密封屋顶下，禁止露天运行。
- **蒸汽机器排气**：发现 `gt_needs_venting` 为真时，说明排气口被挡住导致堵塞，应清理对应输出面空间或用扳手调整排气朝向。
- **多方块检查**：成型前确认 `gt_multiblock_formed` 与 `gt_maintenance_issues`，运行失败时先读 `gt_shutdown_reason` 排查原因。
