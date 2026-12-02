# BodyOS 系统架构设计 (ARCHITECTURE.md)

## 1. 总体分层架构

BodyOS 采用清晰的 **Clean Architecture + MVVM + Local-First** 分层架构，所有核心计算与持久化不依赖云端：

```text
┌─────────────────────────────────────────────────────────────────────────┐
│ UI Layer (Jetpack Compose + Material 3 + Navigation Compose)            │
│  TodayScreen │ TrainingScreen │ RunningDetailScreen │ AdaptiveRules     │
│  NutritionScreen │ TrendsScreen │ WeeklyReview │ Profile │ DataSync     │
│  AiAssistantScreen │ ImportPreviewDialog │ DashboardCharts              │
└───────────────────────────────┬─────────────────────────────────────────┘
                                │ StateFlow / ViewModel (AppContainer DI)
┌───────────────────────────────▼─────────────────────────────────────────┐
│ Domain Layer (纯 Kotlin 确定性引擎 + 可选 AI Agent 运行时)               │
│  • PlanEngine / DynamicAdjustmentEngine / HeartRateZoneCalculator       │
│  • AdaptiveRuleEngine (6级优先级规则链 + Dry-Run 模拟器)                 │
│  • BodyOsAnalyticsEngine & AdvancedAnalyticsEngine (sRPE/TRIMP/8关联)   │
│  • WeeklyReviewEngine                                                   │
│  • BodyOsAgentTools (30个结构化领域接口)                                 │
│  • AI Agent Runtime: LlmProvider / SkillRegistry / ToolDispatcher /     │
│    ContextBuilder / MemoryManager / ApprovalManager / AgentRunManager   │
└───────────────────────────────┬─────────────────────────────────────────┘
                                │ Repository Interfaces & Data Gateways
┌───────────────────────────────▼─────────────────────────────────────────┐
│ Data Layer (Room v4 · 38 Tables + Health Connect + FIT SDK + Keystore)  │
│  • Repositories: Profile / Plan / Nutrition / Training / Metrics /      │
│                  ImportRepository / BackupRestoreManager                │
│  • Ingestion: GarminFitParser (Garmin SDK 21.171.0) /                   │
│               CorosWorkoutImporter / WorkoutFileImporter /              │
│               CanonicalValidator / DeduplicationEngine / ConflictResolver│
│  • Health Connect: HealthConnectGateway / AndroidHealthConnectGateway / │
│                    HealthConnectSyncManager / HealthConnectSyncWorker   │
│  • Security: ApiKeySecureStore (Android Keystore AES-256-GCM)           │
└─────────────────────────────────────────────────────────────────────────┘
```

## 2. 核心架构不变量（Architecture Invariants）

1. **计算与 AI 严格分离**：所有数值统计（7 日移动平均体重、动态 TDEE、估算 1RM、9 肌群有效组、sRPE、Banister TRIMP、Pearson 相关性、自适应负荷计算）均在确定性 Kotlin 引擎中完成；AI Agent 严禁自行估算或直接读写 DAO。
2. **计划与执行严格分离**：训练模板 (`workout_templates` / `exercise_prescriptions`) 与每日实际执行记录 (`workout_sessions` / `workout_sets`) 独立存储；历史日期的营养目标保存不可变快照 (`daily_nutrition_targets`)，任何新计划或采纳的调整建议仅对 `effectiveDateIso` 及未来生效。
3. **多源数据与用户编辑共存**：通过 `external_source_links` 实现多源 N:1 绑定，通过 `userModifiedFieldsCsv` 与 `originalFieldValuesJson` 实现字段级保护与一键回退。
4. **单向依赖与手工构造注入**：由 `BodyOsApplication.AppContainer` 统一装配所有 DAO、Repository、引擎与 Agent 运行时，保持编译轻量化与 Robolectric 测试高度可控。

## 3. 导航拓扑 (`BodyOsNav.kt`)

- **底部 5 主标签**：`today`、`training`、`nutrition`、`trends`、`profile`
- **二级功能路由**（均配置 `BackHandler` 与清晰返回导航）：
  - `weekly_review`（每周复盘）
  - `running_detail/{runId}`（高精度跑步详情与字段恢复）
  - `data_sync`（Health Connect 增量同步、SAF 批量导入、冲突队列与批次撤销）
  - `adaptive_rules`（动作 4 档模板、规则链可视化管理与纯只读规则模拟器）
  - `ai_assistant?skillId={skillId}`（AI 助手对话、提案审批、记忆、轨迹与安全设置）

## 4. 关键依赖与版本基线

- **Kotlin / Compose / Material 3 / Navigation Compose / Room (KSP)**：沿用项目稳定版本组，保持 `minSdk = 24`。
- **Garmin FIT SDK**：`com.garmin:fit:21.171.0`（官方二进制 `.fit` 解码/编码）。
- **Jetpack Health Connect**：`androidx.health.connect:connect-client:1.1.0-rc01`（只读增量同步）。
- **WorkManager**：`androidx.work:work-runtime-ktx:2.10.0`（可选后台定期同步）。
- **OkHttp & Moshi**：`com.squareup.okhttp3:okhttp:4.12.0` 与 Moshi（JSON 序列化与 OpenAI 兼容端点通讯）。
