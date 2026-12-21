---
name: tconstruct-guide
description: 匠魂（Tinkers' Construct）工具真实耐久（InfiTool）读取、冶炼炉感知与燃料灌装、多流体选择切换、铸造台/盆放模、浇筑与保模取件标准工作流。
---

# 匠魂工具与冶炼炉指南（Tinkers' Construct）

本技能适用于已安装 **Tinkers' Construct (`TConstruct`)** 联动的 GTNH 1.7.10 环境。

## 真实耐久与工具详查

- 匠魂工具将真实耐久保存在物品 NBT 的 `InfiTool` 中（并非原版 `0～100` 的归一化耐久条）。本联动自动接管耐久查询，`minecraft.items()` 与 `<inventory>` 直接显示 `durability_used`、`durability_max`、`durability_remaining`、`broken` 及 `tinker_*` 摘要字段。
- `tconstruct.inspect_tool([item])` 默认检查主手工具，返回完整耐久、损毁/不毁标记、强化等级、采掘等级、挖掘速度、攻击伤害、部件材质、强化词条、弹药与 Flux RF 电量。
- **损毁与修复**：耐久耗尽后变为 `broken = true` 不会消失；使用对应工具头材质在工具装配台即可修复。

## 冶炼炉与浇筑常用接口

| 函数 | 用途 |
| :--- | :--- |
| `tconstruct.scan_smelteries([{radius, limit}])` | 扫描附近已加载区块的冶炼炉控制器及关联储罐、排液口、浇筑口 |
| `tconstruct.inspect_smeltery(pos)` | 从控制器或任一关联排液口/储罐/浇筑口/铸造台读取完整状态 |
| `tconstruct.inspect_casting(pos)` | 查看铸造台或铸造盆的铸模槽、成品槽、流体量、冷却进度与上方浇筑口 |
| `tconstruct.casting_recipes([{fluid, output, cast, kind, limit}])` | 查询铸造台/铸造盆浇筑配方 |
| `tconstruct.melting_info(query, [{limit}])` | 查询物品熔炼产出与所需温度 |
| `tconstruct.alloys([{fluid, limit}])` | 查询合金混合配方，防止误混 |
| `tconstruct.fill_fuel(pos, item, [{count}])` | 向焦黑储罐（或指定控制器）灌入燃料容器（如 `minecraft:lava_bucket`），退还空容器 |
| `tconstruct.smelt(pos, item, [{count}])` | 将可熔炼物品投入冶炼炉空闲槽位（每槽 1 个） |
| `tconstruct.take_smeltery_items(pos, [{item, count}])` | 从冶炼炉取出未熔炼物品 |
| `tconstruct.select_fluid(pos, fluid, [{to_top}])` | 将指定熔融流体调至炉底排液槽（索引 0；`to_top = true` 则移到顶部） |
| `tconstruct.put_cast(pos, item)` | 向铸造台/盆槽 0 放入铸模或输入物品（同物幂等） |
| `tconstruct.pour(pos, [{fluid, wait_done, stop}])` | 启动/停止浇筑口；可传 `fluid` 先切流体并传 `wait_done = true` 等到冷却完成 |
| `tconstruct.take_casting(pos, [{kind}])` | 取出成品（默认 `kind = "output"` 保留槽 0 铸模；`"cast"` 取铸模；`"all"` 全取） |

| `tconstruct.build_tool(pos, parts)` | 在工具装配台按有效槽位顺序自动装配工具（如青铜镐/手斧） |

## GTNH 2.9.x 实测经验

- **青铜合金并非 1:1 增产**：GTNH 2.9.3 中真实合金配比为 `copper.molten (48 mB) + tin.molten (16 mB) -> bronze.molten (48 mB)`（投料前务必先用 `tconstruct.alloys` 核算）。3 铜 + 1 锡仅产 `432 mB`（不足 504 mB），建议投 6 铜 + 2 锡得到 `864 mB`。
- **铸模过滤精确匹配**：`tconstruct.casting_recipes({cast = "TConstruct:metalPattern@2"})` 已严格按 `@meta` 匹配（不会误匹配 `@20`/`@21`）。
- **`tconstruct.smelt` 返回精简摘要**：查看完整 18 槽、排液口与浇筑口明细请调 `tconstruct.inspect_smeltery`。

## 参数与防超时提醒

- 所有坐标参数必须传单个表 `{x = ..., y = ..., z = ...}`（例如 `minecraft.block({x = 0, y = 4, z = -6})`）。
- 常见金属流体 ID 形如 `iron.molten`、`gold.molten`、`copper.molten`，也支持简写如 `"iron"`、`"gold"`。
- 在 `Lua` 中使用 `minecraft.wait` 等待金属融化时，请将单次 `Lua` 总等待时间控制在 **60–90 秒**以内并返回状态快照，避免触发外部 MCP 客户端约 3 分钟的单次调用硬超时。

## 冶炼炉多流体选择与浇筑标准流程

1. **查炉与防误混**：调用 `tconstruct.scan_smelteries` 找到控制器、焦黑储罐、浇筑口与下方铸造台/铸造盆坐标；混熔多种金属前先用 `tconstruct.alloys` 确认不会意外合成合金（例如金 + 铁不会生成合金；铜 + 锡会合成青铜）。
2. **灌燃料与投料熔炼**：用 `tconstruct.fill_fuel(ctrl, "minecraft:lava_bucket", {count = ...})` 给储罐加注岩浆，再用 `tconstruct.smelt` 投入金属锭/矿石，分批轮询 `tconstruct.inspect_smeltery` 直至 `occupied_slots == 0` 且所需熔融金属量已达标。
3. **放模与显式切流体浇筑**：
   - 用 `tconstruct.put_cast(tablePos, "TConstruct:metalPattern@0")` 放置锭铸模；
   - 先调用 `tconstruct.pour(tablePos, {fluid = "gold.molten", wait_done = true})`（或先 `tconstruct.select_fluid` 确认 `selected_fluid` 再 `pour`）浇筑金锭；
   - 冷却完成后务必用 `tconstruct.take_casting(tablePos, {kind = "output"})` 取走成品，**保留槽 0 铸模不取**；
   - 在同一个铸造台上继续传入 `{fluid = "iron.molten", wait_done = true}` 切换到熔融铁浇筑铁锭并保模取出；
   - 铸造盆（无需铸模）直接 `tconstruct.pour(basinPos, {fluid = "iron.molten", wait_done = true})` 浇筑整块（1296 mB），再用 `tconstruct.take_casting(basinPos, {kind = "output"})` 取走。
4. **安全与余量**：如果铸造口停下但铸造台有残液且 `casting_delay == 0`，说明炉内对应流体余量不足以填满该铸件，请先补充熔炼原料后再继续。

## 早期过渡建议

- 早期采矿优先用**燧石工具头**起步，再过渡到铜、青铜、铁及合金；大面积挖矿用 **锤（Hammer）** 并配合 `tconstruct.inspect_tool` 关注 `durability_remaining`。
- 具体工具部件与强化配方可用 `nei.recipes` / `tconstruct.casting_recipes` / `tconstruct.melting_info` 查询。
