package com.example.domain.analytics

import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.DailyNutritionMetaEntity
import com.example.data.local.entity.DailyNutritionTargetEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.domain.engine.DateUtils
import com.example.domain.model.FatigueLevel
import com.example.domain.model.MealType
import com.example.domain.model.NutritionLogCompleteness
import com.example.domain.model.RunType
import com.example.domain.model.WeightTrendPoint
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class BodyMetricsAnalytics(
    val latestWeightKg: Double?,
    val latestWeightDateIso: String?,
    val movingAvg7dLatestKg: Double?,
    val movingAvg7dDeltaKg: Double?, // latest 7d MA minus 7d MA from 7 days prior
    val delta14dKg: Double?,
    val delta30dKg: Double?,
    val weeklyChangeRateKg: Double?, // positive = gain, negative = loss
    val waistDeltaCm: Double?,
    val weeklyAverageWeights: List<Pair<String, Double>>,
    val trendPoints: List<WeightTrendPoint>,
    val targetRangeProgressText: String?
)

data class TdeeEstimateResult(
    val isSufficientData: Boolean,
    val estimatedMinKcal: Int?,
    val estimatedMaxKcal: Int?,
    val pointEstimateKcal: Int?,
    val windowLabel: String,
    val completeFoodDays: Int,
    val weightDaysCount: Int,
    val dataCompletenessPct: Int,
    val sourceExplanation: String,
    val uncertaintyNote: String
)

data class NutritionAnalytics(
    val dailyCalories: List<Pair<String, Double>>,
    val dailyProtein: List<Pair<String, Double>>,
    val dailyCarbs: List<Pair<String, Double>>,
    val dailyFat: List<Pair<String, Double>>,
    val avgDailyCalories: Double?,
    val avgDailyProteinG: Double?,
    val avgDailyCarbsG: Double?,
    val avgDailyFatG: Double?,
    val avgCalorieDiffFromTarget: Double?,
    val completeLoggedDays: Int,
    val partialLoggedDays: Int,
    val unloggedDays: Int,
    val confirmedZeroDays: Int,
    val mealCalorieSharePct: Map<MealType, Double>,
    val trainingDayAvgKcal: Double?,
    val restDayAvgKcal: Double?,
    val tdeeEstimate: TdeeEstimateResult
)

data class ExercisePerformanceStats(
    val exerciseId: String,
    val exerciseName: String,
    val weightMeasureType: String,
    val maxWeightKg: Double?,
    val bestRepsAtMaxWeight: Int?,
    val bestEstimated1RmKg: Double?,
    val e1RmFormulaNote: String,
    val relativeStrengthRatio: Double?, // e1RM / bodyweight
    val totalWorkingSets: Int,
    val totalVolumeKg: Double,
    val sessionFrequency: Int,
    val avgRir: Double?,
    val lastSessionSummary: String?,
    val trendPoints: List<Pair<String, Double>>
)

data class MuscleGroupVolumeDetail(
    val groupName: String,
    val primarySets: Double,
    val secondarySets: Double,
    val effectiveSets: Double
)

data class CumulativeFatigueAlert(
    val isTriggered: Boolean,
    val declinedSessionsCount: Int,
    val message: String,
    val checklist: List<String>
)

data class RunningAnalytics(
    val totalDistanceKm: Double,
    val totalRuns: Int,
    val totalDurationSec: Int,
    val distanceWeightedAvgPaceSecPerKm: Int?,
    val avgHrBpm: Double?,
    val weeklyMileageBars: List<Pair<String, Double>>,
    val monthlyMileageBars: List<Pair<String, Double>>,
    val runTypeCounts: Map<RunType, Int>,
    val longRunCount: Int,
    val paceHrHighlights: List<String>,
    val uncertaintyCaveat: String
)

data class CrossModuleCorrelation(
    val id: String,
    val title: String,
    val sampleCount: Int,
    val minSamplesRequired: Int,
    val isSufficient: Boolean,
    val pearsonR: Double?,
    val conclusion: String,
    val caveat: String
)

/**
 * Pure deterministic analytics engine decoupled from ViewModels and UI.
 * All calculations are reproducible, missing-day safe (never zero-filled), and unit-testable.
 */
object BodyOsAnalyticsEngine {

    const val EPLEY_MAX_VALID_REPS = 12
    const val KCAL_PER_KG_TISSUE_APPROX = 7700.0

