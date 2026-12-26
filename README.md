## SpireAgent

SpireAgent 是一个 `Slay the Spire` Mod 原型，用大语言模型在对局中给出实时建议，重点覆盖：

- 选牌建议
- 路线建议
- 牌组收敛方向

当前版本提供最小可运行框架：读取游戏状态、调用 OpenAI 兼容 API、在游戏内通过气泡提示返回建议，并把完整建议写入日志。

## 1. 前置条件

- JDK 8（你已经切到 1.8.0_482）
- 已安装 `ModTheSpire` 与 `BaseMod`
- Windows PowerShell

## 2. 放置编译依赖

把以下 jar 放到项目 `libs` 目录：

- `desktop-1.0.jar`（游戏本体 jar）
- `ModTheSpire.jar`
- `BaseMod.jar`

示例来源路径（请按你本机实际安装路径）：

- `.../SlayTheSpire/desktop-1.0.jar`
- `.../SlayTheSpire/mods/ModTheSpire.jar`
- `.../SlayTheSpire/mods/BaseMod.jar`

## 3. 配置 LLM API

推荐方式（新）：在游戏里配置

1. 启动游戏后，进入 `Mods` 列表
2. 点击 `SpireAgent` 的设置
3. 填写 `API Key / API Base / Model`
4. 点击 `保存配置`

配置会写入：

- `%USERPROFILE%\.spireagent\config.properties`

环境变量仍然可用，但优先级更高（会覆盖设置页值）。

SpireAgent 使用 OpenAI 兼容接口（`/chat/completions`），支持 OpenAI、DeepSeek 以及其它兼容服务。

在 PowerShell 设置环境变量（当前会话）：

```powershell
$env:SPIREAGENT_API_KEY = "你的apikey"
$env:SPIREAGENT_API_BASE = "https://api.openai.com/v1"
$env:SPIREAGENT_MODEL = "gpt-4.1-mini"
```

可选项：

- `SPIREAGENT_CHAT_ENDPOINT`：若你的服务不是 `API_BASE + /chat/completions`，可直接指定完整 URL
- `SPIREAGENT_TIMEOUT_MS`：默认 `30000`
- `SPIREAGENT_MAX_TOKENS`：默认 `600`
- `SPIREAGENT_TEMPERATURE`：默认 `0.2`

## 4. 构建

项目附带了 `tools/build.ps1`，会自动下载本地 Gradle 6.9.4（无需全局安装 Gradle）并构建：

```powershell
.\tools\build.ps1
```

产物在：

- `build/libs/SpireAgent-0.1.0.jar`

### 客户端回归测试

已有编译依赖和本地 Gradle 后，可以单独执行测试。测试使用模拟 HTTP 响应和临时属性文件，无需启动游戏、提供 API Key 或连接模型。

```powershell
.\.gradle-dist\gradle-6.9.4\bin\gradle.bat test
```

客户端接受 `message.content` 中的字符串或文本分段。空白内容、无效 JSON 和超过 1 MiB 的响应会提示失败。HTTP 错误仅显示状态码，错误正文不会写入提示或日志。正常回复仍按下文说明记录。

设置保存时先将完整配置写入同目录的临时文件，再替换原文件。若已有文件无法读取或属性转义格式错误，保存会中止，以便先修复原配置。

## 5. 安装到游戏

把 `build/libs/SpireAgent-0.1.0.jar` 复制到 `SlayTheSpire/mods` 目录，然后通过 ModTheSpire 启动游戏。

## 6. 游戏内热键

- 首次进局会自动弹出提示：`SpireAgent 已加载...`
- `F5`：进入游戏内输入模式（不是系统弹窗），`Enter` 发送，`Esc` 取消，`Ctrl+V` 粘贴
- `F6`：显示/隐藏左侧聊天区
- `F8`：综合建议（当前局面）
- `F9`：选牌建议（如果当前存在奖励选牌，会重点分析备选牌）
- `F10`：路线 + 牌组收敛建议
- `F7`：回显最近一次建议的摘要

左侧聊天区会保留最近对话，适合在战斗内持续追问，例如：

- “这一回合先打哪张牌？”
- “下层优先打精英还是休息点？”
- “我的牌组现在该删哪类牌？”

完整建议日志会写到：

- `%USERPROFILE%\.spireagent\advice.log`

## 7. 说明

- 这是原型，重点先打通「状态采集 -> LLM 分析 -> 游戏内反馈」闭环。
- 后续可继续扩展：
  - 增加 Boss/精英特化策略
  - 增加遗物协同识别
  - 增加多模型投票和置信度
