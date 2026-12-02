package com.example.domain.engine

import com.example.data.local.entity.AdjustmentRuleEntity
import com.example.data.local.entity.AdjustmentSuggestionEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.DailyNutritionMetaEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.domain.analytics.BodyOsAnalyticsEngine
import com.example.domain.model.FatigueLevel
import com.example.domain.model.NutritionLogCompleteness
import com.example.domain.model.PhaseType
import com.example.domain.model.SuggestionStatus
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/**
 * Configurable, phase-aware dynamic nutrition adjustment engine (V1.2).
 * - Never modifies user targets automatically (only generates PENDING suggestions).
 * - Respects DailyNutritionMetaEntity completeness (excludes PARTIAL / UNLOGGED days from calorie decisions).
 * - Enforces minimum calorie floor (minCaloriesFloorKcal) and minimum cooldown between adjustments.
 * - Supports FAT_LOSS, MAINTENANCE, and MUSCLE_GAIN phase strategies.
 */
object DynamicAdjustmentEngine {

    fun evaluate(
        todayIso: String,
        currentTargetKcal: Int,
        rule: AdjustmentRuleEntity,
        measurements: List<BodyMeasurementEntity>,
        foodLogs: List<FoodLogEntity>,
        recoveryLogs: List<RecoveryLogEntity>,
        strengthChangePct: Double? = null,
        dailyMetas: List<DailyNutritionMetaEntity> = emptyList(),
        activePhaseType: PhaseType = PhaseType.FAT_LOSS,
        currentProteinG: Int? = null,
        currentCarbsG: Int? = null,
        currentFatG: Int? = null,
        lastAcceptedSuggestionDateIso: String? = null
    ): AdjustmentSuggestionEntity {
        val windowStartIso = DateUtils.plusDays(todayIso, -(rule.minDaysRequired - 1).coerceAtLeast(1))
        val windowLabel = "$windowStartIso ～ $todayIso（${rule.minDaysRequired}天）"

        val weightEntries = measurements
            .filter { it.weightKg != null && !it.isArchived && it.dateIso in windowStartIso..todayIso }
            .sortedBy { it.dateIso }

        val waistEntries = measurements
            .filter { it.waistCm != null && !it.isArchived && it.dateIso in windowStartIso..todayIso }
            .sortedBy { it.dateIso }

        // Evaluate daily nutrition completeness rigorously
        val metaMap = dailyMetas.associateBy { it.dateIso }
        val logsByDay = foodLogs
            .filter { !it.isArchived && it.dateIso in windowStartIso..todayIso }
            .groupBy { it.dateIso }

        var completeFoodDays = 0
        var partialFoodDays = 0
        for (offset in 0 until rule.minDaysRequired) {
            val d = DateUtils.plusDays(windowStartIso, offset)
            val status = BodyOsAnalyticsEngine.inferDayCompleteness(logsByDay[d].orEmpty(), metaMap[d])
            when (status) {
                NutritionLogCompleteness.COMPLETE, NutritionLogCompleteness.CONFIRMED_ZERO -> completeFoodDays++
                NutritionLogCompleteness.PARTIAL -> partialFoodDays++
                NutritionLogCompleteness.UNLOGGED -> Unit
            }
        }
        val completenessPct = ((completeFoodDays * 100.0) / rule.minDaysRequired.coerceAtLeast(1)).toInt().coerceIn(0, 100)

        val recentHighFatigueDays = recoveryLogs
            .filter { it.dateIso in windowStartIso..todayIso }
            .count { it.fatigueLevel == FatigueLevel.FATIGUED.name || it.fatigueLevel == FatigueLevel.SEVERE.name }

        val spanDays = if (weightEntries.size >= 2) {
            DateUtils.daysBetween(weightEntries.first().dateIso, weightEntries.last().dateIso)
        } else 0

        val id = "sug_${UUID.randomUUID().toString().take(8)}"

        // Cooldown guard: avoid frequent whiplash adjustments
        if (lastAcceptedSuggestionDateIso != null) {
            val daysSinceLast = DateUtils.daysBetween(lastAcceptedSuggestionDateIso, todayIso)
            if (daysSinceLast in 0 until rule.minDaysBetweenAdjustments) {
                return buildSuggestion(
                    id = id,
                    rule = rule,
                    todayIso = todayIso,
                    windowLabel = windowLabel,
                    completenessPct = completenessPct,
                    triggerCondition = "距离上次采纳热量调整仅 $daysSinceLast 天（建议观察期 ${rule.minDaysBetweenAdjustments} 天）",
                    dataSummary = "上次采纳日期 $lastAcceptedSuggestionDateIso；本期体重 ${weightEntries.size} 次，完整饮食 $completeFoodDays 天",
                    reason = "刚调整过营养目标，建议保持当前方案满 ${rule.minDaysBetweenAdjustments} 天后再评估真实趋势，避免频繁波动。",
                    currentKcal = currentTargetKcal,
                    suggestedKcal = currentTargetKcal,
                    currentProteinG = currentProteinG,
                    currentCarbsG = currentCarbsG,
                    currentFatG = currentFatG,
                    isInsufficientData = false
                )
            }
        }

        // Guard 1: Insufficient weight data
        if (weightEntries.size < rule.minWeightEntriesRequired || spanDays < (rule.minDaysRequired - 2)) {
            return buildSuggestion(
                id = id,
                rule = rule,
                todayIso = todayIso,
                windowLabel = windowLabel,
                completenessPct = completenessPct,
                triggerCondition = "数据不足（需至少 ${rule.minDaysRequired} 天跨度与 ${rule.minWeightEntriesRequired} 次体重记录）",
                dataSummary = "近 ${rule.minDaysRequired} 天体重记录 ${weightEntries.size} 次（跨度 ${spanDays} 天），完整饮食 ${completeFoodDays} 天（不完整 ${partialFoodDays} 天）",
                reason = "当前体重与趋势数据不足，系统无法可靠判断真实变化趋势，请继续稳定记录后再评估。",
                currentKcal = currentTargetKcal,
                suggestedKcal = currentTargetKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = true
            )
        }

        val mid = (weightEntries.size / 2).coerceAtLeast(1)
        val firstAvg = weightEntries.take(mid).mapNotNull { it.weightKg }.average()
        val secondAvg = weightEntries.drop(mid).mapNotNull { it.weightKg }.average()
        val halfSpanWeeks = ((spanDays / 2.0) / 7.0).coerceAtLeast(1.0)
        // Positive weeklyLossKg means weight is decreasing; negative means weight is increasing
        val weeklyLossKg = (firstAvg - secondAvg) / halfSpanWeeks
        val weeklyGainKg = -weeklyLossKg

        val waistDropCm = if (waistEntries.size >= 2) {
            (waistEntries.first().waistCm!! - waistEntries.last().waistCm!!)
        } else null

        val tdee = BodyOsAnalyticsEngine.estimateDynamicTdee(
            startIso = windowStartIso,
            endIso = todayIso,
            measurements = measurements,
            foodLogs = foodLogs,
            dailyMetas = dailyMetas
        )

        val dataSummary = buildString {
            append(
                String.format(
                    Locale.US,
                    "阶段:%s | 体重%d次(%.1f→%.1fkg，约%+.2fkg/周) | 完整饮食%d/%d天",
                    activePhaseType.labelZh,
                    weightEntries.size,
                    firstAvg,
                    secondAvg,
                    -weeklyLossKg,
                    completeFoodDays,
                    rule.minDaysRequired
                )
            )
            if (partialFoodDays > 0) {
                append("（已排除 $partialFoodDays 天不完整记录）")
            }
            if (waistDropCm != null) {
                append(String.format(Locale.US, " | 腰围 %+.1fcm", -waistDropCm))
            }
            if (strengthChangePct != null) {
                append(String.format(Locale.US, " | 力量趋势 %+.1f%%", strengthChangePct))
            }
            if (tdee.isSufficientData && tdee.estimatedMinKcal != null && tdee.estimatedMaxKcal != null) {
                append(" | 估算TDEE ${tdee.estimatedMinKcal}～${tdee.estimatedMaxKcal}kcal")
            }
        }

        // Guard 2: Strength drop or poor recovery -> protect energy intake
        val strengthDropping = strengthChangePct != null && strengthChangePct <= -rule.protectStrengthDropPct
        val poorRecovery = recentHighFatigueDays >= rule.highFatigueDaysThreshold
        if (strengthDropping || poorRecovery) {
            return buildSuggestion(
                id = id,
                rule = rule,
                todayIso = todayIso,
                windowLabel = windowLabel,
                completenessPct = completenessPct,
                triggerCondition = "力量表现下降或近期高疲劳天数达到 $recentHighFatigueDays 天",
                dataSummary = dataSummary,
                reason = "当前检测到恢复压力偏高或力量表现下滑，不应继续下调热量。建议优先评估睡眠、训练容量（可考虑安排减量周）以及碳水/总能量摄入。",
                currentKcal = currentTargetKcal,
                suggestedKcal = currentTargetKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false,
                riskWarning = "高疲劳或力量回落期继续削减热量会增加肌肉流失与受伤风险。"
            )
        }

        // Branch by phase type: MAINTENANCE, MUSCLE_GAIN, or FAT_LOSS (default)
        return when (activePhaseType) {
            PhaseType.MAINTENANCE, PhaseType.RECOVERY -> evaluateMaintenancePhase(
                id, rule, todayIso, windowLabel, completenessPct, dataSummary,
                weeklyGainKg, completeFoodDays, currentTargetKcal, currentProteinG, currentCarbsG, currentFatG
            )
            PhaseType.MUSCLE_GAIN, PhaseType.STRENGTH -> evaluateMuscleGainPhase(
                id, rule, todayIso, windowLabel, completenessPct, dataSummary,
                weeklyGainKg, completeFoodDays, currentTargetKcal, currentProteinG, currentCarbsG, currentFatG
            )
            else -> evaluateFatLossPhase(
                id, rule, todayIso, windowLabel, completenessPct, dataSummary,
                weeklyLossKg, waistDropCm, completeFoodDays, currentTargetKcal, currentProteinG, currentCarbsG, currentFatG
            )
        }
    }

