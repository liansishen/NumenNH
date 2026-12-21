---
name: cropsnh-breeding
description: CropsNH 2.1.x 作物杂交培育、植物透镜扫描分析、防踩踏田地规划、杂草/生病处置与高属性（G/Ga/R）提纯标准工作流。
---

# CropsNH 作物杂交培育指南

本技能适用于已安装 **CropsNH (`cropsnh`)** 联动的 GTNH 1.7.10 / 2.9.x 环境。当主人给出目标作物（或目标 `G/Ga/R` 属性）与基础材料后，按以下流程推进。

## 核心规则（严守生存机制）

- **绝不透视未分析种袋与作物**：未分析的 `cropsnh:genericSeed` 与架上未分析新苗不会显示品种、Tier、三维属性（Growth / Gain / Resistance）、精确进度与生长缺口；必须携带 **`cropsnh:plantLens`** 调用 `cropsnh.scan_lens(pos)` 扫描分析。
- **低抗性（`Resistance < 10`）防丢种铁律 — 原地无损蛙跳**：强化铲（`cropsnh:reinforcedSpade`）掉种数公式为 `Resistance / 10 + (rand(10) < Resistance % 10 ? 1 : 0)`，`Resistance < 10` 时铲起/拔除有 `(10 - R) × 10%` 概率 0 掉落、直接销毁子代。因此 `Resistance < 10` 阶段绝不把更强子代铲起移栽，应采用 **2×2（3 成熟亲本 + 1 双杂交架）原地蛙跳**：保留新长出的更强子代原地长熟，仅 `cropsnh.uproot` 淘汰 2×2 中**最弱**的旧亲本并升回双架继续繁殖（新双架永远正交邻接 2 株成熟强亲本，拓扑闭合且零丢种）。
- **手动施肥上限 `100` 与高档纯正向提纯门槛 `101`**：手动施肥（`cropsnh.apply(..., "fertilizer")`）上限为 `100`，仅触发中档变异表（单亲本扩散固定 `[0]`，多亲本繁殖 `[-2, -1, 0, 1, 2]` 期望为 `0`）；要激活高档纯正向变异表 `[0, 0, 0, 1, 2, 3, 4]` 并拉满 `growth_rate`，需配合 `Crop Manager`（作物管理器）等自动化设施将亲本肥力维持在 `>= 101`（最高 `200`）并同步补水（最高 `200`）。育种期间确认 `Crop Manager` 已关闭自动收割。高肥（`>= 101`）下 `High Fertilizer Spreading Stat Variations` 同样为 `[0, 0, 0, 1, 2, 3, 4]`，因此提纯时优先采用**单株最强成熟亲本 + 1~2 格相邻双杂交架做乒乓蛙跳**（绝不让弱亲本紧贴双杂交架拉低平均值）以实现无稀释纯正向推进；仅在手肥（`50–100`，单亲本扩散固定 `[0]`）阶段才需要多亲本繁殖。
- **单次 `Lua` 轮询优化**：每个 `minecraft.wait(2)` 周期只调 **1 次** `cropsnh.scan({radius = 8})` 并在本地 Lua 表缓存状态；`cropsnh.plant` 必须传选项表（如 `{crop = "cropsnh:stickyCane", prefer = "best"}` 或 `{item = stack}`），不要把 `Stack` 直接作为第二位置参数传入。
- **达标安全采种**：目标高属性植株成熟且 `Resistance >= 10`（100% 必掉种）时，使用 `cropsnh.harvest(pos)`（强化铲右键）保株采种并拾取复核背包内已分析种袋的三维。
- **背包未分析种袋分析法**：`cropsnh.plant(pos, {crop = ...})` 会跳过未分析通用种袋，不会侧信道猜品种。要鉴定背包里的未分析种袋，先用 `cropsnh.plant(pos, {unanalyzed = true})`（或 `{slot = ...}`）种到空单架上，再调用 `cropsnh.scan_lens(pos)`。
- **必备工具与耗材**：
  - 铺单架/双杂交架：`cropsnh:cropSticks`（单架 1 个，双杂交架 2 个，空单架升级双架 1 个）
  - 分析作物：`cropsnh:plantLens`（不耗耐久）
  - 除草与高效采种：`cropsnh:reinforcedSpade`（强化铲，优先，按 `Resistance` 多产种子）或 `cropsnh:spade`
  - 防杂草：`cropsnh:weedEX`（消耗耐久）
  - 治病：`cropsnh:plantCure`（消耗耐久并顺带补 25 肥）
  - 肥料：`cropsnh:fertilizer`（+100）、林业复合/生物肥或骨粉（最大仅填到 30）

