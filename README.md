# NumenNH

**NumenNH** 是面向 **Minecraft 1.7.10 — GTNH 2.9.x** 的 AI 智能体同伴模组，基于 [minecraft-numen（言出法随）](https://github.com/Dwinovo/minecraft-numen) 移植，并结合 GTNH 模组生态持续适配各类联动插件。

## 基本信息

| 项目 | 值 |
| :--- | :--- |
| 模组名称 | `NumenNH` |
| Mod ID | `numennh` |
| Group | `com.hepdd.numen` |
| 目标平台 | Minecraft `1.7.10` / GTNH `2.9.x` |
| 运行环境 | Java `21`、Forge `10.13.4.1614`、UniMixins |

## 参考项目

本项目参考了以下 2 个开源项目：

1. **[minecraft-numen（言出法随）](https://github.com/Dwinovo/minecraft-numen)**（Dwinovo）：上游核心框架、平台无关 `core/` 子模块、Lua 沙箱与插件接口、内置工作区 UI 与 MCP Server。
2. **[gtnhrts](https://github.com/2941037313/gtnhrts)**（2941037313）：Minecraft 1.7.10 / GTNH 假人交互与生态适配参考。

## 已适配插件

| 命名空间 | 目标模组 | 运行侧 | 状态 | 能力概要 |
| :--- | :--- | :--- | :--- | :--- |
| `minecraft` | 原版（内置核心插件） | 双端 | 已适配 | 21 组 Lua 工具 API、16 类长时任务执行器、4 条生存本能链、1.7.10 寻路与调试渲染、60 份内置脚本/人设/技能资源 |
| `nei` | `NotEnoughItems` | 客户端（按需启用） | 已适配 | `nei.recipes`、`nei.uses`、`nei.info`、`nei.search` 四个查询函数 |
| `gregtech` | `gregtech` | 双端（按需启用） | 已适配 | GT 机器/多方块/蒸汽/矿石状态与扫描、ModularUI 1/2 容器槽位兼容、GT 工具耐久/电量/流体、一键取产物与虚拟编程电路 |
| `tconstruct` | `TConstruct` | 双端（按需启用） | 已适配 | 匠魂工具真实耐久（`InfiTool`）/损毁/无耐久/强化详情与冶炼炉/铸造状态 |

### `minecraft`（内置核心内容插件）

- **Lua 工具 API（21 组）**：
  - 感知与定位：`status`、`scan`、`locate`
  - 移动与作业：`move`、`work`、`build`、`shape`、`fight`、`use`
  - 交互站点：`container`、`furnace`、`enchant`、`anvil`、`trade`、`beacon`、`brewing`
  - 物品与装备：`inv`、`gear`、`creative`
  - 时间与指令：`time`、`command`
- **任务与本能**：内置 16 类长时任务执行器与 4 条生存本能链（`MLGChain`、`BreathChain`、`MobDefenseChain`、`UnstuckChain`）。
- **寻路与调试**：适配 1.7.10 的寻路实现及客户端路径调试渲染。
- **内置资源**：包含 60 份随包分发的 `numen_minecraft/` Lua 模块、人设（persona）与技能（skills）资源。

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
- **方块、管道与多方块描述**：`minecraft.block(pos)` 直接暴露 GT 矿石（材质/岩石/小矿/采掘等级）、管道连接（`gt_connections`）与机器/多方块（电压等级、修正后的 `gt_facing` 正面与 `gt_output_facing` 输出面、运行与进度、EU/蒸汽、蒸汽堵塞提示、虚拟编程电路号、多方块成型/维护问题与停机原因）。
- **提供接口**：`gregtech.machine`、`gregtech.put`、`gregtech.take`、`gregtech.take_output`、`gregtech.fill_fluid`、`gregtech.drain_fluid`、`gregtech.set_circuit`、`gregtech.set_auto_output`、`gregtech.use_tool`、`gregtech.scan_ores`、`gregtech.scan_machines`。

### `tconstruct`（Tinkers' Construct 联动插件）

- 通过 `Gate#open("TConstruct", "tconstruct", ...)` 注册，未安装匠魂时零类加载跳过。
- **真实耐久读取**：通过可扩展 `Questions.ITEM_DURABILITY` 协议读取 `InfiTool` 中的 `Damage` / `TotalDurability` / `Broken`，在 `minecraft.items()` 与 `<inventory>` 中直接显示真实耐久数值与损毁状态（不再显示原版归一化的 `/ 100`）。
- **物品与方块描述**：工具附加 `tinker_*` 摘要字段（强化 X 无耐久、采掘等级、挖掘速度、剩余强化槽、弹药与 Flux RF 电量）；冶炼炉控制器与铸造台/盆暴露 `smeltery_*` / `casting_*` 状态。
- **提供接口**：`tconstruct.inspect_tool`（返回真实耐久、部件材质、强化词条与完整属性）。

## 当前适配状态与限制

- **已完成阶段 0～2**：
  - 服务端假人实体、7 个核心 Mixin、SQLite 数据库与记录系统、Java 21 虚拟线程 Lua 沙箱、1.7.10 寻路与方块变更增量缓存（兼容 `EndlessIDs`）。
  - 客户端 HUD、同伴轮盘、对话与工作区 UI、矢量 SVG 图标与动态贴图渲染。
  - 外接大脑 MCP Server。
  - GTNH 2.9.x 开发依赖配置（Angelica `2.2.56`、NEI `2.9.35-GTNH`、GT5-Unofficial `5.09.55.96` 及前置运行库）与双端实机加载验证。
- **暂未实现**：语音输入与语音合成（STT / TTS）目前保持禁用桩状态。

## 快捷键、指令与配置路径

- **默认快捷键**：
  - `G`：打开 NumenNH 工作区面板
  - `R`（按住）：打开同伴轮盘
  - `Y`：快捷对话
- **指令**：`/numen`（管理与调试入口）；`/numenpoc`（开发/PoC 调试指令）。
- **配置目录**：`config/numennh/`（服务端设置位于 `config/numennh/server/`，客户端偏好与资源库位于 `config/numennh/client/`，皮肤目录位于 `config/numennh/skins/`）。

## 开发与构建

所有开发期联动与前置模组（NEI、GT5-Unofficial、IC2、AE2 等）均通过 `devOnlyNonPublishable` 引入，不会打入发行 JAR；`Angelica` 为仅客户端开发运行依赖（经 `compileOnly` 与 `clientOnlyRuntime` 仅注入 `runClient*`，避免 `runServer*` 触发其服务端 RFB 缺陷）。

```bash
# 运行全部单元测试并构建发行 JAR（含 Mixin refmap 与重混淆）
./gradlew clean test build

# 启动开发服务端（可选自动 PoC 自检）
./gradlew runServer21
./gradlew runServer21 -PnumenPocAutocheck=true

# 启动开发客户端（可选自动进世界、打开工作区并验证 NEI 联动）
./gradlew runClient21
./gradlew runClient21 -PnumenClientAutocheck=true
```

## 源码结构

- `src/main/java/com/hepdd/numen/`：GTNH 模组入口（`NumenMod`、`CommonProxy`、`ClientProxy`）、Mixin（`mixin/`）与实机自检套（`poc/`）。
- `src/main/java/com/dwinovo/numen/api/`：与上游对齐的平台抽象、网络、UI、MCP、数据库与插件框架层（含 `META-INF/services/` SPI 实现）。
- `src/main/java/com/dwinovo/numen/plugins/`：已适配插件实现（`minecraft/`、`nei/`、`gregtech/`、`tconstruct/`）。
- `src/main/resources/`：`mcmod.info`、`mixins.numennh.json`、`assets/numennh/` 以及内置 `numen/`、`numen_minecraft/` 脚本与技能资源。
- `core/`：上游引入的平台无关核心子模块（经 `:core:bundle` 打包并重定向 Gson / CommonMark / SLF4J）。
