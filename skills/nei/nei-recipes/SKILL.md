---
name: nei-recipes
description: GTNH 1.7.10 NotEnoughItems (NEI) 配方与物品核实工作流，包含 nei.search 获取精确 mod:item:meta 或 fluid:<name>、nei.recipes 查配方、nei.uses 查用途及 nei.info 查说明页。
---

# NEI 配方核实工作流（1.7.10 / GTNH）

GTNH 对大量原版与模组配方做了深度调整，**任何时候规划合成、估算原料、查机器加工路线或矿石副产物，都不要凭记忆猜测，必须通过 NEI 核实**。

> 注意：NEI 运行在主人客户端上；若主人离线、客户端未加载 NEI 或调用超时，函数会直接报错并说明原因。

## 四个核心函数

| 函数 | 作用 |
| :--- | :--- |
| `nei.search(query, [{mod, limit}])` | 按显示名、注册 ID 或模组名搜索 NEI 物品列表（覆盖 GT metadata 变体与 `fluid:<name>`） |
| `nei.recipes(item, [{category}])` | 查询产出该物品或流体的配方，返回分类、催化机器、流体用量与概率（单次最多 40 条） |
| `nei.uses(item, [{category}])` | 查询消耗该物品或流体的用途配方 |
| `nei.info(item)` | 读取 NEI Information 标签页中的说明文本 |

## 推荐调用流程

1. **先搜后查**：不确定精确 1.7.10 ID 时先调用 `nei.search("关键词", {mod = "gregtech", limit = 10})`，直接复用返回项里的 `item` 字段（如 `gregtech:gt.metaitem.01:17032` 或 `fluid:oxygen`）。
2. **用 `category` 缩窄结果**：像铁锭、钢锭、铜锭这类配方极多的物品，传 `{category = "bending"}`、`{category = "macerator"}` 等子串过滤最清晰。
3. **配合 GT 自动化**：从 `nei.recipes` 读取原料、模具/编程电路号与流体用量后，转入 `gt5u-automation` 流程操控对应机器。

## 当前能力边界

- 当前版本暂不从 NEI 读取 **EU/t、电压等级、高炉炉温（K）与加工耗时（ticks/s）** 等机器配方扩展参数；这些数值请不要猜测，可通过实际放入机器后读 `gregtech.machine(pos)` 或询问主人确认。

## 示例

```lua
local hits = nei.search("iron plate", {mod = "gregtech", limit = 10})
if #hits.items > 0 then
  local made = nei.recipes(hits.items[1].item, {category = "bending"})
  print(#made.recipes)
end
```
