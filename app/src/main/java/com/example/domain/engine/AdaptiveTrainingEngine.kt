package com.example.domain.engine

import com.example.data.local.entity.AdaptiveExerciseTemplateEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.domain.model.AdaptiveRecommendation
import com.example.domain.model.AdaptiveSetPlan
import com.example.domain.model.FatigueLevel
import com.example.domain.model.InterSetSuggestion
import com.example.domain.model.SessionCompletionTag
import com.example.domain.model.WorkoutEvaluationSummary
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Adaptive Strength Training Engine (V1.2).
 * - Data-driven per-exercise fatigue templates via `adaptive_exercise_templates` (never hardcoding user weights in logic when DB templates exist).
 * - Inter-set RIR/RPE/discomfort dynamic suggestions without auto-mutating templates.
 * - Never treats lower-load high-quality fatigue-adjusted sets (e.g. 50kg x 4 x 12) as failure.
 */
object AdaptiveTrainingEngine {

    fun recommend(
        selectedFatigue: FatigueLevel,
        energyLevel: Int? = null,
        sleepHours: Double? = null,
        sorenessLevel: Int? = null,
        restingHrBpm: Int? = null,
        baselineRestingHrBpm: Int? = null,
        ranEarlierToday: Boolean = false,
        hasDiscomfort: Boolean = false,
        consecutivePoorSessions: Int = 0,
        adaptiveTemplates: List<AdaptiveExerciseTemplateEntity> = emptyList()
    ): AdaptiveRecommendation {
        val elevatedRhr = restingHrBpm != null && baselineRestingHrBpm != null && (restingHrBpm - baselineRestingHrBpm) >= 7
        val shortSleep = sleepHours != null && sleepHours < 6.0
        val highSoreness = sorenessLevel != null && sorenessLevel >= 4
        val lowEnergy = energyLevel != null && energyLevel <= 2

        val effectiveLevel = when {
            hasDiscomfort && (selectedFatigue == FatigueLevel.FATIGUED || selectedFatigue == FatigueLevel.SEVERE) -> FatigueLevel.SEVERE
            selectedFatigue == FatigueLevel.GOOD && ((elevatedRhr && shortSleep) || (lowEnergy && highSoreness)) -> FatigueLevel.NORMAL
            else -> selectedFatigue
        }

        val contextNotes = buildList {
            if (ranEarlierToday) add("当日已完成跑步训练，注意中枢与局部疲劳叠加")
            if (elevatedRhr) add("静息心率较基准偏高（${restingHrBpm} vs ${baselineRestingHrBpm} bpm）")
            if (shortSleep) add("睡眠不足 6 小时")
            if (highSoreness) add("肌肉酸痛较明显")
            if (lowEnergy) add("主观精力偏低")
            if (hasDiscomfort) add("存在身体不适或疼痛，优先规避痛感动作")
        }

        val longTermWarning = if (consecutivePoorSessions >= 3) {
            "近期连续多次训练表现偏低或恢复受限，建议检查能量摄入、睡眠质量与总训练负荷；若持续不适请咨询专业人士。"
        } else null

        val suffix = if (contextNotes.isNotEmpty()) "（${contextNotes.joinToString("；")}）" else ""

        // Read data-driven templates for bench press (if stored in DB), otherwise fall back to sensible defaults
        val benchTemplates = adaptiveTemplates
            .filter { it.exerciseId == "ex_barbell_bench" && it.fatigueLevel == effectiveLevel.name }
            .sortedBy { it.orderIndex }

        val benchPlanFromDb = benchTemplates.map { tpl ->
            AdaptiveSetPlan(
                label = tpl.planLabel,
                weightKg = tpl.weightKg,
                sets = tpl.sets,
                repsMin = tpl.repsMin,
                repsMax = tpl.repsMax
            )
        }

        return when (effectiveLevel) {
            FatigueLevel.GOOD -> AdaptiveRecommendation(
                fatigueLevel = FatigueLevel.GOOD,
                title = "状态良好 · 执行标准目标负荷",
                rationale = "按计划完成顶组与退阶组，保持动作质量与合理 RIR（1～2）$suffix。",
                isRestSuggested = false,
                benchPressPlan = benchPlanFromDb.ifEmpty {
                    listOf(
                        AdaptiveSetPlan("杠铃卧推顶组", 70.0, sets = 1, repsMin = 3, repsMax = 5),
                        AdaptiveSetPlan("杠铃卧推退阶组", 60.0, sets = 3, repsMin = 8, repsMax = 10)
                    )
                },
                generalWeightScale = 1.0,
                generalSetScale = 1.0,
                recoveryWarning = longTermWarning
            )
            FatigueLevel.NORMAL -> AdaptiveRecommendation(
                fatigueLevel = FatigueLevel.NORMAL,
                title = "状态一般 · 温和容量方案",
                rationale = "略微下调绝对重量并放宽次数区间，维持有效刺激而非硬冲顶组$suffix。",
                isRestSuggested = false,
                benchPressPlan = benchPlanFromDb.ifEmpty {
                    listOf(AdaptiveSetPlan("杠铃卧推调整组", 57.5, sets = 3, repsMin = 8, repsMax = 12))
                },
                generalWeightScale = 0.92,
                generalSetScale = 1.0,
                recoveryWarning = longTermWarning
            )
            FatigueLevel.FATIGUED -> AdaptiveRecommendation(
                fatigueLevel = FatigueLevel.FATIGUED,
                title = "比较疲劳 · 轻量高质量刺激",
                rationale = "使用疲劳适应负荷进行高质量正式组同样能提供有效肌肥大刺激，并非训练失败；可根据组间感受灵活减少组数$suffix。",
                isRestSuggested = false,
                benchPressPlan = benchPlanFromDb.ifEmpty {
                    listOf(AdaptiveSetPlan("杠铃卧推疲劳适应组", 50.0, sets = 4, repsMin = 10, repsMax = 12))
                },
                generalWeightScale = 0.80,
                generalSetScale = 0.75,
                recoveryWarning = longTermWarning
            )
            FatigueLevel.SEVERE -> AdaptiveRecommendation(
                fatigueLevel = FatigueLevel.SEVERE,
                title = "严重疲劳 · 建议主动恢复或轻量技术",
                rationale = "建议今日改为休息、拉伸或极轻量技术动作，避免在高压疲劳下强行负荷$suffix。",
                isRestSuggested = true,
                benchPressPlan = benchPlanFromDb.ifEmpty {
                    listOf(AdaptiveSetPlan("轻量技术练习（可选）", 40.0, sets = 2, repsMin = 10, repsMax = 12))
                },
                generalWeightScale = 0.65,
                generalSetScale = 0.50,
                recoveryWarning = longTermWarning ?: "若连续数日严重疲劳，请检视能量缺口、睡眠和跑量安排。"
            )
        }
    }

