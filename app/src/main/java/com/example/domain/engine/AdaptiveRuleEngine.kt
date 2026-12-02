package com.example.domain.engine

import com.example.data.local.dao.AdaptiveRuleDao
import com.example.data.local.entity.AdaptiveRuleEntity
import com.example.data.local.entity.AdaptiveRuleVersionEntity
import com.example.domain.model.AdaptiveRuleActionType
import com.example.domain.model.FatigueLevel
import com.example.domain.model.RuleLogicOperator
import com.example.domain.model.RulePriorityTier
import com.example.domain.model.WeightMeasureType
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

@JsonClass(generateAdapter = true)
data class AdaptiveRuleCondition(
    val field: String, // SLEEP_HOURS, TODAY_RUN_KM, RECENT_3D_RUN_KM, FATIGUE_LEVEL, RESTING_HR_DELTA, SORENESS_LEVEL, HAS_PAIN, LAST_SET_RIR, LAST_SET_RPE, CONSECUTIVE_SUCCESS_SESSIONS
    val operator: String, // LT, LTE, GT, GTE, EQ, NEQ, IS_TRUE, IS_FALSE
    val numericValue: Double? = null,
    val stringValue: String? = null
)

@JsonClass(generateAdapter = true)
data class AdaptiveRuleAction(
    val actionType: String, // AdaptiveRuleActionType.name
    val numericDelta: Double? = null, // e.g., -2.5 kg, -10.0 pct, -1 sets, +30 sec
    val targetValue: String? = null, // e.g., substitute exercise name
    val note: String = ""
)

data class RuleSimulationInput(
    val dateIso: String = DateUtils.todayIso(),
    val exerciseId: String = "ex_barbell_bench",
    val exerciseName: String = "杠铃卧推",
    val weightMeasureType: WeightMeasureType = WeightMeasureType.BARBELL_TOTAL,
    val baseWeightKg: Double? = 70.0,
    val baseSets: Int = 4,
    val baseRepsMin: Int = 6,
    val baseRepsMax: Int = 8,
    val baseTargetRir: Double = 2.0,
    val baseRestSeconds: Int = 150,
    val sleepHours: Double? = 7.5,
    val todayRunKm: Double = 0.0,
    val recent3dRunKm: Double = 0.0,
    val fatigueLevel: FatigueLevel = FatigueLevel.GOOD,
    val restingHrDeltaBpm: Int = 0,
    val sorenessLevel: Int = 1,
    val hasPain: Boolean = false,
    val lastSetRir: Double? = null,
    val lastSetRpe: Double? = null,
    val consecutiveSuccessSessions: Int = 0,
    val weightIncrementKg: Double = 2.5
)

data class SimulatedPrescription(
    val exerciseName: String,
    val weightMeasureType: WeightMeasureType,
    val weightKg: Double?,
    val sets: Int,
    val repsMin: Int,
    val repsMax: Int,
    val targetRir: Double,
    val restSeconds: Int,
    val isSkippedToRecovery: Boolean = false,
    val substituteExerciseName: String? = null,
    val progressionBlocked: Boolean = false
)

data class RuleEvaluationTrace(
    val ruleId: String,
    val ruleName: String,
    val priorityTier: String,
    val priority: Int,
    val matched: Boolean,
    val blockedByHigherPriority: Boolean = false,
    val detail: String
)

data class RuleSimulationResult(
    val beforePlan: SimulatedPrescription,
    val afterPlan: SimulatedPrescription,
    val matchedRules: List<RuleEvaluationTrace>,
    val unmatchedRules: List<RuleEvaluationTrace>,
    val conflictNotes: List<String>,
    val summaryExplanation: String
)

/**
 * Generalized, deterministic, priority-ordered Adaptive Rule Engine & Pure Dry-Run Simulator (V1.5).
 * Priority order:
 *   SAFETY(100) > USER_EXPLICIT(80) > DAILY_STATE(60) > INTER_SET(50) > BASELINE(30) > PROGRESSION(20)
 * Safety guarantee:
 *   Pain/Safety rules always block positive progression rules.
 *   Never mutates base plans or historical workout records.
 */
