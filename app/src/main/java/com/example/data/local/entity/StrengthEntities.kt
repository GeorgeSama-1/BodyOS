package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(tableName = "exercises")
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val nameZh: String,
    val nameEn: String = "",
    val category: String, // 推类, 拉类, 下肢, 核心, 孤立
    val primaryMuscle: String,
    val secondaryMuscles: String = "",
    val equipmentType: String, // 杠铃, 哑铃, 器械, 绳索, 自重
    val weightMeasureType: String, // BARBELL_TOTAL, DUMBBELL_SINGLE, MACHINE_STACK, BODYWEIGHT, BODYWEIGHT_PLUS
    val instructions: String = "",
    val userNotes: String = "",
    val baselineSummary: String? = null, // Nullable when unknown (e.g. Squat/Leg Press)
    val baselineWeightKg: Double? = null,
    val baselineSets: Int? = null,
    val baselineReps: Int? = null,
    val isCustom: Boolean = false,
    val isArchived: Boolean = false,
    val dataSource: String = "SEED_DEFAULT",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "exercise_prescriptions",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutTemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutTemplateId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("workoutTemplateId"), Index("exerciseId")]
)
data class ExercisePrescriptionEntity(
    @PrimaryKey val id: String,
    val workoutTemplateId: String,
    val exerciseId: String,
    val orderIndex: Int,
    val label: String = "", // e.g., "顶组", "退阶组"
    val plannedSets: Int,
    val plannedRepsMin: Int,
    val plannedRepsMax: Int,
    val plannedWeightKg: Double? = null, // null when TBD (e.g. lower body initial)
    val restSeconds: Int = 120,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "workout_sessions",
    indices = [Index("scheduledWorkoutId"), Index("dateIso"), Index("status")]
)
data class WorkoutSessionEntity(
    @PrimaryKey val id: String,
    val scheduledWorkoutId: String? = null, // null for free-form workouts without active plan
    val workoutTemplateId: String? = null,
    val programId: String? = null,
    val title: String,
    val dateIso: String,
    val status: String = "IN_PROGRESS", // IN_PROGRESS, PAUSED, COMPLETED, DISCARDED
    val fatigueLevel: String? = null, // GOOD, NORMAL, FATIGUED, SEVERE
    val preWorkoutEnergy: Int? = null, // 1..5
    val preWorkoutSleepHours: Double? = null,
    val preWorkoutSoreness: Int? = null, // 1..5
    val preWorkoutRestingHr: Int? = null,
    val ranEarlierToday: Boolean = false,
    val discomfortNotes: String = "",
    val adaptiveStrategyApplied: String? = null,
    val startedAt: Long = System.currentTimeMillis(),
    val pausedElapsedSec: Int = 0,
    val durationSec: Int = 0,
    val finishedAt: Long? = null,
    val notes: String = "",
    val completionTag: String = "PLANNED_COMPLETED", // PLANNED_COMPLETED, ADAPTIVE_COMPLETED, PARTIAL_COMPLETED, RECOVERY_SESSION, ENDED_EARLY
    val adjustmentReason: String = "",
    val adjustedAt: Long? = null,
    val isArchived: Boolean = false,
    val dataSource: String = "USER_MANUAL",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "workout_sets",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId"), Index("exerciseId")]
)
data class WorkoutSetEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val exerciseId: String,
    val exerciseNameSnapshot: String,
    val weightMeasureTypeSnapshot: String,
    val exerciseOrder: Int,
    val setOrder: Int,
    val plannedWeightKg: Double? = null,
    val actualWeightKg: Double? = null,
    val plannedRepsMin: Int? = null,
    val plannedRepsMax: Int? = null,
    val actualReps: Int? = null,
    val rir: Double? = null,
    val rpe: Double? = null,
    val restSeconds: Int = 120,
    val isWarmup: Boolean = false,
    val isWorkingSet: Boolean = true,
    val isCompleted: Boolean = false,
    val isSkipped: Boolean = false,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Configurable per-exercise adaptive templates by FatigueLevel.
 * Replaces hardcoded bench-press-only logic so ANY exercise can define state-based prescriptions.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "adaptive_exercise_templates",
    indices = [Index("exerciseId"), Index("fatigueLevel")]
)
data class AdaptiveExerciseTemplateEntity(
    @PrimaryKey val id: String,
    val exerciseId: String,
    val fatigueLevel: String, // GOOD, NORMAL, FATIGUED, SEVERE
    val planLabel: String,
    val weightKg: Double? = null, // explicit weight OR null to use relativeWeightScale
    val relativeWeightScale: Double? = null,
    val sets: Int,
    val repsMin: Int,
    val repsMax: Int,
    val targetRir: Double? = 2.0,
    val restSeconds: Int = 120,
    val orderIndex: Int = 1,
    val notes: String = "",
    val isActive: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)
