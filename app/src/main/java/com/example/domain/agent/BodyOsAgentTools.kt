package com.example.domain.agent

import com.example.data.local.BodyOsDatabase
import com.example.data.local.entity.AdjustmentSuggestionEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.ProgramEntity
import com.example.data.local.entity.ProgramPhaseEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.UserProfileEntity
import com.example.data.local.entity.WeeklyReportEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.data.repository.MetricsRepository
import com.example.data.repository.NutritionRepository
import com.example.domain.analytics.BodyMetricsAnalytics
import com.example.domain.analytics.BodyOsAnalyticsEngine
import com.example.domain.analytics.ExercisePerformanceStats
import com.example.domain.analytics.NutritionAnalytics
import com.example.domain.analytics.RunningAnalytics
import com.example.domain.engine.AdaptiveTrainingEngine
import com.example.domain.engine.DateUtils
import com.example.domain.engine.WeeklyReportEngine
import com.example.domain.model.AdaptiveRecommendation
import com.example.domain.model.FatigueLevel
import com.example.domain.model.ResolvedNutritionTarget
import com.example.domain.model.SuggestionStatus

data class ActivePlanSnapshot(
    val program: ProgramEntity?,
    val phases: List<ProgramPhaseEntity>
)

data class TrainingReadinessReport(
    val dateIso: String,
    val fatigueLevel: FatigueLevel,
    val sleepHours: Double?,
    val restingHrBpm: Int?,
    val baselineRestingHrBpm: Int?,
    val ranEarlierToday: Boolean,
    val isReadyForHighIntensity: Boolean,
    val summary: String
)

data class ConfirmedWriteResult(
    val success: Boolean,
    val suggestionId: String,
    val appliedStatus: SuggestionStatus,
    val message: String
)

/**
 * Structured, local-first Agent / Tool Interface Layer (§11).
 * - Exposes 16 deterministic tools separated strictly into read-only queries and explicit user-confirmed writes.
 * - Never embeds LLM API calls; designed so local engines or future external assistants can invoke the exact same audited interface.
 * - All write operations MUST pass `userConfirmed = true` and target an explicit suggestion ID.
 */
