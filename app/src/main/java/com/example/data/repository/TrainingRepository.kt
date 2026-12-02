package com.example.data.repository

import com.example.data.importexport.FileImportReport
import com.example.data.importexport.WorkoutFileImporter
import com.example.data.local.SettingsDataStore
import com.example.data.local.dao.PlanDao
import com.example.data.local.dao.RunningDao
import com.example.data.local.dao.StrengthDao
import com.example.data.local.entity.AdaptiveExerciseTemplateEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.HeartRateZoneConfigEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.domain.analytics.BodyOsAnalyticsEngine
import com.example.domain.engine.AdaptiveTrainingEngine
import com.example.domain.engine.DateUtils
import com.example.domain.engine.HeartRateZoneCalculator
import com.example.domain.model.AdaptiveRecommendation
import com.example.domain.model.ExerciseHistoryBest
import com.example.domain.model.FatigueLevel
import com.example.domain.model.ScheduledWorkoutStatus
import com.example.domain.model.SessionStatus
import kotlinx.coroutines.flow.Flow
import java.util.Locale
import java.util.UUID

class TrainingRepository(
    private val planDao: PlanDao,
    private val strengthDao: StrengthDao,
    private val runningDao: RunningDao,
    private val settingsDataStore: SettingsDataStore
) {
    val allExercises: Flow<List<ExerciseEntity>> = strengthDao.observeExercises()
    val allSessions: Flow<List<WorkoutSessionEntity>> = strengthDao.observeAllSessions()
    val activeSession: Flow<WorkoutSessionEntity?> = strengthDao.observeActiveSession()
    val allRuns: Flow<List<RunningSessionEntity>> = runningDao.observeAllRuns()
    val personalBestRuns: Flow<List<RunningSessionEntity>> = runningDao.observePersonalBests()
    val hrZoneConfigs: Flow<List<HeartRateZoneConfigEntity>> = runningDao.observeAllHrZoneConfigs()
    val adaptiveTemplates: Flow<List<AdaptiveExerciseTemplateEntity>> = strengthDao.observeAdaptiveTemplates()
    val workoutTemplates = planDao.observeWorkoutTemplates()
    val restTimerEndEpochMs: Flow<Long?> = settingsDataStore.restTimerEndEpochMs

    fun observeScheduledForDate(dateIso: String) = planDao.observeScheduledForDate(dateIso)
    fun observeScheduledInRange(startIso: String, endIso: String) = planDao.observeScheduledInRange(startIso, endIso)
    fun observeSessionById(sessionId: String) = strengthDao.observeSessionById(sessionId)
    fun observeSetsForSession(sessionId: String) = strengthDao.observeSetsForSession(sessionId)
    fun observeRunsInRange(startIso: String, endIso: String) = runningDao.observeRunsInRange(startIso, endIso)
    fun observeCompletedSetsInRange(startIso: String, endIso: String) = strengthDao.observeCompletedSetsInRange(startIso, endIso)

    suspend fun setRestTimerEndEpochMs(epochMs: Long?) = settingsDataStore.setRestTimerEndEpochMs(epochMs)

    suspend fun getAllActiveAdaptiveTemplatesOnce(): List<AdaptiveExerciseTemplateEntity> =
        strengthDao.getAllActiveAdaptiveTemplatesOnce()

    suspend fun saveAdaptiveTemplate(template: AdaptiveExerciseTemplateEntity) =
        strengthDao.upsertAdaptiveTemplate(template.copy(updatedAt = System.currentTimeMillis()))

    /**
     * Starts a strength workout session (either from a scheduled workout/template or free-form without any active plan).
     * Persists immediately to Room and DataStore so exiting mid-workout restores cleanly.
     * NEVER mutates the original ExercisePrescription or ScheduledWorkout template weights.
     */
    suspend fun startStrengthSession(
        dateIso: String = DateUtils.todayIso(),
        title: String = "自由力量训练",
        scheduledWorkout: ScheduledWorkoutEntity? = null,
        templateId: String? = scheduledWorkout?.workoutTemplateId,
        isAdaptationLowerReduceSets: Boolean = false,
        isDeloadWeek: Boolean = false
    ): WorkoutSessionEntity {
        val sessionId = "ws_${UUID.randomUUID().toString().take(8)}"
        val session = WorkoutSessionEntity(
            id = sessionId,
            scheduledWorkoutId = scheduledWorkout?.id,
            workoutTemplateId = templateId,
            programId = scheduledWorkout?.programId,
            title = scheduledWorkout?.title ?: title,
            dateIso = dateIso,
            status = SessionStatus.IN_PROGRESS.name,
            startedAt = System.currentTimeMillis()
        )
        strengthDao.upsertSession(session)

        if (scheduledWorkout != null) {
            planDao.upsertScheduledWorkout(
                scheduledWorkout.copy(
                    status = ScheduledWorkoutStatus.IN_PROGRESS.name,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

        if (templateId != null) {
            val prescriptions = strengthDao.getPrescriptionsForTemplateOnce(templateId)
            val generatedSets = mutableListOf<WorkoutSetEntity>()
            prescriptions.forEachIndexed { exIdx, pr ->
                val ex = strengthDao.getExerciseById(pr.exerciseId)
                val lastSets = strengthDao.getRecentCompletedSetsForExercise(pr.exerciseId)
                val lastWeight = lastSets.firstOrNull()?.actualWeightKg
                val effectiveSets = when {
                    isDeloadWeek -> (pr.plannedSets * 0.7).toInt().coerceAtLeast(1)
                    isAdaptationLowerReduceSets && pr.plannedSets > 2 -> 2
                    else -> pr.plannedSets
                }
                for (s in 1..effectiveSets) {
                    generatedSets += WorkoutSetEntity(
                        id = "set_${UUID.randomUUID().toString().take(8)}",
                        sessionId = sessionId,
                        exerciseId = pr.exerciseId,
                        exerciseNameSnapshot = ex?.nameZh ?: pr.exerciseId,
                        weightMeasureTypeSnapshot = ex?.weightMeasureType ?: "BARBELL_TOTAL",
                        exerciseOrder = exIdx + 1,
                        setOrder = s,
                        plannedWeightKg = pr.plannedWeightKg,
                        actualWeightKg = pr.plannedWeightKg ?: lastWeight,
                        plannedRepsMin = pr.plannedRepsMin,
                        plannedRepsMax = pr.plannedRepsMax,
                        actualReps = pr.plannedRepsMin,
                        restSeconds = pr.restSeconds,
                        isWarmup = false,
                        isWorkingSet = true,
                        isCompleted = false,
                        notes = pr.label
                    )
                }
            }
            if (generatedSets.isNotEmpty()) {
                strengthDao.upsertSets(generatedSets)
            }
        }

        settingsDataStore.setActiveWorkoutSessionId(sessionId)
        return session
    }

    /**
     * Applies user-confirmed adaptive training adjustments ONLY to the active session's uncompleted sets.
     * Uses data-driven `adaptive_exercise_templates` for ANY exercise with configured templates,
     * and falls back cleanly to relative scaling. Never modifies templates or scheduled prescriptions!
     */
    suspend fun applyAdaptiveRecommendation(
        sessionId: String,
        recommendation: AdaptiveRecommendation,
        energy: Int?,
        sleepHours: Double?,
        soreness: Int?,
        restingHr: Int?,
        ranEarlierToday: Boolean,
        discomfort: String,
        weightIncrementKg: Double = 2.5
    ) {
        val session = strengthDao.getSessionByIdOnce(sessionId) ?: return
        val now = System.currentTimeMillis()
        strengthDao.upsertSession(
            session.copy(
                fatigueLevel = recommendation.fatigueLevel.name,
                preWorkoutEnergy = energy,
                preWorkoutSleepHours = sleepHours,
                preWorkoutSoreness = soreness,
                preWorkoutRestingHr = restingHr,
                ranEarlierToday = ranEarlierToday,
                discomfortNotes = discomfort,
                adaptiveStrategyApplied = recommendation.title,
                adjustmentReason = recommendation.rationale,
                adjustedAt = now,
                updatedAt = now
            )
        )

        val templates = strengthDao.getAllActiveAdaptiveTemplatesOnce()
        val currentSets = strengthDao.getSetsForSessionOnce(sessionId)
        val uncompletedByExercise = currentSets.filter { !it.isCompleted }.groupBy { it.exerciseId }

        for ((exerciseId, exSets) in uncompletedByExercise) {
            val first = exSets.first()
            val hasExplicitTemplates = templates.any {
                it.exerciseId == exerciseId && it.fatigueLevel == recommendation.fatigueLevel.name
            }

            if (hasExplicitTemplates || exerciseId == "ex_barbell_bench") {
                val plans = if (hasExplicitTemplates) {
                    AdaptiveTrainingEngine.resolveAdaptivePlanForExercise(
                        exerciseId = exerciseId,
                        fatigueLevel = recommendation.fatigueLevel,
                        templates = templates,
                        baseWeightKg = first.plannedWeightKg ?: first.actualWeightKg,
                        baseSets = exSets.size,
                        baseRepsMin = first.plannedRepsMin ?: 8,
                        baseRepsMax = first.plannedRepsMax ?: 12,
                        generalWeightScale = recommendation.generalWeightScale,
                        generalSetScale = recommendation.generalSetScale,
                        incrementKg = weightIncrementKg
                    )
                } else {
                    recommendation.benchPressPlan
                }

                val origPlanned = first.plannedWeightKg
                val exOrder = first.exerciseOrder
                val completedCount = currentSets.count { it.exerciseId == exerciseId && it.isCompleted }
                exSets.forEach { strengthDao.deleteSet(it.id) }

                val rebuilt = mutableListOf<WorkoutSetEntity>()
                var setCounter = completedCount + 1
                plans.forEach { plan ->
                    repeat(plan.sets) {
                        rebuilt += WorkoutSetEntity(
                            id = "set_${UUID.randomUUID().toString().take(8)}",
                            sessionId = sessionId,
                            exerciseId = exerciseId,
                            exerciseNameSnapshot = first.exerciseNameSnapshot,
                            weightMeasureTypeSnapshot = first.weightMeasureTypeSnapshot,
                            exerciseOrder = exOrder,
                            setOrder = setCounter++,
                            plannedWeightKg = origPlanned,
                            actualWeightKg = plan.weightKg,
                            plannedRepsMin = plan.repsMin,
                            plannedRepsMax = plan.repsMax,
                            actualReps = plan.repsMax,
                            restSeconds = first.restSeconds,
                            isWarmup = false,
                            isWorkingSet = true,
                            isCompleted = false,
                            notes = plan.label
                        )
                    }
                }
                strengthDao.upsertSets(rebuilt)
            } else if (recommendation.generalWeightScale < 1.0) {
                val updatedOthers = exSets.map { set ->
                    if (set.actualWeightKg != null && set.actualWeightKg > 0.0) {
                        set.copy(
                            actualWeightKg = AdaptiveTrainingEngine.roundToGymIncrement(
                                set.actualWeightKg * recommendation.generalWeightScale,
                                weightIncrementKg
                            ),
                            updatedAt = now
                        )
                    } else set
                }
                strengthDao.upsertSets(updatedOthers)
            }
        }
    }

    /**
     * Applies an inter-set suggestion to the remaining uncompleted sets of an exercise.
     */
    suspend fun applyInterSetAdjustment(
        sessionId: String,
        exerciseId: String,
        newWeightKg: Double?,
        newReps: Int?,
        newRestSec: Int?
    ) {
        val now = System.currentTimeMillis()
        val remaining = strengthDao.getSetsForSessionOnce(sessionId)
            .filter { it.exerciseId == exerciseId && !it.isCompleted && !it.isSkipped }
        if (remaining.isEmpty()) return
        val updated = remaining.map { set ->
            set.copy(
                actualWeightKg = newWeightKg ?: set.actualWeightKg,
                actualReps = newReps ?: set.actualReps,
                restSeconds = newRestSec ?: set.restSeconds,
                updatedAt = now
            )
        }
        strengthDao.upsertSets(updated)
    }

    /**
     * Swaps display order of an exercise up or down inside the active session without modifying templates.
     */
    suspend fun reorderExerciseInSession(sessionId: String, exerciseId: String, moveUp: Boolean) {
        val allSets = strengthDao.getSetsForSessionOnce(sessionId)
        val distinctOrder = allSets.groupBy { it.exerciseId }
            .entries
            .sortedBy { it.value.minOf { s -> s.exerciseOrder } }
            .map { it.key }
        val idx = distinctOrder.indexOf(exerciseId)
        if (idx < 0) return
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx !in distinctOrder.indices) return

        val reordered = distinctOrder.toMutableList()
        val moved = reordered.removeAt(idx)
        reordered.add(targetIdx, moved)

        val orderMap = reordered.withIndex().associate { (i, id) -> id to (i + 1) }
        val now = System.currentTimeMillis()
        strengthDao.upsertSets(
            allSets.map { s ->
                s.copy(exerciseOrder = orderMap[s.exerciseId] ?: s.exerciseOrder, updatedAt = now)
            }
        )
    }

    /**
     * Returns historical last session summary & PR for an exercise so active workout cards can display context.
     */
    suspend fun getExerciseHistoryBest(exerciseId: String): ExerciseHistoryBest {
        val recent = strengthDao.getRecentCompletedSetsForExercise(exerciseId)
            .filter { it.isWorkingSet && !it.isWarmup && !it.isSkipped }
        if (recent.isEmpty()) {
            return ExerciseHistoryBest(null, null, null, null, null)
        }
        val latestSessionId = recent.first().sessionId
        val latestSessionSets = recent.filter { it.sessionId == latestSessionId }
        val topLast = latestSessionSets.maxByOrNull { (it.actualWeightKg ?: 0.0) * 100 + (it.actualReps ?: 0) }
        val lastText = topLast?.let {
            val w = it.actualWeightKg?.let { kg -> String.format(Locale.US, "%.1fkg", kg) } ?: "自重"
            "$w × ${latestSessionSets.size}组 × ${it.actualReps ?: 0}次"
        }
        val bestWeight = recent.mapNotNull { it.actualWeightKg }.filter { it > 0.0 }.maxOrNull()
        val bestReps = if (bestWeight != null) {
            recent.filter { it.actualWeightKg == bestWeight }.mapNotNull { it.actualReps }.maxOrNull()
        } else {
            recent.mapNotNull { it.actualReps }.maxOrNull()
        }
        val bestE1Rm = recent.mapNotNull { s ->
            val w = s.actualWeightKg ?: return@mapNotNull null
            val r = s.actualReps ?: return@mapNotNull null
            BodyOsAnalyticsEngine.estimate1RmValidated(w, r, s.rir)
        }.maxOrNull()

        return ExerciseHistoryBest(
            lastSessionText = lastText,
            lastWeightKg = topLast?.actualWeightKg,
            bestWeightKg = bestWeight,
            bestReps = bestReps,
            bestEstimated1RmKg = bestE1Rm
        )
    }

    suspend fun upsertSet(set: WorkoutSetEntity) {
        strengthDao.upsertSet(set.copy(updatedAt = System.currentTimeMillis()))
        strengthDao.getSessionByIdOnce(set.sessionId)?.let { session ->
            strengthDao.upsertSession(session.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun deleteSet(setId: String) = strengthDao.deleteSet(setId)

    suspend fun addSetForExercise(sessionId: String, exercise: ExerciseEntity, copyFromSet: WorkoutSetEntity? = null) {
        val existing = strengthDao.getSetsForSessionOnce(sessionId)
        val sameEx = existing.filter { it.exerciseId == exercise.id }
        val exOrder = sameEx.firstOrNull()?.exerciseOrder ?: ((existing.maxOfOrNull { it.exerciseOrder } ?: 0) + 1)
        val nextSetOrder = (sameEx.maxOfOrNull { it.setOrder } ?: 0) + 1
        val lastHistoricalWeight = strengthDao.getRecentCompletedSetsForExercise(exercise.id).firstOrNull()?.actualWeightKg
        val templateSet = copyFromSet ?: sameEx.lastOrNull()

        val newSet = WorkoutSetEntity(
            id = "set_${UUID.randomUUID().toString().take(8)}",
            sessionId = sessionId,
            exerciseId = exercise.id,
            exerciseNameSnapshot = exercise.nameZh,
            weightMeasureTypeSnapshot = exercise.weightMeasureType,
            exerciseOrder = exOrder,
            setOrder = nextSetOrder,
            plannedWeightKg = templateSet?.plannedWeightKg,
            actualWeightKg = templateSet?.actualWeightKg ?: lastHistoricalWeight ?: exercise.baselineWeightKg,
            plannedRepsMin = templateSet?.plannedRepsMin ?: 8,
            plannedRepsMax = templateSet?.plannedRepsMax ?: 12,
            actualReps = templateSet?.actualReps ?: 10,
            rir = templateSet?.rir,
            rpe = templateSet?.rpe,
            restSeconds = templateSet?.restSeconds ?: 120,
            isWarmup = false,
            isWorkingSet = true,
            isCompleted = false
        )
        strengthDao.upsertSet(newSet)
    }

    suspend fun replaceExerciseInSession(sessionId: String, oldExerciseId: String, newExercise: ExerciseEntity) {
        val sets = strengthDao.getSetsForSessionOnce(sessionId).filter { it.exerciseId == oldExerciseId && !it.isCompleted }
        val lastWeight = strengthDao.getRecentCompletedSetsForExercise(newExercise.id).firstOrNull()?.actualWeightKg
        val updated = sets.map {
            it.copy(
                exerciseId = newExercise.id,
                exerciseNameSnapshot = newExercise.nameZh,
                weightMeasureTypeSnapshot = newExercise.weightMeasureType,
                actualWeightKg = lastWeight ?: newExercise.baselineWeightKg,
                notes = "临时替换动作",
                updatedAt = System.currentTimeMillis()
            )
        }
        strengthDao.upsertSets(updated)
    }

    suspend fun skipExerciseInSession(sessionId: String, exerciseId: String) {
        val sets = strengthDao.getSetsForSessionOnce(sessionId).filter { it.exerciseId == exerciseId && !it.isCompleted }
        strengthDao.upsertSets(sets.map { it.copy(isSkipped = true, updatedAt = System.currentTimeMillis()) })
    }

    suspend fun getLastCompletedWeightForExercise(exerciseId: String): Double? {
        return strengthDao.getRecentCompletedSetsForExercise(exerciseId).firstOrNull()?.actualWeightKg
    }

    suspend fun togglePauseSession(sessionId: String) {
        val session = strengthDao.getSessionByIdOnce(sessionId) ?: return
        val newStatus = if (session.status == SessionStatus.PAUSED.name) {
            SessionStatus.IN_PROGRESS.name
        } else {
            SessionStatus.PAUSED.name
        }
        strengthDao.upsertSession(session.copy(status = newStatus, updatedAt = System.currentTimeMillis()))
    }

    suspend fun finishSession(sessionId: String, notes: String = "") {
        val session = strengthDao.getSessionByIdOnce(sessionId) ?: return
        val sets = strengthDao.getSetsForSessionOnce(sessionId)
        val fatigue = session.fatigueLevel?.let { runCatching { FatigueLevel.valueOf(it) }.getOrNull() }
        val eval = AdaptiveTrainingEngine.evaluateSession(
            sets = sets,
            fatigueLevel = fatigue,
            hadAdaptiveAdjustment = !session.adaptiveStrategyApplied.isNullOrBlank()
        )
        val now = System.currentTimeMillis()
        val duration = ((now - session.startedAt) / 1000L).toInt().coerceAtLeast(60)
        strengthDao.upsertSession(
            session.copy(
                status = SessionStatus.COMPLETED.name,
                completionTag = eval.completionTag.name,
                durationSec = duration,
                finishedAt = now,
                notes = notes.ifBlank { session.notes },
                updatedAt = now
            )
        )
        session.scheduledWorkoutId?.let { swId ->
            planDao.getScheduledWorkoutById(swId)?.let { sw ->
                planDao.upsertScheduledWorkout(
                    sw.copy(
                        status = ScheduledWorkoutStatus.COMPLETED.name,
                        completedSessionId = sessionId,
                        updatedAt = now
                    )
                )
            }
        }
        settingsDataStore.setActiveWorkoutSessionId(null)
        settingsDataStore.setRestTimerEndEpochMs(null)
    }

    suspend fun discardSession(sessionId: String) {
        val session = strengthDao.getSessionByIdOnce(sessionId) ?: return
        strengthDao.upsertSession(session.copy(status = SessionStatus.DISCARDED.name, updatedAt = System.currentTimeMillis()))
        session.scheduledWorkoutId?.let { swId ->
            planDao.getScheduledWorkoutById(swId)?.let { sw ->
                if (sw.status == ScheduledWorkoutStatus.IN_PROGRESS.name) {
                    planDao.upsertScheduledWorkout(sw.copy(status = ScheduledWorkoutStatus.PLANNED.name))
                }
            }
        }
        settingsDataStore.setActiveWorkoutSessionId(null)
        settingsDataStore.setRestTimerEndEpochMs(null)
    }

    suspend fun saveExercise(exercise: ExerciseEntity) = strengthDao.upsertExercise(exercise.copy(updatedAt = System.currentTimeMillis()))

    suspend fun logRunningSession(
        dateIso: String,
        title: String,
        runType: String,
        customTypeName: String?,
        distanceKm: Double,
        durationSec: Int,
        avgHrBpm: Int?,
        maxHrBpm: Int?,
        cadenceSpm: Int?,
        elevationGainM: Int?,
        rpe: Double?,
        weightKgForKcalEstimate: Double,
        isPb: Boolean,
        pbCategory: String?,
        notes: String,
        scheduledWorkoutId: String? = null,
        programId: String? = null
    ): RunningSessionEntity {
        val avgPace = if (distanceKm > 0.0) (durationSec / distanceKm).toInt() else 0
        val kcal = HeartRateZoneCalculator.estimateRunCalories(weightKgForKcalEstimate, distanceKm)
        val entity = RunningSessionEntity(
            id = "run_${UUID.randomUUID().toString().take(8)}",
            scheduledWorkoutId = scheduledWorkoutId,
            programId = programId,
            dateIso = dateIso,
            title = title.ifBlank { "跑步训练" },
            runType = runType,
            customTypeName = customTypeName,
            distanceKm = distanceKm,
            durationSec = durationSec,
            avgPaceSecPerKm = avgPace,
            avgHrBpm = avgHrBpm,
            maxHrBpm = maxHrBpm,
            cadenceSpm = cadenceSpm,
            elevationGainM = elevationGainM,
            rpe = rpe,
            estimatedCaloriesKcal = kcal,
            isPb = isPb,
            pbCategory = pbCategory,
            notes = notes
        )
        runningDao.upsertRun(entity)
        if (scheduledWorkoutId != null) {
            planDao.getScheduledWorkoutById(scheduledWorkoutId)?.let { sw ->
                planDao.upsertScheduledWorkout(
                    sw.copy(
                        status = ScheduledWorkoutStatus.COMPLETED.name,
                        completedSessionId = entity.id,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
        return entity
    }

    /**
     * Imports GPX / TCX / COROS-compatible CSV watch export files with deterministic deduplication.
     */
    suspend fun importRunningFile(fileName: String, rawContent: String, weightKg: Double): Result<FileImportReport> {
        return WorkoutFileImporter(runningDao).importContent(
            fileName = fileName,
            rawText = rawContent,
            userWeightKg = weightKg
        )
    }

    suspend fun deleteRun(runId: String) = runningDao.deleteRun(runId)

    suspend fun saveHrZoneConfig(config: HeartRateZoneConfigEntity) =
        runningDao.upsertHrZoneConfig(config.copy(updatedAt = System.currentTimeMillis()))

    suspend fun recalculateHrModelsFromProfile(maxHr: Int, restingHr: Int, lthr: Int) {
        runningDao.upsertHrZoneConfig(HeartRateZoneCalculator.computeMaxHrPercentConfig(maxHr))
        runningDao.upsertHrZoneConfig(HeartRateZoneCalculator.computeHrrKarvonenConfig(maxHr, restingHr))
        runningDao.upsertHrZoneConfig(HeartRateZoneCalculator.computeLthrPercentConfig(lthr, maxHr))
    }
}
