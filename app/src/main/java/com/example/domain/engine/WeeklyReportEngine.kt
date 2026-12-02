package com.example.domain.engine

import com.example.data.local.BodyOsDatabase
import com.example.data.local.entity.WeeklyReportEntity
import com.example.domain.analytics.BodyOsAnalyticsEngine
import com.example.domain.model.FatigueLevel
import com.example.domain.model.WorkoutCategory
import java.util.Locale
import java.util.UUID

data class WeeklyReviewDetail(
    val entity: WeeklyReportEntity,
    val suggestions: List<String>
)

/**
 * Generates, stores, and recalculates Weekly Review reports (§9).
 * Explicitly distinguishes original snapshots vs recalculated reports when historical records are amended.
 */
class WeeklyReportEngine(private val database: BodyOsDatabase) {

    companion object {
        const val RULE_VERSION = "v1.3"
    }

    /**
     * Resolves the start/end ISO dates for the week containing [anchorDateIso], respecting [weekStartDayOfWeek] (1=Mon..7=Sun).
     */
    fun weekBoundsFor(anchorDateIso: String, weekStartDayOfWeek: Int = 1): Pair<String, String> {
        val dow = DateUtils.dayOfWeekIso(anchorDateIso) // 1..7
        val delta = (dow - weekStartDayOfWeek + 7) % 7
        val start = DateUtils.plusDays(anchorDateIso, -delta)
        val end = DateUtils.plusDays(start, 6)
        return start to end
    }

