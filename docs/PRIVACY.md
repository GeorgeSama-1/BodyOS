# BodyOS 隐私保护与数据安全规范 (PRIVACY.md)

## 1. 核心隐私原则

BodyOS 处理高度敏感的个人健康、体征、运动轨迹与饮食记录，严格遵循以下本地优先与最小暴露原则：

1. **Local-First 默认离线**：核心业务（计划、饮食、力量、跑步、身体指标、统计分析、自适应规则、本地备份恢复）100% 在设备本地 Room 数据库中运行，无需注册账号，不连接任何第三方后台服务器。
2. **AI 默认关闭与显式授权**：AI Agent 功能出厂默认为关闭状态 (`isEnabled = false`)；仅当用户主动进入「AI 助手 → 设置」、手动填入自备模型 Endpoint 与 API Key 并开启总开关后，才会向用户指定的模型端点发起请求。
3. **无后台隐式上传**：应用不会在后台静默上传健康数据、统计日志或崩溃堆栈中的个人指标。

## 2. API Key 安全存储 (`ApiKeySecureStore.kt`)

- 用户输入的 LLM API Key 经 **Android Keystore (`AES/GCM/NoPadding`, 256-bit)** 加密后持久化在私有 `SharedPreferences`（密文 + 随机 IV）。
- **四不原则**：
  - 不以明文形式存入 Room 数据库（`ai_agent_configs` 仅保存 `hasApiKey: Boolean` 与脱敏后缀）；
  - 不包含在 `BackupRestoreManager` 导出的 JSON 备份文件中；
  - 不写入 `Logcat` 或异常堆栈；
  - 不写入 `ai_run_traces` 运行轨迹表。

## 3. AI 隐私网关与默认禁止外发项 (`ToolRegistryAndDispatcher.kt`)

`ai_agent_configs` 提供细粒度的数据共享白名单开关，每次工具调用返回前均经过隐私网关过滤：

| 数据类别 | 默认外发策略 | 说明 |
| --- | --- | --- |
| **精确 GPS 轨迹与经纬度** | **严格默认禁止 (`allowGpsTrack = false`)** | FIT/GPX 中的 GPS 点仅存于本地 `running_session_details.gpsTrackLocalJson`，工具层默认完全剥离坐标，绝不发送给远端 LLM。 |
| **本地照片与媒体** | **严格默认禁止** | BodyOS 不向 AI 发送任何体态或餐食照片。 |
| **详细逐餐备注与隐私文本** | **默认按需脱敏控制 (`allowNutritionLogs`)** | 优先发送每日/每周聚合数值而非原始私密文字。 |
| **健康数据聚合摘要（体重均值、跑量、1RM、TDEE、相关性）** | 受总开关与对应分类开关控制 | 仅发送当前 Skill 所需最小时间窗的统计结果。 |

## 4. 权限最小化与 Google Play 合规

- **Health Connect**：仅申请 9 项只读权限（步数、睡眠、静息心率、心率、距离、速度、卡路里、运动会话、体重），不请求写权限，并提供系统级权限说明入口。
- **文件导入导出**：使用系统零权限 SAF (`OpenMultipleDocuments` / `CreateDocument` / `OpenDocument`)，绝不请求 `READ_EXTERNAL_STORAGE`、`WRITE_EXTERNAL_STORAGE` 或 `MANAGE_EXTERNAL_STORAGE`。
- **Prompt 注入防护**：所有外部导入与用户自由文本在送入 LLM 前均包裹在 `<untrusted_data>...</untrusted_data>` 隔离标签内，并且写库动作与 LLM 完全物理隔离。

## 5. 可审计与可控记忆

- **运行轨迹脱敏审计 (`ai_run_traces`)**：每次 AI 调用均记录调用时间、Skill、工具名称列表、轮次、耗时、估算 Token 与状态，用户可在「AI 助手 → 轨迹」中随时核查发起了哪些工具读取。
- **透明长期记忆 (`ai_memories`)**：AI 提取的偏好记忆需用户审阅，用户在「AI 助手 → 记忆」中可随时查看、停用或永久删除任何一条记忆。
