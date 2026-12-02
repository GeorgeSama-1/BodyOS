package com.example.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.backup.BackupPreviewInfo
import com.example.data.local.entity.AdjustmentRuleEntity
import com.example.data.local.entity.AdjustmentSuggestionEntity
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.GoalEntity
import com.example.data.local.entity.PlanRevisionEntity
import com.example.data.local.entity.PlanTemplateEntity
import com.example.data.local.entity.ProgramEntity
import com.example.data.local.entity.ProgramPhaseEntity
import com.example.data.local.entity.UserProfileEntity
import com.example.domain.engine.DateUtils
import com.example.domain.model.DistanceUnit
import com.example.domain.model.PhaseType
import com.example.domain.model.ProgramStatus
import com.example.domain.model.ThemeMode
import com.example.domain.model.WeightUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PendingBackupRestore(
    val rawJson: String,
    val preview: BackupPreviewInfo
)

data class ProfileUiState(
    val profile: UserProfileEntity? = null,
    val settings: AppSettingsEntity = AppSettingsEntity(),
    val goals: List<GoalEntity> = emptyList(),
    val activeProgram: ProgramEntity? = null,
    val activePhases: List<ProgramPhaseEntity> = emptyList(),
    val allPrograms: List<ProgramEntity> = emptyList(),
    val planTemplates: List<PlanTemplateEntity> = emptyList(),
    val revisions: List<PlanRevisionEntity> = emptyList(),
    val recentMeasurements: List<BodyMeasurementEntity> = emptyList(),
    val adjustmentRule: AdjustmentRuleEntity? = null,
    val suggestionHistory: List<AdjustmentSuggestionEntity> = emptyList(),
    val pendingBackupRestore: PendingBackupRestore? = null,
    val lastExportPreview: String? = null,
    val lastExportKind: String? = null,
    val message: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModel(private val container: AppContainer) : ViewModel() {

    private val messageFlow = MutableStateFlow<String?>(null)
    private val exportPreviewFlow = MutableStateFlow<Pair<String, String>?>(null)
    private val pendingBackupFlow = MutableStateFlow<PendingBackupRestore?>(null)

    private val activeProgramPhasesFlow = container.database.planDao().observeActiveProgram()
        .flatMapLatest { prog ->
            if (prog == null) flowOf(null to emptyList())
            else container.database.planDao().observePhasesForProgram(prog.id).combine(flowOf(prog)) { phases, p ->
                p to phases
            }
        }

    private val plansFlow = combine(
        activeProgramPhasesFlow,
        container.database.planDao().observePrograms(),
        container.database.planDao().observePlanTemplates(),
        container.database.planDao().observeRevisions()
    ) { activePair, allProgs, templates, revisions ->
        PlansPart(activePair.first, activePair.second, allProgs, templates, revisions)
    }

    private val profilePartFlow = combine(
        container.metricsRepository.profile,
        container.metricsRepository.settings,
        container.metricsRepository.goals,
        container.metricsRepository.allMeasurements,
        container.metricsRepository.activeAdjustmentRule
    ) { profile, settings, goals, measurements, rule ->
        ProfilePart(profile, settings ?: AppSettingsEntity(), goals, measurements, rule)
    }

    private val extrasFlow = combine(
        container.metricsRepository.suggestions,
        pendingBackupFlow,
        exportPreviewFlow,
        messageFlow
    ) { suggestions, pendingBackup, exportPair, msg ->
        ExtrasPart(suggestions, pendingBackup, exportPair, msg)
    }

    val uiState: StateFlow<ProfileUiState> = combine(
        profilePartFlow,
        plansFlow,
        extrasFlow
    ) { prof, plans, extras ->
        ProfileUiState(
            profile = prof.profile,
            settings = prof.settings,
            goals = prof.goals,
            activeProgram = plans.activeProgram,
            activePhases = plans.activePhases,
            allPrograms = plans.allPrograms,
            planTemplates = plans.planTemplates,
            revisions = plans.revisions,
            recentMeasurements = prof.measurements.take(15),
            adjustmentRule = prof.rule,
            suggestionHistory = extras.suggestions.take(10),
            pendingBackupRestore = extras.pendingBackup,
            lastExportKind = extras.exportPair?.first,
            lastExportPreview = extras.exportPair?.second,
            message = extras.message
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProfileUiState())

    fun updateProfile(profile: UserProfileEntity) {
        viewModelScope.launch {
            container.metricsRepository.saveProfile(profile)
            if (profile.measuredMaxHrBpm != null && profile.restingHrBpm != null && profile.lactateThresholdHrBpm != null) {
                container.trainingRepository.recalculateHrModelsFromProfile(
                    maxHr = profile.measuredMaxHrBpm,
                    restingHr = profile.restingHrBpm,
                    lthr = profile.lactateThresholdHrBpm
                )
            }
            messageFlow.value = "已保存个人档案与运动基准"
        }
    }

    fun logDetailedMeasurement(
        dateIso: String,
        weightKg: Double?,
        waistCm: Double?,
        neckCm: Double?,
        chestCm: Double?,
        hipCm: Double?,
        thighCm: Double?,
        manualBodyFatPct: Double?,
        useNavyEstimate: Boolean,
        restingHr: Int?,
        sleepHours: Double?,
        dailySteps: Int?,
        localPhotoUri: String?,
        notes: String
    ) {
        viewModelScope.launch {
            val height = uiState.value.profile?.heightCm ?: 178.0
            val estimatedBf = if (useNavyEstimate && manualBodyFatPct == null && waistCm != null && neckCm != null) {
                container.metricsRepository.estimateBodyFatNavyMale(height, waistCm, neckCm)
            } else null

            val finalBf = manualBodyFatPct ?: estimatedBf
            val isEst = manualBodyFatPct == null && estimatedBf != null

            container.metricsRepository.logBodyMeasurement(
                BodyMeasurementEntity(
                    id = "bm_$dateIso",
                    dateIso = dateIso,
                    weightKg = weightKg,
                    waistCm = waistCm,
                    neckCm = neckCm,
                    chestCm = chestCm,
                    hipCm = hipCm,
                    thighCm = thighCm,
                    bodyFatPct = finalBf,
                    isBodyFatEstimated = isEst,
                    restingHrBpm = restingHr,
                    sleepHours = sleepHours,
                    dailySteps = dailySteps,
                    localPhotoUri = localPhotoUri,
                    notes = notes
                )
            )
            messageFlow.value = if (isEst) {
                "已保存身体指标（体脂率 %.1f%% 为围度粗略估算值）".format(finalBf)
            } else {
                "已保存 $dateIso 身体指标"
            }
        }
    }

    fun extendActiveProgram(additionalWeeks: Int) {
        val prog = uiState.value.activeProgram ?: return
        viewModelScope.launch {
            val updated = container.planEngine.extendProgram(prog.id, additionalWeeks)
            if (updated != null) {
                messageFlow.value = "已将计划延长至 ${updated.plannedWeeks} 周（历史记录完整保留）"
            }
        }
    }

    fun shortenActiveProgram(newTotalWeeks: Int) {
        val prog = uiState.value.activeProgram ?: return
        viewModelScope.launch {
            val updated = container.planEngine.shortenProgram(prog.id, newTotalWeeks)
            if (updated != null) {
                messageFlow.value = "已将计划调整为 ${updated.plannedWeeks} 周"
            }
        }
    }

    fun transitionToNewPhase(
        phaseType: PhaseType,
        name: String,
        plannedWeeks: Int?, // null = indefinite
        kcal: Int,
        proteinG: Int,
        carbsG: Int,
        fatG: Int
    ) {
        viewModelScope.launch {
            container.planEngine.transitionToNewPhaseProgram(
                startDateIso = DateUtils.todayIso(),
                name = name.ifBlank { "${phaseType.labelZh}计划" },
                phaseType = phaseType,
                plannedWeeks = plannedWeeks,
                targetKcal = kcal,
                targetProteinG = proteinG,
                targetCarbsG = carbsG,
                targetFatG = fatG
            )
            container.nutritionRepository.resolveAndSyncTargetForDate(DateUtils.todayIso())
            val durLabel = plannedWeeks?.let { "${it}周" } ?: "无限期循环"
            messageFlow.value = "已平滑切换至新阶段：${phaseType.labelZh}（$durLabel，历史数据完整保留）"
        }
    }

    fun createNew12WeekProgram(startDateIso: String = DateUtils.todayIso()) {
        viewModelScope.launch {
            container.planEngine.createDefault12WeekProgram(startDateIso = startDateIso)
            container.nutritionRepository.resolveAndSyncTargetForDate(DateUtils.todayIso())
            messageFlow.value = "已新建 12 周减脂计划"
        }
    }

    fun setProgramStatus(programId: String, status: ProgramStatus) {
        viewModelScope.launch {
            container.planEngine.setProgramStatus(programId, status)
            messageFlow.value = "计划状态已更新：${status.labelZh}"
        }
    }

    fun duplicateProgram(programId: String) {
        viewModelScope.launch {
            container.planEngine.duplicateProgram(programId, DateUtils.todayIso())
            messageFlow.value = "已复制该计划为副本"
        }
    }

    fun saveProgramAsTemplate(programId: String) {
        viewModelScope.launch {
            val tpl = container.planEngine.saveProgramAsTemplate(programId, "我的自定义计划模板")
            if (tpl != null) messageFlow.value = "已保存为计划模板：${tpl.name}"
        }
    }

    fun adjustDeloadWeek(phase: ProgramPhaseEntity, newWeek: Int?, cancel: Boolean) {
        viewModelScope.launch {
            container.planEngine.adjustDeloadPhase(phase.id, phase.programId, newWeek, cancel)
            messageFlow.value = if (cancel) "已取消减量周" else "已将减量周调整至第 $newWeek 周"
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            container.metricsRepository.saveSettings(uiState.value.settings.copy(themeMode = mode.name))
        }
    }

    fun setWeightUnit(unit: WeightUnit) {
        viewModelScope.launch {
            container.metricsRepository.saveSettings(uiState.value.settings.copy(weightUnit = unit.name))
        }
    }

    fun setDistanceUnit(unit: DistanceUnit) {
        viewModelScope.launch {
            container.metricsRepository.saveSettings(uiState.value.settings.copy(distanceUnit = unit.name))
        }
    }

    fun setAdaptivePromptEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.metricsRepository.saveSettings(uiState.value.settings.copy(adaptivePromptBeforeWorkout = enabled))
        }
    }

    fun updateAdvancedSettings(
        weekStartDay: Int,
        weightIncrementKg: Double,
        secondaryMuscleWeight: Double,
        minCaloriesFloorKcal: Int,
        minDaysBetweenAdjustments: Int
    ) {
        viewModelScope.launch {
            container.metricsRepository.saveSettings(
                uiState.value.settings.copy(
                    weekStartDayOfWeek = weekStartDay.coerceIn(1, 7),
                    weightIncrementKg = weightIncrementKg.coerceIn(0.5, 10.0),
                    secondaryMuscleWeight = secondaryMuscleWeight.coerceIn(0.0, 1.0)
                )
            )
            val curRule = uiState.value.adjustmentRule ?: AdjustmentRuleEntity()
            container.metricsRepository.saveAdjustmentRule(
                curRule.copy(
                    minCaloriesFloorKcal = minCaloriesFloorKcal.coerceIn(1200, 3500),
                    minDaysBetweenAdjustments = minDaysBetweenAdjustments.coerceIn(3, 60)
                )
            )
            messageFlow.value = "已保存高级参数与动态调整规则阈值"
        }
    }

    fun decideSuggestion(suggestion: AdjustmentSuggestionEntity, accept: Boolean, customKcal: Int? = null) {
        viewModelScope.launch {
            container.metricsRepository.decideSuggestion(suggestion, accept, customKcalOverride = customKcal)
            messageFlow.value = if (accept) "已采纳建议并更新未来营养目标" else "已拒绝该条建议"
        }
    }

    fun revokeSuggestion(suggestion: AdjustmentSuggestionEntity) {
        viewModelScope.launch {
            container.metricsRepository.revokeSuggestion(suggestion)
            messageFlow.value = "已撤销该条采纳并恢复原目标（${suggestion.currentValueKcal} kcal）"
        }
    }

    fun generateBackupJson(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val json = container.backupExportManager.exportFullJson()
            exportPreviewFlow.value = "JSON 完整备份" to json
            onReady(json)
            messageFlow.value = "已生成完整 JSON 离线备份（v2 全 29 表）"
        }
    }

    fun requestBackupPreview(rawJson: String) {
        viewModelScope.launch {
            val res = container.backupExportManager.previewBackup(rawJson)
            res.onSuccess { preview ->
                pendingBackupFlow.value = PendingBackupRestore(rawJson, preview)
            }.onFailure { err ->
                messageFlow.value = "备份校验失败：${err.message}"
            }
        }
    }

    fun dismissBackupPreview() {
        pendingBackupFlow.value = null
    }

    fun confirmBackupRestore(overwriteExisting: Boolean) {
        val pending = pendingBackupFlow.value ?: return
        pendingBackupFlow.value = null
        viewModelScope.launch {
            val result = container.backupExportManager.importFullJson(pending.rawJson, overwriteExisting)
            result.onSuccess { summary ->
                messageFlow.value = "恢复成功：${summary.message}"
            }.onFailure { err ->
                messageFlow.value = "恢复失败（已自动回滚）：${err.message}"
            }
        }
    }

    fun generateCsv(kind: String, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val csv = when (kind) {
                "training" -> container.backupExportManager.exportTrainingCsv()
                "nutrition" -> container.backupExportManager.exportNutritionCsv()
                else -> container.backupExportManager.exportBodyMetricsCsv()
            }
            val label = when (kind) {
                "training" -> "训练记录 CSV"
                "nutrition" -> "饮食记录 CSV"
                else -> "身体指标 CSV"
            }
            exportPreviewFlow.value = label to csv
            onReady(csv)
            messageFlow.value = "已导出 $label"
        }
    }

    fun clearMessage() {
        messageFlow.value = null
    }

    private data class PlansPart(
        val activeProgram: ProgramEntity?,
        val activePhases: List<ProgramPhaseEntity>,
        val allPrograms: List<ProgramEntity>,
        val planTemplates: List<PlanTemplateEntity>,
        val revisions: List<PlanRevisionEntity>
    )

    private data class ProfilePart(
        val profile: UserProfileEntity?,
        val settings: AppSettingsEntity,
        val goals: List<GoalEntity>,
        val measurements: List<BodyMeasurementEntity>,
        val rule: AdjustmentRuleEntity?
    )

    private data class ExtrasPart(
        val suggestions: List<AdjustmentSuggestionEntity>,
        val pendingBackup: PendingBackupRestore?,
        val exportPair: Pair<String, String>?,
        val message: String?
    )

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ProfileViewModel(container) as T
    }
}