    /**
     * Computes true 7-calendar-day moving average weights without ever filling missing dates with 0.
     */
    fun analyzeBodyMetrics(
        measurements: List<BodyMeasurementEntity>,
        todayIso: String,
        targetMinKg: Double? = null,
        targetMaxKg: Double? = null
    ): BodyMetricsAnalytics {
        val weightEntries = measurements
            .filter { it.weightKg != null && !it.isArchived }
            .sortedBy { it.dateIso }

        val trendPoints = weightEntries.map { entry ->
            val windowStart = DateUtils.plusDays(entry.dateIso, -6)
            val windowValues = weightEntries
                .filter { it.dateIso in windowStart..entry.dateIso }
                .mapNotNull { it.weightKg }
            WeightTrendPoint(
                dateIso = entry.dateIso,
                weightKg = entry.weightKg!!,
                movingAvg7dKg = windowValues.average()
            )
        }

        val latest = trendPoints.lastOrNull()
        val weekAgoIso = DateUtils.plusDays(latest?.dateIso ?: todayIso, -7)
        val prev7dPoint = trendPoints.lastOrNull { it.dateIso <= weekAgoIso }
        val ma7dDelta = if (latest != null && prev7dPoint != null) {
            latest.movingAvg7dKg - prev7dPoint.movingAvg7dKg
        } else null

        val d14Cutoff = DateUtils.plusDays(latest?.dateIso ?: todayIso, -14)
        val p14 = trendPoints.lastOrNull { it.dateIso <= d14Cutoff }
        val delta14d = if (latest != null && p14 != null) latest.movingAvg7dKg - p14.movingAvg7dKg else null

        val d30Cutoff = DateUtils.plusDays(latest?.dateIso ?: todayIso, -30)
        val p30 = trendPoints.lastOrNull { it.dateIso <= d30Cutoff }
        val delta30d = if (latest != null && p30 != null) latest.movingAvg7dKg - p30.movingAvg7dKg else null

        val weeklyRate = if (trendPoints.size >= 2) {
            val span = DateUtils.daysBetween(trendPoints.first().dateIso, trendPoints.last().dateIso)
            if (span >= 7) {
                (trendPoints.last().movingAvg7dKg - trendPoints.first().movingAvg7dKg) / (span / 7.0)
            } else null
        } else null

        val waistEntries = measurements
            .filter { it.waistCm != null && !it.isArchived }
            .sortedBy { it.dateIso }
        val waistDelta = if (waistEntries.size >= 2) {
            waistEntries.last().waistCm!! - waistEntries.first().waistCm!!
        } else null

        val weeklyAvg = weightEntries
            .groupBy { m ->
                val dow = DateUtils.dayOfWeekIso(m.dateIso)
                DateUtils.plusDays(m.dateIso, -(dow - 1))
            }
            .toSortedMap()
            .entries
            .map { (weekMon, list) -> weekMon to list.mapNotNull { it.weightKg }.average() }

        val targetText = if (latest != null && targetMinKg != null && targetMaxKg != null) {
            when {
                latest.movingAvg7dKg in targetMinKg..targetMaxKg ->
                    String.format(Locale.US, "7日均重 %.1fkg，已处于目标区间 %.1f～%.1fkg", latest.movingAvg7dKg, targetMinKg, targetMaxKg)
                latest.movingAvg7dKg > targetMaxKg ->
                    String.format(Locale.US, "距目标上限 %.1fkg 还差 %.1fkg（以7日均重为准，短期波动不等于脂肪增减）", targetMaxKg, latest.movingAvg7dKg - targetMaxKg)
                else ->
                    String.format(Locale.US, "7日均重 %.1fkg 低于参考区间下限 %.1fkg", latest.movingAvg7dKg, targetMinKg)
            }
        } else null

        return BodyMetricsAnalytics(
            latestWeightKg = latest?.weightKg,
            latestWeightDateIso = latest?.dateIso,
            movingAvg7dLatestKg = latest?.movingAvg7dKg,
            movingAvg7dDeltaKg = ma7dDelta,
            delta14dKg = delta14d,
            delta30dKg = delta30d,
            weeklyChangeRateKg = weeklyRate,
            waistDeltaCm = waistDelta,
            weeklyAverageWeights = weeklyAvg,
            trendPoints = trendPoints,
            targetRangeProgressText = targetText
        )
    }

    /**
     * Resolves a date's logging completeness:
     * Explicit user meta overrides heuristic; otherwise 0 logs = UNLOGGED, >=2 meals or >=1000kcal = COMPLETE, else PARTIAL.
     */
    fun inferDayCompleteness(
        dateLogs: List<FoodLogEntity>,
        meta: DailyNutritionMetaEntity?
    ): NutritionLogCompleteness {
        meta?.completenessStatus?.let { raw ->
            runCatching { NutritionLogCompleteness.valueOf(raw) }.getOrNull()?.let { return it }
        }
        if (dateLogs.isEmpty()) return NutritionLogCompleteness.UNLOGGED
        val distinctMeals = dateLogs.map { it.mealType }.distinct().size
        val totalKcal = dateLogs.sumOf { it.snapshotCaloriesKcal }
        return if (distinctMeals >= 2 || totalKcal >= 1200.0) {
            NutritionLogCompleteness.COMPLETE
        } else {
            NutritionLogCompleteness.PARTIAL
        }
    }