    /**
     * Resolves an adaptive set plan for ANY exercise using DB templates first, then relative scaling.
     */
    fun resolveAdaptivePlanForExercise(
        exerciseId: String,
        fatigueLevel: FatigueLevel,
        templates: List<AdaptiveExerciseTemplateEntity>,
        baseWeightKg: Double?,
        baseSets: Int,
        baseRepsMin: Int,
        baseRepsMax: Int,
        generalWeightScale: Double,
        generalSetScale: Double,
        incrementKg: Double = 2.5
    ): List<AdaptiveSetPlan> {
        val matching = templates
            .filter { it.exerciseId == exerciseId && it.fatigueLevel == fatigueLevel.name }
            .sortedBy { it.orderIndex }

        if (matching.isNotEmpty()) {
            return matching.map { tpl ->
                val scale = tpl.relativeWeightScale ?: generalWeightScale
                val resolvedWeight = tpl.weightKg
                    ?: baseWeightKg?.let { roundToGymIncrement(it * scale, incrementKg) }
                AdaptiveSetPlan(
                    label = tpl.planLabel,
                    weightKg = resolvedWeight,
                    sets = tpl.sets,
                    repsMin = tpl.repsMin,
                    repsMax = tpl.repsMax
                )
            }
        }

        val scaledWeight = baseWeightKg?.let {
            if (it > 0.0) roundToGymIncrement(it * generalWeightScale, incrementKg) else it
        }
        val scaledSets = (baseSets * generalSetScale).roundToInt().coerceAtLeast(1)
        val repsBump = if (fatigueLevel == FatigueLevel.FATIGUED) 2 else 0
        return listOf(
            AdaptiveSetPlan(
                label = "${fatigueLevel.labelZh}调整组",
                weightKg = scaledWeight,
                sets = scaledSets,
                repsMin = baseRepsMin,
                repsMax = (baseRepsMax + repsBump).coerceAtLeast(baseRepsMin)
            )
        )
    }

