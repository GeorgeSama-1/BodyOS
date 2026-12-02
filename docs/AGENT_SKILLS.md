# BodyOS 内置领域 Skills 清册 (AGENT_SKILLS.md)

## 1. Skill 机制设计

BodyOS V2.0 在 `SkillRegistry.kt` 中内置 **9 个专业领域 Skill**。每个 Skill 均显式定义：
- `id` 与中文名称、简介；
- 专属 `systemPromptGuidance`（指导分析步骤、输出结构与医学/运动科学审慎声明）；
- `allowedToolNames`（最小权限工具子集，避免无关工具干扰）；
- `requiredOutputSections`（结构化输出骨架，要求给出数据依据、局限性/样本不足说明和下一步建议）。

用户在「AI 助手」页可一键切换 Skill，也可从「今日」「趋势」「每周复盘」「个人中心」的上下文入口直达对应 Skill。

## 2. 9 大内置 Skill 明细

| # | Skill ID | 中文名称 | 核心场景 | 典型调用工具子集 |
| --- | --- | --- | --- | --- |
| 1 | `weekly-review` | 智能周复盘 | 汇总本周饮食、体重、力量、跑步、恢复与数据完整度，生成结构化周总结与下周调整提案 | `getWeeklyReviewReport`, `getDataQualitySummary`, `getBodyMetricsTrend`, `getNutritionSummary`, `getRunningLoadAnalytics`, `proposeNutritionTargetAdjustment` |
| 2 | `today-workout-advisor` | 今日训练决策 | 结合今日日程、睡眠、静息心率、近期跑量与自适应规则模拟，给出今日训练执行建议 | `getTodayOverview`, `getRecoveryTrend`, `getAdaptiveRulesSummary`, `simulateAdaptiveRules`, `proposeScheduleChange` |
| 3 | `fat-loss-plateau` | 减脂平台期诊断 | 排查体重停滞是否由饮食记录不完整、水分/碳水波动、腰围变化或 TDEE 下调导致 | `getDataQualitySummary`, `getBodyMetricsTrend`, `getNutritionSummary`, `getDynamicTdeeEstimate`, `getCrossModuleCorrelations`, `proposeNutritionTargetAdjustment` |
| 4 | `running-strength-balance` | 跑力与力量平衡 | 评估跑步负荷（sRPE / TRIMP）与下肢/全身力量训练的干扰效应及排期冲突 | `getRunningLoadAnalytics`, `getStrengthLoadAndRirSummary`, `getMuscleGroupVolumeSummary`, `getCrossModuleCorrelations`, `proposeScheduleChange` |
| 5 | `nutrition-diagnosis` | 饮食与蛋白诊断 | 诊断完整饮食天数、蛋白质达标稳定性、训练日/休息日碳水分配及动态 TDEE 缺口 | `getNutritionSummary`, `getDynamicTdeeEstimate`, `getMealLogDetail`, `getCurrentPhase`, `proposeNutritionTargetAdjustment` |
| 6 | `recovery-fatigue-check` | 恢复与疲劳评估 | 综合静息心率趋势、睡眠时长、连续力量表现下滑与高强度跑占比，给出减载建议 | `getRecoveryTrend`, `getRunningLoadAnalytics`, `getStrengthLoadAndRirSummary`, `simulateAdaptiveRules`, `proposeScheduleChange` |
| 7 | `phase-transition-planner` | 阶段切换规划 | 评估是否达到阶段评估节点，协助设计减脂→维持/增肌/备赛的过渡策略 | `getCurrentPhase`, `getUserProfileSummary`, `getBodyMetricsTrend`, `getDynamicTdeeEstimate`, `proposeNutritionTargetAdjustment` |
| 8 | `rule-coach` | 自适应规则教练 | 解读现有规则链优先级，帮助用户通过纯只读模拟器验证新规则并生成规则更新提案 | `getAdaptiveRulesSummary`, `simulateAdaptiveRules`, `getStrengthLoadAndRirSummary`, `proposeAdaptiveRuleUpdate` |
| 9 | `data-audit-helper` | 数据同步与质量体检 | 检查 Health Connect 同步状态、待处理冲突队列与各维度数据覆盖率，指导补录与清理 | `getDataQualitySummary`, `getRunningSyncAndConflictStatus`, `getPendingAdjustmentsAndProposals` |

## 3. 安全与严谨性护栏

所有 Skill 共享以下硬性规则：
1. **样本不足不硬下结论**：当工具返回 `isSufficient = false` 或完整饮食/体重天数不足时，必须先指出样本不足，不得捏造趋势。
2. **禁止医疗诊断**：遇到疼痛、异常静息心率飙升或伤病风险时，仅提供降载/暂停训练与就医参考，不输出医学诊断。
3. **修改必须走提案**：如需调整热量、排期或规则，只能调用 `propose*` 工具生成待审批卡片，并在回复中明确提示用户审核确认。