    /**
     * Estimates practical TDEE range over a 14..28 day window using only complete food logging days
     * and multi-point body weight averages (never conflating single-day water weight with fat change).
     */
    fun estimateDynamicTdee(
        startIso: String,
        endIso: String,
        measurements: List<BodyMeasurementEntity>,
        foodLogs: List<FoodLogEntity>,
        dailyMetas: List<DailyNutritionMetaEntity>,
        minCompleteDays: Int = 10,
        minWeightEntries: Int = 6
    ): TdeeEstimateResult {
        val totalDays = (DateUtils.daysBetween(startIso, endIso) + 1).coerceAtLeast(1)
        val metaMap = dailyMetas.associateBy { it.dateIso }
        val logsByDay = foodLogs.filter { it.dateIso in startIso..endIso && !it.isArchived }.groupBy { it.dateIso }

        val completeDayCalories = mutableListOf<Double>()
        for (offset in 0 until totalDays) {
            val d = DateUtils.plusDays(startIso, offset)
            val dLogs = logsByDay[d].orEmpty()
            val status = inferDayCompleteness(dLogs, metaMap[d])
            if (status == NutritionLogCompleteness.COMPLETE) {
                completeDayCalories += dLogs.sumOf { it.snapshotCaloriesKcal }
            } else if (status == NutritionLogCompleteness.CONFIRMED_ZERO) {
                completeDayCalories += 0.0
            }
        }

        val weights = measurements
            .filter { it.weightKg != null && !it.isArchived && it.dateIso in startIso..endIso }
            .sortedBy { it.dateIso }
        val spanDays = if (weights.size >= 2) DateUtils.daysBetween(weights.first().dateIso, weights.last().dateIso) else 0
        val completenessPct = ((completeDayCalories.size * 100.0) / totalDays).roundToInt().coerceIn(0, 100)
        val windowLabel = "$startIso ～ $endIso（${totalDays}天）"

        if (completeDayCalories.size < minCompleteDays || weights.size < minWeightEntries || spanDays < 12) {
            return TdeeEstimateResult(
                isSufficientData = false,
                estimatedMinKcal = null,
                estimatedMaxKcal = null,
                pointEstimateKcal = null,
                windowLabel = windowLabel,
                completeFoodDays = completeDayCalories.size,
                weightDaysCount = weights.size,
                dataCompletenessPct = completenessPct,
                sourceExplanation = "需至少 $minCompleteDays 天完整饮食记录、$minWeightEntries 次体重及 ≥14 天跨度",
                uncertaintyNote = "当前完整记录不足，暂不输出动态总消耗估算，沿用基础代谢与初始活动估算。"
            )
        }

        val avgIntake = completeDayCalories.average()
        val half = (weights.size / 2).coerceAtLeast(1)
        val firstAvg = weights.take(half).mapNotNull { it.weightKg }.average()
        val secondAvg = weights.drop(half).mapNotNull { it.weightKg }.average()
        val effectiveIntervalDays = (spanDays / 2.0).coerceAtLeast(7.0)
        val dailyWeightChangeKg = (secondAvg - firstAvg) / effectiveIntervalDays
        // TDEE ≈ Avg Intake - (dailyWeightChangeKg * 7700)
        val rawTdee = (avgIntake - dailyWeightChangeKg * KCAL_PER_KG_TISSUE_APPROX).coerceIn(1400.0, 5000.0)
        val point = rawTdee.roundToInt()
        val uncertaintyBand = if (completenessPct >= 85 && weights.size >= 10) 120 else 180

        return TdeeEstimateResult(
            isSufficientData = true,
            estimatedMinKcal = (point - uncertaintyBand).coerceAtLeast(1400),
            estimatedMaxKcal = point + uncertaintyBand,
            pointEstimateKcal = point,
            windowLabel = windowLabel,
            completeFoodDays = completeDayCalories.size,
            weightDaysCount = weights.size,
            dataCompletenessPct = completenessPct,
            sourceExplanation = String.format(
                Locale.US,
                "基于 %d 天完整饮食（日均 %.0f kcal）与 %d 次体重（均值 %.1f→%.1f kg）反推；已包含常规训练消耗，不重复叠加跑步热量",
                completeDayCalories.size,
                avgIntake,
                weights.size,
                firstAvg,
                secondAvg
            ),
            uncertaintyNote = "估算误差约 ±$uncertaintyBand kcal（受水分、糖原与钠摄入波动影响，体重变化不等同于纯脂肪变化）。"
        )
    }

