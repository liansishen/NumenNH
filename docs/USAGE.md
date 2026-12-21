# NumenNH 使用指南

本文档汇总 **NumenNH** 的快捷键与指令、内置模型 API 配置、MCP 接入方式、界面可设定项以及配置文件路径。项目概述、已适配插件与内置技能见 [`README.md`](../README.md)。

## 快捷键与指令

- **默认快捷键**（可在游戏按键设置中修改，分类 `NumenNH`）：
  - `G`：打开同伴名册与工作区面板
  - `R`（按住）：打开同伴轮盘切换当前对话同伴
  - `Y`：快捷对话（若有待确认的权限征询，优先打开对应对话回复）
- **游戏内指令**：
  - `/numen settings`：直接打开设置窗口
  - `/numen token create <brain|channel> [all|<同伴名>] [<天数>]`：为外接大脑或渠道签发 MCP 访问令牌（仅显示一次并自动复制到剪贴板）
  - `/numen token list`：查看当前名下的 MCP 访问令牌
  - `/numen token revoke <令牌ID>`：作废指定令牌并断开其活动会话
  - `/numen debug`：切换调试模式
  - `/numen drive <同伴名> <Lua代码>`：管理员直接向同伴下发一段 Lua 程序
- **对话面板斜杠指令**（在 `G` 面板或 `Y` 对话框中输入）：
  - `/clear`：清空上下文重新开始（保留历史聊天记录）
  - `/compact [重点说明]`：压缩整理更早的对话记忆
  - `/goal <目标> | clear`：设置或清除长期目标
  - `/memory`：打开同伴札记面板
  - `/skills`：打开当前同伴的技能开关列表
  - `/usage`：查看 Token 用量统计
  - `/<技能名> [要求]`：显式调用同伴已装配的技能

## 配置内置 API（模型服务商与密钥）

1. 按 `G` 打开工作区，点击左下角齿轮图标进入 **设置 → 模型配置**（或直接输入 `/numen settings`），点击 **新建模型配置**。

   ![模型配置列表](screenshots/05-settings-provider.png)

2. **使用内置服务商目录**：填写 **名称(必填)**，点击 **厂家** 选择服务商（如 OpenAI、Anthropic、DeepSeek、OpenRouter 等），选择 **型号**（支持思考档位的型号会在下方自动显示档位选项），并填入 **API Key**。

   ![内置服务商模型配置表单](screenshots/06-settings-provider-form.png)

3. **使用自定义厂家（本地模型或兼容中转站）**：在 **厂家** 中选择 **自定义厂家…**，填写 **地址**（Base URL）并选择 **接口协议**（`Chat Completions(OpenAI 兼容)`、`OpenAI Responses` 或 `Anthropic Messages`），适用于 Ollama、LM Studio、vLLM 或各类兼容接口。

   ![自定义厂家模型配置表单](screenshots/07-settings-provider-custom.png)

4. **高级设置与连通性检测**：展开 **高级设置** 可按档案单独覆盖地址、HTTP 代理（`host:port`，留空跟随全局）、上下文长度、温度、输出上限以及记忆压缩的预留与近段原文预算；点击左下角 **检测** 可在保存前测试连通性与模型响应。
5. **绑定与密钥存储**：保存后在列表中点击条目行尾绑定（或到同伴编辑页切换模型）。**API Key 仅保存在本机钥匙串 `config/numennh/client/keys/<服务商>.key` 中**，不会写入模型档案 JSON。

## 配置 MCP

NumenNH 同时支持作为 **MCP Server（外接大脑）** 与 **MCP Client（工具扩展）** 使用。

### 方式一：外接大脑（MCP Server，由外部 AI Agent 驱动同伴）

1. 进入 **设置 → 外接大脑**，开启 **「让别的 Agent 来驾驶她」**。开启后本地 HTTP 服务立即启动，默认端点为 `http://127.0.0.1:8765/mcp`，右上角显示 **等待接入**（接入后显示客户端名与活跃时间）。

   ![外接大脑主界面](screenshots/14-settings-brain.png)

