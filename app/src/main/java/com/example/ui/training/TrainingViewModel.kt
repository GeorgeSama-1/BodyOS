package com.example.ui.training

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.entity.AdaptiveExerciseTemplateEntity
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.HeartRateZoneConfigEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.data.local.entity.WorkoutTemplateEntity
import com.example.domain.engine.AdaptiveTrainingEngine
import com.example.domain.engine.DateUtils
import com.example.domain.model.AdaptiveRecommendation
import com.example.domain.model.ConflictResolution
import com.example.domain.model.ExerciseHistoryBest
import com.example.domain.model.FatigueLevel
import com.example.domain.model.HrZoneModel
import com.example.domain.model.InterSetSuggestion
import com.example.domain.model.MoveConflictInfo
import com.example.domain.model.PlanEditScope
import com.example.domain.model.RunType
import com.example.domain.model.ScheduledWorkoutStatus
import com.example.domain.model.WeightMeasureType
import com.example.domain.model.WorkoutCategory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

enum class CalendarViewMode(val labelZh: String) {
    DAY("日视图"),
    WEEK("周视图"),
    MONTH("月视图")
}

data class PendingMoveRequest(
    val workout: ScheduledWorkoutEntity,
    val targetDateIso: String,
    val conflict: MoveConflictInfo
)

