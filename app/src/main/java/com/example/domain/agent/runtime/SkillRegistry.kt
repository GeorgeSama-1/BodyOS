package com.example.domain.agent.runtime

/**
 * Declarative Skill definitions for the BodyOS AI Agent Runtime (9 specialized skills).
 * Each skill declares its purpose, recommended tool sequence, minimum data caveats,
 * forbidden behaviors, and expected structured output format.
 */
data class AgentSkillSpec(
    val id: String,
    val title: String,
    val shortPrompt: String,
    val description: String,
    val requiredTools: List<String>,
    val minDataRequirements: String,
    val forbiddenBehaviors: List<String>,
    val outputSections: List<String>
)

object SkillRegistry {

    val allSkills: List<AgentSkillSpec> = listOf(
        AgentSkillSpec(
            id = "weekly-review",
            title = "每周复盘解读",
            shortPrompt = "请结合我最近7天的训练、跑步、饮食、体重与恢复数据，做一次完整的本周复盘解读。",
            description = "对确定性周报引擎产出的数据进行深度解读，识别亮点、短板与下周建议。",
            requiredTools = listOf(
                "getCurrentPhase",
                "getWeeklyReport",
                "getWeightTrend",
                "getNutritionSummary",
                "getNutritionCompleteness",
                "getRunningSummary",
                "getTrainingLoad",
                "getRecoveryTrend"
            ),
            minDataRequirements = "至少需先查询本周周报和饮食完整度；若体重<3次或饮食完整度<70%，必须明示结论可信度受限。",
            forbiddenBehaviors = listOf(
                "禁止自己重算或编造体重均值、配速和热量缺口",
                "禁止在数据不足时给出激进的热量调整建议",
                "禁止直接写入计划或营养目标，调整需通过 propose* 工具生成待确认提案"
            ),
            outputSections = listOf("结论摘要", "引用数据与完整度", "关键发现与亮点", "下周可执行建议", "风险与限制说明")
        ),
        AgentSkillSpec(
            id = "nutrition-analysis",
            title = "饮食与营养分析",
            shortPrompt = "分析我近14天的饮食记录完整度、热量与蛋白/碳水/脂肪达标情况，并结合体重趋势给出建议。",
            description = "评估营养记录完整度、热量缺口、三大营养素结构以及与体重变化的关系。",
            requiredTools = listOf(
                "getCurrentPhase",
                "getNutritionSummary",
                "getNutritionCompleteness",
                "getNutritionTargets",
                "getWeightTrend"
            ),
            minDataRequirements = "必须严格区分“未记录日”“不完整记录日”和“0摄入日”，不得将未记录当作0摄入。",
            forbiddenBehaviors = listOf(
                "禁止忽略不完整记录日直接下结论",
                "禁止直接修改历史或未来营养目标"
            ),
            outputSections = listOf("饮食记录质量", "热量与宏量达成", "体重关联分析", "具体改进建议", "注意事项")
        ),
        AgentSkillSpec(
            id = "strength-analysis",
            title = "力量训练分析",
            shortPrompt = "评估我近期的力量训练执行情况、关键动作表现趋势与 RIR 强度分布。",
            description = "检查力量完成率、主要复合动作同重量次数/e1RM趋势与 RIR 疲劳控制。",
            requiredTools = listOf(
                "getWorkoutHistory",
                "getTrainingLoad",
                "getExercisePerformanceTrend",
                "getRecoveryTrend"
            ),
            minDataRequirements = "注意区分哑铃单只、双侧总重、自重和插片负重，不得跨类型直接对比重量。",
            forbiddenBehaviors = listOf(
                "禁止在存在疼痛/不适时建议加重",
                "禁止将高次数(>10次)估算 1RM 当作精确最大力量"
            ),
            outputSections = listOf("力量执行概览", "关键动作趋势", "RIR 与强度控制", "下阶段力量建议", "安全提醒")
        ),
        AgentSkillSpec(
            id = "running-analysis",
            title = "跑步训练分析",
            shortPrompt = "分析我近期的跑量、配速与心率区间分布、sRPE 与 TRIMP 负荷以及长距离占比。",
            description = "综合分析跑量变化、距离加权配速、心率区间分布及负荷趋势。",
            requiredTools = listOf(
                "getRunningSummary",
                "getRunningIntensityDistribution",
                "getTrainingLoad",
                "getRecoveryTrend"
            ),
            minDataRequirements = "必须区分 Timer Time / Elapsed Time / Moving Time，并说明 sRPE 与 TRIMP 是两套独立负荷指标。",
            forbiddenBehaviors = listOf(
                "禁止把 sRPE 与 TRIMP 相加或混用",
                "禁止未经授权访问或索取原始 GPS 坐标轨迹"
            ),
            outputSections = listOf("跑量与配速概览", "强度与心率分布", "负荷与急慢性比", "下周跑步建议", "损伤预防提醒")
        ),
        AgentSkillSpec(
            id = "fatigue-management",
            title = "疲劳与恢复评估",
            shortPrompt = "结合我最近的睡眠、静息心率、主观疲劳和训练负荷，评估我的恢复状态与今日准备度。",
            description = "识别过度疲劳信号、睡眠不足、静息心率抬升与连续高负荷风险。",
            requiredTools = listOf(
                "evaluateTrainingReadiness",
                "getRecoveryTrend",
                "getTrainingLoad",
                "getAdaptiveRules"
            ),
            minDataRequirements = "优先核查疼痛/不适记录与近7天睡眠/静息心率偏离基线情况。",
            forbiddenBehaviors = listOf(
                "禁止在严重疲劳或明确疼痛时鼓励硬撑或递增负荷",
                "禁止给出医疗诊断，必要时提示咨询专业医师"
            ),
            outputSections = listOf("今日准备度", "恢复信号分析", "负荷与疲劳匹配度", "恢复与减量建议", "安全边界")
        ),
        AgentSkillSpec(
            id = "fat-loss-plateau",
            title = "减脂平台期排查",
            shortPrompt = "帮我排查最近体重变化停滞的可能原因（饮食完整度、热量、步数/跑量、睡眠或水分波动）。",
            description = "结合 7 日移动平均体重、饮食完整度、跨模块相关性与阶段目标系统性排查平台期。",
            requiredTools = listOf(
                "getCurrentPhase",
                "getWeightTrend",
                "getNutritionSummary",
                "getNutritionCompleteness",
                "getRunningSummary",
                "getCrossModuleAnalysis"
            ),
            minDataRequirements = "需要至少 14 天体重与饮食数据才可讨论平台期；不足时需先提示补齐记录。",
            forbiddenBehaviors = listOf(
                "禁止用单日体重波动判定平台期",
                "禁止给出极端低热量或极速减重方案"
            ),
            outputSections = listOf("趋势确认", "可能原因排查", "数据完整度评估", "稳妥调整建议", "观察指标")
        ),
        AgentSkillSpec(
            id = "training-adjustment",
            title = "今日训练微调建议",
            shortPrompt = "根据我今天的状态和自适应规则引擎，模拟并建议今天力量/跑步训练应如何调整。",
            description = "调用准备度评估与规则模拟器，必要时通过提案工具生成待用户确认的调整方案。",
            requiredTools = listOf(
                "evaluateTrainingReadiness",
                "getAdaptiveRules",
                "simulateTrainingAdjustment",
                "proposeTrainingAdjustment"
            ),
            minDataRequirements = "先用 simulateTrainingAdjustment 获取确定性规则引擎结果，再向用户解释。",
            forbiddenBehaviors = listOf(
                "禁止绕过安全规则（疼痛/严重疲劳优先于进阶）",
                "禁止声称计划已自动修改"
            ),
            outputSections = listOf("状态与命中规则", "模拟调整方案", "原因说明", "待确认提案", "风险提示")
        ),
        AgentSkillSpec(
            id = "phase-review",
            title = "阶段评估与切换建议",
            shortPrompt = "评估我当前所处的训练阶段进度，分析是否适合继续当前阶段、安排减量周或切换阶段。",
            description = "审查当前 Program 与 Phase 目标达成度、趋势与恢复压力，提供长期阶段规划建议。",
            requiredTools = listOf(
                "getActivePlan",
                "getCurrentPhase",
                "getWeightTrend",
                "getRunningSummary",
                "getTrainingLoad",
                "getRecoveryTrend"
            ),
            minDataRequirements = "基于真实 Program/Phase 配置分析，不假设固定 12 周限制。",
            forbiddenBehaviors = listOf(
                "禁止硬编码 12 周结束逻辑",
                "禁止未经用户确认修改阶段计划"
            ),
            outputSections = listOf("当前阶段进度", "核心指标达成度", "阶段切换评估", "备选路径建议", "风险与前提")
        ),
        AgentSkillSpec(
            id = "data-quality-review",
            title = "数据导入与质量体检",
            shortPrompt = "检查我目前的数据导入来源、待处理冲突、Health Connect 同步状态和饮食记录完整度。",
            description = "审计多源数据一致性、同步游标异常、冲突队列和记录缺口。",
            requiredTools = listOf(
                "getImportDataQuality",
                "getNutritionCompleteness",
                "getBodyMeasurements"
            ),
            minDataRequirements = "基于导入批次、冲突记录和同步状态客观汇报。",
            forbiddenBehaviors = listOf(
                "禁止捏造未发生的数据错误",
                "禁止要求用户关闭隐私保护"
            ),
            outputSections = listOf("数据源健康度", "冲突与同步状态", "饮食与指标完整度", "数据维护建议")
        )
    )

    fun getSkillById(id: String?): AgentSkillSpec? =
        if (id.isNullOrBlank()) null else allSkills.firstOrNull { it.id == id }

    fun renderSkillGuidance(skill: AgentSkillSpec): String = buildString {
        appendLine("【当前激活技能：${skill.title} (${skill.id})】")
        appendLine("目标：${skill.description}")
        appendLine("推荐调用工具：${skill.requiredTools.joinToString(", ")}")
        appendLine("最小数据要求：${skill.minDataRequirements}")
        appendLine("禁止行为：")
        skill.forbiddenBehaviors.forEach { appendLine("- $it") }
        appendLine("建议输出结构：${skill.outputSections.joinToString(" → ")}")
    }
}