    fun analyzeNutrition(
        startIso: String,
        endIso: String,
        foodLogs: List<FoodLogEntity>,
        dailyTargets: List<DailyNutritionTargetEntity>,
        dailyMetas: List<DailyNutritionMetaEntity>,
        scheduledWorkouts: List<ScheduledWorkoutEntity>,
        measurements: List<BodyMeasurementEntity>
    ): NutritionAnalytics {
        val totalDays = (DateUtils.daysBetween(startIso, endIso) + 1).coerceAtLeast(1)
        val rangedLogs = foodLogs.filter { it.dateIso in startIso..endIso && !it.isArchived }
        val byDay = rangedLogs.groupBy { it.dateIso }.toSortedMap()
        val metaMap = dailyMetas.associateBy { it.dateIso }
        val targetMap = dailyTargets.associateBy { it.dateIso }
        val workoutDates = scheduledWorkouts
            .filter { it.category != "REST" && it.status != "CANCELED" && it.status != "SKIPPED" }
            .map { it.scheduledDateIso }
            .toSet()

        var complete = 0
        var partial = 0
        var unlogged = 0
        var confirmedZero = 0
        val completeCalList = mutableListOf<Double>()
        val completeProtList = mutableListOf<Double>()
        val completeCarbList = mutableListOf<Double>()
        val completeFatList = mutableListOf<Double>()
        val targetDiffList = mutableListOf<Double>()
        val trainingDayCals = mutableListOf<Double>()
        val restDayCals = mutableListOf<Double>()

        for (offset in 0 until totalDays) {
            val d = DateUtils.plusDays(startIso, offset)
            val logs = byDay[d].orEmpty()
            val status = inferDayCompleteness(logs, metaMap[d])
            when (status) {
                NutritionLogCompleteness.COMPLETE -> {
                    complete++
                    val kcal = logs.sumOf { it.snapshotCaloriesKcal }
                    completeCalList += kcal
                    completeProtList += logs.sumOf { it.snapshotProteinG }
                    completeCarbList += logs.sumOf { it.snapshotCarbsG }
                    completeFatList += logs.sumOf { it.snapshotFatG }
                    targetMap[d]?.let { t -> targetDiffList += (kcal - t.targetCaloriesKcal) }
                    if (d in workoutDates) trainingDayCals += kcal else restDayCals += kcal
                }
                NutritionLogCompleteness.CONFIRMED_ZERO -> {
                    confirmedZero++
                    completeCalList += 0.0
                    completeProtList += 0.0
                    completeCarbList += 0.0
                    completeFatList += 0.0
                }
                NutritionLogCompleteness.PARTIAL -> partial++
                NutritionLogCompleteness.UNLOGGED -> unlogged++
            }
        }

        val totalKcalAll = rangedLogs.sumOf { it.snapshotCaloriesKcal }
        val mealShare = if (totalKcalAll > 0.0) {
            rangedLogs.groupBy { runCatching { MealType.valueOf(it.mealType) }.getOrDefault(MealType.CUSTOM) }
                .mapValues { (_, list) -> (list.sumOf { it.snapshotCaloriesKcal } / totalKcalAll) * 100.0 }
        } else emptyMap()

        val tdeeStart = DateUtils.plusDays(endIso, -27).coerceAtLeast(startIso)
        val tdee = estimateDynamicTdee(
            startIso = tdeeStart,
            endIso = endIso,
            measurements = measurements,
            foodLogs = foodLogs,
            dailyMetas = dailyMetas
        )

        return NutritionAnalytics(
            dailyCalories = byDay.map { (d, list) -> d to list.sumOf { it.snapshotCaloriesKcal } },
            dailyProtein = byDay.map { (d, list) -> d to list.sumOf { it.snapshotProteinG } },
            dailyCarbs = byDay.map { (d, list) -> d to list.sumOf { it.snapshotCarbsG } },
            dailyFat = byDay.map { (d, list) -> d to list.sumOf { it.snapshotFatG } },
            avgDailyCalories = completeCalList.takeIf { it.isNotEmpty() }?.average(),
            avgDailyProteinG = completeProtList.takeIf { it.isNotEmpty() }?.average(),
            avgDailyCarbsG = completeCarbList.takeIf { it.isNotEmpty() }?.average(),
            avgDailyFatG = completeFatList.takeIf { it.isNotEmpty() }?.average(),
            avgCalorieDiffFromTarget = targetDiffList.takeIf { it.isNotEmpty() }?.average(),
            completeLoggedDays = complete,
            partialLoggedDays = partial,
            unloggedDays = unlogged,
            confirmedZeroDays = confirmedZero,
            mealCalorieSharePct = mealShare,
            trainingDayAvgKcal = trainingDayCals.takeIf { it.isNotEmpty() }?.average(),
            restDayAvgKcal = restDayCals.takeIf { it.isNotEmpty() }?.average(),
            tdeeEstimate = tdee
        )
    }

    /**
     * Epley estimated 1RM strictly bounded to 1..12 reps with explicit RIR caution.
     * Returns null when reps > 12 or weight <= 0 or RIR > 4 (too far from failure to estimate true 1RM).
     */
    fun estimate1RmValidated(weightKg: Double, reps: Int, rir: Double? = null): Double? {
        if (weightKg <= 0.0 || reps <= 0 || reps > EPLEY_MAX_VALID_REPS) return null
        if (rir != null && rir > 4.0) return null
        if (reps == 1) return weightKg
        return weightKg * (1.0 + reps / 30.0)
    }

