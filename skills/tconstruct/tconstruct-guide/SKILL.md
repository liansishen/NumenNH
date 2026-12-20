---
name: tconstruct-guide
description: 匠魂（Tinkers' Construct）工具真实耐久（InfiTool）读取、tconstruct.inspect_tool 检测、损毁与修复机制、早期工匠台过渡、以及冶炼炉与铸造台/盆状态解读。
---

# 匠魂工具与冶炼炉指南（Tinkers' Construct）

本技能适用于已安装 **Tinkers' Construct (`TConstruct`)** 联动的 GTNH 1.7.10 环境。

## 真实耐久读取

- 匠魂工具将真实耐久保存在物品 NBT 的 `InfiTool` 中（并非原版 `0～100` 的归一化耐久条）。
- 本联动自动接管耐久查询，`minecraft.items()` 与 `<inventory>` 中直接显示准确的：
  - `durability_used`（已消耗）
  - `durability_max`（最大耐久）
  - `durability_remaining`（剩余耐久）
  - `broken`（是否损毁）
- 同时工具条目会附带摘要字段：`tinker_unbreakable`（强化 X 不毁）、`tinker_harvest_level`、`tinker_mining_speed`、`tinker_modifiers_left`、`tinker_ammo`、`tinker_energy` / `tinker_energy_max`。

## 工具详查：`tconstruct.inspect_tool([item])`

- 不传参数时默认检查主手工具，返回完整属性：真实耐久、损毁/不毁标记、强化等级、采掘等级、挖掘速度、攻击伤害、部件材质、已装强化词条、弹药与 Flux RF 电量。
- **损毁与修复**：匠魂工具耐久耗尽时会变成 `broken = true` 而不会彻底消失；使用对应工具头材质在**工具装配台（Tool Station / Forge）**即可修复，无需重做整把工具。

## 早期过渡建议

- GTNH 早期采矿优先用**燧石工具头**起步，再通过采掘升级或更换部件过渡到铜、青铜、铁及更高等级合金。
- 大面积挖矿可使用 **锤（Hammer）**（3×3 挖掘，注意 GTNH 采掘等级与耐久），用 `tconstruct.inspect_tool` 时刻留意 `durability_remaining`，避免半途损坏。
- 常见强化方向：红石（加速挖掘）、青金石（时运/抢夺）、石英（加攻击）、苔藓（缓慢自动修复）、黑曜石强化板（提升耐久/不毁）。具体强化配方与前置请用 `nei.recipes` 查询。

## 冶炼炉与铸造状态解读

调用 `minecraft.block(pos)` 可直接读取匠魂多方块状态：

- **冶炼炉控制器**：`smeltery_valid`（是否成型）、`smeltery_temp`（炉温）、`smeltery_layers`（内部层数）、`smeltery_fuel_mb` / `smeltery_fuel_capacity_mb`（燃料液量/容量）、`smeltery_liquid_mb` / `smeltery_liquid_capacity_mb`（熔融金属总量/容量）、`smeltery_molten`（当前熔融金属清单）。
- **铸造台 / 铸造盆**：`casting_fluid`（当前流体）、`casting_delay` / `casting_max_delay`（冷却进度）。
