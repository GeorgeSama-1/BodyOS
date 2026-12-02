# BodyOS 数据模型与迁移规范 (DATA_MODEL.md)

## 1. 数据库总览

- **数据库类**：`com.example.data.local.BodyOsDatabase`
- **当前版本**：**Version 4**（共 **38 张实体表**）
- **导出 Schema**：`app/schemas/com.example.data.local.BodyOsDatabase/{2,3,4}.json`
- **迁移策略**：严禁使用 `fallbackToDestructiveMigration()`；显式维护 `MIGRATION_2_3` 与 `MIGRATION_3_4`，并通过 Robolectric 真实 SQLite 迁移测试验证历史用户数据 100% 保留。

## 2. 实体表分组清单（38 张表）

### A. 档案与设置（2 张）
- `user_profiles`：基础体征、跑力参数、心率阈值（所有未知值严格 `null`）。
- `app_settings`：默认模式、自定义图表开关、协同肌群权重等。

### B. 长期计划与周期（4 张）
- `training_programs`：长期阶段计划（支持减脂/增肌/维持/备赛/力量/恢复/自定义/无结束日期）。
- `workout_templates`：训练课模板。
- `scheduled_workouts`：未来/历史日程排期与状态。
- `plan_change_logs`：计划变更审计日志。

### C. 营养与饮食（6 张）
- `nutrition_target_templates`、`daily_nutrition_targets`（历史不可变目标快照）
- `food_items`、`food_logs`、`meal_templates`、`daily_nutrition_meta`（记录完整度标签：`COMPLETE` / `PARTIAL` / `UNLOGGED`）

### D. 力量训练与动作库（5 张）
- `exercises`、`exercise_prescriptions`、`workout_sessions`、`workout_sets`、`adaptive_exercise_templates`

### E. 跑步与心率区间（2 张 + V1.4 扩展字段）
- `running_sessions`（V4 新增 `startTimeEpochMs`、`endTimeEpochMs`、`timezoneOffsetSec`、`timerDurationSec`、`elapsedDurationSec`、`movingDurationSec`、`avgPowerWatts`、`maxPowerWatts`、`elevationLossM`、`deviceCaloriesKcal`、`cadenceUnit`、`userModifiedFieldsCsv`、`sourceAppName`、`sourceDeviceName`、`lastSyncedAt`、`externalVersion`、`rawFileHash`、`syncStatus`、`importBatchId`、`originalFieldValuesJson`）
- `heart_rate_zone_configs`

### F. 身体指标、恢复、建议与复盘（5 张 + V1.4 扩展字段）
- `body_measurements`（V4 新增 `recordedAtEpochMs`、`userModifiedFieldsCsv`、`sourceAppName`、`lastSyncedAt`、`syncStatus`、`originalFieldValuesJson`）
- `recovery_logs`、`adjustment_rules`、`adjustment_suggestions`、`weekly_reviews`

### G. V1.4 多源数据采集与同步（6 张新增表）
1. `external_source_links`：N:1 外部来源映射表，记录 `source`、`externalRecordId`、`fileHash`、`externalVersion`、`fieldOwnershipJson`、`syncStatus`。
2. `running_session_details`：高精度跑步明细表（外键级联 `running_sessions.id`），存储 `splitsJson`、`lapsJson`、5 条降采样序列 JSON、`pauseEventsJson`、`hrZoneSecondsJson` 与本地专用 `gpsTrackLocalJson`。
3. `import_batches`：批量文件导入与同步批次记录，支撑批次历史展示与一键撤销。
4. `data_conflict_queue`：中等置信度（0.55～0.85）疑似重复队列，记录匹配置信度、原因、候选载荷及人工裁决状态。
5. `deleted_external_records`：外部记录删除墓碑表，防止同步或重导复活用户已删除记录。
6. `sync_cursors`：Health Connect 按类型独立的 Changes API 增量游标、失败重试次数与最后同步摘要。

### H. V1.5 可视化自适应规则引擎（2 张新增表）
7. `adaptive_rules`：结构化规则定义（优先级层级、逻辑运算符 `AND`/`OR`、条件 JSON、动作 JSON、适用范围与版本号）。
8. `adaptive_rule_versions`：不可变规则修改历史快照，每次保存自动递增版本号。

### I. V2.0 AI Agent 运行时（6 张新增表）
9. `ai_agent_configs`：AI 总开关（默认 `false`）、Provider/Endpoint/Model、Tool-Calling 支持标识、Token/轮次上限与细粒度隐私白名单开关（**不存明文 API Key**）。
10. `ai_conversations`：AI 对话会话列表与关联 Skill。
11. `ai_messages`：会话消息记录（角色、内容、工具调用摘要、关联提案 ID）。
12. `ai_memories`：用户可查看/编辑/停用/删除的长期偏好记忆。
13. `ai_proposals`：结构化调整提案（目标实体类型、目标版本快照、调整前/后摘要、修改载荷 JSON、审批状态与结果）。
14. `ai_run_traces`：脱敏运行轨迹（Skill、调用工具名列表、轮次、耗时、估算 Token、最终状态与错误码）。

## 3. MIGRATION_3_4 升级验证摘要

- 使用 `ALTER TABLE` 增量扩展 `running_sessions`（20 列）与 `body_measurements`（6 列），所有既有行保持原值且新增列带有安全默认值或 `NULL`。
- 使用 `CREATE TABLE IF NOT EXISTS` 与对应 `CREATE INDEX IF NOT EXISTS` 创建全部 14 张 v4 新表。
- `DatabaseMigrationV3ToV4RobolectricTest` 验证了从真实 v3 SQLite 构造历史数据并执行 `MIGRATION_3_4` 升级至 v4 后，所有历史跑步、身体指标、饮食、力量记录完好无损，且所有新表与索引可正常读写。
