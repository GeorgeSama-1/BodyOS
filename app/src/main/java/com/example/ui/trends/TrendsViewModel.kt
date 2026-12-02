package com.example.ui.trends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.entity.AdjustmentRuleEntity
import com.example.data.local.entity.AdjustmentSuggestionEntity
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.DailyNutritionMetaEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.domain.analytics.AdvancedAnalyticsEngine
import com.example.domain.analytics.BodyMetricsAnalytics
import com.example.domain.analytics.BodyOsAnalyticsEngine
import com.example.domain.analytics.ExtendedCorrelationCard
import com.example.domain.analytics.CrossModuleCorrelation
import com.example.domain.analytics.CumulativeFatigueAlert
import com.example.domain.analytics.EnhancedStrengthAnalytics
import com.example.domain.analytics.ExercisePerformanceStats
import com.example.domain.analytics.MuscleGroupVolumeDetail
import com.example.domain.analytics.NutritionAnalytics
import com.example.domain.analytics.RunningAnalytics
import com.example.domain.analytics.RunningLoadAnalytics
import com.example.domain.analytics.TdeeEstimateResult
import com.example.domain.engine.DateUtils
import com.example.domain.model.TimeRangeFilter
import com.example.domain.model.WeightTrendPoint
import com.example.ui.components.ChartPoint
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TrendsUiState(
    val range: TimeRangeFilter = TimeRangeFilter.DAYS_30,
    val visibleCharts: Set<String> = setOf("weight", "waist", "calories", "protein", "strength", "running", "recovery"),
    val bodyAnalytics: BodyMetricsAnalytics? = null,
    val nutritionAnalytics: NutritionAnalytics? = null,
    val tdeeEstimate: TdeeEstimateResult? = null,
    val weightPoints: List<WeightTrendPoint> = emptyList(),
    val waistPoints: List<ChartPoint> = emptyList(),
    val calorieBars: List<Pair<String, Double>> = emptyList(),
    val proteinBars: List<Pair<String, Double>> = emptyList(),
    val benchStats: ExercisePerformanceStats? = null,
    val benchE1RmPoints: List<ChartPoint> = emptyList(),
    val muscleGroupVolumes: List<MuscleGroupVolumeDetail> = emptyList(),
    val secondaryMuscleWeight: Double = 0.5,
    val fatigueAlert: CumulativeFatigueAlert? = null,
    val runningAnalytics: RunningAnalytics? = null,
    val runningLoadAnalytics: RunningLoadAnalytics? = null,
    val enhancedStrengthAnalytics: EnhancedStrengthAnalytics? = null,
    val correlations: List<CrossModuleCorrelation> = emptyList(),
    val advancedCorrelations: List<ExtendedCorrelationCard> = emptyList(),
    val restingHrPoints: List<ChartPoint> = emptyList(),
    val sleepPoints: List<ChartPoint> = emptyList(),
    val targetKcalRef: Double = 2700.0,
    val targetProteinRef: Double = 170.0,
    val suggestions: List<AdjustmentSuggestionEntity> = emptyList(),
    val activeRule: AdjustmentRuleEntity? = null,
    val message: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class TrendsViewModel(private val container: AppContainer) : ViewModel() {

    private val rangeFlow = MutableStateFlow(TimeRangeFilter.DAYS_30)
    private val messageFlow = MutableStateFlow<String?>(null)

    private val rangedPrimaryFlow = rangeFlow.flatMapLatest { range ->
        val today = DateUtils.todayIso()
        val start = DateUtils.plusDays(today, -range.days)
        combine(
            container.metricsRepository.observeMeasurementsInRange(start, today),
            container.nutritionRepository.observeFoodLogsInRange(start, today),
            container.trainingRepository.observeRunsInRange(start, today),
            container.trainingRepository.observeCompletedSetsInRange(start, today),
            container.trainingRepository.allExercises
        ) { measurements, foodLogs, runs, sets, exercises ->
            RangedPrimary(range, start, today, measurements, foodLogs, runs, sets, exercises)
        }
    }

    private val rangedSecondaryFlow = rangeFlow.flatMapLatest { range ->
        val today = DateUtils.todayIso()
        val start = DateUtils.plusDays(today, -range.days)
        combine(
            container.trainingRepository.allSessions,
            container.metricsRepository.observeRecoveryInRange(start, today),
            container.trainingRepository.observeScheduledInRange(start, today),
            container.database.nutritionDao().observeDailyMetaInRange(start, today),
            container.metricsRepository.profile
        ) { sessions, recoveryLogs, scheduled, dailyMetas, profile ->
            RangedSecondary(
                sessions = sessions.filter { it.dateIso in start..today },
                recoveryLogs = recoveryLogs,
                scheduled = scheduled,
                dailyMetas = dailyMetas,
                currentWeightKg = profile?.currentWeightKg,
                restingHrBpm = profile?.restingHrBpm,
                maxHrBpm = profile?.measuredMaxHrBpm,
                isFemale = profile?.gender == "女性" || profile?.gender == "FEMALE"
            )
        }
    }

    private val metaConfigFlow = combine(
        container.metricsRepository.suggestions,
        container.metricsRepository.activeAdjustmentRule,
        container.metricsRepository.settings,
        container.database.planDao().observeActiveProgram(),
        messageFlow
    ) { suggestions, rule, settings, activeProg, msg ->
        MetaConfig(suggestions, rule, settings, activeProg?.referenceTargetWeightMinKg, activeProg?.referenceTargetWeightMaxKg, msg)
    }

    val uiState: StateFlow<TrendsUiState> = combine(
        rangedPrimaryFlow,
        rangedSecondaryFlow,
        metaConfigFlow
    ) { prim, sec, meta ->
        val visible = meta.settings?.visibleTrendChartsCsv
            ?.split(",")
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: setOf("weight", "waist", "calories", "protein", "strength", "running", "recovery")
        val secWeight = meta.settings?.secondaryMuscleWeight ?: 0.5

        val bodyStats = BodyOsAnalyticsEngine.analyzeBodyMetrics(
            measurements = prim.measurements,
            todayIso = prim.endIso,
            targetMinKg = meta.targetMinKg,
            targetMaxKg = meta.targetMaxKg
        )

        val nutritionStats = BodyOsAnalyticsEngine.analyzeNutrition(
            startIso = prim.startIso,
            endIso = prim.endIso,
            foodLogs = prim.foodLogs,
            dailyTargets = emptyList(),
            dailyMetas = sec.dailyMetas,
            scheduledWorkouts = sec.scheduled,
            measurements = prim.measurements
        )

        val waistPoints = prim.measurements.filter { it.waistCm != null }.map {
            ChartPoint(DateUtils.shortLabel(it.dateIso), it.waistCm!!)
        }
        val restingHrPoints = prim.measurements.filter { it.restingHrBpm != null }.map {
            ChartPoint(DateUtils.shortLabel(it.dateIso), it.restingHrBpm!!.toDouble())
        }
        val sleepPoints = prim.measurements.filter { it.sleepHours != null }.map {
            ChartPoint(DateUtils.shortLabel(it.dateIso), it.sleepHours!!)
        }

        val calorieBars = nutritionStats.dailyCalories.takeLast(7).map { (d, v) -> DateUtils.shortLabel(d) to v }
        val proteinBars = nutritionStats.dailyProtein.takeLast(7).map { (d, v) -> DateUtils.shortLabel(d) to v }

        val benchExercise = prim.exercises.firstOrNull { it.id == "ex_barbell_bench" }
            ?: prim.exercises.firstOrNull()
        val benchStats = benchExercise?.let { ex ->
            BodyOsAnalyticsEngine.analyzeExercisePerformance(
                exercise = ex,
                sessions = sec.sessions,
                sets = prim.sets,
                referenceBodyWeightKg = bodyStats.latestWeightKg ?: sec.currentWeightKg
            )
        }
        val benchPoints = benchStats?.trendPoints?.map { (d, score) ->
            ChartPoint(DateUtils.shortLabel(d), score)
        }.orEmpty()

        val muscleVolumes = BodyOsAnalyticsEngine.analyzeMuscleGroups(
            sets = prim.sets,
            exercises = prim.exercises,
            secondaryWeight = secWeight
        )

        val fatigueAlert = BodyOsAnalyticsEngine.detectCumulativeFatigue(
            sessions = sec.sessions,
            sets = prim.sets,
            recoveryLogs = sec.recoveryLogs
        )

        val runningStats = BodyOsAnalyticsEngine.analyzeRunning(prim.runs)
        val runningLoad = AdvancedAnalyticsEngine.analyzeRunningLoad(
            allRuns = prim.runs,
            runDetailsByRunId = emptyMap(),
            startIso = prim.startIso,
            endIso = prim.endIso,
            restingHrBpm = sec.restingHrBpm,
            maxHrBpm = sec.maxHrBpm,
            isFemale = sec.isFemale
        )
        val enhancedStrength = AdvancedAnalyticsEngine.analyzeEnhancedStrength(
            exerciseId = benchExercise?.id,
            sessions = sec.sessions,
            sets = prim.sets
        )
        val correlations = BodyOsAnalyticsEngine.analyzeCrossModuleCorrelations(
            measurements = prim.measurements,
            foodLogs = prim.foodLogs,
            runs = prim.runs,
            sessions = sec.sessions,
            sets = prim.sets,
            recoveryLogs = sec.recoveryLogs
        )
        val advCorrelations = AdvancedAnalyticsEngine.analyzeAll8Correlations(
            startIso = prim.startIso,
            endIso = prim.endIso,
            measurements = prim.measurements,
            foodLogs = prim.foodLogs,
            runs = prim.runs,
            sessions = sec.sessions,
            sets = prim.sets,
            exercises = prim.exercises,
            recoveryLogs = sec.recoveryLogs
        )

        TrendsUiState(
            range = prim.range,
            visibleCharts = visible,
            bodyAnalytics = bodyStats,
            nutritionAnalytics = nutritionStats,
            tdeeEstimate = nutritionStats.tdeeEstimate,
            weightPoints = bodyStats.trendPoints,
            waistPoints = waistPoints,
            calorieBars = calorieBars,
            proteinBars = proteinBars,
            benchStats = benchStats,
            benchE1RmPoints = benchPoints,
            muscleGroupVolumes = muscleVolumes,
            secondaryMuscleWeight = secWeight,
            fatigueAlert = fatigueAlert,
            runningAnalytics = runningStats,
            runningLoadAnalytics = runningLoad,
            enhancedStrengthAnalytics = enhancedStrength,
            correlations = correlations,
            advancedCorrelations = advCorrelations,
            restingHrPoints = restingHrPoints,
            sleepPoints = sleepPoints,
            suggestions = meta.suggestions,
            activeRule = meta.rule,
            message = meta.message
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TrendsUiState())

    fun selectRange(range: TimeRangeFilter) {
        rangeFlow.value = range
    }

    fun toggleChartVisibility(chartKey: String) {
        viewModelScope.launch {
            val current = uiState.value.visibleCharts.toMutableSet()
            if (chartKey in current && current.size > 1) current.remove(chartKey) else current.add(chartKey)
            val settings = container.database.profileDao().getSettingsOnce() ?: AppSettingsEntity()
            container.metricsRepository.saveSettings(settings.copy(visibleTrendChartsCsv = current.joinToString(",")))
        }
    }

    fun evaluateDynamicAdjustment() {
        viewModelScope.launch {
            val suggestion = container.metricsRepository.runDynamicAdjustmentEvaluation()
            messageFlow.value = if (suggestion.isInsufficientData) {
                "数据不足：${suggestion.reason}"
            } else {
                "已生成动态营养评估建议，请查阅并决定是否采纳"
            }
        }
    }

    fun decideSuggestion(suggestion: AdjustmentSuggestionEntity, accept: Boolean, customKcalOverride: Int? = null) {
        viewModelScope.launch {
            container.metricsRepository.decideSuggestion(
                suggestion = suggestion,
                accept = accept,
                customKcalOverride = customKcalOverride
            )
            messageFlow.value = when {
                !accept -> "已拒绝该条调整建议"
                customKcalOverride != null && customKcalOverride != suggestion.suggestedValueKcal ->
                    "已采纳并按自定义目标 $customKcalOverride kcal 更新自今日起的每日营养目标"
                else -> "已采纳建议并更新自今日起的每日营养目标（历史快照不受影响）"
            }
        }
    }

    fun revokeSuggestion(suggestion: AdjustmentSuggestionEntity) {
        viewModelScope.launch {
            container.metricsRepository.revokeSuggestion(suggestion)
            messageFlow.value = "已撤销该条建议并恢复调整前热量目标（${suggestion.currentValueKcal} kcal）"
        }
    }

    fun clearMessage() {
        messageFlow.value = null
    }

    private data class RangedPrimary(
        val range: TimeRangeFilter,
        val startIso: String,
        val endIso: String,
        val measurements: List<BodyMeasurementEntity>,
        val foodLogs: List<FoodLogEntity>,
        val runs: List<RunningSessionEntity>,
        val sets: List<WorkoutSetEntity>,
        val exercises: List<ExerciseEntity>
    )

    private data class RangedSecondary(
        val sessions: List<WorkoutSessionEntity>,
        val recoveryLogs: List<RecoveryLogEntity>,
        val scheduled: List<ScheduledWorkoutEntity>,
        val dailyMetas: List<DailyNutritionMetaEntity>,
        val currentWeightKg: Double?,
        val restingHrBpm: Int? = null,
        val maxHrBpm: Int? = null,
        val isFemale: Boolean = false
    )

    private data class MetaConfig(
        val suggestions: List<AdjustmentSuggestionEntity>,
        val rule: AdjustmentRuleEntity?,
        val settings: AppSettingsEntity?,
        val targetMinKg: Double?,
        val targetMaxKg: Double?,
        val message: String?
    )

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = TrendsViewModel(container) as T
    }
}