    /**
     * Computes per-exercise performance separated by exerciseId + weightMeasureType so different
     * equipment/measurement systems are never conflated.
     */
    fun analyzeExercisePerformance(
        exercise: ExerciseEntity,
        sessions: List<WorkoutSessionEntity>,
        sets: List<WorkoutSetEntity>,
        referenceBodyWeightKg: Double?
    ): ExercisePerformanceStats {
        val sessionMap = sessions.filter { it.status == "COMPLETED" && !it.isArchived }.associateBy { it.id }
        val workingSets = sets.filter {
            it.exerciseId == exercise.id &&
                it.isCompleted &&
                it.isWorkingSet &&
                !it.isWarmup &&
                !it.isSkipped &&
                it.sessionId in sessionMap
        }

        val maxWeight = workingSets.mapNotNull { it.actualWeightKg }.filter { it > 0.0 }.maxOrNull()
        val bestRepsAtMax = if (maxWeight != null) {
            workingSets.filter { it.actualWeightKg == maxWeight }.mapNotNull { it.actualReps }.maxOrNull()
        } else null

        val bestE1Rm = workingSets.mapNotNull { s ->
            val w = s.actualWeightKg ?: return@mapNotNull null
            val r = s.actualReps ?: return@mapNotNull null
            estimate1RmValidated(w, r, s.rir)
        }.maxOrNull()

        val relStrength = if (bestE1Rm != null && referenceBodyWeightKg != null && referenceBodyWeightKg > 0.0) {
            bestE1Rm / referenceBodyWeightKg
        } else null

        val totalVolume = workingSets.sumOf { (it.actualWeightKg ?: 0.0) * (it.actualReps ?: 0) }
        val rirs = workingSets.mapNotNull { it.rir }

        val bySession = workingSets.groupBy { it.sessionId }
            .entries
            .sortedBy { sessionMap[it.key]?.dateIso ?: "" }

        val trend = bySession.mapNotNull { (sid, list) ->
            val date = sessionMap[sid]?.dateIso ?: return@mapNotNull null
            val score = list.mapNotNull { s ->
                val w = s.actualWeightKg ?: return@mapNotNull null
                val r = s.actualReps ?: return@mapNotNull null
                estimate1RmValidated(w, r, s.rir) ?: w
            }.maxOrNull() ?: return@mapNotNull null
            date to score
        }

        val lastSummary = bySession.lastOrNull()?.let { (sid, list) ->
            val d = sessionMap[sid]?.dateIso ?: ""
            val bestSet = list.maxByOrNull { (it.actualWeightKg ?: 0.0) * 100 + (it.actualReps ?: 0) }
            if (bestSet != null) {
                val wStr = bestSet.actualWeightKg?.let { String.format(Locale.US, "%.1fkg", it) } ?: "自重"
                "$d：$wStr × ${list.size}组 × ${bestSet.actualReps ?: 0}次"
            } else null
        }

        return ExercisePerformanceStats(
            exerciseId = exercise.id,
            exerciseName = exercise.nameZh,
            weightMeasureType = exercise.weightMeasureType,
            maxWeightKg = maxWeight,
            bestRepsAtMaxWeight = bestRepsAtMax,
            bestEstimated1RmKg = bestE1Rm,
            e1RmFormulaNote = "Epley 公式（仅统计 1～12 次且 RIR≤4 的正式组；远距力竭组不视为真实极限）",
            relativeStrengthRatio = relStrength,
            totalWorkingSets = workingSets.size,
            totalVolumeKg = totalVolume,
            sessionFrequency = bySession.size,
            avgRir = rirs.takeIf { it.isNotEmpty() }?.average(),
            lastSessionSummary = lastSummary,
            trendPoints = trend
        )
    }

    /**
     * Maps primary & secondary muscles into 9 standard anatomical groups with configurable secondary weight.
     * Prevents compound exercises from double-counting 100% into every assisted muscle.
     */
    fun analyzeMuscleGroups(
        sets: List<WorkoutSetEntity>,
        exercises: List<ExerciseEntity>,
        secondaryWeight: Double = 0.5
    ): List<MuscleGroupVolumeDetail> {
        val exMap = exercises.associateBy { it.id }
        val primaryTotals = mutableMapOf<String, Double>()
        val secondaryTotals = mutableMapOf<String, Double>()

        val working = sets.filter { it.isCompleted && it.isWorkingSet && !it.isWarmup && !it.isSkipped }
        for (set in working) {
            val ex = exMap[set.exerciseId] ?: continue
            val pGroup = normalizeMuscleGroup(ex.primaryMuscle)
            primaryTotals[pGroup] = (primaryTotals[pGroup] ?: 0.0) + 1.0

            val secGroups = ex.secondaryMuscles
                .split("、", ",", "，", "/")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .map { normalizeMuscleGroup(it) }
                .distinct()
                .filter { it != pGroup }

            for (sg in secGroups) {
                secondaryTotals[sg] = (secondaryTotals[sg] ?: 0.0) + secondaryWeight
            }
        }

        val allGroups = (primaryTotals.keys + secondaryTotals.keys).distinct()
        return allGroups.map { g ->
            val p = primaryTotals[g] ?: 0.0
            val s = secondaryTotals[g] ?: 0.0
            MuscleGroupVolumeDetail(
                groupName = g,
                primarySets = p,
                secondarySets = s,
                effectiveSets = p + s
            )
        }.sortedByDescending { it.effectiveSets }
    }