    private fun evaluateFatLossPhase(
        id: String,
        rule: AdjustmentRuleEntity,
        todayIso: String,
        windowLabel: String,
        completenessPct: Int,
        dataSummary: String,
        weeklyLossKg: Double,
        waistDropCm: Double?,
        completeFoodDays: Int,
        currentTargetKcal: Int,
        currentProteinG: Int?,
        currentCarbsG: Int?,
        currentFatG: Int?
    ): AdjustmentSuggestionEntity {
        if (weeklyLossKg > rule.rapidLossThresholdKgPerWeek) {
            val newKcal = currentTargetKcal + rule.increaseStepKcal
            return buildSuggestion(
                id, rule, todayIso, windowLabel, completenessPct,
                triggerCondition = String.format(Locale.US, "周减重速率 %.2f kg/周 > %.2f kg/周 上限", weeklyLossKg, rule.rapidLossThresholdKgPerWeek),
                dataSummary = dataSummary,
                reason = "体重下降偏快，可能增加肌肉流失与跑步恢复风险。建议小幅上调每日热量 +${rule.increaseStepKcal} kcal（优先补充碳水）。",
                currentKcal = currentTargetKcal,
                suggestedKcal = newKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false,
                riskWarning = "下降过快易引发恢复不足与运动能力下滑。"
            )
        }

        if (weeklyLossKg >= rule.targetWeeklyLossMinKg && weeklyLossKg <= rule.targetWeeklyLossMaxKg) {
            return buildSuggestion(
                id, rule, todayIso, windowLabel, completenessPct,
                triggerCondition = String.format(Locale.US, "周减重 %.2f kg/周，处于 %.2f～%.2f kg 目标区间", weeklyLossKg, rule.targetWeeklyLossMinKg, rule.targetWeeklyLossMaxKg),
                dataSummary = dataSummary,
                reason = "当前减脂节奏理想且可控，建议维持现有热量与营养素目标。",
                currentKcal = currentTargetKcal,
                suggestedKcal = currentTargetKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false
            )
        }

        if (weeklyLossKg < rule.targetWeeklyLossMinKg && waistDropCm != null && waistDropCm >= rule.waistDropToleranceCm) {
            return buildSuggestion(
                id, rule, todayIso, windowLabel, completenessPct,
                triggerCondition = String.format(Locale.US, "体重变化平缓但腰围下降 %.1f cm", waistDropCm),
                dataSummary = dataSummary,
                reason = "体重受水分和糖原影响波动较小，但腰围呈下降趋势说明体成分正在改善，建议暂维持当前目标。",
                currentKcal = currentTargetKcal,
                suggestedKcal = currentTargetKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false
            )
        }

        if (completeFoodDays < rule.minFoodLogDaysRequired) {
            return buildSuggestion(
                id, rule, todayIso, windowLabel, completenessPct,
                triggerCondition = "体重平台期，但近 ${rule.minDaysRequired} 天完整饮食仅 $completeFoodDays 天（需 ≥${rule.minFoodLogDaysRequired} 天）",
                dataSummary = dataSummary,
                reason = "体重与腰围变化平缓，但完整饮食记录天数偏低（已自动排除不完整记录日）。建议先补全饮食记录与烹调油/加餐估算，暂不贸然下调目标。",
                currentKcal = currentTargetKcal,
                suggestedKcal = currentTargetKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false
            )
        }

        val step = ((rule.decreaseStepMinKcal + rule.decreaseStepMaxKcal) / 2).coerceAtLeast(100)
        val floor = rule.minCaloriesFloorKcal.coerceAtLeast(1400)
        if (currentTargetKcal <= floor) {
            return buildSuggestion(
                id, rule, todayIso, windowLabel, completenessPct,
                triggerCondition = "当前目标热量 ${currentTargetKcal} kcal 已触及安全下限 ${floor} kcal",
                dataSummary = dataSummary,
                reason = "已达到设定的最低安全热量下限，不建议继续削减饮食热量；建议检查日常步数、训练恢复或安排短暂饮食维持周。",
                currentKcal = currentTargetKcal,
                suggestedKcal = currentTargetKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false,
                riskWarning = "过低热量可能导致代谢适应、睡眠变差与力量流失。"
            )
        }

        val newKcal = (currentTargetKcal - step).coerceAtLeast(floor)
        return buildSuggestion(
            id, rule, todayIso, windowLabel, completenessPct,
            triggerCondition = String.format(Locale.US, "连续%d天体重与腰围无明显下降且完整饮食记录达标（%d天）", rule.minDaysRequired, completeFoodDays),
            dataSummary = dataSummary,
            reason = "在保持蛋白质与训练质量的前提下，可考虑小幅下调每日热量 ${rule.decreaseStepMinKcal}～${rule.decreaseStepMaxKcal} kcal（建议 -${currentTargetKcal - newKcal} kcal）并观察 ${rule.minDaysBetweenAdjustments} 天。",
            currentKcal = currentTargetKcal,
            suggestedKcal = newKcal,
            currentProteinG = currentProteinG,
            currentCarbsG = currentCarbsG,
            currentFatG = currentFatG,
            isInsufficientData = false
        )
    }

