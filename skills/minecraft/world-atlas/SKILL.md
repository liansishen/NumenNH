---
name: world-atlas
description: Minecraft 1.7.10 世界结构与生物群系定位图鉴，列出 minecraft.find_structure 与 minecraft.find_biome 在当前 1.7.10 适配器上真实支持的 ID、全部 10 个群系族标签及常见原版群系名。
---

# 世界图鉴与定位（1.7.10）

本文档严格对应当前 1.7.10 适配器的真实定位能力。请勿传入高版本才存在的结构或群系 ID。

## 结构定位：`minecraft.find_structure`

当前 1.7.10 适配器**仅原生支持**以下结构 ID：

| 结构 ID | 说明 |
| :--- | :--- |
| `minecraft:stronghold` | 要塞（末地传送门房间与图书馆）。1.7.10 主世界共 3 座，位于距原点约 640～1152 格的环带内 |

- 传入其他结构（如村庄、沙漠神殿、丛林神庙、女巫小屋、废弃矿井、下界要塞）会直接返回 `UNSUPPORTED`。
- 寻找村庄、神殿、矿井或下界要塞时，请改为先用 `minecraft.find_biome` 定位适合的生物群系，或实地探索并用 `minecraft.find_blocks` 检索特征方块（如村庄圆石路/原木、神庙砂岩/苔石、要塞地狱砖）。

## 生物群系定位：`minecraft.find_biome`

`minecraft.find_biome` 在当前维度内按 64 格步长分片采样（最多约 6400 格），**不加载新区块**；返回的坐标误差约 ±64 格，到达后请用 `minecraft.find_blocks` 或 `minecraft.entities` 确认。

### 支持的全部 10 个群系族标签

| 标签 | 匹配规则（1.7.10 `BiomeGenBase` 规范名） |
| :--- | :--- |
| `#minecraft:is_forest` | 名称含 `forest` 或 `taiga` |
| `#minecraft:is_ocean` | 名称含 `ocean` |
| `#minecraft:is_mountain` | 名称含 `hill` 或 `mountain` |
| `#minecraft:is_hill` | 名称含 `hill` 或 `mountain` |
| `#minecraft:is_jungle` | 名称含 `jungle` |
| `#minecraft:is_badlands` | 名称含 `mesa` |
| `#minecraft:is_river` | 名称含 `river` |
| `#minecraft:is_beach` | 名称含 `beach` |
| `#minecraft:is_nether` | 名称含 `hell` |
| `#minecraft:is_end` | 名称含 `sky` |

### 常见 1.7.10 原版群系规范名

传入时可带 `minecraft:` 前缀（空格转为下划线 `_`，小写）：

| 类别 | 规范名（`minecraft:<name>`） | 特点与常见资源 |
| :--- | :--- | :--- |
| 平原与草原 | `plains`、`sunflower_plains`、`savanna`、`savanna_plateau` | 平坦适合建厂与寻村；金合欢木材、马群 |
| 森林 | `forest`、`flower_forest`、`birch_forest`、`roofed_forest` | 橡木、白桦、深色橡木、巨型蘑菇 |
| 针叶林与雪地 | `taiga`、`cold_taiga`、`mega_taiga`、`ice_plains`、`ice_plains_spikes` | 云杉、灰化土、狼、冰刺 |
| 沙漠与粘土山 | `desert`、`mesa`、`mesa_plateau`、`mesa_plateau_f` | 沙子、仙人掌、沙漠神殿/村庄、粘土硬化陶 |
| 山脉与丘陵 | `extreme_hills`、`extreme_hills+` | 陡峭山体、高处锡/煤矿脉、绿宝石矿、蠢虫石 |
| 丛林 | `jungle`、`jungle_edge` | 丛林木、可可豆、西瓜、豹猫、丛林神庙 |
| 湿地与水域 | `swampland`、`river`、`frozen_river`、`beach`、`stone_beach`、`cold_beach`、`ocean`、`deep_ocean`、`frozen_ocean` | 黏土、甘蔗、史莱姆（湿地夜间）、女巫小屋、海面 |
| 稀有主世界 | `mushroom_island`、`mushroom_island_shore` | 菌丝、哞菇、自然不刷敌对生物 |
| 下界与末地 | `hell`、`sky` | 分别对应下界单一群系与末地单一群系 |

### GTNH 模组群系提示

- GTNH 整合了 ExtraBiomesXL / Biomes O' Plenty 等模组群系（或特定世界配置下的扩展群系）；若不确定精确英文名，可用 `minecraft.find_biome` 先试上述族标签，或在探索时观察方块与植物。
- 注意：`minecraft.find_biome` 的精确名匹配要求与 1.7.10 内部 `BiomeGenBase.biomeName` 小写下划线化后完全一致。