    /**
     * Inter-set dynamic adjustment advisor (§5.4).
     * Evaluates a just-completed working set and recommends adjustments for the remaining sets of the same exercise.
     */
    fun suggestNextSet(
        completedSet: WorkoutSetEntity,
        remainingSetsCount: Int,
        hasDiscomfort: Boolean = false,
        weightIncrementKg: Double = 2.5
    ): InterSetSuggestion {
        if (hasDiscomfort) {
            return InterSetSuggestion(
                shouldAlert = true,
                title = "检测到不适提示 · 建议停止本动作",
                message = "训练中出现疼痛或明显不适时，建议立即跳过剩余组数或替换为无痛替代动作，切勿勉强完成。",
                shouldStopExercise = true
            )
        }
        if (remainingSetsCount <= 0 || completedSet.isWarmup) {
            return InterSetSuggestion(shouldAlert = false, title = "", message = "")
        }

        val w = completedSet.actualWeightKg
        val reps = completedSet.actualReps ?: 0
        val targetMin = completedSet.plannedRepsMin ?: 8
        val rir = completedSet.rir
        val rpe = completedSet.rpe
        val rest = completedSet.restSeconds

        // Case 1: Hit failure / RIR <= 0.5 or RPE >= 9.5 or fell significantly below min reps
        val hitLimit = (rir != null && rir <= 0.5) || (rpe != null && rpe >= 9.5) || (reps > 0 && reps < targetMin - 1)
        if (hitLimit) {
            val reducedWeight = w?.let { (it - weightIncrementKg).coerceAtLeast(0.0) }
            val extendedRest = (rest + 30).coerceAtMost(240)
            val weightText = reducedWeight?.let { String.format(Locale.US, "降重至 %.1fkg", it) } ?: "适当减少次数"
            return InterSetSuggestion(
                shouldAlert = true,
                title = "组间自适应建议：接近力竭",
                message = "刚完成组强度极高（${if (rir != null) "RIR ${"%.1f".format(rir)}" else "次数偏低"}），建议下一组$weightText，并将组间休息延长至 ${extendedRest} 秒以保证动作质量。",
                suggestedNextWeightKg = reducedWeight,
                suggestedNextReps = targetMin,
                suggestedRestSeconds = extendedRest
            )
        }

        // Case 2: Very easy (RIR >= 4.0 and met/exceeded max reps)
        val targetMax = completedSet.plannedRepsMax ?: 12
        if (rir != null && rir >= 4.0 && reps >= targetMax) {
            val bumpedWeight = w?.let { it + weightIncrementKg }
            val weightText = bumpedWeight?.let { String.format(Locale.US, "可小幅上调至 %.1fkg", it) } ?: "可增加 1～2 次"
            return InterSetSuggestion(
                shouldAlert = true,
                title = "组间建议：余量充足",
                message = "当前组保留次数较多（RIR ${"%.1f".format(rir)}），若动作流畅$weightText，以维持有效刺激。",
                suggestedNextWeightKg = bumpedWeight,
                suggestedNextReps = targetMin,
                suggestedRestSeconds = rest
            )
        }

        return InterSetSuggestion(shouldAlert = false, title = "", message = "")
    }

    /**
     * Rounds adjusted weight to nearest practical gym plate increment (configurable: 1.25 / 2.5 / 5.0 kg).
     */
    fun roundToGymIncrement(weightKg: Double, step: Double = 2.5): Double {
        if (weightKg <= 0.0 || step <= 0.0) return 0.0
        return (weightKg / step).roundToInt() * step
    }