    suspend fun generateAndSaveWeeklyReport(
        weekStartIso: String,
        isRecalculated: Boolean = false,
        originalReportId: String? = null
    ): WeeklyReviewDetail {
        val weekEndIso = DateUtils.plusDays(weekStartIso, 6)
        val prevStartIso = DateUtils.plusDays(weekStartIso, -7)
        val prevEndIso = DateUtils.plusDays(weekStartIso, -1)

        val measurements = database.bodyRecoveryDao().getMeasurementsInRangeOnce(prevStartIso, weekEndIso)
        val curMeas = measurements.filter { it.dateIso in weekStartIso..weekEndIso }
        val prevMeas = measurements.filter { it.dateIso in prevStartIso..prevEndIso }

        val curWeights = curMeas.mapNotNull { it.weightKg }
        val prevWeights = prevMeas.mapNotNull { it.weightKg }
        val avgWeight = curWeights.takeIf { it.isNotEmpty() }?.average()
        val prevAvgWeight = prevWeights.takeIf { it.isNotEmpty() }?.average()
        val weightDelta = if (avgWeight != null && prevAvgWeight != null) avgWeight - prevAvgWeight else null

        val curWaists = curMeas.mapNotNull { it.waistCm }
        val prevWaists = prevMeas.mapNotNull { it.waistCm }
        val waistDelta = if (curWaists.isNotEmpty() && prevWaists.isNotEmpty()) {
            curWaists.average() - prevWaists.average()
        } else null

        val foodLogs = database.nutritionDao().getFoodLogsInRangeOnce(weekStartIso, weekEndIso)
        val dailyTargets = database.nutritionDao().getAllDailyTargets().filter { it.dateIso in weekStartIso..weekEndIso }
        val dailyMetas = database.nutritionDao().getDailyMetaInRangeOnce(weekStartIso, weekEndIso)
        val scheduled = database.planDao().getAllScheduledWorkouts().filter { it.scheduledDateIso in weekStartIso..weekEndIso }

        val nutStats = BodyOsAnalyticsEngine.analyzeNutrition(
            startIso = weekStartIso,
            endIso = weekEndIso,
            foodLogs = foodLogs,
            dailyTargets = dailyTargets,
            dailyMetas = dailyMetas,
            scheduledWorkouts = scheduled,
            measurements = curMeas
        )

        val runs = database.runningDao().getRunsInRangeOnce(weekStartIso, weekEndIso)
        val runStats = BodyOsAnalyticsEngine.analyzeRunning(runs)

        val strengthSessions = database.strengthDao().getCompletedSessionsInRangeOnce(weekStartIso, weekEndIso)
        val strengthSets = database.strengthDao().getCompletedSetsInRangeOnce(weekStartIso, weekEndIso)
        val workingSets = strengthSets.count { it.isWorkingSet && !it.isWarmup && !it.isSkipped }
        val adaptiveCount = strengthSessions.count { !it.adaptiveStrategyApplied.isNullOrBlank() }

        val recoveryLogs = database.bodyRecoveryDao().getRecoveryInRangeOnce(weekStartIso, weekEndIso)
        val sleepVals = (recoveryLogs.mapNotNull { it.sleepHours } + curMeas.mapNotNull { it.sleepHours })
        val avgSleep = sleepVals.takeIf { it.isNotEmpty() }?.average()
        val rhrVals = (recoveryLogs.mapNotNull { it.restingHrBpm } + curMeas.mapNotNull { it.restingHrBpm })
        val avgRhr = rhrVals.takeIf { it.isNotEmpty() }?.average()
        val highFatigueDays = recoveryLogs.count {
            it.fatigueLevel == FatigueLevel.FATIGUED.name || it.fatigueLevel == FatigueLevel.SEVERE.name
        }

        val activeDates = (runs.map { it.dateIso } + strengthSessions.map { it.dateIso }).toSet()
        val restDays = (7 - activeDates.size).coerceAtLeast(0)

        // Explainable deterministic next-week rule suggestions
        val suggestions = buildList {
            if (nutStats.completeLoggedDays < 5) {
                add("本周完整饮食记录仅 ${nutStats.completeLoggedDays} 天，建议下周补全记录（并标记每日完整度）以便准确评估热量趋势。")
            } else {
                add("本周饮食记录完整度良好（${nutStats.completeLoggedDays}/7 天），可保持当前营养追踪节奏。")
            }

            if (highFatigueDays >= 3 || (avgSleep != null && avgSleep < 6.5)) {
                add("本周疲劳偏高（高疲劳 $highFatigueDays 天）或睡眠不足，建议下周增加休息时间、适当减少 20% 力量辅助组数，暂不扩大热量缺口。")
            } else if (restDays == 0) {
                add("本周未安排完整休息日，建议下周至少保留 1 天完整休息以保护关节与跑步恢复。")
            }

            if (weightDelta != null) {
                when {
                    weightDelta < -0.6 -> add(String.format(Locale.US, "周均重下降 %.2fkg 偏快，下周可考虑小幅补充碳水以保护力量与跑步能力。", -weightDelta))
                    weightDelta in -0.45..-0.20 -> add(String.format(Locale.US, "周均重变化 %.2fkg，节奏理想，建议维持当前热量与跑量安排。", weightDelta))
                    else -> add(String.format(Locale.US, "周均重变化 %+.2fkg，结合腰围与2周趋势持续观察，不因单周波动急于调热量。", weightDelta))
                }
            } else {
                add("本周或上周体重样本不足，暂无法比较周均重变化；建议每周至少记录 3～4 次晨重。")
            }

            val plannedRunKm = scheduled.filter { it.category == WorkoutCategory.RUNNING.name }.sumOf { it.plannedDistanceKm ?: 0.0 }
            if (plannedRunKm > 0.0 && runStats.totalDistanceKm < plannedRunKm * 0.7) {
                add(String.format(Locale.US, "本周实际跑量 %.1fkm（计划 %.1fkm），下周可根据恢复情况微调跑步日期安排。", runStats.totalDistanceKm, plannedRunKm))
            } else if (runStats.totalRuns > 0) {
                add(String.format(Locale.US, "本周完成 %d 次跑步共 %.1fkm，可保持当前有氧跑量与心率分区控制。", runStats.totalRuns, runStats.totalDistanceKm))
            }
        }

        val existingOriginal = database.bodyRecoveryDao().getReportsForWeekOnce(weekStartIso)
            .firstOrNull { !it.isRecalculated }

        val entity = WeeklyReportEntity(
            id = if (isRecalculated) "wr_${weekStartIso}_recalc_${UUID.randomUUID().toString().take(5)}"
                 else existingOriginal?.id ?: "wr_$weekStartIso",
            weekStartIso = weekStartIso,
            weekEndIso = weekEndIso,
            isRecalculated = isRecalculated,
            originalReportId = if (isRecalculated) (originalReportId ?: existingOriginal?.id) else null,
            ruleVersion = RULE_VERSION,
            avgWeightKg = avgWeight,
            prevAvgWeightKg = prevAvgWeight,
            weightDeltaKg = weightDelta,
            waistDeltaCm = waistDelta,
            avgDailyCalories = nutStats.avgDailyCalories,
            avgDailyProteinG = nutStats.avgDailyProteinG,
            avgDailyCarbsG = nutStats.avgDailyCarbsG,
            avgDailyFatG = nutStats.avgDailyFatG,
            calorieTargetDiffAvg = nutStats.avgCalorieDiffFromTarget,
            completeFoodDays = nutStats.completeLoggedDays,
            totalRunKm = runStats.totalDistanceKm,
            runCount = runStats.totalRuns,
            totalRunDurationSec = runStats.totalDurationSec,
            strengthCount = strengthSessions.size,
            strengthWorkingSets = workingSets,
            adaptiveAdjustedSessions = adaptiveCount,
            avgSleepHours = avgSleep,
            avgRestingHr = avgRhr,
            restDaysCount = restDays,
            suggestionsJson = suggestions.joinToString("\n"),
            summaryJson = "range=$weekStartIso..$weekEndIso;rule=$RULE_VERSION",
            userReflectionNotes = existingOriginal?.userReflectionNotes ?: ""
        )
        database.bodyRecoveryDao().upsertWeeklyReport(entity)
        return WeeklyReviewDetail(entity, suggestions)
    }

    suspend fun updateReflectionNotes(report: WeeklyReportEntity, notes: String) {
        database.bodyRecoveryDao().upsertWeeklyReport(
            report.copy(userReflectionNotes = notes, updatedAt = System.currentTimeMillis())
        )
    }
}
