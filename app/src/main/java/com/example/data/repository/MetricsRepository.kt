package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.BodyOsDatabase
import com.example.data.local.dao.BodyRecoveryDao
import com.example.data.local.dao.NutritionDao
import com.example.data.local.dao.PlanDao
import com.example.data.local.dao.ProfileDao
import com.example.data.local.entity.AdjustmentRuleEntity
import com.example.data.local.entity.AdjustmentSuggestionEntity
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.UserProfileEntity
import com.example.data.local.entity.WeeklyReportEntity
import com.example.domain.engine.DateUtils
import com.example.domain.engine.DynamicAdjustmentEngine
import com.example.domain.model.NutritionRuleScope
import com.example.domain.model.PhaseType
import com.example.domain.model.SuggestionStatus
import kotlinx.coroutines.flow.Flow
import kotlin.math.log10

class MetricsRepository(
    private val bodyRecoveryDao: BodyRecoveryDao,
    private val profileDao: ProfileDao,
    private val nutritionDao: NutritionDao,
    private val nutritionRepository: NutritionRepository,
    private val planDao: PlanDao? = null,
    private val database: BodyOsDatabase? = null
) {
    val profile: Flow<UserProfileEntity?> = profileDao.observeProfile()
    val settings: Flow<AppSettingsEntity?> = profileDao.observeSettings()
    val goals = profileDao.observeActiveGoals()
    val allMeasurements: Flow<List<BodyMeasurementEntity>> = bodyRecoveryDao.observeAllMeasurements()
    val allRecoveryLogs: Flow<List<RecoveryLogEntity>> = bodyRecoveryDao.observeAllRecoveryLogs()
    val activeAdjustmentRule: Flow<AdjustmentRuleEntity?> = bodyRecoveryDao.observeActiveRule()
    val suggestions: Flow<List<AdjustmentSuggestionEntity>> = bodyRecoveryDao.observeSuggestions()
    val weeklyReports: Flow<List<WeeklyReportEntity>> = bodyRecoveryDao.observeWeeklyReports()

    fun observeMeasurementForDate(dateIso: String) = bodyRecoveryDao.observeMeasurementForDate(dateIso)
    fun observeRecoveryForDate(dateIso: String) = bodyRecoveryDao.observeRecoveryForDate(dateIso)
    fun observeMeasurementsInRange(startIso: String, endIso: String) =
        bodyRecoveryDao.observeMeasurementsInRange(startIso, endIso)
    fun observeRecoveryInRange(startIso: String, endIso: String) =
        bodyRecoveryDao.observeRecoveryInRange(startIso, endIso)

    suspend fun saveProfile(profile: UserProfileEntity) {
        profileDao.upsertProfile(profile.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun saveSettings(settings: AppSettingsEntity) {
        profileDao.upsertSettings(settings.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun logBodyMeasurement(measurement: BodyMeasurementEntity) {
        val existing = bodyRecoveryDao.getMeasurementForDateOnce(measurement.dateIso)
        val merged = if (existing != null && measurement.id == existing.id) {
            measurement.copy(updatedAt = System.currentTimeMillis())
        } else if (existing != null) {
            existing.copy(
                weightKg = measurement.weightKg ?: existing.weightKg,
                waistCm = measurement.waistCm ?: existing.waistCm,
                neckCm = measurement.neckCm ?: existing.neckCm,
                chestCm = measurement.chestCm ?: existing.chestCm,
                hipCm = measurement.hipCm ?: existing.hipCm,
                thighCm = measurement.thighCm ?: existing.thighCm,
                bodyFatPct = measurement.bodyFatPct ?: existing.bodyFatPct,
                isBodyFatEstimated = if (measurement.bodyFatPct != null) measurement.isBodyFatEstimated else existing.isBodyFatEstimated,
                restingHrBpm = measurement.restingHrBpm ?: existing.restingHrBpm,
                sleepHours = measurement.sleepHours ?: existing.sleepHours,
                sleepQuality = measurement.sleepQuality ?: existing.sleepQuality,
                subjectiveFatigue = measurement.subjectiveFatigue ?: existing.subjectiveFatigue,
                dailySteps = measurement.dailySteps ?: existing.dailySteps,
                localPhotoUri = measurement.localPhotoUri ?: existing.localPhotoUri,
                customMetricsJson = if (measurement.customMetricsJson != "{}") measurement.customMetricsJson else existing.customMetricsJson,
                notes = measurement.notes.ifBlank { existing.notes },
                updatedAt = System.currentTimeMillis()
            )
        } else {
            measurement
        }
        bodyRecoveryDao.upsertMeasurement(merged)

        merged.weightKg?.let { latestWeight ->
            profileDao.getProfileOnce()?.let { prof ->
                profileDao.upsertProfile(prof.copy(currentWeightKg = latestWeight, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    /**
     * US Navy rough body fat estimation formula (marked strictly as isBodyFatEstimated = true).
     */
    fun estimateBodyFatNavyMale(heightCm: Double, waistCm: Double, neckCm: Double): Double? {
        if (waistCm <= neckCm || heightCm <= 0.0) return null
        val bf = 495.0 / (1.0324 - 0.19077 * log10(waistCm - neckCm) + 0.15456 * log10(heightCm)) - 450.0
        return bf.coerceIn(3.0, 55.0)
    }

    suspend fun logRecovery(log: RecoveryLogEntity) {
        bodyRecoveryDao.upsertRecoveryLog(log.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun saveAdjustmentRule(rule: AdjustmentRuleEntity) {
        bodyRecoveryDao.upsertRule(rule.copy(updatedAt = System.currentTimeMillis()))
    }

    /**
     * Generates a phase-aware dynamic calorie adjustment suggestion based on configurable rules and real local history.
     * Excludes incomplete food logging days via DailyNutritionMetaEntity.
     * Never modifies the user's target until the user explicitly taps Accept.
     */
    suspend fun runDynamicAdjustmentEvaluation(
        todayIso: String = DateUtils.todayIso(),
        strengthChangePct: Double? = null
    ): AdjustmentSuggestionEntity {
        val rule = bodyRecoveryDao.getActiveRuleOnce() ?: AdjustmentRuleEntity()
        val resolvedToday = nutritionRepository.resolveAndSyncTargetForDate(todayIso, todayIso)
        val startIso = DateUtils.plusDays(todayIso, -(rule.minDaysRequired + 7))
        val measurements = bodyRecoveryDao.getMeasurementsInRangeOnce(startIso, todayIso)
        val foodLogs = nutritionDao.getFoodLogsInRangeOnce(startIso, todayIso)
        val dailyMetas = nutritionDao.getDailyMetaInRangeOnce(startIso, todayIso)
        val recoveryLogs = bodyRecoveryDao.getRecoveryInRangeOnce(startIso, todayIso)

        val activeProgram = planDao?.getActiveProgramOnce()
        val activePhaseType = activeProgram?.goalType?.let {
            runCatching { PhaseType.valueOf(it) }.getOrNull()
        } ?: PhaseType.FAT_LOSS

        val lastAccepted = bodyRecoveryDao.getAllSuggestions()
            .filter {
                (it.status == SuggestionStatus.ACCEPTED.name || it.status == SuggestionStatus.ACCEPTED_MODIFIED.name) &&
                    it.suggestedDeltaKcal != 0
            }
            .maxByOrNull { it.generatedDateIso }
            ?.generatedDateIso

        val suggestion = DynamicAdjustmentEngine.evaluate(
            todayIso = todayIso,
            currentTargetKcal = resolvedToday.targetCaloriesKcal,
            rule = rule,
            measurements = measurements,
            foodLogs = foodLogs,
            recoveryLogs = recoveryLogs,
            strengthChangePct = strengthChangePct,
            dailyMetas = dailyMetas,
            activePhaseType = activePhaseType,
            currentProteinG = resolvedToday.targetProteinG,
            currentCarbsG = resolvedToday.targetCarbsG,
            currentFatG = resolvedToday.targetFatG,
            lastAcceptedSuggestionDateIso = lastAccepted
        )
        bodyRecoveryDao.upsertSuggestion(suggestion)
        return suggestion
    }

    /**
     * Atomically records the user's decision (ACCEPTED, ACCEPTED_MODIFIED, or REJECTED) and updates
     * future nutrition targets only (never overwriting past target snapshots).
     */
    suspend fun decideSuggestion(
        suggestion: AdjustmentSuggestionEntity,
        accept: Boolean,
        customKcalOverride: Int? = null,
        customProteinG: Int? = null,
        customCarbsG: Int? = null,
        customFatG: Int? = null,
        todayIso: String = DateUtils.todayIso()
    ) {
        val block: suspend () -> Unit = {
            val isModified = accept && customKcalOverride != null && customKcalOverride != suggestion.suggestedValueKcal
            val status = when {
                !accept -> SuggestionStatus.REJECTED.name
                isModified -> SuggestionStatus.ACCEPTED_MODIFIED.name
                else -> SuggestionStatus.ACCEPTED.name
            }
            val finalKcal = customKcalOverride ?: suggestion.suggestedValueKcal
            val finalDelta = finalKcal - suggestion.currentValueKcal

            bodyRecoveryDao.upsertSuggestion(
                suggestion.copy(
                    status = status,
                    suggestedValueKcal = finalKcal,
                    suggestedDeltaKcal = finalDelta,
                    suggestedProteinG = customProteinG ?: suggestion.suggestedProteinG,
                    suggestedCarbsG = customCarbsG ?: suggestion.suggestedCarbsG,
                    suggestedFatG = customFatG ?: suggestion.suggestedFatG,
                    decidedAt = System.currentTimeMillis()
                )
            )

            if (accept && !suggestion.isInsufficientData && finalDelta != 0) {
                val label = if (isModified) {
                    "采纳并微调建议（${if (finalDelta > 0) "+" else ""}$finalDelta kcal）"
                } else {
                    "采纳动态调整建议（${if (finalDelta > 0) "+" else ""}$finalDelta kcal）"
                }
                applyCalorieShiftEffectiveFrom(
                    deltaKcal = finalDelta,
                    todayIso = todayIso,
                    label = label,
                    customProteinG = customProteinG,
                    customCarbsG = customCarbsG,
                    customFatG = customFatG
                )
            }
        }
        if (database != null) {
            database.withTransaction { block() }
        } else {
            block()
        }
    }

    /**
     * Revokes a previously accepted suggestion and restores the prior calorie target effective from today.
     */
    suspend fun revokeSuggestion(
        suggestion: AdjustmentSuggestionEntity,
        todayIso: String = DateUtils.todayIso()
    ) {
        val block: suspend () -> Unit = {
            bodyRecoveryDao.upsertSuggestion(
                suggestion.copy(
                    status = SuggestionStatus.REVOKED.name,
                    decidedAt = System.currentTimeMillis()
                )
            )
            if (suggestion.suggestedDeltaKcal != 0) {
                applyCalorieShiftEffectiveFrom(
                    deltaKcal = -suggestion.suggestedDeltaKcal,
                    todayIso = todayIso,
                    label = "撤销调整建议（恢复至 ${suggestion.currentValueKcal} kcal）"
                )
            }
        }
        if (database != null) {
            database.withTransaction { block() }
        } else {
            block()
        }
    }

    private suspend fun applyCalorieShiftEffectiveFrom(
        deltaKcal: Int,
        todayIso: String,
        label: String,
        customProteinG: Int? = null,
        customCarbsG: Int? = null,
        customFatG: Int? = null
    ) {
        val allActiveRules = nutritionDao.getAllTargetRules()
            .filter { it.isActive && it.effectiveFromDateIso <= todayIso }
            .sortedByDescending { it.effectiveFromDateIso }

        // Shift GLOBAL_DEFAULT effective from todayIso
        val globalRule = allActiveRules.firstOrNull {
            it.scope == NutritionRuleScope.GLOBAL_DEFAULT.name && it.scopeKey == "DEFAULT"
        }
        val baseGlobalKcal = globalRule?.targetCaloriesKcal ?: 2700
        val baseGlobalP = globalRule?.targetProteinG ?: 170
        val baseGlobalC = globalRule?.targetCarbsG ?: 335
        val baseGlobalF = globalRule?.targetFatG ?: 75
        nutritionRepository.saveTargetRuleEffectiveFrom(
            scope = NutritionRuleScope.GLOBAL_DEFAULT,
            scopeKey = "DEFAULT",
            label = label,
            caloriesKcal = (baseGlobalKcal + deltaKcal).coerceAtLeast(1200),
            proteinG = customProteinG ?: baseGlobalP,
            carbsG = customCarbsG ?: (baseGlobalC + deltaKcal / 4).coerceAtLeast(100),
            fatG = customFatG ?: baseGlobalF,
            effectiveFromDateIso = todayIso
        )

        // Also shift each active TRAINING_DAY_TYPE rule so carb-cycling days reflect the accepted adjustment
        val trainingDayKeys = allActiveRules
            .filter { it.scope == NutritionRuleScope.TRAINING_DAY_TYPE.name }
            .map { it.scopeKey }
            .distinct()
        for (key in trainingDayKeys) {
            val latest = allActiveRules.first {
                it.scope == NutritionRuleScope.TRAINING_DAY_TYPE.name && it.scopeKey == key
            }
            nutritionRepository.saveTargetRuleEffectiveFrom(
                scope = NutritionRuleScope.TRAINING_DAY_TYPE,
                scopeKey = key,
                label = "${latest.label.substringBefore("（")}（已同步调整）",
                caloriesKcal = (latest.targetCaloriesKcal + deltaKcal).coerceAtLeast(1200),
                proteinG = customProteinG ?: latest.targetProteinG,
                carbsG = customCarbsG ?: (latest.targetCarbsG + deltaKcal / 4).coerceAtLeast(100),
                fatG = customFatG ?: latest.targetFatG,
                effectiveFromDateIso = todayIso
            )
        }
    }
}