## 常用函数速查

| 函数 | 用途 |
| :--- | :--- |
| `cropsnh.search_crops(query, [{limit, tier}])` | 按 ID、名称、替代种子或产物搜索公开作物品种 |
| `cropsnh.crop_info(query)` | 查询单个品种的土壤、副土壤（`y-2`）、光照、喜好群系、替代种子、掉落表及单步直接杂交配方/突变池（无杂交树算法） |
| `cropsnh.scan([{radius, filter}])` | 扫描已加载区块内的作物架汇总计数与状态列表（`filter`: `all`、`unanalyzed`、`weeds`、`mature`、`sick`、`empty`、`cross`、`crop`） |
| `cropsnh.inspect(pos)` | 查看单格作物架状态（未分析时自动脱敏，仅返回 `needs_lens = true` 等可见信息） |
| `cropsnh.place_sticks(pos, [{cross}])` | 在合法土壤上方铺单架，或用 `{cross = true}` 铺/升级双杂交架 |
| `cropsnh.plant(pos, [{item, crop, slot, unanalyzed, prefer}])` | 在空单架种植种子（按 `crop` 筛选只匹配已分析或替代种子；`prefer`: `best`/`worst`/`any`） |
| `cropsnh.scan_lens(pos)` | 手持 `cropsnh:plantLens` 扫描作物架并分析，返回透镜提示文本与完整属性 |
| `cropsnh.harvest(pos, [{use_spade}])` | 收获成熟作物（默认优先用强化铲/铲子采种；无铲自动切空手避免误触发） |
| `cropsnh.weed(pos)` | 手持铲子清除杂草，保留作物架 |
| `cropsnh.uproot(pos, [{use_spade}])` | 安全左键拔除作物或降级双杂交架，保留单作物架方块 |
| `cropsnh.apply(pos, kind, [{item, times}])` | 施用 `fertilizer`、`weed_ex` 或 `cure`（`times` 1～10，真实消耗物品/耐久） |

- **参数与字段速查提示**：
  - 所有坐标参数均须传单个表 `{x = ..., y = ..., z = ...}`（例如 `minecraft.block({x = 1, y = 4, z = 1})`），不要拆成 3 个数字参数。
  - `cropsnh.place_sticks(pos, {cross = true})` 的第二个参数是选项表，不要传布尔值 `true`。
  - `cropsnh.crop_info` 的 `direct_mutations_to` 条目包含 `parents` 与 `output` 字段。

## 给定目标与材料后的标准培育流程

1. **图鉴与条件核对**：
   - 先调用 `cropsnh.search_crops` 与 `cropsnh.crop_info` 确认目标作物及亲本的土壤（`soils`）、副土壤（`sub_soils`，位于 `y-2`）、生长需求（`growth_requirements`）、喜好群系与替代种子（如小麦种子、胡萝卜可直接种）。
   - 查看 `direct_mutations_to` 确认该步杂交是否标有 `machine_only = true`（仅限 Crop Breeder 机器合成，架上无法杂交）。
   - 不做多步杂交树反推，按主人提供的亲本材料或单步 NEI 配方逐级推进。
2. **田地规划、照明与防踩踏**：
   - 推荐棋盘式布局：水源居中，周围湿润耕地按“亲本—双杂交架—亲本”交替布置，外围保留石块/台阶走道。
   - **夜间照明 ≥ 9**：常规作物要求光照 ≥ 9（`Needs a light level of 9 or higher`）；在多人或同伴无法单独跳夜的世界中，应在田边插上火把（`minecraft:torch`）保证昼夜连续生长。
   - **严禁在作物架上奔跑或从高处跳落**（会踩踏破坏作物架并把耕地踩回泥土）；若目标作物需要副土壤，先在 `y-2` 预埋对应方块。