class BodyOsAgentTools(
    private val database: BodyOsDatabase,
    private val nutritionRepository: NutritionRepository,
    private val metricsRepository: MetricsRepository,
    private val weeklyReportEngine: WeeklyReportEngine
) {
    // 1. Read user profile
    suspend fun getUserProfile(): UserProfileEntity? =
        database.profileDao().getProfileOnce()

    // 2. Read active plan and phases
    suspend fun getActivePlan(): ActivePlanSnapshot {
        val active = database.planDao().getActiveProgramOnce()
        val phases = active?.let { database.planDao().getPhasesForProgramOnce(it.id) }.orEmpty()
        return ActivePlanSnapshot(active, phases)
    }

    // 3. Read all historical & active plans
    suspend fun getPlanHistory(): List<ProgramEntity> =
        database.planDao().getAllPrograms().sortedByDescending { it.createdAt }

    // 4. Read structured nutrition summary over any date window
    suspend fun getNutritionSummary(startIso: String, endIso: String): NutritionAnalytics {
        val logs = database.nutritionDao().getFoodLogsInRangeOnce(startIso, endIso)
        val targets = database.nutritionDao().getAllDailyTargets().filter { it.dateIso in startIso..endIso }
        val metas = database.nutritionDao().getDailyMetaInRangeOnce(startIso, endIso)
        val scheduled = database.planDao().getAllScheduledWorkouts().filter { it.scheduledDateIso in startIso..endIso }
        val measurements = database.bodyRecoveryDao().getMeasurementsInRangeOnce(startIso, endIso)
        return BodyOsAnalyticsEngine.analyzeNutrition(
            startIso = startIso,
            endIso = endIso,
            foodLogs = logs,
            dailyTargets = targets,
            dailyMetas = metas,
            scheduledWorkouts = scheduled,
            measurements = measurements
        )
    }

    // 5. Read resolved nutrition target for a specific date (honoring locked history)
    suspend fun getNutritionTargets(
        dateIso: String,
        todayIso: String = DateUtils.todayIso()
    ): ResolvedNutritionTarget =
        nutritionRepository.resolveAndSyncTargetForDate(dateIso, todayIso)

    // 6. Read body measurements in range
    suspend fun getBodyMeasurements(startIso: String, endIso: String): List<BodyMeasurementEntity> =
        database.bodyRecoveryDao().getMeasurementsInRangeOnce(startIso, endIso)

    // 7. Read deterministic 7-day moving average weight trend
    suspend fun getWeightTrend(
        startIso: String,
        endIso: String,
        todayIso: String = endIso
    ): BodyMetricsAnalytics {
        val measurements = database.bodyRecoveryDao().getMeasurementsInRangeOnce(startIso, endIso)
        val active = database.planDao().getActiveProgramOnce()
        return BodyOsAnalyticsEngine.analyzeBodyMetrics(
            measurements = measurements,
            todayIso = todayIso,
            targetMinKg = active?.referenceTargetWeightMinKg,
            targetMaxKg = active?.referenceTargetWeightMaxKg
        )
    }

    // 8. Read strength workout history in range
    suspend fun getWorkoutHistory(startIso: String, endIso: String): List<WorkoutSessionEntity> =
        database.strengthDao().getCompletedSessionsInRangeOnce(startIso, endIso)

    // 9. Read single exercise performance stats (with strict e1RM validity bounds)
    suspend fun getExercisePerformance(exerciseId: String): ExercisePerformanceStats? {
        val exercise = database.strengthDao().getExerciseById(exerciseId) ?: return null
        val sessions = database.strengthDao().getAllSessions()
        val sets = database.strengthDao().getAllSets()
        val latestWeight = database.profileDao().getProfileOnce()?.currentWeightKg
        return BodyOsAnalyticsEngine.analyzeExercisePerformance(
            exercise = exercise,
            sessions = sessions,
            sets = sets,
            referenceBodyWeightKg = latestWeight
        )
    }

    // 10. Read running summary in range (distance-weighted pace)
    suspend fun getRunningSummary(startIso: String, endIso: String): RunningAnalytics {
        val runs = database.runningDao().getRunsInRangeOnce(startIso, endIso)
        return BodyOsAnalyticsEngine.analyzeRunning(runs)
    }

    // 11. Read recovery & fatigue history
    suspend fun getRecoveryHistory(startIso: String, endIso: String): List<RecoveryLogEntity> =
        database.bodyRecoveryDao().getRecoveryInRangeOnce(startIso, endIso)

    // 12. Read or generate a weekly review report
    suspend fun getWeeklyReport(weekStartIso: String, generateIfMissing: Boolean = true): WeeklyReportEntity? {
        val existing = database.bodyRecoveryDao().getReportsForWeekOnce(weekStartIso).firstOrNull()
        if (existing != null) return existing
        return if (generateIfMissing) {
            weeklyReportEngine.generateAndSaveWeeklyReport(weekStartIso).entity
        } else null
    }

    // 13. Evaluate deterministic training readiness for a date
    suspend fun evaluateTrainingReadiness(dateIso: String = DateUtils.todayIso()): TrainingReadinessReport {
        val profile = database.profileDao().getProfileOnce()
        val rec = database.bodyRecoveryDao().getRecoveryInRangeOnce(dateIso, dateIso).lastOrNull()
        val meas = database.bodyRecoveryDao().getMeasurementForDateOnce(dateIso)
        val runsToday = database.runningDao().getRunsInRangeOnce(dateIso, dateIso)

        val fatigue = rec?.fatigueLevel?.let {
            runCatching { FatigueLevel.valueOf(it) }.getOrNull()
        } ?: FatigueLevel.GOOD
        val sleep = rec?.sleepHours ?: meas?.sleepHours
        val rhr = rec?.restingHrBpm ?: meas?.restingHrBpm
        val baseRhr = profile?.restingHrBpm
        val ranToday = runsToday.isNotEmpty()
        val elevatedRhr = rhr != null && baseRhr != null && (rhr - baseRhr) >= 7
        val shortSleep = sleep != null && sleep < 6.0
        val readyHigh = fatigue == FatigueLevel.GOOD && !elevatedRhr && !shortSleep && !ranToday

        val summary = when {
            fatigue == FatigueLevel.SEVERE -> "严重疲劳，建议优先主动恢复或休息。"
            fatigue == FatigueLevel.FATIGUED -> "偏疲劳，建议使用轻量高质量适应负荷（非训练失败）。"
            elevatedRhr || shortSleep -> "睡眠或静息心率提示恢复压力偏高，建议温和负荷。"
            ranToday -> "当日已完成跑步，力量训练建议关注局部疲劳与组间休息。"
            else -> "准备度良好，可按计划执行标准目标负荷。"
        }
        return TrainingReadinessReport(
            dateIso = dateIso,
            fatigueLevel = fatigue,
            sleepHours = sleep,
            restingHrBpm = rhr,
            baselineRestingHrBpm = baseRhr,
            ranEarlierToday = ranToday,
            isReadyForHighIntensity = readyHigh,
            summary = summary
        )
    }

    // 14. Generate adaptive training suggestion (read-only proposal)
    suspend fun generateTrainingSuggestion(
        fatigueLevel: FatigueLevel,
        dateIso: String = DateUtils.todayIso(),
        hasDiscomfort: Boolean = false
    ): AdaptiveRecommendation {
        val readiness = evaluateTrainingReadiness(dateIso)
        val templates = database.strengthDao().getAllActiveAdaptiveTemplatesOnce()
        return AdaptiveTrainingEngine.recommend(
            selectedFatigue = fatigueLevel,
            sleepHours = readiness.sleepHours,
            restingHrBpm = readiness.restingHrBpm,
            baselineRestingHrBpm = readiness.baselineRestingHrBpm,
            ranEarlierToday = readiness.ranEarlierToday,
            hasDiscomfort = hasDiscomfort,
            adaptiveTemplates = templates
        )
    }

    // 15. Generate nutrition adjustment suggestion (creates PENDING suggestion, never mutates targets)
    suspend fun generateNutritionSuggestion(
        todayIso: String = DateUtils.todayIso(),
        strengthChangePct: Double? = null
    ): AdjustmentSuggestionEntity =
        metricsRepository.runDynamicAdjustmentEvaluation(
            todayIso = todayIso,
            strengthChangePct = strengthChangePct
        )

    // 16. Apply a suggestion ONLY when explicitly confirmed by the user
    suspend fun applyConfirmedSuggestion(
        suggestionId: String,
        userConfirmed: Boolean,
        customKcalOverride: Int? = null,
        customProteinG: Int? = null,
        customCarbsG: Int? = null,
        customFatG: Int? = null
    ): ConfirmedWriteResult {
        if (!userConfirmed) {
            return ConfirmedWriteResult(
                success = false,
                suggestionId = suggestionId,
                appliedStatus = SuggestionStatus.PENDING,
                message = "未获得用户明确确认，已拦截自动修改计划或营养目标的写入操作。"
            )
        }
        val suggestion = database.bodyRecoveryDao().getSuggestionByIdOnce(suggestionId)
            ?: return ConfirmedWriteResult(
                success = false,
                suggestionId = suggestionId,
                appliedStatus = SuggestionStatus.PENDING,
                message = "未找到对应的建议记录：$suggestionId"
            )

        val isModified = customKcalOverride != null && customKcalOverride != suggestion.suggestedValueKcal
        metricsRepository.decideSuggestion(
            suggestion = suggestion,
            accept = true,
            customKcalOverride = customKcalOverride,
            customProteinG = customProteinG,
            customCarbsG = customCarbsG,
            customFatG = customFatG
        )
        val appliedStatus = if (isModified) SuggestionStatus.ACCEPTED_MODIFIED else SuggestionStatus.ACCEPTED
        return ConfirmedWriteResult(
            success = true,
            suggestionId = suggestionId,
            appliedStatus = appliedStatus,
            message = "已按用户确认更新未来生效目标，历史记录与历史目标保持不变。"
        )
    }

    // ==================== V2.0 Extended Tools (17..30) ====================

    // 17. Read running session details (GPS strictly stripped unless allowGps = true)
    suspend fun getRunningDetails(runId: String, allowGps: Boolean = false): Map<String, Any?> {
        val run = database.runningDao().getRunByIdOnce(runId) ?: return mapOf("error" to "未找到跑步记录 $runId")
        val detail = database.ingestionDao().getRunDetailOnce(runId)
        val links = database.ingestionDao().getLinksForEntityOnce(runId, "RUNNING_SESSION")
        return mapOf(
            "runId" to run.id,
            "dateIso" to run.dateIso,
            "title" to run.title,
            "runType" to run.runType,
            "distanceKm" to run.distanceKm,
            "timerDurationSec" to (run.timerDurationSec ?: run.durationSec),
            "elapsedDurationSec" to run.elapsedDurationSec,
            "movingDurationSec" to run.movingDurationSec,
            "avgPaceSecPerKm" to run.avgPaceSecPerKm,
            "avgHrBpm" to run.avgHrBpm,
            "maxHrBpm" to run.maxHrBpm,
            "cadenceSpm" to run.cadenceSpm,
            "avgPowerWatts" to run.avgPowerWatts,
            "elevationGainM" to run.elevationGainM,
            "elevationLossM" to run.elevationLossM,
            "rpe" to run.rpe,
            "sources" to links.map { it.source }.ifEmpty { listOf(run.dataSource) },
            "hasSplits" to (detail != null && detail.splitsJson != "[]"),
            "splitsJson" to (detail?.splitsJson ?: "[]"),
            "hrZoneSecondsJson" to (detail?.hrZoneSecondsJson ?: "{}"),
            "gpsIncluded" to (allowGps && detail?.hasGpsTrack == true),
            "gpsTrackLocalJson" to if (allowGps) detail?.gpsTrackLocalJson else null
        )
    }

    // 18. Read running intensity & HR zone distribution
    suspend fun getRunningIntensityDistribution(startIso: String, endIso: String): Map<String, Any?> {
        val profile = database.profileDao().getProfileOnce()
        val runs = database.runningDao().getAllRuns()
        val details = database.ingestionDao().getAllRunDetails().associateBy { it.runningSessionId }
        val load = com.example.domain.analytics.AdvancedAnalyticsEngine.analyzeRunningLoad(
            allRuns = runs,
            runDetailsByRunId = details,
            startIso = startIso,
            endIso = endIso,
            restingHrBpm = profile?.restingHrBpm,
            maxHrBpm = profile?.measuredMaxHrBpm,
            isFemale = profile?.gender == "FEMALE"
        )
        return mapOf(
            "window" to load.windowLabel,
            "hrZoneSeconds" to load.hrZoneSeconds,
            "hrZoneSourceNote" to load.hrZoneSourceNote,
            "highIntensityRunRatioPct" to load.highIntensityRunRatioPct,
            "longRunRatioPct" to load.longRunRatioPct
        )
    }

    // 19. Read single exercise performance trend & RIR distribution
    suspend fun getExercisePerformanceTrend(exerciseId: String): Map<String, Any?> {
        val stats = getExercisePerformance(exerciseId) ?: return mapOf("error" to "未找到动作 $exerciseId")
        val enhanced = com.example.domain.analytics.AdvancedAnalyticsEngine.analyzeEnhancedStrength(
            exerciseId = exerciseId,
            sessions = database.strengthDao().getAllSessions(),
            sets = database.strengthDao().getAllSets()
        )
        return mapOf(
            "exerciseId" to stats.exerciseId,
            "exerciseName" to stats.exerciseName,
            "weightMeasureType" to stats.weightMeasureType,
            "maxWeightKg" to stats.maxWeightKg,
            "bestEstimated1RmKg" to stats.bestEstimated1RmKg,
            "relativeStrengthRatio" to stats.relativeStrengthRatio,
            "totalWorkingSets" to stats.totalWorkingSets,
            "avgRir" to stats.avgRir,
            "rirDistribution" to mapOf(
                "rir_0_to_1" to enhanced.rirDistribution.rir0To1Count,
                "rir_1_5_to_2_5" to enhanced.rirDistribution.rir1_5To2_5Count,
                "rir_3_plus" to enhanced.rirDistribution.rir3PlusCount,
                "unrecorded" to enhanced.rirDistribution.unrecordedRirCount
            ),
            "referenceModalWeightKg" to enhanced.referenceModalWeightKg,
            "sameWeightBestRepsTrend" to enhanced.sameWeightBestRepsTrend.map { "${it.first}:${it.second}次" },
            "trendPoints" to stats.trendPoints.map { "${it.first}:${"%.1f".format(it.second)}" }
        )
    }

    // 20. Read nutrition completeness breakdown
    suspend fun getNutritionCompleteness(startIso: String, endIso: String): Map<String, Any?> {
        val summary = getNutritionSummary(startIso, endIso)
        val totalDays = (DateUtils.daysBetween(startIso, endIso) + 1).coerceAtLeast(1)
        val pct = ((summary.completeLoggedDays * 100.0) / totalDays).toInt().coerceIn(0, 100)
        return mapOf(
            "window" to "$startIso..$endIso",
            "totalDays" to totalDays,
            "completeLoggedDays" to summary.completeLoggedDays,
            "partialLoggedDays" to summary.partialLoggedDays,
            "unloggedDays" to summary.unloggedDays,
            "confirmedZeroDays" to summary.confirmedZeroDays,
            "completenessPct" to pct
        )
    }

    // 21. Read recovery & fatigue trend
    suspend fun getRecoveryTrend(startIso: String, endIso: String): Map<String, Any?> {
        val logs = database.bodyRecoveryDao().getRecoveryInRangeOnce(startIso, endIso)
        val meas = database.bodyRecoveryDao().getMeasurementsInRangeOnce(startIso, endIso)
        val sleeps = (logs.mapNotNull { it.sleepHours } + meas.mapNotNull { it.sleepHours })
        val rhrs = (logs.mapNotNull { it.restingHrBpm } + meas.mapNotNull { it.restingHrBpm })
        val fatiguedDays = logs.count { it.fatigueLevel == FatigueLevel.FATIGUED.name || it.fatigueLevel == FatigueLevel.SEVERE.name }
        val painDays = logs.count { it.discomfortOrPain.isNotBlank() }
        return mapOf(
            "window" to "$startIso..$endIso",
            "recoveryLogCount" to logs.size,
            "avgSleepHours" to sleeps.takeIf { it.isNotEmpty() }?.average(),
            "avgRestingHrBpm" to rhrs.takeIf { it.isNotEmpty() }?.average(),
            "fatiguedOrSevereDays" to fatiguedDays,
            "discomfortDays" to painDays
        )
    }

    // 22. Read training load (separate sRPE & Banister TRIMP + strength working sets)
    suspend fun getTrainingLoad(startIso: String, endIso: String): Map<String, Any?> {
        val profile = database.profileDao().getProfileOnce()
        val runs = database.runningDao().getAllRuns()
        val details = database.ingestionDao().getAllRunDetails().associateBy { it.runningSessionId }
        val runLoad = com.example.domain.analytics.AdvancedAnalyticsEngine.analyzeRunningLoad(
            allRuns = runs,
            runDetailsByRunId = details,
            startIso = startIso,
            endIso = endIso,
            restingHrBpm = profile?.restingHrBpm,
            maxHrBpm = profile?.measuredMaxHrBpm,
            isFemale = profile?.gender == "FEMALE"
        )
        val strengthSessions = database.strengthDao().getCompletedSessionsInRangeOnce(startIso, endIso)
        val sIds = strengthSessions.map { it.id }.toSet()
        val workingSets = database.strengthDao().getAllSets().count {
            it.sessionId in sIds && it.isCompleted && it.isWorkingSet && !it.isWarmup
        }
        return mapOf(
            "window" to runLoad.windowLabel,
            "runningSessionRpeLoad" to runLoad.totalSessionRpeLoad,
            "runningSessionRpeRunCount" to runLoad.sessionRpeRunCount,
            "runningBanisterTrimp" to runLoad.totalBanisterTrimp,
            "runningTrimpRunCount" to runLoad.trimpRunCount,
            "trimpFormulaNote" to runLoad.trimpFormulaNote,
            "acute7dKm" to runLoad.acute7dKm,
            "chronicWeeklyAvg28dKm" to runLoad.chronicWeeklyAvg28dKm,
            "acuteToChronicVolumeRatio" to runLoad.acuteToChronicVolumeRatio,
            "volumeChangeCaveat" to runLoad.volumeChangeCaveat,
            "strengthCompletedSessions" to strengthSessions.size,
            "strengthWorkingSets" to workingSets
        )
    }

    // 23. Read all 8 cross-module correlations
    suspend fun getCrossModuleAnalysis(startIso: String, endIso: String): List<Map<String, Any?>> {
        val cards = com.example.domain.analytics.AdvancedAnalyticsEngine.analyzeAll8Correlations(
            startIso = startIso,
            endIso = endIso,
            measurements = database.bodyRecoveryDao().getAllMeasurements(),
            foodLogs = database.nutritionDao().getAllFoodLogs(),
            runs = database.runningDao().getAllRuns(),
            sessions = database.strengthDao().getAllSessions(),
            sets = database.strengthDao().getAllSets(),
            exercises = database.strengthDao().getAllExercises(),
            recoveryLogs = database.bodyRecoveryDao().getAllRecoveryLogs()
        )
        return cards.map { c ->
            mapOf(
                "id" to c.id,
                "title" to c.title,
                "sampleCount" to c.sampleCount,
                "minSamplesRequired" to c.minSamplesRequired,
                "dataCompletenessPct" to c.dataCompletenessPct,
                "isSufficient" to c.isSufficient,
                "pearsonR" to c.pearsonR,
                "conclusion" to c.conclusion,
                "caveat" to c.caveat
            )
        }
    }

    // 24. Read data ingestion & sync quality summary
    suspend fun getImportDataQuality(): Map<String, Any?> {
        val batches = database.ingestionDao().getAllImportBatches()
        val conflicts = database.ingestionDao().getAllConflicts()
        val cursors = database.ingestionDao().getAllSyncCursors()
        val runs = database.runningDao().getAllRuns()
        return mapOf(
            "totalRuns" to runs.count { !it.isArchived },
            "runsBySource" to runs.filter { !it.isArchived }.groupingBy { it.dataSource }.eachCount(),
            "userModifiedRunsCount" to runs.count { it.isUserModified },
            "importBatchesCount" to batches.size,
            "pendingConflictsCount" to conflicts.count { it.status == "PENDING" },
            "syncCursors" to cursors.map {
                mapOf(
                    "type" to it.dataTypeKey,
                    "status" to it.syncStatus,
                    "lastSyncedCount" to it.lastSyncedCount,
                    "lastError" to it.lastError
                )
            }
        )
    }

    // 25. Read current active phase for dateIso
    suspend fun getCurrentPhase(dateIso: String = DateUtils.todayIso()): Map<String, Any?> {
        val active = database.planDao().getActiveProgramOnce()
            ?: return mapOf("status" to "NO_ACTIVE_PROGRAM")
        val phases = database.planDao().getPhasesForProgramOnce(active.id)
        val elapsedDays = DateUtils.daysBetween(active.startDateIso, dateIso).coerceAtLeast(0)
        val currentWeek = (elapsedDays / 7) + 1
        val current = phases.firstOrNull {
            !it.isCanceled && currentWeek >= it.startWeek && (it.endWeek == null || currentWeek <= it.endWeek)
        } ?: phases.firstOrNull()
        return mapOf(
            "programId" to active.id,
            "programName" to active.name,
            "goalType" to active.goalType,
            "description" to active.description,
            "currentWeek" to currentWeek,
            "currentPhaseId" to current?.id,
            "currentPhaseName" to current?.name,
            "currentPhaseType" to current?.phaseType,
            "phaseWeekRange" to current?.let { "W${it.startWeek}..${it.endWeek?.let { e -> "W$e" } ?: "持续"}" }
        )
    }

    // 26. Read configured adaptive training rules
    suspend fun getAdaptiveRules(): List<Map<String, Any?>> =
        database.adaptiveRuleDao().getAllRulesOnce().map { r ->
            mapOf(
                "id" to r.id,
                "name" to r.name,
                "priorityTier" to r.priorityTier,
                "priority" to r.priority,
                "logicOperator" to r.logicOperator,
                "isEnabled" to r.isEnabled,
                "version" to r.version,
                "description" to r.description
            )
        }

    // 27. Pure dry-run simulation of adaptive training rules
    suspend fun simulateTrainingAdjustment(
        input: com.example.domain.engine.RuleSimulationInput
    ): com.example.domain.engine.RuleSimulationResult {
        val engine = com.example.domain.engine.AdaptiveRuleEngine()
        engine.ensureBuiltInRulesSeeded(database.adaptiveRuleDao())
        val rules = database.adaptiveRuleDao().getEnabledRulesOnce()
        return engine.simulate(rules, input)
    }

    // 28. Propose training adjustment (creates PENDING proposal only — NEVER modifies plans)
    suspend fun proposeTrainingAdjustment(
        runId: String?,
        conversationId: String?,
        title: String,
        summary: String,
        reason: String,
        beforeSummary: String,
        afterSummary: String,
        riskWarning: String = "",
        payloadJson: String = "{}"
    ): com.example.data.local.entity.AiSuggestionProposalEntity {
        val activeProgram = database.planDao().getActiveProgramOnce()
        val proposal = com.example.data.local.entity.AiSuggestionProposalEntity(
            id = "prop_${java.util.UUID.randomUUID().toString().take(8)}",
            runId = runId,
            conversationId = conversationId,
            proposalType = "TRAINING_ADJUSTMENT",
            title = title,
            summary = summary,
            reason = reason,
            riskWarning = riskWarning,
            beforeSnapshotJson = """{"summary":"${beforeSummary.replace("\"", "'")}"}""",
            afterSnapshotJson = """{"summary":"${afterSummary.replace("\"", "'")}"}""",
            payloadJson = payloadJson,
            targetEntityVersion = activeProgram?.updatedAt ?: 0L,
            idempotencyKey = "train_${runId ?: "manual"}_${title.hashCode()}",
            status = "PENDING"
        )
        database.aiAgentDao().upsertProposal(proposal)
        return proposal
    }

    // 29. Propose nutrition adjustment (creates PENDING proposal only — NEVER modifies nutrition targets)
    suspend fun proposeNutritionAdjustment(
        runId: String?,
        conversationId: String?,
        title: String,
        reason: String,
        currentKcal: Int,
        suggestedKcal: Int,
        suggestedProteinG: Int? = null,
        suggestedCarbsG: Int? = null,
        suggestedFatG: Int? = null,
        effectiveDateIso: String = DateUtils.todayIso(),
        riskWarning: String = ""
    ): com.example.data.local.entity.AiSuggestionProposalEntity {
        val rules = database.nutritionDao().getAllTargetRules()
        val version = rules.maxOfOrNull { it.updatedAt } ?: 0L
        val delta = suggestedKcal - currentKcal
        val proposal = com.example.data.local.entity.AiSuggestionProposalEntity(
            id = "prop_${java.util.UUID.randomUUID().toString().take(8)}",
            runId = runId,
            conversationId = conversationId,
            proposalType = "NUTRITION_ADJUSTMENT",
            title = title,
            summary = "未来热量目标 $currentKcal → $suggestedKcal kcal (${if (delta >= 0) "+$delta" else "$delta"})，自 $effectiveDateIso 起生效",
            reason = reason,
            riskWarning = riskWarning,
            beforeSnapshotJson = """{"caloriesKcal":$currentKcal}""",
            afterSnapshotJson = """{"caloriesKcal":$suggestedKcal,"proteinG":${suggestedProteinG ?: "null"},"carbsG":${suggestedCarbsG ?: "null"},"fatG":${suggestedFatG ?: "null"},"effectiveDateIso":"$effectiveDateIso"}""",
            payloadJson = """{"currentKcal":$currentKcal,"suggestedKcal":$suggestedKcal,"deltaKcal":$delta,"proteinG":${suggestedProteinG ?: "null"},"carbsG":${suggestedCarbsG ?: "null"},"fatG":${suggestedFatG ?: "null"},"effectiveDateIso":"$effectiveDateIso"}""",
            targetEntityVersion = version,
            idempotencyKey = "nutr_${runId ?: "manual"}_${effectiveDateIso}_$suggestedKcal",
            status = "PENDING"
        )
        database.aiAgentDao().upsertProposal(proposal)
        return proposal
    }

    // 30. Propose schedule adjustment (creates PENDING proposal only — NEVER mutates schedule)
    suspend fun proposeScheduleAdjustment(
        runId: String?,
        conversationId: String?,
        title: String,
        reason: String,
        scheduledWorkoutId: String,
        fromDateIso: String,
        toDateIso: String,
        riskWarning: String = ""
    ): com.example.data.local.entity.AiSuggestionProposalEntity {
        val target = database.planDao().getAllScheduledWorkouts().firstOrNull { it.id == scheduledWorkoutId }
        val proposal = com.example.data.local.entity.AiSuggestionProposalEntity(
            id = "prop_${java.util.UUID.randomUUID().toString().take(8)}",
            runId = runId,
            conversationId = conversationId,
            proposalType = "SCHEDULE_ADJUSTMENT",
            title = title,
            summary = "将「${target?.title ?: scheduledWorkoutId}」从 $fromDateIso 调整至 $toDateIso",
            reason = reason,
            riskWarning = riskWarning,
            beforeSnapshotJson = """{"scheduledWorkoutId":"$scheduledWorkoutId","dateIso":"$fromDateIso"}""",
            afterSnapshotJson = """{"scheduledWorkoutId":"$scheduledWorkoutId","dateIso":"$toDateIso"}""",
            payloadJson = """{"scheduledWorkoutId":"$scheduledWorkoutId","fromDateIso":"$fromDateIso","toDateIso":"$toDateIso"}""",
            targetEntityVersion = target?.updatedAt ?: 0L,
            idempotencyKey = "sched_${runId ?: "manual"}_${scheduledWorkoutId}_$toDateIso",
            status = "PENDING"
        )
        database.aiAgentDao().upsertProposal(proposal)
        return proposal
    }
}
