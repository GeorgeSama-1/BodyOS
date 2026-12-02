package com.example.domain.model

data class HrZoneBand(
    val zone: Int,
    val nameZh: String,
    val minBpm: Int,
    val maxBpm: Int,
    val purposeZh: String
)

data class RunPaceReference(
    val runType: RunType,
    val paceRangeText: String,
    val hrRangeText: String,
    val paceMinSec: Int,
    val paceMaxSec: Int,
    val hrMinBpm: Int,
    val hrMaxBpm: Int
)

data class ResolvedNutritionTarget(
    val dateIso: String,
    val targetCaloriesKcal: Int,
    val targetProteinG: Int,
    val targetCarbsG: Int,
    val targetFatG: Int,
    val sourceScope: NutritionRuleScope,
    val ruleLabel: String,
    val trainingDayType: TrainingDayType,
    val isLockedHistory: Boolean
)

data class MacroSummary(
    val caloriesKcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double
)

data class AdaptiveSetPlan(
    val label: String,
    val weightKg: Double?,
    val sets: Int,
    val repsMin: Int,
    val repsMax: Int
)

data class AdaptiveRecommendation(
    val fatigueLevel: FatigueLevel,
    val title: String,
    val rationale: String,
    val isRestSuggested: Boolean,
    val benchPressPlan: List<AdaptiveSetPlan>,
    val generalWeightScale: Double,
    val generalSetScale: Double,
    val recoveryWarning: String? = null
)

data class WorkoutEvaluationSummary(
    val effectiveWorkingSets: Int,
    val bestEstimated1RmKg: Double?,
    val avgRpe: Double?,
    val avgRir: Double?,
    val qualityLabel: String,
    val coachingNote: String,
    val completionTag: SessionCompletionTag = SessionCompletionTag.PLANNED_COMPLETED
)

data class InterSetSuggestion(
    val shouldAlert: Boolean,
    val title: String,
    val message: String,
    val suggestedNextWeightKg: Double? = null,
    val suggestedNextReps: Int? = null,
    val suggestedRestSeconds: Int? = null,
    val shouldStopExercise: Boolean = false
)

data class ExerciseHistoryBest(
    val lastSessionText: String?,
    val lastWeightKg: Double?,
    val bestWeightKg: Double?,
    val bestReps: Int?,
    val bestEstimated1RmKg: Double?
)

data class MacroCalculationResult(
    val caloriesKcal: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val warning: String? = null
)

data class MoveConflictInfo(
    val targetDateIso: String,
    val existingWorkouts: List<String>,
    val hasConflict: Boolean
)

data class ProgramProgressInfo(
    val programId: String,
    val programName: String,
    val status: ProgramStatus,
    val isIndefinite: Boolean,
    val currentDayNumber: Int,
    val currentWeekNumber: Int,
    val totalPlannedWeeks: Int?,
    val currentPhaseName: String,
    val currentPhaseObjective: String,
    val isCompletedTimeframe: Boolean,
    val progressFraction: Float?
)

data class WeightTrendPoint(
    val dateIso: String,
    val weightKg: Double,
    val movingAvg7dKg: Double
)

data class MuscleSetVolume(
    val muscleGroup: String,
    val workingSets: Int
)

data class ExerciseStrengthPoint(
    val dateIso: String,
    val exerciseId: String,
    val exerciseName: String,
    val topWeightKg: Double,
    val estimated1RmKg: Double
)