data class TrainingUiState(
    val selectedDateIso: String = DateUtils.todayIso(),
    val calendarMode: CalendarViewMode = CalendarViewMode.WEEK,
    val weekDates: List<String> = emptyList(),
    val monthGridDates: List<String> = emptyList(),
    val scheduledForSelectedDate: List<ScheduledWorkoutEntity> = emptyList(),
    val weekScheduled: List<ScheduledWorkoutEntity> = emptyList(),
    val monthScheduled: List<ScheduledWorkoutEntity> = emptyList(),
    val activeSession: WorkoutSessionEntity? = null,
    val recentStrengthSessions: List<WorkoutSessionEntity> = emptyList(),
    val recentRuns: List<RunningSessionEntity> = emptyList(),
    val personalBestRuns: List<RunningSessionEntity> = emptyList(),
    val exercises: List<ExerciseEntity> = emptyList(),
    val workoutTemplates: List<WorkoutTemplateEntity> = emptyList(),
    val hrZoneConfigs: List<HeartRateZoneConfigEntity> = emptyList(),
    val activeHrModel: HrZoneModel = HrZoneModel.LTHR_PERCENT,
    val weeklyRunMileageKm: Double = 0.0,
    val monthlyRunMileageKm: Double = 0.0,
    val yearlyRunMileageKm: Double = 0.0,
    val userWeightKg: Double = 80.0,
    val pendingMoveConflict: PendingMoveRequest? = null,
    val message: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class TrainingViewModel(private val container: AppContainer) : ViewModel() {

    private val selectedDateFlow = MutableStateFlow(DateUtils.todayIso())
    private val calendarModeFlow = MutableStateFlow(CalendarViewMode.WEEK)
    private val pendingMoveFlow = MutableStateFlow<PendingMoveRequest?>(null)
    private val messageFlow = MutableStateFlow<String?>(null)

    private val scheduleRangeFlow = selectedDateFlow.flatMapLatest { date ->
        val dow = DateUtils.dayOfWeekIso(date)
        val monday = DateUtils.plusDays(date, -(dow - 1))
        val weekDates = (0..6).map { DateUtils.plusDays(monday, it) }

        // Compute 6x7 month grid covering the month of [date]
        val firstOfMonth = "${date.substring(0, 7)}-01"
        val firstDow = DateUtils.dayOfWeekIso(firstOfMonth)
        val gridStart = DateUtils.plusDays(firstOfMonth, -(firstDow - 1))
        val monthGridDates = (0..41).map { DateUtils.plusDays(gridStart, it) }
        val gridEnd = monthGridDates.last()

        container.trainingRepository.observeScheduledInRange(gridStart, gridEnd)
            .combine(selectedDateFlow) { allInMonth, sel ->
                SchedulePart(
                    selectedDate = sel,
                    weekDates = weekDates,
                    monthGridDates = monthGridDates,
                    monthScheduled = allInMonth
                )
            }
    }

    private val libraryFlow = combine(
        container.trainingRepository.allExercises,
        container.trainingRepository.workoutTemplates,
        container.trainingRepository.hrZoneConfigs,
        container.metricsRepository.settings,
        container.metricsRepository.profile
    ) { exercises, templates, hrConfigs, settings, profile ->
        LibraryPart(
            exercises = exercises,
            templates = templates,
            hrConfigs = hrConfigs,
            activeHrModel = runCatching { HrZoneModel.valueOf(settings?.activeHrZoneModel ?: "LTHR_PERCENT") }
                .getOrDefault(HrZoneModel.LTHR_PERCENT),
            weightKg = profile?.currentWeightKg ?: 80.0
        )
    }

    private val historyFlow = combine(
        container.trainingRepository.activeSession,
        container.trainingRepository.allSessions,
        container.trainingRepository.allRuns,
        container.trainingRepository.personalBestRuns
    ) { active, sessions, runs, pbs ->
        HistoryPart(active, sessions, runs, pbs)
    }

    val uiState: StateFlow<TrainingUiState> = combine(
        scheduleRangeFlow,
        libraryFlow,
        historyFlow,
        combine(calendarModeFlow, pendingMoveFlow, messageFlow) { mode, conflict, msg ->
            Triple(mode, conflict, msg)
        }
    ) { sched, lib, hist, (calMode, conflict, msg) ->
        val today = DateUtils.todayIso()
        val weekStart = DateUtils.plusDays(today, -6)
        val monthStart = DateUtils.plusDays(today, -29)
        val yearStart = DateUtils.plusDays(today, -364)
        val weekSet = sched.weekDates.toSet()

        TrainingUiState(
            selectedDateIso = sched.selectedDate,
            calendarMode = calMode,
            weekDates = sched.weekDates,
            monthGridDates = sched.monthGridDates,
            scheduledForSelectedDate = sched.monthScheduled.filter { it.scheduledDateIso == sched.selectedDate },
            weekScheduled = sched.monthScheduled.filter { it.scheduledDateIso in weekSet },
            monthScheduled = sched.monthScheduled,
            activeSession = hist.active,
            recentStrengthSessions = hist.sessions.filter { it.status == "COMPLETED" }.take(20),
            recentRuns = hist.runs.take(30),
            personalBestRuns = hist.pbs,
            exercises = lib.exercises,
            workoutTemplates = lib.templates,
            hrZoneConfigs = lib.hrConfigs,
            activeHrModel = lib.activeHrModel,
            weeklyRunMileageKm = hist.runs.filter { it.dateIso >= weekStart }.sumOf { it.distanceKm },
            monthlyRunMileageKm = hist.runs.filter { it.dateIso >= monthStart }.sumOf { it.distanceKm },
            yearlyRunMileageKm = hist.runs.filter { it.dateIso >= yearStart }.sumOf { it.distanceKm },
            userWeightKg = lib.weightKg,
            pendingMoveConflict = conflict,
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TrainingUiState())

    fun selectDate(dateIso: String) {
        selectedDateFlow.value = dateIso
        ensureIndefiniteWindowFor(dateIso)
    }

    fun setCalendarMode(mode: CalendarViewMode) {
        calendarModeFlow.value = mode
    }

    fun shiftDate(deltaDays: Int) {
        val next = DateUtils.plusDays(selectedDateFlow.value, deltaDays)
        selectedDateFlow.value = next
        ensureIndefiniteWindowFor(next)
    }

    fun shiftWeek(deltaWeeks: Int) = shiftDate(deltaWeeks * 7)

    fun shiftMonth(deltaMonths: Int) = shiftDate(deltaMonths * 30)

    fun jumpToToday() {
        selectedDateFlow.value = DateUtils.todayIso()
    }

    private fun ensureIndefiniteWindowFor(targetDateIso: String) {
        viewModelScope.launch {
            val active = container.database.planDao().getActiveProgramOnce()
            if (active != null && active.isIndefinite) {
                container.planEngine.ensureIndefiniteWindowPopulated(active.id, targetDateIso)
            }
        }
    }

    /**
     * Checks target date for conflicting scheduled workouts before moving.
     * If a conflict exists, surfaces [PendingMoveRequest] so the user chooses Keep Both / Replace / Cancel.
     */
    fun requestMoveWorkout(workout: ScheduledWorkoutEntity, targetDateIso: String) {
        viewModelScope.launch {
            val conflict = container.planEngine.detectMoveConflict(workout.id, targetDateIso)
            if (conflict.hasConflict) {
                pendingMoveFlow.value = PendingMoveRequest(workout, targetDateIso, conflict)
            } else {
                val moved = container.planEngine.moveScheduledWorkoutWithResolution(
                    workout.id,
                    targetDateIso,
                    ConflictResolution.KEEP_BOTH
                )
                if (moved != null) {
                    container.nutritionRepository.resolveAndSyncTargetForDate(workout.scheduledDateIso)
                    container.nutritionRepository.resolveAndSyncTargetForDate(targetDateIso)
                    messageFlow.value = "已将「${moved.title}」移动至 $targetDateIso"
                }
            }
        }
    }

    fun resolveMoveConflict(resolution: ConflictResolution) {
        val req = pendingMoveFlow.value ?: return
        pendingMoveFlow.value = null
        if (resolution == ConflictResolution.CANCEL) {
            messageFlow.value = "已取消移动操作"
            return
        }
        viewModelScope.launch {
            val moved = container.planEngine.moveScheduledWorkoutWithResolution(
                req.workout.id,
                req.targetDateIso,
                resolution
            )
            if (moved != null) {
                container.nutritionRepository.resolveAndSyncTargetForDate(req.workout.scheduledDateIso)
                container.nutritionRepository.resolveAndSyncTargetForDate(req.targetDateIso)
                messageFlow.value = "已移动「${moved.title}」至 ${req.targetDateIso}（${resolution.labelZh}）"
            }
        }
    }

    fun editWorkoutWithScope(
        workoutId: String,
        scope: PlanEditScope,
        newTitle: String,
        newDistanceKm: Double?,
        newNotes: String
    ) {
        viewModelScope.launch {
            val count = container.planEngine.editScheduledWorkoutWithScope(
                workoutId = workoutId,
                scope = scope,
                newTitle = newTitle,
                newPlannedDistanceKm = newDistanceKm,
                newNotes = newNotes
            )
            messageFlow.value = "已按「${scope.labelZh}」更新 $count 项计划（历史已完成记录不变）"
        }
    }

    fun addAdHocWorkout(
        dateIso: String,
        title: String,
        category: WorkoutCategory,
        plannedDistanceKm: Double?,
        runType: RunType?,
        templateId: String?,
        notes: String
    ) {
        viewModelScope.launch {
            val added = container.planEngine.addAdHocWorkout(
                dateIso = dateIso,
                title = title,
                category = category,
                plannedDistanceKm = plannedDistanceKm,
                runType = runType,
                workoutTemplateId = templateId,
                notes = notes
            )
            container.nutritionRepository.resolveAndSyncTargetForDate(dateIso)
            messageFlow.value = "已向 $dateIso 添加临时任务：「${added.title}」"
        }
    }

    fun swapDays(dateA: String, dateB: String) {
        viewModelScope.launch {
            container.planEngine.swapScheduledDays(dateA, dateB)
            container.nutritionRepository.resolveAndSyncTargetForDate(dateA)
            container.nutritionRepository.resolveAndSyncTargetForDate(dateB)
            messageFlow.value = "已交换 $dateA 与 $dateB 的训练安排"
        }
    }

    fun updateWorkoutStatus(workoutId: String, status: ScheduledWorkoutStatus) {
        viewModelScope.launch {
            container.planEngine.updateScheduledStatus(workoutId, status)
            messageFlow.value = "已标记为：${status.labelZh}"
        }
    }

    fun startStrengthFromScheduled(workout: ScheduledWorkoutEntity, onStarted: (String) -> Unit) {
        viewModelScope.launch {
            val isAdaptationLower = workout.weekNumber <= 2 && workout.workoutTemplateId == com.example.domain.engine.PlanEngine.TPL_LOWER_CORE
            val isDeload = workout.title.contains("减量")
            val session = container.trainingRepository.startStrengthSession(
                dateIso = selectedDateFlow.value,
                scheduledWorkout = workout,
                isAdaptationLowerReduceSets = isAdaptationLower,
                isDeloadWeek = isDeload
            )
            onStarted(session.id)
        }
    }

    fun startStrengthFromTemplate(template: WorkoutTemplateEntity?, onStarted: (String) -> Unit) {
        viewModelScope.launch {
            val session = container.trainingRepository.startStrengthSession(
                dateIso = selectedDateFlow.value,
                title = template?.name ?: "自由力量训练",
                templateId = template?.id
            )
            onStarted(session.id)
        }
    }

    fun logRun(
        dateIso: String,
        title: String,
        runType: String,
        customTypeName: String?,
        distanceKm: Double,
        durationMin: Int,
        durationSecRemainder: Int,
        avgHr: Int?,
        maxHr: Int?,
        cadence: Int?,
        elevationM: Int?,
        rpe: Double?,
        isPb: Boolean,
        pbCategory: String?,
        notes: String,
        scheduledWorkoutId: String? = null
    ) {
        viewModelScope.launch {
            val totalSec = (durationMin * 60 + durationSecRemainder).coerceAtLeast(60)
            container.trainingRepository.logRunningSession(
                dateIso = dateIso,
                title = title,
                runType = runType,
                customTypeName = customTypeName,
                distanceKm = distanceKm,
                durationSec = totalSec,
                avgHrBpm = avgHr,
                maxHrBpm = maxHr,
                cadenceSpm = cadence,
                elevationGainM = elevationM,
                rpe = rpe,
                weightKgForKcalEstimate = uiState.value.userWeightKg,
                isPb = isPb,
                pbCategory = pbCategory,
                notes = notes,
                scheduledWorkoutId = scheduledWorkoutId
            )
            messageFlow.value = "已记录跑步：${distanceKm}km（${DateUtils.formatDuration(totalSec)}）"
        }
    }

    fun importRunningFile(fileName: String, rawContent: String) {
        viewModelScope.launch {
            val res = container.trainingRepository.importRunningFile(
                fileName = fileName,
                rawContent = rawContent,
                weightKg = uiState.value.userWeightKg
            )
            res.onSuccess { report ->
                messageFlow.value = report.summary
            }.onFailure { err ->
                messageFlow.value = "导入失败：${err.message}"
            }
        }
    }

    fun createCustomExercise(
        nameZh: String,
        nameEn: String,
        category: String,
        primaryMuscle: String,
        equipment: String,
        measureType: WeightMeasureType,
        notes: String
    ) {
        viewModelScope.launch {
            container.trainingRepository.saveExercise(
                ExerciseEntity(
                    id = "ex_custom_${UUID.randomUUID().toString().take(8)}",
                    nameZh = nameZh.trim(),
                    nameEn = nameEn.trim(),
                    category = category,
                    primaryMuscle = primaryMuscle.trim().ifBlank { "综合肌群" },
                    equipmentType = equipment,
                    weightMeasureType = measureType.name,
                    userNotes = notes,
                    isCustom = true,
                    dataSource = "USER_MANUAL"
                )
            )
            messageFlow.value = "已添加自定义动作：$nameZh"
        }
    }

    fun selectHrZoneModel(model: HrZoneModel) {
        viewModelScope.launch {
            val cur = container.database.profileDao().getSettingsOnce() ?: AppSettingsEntity()
            container.metricsRepository.saveSettings(cur.copy(activeHrZoneModel = model.name))
        }
    }

    fun saveCustomHrZones(config: HeartRateZoneConfigEntity) {
        viewModelScope.launch {
            container.trainingRepository.saveHrZoneConfig(config)
            messageFlow.value = "已保存心率区间配置"
        }
    }

    fun clearMessage() {
        messageFlow.value = null
    }

    private data class SchedulePart(
        val selectedDate: String,
        val weekDates: List<String>,
        val monthGridDates: List<String>,
        val monthScheduled: List<ScheduledWorkoutEntity>
    )

    private data class LibraryPart(
        val exercises: List<ExerciseEntity>,
        val templates: List<WorkoutTemplateEntity>,
        val hrConfigs: List<HeartRateZoneConfigEntity>,
        val activeHrModel: HrZoneModel,
        val weightKg: Double
    )

    private data class HistoryPart(
        val active: WorkoutSessionEntity?,
        val sessions: List<WorkoutSessionEntity>,
        val runs: List<RunningSessionEntity>,
        val pbs: List<RunningSessionEntity>
    )

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = TrainingViewModel(container) as T
    }
}

/**
 * Dedicated ViewModel for the Active Strength Workout Logger Screen (V1.2).
 * Supports data-driven adaptive templates, inter-set RIR/RPE/discomfort suggestions,
 * configurable weight increment, persisted rest timer, exercise history/PR, and exercise reordering.
 */
class ActiveWorkoutViewModel(
    private val container: AppContainer,
    val sessionId: String
) : ViewModel() {

    private val messageFlow = MutableStateFlow<String?>(null)
    private val previewRecFlow = MutableStateFlow<AdaptiveRecommendation?>(null)
    private val interSetFlow = MutableStateFlow<Pair<String, InterSetSuggestion>?>(null)
    private val historyMapFlow = MutableStateFlow<Map<String, ExerciseHistoryBest>>(emptyMap())

    val session: StateFlow<WorkoutSessionEntity?> = container.trainingRepository
        .observeSessionById(sessionId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val sets: StateFlow<List<WorkoutSetEntity>> = container.trainingRepository
        .observeSetsForSession(sessionId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allExercises: StateFlow<List<ExerciseEntity>> = container.trainingRepository
        .allExercises
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val weightIncrementKg: StateFlow<Double> = container.metricsRepository.settings
        .map { it?.weightIncrementKg ?: 2.5 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 2.5)

    val restTimerEndEpochMs: StateFlow<Long?> = container.trainingRepository.restTimerEndEpochMs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val previewRecommendation: StateFlow<AdaptiveRecommendation?> = previewRecFlow
    val interSetSuggestion: StateFlow<Pair<String, InterSetSuggestion>?> = interSetFlow
    val exerciseHistoryMap: StateFlow<Map<String, ExerciseHistoryBest>> = historyMapFlow
    val message: StateFlow<String?> = messageFlow

    init {
        viewModelScope.launch {
            sets.collect { currentSets ->
                val missingIds = currentSets.map { it.exerciseId }.distinct().filter { it !in historyMapFlow.value }
                if (missingIds.isNotEmpty()) {
                    val updated = historyMapFlow.value.toMutableMap()
                    missingIds.forEach { exId ->
                        updated[exId] = container.trainingRepository.getExerciseHistoryBest(exId)
                    }
                    historyMapFlow.value = updated
                }
            }
        }
    }

    fun setWeightIncrementKg(stepKg: Double) {
        viewModelScope.launch {
            val cur = container.database.profileDao().getSettingsOnce() ?: AppSettingsEntity()
            container.metricsRepository.saveSettings(cur.copy(weightIncrementKg = stepKg))
        }
    }

    fun startRestTimer(seconds: Int) {
        viewModelScope.launch {
            val endMs = System.currentTimeMillis() + seconds.coerceAtLeast(5) * 1000L
            container.trainingRepository.setRestTimerEndEpochMs(endMs)
        }
    }

    fun adjustRestTimer(deltaSeconds: Int) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val currentEnd = restTimerEndEpochMs.value ?: now
            val nextEnd = (maxOf(currentEnd, now) + deltaSeconds * 1000L)
            if (nextEnd <= now) {
                container.trainingRepository.setRestTimerEndEpochMs(null)
            } else {
                container.trainingRepository.setRestTimerEndEpochMs(nextEnd)
            }
        }
    }

    fun skipRestTimer() {
        viewModelScope.launch {
            container.trainingRepository.setRestTimerEndEpochMs(null)
        }
    }

    fun computeAdaptivePreview(
        fatigue: FatigueLevel,
        energy: Int?,
        sleepHours: Double?,
        soreness: Int?,
        restingHr: Int?,
        ranEarlierToday: Boolean,
        hasDiscomfort: Boolean
    ) {
        viewModelScope.launch {
            val profile = container.database.profileDao().getProfileOnce()
            val templates: List<AdaptiveExerciseTemplateEntity> =
                container.trainingRepository.getAllActiveAdaptiveTemplatesOnce()
            previewRecFlow.value = AdaptiveTrainingEngine.recommend(
                selectedFatigue = fatigue,
                energyLevel = energy,
                sleepHours = sleepHours,
                sorenessLevel = soreness,
                restingHrBpm = restingHr,
                baselineRestingHrBpm = profile?.restingHrBpm ?: 47,
                ranEarlierToday = ranEarlierToday,
                hasDiscomfort = hasDiscomfort,
                adaptiveTemplates = templates
            )
        }
    }

    fun confirmAdaptiveAdjustment(
        rec: AdaptiveRecommendation,
        energy: Int?,
        sleepHours: Double?,
        soreness: Int?,
        restingHr: Int?,
        ranEarlierToday: Boolean,
        discomfort: String
    ) {
        viewModelScope.launch {
            container.trainingRepository.applyAdaptiveRecommendation(
                sessionId = sessionId,
                recommendation = rec,
                energy = energy,
                sleepHours = sleepHours,
                soreness = soreness,
                restingHr = restingHr,
                ranEarlierToday = ranEarlierToday,
                discomfort = discomfort,
                weightIncrementKg = weightIncrementKg.value
            )
            messageFlow.value = "已应用自适应方案：${rec.title}（原计划模板不受影响）"
        }
    }

    fun updateSet(set: WorkoutSetEntity, wasCompletedBefore: Boolean = false) {
        viewModelScope.launch {
            container.trainingRepository.upsertSet(set)
            if (!wasCompletedBefore && set.isCompleted) {
                startRestTimer(set.restSeconds)
                val remaining = sets.value.count {
                    it.exerciseId == set.exerciseId && it.id != set.id && !it.isCompleted && !it.isSkipped
                }
                val suggestion = AdaptiveTrainingEngine.suggestNextSet(
                    completedSet = set,
                    remainingSetsCount = remaining,
                    hasDiscomfort = false,
                    weightIncrementKg = weightIncrementKg.value
                )
                if (suggestion.shouldAlert) {
                    interSetFlow.value = set.exerciseId to suggestion
                }
            }
        }
    }

    fun reportExerciseDiscomfort(exerciseId: String, referenceSet: WorkoutSetEntity) {
        val suggestion = AdaptiveTrainingEngine.suggestNextSet(
            completedSet = referenceSet,
            remainingSetsCount = 1,
            hasDiscomfort = true,
            weightIncrementKg = weightIncrementKg.value
        )
        interSetFlow.value = exerciseId to suggestion
    }

    fun applyInterSetSuggestion() {
        val pair = interSetFlow.value ?: return
        val (exerciseId, sug) = pair
        interSetFlow.value = null
        viewModelScope.launch {
            if (sug.shouldStopExercise) {
                container.trainingRepository.skipExerciseInSession(sessionId, exerciseId)
                messageFlow.value = "已根据不适提示跳过该动作剩余组数"
            } else {
                container.trainingRepository.applyInterSetAdjustment(
                    sessionId = sessionId,
                    exerciseId = exerciseId,
                    newWeightKg = sug.suggestedNextWeightKg,
                    newReps = sug.suggestedNextReps,
                    newRestSec = sug.suggestedRestSeconds
                )
                sug.suggestedRestSeconds?.let { startRestTimer(it) }
                messageFlow.value = "已应用组间动态调整至剩余组"
            }
        }
    }

    fun dismissInterSetSuggestion() {
        interSetFlow.value = null
    }

    fun reorderExercise(exerciseId: String, moveUp: Boolean) {
        viewModelScope.launch {
            container.trainingRepository.reorderExerciseInSession(sessionId, exerciseId, moveUp)
        }
    }

    fun deleteSet(setId: String) {
        viewModelScope.launch {
            container.trainingRepository.deleteSet(setId)
        }
    }

    fun addSet(exercise: ExerciseEntity, copyFrom: WorkoutSetEntity? = null) {
        viewModelScope.launch {
            container.trainingRepository.addSetForExercise(sessionId, exercise, copyFrom)
        }
    }

    fun autoFillLastWeight(set: WorkoutSetEntity) {
        viewModelScope.launch {
            val last = container.trainingRepository.getLastCompletedWeightForExercise(set.exerciseId)
            if (last != null) {
                container.trainingRepository.upsertSet(set.copy(actualWeightKg = last))
                messageFlow.value = "已自动填充上次重量：${last}kg"
            } else {
                messageFlow.value = "暂无该动作的历史完成记录"
            }
        }
    }

    fun replaceExercise(oldExerciseId: String, newExercise: ExerciseEntity) {
        viewModelScope.launch {
            container.trainingRepository.replaceExerciseInSession(sessionId, oldExerciseId, newExercise)
            messageFlow.value = "已临时替换为：${newExercise.nameZh}"
        }
    }

    fun skipExercise(exerciseId: String) {
        viewModelScope.launch {
            container.trainingRepository.skipExerciseInSession(sessionId, exerciseId)
            messageFlow.value = "已跳过该动作未完成组"
        }
    }

    fun togglePause() {
        viewModelScope.launch {
            container.trainingRepository.togglePauseSession(sessionId)
        }
    }

    fun finishWorkout(notes: String, onFinished: () -> Unit) {
        viewModelScope.launch {
            container.trainingRepository.finishSession(sessionId, notes)
            onFinished()
        }
    }

    fun discardWorkout(onDiscarded: () -> Unit) {
        viewModelScope.launch {
            container.trainingRepository.discardSession(sessionId)
            onDiscarded()
        }
    }

    fun clearMessage() {
        messageFlow.value = null
    }

    class Factory(
        private val container: AppContainer,
        private val sessionId: String
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ActiveWorkoutViewModel(container, sessionId) as T
    }
}