class AdaptiveRuleEngine(
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
) {
    private val condListAdapter = moshi.adapter<List<AdaptiveRuleCondition>>(
        Types.newParameterizedType(List::class.java, AdaptiveRuleCondition::class.java)
    )
    private val actionListAdapter = moshi.adapter<List<AdaptiveRuleAction>>(
        Types.newParameterizedType(List::class.java, AdaptiveRuleAction::class.java)
    )
    private val ruleAdapter = moshi.adapter(AdaptiveRuleEntity::class.java)

    fun parseConditions(json: String): List<AdaptiveRuleCondition> =
        runCatching { condListAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())

    fun serializeConditions(list: List<AdaptiveRuleCondition>): String = condListAdapter.toJson(list)

    fun parseActions(json: String): List<AdaptiveRuleAction> =
        runCatching { actionListAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())

    fun serializeActions(list: List<AdaptiveRuleAction>): String = actionListAdapter.toJson(list)

    fun buildDefaultBuiltInRules(): List<AdaptiveRuleEntity> {
        val now = System.currentTimeMillis()
        return listOf(
            AdaptiveRuleEntity(
                id = "builtin_safety_pain",
                name = "疼痛与关节不适安全保护",
                description = "检测到疼痛或明显关节不适时，立即阻断负荷递增并建议切换恢复/无痛动作",
                priorityTier = RulePriorityTier.SAFETY.name,
                priority = RulePriorityTier.SAFETY.level,
                logicOperator = RuleLogicOperator.AND.name,
                conditionsJson = serializeConditions(
                    listOf(AdaptiveRuleCondition(field = "HAS_PAIN", operator = "IS_TRUE"))
                ),
                actionsJson = serializeActions(
                    listOf(
                        AdaptiveRuleAction(AdaptiveRuleActionType.BLOCK_PROGRESSION.name, note = "存在疼痛，禁止加重"),
                        AdaptiveRuleAction(AdaptiveRuleActionType.SKIP_TO_RECOVERY.name, note = "建议跳过本动作或改为无痛恢复性动作")
                    )
                ),
                isBuiltIn = true,
                isEnabled = true,
                createdAt = now,
                updatedAt = now
            ),
            AdaptiveRuleEntity(
                id = "builtin_daily_sleep_and_run",
                name = "睡眠不足且当日长跑降载",
                description = "睡眠不足 6 小时且当日跑步 ≥ 8km 时，降低目标负荷 10% 并减少 1 组以控疲劳",
                priorityTier = RulePriorityTier.DAILY_STATE.name,
                priority = RulePriorityTier.DAILY_STATE.level,
                logicOperator = RuleLogicOperator.AND.name,
                conditionsJson = serializeConditions(
                    listOf(
                        AdaptiveRuleCondition("SLEEP_HOURS", "LT", 6.0),
                        AdaptiveRuleCondition("TODAY_RUN_KM", "GTE", 8.0)
                    )
                ),
                actionsJson = serializeActions(
                    listOf(
                        AdaptiveRuleAction(AdaptiveRuleActionType.ADJUST_WEIGHT_PCT.name, numericDelta = -10.0, note = "睡眠与跑量叠加，下调重量10%"),
                        AdaptiveRuleAction(AdaptiveRuleActionType.ADJUST_SETS.name, numericDelta = -1.0, note = "减少1个正式组")
                    )
                ),
                isBuiltIn = true,
                isEnabled = true,
                createdAt = now,
                updatedAt = now
            ),
            AdaptiveRuleEntity(
                id = "builtin_daily_high_fatigue_or_rhr",
                name = "高疲劳或静息心率显著偏高保护",
                description = "主观疲劳≥比较疲劳 或 静息心率较基准升高≥7bpm 时，降重 15% 且目标 RIR +1",
                priorityTier = RulePriorityTier.DAILY_STATE.name,
                priority = RulePriorityTier.DAILY_STATE.level - 5,
                logicOperator = RuleLogicOperator.OR.name,
                conditionsJson = serializeConditions(
                    listOf(
                        AdaptiveRuleCondition("FATIGUE_LEVEL", "GTE", 3.0),
                        AdaptiveRuleCondition("RESTING_HR_DELTA", "GTE", 7.0)
                    )
                ),
                actionsJson = serializeActions(
                    listOf(
                        AdaptiveRuleAction(AdaptiveRuleActionType.ADJUST_WEIGHT_PCT.name, numericDelta = -15.0, note = "疲劳保护下调重量15%"),
                        AdaptiveRuleAction(AdaptiveRuleActionType.ADJUST_TARGET_RIR.name, numericDelta = 1.0, note = "留更多余量(RIR+1)"),
                        AdaptiveRuleAction(AdaptiveRuleActionType.BLOCK_PROGRESSION.name, note = "高疲劳期暂停渐进加重")
                    )
                ),
                isBuiltIn = true,
                isEnabled = true,
                createdAt = now,
                updatedAt = now
            ),
            AdaptiveRuleEntity(
                id = "builtin_interset_near_failure",
                name = "组间接近力竭动态降重",
                description = "上一组 RIR ≤ 0.5 或 RPE ≥ 9.5 时，下一组减重 2.5kg 并延长休息 30 秒",
                priorityTier = RulePriorityTier.INTER_SET.name,
                priority = RulePriorityTier.INTER_SET.level,
                logicOperator = RuleLogicOperator.OR.name,
                conditionsJson = serializeConditions(
                    listOf(
                        AdaptiveRuleCondition("LAST_SET_RIR", "LTE", 0.5),
                        AdaptiveRuleCondition("LAST_SET_RPE", "GTE", 9.5)
                    )
                ),
                actionsJson = serializeActions(
                    listOf(
                        AdaptiveRuleAction(AdaptiveRuleActionType.ADJUST_WEIGHT_KG.name, numericDelta = -2.5, note = "上一组接近力竭，下一组微降重量"),
                        AdaptiveRuleAction(AdaptiveRuleActionType.ADJUST_REST_SEC.name, numericDelta = 30.0, note = "延长休息30秒")
                    )
                ),
                isBuiltIn = true,
                isEnabled = true,
                createdAt = now,
                updatedAt = now
            ),
            AdaptiveRuleEntity(
                id = "builtin_progression_steady",
                name = "连续达标渐进超负荷",
                description = "连续≥2次训练轻松达标且状态良好无疼痛时，小幅递增 2.5kg",
                priorityTier = RulePriorityTier.PROGRESSION.name,
                priority = RulePriorityTier.PROGRESSION.level,
                logicOperator = RuleLogicOperator.AND.name,
                conditionsJson = serializeConditions(
                    listOf(
                        AdaptiveRuleCondition("CONSECUTIVE_SUCCESS_SESSIONS", "GTE", 2.0),
                        AdaptiveRuleCondition("FATIGUE_LEVEL", "LTE", 2.0)
                    )
                ),
                actionsJson = serializeActions(
                    listOf(
                        AdaptiveRuleAction(AdaptiveRuleActionType.ADJUST_WEIGHT_KG.name, numericDelta = 2.5, note = "状态稳定连续达标，小幅渐进递增")
                    )
                ),
                isBuiltIn = true,
                isEnabled = true,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun ensureBuiltInRulesSeeded(dao: AdaptiveRuleDao) {
        if (dao.getAllRulesOnce().isEmpty()) {
            buildDefaultBuiltInRules().forEach { dao.insertRuleIfAbsent(it) }
        }
    }

    suspend fun saveRuleWithVersion(
        dao: AdaptiveRuleDao,
        rule: AdaptiveRuleEntity,
        changeNote: String = "用户编辑规则"
    ): AdaptiveRuleEntity {
        val existing = dao.getRuleByIdOnce(rule.id)
        val nextVersion = (existing?.version ?: 0) + 1
        val now = System.currentTimeMillis()
        val updated = rule.copy(version = nextVersion, updatedAt = now)
        dao.upsertRule(updated)
        dao.upsertRuleVersion(
            AdaptiveRuleVersionEntity(
                id = UUID.randomUUID().toString(),
                ruleId = updated.id,
                version = nextVersion,
                snapshotJson = ruleAdapter.toJson(updated),
                changeNote = changeNote,
                savedAt = now
            )
        )
        return updated
    }

    /**
     * Pure dry-run simulation of rules against a given [RuleSimulationInput].
     * Never writes to Room and strictly enforces priority & safety precedence.
     */
    fun simulate(
        rules: List<AdaptiveRuleEntity>,
        input: RuleSimulationInput
    ): RuleSimulationResult {
        val before = SimulatedPrescription(
            exerciseName = input.exerciseName,
            weightMeasureType = input.weightMeasureType,
            weightKg = input.baseWeightKg,
            sets = input.baseSets,
            repsMin = input.baseRepsMin,
            repsMax = input.baseRepsMax,
            targetRir = input.baseTargetRir,
            restSeconds = input.baseRestSeconds
        )

        val applicableRules = rules
            .filter { it.isEnabled }
            .filter { it.targetExerciseId == null || it.targetExerciseId == input.exerciseId }
            .filter { r ->
                val fromOk = r.effectiveFromIso.isNullOrBlank() || input.dateIso >= r.effectiveFromIso
                val untilOk = r.effectiveUntilIso.isNullOrBlank() || input.dateIso <= r.effectiveUntilIso
                fromOk && untilOk
            }
            .sortedByDescending { it.priority }

        val matchedTraces = mutableListOf<RuleEvaluationTrace>()
        val unmatchedTraces = mutableListOf<RuleEvaluationTrace>()
        val conflictNotes = mutableListOf<String>()

        var curWeight = input.baseWeightKg
        var curSets = input.baseSets
        var curRepsMin = input.baseRepsMin
        var curRepsMax = input.baseRepsMax
        var curRir = input.baseTargetRir
        var curRest = input.baseRestSeconds
        var skippedToRecovery = false
        var substituteName: String? = null
        var progressionBlocked = false
        var blockerRuleName: String? = null

        val supportsExternalWeight = input.weightMeasureType !in setOf(
            WeightMeasureType.BODYWEIGHT,
            WeightMeasureType.NO_WEIGHT,
            WeightMeasureType.TIMED
        )
        val effectiveIncrement = when (input.weightMeasureType) {
            WeightMeasureType.DUMBBELL_SINGLE -> minOf(input.weightIncrementKg, 2.0)
            else -> input.weightIncrementKg
        }

        for (rule in applicableRules) {
            val conditions = parseConditions(rule.conditionsJson)
            val actions = parseActions(rule.actionsJson)
            val eval = evaluateConditions(conditions, rule.logicOperator, input)

            if (!eval.matched) {
                unmatchedTraces += RuleEvaluationTrace(
                    ruleId = rule.id,
                    ruleName = rule.name,
                    priorityTier = rule.priorityTier,
                    priority = rule.priority,
                    matched = false,
                    detail = eval.reason
                )
                continue
            }

            // Safety & block-progression guard
            val isProgressionRule = rule.priorityTier == RulePriorityTier.PROGRESSION.name ||
                actions.any {
                    (it.actionType == AdaptiveRuleActionType.ADJUST_WEIGHT_KG.name ||
                        it.actionType == AdaptiveRuleActionType.ADJUST_WEIGHT_PCT.name) &&
                        (it.numericDelta ?: 0.0) > 0.0
                }

            if (progressionBlocked && isProgressionRule) {
                val note = "高优先级规则「${blockerRuleName ?: "安全保护"}」已阻断「${rule.name}」(优先级 ${rule.priority}) 的负荷递增"
                conflictNotes += note
                matchedTraces += RuleEvaluationTrace(
                    ruleId = rule.id,
                    ruleName = rule.name,
                    priorityTier = rule.priorityTier,
                    priority = rule.priority,
                    matched = true,
                    blockedByHigherPriority = true,
                    detail = "${eval.reason} → 已被高优先级保护规则阻断"
                )
                continue
            }

            val appliedDesc = mutableListOf<String>()
            for (act in actions) {
                val type = runCatching { AdaptiveRuleActionType.valueOf(act.actionType) }.getOrNull() ?: continue
                when (type) {
                    AdaptiveRuleActionType.BLOCK_PROGRESSION -> {
                        progressionBlocked = true
                        if (blockerRuleName == null) blockerRuleName = rule.name
                        appliedDesc += "阻断递增"
                    }
                    AdaptiveRuleActionType.SKIP_TO_RECOVERY -> {
                        skippedToRecovery = true
                        progressionBlocked = true
                        if (blockerRuleName == null) blockerRuleName = rule.name
                        appliedDesc += "切换恢复/跳过"
                    }
                    AdaptiveRuleActionType.ADJUST_WEIGHT_KG -> {
                        val delta = act.numericDelta ?: 0.0
                        if (supportsExternalWeight && curWeight != null && curWeight > 0.0) {
                            curWeight = AdaptiveTrainingEngine.roundToGymIncrement(
                                (curWeight + delta).coerceAtLeast(0.0),
                                effectiveIncrement
                            )
                            appliedDesc += String.format(Locale.US, "重量%+.1fkg", delta)
                        } else {
                            appliedDesc += "当前动作(${input.weightMeasureType.labelZh})不按外加重量kg增减，改为控制次数/质量"
                        }
                    }
                    AdaptiveRuleActionType.ADJUST_WEIGHT_PCT -> {
                        val pct = act.numericDelta ?: 0.0
                        if (supportsExternalWeight && curWeight != null && curWeight > 0.0) {
                            val raw = curWeight * (1.0 + pct / 100.0)
                            curWeight = AdaptiveTrainingEngine.roundToGymIncrement(
                                raw.coerceAtLeast(0.0),
                                effectiveIncrement
                            )
                            appliedDesc += String.format(Locale.US, "重量%+.0f%%", pct)
                        } else if (pct < 0) {
                            curRepsMax = (curRepsMax - 2).coerceAtLeast(curRepsMin)
                            appliedDesc += "自重/时间型动作改为微降目标次数区间"
                        }
                    }
                    AdaptiveRuleActionType.ADJUST_SETS -> {
                        val delta = (act.numericDelta ?: 0.0).roundToInt()
                        curSets = (curSets + delta).coerceIn(1, 12)
                        appliedDesc += "组数${if (delta >= 0) "+$delta" else "$delta"}"
                    }
                    AdaptiveRuleActionType.ADJUST_REPS -> {
                        val delta = (act.numericDelta ?: 0.0).roundToInt()
                        curRepsMin = (curRepsMin + delta).coerceIn(1, 30)
                        curRepsMax = (curRepsMax + delta).coerceIn(curRepsMin, 40)
                        appliedDesc += "次数${if (delta >= 0) "+$delta" else "$delta"}"
                    }
                    AdaptiveRuleActionType.ADJUST_TARGET_RIR -> {
                        val delta = act.numericDelta ?: 0.0
                        curRir = (curRir + delta).coerceIn(0.0, 5.0)
                        appliedDesc += String.format(Locale.US, "目标RIR%+.1f", delta)
                    }
                    AdaptiveRuleActionType.ADJUST_REST_SEC -> {
                        val delta = (act.numericDelta ?: 0.0).roundToInt()
                        curRest = (curRest + delta).coerceIn(30, 360)
                        appliedDesc += "休息${if (delta >= 0) "+${delta}s" else "${delta}s"}"
                    }
                    AdaptiveRuleActionType.SWITCH_EXERCISE -> {
                        if (!act.targetValue.isNullOrBlank()) {
                            substituteName = act.targetValue
                            appliedDesc += "替换为 ${act.targetValue}"
                        }
                    }
                    AdaptiveRuleActionType.INFO_NOTE -> {
                        if (act.note.isNotBlank()) appliedDesc += act.note
                    }
                }
            }

            if (rule.priorityTier == RulePriorityTier.SAFETY.name) {
                progressionBlocked = true
                if (blockerRuleName == null) blockerRuleName = rule.name
            }

            matchedTraces += RuleEvaluationTrace(
                ruleId = rule.id,
                ruleName = rule.name,
                priorityTier = rule.priorityTier,
                priority = rule.priority,
                matched = true,
                detail = "${eval.reason} → ${appliedDesc.joinToString("，")}"
            )
        }

        val after = SimulatedPrescription(
            exerciseName = substituteName ?: input.exerciseName,
            weightMeasureType = input.weightMeasureType,
            weightKg = curWeight,
            sets = if (skippedToRecovery) 0 else curSets,
            repsMin = curRepsMin,
            repsMax = curRepsMax,
            targetRir = curRir,
            restSeconds = curRest,
            isSkippedToRecovery = skippedToRecovery,
            substituteExerciseName = substituteName,
            progressionBlocked = progressionBlocked
        )

        val activeMatched = matchedTraces.filter { !it.blockedByHigherPriority }
        val explanation = when {
            activeMatched.isEmpty() -> "未触发任何自适应调整规则，保持原计划处方执行。"
            skippedToRecovery -> "触发安全保护规则（${activeMatched.joinToString("、") { it.ruleName }}），建议跳过高负荷动作并切换恢复性训练。"
            else -> "共命中 ${activeMatched.size} 条规则（${activeMatched.joinToString(" → ") { it.ruleName }}），已按优先级顺序生成推荐处方。"
        }

        return RuleSimulationResult(
            beforePlan = before,
            afterPlan = after,
            matchedRules = matchedTraces,
            unmatchedRules = unmatchedTraces,
            conflictNotes = conflictNotes,
            summaryExplanation = explanation
        )
    }

    private data class CondEval(val matched: Boolean, val reason: String)

    private fun evaluateConditions(
        conditions: List<AdaptiveRuleCondition>,
        logicOperator: String,
        input: RuleSimulationInput
    ): CondEval {
        if (conditions.isEmpty()) return CondEval(false, "规则未配置任何触发条件")
        val results = conditions.map { evalSingleCondition(it, input) }
        val isOr = logicOperator.equals(RuleLogicOperator.OR.name, ignoreCase = true)
        val matched = if (isOr) results.any { it.matched } else results.all { it.matched }
        val joiner = if (isOr) " 或 " else " 且 "
        return CondEval(matched, results.joinToString(joiner) { it.reason })
    }

    private fun evalSingleCondition(cond: AdaptiveRuleCondition, input: RuleSimulationInput): CondEval {
        val actual: Double? = when (cond.field) {
            "SLEEP_HOURS" -> input.sleepHours
            "TODAY_RUN_KM" -> input.todayRunKm
            "RECENT_3D_RUN_KM" -> input.recent3dRunKm
            "FATIGUE_LEVEL" -> input.fatigueLevel.score.toDouble()
            "RESTING_HR_DELTA" -> input.restingHrDeltaBpm.toDouble()
            "SORENESS_LEVEL" -> input.sorenessLevel.toDouble()
            "HAS_PAIN" -> if (input.hasPain) 1.0 else 0.0
            "LAST_SET_RIR" -> input.lastSetRir
            "LAST_SET_RPE" -> input.lastSetRpe
            "CONSECUTIVE_SUCCESS_SESSIONS" -> input.consecutiveSuccessSessions.toDouble()
            else -> null
        }

        val label = fieldLabelZh(cond.field)
        if (cond.operator == "IS_TRUE") {
            val ok = (actual ?: 0.0) >= 0.5
            return CondEval(ok, "$label=${if (ok) "是" else "否"}")
        }
        if (cond.operator == "IS_FALSE") {
            val ok = (actual ?: 0.0) < 0.5
            return CondEval(ok, "$label=${if (ok) "否" else "是"}")
        }

        if (actual == null) return CondEval(false, "$label 缺失")
        val target = cond.numericValue ?: return CondEval(false, "$label 阈值未设")
        val ok = when (cond.operator) {
            "LT" -> actual < target
            "LTE" -> actual <= target
            "GT" -> actual > target
            "GTE" -> actual >= target
            "EQ" -> kotlin.math.abs(actual - target) < 1e-6
            "NEQ" -> kotlin.math.abs(actual - target) >= 1e-6
            else -> false
        }
        val opSym = when (cond.operator) {
            "LT" -> "<"; "LTE" -> "≤"; "GT" -> ">"; "GTE" -> "≥"; "EQ" -> "="; "NEQ" -> "≠"; else -> cond.operator
        }
        return CondEval(ok, String.format(Locale.US, "%s(%.1f) %s %.1f", label, actual, opSym, target))
    }

    fun fieldLabelZh(field: String): String = when (field) {
        "SLEEP_HOURS" -> "睡眠时长(h)"
        "TODAY_RUN_KM" -> "当日跑量(km)"
        "RECENT_3D_RUN_KM" -> "近3日跑量(km)"
        "FATIGUE_LEVEL" -> "疲劳等级(1-4)"
        "RESTING_HR_DELTA" -> "静息心率升幅(bpm)"
        "SORENESS_LEVEL" -> "肌肉酸痛(1-5)"
        "HAS_PAIN" -> "疼痛/不适"
        "LAST_SET_RIR" -> "上一组RIR"
        "LAST_SET_RPE" -> "上一组RPE"
        "CONSECUTIVE_SUCCESS_SESSIONS" -> "连续达标次数"
        else -> field
    }
}
