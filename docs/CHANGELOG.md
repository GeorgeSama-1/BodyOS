# BodyOS 变更日志 (CHANGELOG.md)

## [V2.0] - AI Agent 可选运行时与智能助手
### 新增
- **AI Agent 运行时 (`domain/agent/runtime/`)**：新增 `LlmProvider` / `OpenAiCompatibleProvider`、`SkillRegistry`（9 个内置领域 Skill）、`ToolRegistryAndDispatcher`（暴露 28 个只读/提案工具并硬拦截直接写库）、`ContextBuilder`、`MemoryManager`、`ApprovalManager`（幂等 + 目标版本校验）与 `AgentRunManager`（多轮循环、死循环熔断、Token 预算、超时、协同取消、非工具调用降级、脱敏 Run Trace）。
- **扩展领域工具**：`BodyOsAgentTools` 从 16 个扩展至 **30 个结构化领域接口**。
- **密钥加密存储**：新增 `ApiKeySecureStore`，使用 Android Keystore AES-256-GCM 加密 API Key，严禁明文入库、入日志或入备份。
- **AI 助手界面 (`AiAssistantScreen`)**：提供对话、Skill 切换、提案审批（采纳/微调采纳/拒绝/撤销）、记忆管理、运行轨迹审计与隐私/Provider 设置；并在今日、趋势、每周复盘与个人中心打通上下文入口。
- **测试**：新增 `AiAgentRuntimeTest`（20 个核心用例全部通过）。

## [V1.5] - 可视化自适应规则引擎与深度训练分析
### 新增
- **通用自适应规则引擎 (`AdaptiveRuleEngine`)**：支持 6 级显式优先级（`SAFETY > USER_EXPLICIT > DAILY_STATE > INTER_SET > BASELINE > PROGRESSION`）、安全规则自动拦截加量、不可变规则版本历史与纯只读 Dry-Run 模拟器。
- **深度训练负荷与关联分析 (`AdvancedAnalyticsEngine`)**：严格拆分 Session RPE 负荷与 Banister TRIMP；新增 5 区间心率时长聚合、力量 RIR 分布、同重量最佳次数趋势与 8 张带散点图的跨模块关联卡片（样本不足硬性显示 `暂无法判断`）。
- **界面**：新增 `AdaptiveRulesScreen`（动作模板 / 规则列表 / 纯只读模拟器）；升级 `TrendsScreen` 与 `DashboardCharts`（新增 `ScatterPlotChart` 与 `HrZoneBreakdownBar`）。
- **测试**：新增 `AdaptiveRuleAndAnalyticsUnitTest`（9 个核心用例全部通过）。

## [V1.4] - 统一多源数据采集、Garmin FIT SDK 与 Health Connect
### 新增
- **Room 数据库升级至 Version 4（38 张表）**：新增 `MIGRATION_3_4` 与 Schema `4.json`，保留 100% 既有历史数据；新增 `external_source_links`、`running_session_details`、`import_batches`、`data_conflict_queue`、`deleted_external_records`、`sync_cursors` 等 14 张新表，并增量扩展 `running_sessions` 与 `body_measurements`。
- **官方 Garmin FIT SDK (`21.171.0`)**：新增 `GarminFitParser`，完整解析 `.fit` 二进制运动记录、三类计时口径（timer/elapsed/moving）、步频口径归一、每公里 Splits、Laps、暂停事件、降采样曲线与本地专用 GPS 轨迹。
- **多源去重与冲突管理**：新增 `CanonicalModels`、`CanonicalValidator`、`DeduplicationEngine`（墓碑 → 精确 ID/Hash → 多维加权评分 → 阈值分流）、`ConflictResolver`（`userModifiedFieldsCsv` 手改绝对优先 + 原始值一键恢复）与 `ImportRepository`（批次历史与一键撤销）。
- **Health Connect 增量同步**：新增 `HealthConnectGateway`、`AndroidHealthConnectGateway`、`HealthConnectSyncManager`（5 类数据独立 Changes API 游标、Token 过期自动 30 天回溯、部分权限降级、外部删除保护）与 `HealthConnectSyncWorker`（可选每 6 小时后台同步）。
- **界面**：新增 `RunningDetailScreen`、`ImportPreviewDialog` 与 `DataSyncScreen`。
- **测试**：新增 `DatabaseMigrationV3ToV4RobolectricTest`、`FitImportAndDedupRobolectricTest`（7 用例）与 `HealthConnectSyncRobolectricTest`（6 用例），全部通过。

## [V1.1 ～ V1.3] - 长期闭环与确定性分析基线
- 阶段化长期计划引擎、自由模式、完整饮食天数、动态 TDEE 估算、9 肌群有效组、估算 1RM 过滤、累积疲劳预警、每周复盘、COROS 文本文件导入、16 个 Agent 工具雏形与 `MIGRATION_2_3`。

## [V1.0] - 初始版本
- Local-First 个人档案、饮食、力量、跑步、身体指标与本地备份恢复。
