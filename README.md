# NumenNH

**NumenNH** 是面向 **Minecraft 1.7.10 — GTNH 2.9.x** 的 AI 智能体同伴模组，基于 [minecraft-numen（言出法随）](https://github.com/Dwinovo/minecraft-numen) 移植并持续适配 GTNH 模组生态。

## 基本信息

| 项目 | 值 |
| :--- | :--- |
| 模组名称 | `NumenNH` |
| Mod ID | `numennh` |
| 目标平台 | Minecraft `1.7.10` / GTNH `2.9.x` |
| 运行环境 | Java `21+`、Forge `10.13.4.1614`、UniMixins |

## 参考项目

本项目参考了以下 2 个开源项目：

1. **[minecraft-numen（言出法随）](https://github.com/Dwinovo/minecraft-numen)**（Dwinovo）：上游核心框架、Lua 沙箱与插件接口、内置工作区 UI 与 MCP Server。
2. **[gtnhrts](https://github.com/2941037313/gtnhrts)**（2941037313）：Minecraft 1.7.10 / GTNH 假人交互与生态适配参考。

## 已适配插件

除内置的 `minecraft` 核心插件外，以下联动插件均在对应模组存在时自动启用，未安装时静默跳过。

| 命名空间 | 目标模组 | 运行侧 | 能力概要 |
| :--- | :--- | :--- | :--- |
| `minecraft` | 原版（内置核心插件） | 双端 | 感知定位、移动建造、容器与工作站交互、生存本能与内置中文技能 |
| `nei` | `NotEnoughItems` | 客户端 | `nei.recipes`、`nei.uses`、`nei.info`、`nei.search` 配方与物品查询 |
| `gregtech` | `gregtech` | 双端 | GT 机器/多方块/蒸汽/矿石状态与扫描、槽位与流体控制、虚拟编程电路、真工具修护与等待完工 |
| `tconstruct` | `TConstruct` | 双端 | 匠魂工具真实耐久与强化详情、冶炼炉燃料/多流体切换/熔炼、铸造台/盆浇筑与工具装配 |
| `cropsnh` | `cropsnh` | 双端 | 作物架与种袋脱敏感知、透镜扫描、单步图鉴、铺架/种植/收获/除草/拔除/施肥除草剂治病 |
| `forestry` | `Forestry` | 双端 | 蜂房/蜂箱/大型蜂巢感知、未分析蜜蜂脱敏、便携分析仪鉴基因、单步蜂种图鉴、放蜂/放框架/收产物 |
| `thaumcraft` | `Thaumcraft` | 双端 | 脱敏感知、透镜扫描、节点充魔、奥术工作台、防 Flux 坩埚、研究台求解与复制、源质蒸馏/管网与注魔祭坛 |

### `minecraft`（内置核心内容插件）

- **Lua 工具 API（21 组）**：
  - 感知与定位：`status`、`scan`、`locate`
  - 移动与作业：`move`、`work`、`build`、`shape`、`fight`、`use`
  - 交互站点：`container`、`furnace`、`enchant`、`anvil`、`trade`、`beacon`、`brewing`
  - 物品与装备：`inv`、`gear`、`creative`
  - 时间与指令：`time`、`command`
- **任务与生存本能**：支持多类长时任务执行以及落水自救、呼吸上浮、遇敌应对与地形脱困本能。
- **寻路与调试**：适配 1.7.10 的寻路实现及客户端路径调试渲染。
- **内置资源**：附带内置 Lua 模块、人设与 12 项面向 1.7.10 / GTNH 的中文技能（含建筑与装饰参考）。

### `nei`（GTNH NEI 联动插件）

- 仅在客户端安装 NEI 时启用，未安装 NEI 时不影响服务端或客户端加载。
- **提供接口**：
  - `nei.recipes`：查询合成与机器配方（支持物品 ID、`mod:item:meta` 与 `fluid:<name>`，返回分类、催化机器、流体用量与产出概率）。
  - `nei.uses`：查询物品或流体作为原料的用途配方。
  - `nei.info`：读取 NEI Information 标签页中的说明文本（自动去除格式代码）。
  - `nei.search`：按显示名、ID 或模组名搜索物品与流体（覆盖 GT metadata 变体及 `fluid:<name>`）。

### `gregtech`（GT5-Unofficial 联动插件）

- **容器与交互增强**：兼容 ModularUI 1/2 界面槽位并遵循容器 Shift-click 优先级（默认避开特殊/充电/电路/输出槽）；`minecraft.put` / `minecraft.take` 支持底层槽位索引与 `mod:item:meta` 匹配；`minecraft.use_block` 支持指定点击面。
- **物品与工具描述**：为 GT 元物品附加可读名称 `gt_name` 与矿辞材料 `gt_material`；读取工具真实耐久与损毁状态、电池/电动工具 EU 与流体容器内容。
- **方块、管道与多方块描述**：`minecraft.block(pos)` 直接暴露 GT 矿石（材质/岩石/小矿/采掘等级）、管道连接以及机器/多方块状态（电压等级、朝向与输出面、运行与进度、EU/蒸汽、蒸汽堵塞提示、虚拟编程电路号、多方块成型、维护问题与停机原因）。
- **提供接口**：`gregtech.machine`、`gregtech.multiblock`、`gregtech.maintain`、`gregtech.put`、`gregtech.take`、`gregtech.take_output`、`gregtech.fill_fluid`、`gregtech.drain_fluid`、`gregtech.set_circuit`、`gregtech.set_auto_output`、`gregtech.use_tool`、`gregtech.wait_idle`、`gregtech.scan_ores`、`gregtech.scan_machines`。

### `tconstruct`（Tinkers' Construct 联动插件）

- **真实耐久与工具详情**：直接读取匠魂工具真实耐久与损毁状态，附带强化等级、采掘等级、挖掘速度、剩余强化槽、弹药与 Flux RF 电量摘要。
- **冶炼与铸造感知**：暴露冶炼炉控制器、铸造台/盆、浇筑口与焦黑储罐的流体、温度与槽位状态。
- **提供接口**：`tconstruct.inspect_tool`、`tconstruct.scan_smelteries`、`tconstruct.inspect_smeltery`、`tconstruct.inspect_casting`、`tconstruct.casting_recipes`、`tconstruct.melting_info`、`tconstruct.alloys`、`tconstruct.fill_fuel`、`tconstruct.smelt`、`tconstruct.take_smeltery_items`、`tconstruct.select_fluid`、`tconstruct.put_cast`、`tconstruct.pour`、`tconstruct.take_casting`、`tconstruct.build_tool`。

### `cropsnh`（CropsNH 联动插件）

- **未分析保护**：未分析种袋与架上作物不暴露品种、Tier、三维属性（`G/Ga/R`）、精确进度或失败条件；按品种种植时跳过未分析种袋，分析作物需携带 `cropsnh:plantLens` 并调用 `cropsnh.scan_lens`。
- **真实工具与防踩踏**：除草需手持铲子，施肥、除草剂与治病真实消耗对应物品与耐久；接近作物架时自动关闭奔跑，`uproot` 可安全拔除作物并保留单架。
- **提供接口**：`cropsnh.inspect`、`cropsnh.scan`、`cropsnh.crop_info`、`cropsnh.search_crops`、`cropsnh.place_sticks`、`cropsnh.plant`、`cropsnh.scan_lens`、`cropsnh.harvest`、`cropsnh.weed`、`cropsnh.uproot`、`cropsnh.apply`。

### `forestry`（ForestryMC 养蜂联动插件）

- **未分析保护**：未分析蜜蜂仅暴露蜂类、主显性物种、`Pristine`/`Ignoble` 与蜂王寿命条，不暴露隐性物种、纯种、世代、染色体或配偶；筛选隐性基因或纯种时跳过未分析蜜蜂。
- **真实工具与耗材**：`forestry.analyze_bee` 需携带 `Forestry:beealyzer` 并消耗蜂蜜滴或甘露（堆叠雄蜂自动拆单只鉴定）。
- **提供接口**：`forestry.inspect_housing`、`forestry.scan_housings`、`forestry.species_info`、`forestry.search_species`、`forestry.list_bees`、`forestry.inspect_bee`、`forestry.analyze_bee`、`forestry.put_bee`、`forestry.put_frame`、`forestry.take_products`。

### `thaumcraft`（Thaumcraft 4 联动插件）

- **视野与脱敏保护**：未扫描物品不暴露要素；未手持魔导透镜且未戴揭示装备时隐藏灵气节点；未戴揭示之护目镜时隐藏节点精确要素、坩埚残留与源质数量；兼容识别 `ThaumicTinkerer` 共享研究书。
- **知识、扫描与基础制作**：`thaumcraft.knowledge`、`thaumcraft.aspect_tree`、`thaumcraft.aspects`、`thaumcraft.recipes`、`thaumcraft.scan_nodes`、`thaumcraft.scan`、`thaumcraft.charge_wand`、`thaumcraft.arcane_workbench`、`thaumcraft.arcane_craft`、`thaumcraft.crucible`、`thaumcraft.crucible_fill_water`、`thaumcraft.crucible_craft`。
- **研究台、源质网络与注魔祭坛**：`thaumcraft.research_table`、`thaumcraft.create_research_note`、`thaumcraft.combine_aspects`、`thaumcraft.research_solve`、`thaumcraft.duplicate_research`、`thaumcraft.essentia_network`、`thaumcraft.essentia_smelt`、`thaumcraft.essentia_transfer`、`thaumcraft.essentia_configure`、`thaumcraft.infusion_altar`、`thaumcraft.pedestal`、`thaumcraft.infusion_start`。

## 内置技能（`skills/`）

所有内置与联动插件技能统一存放在项目根目录 [`skills/`](skills/README.md) 中，全部面向 **Minecraft 1.7.10 / GTNH 2.9.x** 撰写为简体中文。

| 技能名 | 命名空间 | 启用条件 | 功能说明 |
| :--- | :--- | :--- | :--- |
| `survival-basics` | `minecraft` | 始终启用 | 1.7.10 生命/回血、GTNH 食物多样性、环境伤害、光照 ≤ 7 刷怪规则、昼夜与死亡 |
| `mining-and-ores` | `minecraft` | 始终启用 | Y=0～255 高度、GT 3×3 区块大矿脉与小矿指示、早期矿脉层位、工具采掘等级与地下安全 |
| `crafting-and-smelting` | `minecraft` | 始终启用 | 2×2/3×3 合成、GTNH 必查 NEI 原则、GT 工具耗耐久、1.7.10 熔炉与燃料燃值 |
| `farming-and-animals` | `minecraft` | 始终启用 | 1.7.10 耕地/作物与 GTNH 农业扩展、动物繁殖驯服、1.7.10 钓鱼机制 |
| `mobs-and-combat` | `minecraft` | 始终启用 | 无攻击冷却、剑右键格挡、暴击、匠魂武器推荐、生物速查与精英怪应对 |
| `enchanting-and-brewing` | `minecraft` | 始终启用 | 1.7.10 附魔台（无青金石/全额扣级）、铁砧、酿造台（无燃料）与全部药水配方 |
| `the-nether` | `minecraft` | 始终启用 | 下界传送门 8:1 映射、单一 `Hell` 群系、Y≤31 岩浆海、要塞与 GTNH 下界矿物安全 |
| `the-end` | `minecraft` | 始终启用 | 3 座要塞定位（640～1152 格）、末地主岛、无铁笼水晶、末影龙与龙蛋采集 |
| `villagers-and-trading` | `minecraft` | 始终启用 | 1.7.10 固定职业规则、交易刷新、有效木门繁殖、铁傀儡与僵尸村民治愈 |
| `world-atlas` | `minecraft` | 始终启用 | 1.7.10 结构定位（`stronghold`）、10 个群系族标签及常见原版群系规范名 |
| `game-progression` | `minecraft` | 始终启用 | GTNH 2.9.x 真实科技树进度（石器/燧石 → 蒸汽 → LV → MV/HV 及多方块） |
| `building-design` | `minecraft` | 始终启用 | 1.7.10 建筑选址、分区、屋顶与防刷怪照明（附 4 份建筑与装饰参考） |
| `gt5u-automation` | `gregtech` | 安装 GT5u | GT5u 机器状态/槽位/流体/虚拟电路、九宫格真工具交互、矿脉/机器扫描与防爆安全 |
| `tconstruct-guide` | `tconstruct` | 安装匠魂 | `InfiTool` 真实耐久、冶炼炉燃料灌装、多流体选择切换、浇筑、工具装配与保模取件流程 |
| `nei-recipes` | `nei` | 客户端安装 NEI | `nei.search` / `recipes` / `uses` / `info` 配方核实标准工作流 |
| `cropsnh-breeding` | `cropsnh` | 安装 CropsNH | 作物架杂交培育、透镜扫描、防踩踏田地规划、杂草/病害处置与属性提纯 |
| `forestry-beekeeping` | `forestry` | 安装 Forestry | 蜜蜂单步杂交路径拆解、便携分析仪鉴基因、蜂箱报错排查、回交提纯与框架管理 |
| `thaumcraft-basics` | `thaumcraft` | 安装 Thaumcraft | TC4 脱敏感知、透镜扫描、护目镜读数、安全充魔、奥术工作台与防 Flux 坩埚炼金 |
| `thaumcraft-research-and-infusion` | `thaumcraft` | 安装 Thaumcraft | 研究台合成/自动解谜/笔记复制、源质蒸馏与管网配置、注魔稳定度评估与安全注魔 |

## 使用方法

默认按 **`G`** 打开工作区、按住 **`R`** 切换同伴、按 **`Y`** 快捷对话。完整的配置与操作说明见 **[`docs/USAGE.md`](docs/USAGE.md)**：

- [快捷键与指令](docs/USAGE.md#快捷键与指令)（游戏内指令、MCP 令牌管理与对话斜杠指令）
- [配置内置 API](docs/USAGE.md#配置内置-api模型服务商与密钥)（内置服务商、自定义厂家与密钥存储）
- [配置 MCP](docs/USAGE.md#配置-mcp)（外接大脑 MCP Server 与工具扩展 MCP Client）
- [界面与全部可设定项一览](docs/USAGE.md#界面与全部可设定项一览)（附全部设置页面截图）
- [配置文件与目录路径](docs/USAGE.md#配置文件与目录路径)

## 实机测试结果

在 **GTNH 2.9.3** 正式整合包（Minecraft 1.7.10，生存模式、和平超平坦）中，通过 **MCP Server（外接大脑）** 由单模型外部 Agent（中等思考档位）并行驱动 4 名同伴，在零作弊真实玩法下完成了以下 4 项端到端实测：

| 测试任务 | 涉及插件 | 完成内容 | 耗时 | 轮次 | `Lua` 调用 | Token（不含 / 含缓存） | 结果 |
| :--- | :--- | :--- | :---: | :---: | :---: | :---: | :---: |
| **匠魂全青铜镐斧** | `tconstruct`、`minecraft` | 冶炼炉熔炼铜锡合金（3:1 青铜）、选择流体、铸造台浇筑镐头/斧刃/绑定结/手柄×2（保留全部铸模），并在工具装配台组装全青铜镐与全青铜手斧 | `166s` | `10` | `5` | `74.7k / 273.7k` | 通过 |
| **橡胶甘蔗杂交与提纯** | `cropsnh`、`minecraft` | 由热带树苗与甘蔗从零杂交出 `cropsnh:stickyCane`，配合 LV 世界加速器与作物管理器经 9 代单亲本高肥无稀释蛙跳，保株采种获得已分析 `18/17/25` 种袋 ×2 | `778s`* | `20` | `12` | `116.0k / 917.6k` | 通过 |
| **纯种帝王公主蜂培育** | `forestry`、`minecraft` | 双蜂箱配合遗忘/代谢框架与 LV 世界加速器并行育种，便携分析仪消耗蜂蜜滴逐代鉴基因，经 14 代提纯获得已分析纯血统纯种帝王公主蜂（`forestry.speciesImperial`） | `312s` | `14` | `6` | `90.3k / 513.6k` | 通过 |
| **神秘金属端宏伟木法杖** | `thaumcraft`、`gregtech`、`nei`、`minecraft` | 穿戴魔法四件套（-10% Vis 减免）、用 GT HV 卷板机/压模机/车床/磨粉机从纯锭加工零件、研究台现场自动解谜解锁 5 项研究、沸腾坩埚炼制神秘金属、注魔祭坛两次充能杖端，逐级升级并充满 `50/50 Vis` 法杖 | `679s` | `52` | `41` | `280.4k / 3.32M` | 通过 |

- 4 项任务在同一世界四象限中并行独立完成，全程遵循各模组真实生存规则（未分析作物/蜜蜂与未扫描物品严格脱敏、消耗真实材料与耐久、研究台现场解谜、注魔稳定度监测与异常恢复）。
- `*` 橡胶甘蔗育种总耗时 `778s` 中约 `593s`（76%）为游戏内作物自然生长等待时间，实际 AI 决策与工具交互耗时约 `185s`。

## 开发与构建

```bash
# 运行测试并构建发行 JAR
./gradlew check build

# 启动开发客户端
./gradlew runClient21

# 启动开发服务端
./gradlew runServer21
```

## 开源协议

本项目源代码以 [LGPL-3.0](LICENSE)（附 [GPL-3.0](licenses/GPL-3.0.txt)）协议发布，基于 [minecraft-numen](https://github.com/Dwinovo/minecraft-numen)（Copyright (c) Dwinovo）进行 1.7.10 / GTNH 移植与适配；通过 API 使用本项目的独立插件不受此限。

界面图标采用 [Lucide Icons](https://lucide.dev)（ISC），服务商图标来自 [models.dev](https://models.dev)（MIT），完整资源与第三方组件许可详见 [`licenses/ASSETS.txt`](licenses/ASSETS.txt) 与 [`licenses/THIRD-PARTY.txt`](licenses/THIRD-PARTY.txt)。

## 源码结构

- `src/main/java/com/liansishen/numen/`：GTNH 模组入口与 Mixin。
- `src/main/java/com/liansishen/numen/api/`：平台抽象、网络、UI、MCP、数据库与插件框架层。
- `src/main/java/com/liansishen/numen/plugins/`：内置与联动插件（`minecraft/`、`nei/`、`gregtech/`、`tconstruct/`、`cropsnh/`、`forestry/`、`thaumcraft/`）。
- `skills/`：统一管理的 1.7.10 / GTNH 中文技能库（`minecraft/`、`nei/`、`gregtech/`、`tconstruct/`、`cropsnh/`、`forestry/`、`thaumcraft/`）。
- `src/main/resources/`：模组元数据、Mixin 配置、资源文件以及内置 Lua 模块与人设。
- `core/`：平台无关核心子模块。