    private fun evaluateMaintenancePhase(
        id: String,
        rule: AdjustmentRuleEntity,
        todayIso: String,
        windowLabel: String,
        completenessPct: Int,
        dataSummary: String,
        weeklyGainKg: Double,
        completeFoodDays: Int,
        currentTargetKcal: Int,
        currentProteinG: Int?,
        currentCarbsG: Int?,
        currentFatG: Int?
    ): AdjustmentSuggestionEntity {
        if (abs(weeklyGainKg) <= 0.15) {
            return buildSuggestion(
                id, rule, todayIso, windowLabel, completenessPct,
                triggerCondition = String.format(Locale.US, "维持期周体重变化 %+.2f kg/周，处于稳定区间", weeklyGainKg),
                dataSummary = dataSummary,
                reason = "体重维持稳定，建议保持当前热量与营养分配。",
                currentKcal = currentTargetKcal,
                suggestedKcal = currentTargetKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false
            )
        }
        if (completeFoodDays < rule.minFoodLogDaysRequired) {
            return buildSuggestion(
                id, rule, todayIso, windowLabel, completenessPct,
                triggerCondition = "维持期体重出现偏移，但完整饮食记录仅 $completeFoodDays 天",
                dataSummary = dataSummary,
                reason = "完整记录天数不足，建议先核对饮食记录后再决定是否微调维持热量。",
                currentKcal = currentTargetKcal,
                suggestedKcal = currentTargetKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false
            )
        }
        val delta = if (weeklyGainKg < -0.15) rule.increaseStepKcal else -rule.decreaseStepMinKcal
        val newKcal = (currentTargetKcal + delta).coerceAtLeast(rule.minCaloriesFloorKcal)
        val dirText = if (delta > 0) "持续小幅下降，建议上调 +${delta} kcal 回到维持平衡" else "持续上升，建议温和回调 ${delta} kcal 保持体重稳定"
        return buildSuggestion(
            id, rule, todayIso, windowLabel, completenessPct,
            triggerCondition = String.format(Locale.US, "维持期周均重变化 %+.2f kg/周", weeklyGainKg),
            dataSummary = dataSummary,
            reason = "维持期体重$dirText。",
            currentKcal = currentTargetKcal,
            suggestedKcal = newKcal,
            currentProteinG = currentProteinG,
            currentCarbsG = currentCarbsG,
            currentFatG = currentFatG,
            isInsufficientData = false
        )
    }

