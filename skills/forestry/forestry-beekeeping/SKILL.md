---
name: forestry-beekeeping
description: ForestryMC 蜜蜂杂交、基因分析、提纯与蜂箱自动化作业规范（GTNH 2.9.x）。给定目标蜂种或基因及基础蜜蜂与材料时，按单步图鉴拆解路径、合规使用便携分析仪与蜂蜜滴并安全管理蜂箱与框架。
---

# Forestry 蜜蜂杂交与育种作业指南（GTNH 2.9.x）

本技能适用于安装了 `Forestry`（兼容通过 `IBeeRoot` 注册的 GTBees / ExtraBees / MagicBees 等扩展蜂种）的环境。在用户给定**目标蜂种（或目标基因）**与**基础蜜蜂、蜂箱、框架、便携分析仪与蜂蜜滴**时，按以下流程自动推进。

## 一、核心原则与工具耗材

1. **严守未分析机制**：未分析的蜜蜂仅能看到蜂类（`drone`/`princess`/`queen`）、裸眼主显性品种、`Pristine`/`Ignoble`（公主/蜂王）及蜂王剩余寿命条。不要猜隐性基因或配偶基因。
2. **便携分析仪真实耗材**：调用 `forestry.analyze_bee` 必须背包携带 `Forestry:beealyzer` 与 `Forestry:honeyDrop` 或 `Forestry:honeydew`，每鉴定 1 只未分析蜜蜂消耗 1 滴（堆叠雄蜂会自动拆为单只鉴定）。优先只分析**公主蜂**和**用于回交/提纯的候选雄蜂**以节省蜂蜜滴。
3. **单步图鉴拆解**：没有内置全局杂交树。先对目标蜂种调用 `forestry.species_info`，查看 `direct_mutations_to`（直接亲本组合与基础概率、特殊条件 `special_conditions`），若缺失某亲本再逐层向上查询直到与手头基础蜂种接通。可结合 `forestry.search_species` 按名/产物反查所需蜂种。
4. **保住纯净血统（Pristine）**：野生蜂巢用 `Forestry:scoop` 采集的公主蜂通常是 `pristine = true`（自然血统，可无限繁殖）；`pristine = false`（Ignoble）有概率绝种，仅用于临时过渡或产物消耗，重要杂交线务必使用 `Pristine` 公主。

## 二、蜂房类型选择

1. **蜂箱（`Apiary`）**：支持 3 个框架槽（`forestry.put_frame`），**允许发生物种突变**，是杂交培育主力。
2. **蜂房（`Bee House`）**：无框架槽、**禁止突变**（`mutationModifier = 0`），但寿命/速度平稳且不会意外偏种，适合纯种量产与无变异回交稳态。
3. **大型蜂巢（`Alveary`）**：多方块成型（`assembled = true`）后方可操作，无原生框架槽但可扩展气候与突变控制器。

## 三、标准育种循环

1. **规划与查询**
   - 调用 `forestry.search_species` 与 `forestry.species_info` 确认本轮一对亲本、基础突变概率、特殊条件（群系/温度/昼夜/底部方块等）与目标气候。
   - 调用 `forestry.scan_housings` 检查现有蜂箱与槽位状态。
2. **检查并准备材料**
   - 确认携带 `Forestry:beealyzer`、足量 `Forestry:honeyDrop`/`Forestry:honeydew`、目标公主蜂、雄蜂，以及必要框架（`Forestry:frameUntreated` / `frameImpregnated` / `frameProven`）。
   - 若缺目标亲本且附近有野生蜂巢，可提醒主人或持 `Forestry:scoop` 采集对应群系蜂巢。
3. **快捷开箱：放蜂与装框架**
   - 将蜂箱摆放在露天平地（正上方无遮挡避免 `noSky`），并在周围摆放匹配 `flower_type` 的花朵（避免 `noFlower`）。
   - 先调用 `forestry.list_bees` 读取背包精确槽位（0–35），再用 `forestry.put_bee(pos, {role = "princess", slot = ...})` / `forestry.put_bee(pos, {role = "drone", slot = ...})` 快速放入公主蜂（槽 0）与雄蜂（槽 1）。
   - 在 `Apiary` 中可通过 `forestry.put_frame(pos, {count = 3})` 一次性装满空框架槽以加速周期或提高突变率。
