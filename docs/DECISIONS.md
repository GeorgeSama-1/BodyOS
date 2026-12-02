# BodyOS 架构与工程决策记录（DECISIONS / ADR）

本文档记录 V1.1～V1.3 持续迭代过程中的关键技术与产品决策、备选方案权衡及最终理由。

---

## ADR-001：坚持纯本地 Room + DataStore + 手动依赖容器（不引入 Hilt / 云后端）
- **背景**：项目定位为 Local-First 原生 Android 个人管理系统，需保证核心能力完全离线、快速编译与长期可维护。
- **决策**：继续使用 `BodyOsApplication` 手动构造依赖图（Database → DAO → Engine → Repository → AgentTools），不引入 Hilt 或外部网络后端；仅通过 `ExtensionPorts.kt` 与 `BodyOsAgentTools.kt` 预留未来扩展边界。
- **权衡**：减少了 KSP 注解生成开销与构建复杂度，同时保持清晰的构造器注入，便于 Robolectric / JVM 单测直接实例化任意引擎或仓储。

## ADR-002：所有 Room DAO 统一采用 `@Upsert` 替代 `OnConflictStrategy.REPLACE`
- **背景**：V1.0 中曾出现 `@Insert(onConflict = REPLACE)` 在 SQLite 底层以 `DELETE + INSERT` 执行，进而触发外键 `ON DELETE CASCADE` 导致子记录被隐式级联删除的隐患。
- **决策**：全部 DAO 写入统一迁移为 Room `@Upsert`（底层使用 `INSERT ... ON CONFLICT DO UPDATE`），仅在幂等初始化处保留 `OnConflictStrategy.IGNORE`。
- **结果**：杜绝外键级联误删，保证父表更新不破坏子表历史快照。

## ADR-003：Room v2 → v3 严格采用增量非破坏性 `MIGRATION_2_3` 并用 `2.json` 实测验证
- **背景**：V1.1～V1.3 需新增 4 张表与多张现有表的扩展列，且严禁通过删除数据库或 `fallbackToDestructiveMigration()` 迁移。
- **决策**：所有现有表仅采用 `ALTER TABLE ... ADD COLUMN` 搭配安全默认值；新建 `food_servings`、`daily_nutrition_meta`、`adaptive_exercise_templates`、`weekly_reports`；使用 Room 自动导出的 `app/schemas/.../2.json` 在 Robolectric 中构造真实 SQLite v2 文件，再由 Room v3 执行 `MIGRATION_2_3` 并通过完整 Schema 校验。

## ADR-004：将统计分析从 `TrendsViewModel` 完整抽离至纯确定性 `BodyOsAnalyticsEngine`
- **背景**：V1.0 统计逻辑分散在 ViewModel 中，7 日均重按列表条数滑窗而非自然日滑窗，难以单元测试且存在缺失日偏差。
- **决策**：抽离纯 Kotlin 单例 `BodyOsAnalyticsEngine`，实现自然日 7 日均重、动态 TDEE 区间反推、受限 Epley 1RM（1～12 次且 RIR≤4）、9 大肌群主/辅权重、距离加权跑步配速、≥3 次累积疲劳识别及带最小样本守卫（≥5 组）的 5 组跨模块相关性。

## ADR-005：动态营养建议采纳/撤销同步偏移 `GLOBAL_DEFAULT` 与活跃 `TRAINING_DAY_TYPE` 规则
- **背景**：在默认开启碳循环（`carbCyclingEnabled = true`）时，`TRAINING_DAY_TYPE`（休息日/单项日/双项日/长距离日）解析优先级高于 `GLOBAL_DEFAULT`。若采纳热量调整建议仅更新 `GLOBAL_DEFAULT`，则碳循环日期的当日目标不会生效。
- **决策**：`MetricsRepository.decideSuggestion` 与 `revokeSuggestion` 在 Room 事务中先锁定历史日期快照（`lockPastDailyTargets`），再同步以 `effectiveFromDateIso = todayIso` 按相同热量偏移量更新 `GLOBAL_DEFAULT` 及所有活跃 `TRAINING_DAY_TYPE` 规则，既保留碳循环日间差值，又确保采纳/撤销即时生效且不改写历史。

## ADR-006：卧推自适应从硬编码迁移至数据驱动 `AdaptiveExerciseTemplateEntity`
- **背景**：V1.0 卧推疲劳方案硬编码于 `AdaptiveTrainingEngine`，难以扩展至其他动作或随能力提升调整。
- **决策**：新增 `adaptive_exercise_templates` 表，在初始化时种子化 5 条可编辑卧推自适应记录；引擎优先读取数据库模板，无专属模板时再按相对比例与可配置杠铃片步长（1.25/2.5/5.0kg）动态换算。

## ADR-007：离线手表导入优先支持 SAF GPX / TCX / 高驰 CSV（零高危权限）
- **背景**：用户希望导入高驰（COROS）等运动手表跑步记录，同时需遵守 Google Play 零广域存储权限政策。
- **决策**：通过 Android Storage Access Framework (`ActivityResultContracts.OpenDocument`) 读取用户主动选择的 GPX / TCX / CSV 文件，由 `WorkoutFileImporter` 离线解析并通过确定性 `dedupKey` 防止重复导入；无需任何存储权限，亦不依赖第三方云 OAuth。

## ADR-008：保留 16 个确定性 `BodyOsAgentTools` 领域工具层，严格执行写入确认门控
- **背景**：为未来接入本地或外部 AI 教练/Agent 预留规范接口，同时坚持第一阶段零外部 LLM 调用与用户绝对控制权。
- **决策**：定义 15 个只读查询/建议生成方法 + 1 个显式确认写入方法 `applyConfirmedSuggestion(suggestionId, userConfirmed = ...)`，任何 `userConfirmed = false` 的写入请求均在领域层强制拦截。