3. **铺架、种亲本与高肥防护**：
   - 调用 `cropsnh.place_sticks` 铺设亲本单架并用 `cropsnh.plant` 种下亲本。
   - 对 **Tier 5 及以上**作物及参与杂交的亲本，按需定期调用 `cropsnh.apply(p, "fertilizer", {times = 1})` 补充营养（人工施肥上限 100；缺营养会生病，且维持高肥力可加快 `growth_rate` 并提高杂交属性正变异期望）。
   - 在相邻亲本中间调用 `cropsnh.place_sticks(crossPos, {cross = true})` 铺设双杂交架，并喷洒 `cropsnh.apply(crossPos, "weed_ex", {times = 2})` 防止空架长出杂草。
4. **巡田监控循环（防超时节拍）**：
   - 定期调用 `cropsnh.scan({radius = 12})` 检查汇总计数；在 `Lua` 内使用 `minecraft.wait` 轮询时，将单次 `Lua` 的总等待时间控制在 **60–90 秒**以内并返回当前快照，避免触及外部 MCP 客户端约 3 分钟的单次调用硬超时。
   - `weed_count > 0`：立即对 `filter = "weeds"` 格调用 `cropsnh.weed(pos)` 除草（防止蔓延和传染病害）。
   - `sick_count > 0`：立即对 `filter = "sick"` 格调用 `cropsnh.apply(pos, "cure")` 治病并补肥。
   - `unanalyzed_count > 0`：对每个 `needs_lens == true` 的新苗立即调用 `cropsnh.scan_lens(pos)` 鉴定品种与 `G/Ga/R`。
5. **筛选、扩繁与保种**：
   - **命中目标品种或属性更高的新苗**：保留并继续培育；当 `Resistance < 10` 时切忌铲起移栽，应在 2×2 格子中让更强子代原地长熟，再淘汰最弱旧亲本并升回双架做**原地无损蛙跳**。
   - **达标安全采种**：当目标高属性植株成熟且 `Resistance >= 10`（100% 必掉种）时，用 `cropsnh.harvest(pos)`（强化铲右键）保株采种并拾取复核背包内已分析种袋的三维。
   - **杂出无用或低属性新苗**：确认不会误拔唯一亲本后，调用 `cropsnh.uproot(pos)` 拔除（保留单架），再 `cropsnh.place_sticks(pos, {cross = true})` 升回双架并按需补喷 `weed_ex` 继续杂交。
6. **提纯与杂草安全**：
   - 手动施肥上限为 `100`（中档变异表单亲本 `[0]`、多亲本 `[-2,-1,0,1,2]` 期望为 `0`）；提纯高属性时应配合 `Crop Manager` 等自动化设施将亲本肥力维持在 `>= 101`（最高 `200`，并关闭自动收割）以激活高档纯正向变异表 `[0, 0, 0, 1, 2, 3, 4]`。高肥下建议**单株最强成熟亲本 + 1~2 格相邻双杂交架做无稀释乒乓蛙跳**（不放弱亲本拉低平均值）；手肥阶段才需保持双杂交架周围至少有 2 株成熟亲本。
   - 注意品种的 `starts_spreading_weeds_at` 阈值：一般 `Growth` 过高（例如超过 23）会主动向相邻格子扩散杂草，建议将 `Growth` 控制在安全范围以内（或持续维持 `weed_ex` 与高 `Resistance`）。
   - 若某格作物长时间未成长，查看 `cropsnh.inspect(pos)` 的 `failed_requirements`、`water`、`fertilizer`、`light_level`、`can_see_sky` 与 `soil_block` / `sub_soil_block` 逐项排查。

## 常用 minecraft 辅助函数速查

- `minecraft.self()`：查询自身坐标与基础状态（无 `minecraft.pos`）。
- `minecraft.items()`：读取背包完整物品与已分析种袋三维属性（无 `minecraft.inventory`）。
- `minecraft.count(item)`：查询耗材余量（如 `cropsnh:cropSticks`）。
- `minecraft.take(pos, item, count)`：从箱子补取作物架或耗材（无 `minecraft.open` / `minecraft.container`）。
- `minecraft.entities("item", {radius = 8})` 配合 `minecraft.walk(item.pos)`：拾取地面掉落的种袋与产物（无 `minecraft.pickup`）。
