# NumenNH

**NumenNH** 是面向 **Minecraft 1.7.10 — GTNH 2.9.x** 的 AI 智能体同伴模组，基于 [minecraft-numen（言出法随）](https://github.com/Dwinovo/minecraft-numen) 移植的非官方 1.7.10 / GTNH 社区版本，并结合 GTNH 模组生态持续适配各类联动插件。

## 基本信息

| 项目 | 值 |
| :--- | :--- |
| 模组名称 | `NumenNH` |
| Mod ID | `numennh` |
| Group | `com.liansishen.numen` |
| 目标平台 | Minecraft `1.7.10` / GTNH `2.9.x` |
| 运行环境 | Java `21`、Forge `10.13.4.1614`、UniMixins |

## 参考项目

本项目参考了以下 2 个开源项目：

1. **[minecraft-numen（言出法随）](https://github.com/Dwinovo/minecraft-numen)**（Dwinovo）：上游核心框架、平台无关 `core/` 子模块、Lua 沙箱与插件接口、内置工作区 UI 与 MCP Server。
2. **[gtnhrts](https://github.com/2941037313/gtnhrts)**（2941037313）：Minecraft 1.7.10 / GTNH 假人交互与生态适配参考。

## 已适配插件

| 命名空间 | 目标模组 | 运行侧 | 状态 | 能力概要 |
| :--- | :--- | :--- | :--- | :--- |
| `minecraft` | 原版（内置核心插件） | 双端 | 已适配 | 21 组 Lua 工具 API、16 类长时任务执行器、4 条生存本能链、1.7.10 寻路与调试渲染、内置 Lua 模块/人设与 12 项中文 1.7.10 技能 |
| `nei` | `NotEnoughItems` | 客户端（按需启用） | 已适配 | `nei.recipes`、`nei.uses`、`nei.info`、`nei.search` 四个查询函数 |
| `gregtech` | `gregtech` | 双端（按需启用） | 已适配 | GT 机器/多方块/蒸汽/矿石状态与扫描、ModularUI 1/2 容器槽位兼容、GT 工具耐久/电量/流体、一键取产物与虚拟编程电路 |
| `tconstruct` | `TConstruct` | 双端（按需启用） | 已适配 | 匠魂工具真实耐久（`InfiTool`）/强化详情、冶炼炉感知与燃料灌装、多流体切换、投料熔炼、铸造台/盆放模、浇筑与保模取件、配方与合金查询 |
| `cropsnh` | `cropsnh` | 双端（按需启用） | 已适配 | CropsNH 作物架与种袋严格脱敏感知、植物透镜扫描、单步图鉴、铺架/种植/收获/除草/拔除/施肥除草剂治病 |
| `forestry` | `Forestry` | 双端（按需启用） | 已适配 | Forestry 蜂房/蜂箱/大型蜂巢感知、未分析蜜蜂严格脱敏、便携分析仪真耗材鉴定、单步蜂种图鉴、放蜂/放框架/收产物 |
| `thaumcraft` | `Thaumcraft` | 双端（按需启用） | 已适配（Phase 1 + Phase 2） | TC4 脱敏感知、透镜扫描、节点充魔、奥术工作台、防 Flux 坩埚、研究台求解与复制、源质蒸馏/管网与注魔祭坛稳定度及安全注魔 |

### `minecraft`（内置核心内容插件）

- **Lua 工具 API（21 组）**：
  - 感知与定位：`status`、`scan`、`locate`
  - 移动与作业：`move`、`work`、`build`、`shape`、`fight`、`use`
  - 交互站点：`container`、`furnace`、`enchant`、`anvil`、`trade`、`beacon`、`brewing`
  - 物品与装备：`inv`、`gear`、`creative`
  - 时间与指令：`time`、`command`
- **任务与本能**：内置 16 类长时任务执行器与 4 条生存本能链（`MLGChain`、`BreathChain`、`MobDefenseChain`、`UnstuckChain`）。
- **寻路与调试**：适配 1.7.10 的寻路实现及客户端路径调试渲染。
- **内置资源**：包含随包分发的 `numen_minecraft/` Lua 模块与人设（persona），以及由根目录 `skills/minecraft/` 统一维护打包的 12 项中文 1.7.10 / GTNH 技能（含 4 份建筑与装饰参考）。

### `nei`（GTNH NEI 联动插件）

- 通过 `Gate#openClientMod("NotEnoughItems", "nei", ...)` 注册，仅在安装 NEI 时于客户端启用。
- **服务端安全隔离**：插件入口不引用任何 `codechicken.nei.*` 或客户端类，未安装 NEI 的环境下不会触发类加载失败。
- **提供接口**：
  - `nei.recipes`：查询合成与机器配方（支持物品 ID、`mod:item:meta` 与 `fluid:<name>`，返回分类、催化机器、流体用量与产出概率，单次最多 40 条）。
  - `nei.uses`：查询物品或流体作为原料的用途配方（参数与上限同 `nei.recipes`）。
  - `nei.info`：读取 NEI Information 标签页中的说明文本（自动去除格式代码）。
  - `nei.search`：按显示名、ID 或模组名搜索 NEI ItemList 中的物品与流体（覆盖 GT5 metadata 变体及 `fluid:<name>`）。
- **当前限制**：暂不从 NEI 读取 EU/t、电压等级、炉温与加工耗时等机器配方扩展字段。

### `gregtech`（GT5-Unofficial 联动插件）

- 通过 `Gate#open("gregtech", "gregtech", ...)` 注册，未安装 GT5u 时零类加载跳过。
- **通用容器兼容**：`ContainerSlots` 零硬依赖识别 ModularUI 1/2 包装的玩家背包槽、跳过幽灵槽并遵循容器 Shift-click 优先级（默认 `put` 自动避开 `special`/`charger`/`circuit`/`output` 槽）；`minecraft.put` / `minecraft.take` 支持 `{slot = ...}` 底层索引定位与 `mod:item:meta` 匹配；`minecraft.use_block` 支持 `{face = ...}` 指定点击面。
- **物品与工具描述**：为 GT 元物品（如 `gt.metaitem.03@5535`）附加可读名称 `gt_name` 与矿辞材料 `gt_material`；为 `MetaGeneratedTool` 接入真实耐久协议（`durability_used` / `durability_max` / `durability_remaining` / `broken`）；读取电池/电动工具 EU 与流体容器内容。
- **方块、管道与多方块描述**：`minecraft.block(pos)` 直接暴露 GT 矿石（材质/岩石/小矿/采掘等级）、管道连接（`gt_connections`）与机器/多方块（电压等级、修正后的 `gt_facing` 正面与 `gt_output_facing` 输出面、运行与进度、EU/蒸汽、蒸汽堵塞提示、虚拟编程电路号、多方块成型/`gt_io_mode`/维护问题与停机原因）。
- **提供接口**：`gregtech.machine`、`gregtech.multiblock`、`gregtech.maintain`、`gregtech.put`、`gregtech.take`、`gregtech.take_output`、`gregtech.fill_fluid`、`gregtech.drain_fluid`、`gregtech.set_circuit`、`gregtech.set_auto_output`、`gregtech.use_tool`、`gregtech.scan_ores`、`gregtech.scan_machines`。

### `tconstruct`（Tinkers' Construct 联动插件）

- 通过 `Gate#open("TConstruct", "tconstruct", ...)` 注册，未安装匠魂时零类加载跳过。
- **真实耐久读取**：通过可扩展 `Questions.ITEM_DURABILITY` 协议读取 `InfiTool` 中的 `Damage` / `TotalDurability` / `Broken`，在 `minecraft.items()` 与 `<inventory>` 中直接显示真实耐久数值与损毁状态（不再显示原版归一化的 `/ 100`）。
- **物品与方块描述**：工具附加 `tinker_*` 摘要字段（强化 X 无耐久、采掘等级、挖掘速度、剩余强化槽、弹药与 Flux RF 电量）；冶炼炉控制器、铸造台/盆、浇筑口与焦黑储罐暴露 `smeltery_*` / `casting_*` / `faucet_*` / `tank_*` 状态。
- **提供接口**：`tconstruct.inspect_tool`、`tconstruct.scan_smelteries`、`tconstruct.inspect_smeltery`、`tconstruct.inspect_casting`、`tconstruct.casting_recipes`、`tconstruct.melting_info`、`tconstruct.alloys`、`tconstruct.fill_fuel`、`tconstruct.smelt`、`tconstruct.take_smeltery_items`、`tconstruct.select_fluid`、`tconstruct.put_cast`、`tconstruct.pour`、`tconstruct.take_casting`。

### `cropsnh`（CropsNH 联动插件）

- 通过 `Gate#open("cropsnh", "cropsnh", ...)` 注册，未安装 CropsNH 时零类加载跳过。
- **严格未分析保护**：未分析的 `cropsnh:genericSeed` 与架上作物绝不暴露品种 ID/名称、Tier、三维属性（`G/Ga/R`）、精确进度或失败条件；`cropsnh.plant(..., {crop = ...})` 严格跳过未分析种袋避免侧信道泄密；分析作物必须持有 `cropsnh:plantLens` 并调用 `cropsnh.scan_lens`。
- **真实工具与耗材**：除草必须手持铲子（`cropsnh:reinforcedSpade` / `cropsnh:spade`）；施肥、除草剂（`cropsnh:weedEX`）、治病（`cropsnh:plantCure`）真实消耗对应物品与耐久；接近作物架时自动关闭奔跑防止踩踏；`uproot` 安全左键拔除并保留单作物架。
- **提供接口**：`cropsnh.inspect`、`cropsnh.scan`、`cropsnh.crop_info`（单步公开图鉴，不含杂交树）、`cropsnh.search_crops`、`cropsnh.place_sticks`、`cropsnh.plant`、`cropsnh.scan_lens`、`cropsnh.harvest`、`cropsnh.weed`、`cropsnh.uproot`、`cropsnh.apply`。

### `forestry`（ForestryMC 养蜂联动插件）

- 通过 `Gate#open("Forestry", "forestry", ...)` 注册，未安装 Forestry 时零类加载跳过；核心操作面向 `IBeeRoot` / `IBeeHousing` / `IHiveFrame` 接口，兼容扩展蜂种模组。
- **严格未分析保护**：未分析蜜蜂仅暴露蜂类、主显性物种、`Pristine`/`Ignoble` 与蜂王剩余寿命条，绝不暴露隐性物种、纯种、世代、显隐性染色体或蜂王配偶；`forestry.put_bee` 在筛选隐性基因或纯种时跳过全部未分析蜜蜂防止侧信道泄密。
- **真实工具与耗材**：`forestry.analyze_bee` 必须携带 `Forestry:beealyzer` 并真实消耗 1 滴 `Forestry:honeyDrop` 或 `Forestry:honeydew`（堆叠雄蜂自动拆单只鉴定）。
- **提供接口**：`forestry.inspect_housing`、`forestry.scan_housings`、`forestry.species_info`（单步公开突变，不含杂交树）、`forestry.search_species`、`forestry.list_bees`、`forestry.inspect_bee`、`forestry.analyze_bee`、`forestry.put_bee`、`forestry.put_frame`、`forestry.take_products`。

### `thaumcraft`（Thaumcraft 4 联动插件，Phase 1 + Phase 2）

- 通过 `Gate#open("Thaumcraft", "thaumcraft", ...)` 注册，未安装神秘时代时零类加载跳过。
- **严格视野与脱敏保护**：未扫描物品不暴露要素；未手持魔导透镜且未戴揭示装备时完全隐藏灵气节点；未戴揭示之护目镜时隐藏节点精确要素、坩埚残留与炼金炉/蒸馏器/源质罐/储罐/注魔祭坛附近源质数量；零硬依赖读取 `ThaumicTinkerer` 共享研究书 `player` NBT。
- **Phase 1 接口**：`thaumcraft.knowledge`、`thaumcraft.aspect_tree`、`thaumcraft.aspects`、`thaumcraft.recipes`、`thaumcraft.scan_nodes`、`thaumcraft.scan`、`thaumcraft.charge_wand`、`thaumcraft.arcane_workbench`、`thaumcraft.arcane_craft`、`thaumcraft.crucible`、`thaumcraft.crucible_fill_water`、`thaumcraft.crucible_craft`。
- **Phase 2 接口**：`thaumcraft.research_table`、`thaumcraft.create_research_note`、`thaumcraft.combine_aspects`、`thaumcraft.research_solve`、`thaumcraft.duplicate_research`、`thaumcraft.essentia_network`、`thaumcraft.essentia_smelt`、`thaumcraft.essentia_transfer`、`thaumcraft.essentia_configure`、`thaumcraft.infusion_altar`、`thaumcraft.pedestal`、`thaumcraft.infusion_start`。

## 内置技能（`skills/`）

所有内置与联动插件技能统一存放在项目根目录 [`skills/`](skills/README.md) 中，全部面向 **Minecraft 1.7.10 / GTNH 2.9.x** 撰写为简体中文。构建时由 `build.gradle.kts` 的 `processResources` 自动打包进 JAR 对应路径，随插件启用同步到客户端库目录 `config/numennh/client/library/skills/<命名空间>/`。

| 技能名 | 命名空间 | 启用条件 | 功能说明 | 路径 |
| :--- | :--- | :--- | :--- | :--- |
| `survival-basics` | `minecraft` | 始终启用 | 1.7.10 生命/回血、GTNH 食物多样性、环境伤害、光照 ≤ 7 刷怪规则、昼夜与死亡 | `skills/minecraft/survival-basics/` |
| `mining-and-ores` | `minecraft` | 始终启用 | Y=0～255 高度、GT 3×3 区块大矿脉与小矿指示、早期矿脉层位、工具采掘等级与地下安全 | `skills/minecraft/mining-and-ores/` |
| `crafting-and-smelting` | `minecraft` | 始终启用 | 2×2/3×3 合成、GTNH 必查 NEI 原则、GT 工具耗耐久、1.7.10 熔炉与燃料燃值 | `skills/minecraft/crafting-and-smelting/` |
| `farming-and-animals` | `minecraft` | 始终启用 | 1.7.10 耕地/作物与 GTNH 农业扩展、动物繁殖驯服、1.7.10 钓鱼机制 | `skills/minecraft/farming-and-animals/` |
| `mobs-and-combat` | `minecraft` | 始终启用 | 无攻击冷却、剑右键格挡、暴击、匠魂武器推荐、生物速查与精英怪应对 | `skills/minecraft/mobs-and-combat/` |
| `enchanting-and-brewing` | `minecraft` | 始终启用 | 1.7.10 附魔台（无青金石/全额扣级）、铁砧、酿造台（无燃料）与全部药水配方 | `skills/minecraft/enchanting-and-brewing/` |
| `the-nether` | `minecraft` | 始终启用 | 下界传送门 8:1 映射、单一 `Hell` 群系、Y≤31 岩浆海、要塞与 GTNH 下界矿物安全 | `skills/minecraft/the-nether/` |
| `the-end` | `minecraft` | 始终启用 | 3 座要塞定位（640～1152 格）、末地主岛、无铁笼水晶、末影龙与龙蛋采集 | `skills/minecraft/the-end/` |
| `villagers-and-trading` | `minecraft` | 始终启用 | 1.7.10 固定职业规则、交易刷新、有效木门繁殖、铁傀儡与僵尸村民治愈 | `skills/minecraft/villagers-and-trading/` |
| `world-atlas` | `minecraft` | 始终启用 | 1.7.10 结构定位（`stronghold`）、10 个群系族标签及常见原版群系规范名 | `skills/minecraft/world-atlas/` |
| `game-progression` | `minecraft` | 始终启用 | GTNH 2.9.x 真实科技树进度（石器/燧石 → 蒸汽 → LV → MV/HV 及多方块） | `skills/minecraft/game-progression/` |
| `building-design` | `minecraft` | 始终启用 | 1.7.10 建筑选址、分区、屋顶与防刷怪照明（附 `industrial_factory`、`chinese_classical`、`medieval_cottage`、`decoration_1710` 4 份参考） | `skills/minecraft/building-design/` |
| `gt5u-automation` | `gregtech` | 安装 GT5u | GT5u 机器状态/槽位/流体/虚拟电路、九宫格真工具交互、矿脉/机器扫描与防爆安全 | `skills/gregtech/gt5u-automation/` |
| `tconstruct-guide` | `tconstruct` | 安装匠魂 | `InfiTool` 真实耐久、冶炼炉燃料灌装、多流体选择切换、浇筑与保模取件流程 | `skills/tconstruct/tconstruct-guide/` |
| `nei-recipes` | `nei` | 客户端安装 NEI | `nei.search` / `recipes` / `uses` / `info` 配方核实标准工作流 | `skills/nei/nei-recipes/` |
| `cropsnh-breeding` | `cropsnh` | 安装 CropsNH | 作物架杂交培育、透镜扫描、防踩踏田地规划、杂草/病害处置与属性提纯 | `skills/cropsnh/cropsnh-breeding/` |
| `forestry-beekeeping` | `forestry` | 安装 Forestry | 蜜蜂单步杂交路径拆解、便携分析仪鉴基因、蜂箱报错排查、回交提纯与框架管理 | `skills/forestry/forestry-beekeeping/` |
| `thaumcraft-basics` | `thaumcraft` | 安装 Thaumcraft | TC4 脱敏感知、透镜扫描、护目镜读数、安全充魔、奥术工作台与防 Flux 坩埚炼金 | `skills/thaumcraft/thaumcraft-basics/` |
| `thaumcraft-research-and-infusion` | `thaumcraft` | 安装 Thaumcraft | 研究台合成/自动解谜/笔记复制、源质蒸馏与管网配置、注魔稳定度评估与安全注魔 | `skills/thaumcraft/thaumcraft-research-and-infusion/` |

## 使用方法

### 快捷键与指令

- **默认快捷键**（可在游戏按键设置中修改，分类 `NumenNH`）：
  - `G`：打开同伴名册与工作区面板
  - `R`（按住）：打开同伴轮盘切换当前对话同伴
  - `Y`：快捷对话（若有待确认的权限征询，优先打开对应对话回复）
  - `V`（按住）：快捷语音（当前版本未启用）
- **游戏内指令**：
  - `/numen settings`：直接打开设置窗口
  - `/numen token create <brain|channel> [all|<同伴名>] [<天数>]`：为外接大脑或渠道签发 MCP 访问令牌（仅显示一次并自动复制到剪贴板）
  - `/numen token list`：查看当前名下的 MCP 访问令牌
  - `/numen token revoke <令牌ID>`：作废指定令牌并断开其活动会话
  - `/numen debug`：切换调试模式
  - `/numen drive <同伴名> <Lua代码>`：管理员直接向同伴下发一段 Lua 程序
  - `/numenpoc`：开发与 PoC 调试指令
- **对话面板斜杠指令**（在 `G` 面板或 `Y` 对话框中输入）：
  - `/clear`：清空上下文重新开始（保留历史聊天记录）
  - `/compact [重点说明]`：压缩整理更早的对话记忆
  - `/goal <目标> | clear`：设置或清除长期目标
  - `/memory`：打开同伴札记面板
  - `/skills`：打开当前同伴的技能开关列表
  - `/usage`：查看 Token 用量统计
  - `/<技能名> [要求]`：显式调用同伴已装配的技能

### 配置内置 API（模型服务商与密钥）

1. 按 `G` 打开工作区，点击左下角齿轮图标进入 **设置 → 模型配置**（或直接输入 `/numen settings`），点击 **新建模型配置**。

   ![模型配置列表](docs/screenshots/05-settings-provider.png)

2. **使用内置服务商目录**：填写 **名称(必填)**，点击 **厂家** 选择服务商（如 OpenAI、Anthropic、DeepSeek、OpenRouter 等），选择 **型号**（支持思考档位的型号会在下方自动显示档位选项），并填入 **API Key**。

   ![内置服务商模型配置表单](docs/screenshots/06-settings-provider-form.png)

3. **使用自定义厂家（本地模型或兼容中转站）**：在 **厂家** 中选择 **自定义厂家…**，填写 **地址**（Base URL）并选择 **接口协议**（`Chat Completions(OpenAI 兼容)`、`OpenAI Responses` 或 `Anthropic Messages`），适用于 Ollama、LM Studio、vLLM 或各类兼容接口。

   ![自定义厂家模型配置表单](docs/screenshots/07-settings-provider-custom.png)

4. **高级设置与连通性检测**：展开 **高级设置** 可按档案单独覆盖地址、HTTP 代理（`host:port`，留空跟随全局）、上下文长度、温度、输出上限以及记忆压缩的预留与近段原文预算；点击左下角 **检测** 可在保存前测试连通性与模型响应。
5. **绑定与密钥存储**：保存后在列表中点击条目行尾绑定（或到同伴编辑页切换模型）。**API Key 仅保存在本机钥匙串 `config/numennh/client/keys/<服务商>.key` 中**，不会写入模型档案 JSON。

### 配置 MCP

NumenNH 同时支持作为 **MCP Server（外接大脑）** 与 **MCP Client（工具扩展）** 使用。

#### 方式一：外接大脑（MCP Server，由外部 AI Agent 驱动同伴）

1. 进入 **设置 → 外接大脑**，开启 **「让别的 Agent 来驾驶她」**。开启后本地 HTTP 服务立即启动，默认端点为 `http://127.0.0.1:8765/mcp`，右上角显示 **等待接入**（接入后显示客户端名与活跃时间）。

   ![外接大脑主界面](docs/screenshots/14-settings-brain.png)

2. 展开 **高级设置** 可修改 **端口**、**允许局域网连接**、**调用超时(秒)** 与 **不暴露的工具**（逗号分隔），修改后点击 **保存**（端点变更且服务运行中时会自动重启服务）。

   ![外接大脑高级设置](docs/screenshots/14b-settings-brain-advanced.png)

   > [!WARNING]
   > 开启 **允许局域网连接** 后服务将监听 `0.0.0.0` 并使用明文 HTTP，令牌会在网络中明文传输。如需跨机访问，建议仅绑定回环地址并在前置反向代理中配置 HTTPS。

3. 在游戏聊天栏执行以下指令签发访问令牌（支持按同伴或有效期限定范围）：

   ```text
   /numen token create brain
   /numen token create brain <同伴名> <天数>
   ```

   令牌仅在签发时显示一次并自动复制到剪贴板，后续可通过 `/numen token list` 与 `/numen token revoke <令牌ID>` 管理。

4. **接入外部客户端**：
   - **一键提示词**：点击页面底部 **复制接入提示词**，连同签发的令牌粘贴给 Claude Code、Codex、Cursor 等助手，由对方自动完成配置。
   - **Streamable HTTP 直连**：支持原生 HTTP/Streamable HTTP 的客户端直接填写端点 `http://127.0.0.1:8765/mcp`，并附带请求头 `Authorization: Bearer <token>`。
   - **stdio 客户端桥接**（如部分仅支持 stdio 的桌面客户端，需安装 Node.js）：

     ```json
     {
       "mcpServers": {
         "numen": {
           "command": "npx",
           "args": [
             "-y",
             "mcp-remote",
             "http://127.0.0.1:8765/mcp",
             "--header",
             "Authorization: Bearer <token>"
           ]
         }
       }
     }
     ```

5. 外部大脑接入并持有效作用域令牌时，对应同伴的驾驶席自动交给外部 Agent（内置大脑暂停）；断开连接后自动交还内置大脑。需要主人确认的权限征询会通过 elicitation 询问（未声明支持的客户端仍可在游戏内答复）。

#### 方式二：工具扩展（MCP Client，为内置大脑接入外部 MCP 工具）

1. 进入 **设置 → 工具扩展**，点击 **添加工具扩展**。

   ![工具扩展列表](docs/screenshots/11-settings-mcp-client.png)

2. 填写 **名称** 与 Streamable HTTP **URL**（仅支持 Streamable HTTP 传输）。认证支持三种方式：
   - **请求头(可选)**：按 `Name: Value` 格式填写，多条用分号或换行分隔。
   - **密钥用的服务名(可选)**：指定本机钥匙串 `config/numennh/client/keys/<服务名>.key`，自动作为 `Authorization: Bearer` 发送，避免将密钥明文写入条目文件。
   - **OAuth 浏览器授权**：若目标服务器要求 OAuth，在浏览器完成批准后点击列表页右上角 **粘贴授权地址** 提交回调 URL。

   ![添加工具扩展表单](docs/screenshots/12-settings-mcp-client-form.png)

3. 也可直接编辑 `config/numennh/client/library/mcp/<名称>.json`：

   ```json
   {
     "url": "https://example.com/mcp",
     "headers": {},
     "service": "example",
     "enabled": true,
     "connect_timeout_seconds": 20,
     "call_timeout_seconds": 120
   }
   ```

### 界面与全部可设定项一览

- **工作区与同伴资料面板**：左侧切换同伴、联系人与群聊，中间发送消息与查看思考过程，右侧抽屉查看/操作 **在线状态**、**背包**、**遇敌时策略**（还手 / 躲避 / 不动）、**人设与模型摘要**、**记忆札记**、**定时任务** 以及 **记忆导出/清空**。

  ![工作区与同伴资料面板](docs/screenshots/01-workspace.png)

- **召唤同伴、编辑同伴与皮肤选择**：新建时填写名字（3～16 位英文/数字/下划线）、选择人设/模型/游戏模式；编辑页可修改绑定、游戏模式（创造模式需作弊权限或本人处于创造模式）以及装配技能。点击皮肤格的 `+` 打开皮肤选择器，可打开本地皮肤文件夹、刷新列表、切换手臂粗细（经典 / 纤细）并选填 **MineSkin API key** 提升签名额度。

  ![召唤同伴](docs/screenshots/02-companion-summon.png)

  ![编辑同伴](docs/screenshots/03-companion-edit.png)

  ![皮肤选择器](docs/screenshots/04-skin-picker.png)

- **人设管理**：管理自带与自定义人设（Markdown 文件），支持启停开关、新建、编辑与重新扫描目录。

  ![人设管理](docs/screenshots/08-settings-persona.png)

- **技能库**：集中查看随模组与各联动插件内置的技能（及自定义技能目录），头像标识当前携带该技能的同伴，可点击查看详情。

  ![技能库](docs/screenshots/09-settings-skills.png)

- **权限规则**：按同伴管理 8 类动作（挖方块、放方块、交互方块、打实体、交互实体、扔东西、用手里的东西、执行命令）的三档策略（**允许 / 询问 / 拒绝**），顶部提供 **只看 / 全放行 / 恢复出厂** 快捷预设，下方维护“不用问”名单。

  ![权限规则](docs/screenshots/10-settings-permission.png)

- **插件管理**：查看内嵌、独立 JAR 与脚本来源插件的加载状态、版本与联动目标；管理员和房主可启停插件（部分插件会提示重启后生效）。

  ![插件管理](docs/screenshots/13-settings-plugins.png)

- **外观与交互偏好**：切换 **日间模式 / 夜间模式**、开关 **减少动效** 与 **快捷对话提醒**，并通过 **主动性** 滑条调节同伴汇总世界变化并主动发言的及时性（数值越小越及时但更耗 Token，越大越省）。注：侧边栏中的 **语音** 与 **语音输入** 当前版本暂未启用。

  ![外观与交互偏好](docs/screenshots/15-settings-theme.png)

### 配置文件与目录路径

| 路径 | 归属 | 说明 |
| :--- | :--- | :--- |
| `config/numennh/numen.json` | 全局 | HTTP 代理等通用网络配置 |
| `config/numennh/server/server.json` | 服务端 | `maxCompanions` 等服主配置 |
| `config/numennh/client/keys/<服务商>.key` | 客户端本机 | 模型服务商、MCP 及 MineSkin 密钥（不写入档案 JSON） |
| `config/numennh/client/library/provider/` | 客户端本机 | 模型配置档案 JSON |
| `config/numennh/client/library/persona/` | 客户端本机 | 人设 Markdown 文件 |
| `config/numennh/client/library/skills/` | 客户端本机 | 内置与自定义技能目录 |
| `config/numennh/client/library/mcp/` | 客户端本机 | 外部 MCP Client（工具扩展）配置文件 |
| `config/numennh/client/mcp/mcp_server.json` | 客户端本机 | MCP Server（外接大脑）配置（端口、超时、隐藏工具与限流） |
| `config/numennh/client/mcp/mcp_tokens.json` | 客户端本机 | MCP Server 已签发令牌记录 |
| `config/numennh/client/mcp/mcp_audit.jsonl` | 客户端本机 | MCP Server 调用审计日志 |
| `config/numennh/client/ui.json` | 客户端本机 | 主题、动效、快捷对话提醒等界面偏好 |
| `config/numennh/client/conversation_prefs.json` | 客户端本机 | 会话展示与最近斜杠命令偏好 |
| `config/numennh/skins/` | 本机 / 共享 | 本地同伴皮肤 PNG 目录 |
| `<存档>/numen/` | 世界存档 | `numen.db` 与各同伴记忆数据 |

## 开发与构建

所有开发期联动与前置模组（NEI、GT5-Unofficial、IC2、AE2 等）均通过 `devOnlyNonPublishable` 引入，不会打入发行 JAR；`Angelica` 为仅客户端开发运行依赖（经 `compileOnly` 与 `clientOnlyRuntime` 仅注入 `runClient*`，避免 `runServer*` 触发其服务端 RFB 缺陷）。

```bash
# 运行全部模块单元测试并构建发行 JAR（含 Mixin refmap 与重混淆）
./gradlew clean check build

# 启动开发服务端（可选自动 PoC 自检）
./gradlew runServer21
./gradlew runServer21 -PnumenPocAutocheck=true

# 启动开发客户端（可选自动进世界、打开工作区并验证 NEI 联动）
./gradlew runClient21
./gradlew runClient21 -PnumenClientAutocheck=true
```

## 开源协议

本项目源代码以 [LGPL-3.0](LICENSE)（附 [GPL-3.0](licenses/GPL-3.0.txt)）协议发布，基于 [minecraft-numen](https://github.com/Dwinovo/minecraft-numen)（Copyright (c) Dwinovo）进行 1.7.10 / GTNH 移植与适配；通过 API 使用本项目的独立插件不受此限。

界面图标采用 [Lucide Icons](https://lucide.dev)（ISC），服务商图标来自 [models.dev](https://models.dev)（MIT），完整资源与第三方组件许可详见 [`licenses/ASSETS.txt`](licenses/ASSETS.txt) 与 [`licenses/THIRD-PARTY.txt`](licenses/THIRD-PARTY.txt)。

## 源码结构

- `src/main/java/com/liansishen/numen/`：GTNH 模组入口（`NumenMod`、`CommonProxy`、`ClientProxy`）、Mixin（`mixin/`）与实机自检套（`poc/`）。
- `src/main/java/com/liansishen/numen/api/`：与上游对齐的平台抽象、网络、UI、MCP、数据库与插件框架层（含 `META-INF/services/` SPI 实现）。
- `src/main/java/com/liansishen/numen/plugins/`：已适配插件实现（`minecraft/`、`nei/`、`gregtech/`、`tconstruct/`）。
- `skills/`：统一管理的 1.7.10 / GTNH 中文技能库（`minecraft/`、`gregtech/`、`tconstruct/`、`nei/`），构建时自动打包进 JAR。
- `src/main/resources/`：`mcmod.info`、`mixins.numennh.json`、`assets/numennh/` 以及内置 `numen/`、`numen_minecraft/` Lua 模块与人设资源。
- `core/`：上游引入的平台无关核心子模块（经 `:core:bundle` 打包并重定向 Gson / CommonMark / SLF4J）。
