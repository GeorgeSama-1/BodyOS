# BodyOS Agent 领域工具接口清册 (AGENT_TOOLS.md)

## 1. 工具设计原则

`BodyOsAgentTools.kt` 共提供 **30 个结构化领域接口**，在 `ToolRegistryAndDispatcher.kt` 中严格划分为两类：
- **28 个允许向 LLM 暴露的工具**：仅包含只读查询（24 个）与提案生成（4 个，仅创建 `PENDING` 状态的 `AiProposalEntity`，不修改真实业务表）。
- **2 个禁止 LLM 直接调用的写/执行接口**（如 `applyConfirmedSuggestion`、`markSuggestionStatus` 等）：在 `ToolDispatcher` 层硬编码拦截，若模型幻觉或 Prompt 注入试图调用，立即返回 `BLOCKED_DIRECT_WRITE` 拒绝。

## 2. 完整工具清单

### A. 档案、计划与每日快照（只读）
1. `getUserProfileSummary`：返回年龄、身高、当前体重、目标类型、静息/最大/乳酸阈心率（缺失为 `null`）。
2. `getCurrentPhase`：返回当前活跃阶段计划（阶段类型、名称、起止日期、周次、目标体重区间、当前营养模板）。
3. `getTodayOverview`：返回今日日期、今日训练日程、今日饮食摄入进度、今日体重/睡眠/静息心率状态。
4. `getUpcomingSchedule`：返回未来 N 天计划训练安排（日期、课型、模板名、状态）。
5. `getDataQualitySummary`：评估指定区间内体重记录频次、完整饮食天数、睡眠与心率覆盖率，供 AI 先评估数据充分性。

### B. 身体指标与营养（只读）
6. `getBodyMetricsTrend`：返回指定天数内原始体重、7 日移动平均体重、14 日变化率、腰围趋势。
7. `getNutritionSummary`：返回指定区间完整记录天数、日均热量/蛋白质/碳水/脂肪、达标率、训练日/休息日对比。
8. `getDynamicTdeeEstimate`：返回确定性引擎计算的动态 TDEE 区间估算、中心值、完整度与不确定性说明。
9. `getMealLogDetail`：按日查看脱敏后的餐次汇总（受 `allowNutritionLogs` 隐私开关管控）。

### C. 力量训练与自适应规则（只读）
10. `getStrengthExerciseHistory`：返回指定动作近期完成组、估算 1RM 趋势、最佳重量/次数与平均 RIR。
11. `getMuscleGroupVolumeSummary`：返回 9 大肌群近期有效组数（主练 1.0 + 协同权重）。
12. `getStrengthLoadAndRirSummary`：返回近期力量训练 RIR 分布、同重量最佳次数趋势与自适应调整频次。
13. `getAdaptiveRulesSummary`：返回当前已启用的自适应规则列表、优先级层级与版本号。
14. `simulateAdaptiveRules`：调用 `AdaptiveRuleEngine.simulate(...)` 执行纯只读 Dry-Run 推演，返回调整前后对比与命中规则链（绝不写库）。

### D. 跑步训练与负荷（只读）
15. `getRunningSummary`：返回指定天数内总跑量、距离加权均配速、跑步次数、每周跑量柱状汇总。
16. `getRunningLoadAnalytics`：返回**严格分离的** Session RPE 负荷与 Banister TRIMP 负荷、5 区间心率时长、急慢性跑量比与说明。
17. `getRunningSessionDetail`：返回单次跑步的配速/心率/步频/功率/每公里 Splits 汇总（**严格剥离本地 GPS 经纬度坐标**）。
18. `getRunningSyncAndConflictStatus`：返回 Health Connect 游标状态、最近导入批次和待处理冲突数量。

### E. 恢复、关联分析与周复盘（只读）
19. `getRecoveryTrend`：返回静息心率、睡眠时长、主观疲劳/精力与累积疲劳预警状态。
20. `getCrossModuleCorrelations`：返回 8 大跨模块关联分析卡片（含样本量、Pearson r、是否满足最小样本阈值；不足则明确返回 `暂无法判断`）。
21. `getWeeklyReviewReport`：返回指定周的完整确定性周复盘报告快照。
22. `getPendingAdjustmentsAndProposals`：列出当前待确认的营养调整建议与 AI 提案。
23. `getActiveMemories`：读取当前已启用的用户长期偏好记忆（供 AI 保持上下文一致）。
24. `getAvailableSkills`：返回系统支持的 9 个领域 Skill 元信息。

### F. 提案草稿生成工具（仅生成 PENDING 提案，不改业务表）
25. `proposeNutritionTargetAdjustment`：生成营养热量/三大营养素调整提案（含生效日期、当前值、建议值、依据与目标版本快照）。
26. `proposeScheduleChange`：生成未来某日或某周训练日程调整提案（如将高强度跑降级为恢复跑或调休）。
27. `proposeAdaptiveRuleUpdate`：生成新增或微调自适应规则的提案（含条件与动作 JSON）。
28. `proposeMemoryCandidate`：生成一条长期偏好记忆候选，需用户在 UI 确认后才写入 `ai_memories`。

### G. 内部受保护写接口（禁止 LLM 调用，仅限 UI 审批流调用）
29. `applyConfirmedSuggestion`：由 `ApprovalManager` 在用户显式点击「采纳 / 微调采纳」后调用，校验状态与版本后更新未来目标。
30. `rejectOrRevokeSuggestion`：由 `ApprovalManager` 在用户点击「拒绝 / 撤销」后调用，恢复调整前快照并记录审计日志。
