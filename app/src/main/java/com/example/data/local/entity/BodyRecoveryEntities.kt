package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "body_measurements",
    indices = [Index("dateIso")]
)
data class BodyMeasurementEntity(
    @PrimaryKey val id: String,
    val dateIso: String,
    val weightKg: Double? = null,
    val waistCm: Double? = null,
    val neckCm: Double? = null,
    val chestCm: Double? = null,
    val hipCm: Double? = null,
    val thighCm: Double? = null,
    val bodyFatPct: Double? = null,
    val isBodyFatEstimated: Boolean = false, // Strict distinction between measured vs estimated
    val restingHrBpm: Int? = null,
    val sleepHours: Double? = null,
    val sleepQuality: Int? = null, // 1..5
    val subjectiveFatigue: Int? = null, // 1..5
    val dailySteps: Int? = null,
    val localPhotoUri: String? = null, // Local-only photo URI, never uploaded
    val customMetricsJson: String = "{}", // User-defined custom body metric fields
    val notes: String = "",
    val dataSource: String = "USER_MANUAL",
    val externalRecordId: String? = null,
    val dedupKey: String? = null,
    val importedAt: Long? = null,
    val isUserModified: Boolean = false,
    val userModifiedFieldsCsv: String = "",
    val sourceAppName: String? = null,
    val sourceDeviceName: String? = null,
    val lastSyncedAt: Long? = null,
    val externalVersion: String? = null,
    val syncStatus: String = "LOCAL_ONLY",
    val importBatchId: String? = null,
    val originalFieldValuesJson: String = "{}",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "recovery_logs",
    indices = [Index("dateIso")]
)
data class RecoveryLogEntity(
    @PrimaryKey val id: String,
    val dateIso: String,
    val fatigueLevel: String = "GOOD", // GOOD, NORMAL, FATIGUED, SEVERE
    val energyLevel: Int? = null, // 1..5
    val sleepHours: Double? = null,
    val sleepQuality: Int? = null, // 1..5
    val muscleSoreness: Int? = null, // 1..5
    val restingHrBpm: Int? = null,
    val ranToday: Boolean = false,
    val discomfortOrPain: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "adjustment_rules")
data class AdjustmentRuleEntity(
    @PrimaryKey val id: String = "default_cut_rule",
    val name: String = "减脂期动态热量规则",
    val minDaysRequired: Int = 14,
    val minWeightEntriesRequired: Int = 6,
    val minFoodLogDaysRequired: Int = 10,
    val targetWeeklyLossMinKg: Double = 0.25,
    val targetWeeklyLossMaxKg: Double = 0.45,
    val rapidLossThresholdKgPerWeek: Double = 0.70,
    val waistDropToleranceCm: Double = 0.5,
    val decreaseStepMinKcal: Int = 100,
    val decreaseStepMaxKcal: Int = 150,
    val increaseStepKcal: Int = 150,
    val protectStrengthDropPct: Double = 5.0,
    val highFatigueDaysThreshold: Int = 4,
    val targetPhaseType: String = "FAT_LOSS",
    val minCaloriesFloorKcal: Int = 1600,
    val minDaysBetweenAdjustments: Int = 14,
    val ruleVersion: String = "v1.3",
    val isActive: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "adjustment_suggestions",
    indices = [Index("generatedDateIso"), Index("status")]
)
data class AdjustmentSuggestionEntity(
    @PrimaryKey val id: String,
    val ruleId: String,
    val generatedDateIso: String,
    val effectiveDateIso: String,
    val triggerCondition: String,
    val dataUsedSummary: String,
    val reason: String,
    val currentValueKcal: Int,
    val suggestedValueKcal: Int,
    val suggestedDeltaKcal: Int,
    val status: String = "PENDING", // PENDING, ACCEPTED, ACCEPTED_MODIFIED, REJECTED, EXPIRED, REVOKED
    val isInsufficientData: Boolean = false,
    val suggestionType: String = "CALORIE_ADJUSTMENT",
    val analysisWindowLabel: String = "",
    val dataCompletenessPct: Int = 0,
    val riskWarning: String = "",
    val ruleVersion: String = "v1.3",
    val suggestedProteinG: Int? = null,
    val suggestedCarbsG: Int? = null,
    val suggestedFatG: Int? = null,
    val decidedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Persisted weekly review snapshot with explicit distinction between original vs recalculated reports.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "weekly_reports",
    indices = [Index("weekStartIso")]
)
data class WeeklyReportEntity(
    @PrimaryKey val id: String,
    val weekStartIso: String,
    val weekEndIso: String,
    val isRecalculated: Boolean = false,
    val originalReportId: String? = null,
    val ruleVersion: String = "v1.3",
    val avgWeightKg: Double? = null,
    val prevAvgWeightKg: Double? = null,
    val weightDeltaKg: Double? = null,
    val waistDeltaCm: Double? = null,
    val avgDailyCalories: Double? = null,
    val avgDailyProteinG: Double? = null,
    val avgDailyCarbsG: Double? = null,
    val avgDailyFatG: Double? = null,
    val calorieTargetDiffAvg: Double? = null,
    val completeFoodDays: Int = 0,
    val totalRunKm: Double = 0.0,
    val runCount: Int = 0,
    val totalRunDurationSec: Int = 0,
    val strengthCount: Int = 0,
    val strengthWorkingSets: Int = 0,
    val adaptiveAdjustedSessions: Int = 0,
    val avgSleepHours: Double? = null,
    val avgRestingHr: Double? = null,
    val restDaysCount: Int = 0,
    val suggestionsJson: String = "[]",
    val summaryJson: String = "{}",
    val userReflectionNotes: String = "",
    val generatedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
