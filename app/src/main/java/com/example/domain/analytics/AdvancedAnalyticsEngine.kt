package com.example.domain.analytics

import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.RunningSessionDetailEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.domain.engine.DateUtils
import com.example.domain.model.FatigueLevel
import com.example.domain.model.RunType
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

data class RunningLoadAnalytics(
    val windowLabel: String,
    val totalSessionRpeLoad: Double?,        // Sum(durationMin * sessionRpe) — strictly separate from TRIMP!
    val sessionRpeRunCount: Int,
    val totalBanisterTrimp: Double?,         // Explicit Banister TRIMP formula — strictly separate from sRPE!
    val trimpRunCount: Int,
    val trimpFormulaNote: String,
    val hrZoneSeconds: Map<String, Int>,     // Z1..Z5 seconds
    val hrZoneSourceNote: String,
    val highIntensityRunRatioPct: Double?,   // (LT + INTERVAL + RACE) / total runs
    val longRunRatioPct: Double?,            // Long runs / total runs
    val acute7dKm: Double,
    val chronicWeeklyAvg28dKm: Double,
    val acuteToChronicVolumeRatio: Double?,  // 7d / 28d weekly avg (NOT an injury probability model!)
    val volumeChangeCaveat: String
)

data class RirDistribution(
    val rir0To1Count: Int,
    val rir1_5To2_5Count: Int,
    val rir3PlusCount: Int,
    val unrecordedRirCount: Int
)

data class EnhancedStrengthAnalytics(
    val rirDistribution: RirDistribution,
    val adaptiveAdjustedSessionsCount: Int,
    val totalCompletedSessionsCount: Int,
    val sameWeightBestRepsTrend: List<Pair<String, Int>>, // (dateIso, bestReps) for modal working weight
    val referenceModalWeightKg: Double?
)

data class ScatterPoint(
    val x: Double,
    val y: Double,
    val label: String
)

data class ExtendedCorrelationCard(
    val id: String,
    val title: String,
    val xAxisLabel: String,
    val yAxisLabel: String,
    val windowLabel: String,
    val sampleCount: Int,
    val minSamplesRequired: Int,
    val dataCompletenessPct: Int,
    val isSufficient: Boolean,
    val pearsonR: Double?,
    val conclusion: String,
    val caveat: String,
    val scatterPoints: List<ScatterPoint>
)

/**
 * V1.5 Advanced Training Load & Cross-Module Correlation Analytics Engine.
 * Guarantees:
 * - Never mixes Session RPE Load with Banister TRIMP into a fake composite index.
 * - Never claims injury prediction from acute:chronic ratio.
 * - Strictly outputs "暂无法判断" when paired samples < minSamplesRequired.
 * - Documents every formula, window, sample count, and non-causality caveat.
 */
