---
name: thaumcraft-research-and-infusion
description: 神秘时代（Thaumcraft 4）Phase 2 指南：研究台要素合成与自动解谜、完成态笔记复制与交付玩家、源质蒸馏与管网配置、注魔祭坛稳定度评估与安全注魔。
---

# 神秘时代进阶工作流（Thaumcraft 4 — Phase 2）

本技能适用于已安装 **Thaumcraft (`Thaumcraft`)** 联动的 GTNH 1.7.10 环境，衔接 `thaumcraft-basics`。

## 核心接口

| 函数 | 用途 |
| :--- | :--- |
| `thaumcraft.research_table` | 查看研究台文具墨量、当前笔记进度/复制次数、奖励要素与六角网格 |
| `thaumcraft.create_research_note` | 消耗纸与文具墨量创建前置已满足的研究笔记（未完成态） |
| `thaumcraft.combine_aspects` | 在研究台消耗真实研究点数（或奖励要素）合成复合要素 |
| `thaumcraft.research_solve` | 自动求解（`auto_solve = true`）或手动落子解开研究笔记六角拼图 |
| `thaumcraft.duplicate_research` | 使用真实纸与墨囊（`minecraft:dye@0`）复制完成态研究笔记（damage 64） |
| `thaumcraft.essentia_network` | 扫描附近炼金炉、蒸馏器、罐子/虚空罐、源质储罐与管道（精确数量需护目镜） |
| `thaumcraft.essentia_smelt` | 向炼金炉投递含要素物品与燃料启动源质蒸馏 |
| `thaumcraft.essentia_transfer` | 用真实玻璃药瓶（每瓶 8 点源质）从蒸馏器/罐子/储罐抽液或向罐子/储罐灌液 |
| `thaumcraft.essentia_configure` | 开关阀门管道、给源质罐贴/撕标签以及用样本给过滤管道设定筛选要素 |
| `thaumcraft.infusion_altar` | 评估注魔祭坛结构、对称度、稳定物配对、不对称位置、匹配配方与附近源质（护目镜） |
| `thaumcraft.pedestal` | 在奥术基座上摆放 1 件物品（`put`）或取回物品（`take`） |
| `thaumcraft.infusion_start` | 持真实法杖激活矩阵、校验稳定度上限与源质充足后启动注魔并可等待完成 |

## 工作流一：研究台解谜与笔记交付玩家

1. 先用 `thaumcraft.knowledge` 与 `thaumcraft.aspect_tree` 确认前置研究、已发现要素与研究点数池。
2. 若缺少所需复合要素点数，用 `thaumcraft.combine_aspects(tablePos, a1, a2, {count = n})` 合成。
3. 调用 `thaumcraft.create_research_note(researchKey)` 制作未完成研究笔记（需要 `minecraft:paper` 与有墨文具）。
4. 调用 `thaumcraft.research_solve(tablePos, {auto_solve = true, take_note = true})`；求解器使用 A* 与要素图解耦回退，可自动解决多锚点长链（如 `CAP_thaumium`），仅使用已发现要素和真实点数（及书架/水晶簇奖励要素）。若提示缺少锚点要素或点数不足，先去扫描或合成对应要素。
5. 若要给玩家使用，可调用 `thaumcraft.duplicate_research(tablePos, {take_note = true})` 复制完成态研究笔记（`damage 64`，在 GTNH Salis-Arcana 下免消耗研究点数，仅真实消耗纸与墨囊）；**自己或玩家满足前置条件后手持完成态笔记右键即可直接解锁**。若服内装有 Thaumic Tinkerer，也可用知识共享之书右键同步研究。

## 工作流二：源质蒸馏与管网配置

1. **先戴护目镜**：未佩戴 `Thaumcraft:ItemGoggles` 时 `thaumcraft.essentia_network` 会隐藏炼金炉、蒸馏器、源质罐和储罐中的精确要素数量。
2. 调用 `thaumcraft.essentia_smelt(furnacePos, {item = ..., fuel = ..., count = n, fuel_count = m})` 投料蒸馏。
3. 携带空药瓶（`Thaumcraft:ItemEssence@0`）调用 `thaumcraft.essentia_transfer(srcPos, "fill_phial", {aspect = "...", count = n})` 抽液，或携带满药瓶调用 `"empty_phial"` 灌入目标罐/储罐。
4. 使用 `thaumcraft.essentia_configure`：
   - 阀门：`toggle_valve` / `open_valve` / `close_valve`
   - 罐子标签：`set_label`（需真实 `Thaumcraft:ItemResource@13` 标签） / `clear_label`
   - 过滤管：`set_filter`（需携带对应满药瓶或已标记标签作样本） / `clear_filter`

## 工作流三：注魔祭坛稳定度评估与安全注魔

1. 戴好护目镜并调用 `thaumcraft.infusion_altar(matrixPos)`，重点检查 `valid_location`、`symmetry`、`stabilizer_pairs` 与 `asymmetric_positions`。
2. 保证所有外围基座、基座上的材料以及头颅/蜡烛等稳定物围绕 `(x, z)` 中心严格对称；先移走或补齐 `asymmetric_positions` 中列出的单边方块。
3. 用 `thaumcraft.pedestal(pedPos, "put", {item = ...})` 摆放中心物品与外围原料。
4. 再次调用 `thaumcraft.infusion_altar(matrixPos)` 核对 `matched_recipe`、`unlocked`、`effective_instability` 与 `missing_essentia`。
5. 调用 `thaumcraft.infusion_start(matrixPos, {max_instability = 5, wait_done = true, timeout_seconds = 120})`；工具会自动用真实法杖激活矩阵、拦截超稳定度或源质不足的注魔并等待完成。结束后用 `thaumcraft.pedestal(centerPedPos, "take")` 取回成品。