2. 展开 **高级设置** 可修改 **端口**、**允许局域网连接**、**调用超时(秒)** 与 **不暴露的工具**（逗号分隔），修改后点击 **保存**（端点变更且服务运行中时会自动重启服务）。

   ![外接大脑高级设置](screenshots/14b-settings-brain-advanced.png)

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

### 方式二：工具扩展（MCP Client，为内置大脑接入外部 MCP 工具）

1. 进入 **设置 → 工具扩展**，点击 **添加工具扩展**。

   ![工具扩展列表](screenshots/11-settings-mcp-client.png)

2. 填写 **名称** 与 Streamable HTTP **URL**（仅支持 Streamable HTTP 传输）。认证支持三种方式：
   - **请求头(可选)**：按 `Name: Value` 格式填写，多条用分号或换行分隔。
   - **密钥用的服务名(可选)**：指定本机钥匙串 `config/numennh/client/keys/<服务名>.key`，自动作为 `Authorization: Bearer` 发送，避免将密钥明文写入条目文件。
   - **OAuth 浏览器授权**：若目标服务器要求 OAuth，在浏览器完成批准后点击列表页右上角 **粘贴授权地址** 提交回调 URL。

   ![添加工具扩展表单](screenshots/12-settings-mcp-client-form.png)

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

## 界面与全部可设定项一览

- **工作区与同伴资料面板**：左侧切换同伴、联系人与群聊，中间发送消息与查看思考过程，右侧抽屉查看/操作 **在线状态**、**背包**、**遇敌时策略**（还手 / 躲避 / 不动）、**人设与模型摘要**、**记忆札记**、**定时任务** 以及 **记忆导出/清空**。

  ![工作区与同伴资料面板](screenshots/01-workspace.png)

- **召唤同伴、编辑同伴与皮肤选择**：新建时填写名字（3～16 位英文/数字/下划线）、选择人设/模型/游戏模式；编辑页可修改绑定、游戏模式（创造模式需作弊权限或本人处于创造模式）以及装配技能。点击皮肤格的 `+` 打开皮肤选择器，可打开本地皮肤文件夹、刷新列表、切换手臂粗细（经典 / 纤细）并选填 **MineSkin API key** 提升签名额度。

  ![召唤同伴](screenshots/02-companion-summon.png)

  ![编辑同伴](screenshots/03-companion-edit.png)

  ![皮肤选择器](screenshots/04-skin-picker.png)

- **人设管理**：管理自带与自定义人设（Markdown 文件），支持启停开关、新建、编辑与重新扫描目录。

  ![人设管理](screenshots/08-settings-persona.png)

- **技能库**：集中查看随模组与各联动插件内置的技能（及自定义技能目录），头像标识当前携带该技能的同伴，可点击查看详情。

  ![技能库](screenshots/09-settings-skills.png)

- **权限规则**：按同伴管理 8 类动作（挖方块、放方块、交互方块、打实体、交互实体、扔东西、用手里的东西、执行命令）的三档策略（**允许 / 询问 / 拒绝**），顶部提供 **只看 / 全放行 / 恢复出厂** 快捷预设，下方维护“不用问”名单。

  ![权限规则](screenshots/10-settings-permission.png)

- **插件管理**：查看内嵌、独立 JAR 与脚本来源插件的加载状态、版本与联动目标；管理员和房主可启停插件（部分插件会提示重启后生效）。

  ![插件管理](screenshots/13-settings-plugins.png)

- **外观与交互偏好**：切换 **日间模式 / 夜间模式**、开关 **减少动效** 与 **快捷对话提醒**，并通过 **主动性** 滑条调节同伴汇总世界变化并主动发言的及时性（数值越小越及时但更耗 Token，越大越省）。

  ![外观与交互偏好](screenshots/15-settings-theme.png)

## 配置文件与目录路径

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