    private fun evaluateMuscleGainPhase(
        id: String,
        rule: AdjustmentRuleEntity,
        todayIso: String,
        windowLabel: String,
        completenessPct: Int,
        dataSummary: String,
        weeklyGainKg: Double,
        completeFoodDays: Int,
        currentTargetKcal: Int,
        currentProteinG: Int?,
        currentCarbsG: Int?,
        currentFatG: Int?
    ): AdjustmentSuggestionEntity {
        if (weeklyGainKg in 0.10..0.30) {
            return buildSuggestion(
                id, rule, todayIso, windowLabel, completenessPct,
                triggerCondition = String.format(Locale.US, "增肌期周增重 %+.2f kg/周，处于理想精益增重区间", weeklyGainKg),
                dataSummary = dataSummary,
                reason = "当前增重速度适中，有助于兼顾肌肉增长与控制体脂，建议维持现有热量。",
                currentKcal = currentTargetKcal,
                suggestedKcal = currentTargetKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false
            )
        }
        if (completeFoodDays < rule.minFoodLogDaysRequired) {
            return buildSuggestion(
                id, rule, todayIso, windowLabel, completenessPct,
                triggerCondition = "增肌期体重增速偏离区间，但完整饮食仅 $completeFoodDays 天",
                dataSummary = dataSummary,
                reason = "建议先连续完整记录饮食后再微调热量盈余。",
                currentKcal = currentTargetKcal,
                suggestedKcal = currentTargetKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false
            )
        }
        return if (weeklyGainKg > 0.35) {
            val newKcal = (currentTargetKcal - rule.decreaseStepMinKcal).coerceAtLeast(rule.minCaloriesFloorKcal)
            buildSuggestion(
                id, rule, todayIso, windowLabel, completenessPct,
                triggerCondition = String.format(Locale.US, "增肌期周增重 %+.2f kg/周 > 0.35 kg/周", weeklyGainKg),
                dataSummary = dataSummary,
                reason = "增重速度偏快可能伴随较多脂肪增长，建议温和下调 -${currentTargetKcal - newKcal} kcal。",
                currentKcal = currentTargetKcal,
                suggestedKcal = newKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false
            )
        } else {
            val newKcal = currentTargetKcal + rule.increaseStepKcal
            buildSuggestion(
                id, rule, todayIso, windowLabel, completenessPct,
                triggerCondition = String.format(Locale.US, "增肌期周增重 %+.2f kg/周 < 0.10 kg/周", weeklyGainKg),
                dataSummary = dataSummary,
                reason = "体重增长偏慢，建议温和增加 +${rule.increaseStepKcal} kcal（优先碳水）支持训练恢复与肌肥大。",
                currentKcal = currentTargetKcal,
                suggestedKcal = newKcal,
                currentProteinG = currentProteinG,
                currentCarbsG = currentCarbsG,
                currentFatG = currentFatG,
                isInsufficientData = false
            )
        }
    }

