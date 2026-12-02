package com.example.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.entity.AdjustmentSuggestionEntity
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.data.local.entity.UserProfileEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.domain.analytics.BodyOsAnalyticsEngine
import com.example.domain.engine.DateUtils
import com.example.domain.model.FatigueLevel
import com.example.domain.model.MacroSummary
import com.example.domain.model.NutritionRuleScope
import com.example.domain.model.ProgramProgressInfo
import com.example.domain.model.ResolvedNutritionTarget
import com.example.domain.model.SuggestionStatus
import com.example.domain.model.TodayModuleKey
import com.example.domain.model.TrainingDayType
import com.example.domain.model.WorkoutCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TodayUiState(
    val todayIso: String = DateUtils.todayIso(),
    val selectedDateIso: String = DateUtils.todayIso(),
    val isReady: Boolean = false,
    val needsOnboarding: Boolean = false,
    val isSubmittingOnboarding: Boolean = false,
    val profile: UserProfileEntity? = null,
    val programProgress: ProgramProgressInfo? = null,
    val todayTarget: ResolvedNutritionTarget? = null,
    val consumedMacros: MacroSummary = MacroSummary(0.0, 0.0, 0.0, 0.0, 0.0),
    val todayScheduledWorkouts: List<ScheduledWorkoutEntity> = emptyList(),
    val todayRuns: List<RunningSessionEntity> = emptyList(),
    val activeUnfinishedSession: WorkoutSessionEntity? = null,
    val todayMeasurement: BodyMeasurementEntity? = null,
    val latestMeasurement: BodyMeasurementEntity? = null,
    val movingAvg7dWeightKg: Double? = null,
    val movingAvg7dDeltaKg: Double? = null,
    val todayRecovery: RecoveryLogEntity? = null,
    val pendingSuggestion: AdjustmentSuggestionEntity? = null,
    val moduleOrder: List<TodayModuleKey> = TodayModuleKey.entries,
    val hiddenModules: Set<TodayModuleKey> = emptySet(),
    val statusBannerMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(private val container: AppContainer) : ViewModel() {

    private val todayIso = DateUtils.todayIso()
    private val selectedDateFlow = MutableStateFlow(todayIso)
    private val resolvedTargetFlow = MutableStateFlow<ResolvedNutritionTarget?>(null)
    private val statusMessageFlow = MutableStateFlow<String?>(null)
    private val initializedFlow = MutableStateFlow(false)
    private val submittingOnboardingFlow = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.seeder.ensureBaseDataSeeded(todayIso)
                container.database.planDao().getActiveProgramOnce()?.let { active ->
                    if (active.isIndefinite) {
                        container.planEngine.ensureIndefiniteWindowPopulated(active.id, todayIso)
                    }
                }
            }
            refreshTargetForSelectedDate()
            initializedFlow.value = true
        }
    }

    private val programProgressFlow = combine(
        selectedDateFlow,
        container.database.planDao().observeActiveProgram(),
        container.database.planDao().observePrograms()
    ) { dateIso, active, _ ->
        if (active == null) null
        else {
            val phases = container.database.planDao().getPhasesForProgramOnce(active.id)
            container.planEngine.computeProgress(active, phases, dateIso)
        }
    }

    private val nutritionPartFlow = selectedDateFlow.flatMapLatest { dateIso ->
        combine(
            container.nutritionRepository.observeFoodLogsForDate(dateIso),
            resolvedTargetFlow,
            container.database.nutritionDao().observeDailyTarget(dateIso)
        ) { logs, resolved, snapshot ->
            val macros = logs.toMacroSummary()
            val effectiveTarget = resolved?.takeIf { it.dateIso == dateIso } ?: snapshot?.let {
                ResolvedNutritionTarget(
                    dateIso = it.dateIso,
                    targetCaloriesKcal = it.targetCaloriesKcal,
                    targetProteinG = it.targetProteinG,
                    targetCarbsG = it.targetCarbsG,
                    targetFatG = it.targetFatG,
                    sourceScope = runCatching { NutritionRuleScope.valueOf(it.resolvedScope) }
                        .getOrDefault(NutritionRuleScope.GLOBAL_DEFAULT),
                    ruleLabel = it.resolvedRuleLabel,
                    trainingDayType = runCatching { TrainingDayType.valueOf(it.trainingDayType) }
                        .getOrDefault(TrainingDayType.SINGLE_SESSION),
                    isLockedHistory = it.isLocked
                )
            }
            macros to effectiveTarget
        }
    }

    private val trainingPartFlow = selectedDateFlow.flatMapLatest { dateIso ->
        combine(
            container.trainingRepository.observeScheduledForDate(dateIso),
            container.trainingRepository.activeSession,
            container.database.runningDao().observeRunsForDate(dateIso)
        ) { scheduled, activeSession, runs ->
            Triple(scheduled, activeSession, runs)
        }
    }

    private val bodyPartFlow = selectedDateFlow.flatMapLatest { dateIso ->
        combine(
            container.metricsRepository.profile,
            container.metricsRepository.observeMeasurementForDate(dateIso),
            container.metricsRepository.allMeasurements,
            container.metricsRepository.observeRecoveryForDate(dateIso),
            container.metricsRepository.suggestions
        ) { profile, dateBm, allBm, recovery, suggestions ->
            val bodyAnalytics = BodyOsAnalyticsEngine.analyzeBodyMetrics(allBm, dateIso)
            val pending = suggestions.firstOrNull {
                it.status == SuggestionStatus.PENDING.name && !it.isInsufficientData
            }
            BodyPart(
                profile = profile,
                todayBm = dateBm,
                latestBm = allBm.firstOrNull(),
                ma7d = bodyAnalytics.movingAvg7dLatestKg,
                ma7dDelta = bodyAnalytics.movingAvg7dDeltaKg,
                recovery = recovery,
                pendingSuggestion = pending
            )
        }
    }

    val uiState: StateFlow<TodayUiState> = combine(
        initializedFlow,
        submittingOnboardingFlow,
        selectedDateFlow,
        container.metricsRepository.settings,
        programProgressFlow,
        nutritionPartFlow,
        trainingPartFlow,
        bodyPartFlow,
        statusMessageFlow
    ) { values ->
        val ready = values[0] as Boolean
        val submitting = values[1] as Boolean
        val selectedDate = values[2] as String
        val settings = values[3] as AppSettingsEntity?
        val progress = values[4] as ProgramProgressInfo?
        @Suppress("UNCHECKED_CAST")
        val nutPair = values[5] as Pair<MacroSummary, ResolvedNutritionTarget?>
        @Suppress("UNCHECKED_CAST")
        val trainTriple = values[6] as Triple<List<ScheduledWorkoutEntity>, WorkoutSessionEntity?, List<RunningSessionEntity>>
        val bodyPart = values[7] as BodyPart
        val msg = values[8] as String?

        val parsedOrder = parseModuleOrder(settings?.todayModuleOrderCsv)
        val parsedHidden = parseHiddenModules(settings?.hiddenTodayModulesCsv)

        TodayUiState(
            todayIso = todayIso,
            selectedDateIso = selectedDate,
            isReady = ready,
            needsOnboarding = ready && (settings?.onboardingCompleted != true),
            isSubmittingOnboarding = submitting,
            profile = bodyPart.profile,
            programProgress = progress,
            todayTarget = nutPair.second,
            consumedMacros = nutPair.first,
            todayScheduledWorkouts = trainTriple.first,
            todayRuns = trainTriple.third,
            activeUnfinishedSession = trainTriple.second,
            todayMeasurement = bodyPart.todayBm,
            latestMeasurement = bodyPart.latestBm,
            movingAvg7dWeightKg = bodyPart.ma7d,
            movingAvg7dDeltaKg = bodyPart.ma7dDelta,
            todayRecovery = bodyPart.recovery,
            pendingSuggestion = bodyPart.pendingSuggestion,
            moduleOrder = parsedOrder,
            hiddenModules = parsedHidden,
            statusBannerMessage = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TodayUiState())

    fun shiftSelectedDate(deltaDays: Int) {
        val next = DateUtils.plusDays(selectedDateFlow.value, deltaDays)
        selectedDateFlow.value = next
        refreshTargetForSelectedDate()
    }

    fun jumpToToday() {
        selectedDateFlow.value = todayIso
        refreshTargetForSelectedDate()
    }

    fun refreshTodayTarget() = refreshTargetForSelectedDate()

    private fun refreshTargetForSelectedDate() {
        val dateIso = selectedDateFlow.value
        viewModelScope.launch {
            resolvedTargetFlow.value = withContext(Dispatchers.IO) {
                container.nutritionRepository.resolveAndSyncTargetForDate(dateIso, todayIso)
            }
        }
    }

    fun confirmOnboarding(startWith12WeekPlan: Boolean, startDateIso: String) {
        if (submittingOnboardingFlow.value) return
        viewModelScope.launch {
            submittingOnboardingFlow.value = true
            try {
                val cleanDate = startDateIso.trim().takeIf { DateUtils.isValidIso(it) } ?: todayIso
                withContext(Dispatchers.IO) {
                    container.seeder.completeOnboarding(startWith12WeekPlan, cleanDate)
                }
                refreshTargetForSelectedDate()
                statusMessageFlow.value = if (startWith12WeekPlan) {
                    "已创建 12 周减脂初始计划（起始日 $cleanDate）"
                } else {
                    "已进入无计划自由记录模式，可随时在「我的」中新建计划"
                }
            } catch (e: Exception) {
                statusMessageFlow.value = "初始化失败：${e.message ?: "请重试"}"
            } finally {
                submittingOnboardingFlow.value = false
            }
        }
    }

    fun quickLogWeight(weightKg: Double, waistCm: Double?, restingHr: Int?, sleepHours: Double?) {
        val dateIso = selectedDateFlow.value
        viewModelScope.launch {
            container.metricsRepository.logBodyMeasurement(
                BodyMeasurementEntity(
                    id = "bm_$dateIso",
                    dateIso = dateIso,
                    weightKg = weightKg,
                    waistCm = waistCm,
                    restingHrBpm = restingHr,
                    sleepHours = sleepHours
                )
            )
            statusMessageFlow.value = "已保存 $dateIso 身体指标（${weightKg}kg）"
        }
    }

    fun quickLogRecovery(fatigue: FatigueLevel, sleepHours: Double?, soreness: Int?, notes: String) {
        val dateIso = selectedDateFlow.value
        viewModelScope.launch {
            container.metricsRepository.logRecovery(
                RecoveryLogEntity(
                    id = "rec_$dateIso",
                    dateIso = dateIso,
                    fatigueLevel = fatigue.name,
                    sleepHours = sleepHours,
                    muscleSoreness = soreness,
                    notes = notes
                )
            )
            statusMessageFlow.value = "已更新 $dateIso 恢复状态：${fatigue.labelZh}"
        }
    }

    fun addQuickAdHocWorkout(title: String, category: WorkoutCategory, distanceKm: Double?) {
        val dateIso = selectedDateFlow.value
        viewModelScope.launch {
            container.planEngine.addAdHocWorkout(
                dateIso = dateIso,
                title = title,
                category = category,
                plannedDistanceKm = distanceKm
            )
            statusMessageFlow.value = "已向 $dateIso 添加临时任务：$title"
        }
    }

    fun acceptPendingSuggestion(suggestion: AdjustmentSuggestionEntity) {
        viewModelScope.launch {
            container.metricsRepository.decideSuggestion(suggestion, accept = true, todayIso = todayIso)
            refreshTargetForSelectedDate()
            statusMessageFlow.value = "已采纳建议并更新未来生效目标"
        }
    }

    fun rejectPendingSuggestion(suggestion: AdjustmentSuggestionEntity) {
        viewModelScope.launch {
            container.metricsRepository.decideSuggestion(suggestion, accept = false, todayIso = todayIso)
            statusMessageFlow.value = "已暂不采纳该建议，维持当前目标"
        }
    }

    fun moveTodayModule(key: TodayModuleKey, moveUp: Boolean) {
        viewModelScope.launch {
            val currentSettings = container.database.profileDao().getSettingsOnce() ?: AppSettingsEntity()
            val list = parseModuleOrder(currentSettings.todayModuleOrderCsv).toMutableList()
            val idx = list.indexOf(key)
            val targetIdx = if (moveUp) idx - 1 else idx + 1
            if (idx >= 0 && targetIdx in list.indices) {
                list.removeAt(idx)
                list.add(targetIdx, key)
                container.metricsRepository.saveSettings(
                    currentSettings.copy(todayModuleOrderCsv = list.joinToString(",") { it.name })
                )
            }
        }
    }

    fun toggleTodayModuleHidden(key: TodayModuleKey) {
        viewModelScope.launch {
            val currentSettings = container.database.profileDao().getSettingsOnce() ?: AppSettingsEntity()
            val hidden = parseHiddenModules(currentSettings.hiddenTodayModulesCsv).toMutableSet()
            if (key in hidden) hidden.remove(key) else hidden.add(key)
            container.metricsRepository.saveSettings(
                currentSettings.copy(hiddenTodayModulesCsv = hidden.joinToString(",") { it.name })
            )
        }
    }

    fun resetTodayLayout() {
        viewModelScope.launch {
            val currentSettings = container.database.profileDao().getSettingsOnce() ?: AppSettingsEntity()
            container.metricsRepository.saveSettings(
                currentSettings.copy(
                    todayModuleOrderCsv = TodayModuleKey.entries.joinToString(",") { it.name },
                    hiddenTodayModulesCsv = ""
                )
            )
            statusMessageFlow.value = "已恢复默认今日页模块排序"
        }
    }

    fun startScheduledStrengthWorkout(workout: ScheduledWorkoutEntity, onStarted: (String) -> Unit) {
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

    fun startFreeStrengthWorkout(onStarted: (String) -> Unit) {
        viewModelScope.launch {
            val session = container.trainingRepository.startStrengthSession(
                dateIso = selectedDateFlow.value,
                title = "自由力量训练"
            )
            onStarted(session.id)
        }
    }

    fun switchToMaintenanceAfterCompletion() {
        viewModelScope.launch {
            container.planEngine.switchToIndefiniteProgram(startDateIso = todayIso)
            refreshTargetForSelectedDate()
            statusMessageFlow.value = "已切换至无限期体重维持阶段"
        }
    }

    fun clearBanner() {
        statusMessageFlow.value = null
    }

    private fun parseModuleOrder(csv: String?): List<TodayModuleKey> {
        val parsed = csv.orEmpty()
            .split(",")
            .mapNotNull { token -> runCatching { TodayModuleKey.valueOf(token.trim()) }.getOrNull() }
            .distinct()
        val missing = TodayModuleKey.entries.filter { it !in parsed }
        return parsed + missing
    }

    private fun parseHiddenModules(csv: String?): Set<TodayModuleKey> =
        csv.orEmpty()
            .split(",")
            .mapNotNull { token -> runCatching { TodayModuleKey.valueOf(token.trim()) }.getOrNull() }
            .toSet()

    private fun List<FoodLogEntity>.toMacroSummary(): MacroSummary = MacroSummary(
        caloriesKcal = sumOf { it.snapshotCaloriesKcal },
        proteinG = sumOf { it.snapshotProteinG },
        carbsG = sumOf { it.snapshotCarbsG },
        fatG = sumOf { it.snapshotFatG },
        fiberG = sumOf { it.snapshotFiberG ?: 0.0 }
    )

    private data class BodyPart(
        val profile: UserProfileEntity?,
        val todayBm: BodyMeasurementEntity?,
        val latestBm: BodyMeasurementEntity?,
        val ma7d: Double?,
        val ma7dDelta: Double?,
        val recovery: RecoveryLogEntity?,
        val pendingSuggestion: AdjustmentSuggestionEntity?
    )

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = TodayViewModel(container) as T
    }
}