object AdvancedAnalyticsEngine {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val zoneMapAdapter = moshi.adapter<Map<String, Int>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Int::class.javaObjectType)
    )

    /**
     * Explicit Banister TRIMP for a single run:
     *   hrRatio = (avgHr - restingHr) / (maxHr - restingHr)  (clamped 0..1)
     *   TRIMP = durationMin * hrRatio * 0.64 * exp(1.92 * hrRatio)  (male coefficient; female 0.86 / 1.67)
     * Returns null when avgHr, restingHr, or maxHr is missing or invalid.
     */
    fun computeBanisterTrimp(
        durationSec: Int,
        avgHrBpm: Int?,
        restingHrBpm: Int?,
        maxHrBpm: Int?,
        isFemale: Boolean = false
    ): Double? {
        if (durationSec <= 0 || avgHrBpm == null || restingHrBpm == null || maxHrBpm == null) return null
        if (maxHrBpm <= restingHrBpm + 20) return null
        val durationMin = durationSec / 60.0
        val hrRatio = ((avgHrBpm - restingHrBpm).toDouble() / (maxHrBpm - restingHrBpm).toDouble()).coerceIn(0.0, 1.0)
        val k1 = if (isFemale) 0.86 else 0.64
        val k2 = if (isFemale) 1.67 else 1.92
        return durationMin * hrRatio * k1 * exp(k2 * hrRatio)
    }

    /**
     * Session RPE Load = durationMin * sessionRpe (1..10). Returns null if RPE missing.
     */
    fun computeSessionRpeLoad(durationSec: Int, rpe: Double?): Double? {
        if (durationSec <= 0 || rpe == null || rpe !in 1.0..10.0) return null
        return (durationSec / 60.0) * rpe
    }

    fun analyzeRunningLoad(
        allRuns: List<RunningSessionEntity>,
        runDetailsByRunId: Map<String, RunningSessionDetailEntity>,
        startIso: String,
        endIso: String,
        restingHrBpm: Int?,
        maxHrBpm: Int?,
        isFemale: Boolean = false
    ): RunningLoadAnalytics {
        val activeAll = allRuns.filter { !it.isArchived }
        val inWindow = activeAll.filter { it.dateIso in startIso..endIso }

        val sRpeValues = inWindow.mapNotNull { run ->
            val dur = run.timerDurationSec ?: run.durationSec
            computeSessionRpeLoad(dur, run.rpe)
        }
        val trimpValues = inWindow.mapNotNull { run ->
            val dur = run.timerDurationSec ?: run.durationSec
            computeBanisterTrimp(dur, run.avgHrBpm, restingHrBpm, maxHrBpm, isFemale)
        }

        // Aggregate HR zone seconds: prefer real second-by-second FIT detail zones; fall back to avgHr tagging with note
        val zoneTotals = mutableMapOf("Z1" to 0, "Z2" to 0, "Z3" to 0, "Z4" to 0, "Z5" to 0)
        var detailZoneCount = 0
        var avgHrFallbackCount = 0
        val maxHrRef = maxHrBpm ?: 189
        val restHrRef = restingHrBpm ?: 47

        for (run in inWindow) {
            val detail = runDetailsByRunId[run.id]
            val parsedMap = detail?.hrZoneSecondsJson?.let {
                runCatching { zoneMapAdapter.fromJson(it) }.getOrNull()
            }?.filterValues { it > 0 }

            if (!parsedMap.isNullOrEmpty()) {
                detailZoneCount++
                parsedMap.forEach { (k, v) -> if (k in zoneTotals) zoneTotals[k] = (zoneTotals[k] ?: 0) + v }
            } else if (run.avgHrBpm != null) {
                avgHrFallbackCount++
                val pct = ((run.avgHrBpm - restHrRef).toDouble() / (maxHrRef - restHrRef).coerceAtLeast(30).toDouble())
                val zKey = when {
                    pct < 0.60 -> "Z1"
                    pct < 0.72 -> "Z2"
                    pct < 0.82 -> "Z3"
                    pct < 0.90 -> "Z4"
                    else -> "Z5"
                }
                zoneTotals[zKey] = (zoneTotals[zKey] ?: 0) + (run.timerDurationSec ?: run.durationSec)
            }
        }

        val zoneSourceNote = when {
            detailZoneCount > 0 && avgHrFallbackCount == 0 -> "基于 $detailZoneCount 次 FIT 逐秒心率采样统计"
            detailZoneCount > 0 -> "基于 $detailZoneCount 次逐秒采样 + $avgHrFallbackCount 次平均心率区间估算"
            avgHrFallbackCount > 0 -> "基于 $avgHrFallbackCount 次平均心率粗略归档（导入 FIT 文件可获得逐秒心率区间）"
            else -> "当前窗口暂无心率记录"
        }

        val highIntensityCount = inWindow.count {
            it.runType in setOf(RunType.LACTATE_THRESHOLD.name, RunType.INTERVAL.name, RunType.RACE.name)
        }
        val longRunCount = inWindow.count {
            it.runType == RunType.LONG_SLOW.name || it.distanceKm >= 14.0
        }

        val acuteStart = DateUtils.plusDays(endIso, -6)
        val chronicStart = DateUtils.plusDays(endIso, -27)
        val acute7d = activeAll.filter { it.dateIso in acuteStart..endIso }.sumOf { it.distanceKm }
        val chronic28dTotal = activeAll.filter { it.dateIso in chronicStart..endIso }.sumOf { it.distanceKm }
        val chronicWeeklyAvg = chronic28dTotal / 4.0
        val ratio = if (chronicWeeklyAvg >= 5.0) acute7d / chronicWeeklyAvg else null

        return RunningLoadAnalytics(
            windowLabel = "$startIso ～ $endIso",
            totalSessionRpeLoad = sRpeValues.takeIf { it.isNotEmpty() }?.sum(),
            sessionRpeRunCount = sRpeValues.size,
            totalBanisterTrimp = trimpValues.takeIf { it.isNotEmpty() }?.sum(),
            trimpRunCount = trimpValues.size,
            trimpFormulaNote = "Banister TRIMP = 时长(分) × HRR比例 × ${if (isFemale) "0.86·e^(1.67·HRR)" else "0.64·e^(1.92·HRR)"}；与 Session RPE 负荷分列展示，不混算。",
            hrZoneSeconds = zoneTotals,
            hrZoneSourceNote = zoneSourceNote,
            highIntensityRunRatioPct = if (inWindow.isNotEmpty()) (highIntensityCount * 100.0 / inWindow.size) else null,
            longRunRatioPct = if (inWindow.isNotEmpty()) (longRunCount * 100.0 / inWindow.size) else null,
            acute7dKm = acute7d,
            chronicWeeklyAvg28dKm = chronicWeeklyAvg,
            acuteToChronicVolumeRatio = ratio,
            volumeChangeCaveat = "近7天/近28天周均跑量比值仅反映近期跑量增减幅度，并非伤病概率预测。"
        )
    }

    fun analyzeEnhancedStrength(
        exerciseId: String?,
        sessions: List<WorkoutSessionEntity>,
        sets: List<WorkoutSetEntity>
    ): EnhancedStrengthAnalytics {
        val completed = sessions.filter { it.status == "COMPLETED" && !it.isArchived }.sortedBy { it.dateIso }
        val sessionMap = completed.associateBy { it.id }
        val working = sets.filter {
            it.isCompleted && it.isWorkingSet && !it.isWarmup && !it.isSkipped &&
                it.sessionId in sessionMap && (exerciseId == null || it.exerciseId == exerciseId)
        }

        var r01 = 0
        var r1525 = 0
        var r3p = 0
        var unrec = 0
        for (s in working) {
            val rir = s.rir
            when {
                rir == null -> unrec++
                rir <= 1.0 -> r01++
                rir <= 2.5 -> r1525++
                else -> r3p++
            }
        }

        val adaptiveCount = completed.count {
            it.completionTag == "ADAPTIVE_COMPLETED" || !it.adaptiveStrategyApplied.isNullOrBlank()
        }

        // Same-weight reps trend using modal working weight
        val modalWeight = working.mapNotNull { it.actualWeightKg }.filter { it > 0.0 }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

        val sameWeightTrend = if (modalWeight != null) {
            working.filter { it.actualWeightKg != null && abs(it.actualWeightKg - modalWeight) < 0.01 && it.actualReps != null }
                .groupBy { sessionMap[it.sessionId]?.dateIso ?: "" }
                .filterKeys { it.isNotBlank() }
                .toSortedMap()
                .map { (date, list) -> date to (list.mapNotNull { it.actualReps }.maxOrNull() ?: 0) }
        } else emptyList()

        return EnhancedStrengthAnalytics(
            rirDistribution = RirDistribution(r01, r1525, r3p, unrec),
            adaptiveAdjustedSessionsCount = adaptiveCount,
            totalCompletedSessionsCount = completed.size,
            sameWeightBestRepsTrend = sameWeightTrend,
            referenceModalWeightKg = modalWeight
        )
    }

    /**
     * All 8 cross-module correlation scenarios required in V1.5 with scatter points, sample count,
     * data completeness %, window metadata, and strict "暂无法判断" guard.
     */
    fun analyzeAll8Correlations(
        startIso: String,
        endIso: String,
        measurements: List<BodyMeasurementEntity>,
        foodLogs: List<FoodLogEntity>,
        runs: List<RunningSessionEntity>,
        sessions: List<WorkoutSessionEntity>,
        sets: List<WorkoutSetEntity>,
        exercises: List<ExerciseEntity>,
        recoveryLogs: List<RecoveryLogEntity>,
        minSamples: Int = 5
    ): List<ExtendedCorrelationCard> {
        val windowDays = (DateUtils.daysBetween(startIso, endIso) + 1).coerceAtLeast(1)
        val windowLabel = "$startIso ～ $endIso（${windowDays}天）"
        val exMap = exercises.associateBy { it.id }

        val activeRuns = runs.filter { !it.isArchived && it.dateIso in startIso..endIso }
        val completedSessions = sessions.filter { it.status == "COMPLETED" && !it.isArchived && it.dateIso in startIso..endIso }
        val setsBySession = sets.filter { it.isCompleted && it.isWorkingSet && !it.isWarmup }.groupBy { it.sessionId }
        val foodByDay = foodLogs.filter { !it.isArchived && it.dateIso in startIso..endIso }.groupBy { it.dateIso }
        val measByDay = measurements.filter { !it.isArchived && it.dateIso in startIso..endIso }.associateBy { it.dateIso }
        val recByDay = recoveryLogs.filter { it.dateIso in startIso..endIso }.associateBy { it.dateIso }

        fun trailingRunKm(dateIso: String, daysBack: Int = 2): Double {
            val s = DateUtils.plusDays(dateIso, -daysBack)
            return runs.filter { !it.isArchived && it.dateIso in s..dateIso }.sumOf { it.distanceKm }
        }

        fun trailingHighIntensityKm(dateIso: String): Double {
            val s = DateUtils.plusDays(dateIso, -2)
            return runs.filter {
                !it.isArchived && it.dateIso in s..dateIso &&
                    (it.runType in setOf("LACTATE_THRESHOLD", "INTERVAL", "RACE", "LONG_SLOW") || it.distanceKm >= 12.0)
            }.sumOf { it.distanceKm }
        }

        val cards = mutableListOf<ExtendedCorrelationCard>()

        // 1. Running load vs Upper-body strength (Bench Press)
        val c1 = completedSessions.mapNotNull { s ->
            val best = setsBySession[s.id].orEmpty()
                .filter { it.exerciseId == "ex_barbell_bench" && it.actualWeightKg != null && it.actualReps != null }
                .mapNotNull { BodyOsAnalyticsEngine.estimate1RmValidated(it.actualWeightKg!!, it.actualReps!!, it.rir) ?: it.actualWeightKg }
                .maxOrNull() ?: return@mapNotNull null
            ScatterPoint(trailingRunKm(s.dateIso), best, DateUtils.shortLabel(s.dateIso))
        }
        cards += buildCard(
            id = "run_load_vs_upper",
            title = "1. 近3日跑量负荷 × 上肢力量(卧推)",
            xLabel = "近3日跑量(km)",
            yLabel = "卧推估算1RM(kg)",
            windowLabel = windowLabel,
            totalOpportunityDays = completedSessions.size.coerceAtLeast(1),
            points = c1,
            minSamples = minSamples,
            positiveDesc = "近期跑量偏高时上肢卧推表现保持稳定或偏高",
            negativeDesc = "近3日跑量增加与上肢卧推表现下降存在负相关"
        )

        // 2. Running intensity/long run vs Lower-body strength
        val lowerMuscles = setOf("股四头肌", "腿后侧", "臀部", "小腿")
        val c2 = completedSessions.mapNotNull { s ->
            val lowerSets = setsBySession[s.id].orEmpty().filter { st ->
                val ex = exMap[st.exerciseId]
                ex != null && BodyOsAnalyticsEngine.normalizeMuscleGroup(ex.primaryMuscle) in lowerMuscles
            }
            val vol = lowerSets.sumOf { (it.actualWeightKg ?: 0.0) * (it.actualReps ?: 0) }
            if (vol <= 0.0) return@mapNotNull null
            ScatterPoint(trailingHighIntensityKm(s.dateIso), vol, DateUtils.shortLabel(s.dateIso))
        }
        cards += buildCard(
            id = "run_intensity_vs_lower",
            title = "2. 跑步高强度/长距离 × 下肢力量容量",
            xLabel = "近3日高质量/长跑(km)",
            yLabel = "下肢容量(kg)",
            windowLabel = windowLabel,
            totalOpportunityDays = completedSessions.size.coerceAtLeast(1),
            points = c2,
            minSamples = minSamples,
            positiveDesc = "高质量跑量与下肢力量容量同步稳定",
            negativeDesc = "高强度或长距离跑步后下肢力量容量趋于下降，可关注下肢恢复间隔"
        )

        // 3. Days gap between prior run and strength session vs strength volume
        val sortedRunDates = runs.filter { !it.isArchived }.map { it.dateIso }.distinct().sorted()
        val c3 = completedSessions.mapNotNull { s ->
            val prevRunDate = sortedRunDates.lastOrNull { it <= s.dateIso } ?: return@mapNotNull null
            val gapDays = DateUtils.daysBetween(prevRunDate, s.dateIso).coerceIn(0, 7).toDouble()
            val vol = setsBySession[s.id].orEmpty().sumOf { (it.actualWeightKg ?: 0.0) * (it.actualReps ?: 0) }
            if (vol <= 0.0) return@mapNotNull null
            ScatterPoint(gapDays, vol, DateUtils.shortLabel(s.dateIso))
        }
        cards += buildCard(
            id = "run_strength_gap",
            title = "3. 跑步与力量间隔天数 × 力量容量",
            xLabel = "距上次跑步间隔(天)",
            yLabel = "力量总容量(kg)",
            windowLabel = windowLabel,
            totalOpportunityDays = completedSessions.size.coerceAtLeast(1),
            points = c3,
            minSamples = minSamples,
            positiveDesc = "跑步与力量间隔更充足时，力量训练容量更高",
            negativeDesc = "当前样本下更短间隔未显现容量下降"
        )

        // 4. Sleep hours vs Strength volume / Run pace
        val c4 = completedSessions.mapNotNull { s ->
            val sleep = s.preWorkoutSleepHours ?: recByDay[s.dateIso]?.sleepHours ?: measByDay[s.dateIso]?.sleepHours
                ?: return@mapNotNull null
            val vol = setsBySession[s.id].orEmpty().sumOf { (it.actualWeightKg ?: 0.0) * (it.actualReps ?: 0) }
            if (vol <= 0.0) return@mapNotNull null
            ScatterPoint(sleep, vol, DateUtils.shortLabel(s.dateIso))
        }
        cards += buildCard(
            id = "sleep_vs_performance",
            title = "4. 睡眠时长 × 力量训练表现",
            xLabel = "睡眠(小时)",
            yLabel = "力量容量(kg)",
            windowLabel = windowLabel,
            totalOpportunityDays = completedSessions.size.coerceAtLeast(1),
            points = c4,
            minSamples = minSamples,
            positiveDesc = "更充足睡眠与更高力量训练容量呈正相关",
            negativeDesc = "当前样本未见睡眠时长与单次容量呈正向线性关系"
        )

        // 5. Resting HR vs Subjective Fatigue
        val c5 = recoveryLogs.filter { it.dateIso in startIso..endIso }.mapNotNull { r ->
            val rhr = r.restingHrBpm ?: measByDay[r.dateIso]?.restingHrBpm ?: return@mapNotNull null
            val score = runCatching { FatigueLevel.valueOf(r.fatigueLevel).score }.getOrNull() ?: return@mapNotNull null
            ScatterPoint(rhr.toDouble(), score.toDouble(), DateUtils.shortLabel(r.dateIso))
        }
        cards += buildCard(
            id = "rhr_vs_fatigue",
            title = "5. 静息心率 × 主观疲劳等级",
            xLabel = "静息心率(bpm)",
            yLabel = "疲劳评分(1-4)",
            windowLabel = windowLabel,
            totalOpportunityDays = windowDays,
            points = c5,
            minSamples = minSamples,
            positiveDesc = "静息心率升高与主观疲劳上升呈同向关联",
            negativeDesc = "样本中静息心率与主观疲劳未呈同向波动"
        )

        // 6. Carbs intake vs Strength / Running performance
        val c6 = completedSessions.mapNotNull { s ->
            val prev = DateUtils.plusDays(s.dateIso, -1)
            val carbs = foodByDay[s.dateIso]?.sumOf { it.snapshotCarbsG }?.takeIf { it > 0.0 }
                ?: foodByDay[prev]?.sumOf { it.snapshotCarbsG }?.takeIf { it > 0.0 }
                ?: return@mapNotNull null
            val vol = setsBySession[s.id].orEmpty().sumOf { (it.actualWeightKg ?: 0.0) * (it.actualReps ?: 0) }
            if (vol <= 0.0) return@mapNotNull null
            ScatterPoint(carbs, vol, DateUtils.shortLabel(s.dateIso))
        }
        cards += buildCard(
            id = "carbs_vs_training",
            title = "6. 碳水摄入 × 训练表现",
            xLabel = "碳水摄入(g)",
            yLabel = "力量容量(kg)",
            windowLabel = windowLabel,
            totalOpportunityDays = completedSessions.size.coerceAtLeast(1),
            points = c6,
            minSamples = minSamples,
            positiveDesc = "较高碳水补给与更高训练容量呈正相关",
            negativeDesc = "样本期碳水波动与容量呈弱负相关或无显著增益"
        )

        // 7. Calorie intake vs 7-day moving weight delta
        val body = BodyOsAnalyticsEngine.analyzeBodyMetrics(measurements, endIso)
        val c7 = body.trendPoints.filter { it.dateIso in startIso..endIso }.zipWithNext().mapNotNull { (p, cur) ->
            val kcal = foodByDay[cur.dateIso]?.sumOf { it.snapshotCaloriesKcal }?.takeIf { it > 0.0 } ?: return@mapNotNull null
            ScatterPoint(kcal, cur.movingAvg7dKg - p.movingAvg7dKg, DateUtils.shortLabel(cur.dateIso))
        }
        cards += buildCard(
            id = "calories_vs_weight",
            title = "7. 热量摄入 × 7日均重变化",
            xLabel = "日热量(kcal)",
            yLabel = "均重变化(kg)",
            windowLabel = windowLabel,
            totalOpportunityDays = windowDays,
            points = c7,
            minSamples = minSamples,
            positiveDesc = "更高热量摄入对应均重趋于回升或减缓下降",
            negativeDesc = "当前样本期热量与短期均重变化呈反向或平缓关系"
        )

        // 8. Weight change vs Running pace (speed m/s) or relative strength
        val weightMap = body.trendPoints.associate { it.dateIso to it.movingAvg7dKg }
        val c8 = activeRuns.mapNotNull { run ->
            val w = weightMap[run.dateIso] ?: body.trendPoints.lastOrNull { it.dateIso <= run.dateIso }?.movingAvg7dKg
                ?: return@mapNotNull null
            if (run.avgPaceSecPerKm <= 0) return@mapNotNull null
            ScatterPoint(w, run.avgPaceSecPerKm.toDouble(), DateUtils.shortLabel(run.dateIso))
        }
        cards += buildCard(
            id = "weight_vs_pace",
            title = "8. 体重趋势 × 跑步配速表现",
            xLabel = "7日均重(kg)",
            yLabel = "配速(秒/km，越低越快)",
            windowLabel = windowLabel,
            totalOpportunityDays = activeRuns.size.coerceAtLeast(1),
            points = c8,
            minSamples = minSamples,
            positiveDesc = "体重下降阶段配速数值同步降低（跑得更快）",
            negativeDesc = "当前样本中体重较低时配速偏慢（受课型/疲劳/天气混杂影响）"
        )

        return cards
    }

    private fun buildCard(
        id: String,
        title: String,
        xLabel: String,
        yLabel: String,
        windowLabel: String,
        totalOpportunityDays: Int,
        points: List<ScatterPoint>,
        minSamples: Int,
        positiveDesc: String,
        negativeDesc: String
    ): ExtendedCorrelationCard {
        val completeness = ((points.size * 100.0) / totalOpportunityDays.coerceAtLeast(1)).roundToInt().coerceIn(0, 100)
        val caveat = "相关性不等于因果关系；数据窗口 $windowLabel，配对完整度 ${completeness}%，受课型/天气/压力等混杂因素影响。"
        if (points.size < minSamples) {
            return ExtendedCorrelationCard(
                id = id,
                title = title,
                xAxisLabel = xLabel,
                yAxisLabel = yLabel,
                windowLabel = windowLabel,
                sampleCount = points.size,
                minSamplesRequired = minSamples,
                dataCompletenessPct = completeness,
                isSufficient = false,
                pearsonR = null,
                conclusion = "暂无法判断（当前配对样本 ${points.size} 组，需至少 $minSamples 组）",
                caveat = caveat,
                scatterPoints = points
            )
        }
        val r = BodyOsAnalyticsEngine.pearsonCorrelation(points.map { it.x to it.y })
        val conclusion = when {
            r == null -> "暂无法判断（样本指标方差为零）"
            abs(r) < 0.25 -> String.format(Locale.US, "暂未见明显线性关联（r = %+.2f，n=%d）", r, points.size)
            r >= 0.25 -> String.format(Locale.US, "%s（r = %+.2f，n=%d）", positiveDesc, r, points.size)
            else -> String.format(Locale.US, "%s（r = %+.2f，n=%d）", negativeDesc, r, points.size)
        }
        return ExtendedCorrelationCard(
            id = id,
            title = title,
            xAxisLabel = xLabel,
            yAxisLabel = yLabel,
            windowLabel = windowLabel,
            sampleCount = points.size,
            minSamplesRequired = minSamples,
            dataCompletenessPct = completeness,
            isSufficient = true,
            pearsonR = r,
            conclusion = conclusion,
            caveat = caveat,
            scatterPoints = points
        )
    }
}