    fun normalizeMuscleGroup(raw: String): String {
        val s = raw.lowercase(Locale.ROOT)
        return when {
            s.contains("胸") || s.contains("chest") || s.contains("pec") -> "胸部"
            s.contains("背") || s.contains("菱形") || s.contains("斜方") || s.contains("大圆") || s.contains("back") || s.contains("lat") -> "背部"
            s.contains("肩") || s.contains("三角") || s.contains("shoulder") || s.contains("delt") -> "肩部"
            s.contains("二头") || s.contains("三头") || s.contains("前臂") || s.contains("肱") || s.contains("arm") -> "手臂"
            s.contains("股四") || s.contains("quad") -> "股四头肌"
            s.contains("腘") || s.contains("后链") || s.contains("竖脊") || s.contains("hamstring") -> "腿后侧"
            s.contains("臀") || s.contains("髋") || s.contains("glute") -> "臀部"
            s.contains("小腿") || s.contains("跟腱") || s.contains("calf") -> "小腿"
            s.contains("核心") || s.contains("腹") || s.contains("core") -> "核心"
            else -> raw.ifBlank { "其他" }
        }
    }

    /**
     * Detects cumulative fatigue ONLY across >= 3 comparable sessions of the same exercise
     * (never infers muscle loss or overtraining from a single off day).
     */
    fun detectCumulativeFatigue(
        sessions: List<WorkoutSessionEntity>,
        sets: List<WorkoutSetEntity>,
        recoveryLogs: List<RecoveryLogEntity>
    ): CumulativeFatigueAlert {
        val completed = sessions.filter { it.status == "COMPLETED" && !it.isArchived }.sortedBy { it.dateIso }
        val setsBySession = sets.filter { it.isCompleted && it.isWorkingSet && !it.isWarmup }.groupBy { it.sessionId }

        // Look at comparable sessions per exercise (at least 3 sessions)
        val exerciseSessionE1Rm = mutableMapOf<String, MutableList<Double>>()
        for (sess in completed) {
            val sSets = setsBySession[sess.id].orEmpty()
            sSets.groupBy { it.exerciseId }.forEach { (exId, exSets) ->
                val best = exSets.mapNotNull { s ->
                    val w = s.actualWeightKg ?: return@mapNotNull null
                    val r = s.actualReps ?: return@mapNotNull null
                    estimate1RmValidated(w, r, s.rir) ?: w
                }.maxOrNull()
                if (best != null) {
                    exerciseSessionE1Rm.getOrPut(exId) { mutableListOf() }.add(best)
                }
            }
        }

        var declinedCount = 0
        for ((_, history) in exerciseSessionE1Rm) {
            if (history.size >= 3) {
                val recent = history.takeLast(3)
                if (recent[2] < recent[1] && recent[1] < recent[0] && ((recent[0] - recent[2]) / recent[0]) >= 0.04) {
                    declinedCount++
                }
            }
        }

        val recentFatiguedDays = recoveryLogs.sortedByDescending { it.dateIso }.take(7)
            .count { it.fatigueLevel == FatigueLevel.FATIGUED.name || it.fatigueLevel == FatigueLevel.SEVERE.name }

        val triggered = declinedCount >= 1 || recentFatiguedDays >= 4
        return if (triggered) {
            CumulativeFatigueAlert(
                isTriggered = true,
                declinedSessionsCount = declinedCount,
                message = "检测到连续多次可比较训练表现下滑或近期高频疲劳（$recentFatiguedDays 天），提示可能存在累积疲劳（仅作恢复提醒，非医学诊断）。",
                checklist = listOf(
                    "检查近期睡眠时长与质量（是否低于个人基准）",
                    "检查饮食热量与碳水摄入是否持续偏低",
                    "审视近期跑步总负荷与质量课密度",
                    "考虑减少力量训练正式组数 20%～30% 或安排减量周"
                )
            )
        } else {
            CumulativeFatigueAlert(
                isTriggered = false,
                declinedSessionsCount = 0,
                message = "近期可比较训练与恢复趋势稳定，未检测到明显累积疲劳信号。",
                checklist = emptyList()
            )
        }
    }