4. **排查停工报错与防超时轮询**
   - 在 `Lua` 中使用 `minecraft.wait` 轮询蜂箱进度时，将单次 `Lua` 总等待时间控制在 **60–90 秒**以内并返回状态，避免触及外部 MCP 客户端约 3 分钟的单次调用硬超时。
   - 定期调用 `forestry.inspect_housing(pos)` 或 `forestry.scan_housings({filter = "error"})`，按报错逐项修复：
     - `noFlower`：在蜂箱周围放置对应 `flower_type` 的花朵/植物（如原版花、仙人掌、蘑菇、藤蔓等）。
     - `noSky`：清除蜂箱正上方遮挡天空的方块（或改用具备 `cave_dwelling` 基因的蜜蜂）。
     - `isRaining`：雨天暂停，等待天晴、遮棚配合 `cave_dwelling`，或培育 `tolerant_flyer` 基因。
     - `notDay` / `notNight`：`nocturnal = false` 的蜜蜂遇黑夜报 `notDay` 暂停属正常机制，保持 60–90 秒轮询节拍等待次日自动复工（或培育 `nocturnal` 基因）。
     - `tooHot` / `tooCold` / `tooHumid` / `tooArid`：迁移至匹配温湿度群系、拓展 `temperature_tolerance`/`humidity_tolerance`，或使用大型蜂巢调温湿。
     - `noSpace`：立刻调用 `forestry.take_products(pos, {kind = "all"})` 清空产物槽（槽 2–8）。
5. **收货与迭代筛选**
   - 定期调用 `forestry.list_bees` 按真实背包槽位筛选公主蜂、雄蜂与未分析个体，避免直接猜测槽位编号。
   - 周期结束后用 `forestry.take_products(pos, {kind = "all"})` 取出新公主蜂、雄蜂与蜂脾。
   - **及时归档副产物与控制背包膨胀**：杂交阶段如果同时安装了加速框架组合（如 `1×MagicBees:frameOblivion + 2×MagicBees:frameMetabolic`，注意每箱每代各耗 1 耐久并及时补换），产出雄蜂较多时应及时把低阶/歪基因雄蜂存入备用箱子，只留主线亲本与候选种在背包。
   - **`forestry.species_info` 限制突变数量**：默认每方向最多返回前 15 条突变（附 `total_mutations_to`/`total_mutations_from`）；需要更多时显式传 `{mutation_limit = 50}`。
   - 调用 `forestry.analyze_bee` 鉴定新产公主蜂和精选雄蜂：
     - **杂交阶段**：只要显性或隐性中出现了目标物种基因（哪怕是混血 `A/B`），即保留该公主蜂，并优先搭配含目标基因最多的雄蜂继续回交洗纯（Pure-breeding）。
     - **提纯阶段**：连续与同目标物种纯种雄蜂（`pure_species == true`）交配，直至公主蜂的 `species_id` 与 `secondary_species_id` 均为目标蜂种且关键性状（`speed`、`fertility`、`nocturnal`、`tolerant_flyer`、`cave_dwelling`、`temperature_tolerance`、`humidity_tolerance`）达标。
     - 若需长期稳定量产纯种产物，可把提纯好的蜂对转入 `Bee House` 或无变异环境。
   - 及时用 `forestry.take_products(pos, {kind = "frame"})` 回收或补充耗尽的框架。

## 四、推荐脚本模板

```lua
-- 1. 查单步亲本
local target = forestry.species_info("forestry.speciesCommon")
for _, m in ipairs(target.direct_mutations_to) do
  print(m.parent1_name, "+", m.parent2_name, "->", m.base_chance .. "%")
end

-- 2. 扫描有产物的蜂箱并自动收货
local scan = forestry.scan_housings({radius = 24, filter = "has_products"})
for _, h in ipairs(scan.housings) do
  forestry.take_products(h.pos, {kind = "all"})
end

-- 3. 排查停工报错
local errs = forestry.scan_housings({radius = 24, filter = "error"})
for _, h in ipairs(errs.housings) do
  for _, e in ipairs(h.errors) do
    print(h.pos.x, h.pos.y, h.pos.z, e.code, e.description)
  end
end
```
