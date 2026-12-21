# NumenNH 统一技能目录（`skills/`）

本目录是 **NumenNH** 所有内置技能与联动插件技能的**唯一真源**，全部面向 **Minecraft 1.7.10 / GTNH 2.9.x** 撰写并统一使用简体中文描述与说明。

## 目录结构与命名空间

| 子目录 | 命名空间 | 打包目标路径（JAR 内） | 启用条件 |
| :--- | :--- | :--- | :--- |
| `skills/minecraft/` | `minecraft` | `numen_minecraft/skills/minecraft/` | 始终随内置核心插件启用 |
| `skills/gregtech/` | `gregtech` | `plugins/gregtech/numen/skills/gregtech/` | 安装 `gregtech` 时自动同步 |
| `skills/tconstruct/` | `tconstruct` | `plugins/tconstruct/numen/skills/tconstruct/` | 安装 `TConstruct` 时自动同步 |
| `skills/nei/` | `nei` | `plugins/nei/numen/skills/nei/` | 安装 `NotEnoughItems`（客户端）时自动同步 |
| `skills/cropsnh/` | `cropsnh` | `plugins/cropsnh/numen/skills/cropsnh/` | 安装 `cropsnh` 时自动同步 |
| `skills/forestry/` | `forestry` | `plugins/forestry/numen/skills/forestry/` | 安装 `Forestry` 时自动同步 |
| `skills/thaumcraft/` | `thaumcraft` | `plugins/thaumcraft/numen/skills/thaumcraft/` | 安装 `Thaumcraft` 时自动同步 |

每个技能是一个独立子目录，目录名与 `SKILL.md` 中的 `name` 字段保持一致。可选的附带参考文件放在 `<技能目录>/references/` 下。

## `SKILL.md` 编写规范

`FrontMatter` 解析器仅支持单行 `键: 值`，每个 `SKILL.md` 顶部必须包含：

```markdown
---
name: skill-slug
description: 单行简体中文简介，明确说明该技能适用场景与关键内容。
---
```

撰写原则：

- 只描述 **Minecraft 1.7.10 与 GTNH 2.9.x** 的真实机制、高度、方块与工具 API。
- 避免引用高版本特性、方块或不存在的注册表 ID。
- 涉及合成配方、矿脉产物或模组道具时，提示优先调用 `nei.search` / `nei.recipes` / `nei.uses` 与 `gregtech` / `tconstruct` API 核实。

## 构建与打包

`build.gradle.kts` 的 `processResources` 任务会在构建时自动将 `skills/` 下各命名空间映射进 JAR 对应路径；插件启动时通过 `bundleContent(...)` 交给 `Shipped.sync(...)` 同步到客户端库目录 `config/numennh/client/library/skills/<命名空间>/`。