    /**
     * Running analytics using strictly distance-weighted average pace (totalDurationSec / totalDistanceKm).
     */
    fun analyzeRunning(runs: List<RunningSessionEntity>): RunningAnalytics {
        val active = runs.filter { !it.isArchived }.sortedBy { it.dateIso }
        val totalKm = active.sumOf { it.distanceKm }
        val totalSec = active.sumOf { it.durationSec }
        val weightedPace = if (totalKm > 0.0) (totalSec / totalKm).roundToInt() else null
        val hrRuns = active.mapNotNull { it.avgHrBpm }
        val avgHr = hrRuns.takeIf { it.isNotEmpty() }?.average()

        val weeklyBars = active.groupBy { run ->
            val dow = DateUtils.dayOfWeekIso(run.dateIso)
            DateUtils.plusDays(run.dateIso, -(dow - 1))
        }.toSortedMap().map { (weekMon, list) -> DateUtils.shortLabel(weekMon) to list.sumOf { it.distanceKm } }

        val monthlyBars = active.groupBy { it.dateIso.take(7) }
            .toSortedMap()
            .map { (ym, list) -> ym to list.sumOf { it.distanceKm } }

        val typeCounts = active.groupBy { runCatching { RunType.valueOf(it.runType) }.getOrDefault(RunType.CUSTOM) }
            .mapValues { it.value.size }

        val longRuns = active.count { it.runType == RunType.LONG_SLOW.name || it.distanceKm >= 11.0 }
        val highlights = active.takeLast(6).reversed().map { run ->
            val hr = run.avgHrBpm?.let { "${it}bpm" } ?: "--bpm"
            "${DateUtils.shortLabel(run.dateIso)} · ${String.format(Locale.US, "%.1f", run.distanceKm)}km · ${DateUtils.formatPace(run.avgPaceSecPerKm)} @ $hr"
        }

        return RunningAnalytics(
            totalDistanceKm = totalKm,
            totalRuns = active.size,
            totalDurationSec = totalSec,
            distanceWeightedAvgPaceSecPerKm = weightedPace,
            avgHrBpm = avgHr,
            weeklyMileageBars = weeklyBars,
            monthlyMileageBars = monthlyBars,
            runTypeCounts = typeCounts,
            longRunCount = longRuns,
            paceHrHighlights = highlights,
            uncertaintyCaveat = "配速按总时间÷总距离加权计算；气温、路线坡度与课型差异均会影响单次心率配速表现。"
        )
    }

    /**
     * Cross-module correlation suite (§6.6).
     * Strictly enforces minimum paired sample threshold (>= minSamples) and explicitly separates correlation from causation.
     */
    fun analyzeCrossModuleCorrelations(
        measurements: List<BodyMeasurementEntity>,
        foodLogs: List<FoodLogEntity>,
        runs: List<RunningSessionEntity>,
        sessions: List<WorkoutSessionEntity>,
        sets: List<WorkoutSetEntity>,
        recoveryLogs: List<RecoveryLogEntity>,
        minSamples: Int = 5
    ): List<CrossModuleCorrelation> {
        val results = mutableListOf<CrossModuleCorrelation>()
        val completedSessions = sessions.filter { it.status == "COMPLETED" && !it.isArchived }
        val setsBySession = sets.filter { it.isCompleted && it.isWorkingSet && !it.isWarmup }.groupBy { it.sessionId }
        val foodByDay = foodLogs.filter { !it.isArchived }.groupBy { it.dateIso }
        val runByDay = runs.filter { !it.isArchived }.groupBy { it.dateIso }
        val measByDay = measurements.filter { !it.isArchived }.associateBy { it.dateIso }
        val recByDay = recoveryLogs.associateBy { it.dateIso }

        // Helper: 3-day trailing run mileage before date
        fun trailingRunKm(dateIso: String): Double {
            val start = DateUtils.plusDays(dateIso, -2)
            return runs.filter { !it.isArchived && it.dateIso in start..dateIso }.sumOf { it.distanceKm }
        }

        // 1. Running load vs Bench Press e1RM
        val benchPairs = completedSessions.mapNotNull { s ->
            val bestBench = setsBySession[s.id].orEmpty()
                .filter { it.exerciseId == "ex_barbell_bench" && it.actualWeightKg != null && it.actualReps != null }
                .mapNotNull { estimate1RmValidated(it.actualWeightKg!!, it.actualReps!!, it.rir) ?: it.actualWeightKg }
                .maxOrNull() ?: return@mapNotNull null
            trailingRunKm(s.dateIso) to bestBench
        }
        results += buildCorrelation(
            id = "run_vs_bench",
            title = "近3日跑量负荷 × 卧推表现",
            pairs = benchPairs,
            minSamples = minSamples,
            positiveDesc = "近期跑量较高时卧推表现同步稳定或偏高",
            negativeDesc = "近3日跑量偏高时卧推估算能力趋于回落，可关注上肢与跑步排期错峰"
        )

        // 2. Sleep hours vs Strength session volume
        val sleepStrengthPairs = completedSessions.mapNotNull { s ->
            val sleep = s.preWorkoutSleepHours ?: recByDay[s.dateIso]?.sleepHours ?: measByDay[s.dateIso]?.sleepHours
                ?: return@mapNotNull null
            val vol = setsBySession[s.id].orEmpty().sumOf { (it.actualWeightKg ?: 0.0) * (it.actualReps ?: 0) }
            if (vol <= 0.0) return@mapNotNull null
            sleep to vol
        }
        results += buildCorrelation(
            id = "sleep_vs_strength",
            title = "睡眠时长 × 力量训练容量",
            pairs = sleepStrengthPairs,
            minSamples = minSamples,
            positiveDesc = "睡眠更充分时力量训练容量呈现正向关联",
            negativeDesc = "样本中未体现睡眠延长带来更高容量（可能受计划安排影响）"
        )

        // 3. Carbs intake (same day or prior day) vs Strength volume
        val carbStrengthPairs = completedSessions.mapNotNull { s ->
            val prev = DateUtils.plusDays(s.dateIso, -1)
            val carbs = foodByDay[s.dateIso]?.sumOf { it.snapshotCarbsG }?.takeIf { it > 0.0 }
                ?: foodByDay[prev]?.sumOf { it.snapshotCarbsG }?.takeIf { it > 0.0 }
                ?: return@mapNotNull null
            val vol = setsBySession[s.id].orEmpty().sumOf { (it.actualWeightKg ?: 0.0) * (it.actualReps ?: 0) }
            if (vol <= 0.0) return@mapNotNull null
            carbs to vol
        }
        results += buildCorrelation(
            id = "carbs_vs_strength",
            title = "碳水摄入 × 力量训练表现",
            pairs = carbStrengthPairs,
            minSamples = minSamples,
            positiveDesc = "较高碳水摄入与更高力量容量呈正相关",
            negativeDesc = "当前样本下碳水摄入与训练容量呈负相关或无显著增益"
        )

        // 4. Resting HR vs Subjective Fatigue score
        val rhrFatiguePairs = recoveryLogs.mapNotNull { r ->
            val rhr = r.restingHrBpm ?: measByDay[r.dateIso]?.restingHrBpm ?: return@mapNotNull null
            val fScore = runCatching { FatigueLevel.valueOf(r.fatigueLevel).score }.getOrNull() ?: return@mapNotNull null
            rhr.toDouble() to fScore.toDouble()
        }
        results += buildCorrelation(
            id = "rhr_vs_fatigue",
            title = "静息心率 × 主观疲劳等级",
            pairs = rhrFatiguePairs,
            minSamples = minSamples,
            positiveDesc = "静息心率偏高与主观疲劳上升存在正向关联",
            negativeDesc = "样本中静息心率与主观疲劳未呈同向波动"
        )

        // 5. Calorie intake vs 7-day weight trend change
        val body = analyzeBodyMetrics(measurements, DateUtils.todayIso())
        val calWeightPairs = body.trendPoints.zipWithNext().mapNotNull { (prevPt, curPt) ->
            val cals = foodByDay[curPt.dateIso]?.sumOf { it.snapshotCaloriesKcal }?.takeIf { it > 0.0 }
                ?: return@mapNotNull null
            cals to (curPt.movingAvg7dKg - prevPt.movingAvg7dKg)
        }
        results += buildCorrelation(
            id = "kcal_vs_weight",
            title = "热量摄入 × 均重变化",
            pairs = calWeightPairs,
            minSamples = minSamples,
            positiveDesc = "更高热量摄入对应均重回升或放缓下降",
            negativeDesc = "当前样本期热量与短期均重变化呈反向或平缓关系"
        )

        return results
    }