    private fun buildSuggestion(
        id: String,
        rule: AdjustmentRuleEntity,
        todayIso: String,
        windowLabel: String,
        completenessPct: Int,
        triggerCondition: String,
        dataSummary: String,
        reason: String,
        currentKcal: Int,
        suggestedKcal: Int,
        currentProteinG: Int?,
        currentCarbsG: Int?,
        currentFatG: Int?,
        isInsufficientData: Boolean,
        riskWarning: String? = null
    ): AdjustmentSuggestionEntity {
        val delta = suggestedKcal - currentKcal
        val sugCarbs = currentCarbsG?.let { (it + delta / 4).coerceAtLeast(100) }
        return AdjustmentSuggestionEntity(
            id = id,
            ruleId = rule.id,
            suggestionType = "NUTRITION_CALORIE",
            generatedDateIso = todayIso,
            effectiveDateIso = todayIso,
            analysisWindowLabel = windowLabel,
            dataCompletenessPct = completenessPct,
            triggerCondition = triggerCondition,
            dataUsedSummary = dataSummary,
            reason = reason,
            riskWarning = riskWarning ?: "",
            ruleVersion = rule.ruleVersion,
            currentValueKcal = currentKcal,
            suggestedValueKcal = suggestedKcal,
            suggestedDeltaKcal = delta,
            suggestedProteinG = currentProteinG,
            suggestedCarbsG = sugCarbs,
            suggestedFatG = currentFatG,
            status = SuggestionStatus.PENDING.name,
            isInsufficientData = isInsufficientData
        )
    }
}
