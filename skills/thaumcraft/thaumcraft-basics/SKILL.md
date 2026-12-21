---
name: thaumcraft-basics
description: 神秘时代（Thaumcraft 4）Phase 1 指南：脱敏感知、魔导透镜扫描、护目镜读数、灵气节点安全充魔、奥术工作台合成与防 Flux 坩埚炼金。
---

# 神秘时代基础工作流（Thaumcraft 4 — Phase 1）

本技能适用于已安装 **Thaumcraft (`Thaumcraft`)** 联动的 GTNH 1.7.10 环境。

## 视野与脱敏规则

- **未扫描物品**：不会暴露物品要素，必须携带 `Thaumcraft:ItemThaumometer` 并调用 `thaumcraft.scan` 扫描后才会解锁 `tc_aspects` 与研究点数。
- **灵气节点**：空手且无头盔揭示装备时完全隐藏节点；手持魔导透镜可见节点位置与类型；佩戴揭示之护目镜（`Thaumcraft:ItemGoggles`）才可读取精确的节点要素、坩埚残留要素与储罐数量。
- **研究笔记**：TC4 原版已完成研究笔记（`tc_note_complete = true`）不绑定玩家；满足前置条件后手持右键即可学习对应研究。

## 常用接口

| 函数 | 用途 |
| :--- | :--- |
| `thaumcraft.knowledge` | 查看已完成研究、要素研究点数池、Warp 扭曲值与扫描计数 |
| `thaumcraft.aspect_tree` | 查看已发现要素、研究点数与直接父要素合成 |
| `thaumcraft.aspects` | 查看已扫描背包物品的要素（未扫描保持隐藏） |
| `thaumcraft.recipes` | 查询奥术工作台、坩埚与注魔配方及其解锁状态 |
| `thaumcraft.scan_nodes` | 扫描附近灵气节点（受透镜/护目镜视野约束） |
| `thaumcraft.scan` | 持魔导透镜扫描方块/节点、实体或背包物品以获取研究点数 |
| `thaumcraft.charge_wand` | 走近灵气节点给法杖充魔，默认 `min_keep = 1` 防止吸干节点 |
| `thaumcraft.arcane_workbench` | 查看奥术工作台法杖 Vis、3×3 槽位与匹配配方 |
| `thaumcraft.arcane_craft` | 真实摆放材料并借用法杖扣 Vis 执行奥术工作台合成 |
| `thaumcraft.crucible` | 查看坩埚水量、热源、沸腾状态及（戴护目镜时）溶解要素 |
| `thaumcraft.crucible_fill_water` | 使用真实水容器（如水桶）灌水并退还空容器 |
| `thaumcraft.crucible_craft` | 执行防溢锅、防 Flux 残留的真实坩埚炼金 |

## 标准操作顺序

1. **扫描攒点数**：携带 `Thaumcraft:ItemThaumometer`，先用 `thaumcraft.scan` 扫描身边基础方块、物品或节点；复合要素需先发现其子要素。
2. **魔法装备与 Vis 核算**：穿戴揭示之护目镜（5%）+ 魔法袍胸（2%）+ 腿（2%）+ 靴（1%）可提供合计 **10% Vis 减免**（把基础 110% 消耗降至 100%）。从头制作多级法杖（如 Lv0 → Lv1 → 神秘金属端宏伟木）前务必先核算全部 6 系 Vis 总耗，确保节点容量充足。
3. **动态法杖配方查询**：`thaumcraft.recipes` 无法查出动态合成法杖（`Thaumcraft:WandCasting@<meta>`）配方；请改用 **`nei.recipes("Thaumcraft:WandCasting@<meta>")`** 读取精确 3×3 槽位布局。
4. **安全充魔与法杖选择**：`thaumcraft.charge_wand` 和 `thaumcraft.arcane_craft` 的 `wand` 参数均支持 `"Thaumcraft:WandCasting@<meta>"` 字符串或 `minecraft.items()` 的 `Stack` 对象（背包有多根法杖时可精确指定），默认 `min_keep = 1`（建议设 `5`）保护节点不枯竭。
5. **奥术工作台**：先用 `thaumcraft.recipes`（或动态法杖用 `nei.recipes`）核对配方与解锁状态，再调用 `thaumcraft.arcane_craft` 传入 `grid`（键为 `"0"` 到 `"8"` 字符串）真实消耗 Vis 与材料。
6. **坩埚炼金（防 Flux）**：确保坩埚下方有热源（岩浆/火焰/闪耀之光），先调用 `thaumcraft.crucible_fill_water` 灌水，等待沸腾（`heat >= 151`）后再用 `thaumcraft.crucible_craft` 指定投入源质物品、触媒与 `max_flux` 上限。若预估溢锅（`> 100` 源质）或残留超出 `max_flux`，工具会拒绝执行以防止污染环境。