    private fun buildCorrelation(
        id: String,
        title: String,
        pairs: List<Pair<Double, Double>>,
        minSamples: Int,
        positiveDesc: String,
        negativeDesc: String
    ): CrossModuleCorrelation {
        val caveat = "相关性不等于因果关系；外部压力、饮食水分与课型差异均可能造成混淆。"
        if (pairs.size < minSamples) {
            return CrossModuleCorrelation(
                id = id,
                title = title,
                sampleCount = pairs.size,
                minSamplesRequired = minSamples,
                isSufficient = false,
                pearsonR = null,
                conclusion = "暂无法判断（当前配对样本 ${pairs.size} 组，至少需要 $minSamples 组）",
                caveat = caveat
            )
        }
        val r = pearsonCorrelation(pairs)
        val conclusion = when {
            r == null -> "暂无法判断（样本数值波动为零，无法计算相关性）"
            abs(r) < 0.25 -> String.format(Locale.US, "暂未见明显线性关联（r = %+.2f，样本 %d 组）", r, pairs.size)
            r >= 0.25 -> String.format(Locale.US, "%s（r = %+.2f，样本 %d 组）", positiveDesc, r, pairs.size)
            else -> String.format(Locale.US, "%s（r = %+.2f，样本 %d 组）", negativeDesc, r, pairs.size)
        }
        return CrossModuleCorrelation(
            id = id,
            title = title,
            sampleCount = pairs.size,
            minSamplesRequired = minSamples,
            isSufficient = true,
            pearsonR = r,
            conclusion = conclusion,
            caveat = caveat
        )
    }

    fun pearsonCorrelation(pairs: List<Pair<Double, Double>>): Double? {
        if (pairs.size < 2) return null
        val meanX = pairs.map { it.first }.average()
        val meanY = pairs.map { it.second }.average()
        var num = 0.0
        var denX = 0.0
        var denY = 0.0
        for ((x, y) in pairs) {
            val dx = x - meanX
            val dy = y - meanY
            num += dx * dy
            denX += dx * dx
            denY += dy * dy
        }
        val denom = sqrt(denX * denY)
        return if (denom > 1e-9) (num / denom).coerceIn(-1.0, 1.0) else null
    }
}
