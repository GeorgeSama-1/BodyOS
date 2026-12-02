# BodyOS — 架构与产品设计文档

## 1. 产品定位与核心原则
- **定位**：Local-first 个人长期运动、力量训练、跑步、饮食营养、身体指标与恢复管理系统。
- **长期灵活性**：12周减脂计划仅为可编辑的初始化模板；系统无硬编码周期，支持减脂/增肌/维持/备赛/力量/恢复/自定义/无限期阶段及无计划自由记录。
- **数据不可变性**：计划模板、当前计划、计划任务、实际执行记录四层分离；食物记录与历史营养目标采用快照机制，修改未来配置绝不污染历史数据。
- **完全离线**：核心能力 100% 基于本地 Room + DataStore，不依赖网络与外部服务；预留同步/Health Connect/导入/AI 分析接口。

## 2. 分层架构
- **UI Layer (`ui/`)**：Jetpack Compose + Material 3（深色运动看板默认，支持浅色与跟随系统）+ `ViewModel` + `StateFlow`。所有页面与组件严格遵循 [`docs/UI_UX_GUIDELINES.md`](docs/UI_UX_GUIDELINES.md) 与 [`docs/DESIGN_SYSTEM.md`](docs/DESIGN_SYSTEM.md)（P0/P1/P2 渐进式披露、智能组件选型、键盘安全底部表单与统一语义色 Token）。
- **Domain Layer (`domain/`)**：
  - `engine/PlanEngine.kt`：Program → Phase → Week → Day → Session 计划编排、延长/缩短、无限期维持切换、调期/交换/跳过/补做、版本修订。
  - `engine/NutritionTargetResolver.kt`：按优先级（日期覆盖 > 训练日类型 > 星期规则 > 当前阶段 > 全局默认）解析每日营养目标并支持历史锁定快照。
  - `engine/AdaptiveTrainingEngine.kt` & `AdaptiveRuleEngine.kt`：可视化优先级规则链、只读模拟器与训前/组间自适应负荷建议（卧推及通用动作）。
  - `engine/HeartRateZoneCalculator.kt`：独立维护最大心率百分比、储备心率法、乳酸阈心率法与自定义区间模型。
  - `engine/DynamicAdjustmentEngine.kt` & `CorrelationAnalysisEngine.kt`：基于可配置规则表与 8 项跨模块关联分析生成热量/训练调整建议（仅建议，不自动改目标）。
  - `agent/`：可选的本地优先 AI Agent 运行时、只读/提案型领域工具接口、脱敏追踪与用户确认闸门。
- **Data Layer (`data/`)**：Room Database（正式版本 `Migration`）+ DataStore Preferences + Health Connect / 多格式手表文件导入去重引擎 + Repositories + 幂等 `InitialDataSeeder` + JSON/CSV `BackupExportManager`。

## 3. 页面路由
底部 5 主导航：
1. `today`（今日）— 今日概览、计划进度、热量余量、恢复状态、未完成训练恢复横幅、快速录入。
2. `training`（训练）— 训练日历、力量/跑步任务调度（移动/交换/跳过/补做）、动作库、模板、历史与 PB。
3. `nutrition`（饮食）— 热量与三大营养素、分餐记录、常用模板（肉包+鸡蛋 / 馒头+鸡蛋+牛奶+蔬菜）、食物库与来源标注、目标规则。
4. `trends`（趋势）— 7天/30天/90天/半年/一年趋势图（体重+7日均值、腰围、热量蛋白、力量e1RM与肌群组数、跑量/配速心率、静息心率/睡眠）、8 项跨模块关联分析与动态热量调整建议卡片。
5. `profile`（我的）— 个人档案与运动基准编辑、数据同步/自适应规则/AI 助手分组入口、长期计划引擎管理、身体围度与本地照片、JSON 备份恢复与 CSV 导出、主题与单位设置。

二级页面：
- `active_workout/{sessionId}`：训练中记录页（搜索选动作、训前自适应评估、单手大触控加减、RIR/RPE 可选、分段步长切换、持久化组间倒计时、断点续训）。
- `running_detail/{runId}`：跑步详情页（计时口径拆解、心率区间、降采样曲线、分段/计圈折叠明细、多源追溯与字段恢复）。
- `plan_manager`：长期计划与阶段/修订管理页。
- `weekly_review`：每周自动复盘与快照重算页。
- `data_sync`：Health Connect 同步、手表文件批量导入与跨源冲突处理页。
- `adaptive_rules`：自适应动作模板、优先级规则链与只读模拟器页。
- `ai_assistant`：可选 AI 智能分析助手、隐私细粒度授权、记忆管理与脱敏追踪页。

## 4. 数据库 ER 概要
- `user_profiles` (1) — `goals` (N)
- `programs` (1) — `program_phases` (N) — `scheduled_workouts` (N) — `plan_revisions` (N)
- `plan_templates` / `workout_templates` (1) — `exercise_prescriptions` (N) — `exercises` (1)
- `scheduled_workouts` (0..1) — `workout_sessions` (1) — `workout_sets` (N)
- `scheduled_workouts` (0..1) — `running_sessions` (1)
- `foods` (1) — `meal_template_items` (N) — `meal_templates` (1)
- `food_logs`（保存每条记录当时营养快照，独立于后续 `foods` 编辑）
- `nutrition_targets`（多层级规则，含生效起始日）+ `daily_nutrition_targets`（历史日快照）
- `body_measurements` / `recovery_logs` / `heart_rate_zone_configs`
- `adjustment_rules` / `adjustment_suggestions` / `app_settings`