    /**
     * Epley estimated 1RM for strength tracking (only valid for reps >= 1 and weight > 0).
     */
    fun estimate1Rm(weightKg: Double, reps: Int): Double {
        if (weightKg <= 0.0 || reps <= 0) return 0.0
        if (reps == 1) return weightKg
        return weightKg * (1.0 + reps / 30.0)
    }

    /**
     * Evaluates a completed strength session holistically (never penalizing fatigue-adjusted lighter loads).
     */
    fun evaluateSession(
        sets: List<WorkoutSetEntity>,
        fatigueLevel: FatigueLevel?,
        hadAdaptiveAdjustment: Boolean = false
    ): WorkoutEvaluationSummary {
        val completedWorking = sets.filter { it.isCompleted && it.isWorkingSet && !it.isWarmup && !it.isSkipped }
        val effectiveSets = completedWorking.count { set ->
            val reps = set.actualReps ?: 0
            val rirOk = set.rir == null || set.rir <= 4.0
            val rpeOk = set.rpe == null || set.rpe >= 6.0
            reps >= 3 && rirOk && rpeOk
        }

        val bestE1Rm = completedWorking
            .mapNotNull { set ->
                val w = set.actualWeightKg
                val r = set.actualReps
                if (w != null && w > 0.0 && r != null && r in 1..12) estimate1Rm(w, r) else null
            }
            .maxOrNull()

        val rpeValues = completedWorking.mapNotNull { it.rpe }
        val rirValues = completedWorking.mapNotNull { it.rir }
        val avgRpe = if (rpeValues.isNotEmpty()) rpeValues.average() else null
        val avgRir = if (rirValues.isNotEmpty()) rirValues.average() else null

        val completionTag = when {
            completedWorking.isEmpty() -> SessionCompletionTag.PARTIAL_COMPLETED
            fatigueLevel == FatigueLevel.SEVERE -> SessionCompletionTag.RECOVERY_SESSION
            fatigueLevel == FatigueLevel.FATIGUED || hadAdaptiveAdjustment -> SessionCompletionTag.ADAPTIVE_COMPLETED
            effectiveSets < 3 -> SessionCompletionTag.PARTIAL_COMPLETED
            else -> SessionCompletionTag.PLANNED_COMPLETED
        }

        val qualityLabel = when (completionTag) {
            SessionCompletionTag.ADAPTIVE_COMPLETED -> "疲劳期高质量完成"
            SessionCompletionTag.RECOVERY_SESSION -> "恢复性技术训练"
            SessionCompletionTag.PARTIAL_COMPLETED -> if (completedWorking.isEmpty()) "轻量/记录中" else "已完成基础刺激"
            SessionCompletionTag.ENDED_EARLY -> "提前结束"
            SessionCompletionTag.SKIPPED -> "已跳过"
            SessionCompletionTag.CANCELED -> "已取消"
            SessionCompletionTag.PLANNED_COMPLETED -> if (effectiveSets >= 4) "有效训练刺激达标" else "已完成标准训练"
        }

        val note = when {
            completionTag == SessionCompletionTag.ADAPTIVE_COMPLETED && effectiveSets >= 2 ->
                "在疲劳状态下通过合理降重完成 $effectiveSets 组有效刺激，保持了肌肉信号并控制了额外疲劳，并非训练失败。"
            avgRpe != null && avgRpe >= 9.5 ->
                "本次主观强度极高（平均 RPE ${"%.1f".format(avgRpe)}），注意接下来 48 小时恢复与睡眠。"
            else ->
                "共完成 $effectiveSets 组有效正式组，结合重量、次数与相对强度综合评估状态稳定。"
        }

        return WorkoutEvaluationSummary(
            effectiveWorkingSets = effectiveSets,
            bestEstimated1RmKg = bestE1Rm,
            avgRpe = avgRpe,
            avgRir = avgRir,
            qualityLabel = qualityLabel,
            coachingNote = note,
            completionTag = completionTag
        )
    }
}
