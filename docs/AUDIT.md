# BodyOS 阶段零项目全面审查报告 (AUDIT.md)

> 本报告记录从 V1.3 迈向 V1.4～V2.0 升级前对实际代码、数据库 Schema、测试与构建状态的全面盘点，以及本轮升级后的最终核查结果。

## 1. V1.3 基线盘点（升级前状态）

| 审查项 | V1.3 实际代码核查结论 | 差距与 V1.4–V2.0 升级需求 |
| --- | --- | --- |
| **数据库 Schema 与 Migration** | `BodyOsDatabase` 版本 3（24 张表），存在 `MIGRATION_2_3` 且已导出 `2.json`、`3.json`，无破坏性迁移。 | 缺少多源来源链接表、跑步高精度详情表、导入批次表、冲突队列、删除墓碑、增量同步游标、结构化自适应规则/版本表，以及 AI 配置/会话/消息/记忆/提案/轨迹表（需升级至 **v4**）。 |
| **外部数据导入模块** | `CorosWorkoutImporter` 仅支持文本类 `.tcx` / `.gpx` / `.csv` 单文件导入，**不支持二进制 `.fit` 文件**。 | 引入官方 Garmin FIT SDK (`com.garmin:fit:21.171.0`)，支持二进制 `.fit` 解析、批量导入前预览与一键撤销。 |
| **`externalRecordId` / `dedupKey` / `isUserModified`** | V1.3 仅在 `running_sessions` 与 `body_measurements` 中预留了单列字段，未做字段级保护与多源 1:N 映射。 | 升级为 `external_source_links`（N:1 多源映射）、`userModifiedFieldsCsv` 字段级锁、`originalFieldValuesJson` 原始快照与四级去重/冲突队列。 |
| **Health Connect 自动同步** | 仅有占位接口，未集成 Jetpack Health Connect SDK 与 Changes API 增量游标。 | 集成 `androidx.health.connect:connect-client:1.1.0-rc01`，实现 9 项只读权限声明、5 类数据独立游标增量同步与 WorkManager 定期同步。 |
| **自适应规则引擎** | V1.3 已有 4 档疲劳规则与 `adaptive_exercise_templates`，但缺少可视化通用条件/动作规则链、优先级冲突裁决与纯只读模拟器。 | 新增 `AdaptiveRuleEntity`、`AdaptiveRuleVersionEntity`、`AdaptiveRuleEngine` 与 `AdaptiveRulesScreen`（含 Dry-Run 模拟器）。 |
| **确定性统计分析** | `BodyOsAnalyticsEngine` 已实现 7 日均重、完整饮食天数、动态 TDEE、9 肌群容量与基础跨模块关联。 | 扩展 `AdvancedAnalyticsEngine`：严格拆分 sRPE 与 Banister TRIMP、5 区间心率时长、RIR 分布、8 大散点图关联卡片与 `暂无法判断` 硬护栏。 |
| **AI Agent 接口与运行时** | V1.3 仅定义了 16 个只读/建议领域工具接口 (`BodyOsAgentTools`)，无 LLM Provider、无工具调度器、无 Skill/Memory/Approval/Trace 运行时。 | 扩展至 **30 个领域工具**（LLM 仅允许调用 28 个只读/提案工具，直接写库硬拦截），完整落地可选、默认关闭的 AI Agent 运行时与 `AiAssistantScreen`。 |
| **构建与测试基线** | V1.3 具备 37 个通过的单元测试/Robolectric 测试。 | 本轮新增 43 个核心测试，全量达到 **12 个测试套件 / 80 个测试用例 100% 通过**。 |

## 2. 本轮升级后核查状态（V2.0 最终基线）

- **Room 数据库**：版本 **v4**，共 **38 张表**，`MIGRATION_2_3` 与 `MIGRATION_3_4` 均经 Robolectric 真实 SQLite 迁移测试验证，无 `fallbackToDestructiveMigration()`，`app/schemas/com.example.data.local.BodyOsDatabase/{2,3,4}.json` 完整齐备。
- **Local-First 原则**：AI 默认关闭，未配置 API Key 时所有核心功能 100% 离线可用；无任何假数据冒充用户记录。
- **构建产物**：`gradle :app:testDebugUnitTest`（80/80 通过）与 `gradle :app:assembleDebug`（`app-debug.apk` 25,449,479 bytes）均实测通过。
