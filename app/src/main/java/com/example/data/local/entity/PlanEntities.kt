package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(tableName = "plan_templates")
data class PlanTemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val defaultWeeks: Int?, // null = indefinite
    val category: String, // FAT_LOSS, MUSCLE_GAIN, MAINTENANCE, RACE_PREP, STRENGTH, RECOVERY, CUSTOM
    val weeklyRunDays: Int,
    val weeklyStrengthDays: Int,
    val defaultTargetKcal: Int,
    val defaultProteinG: Int,
    val defaultCarbsG: Int,
    val defaultFatG: Int,
    val weeklyScheduleJson: String, // JSON definition of weekday -> templates
    val isSystemDefault: Boolean = false,
    val isArchived: Boolean = false,
    val version: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "programs")
data class ProgramEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val goalType: String, // PhaseType name
    val status: String = "ACTIVE", // ACTIVE, PAUSED, COMPLETED, ARCHIVED
    val startDateIso: String,
    val endDateIso: String? = null, // null = indefinite program
    val plannedWeeks: Int? = null, // null = indefinite
    val isIndefinite: Boolean = false,
    val isCyclic: Boolean = false,
    val cycleLengthDays: Int = 7,
    val sourceTemplateId: String? = null,
    val startWeightKg: Double? = null,
    val referenceTargetWeightMinKg: Double? = null,
    val referenceTargetWeightMaxKg: Double? = null,
    val weeklyLossTargetMinKg: Double? = null,
    val weeklyLossTargetMaxKg: Double? = null,
    val version: Int = 1,
    val isArchived: Boolean = false,
    val dataSource: String = "USER_MANUAL",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "program_phases",
    foreignKeys = [
        ForeignKey(
            entity = ProgramEntity::class,
            parentColumns = ["id"],
            childColumns = ["programId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("programId")]
)
data class ProgramPhaseEntity(
    @PrimaryKey val id: String,
    val programId: String,
    val name: String,
    val phaseType: String, // ADAPTATION, STEADY_CUT, DELOAD, CONTINUED_CUT, EVALUATION, MAINTENANCE, etc.
    val orderIndex: Int,
    val startWeek: Int,
    val endWeek: Int?, // null for indefinite phase
    val weeklyMileageMinKm: Double? = null,
    val weeklyMileageMaxKm: Double? = null,
    val strengthVolumeFactor: Double = 1.0, // e.g., 0.7 for deload
    val targetCaloriesKcal: Int? = null,
    val targetProteinG: Int? = null,
    val targetCarbsG: Int? = null,
    val targetFatG: Int? = null,
    val coreObjective: String = "",
    val isDeload: Boolean = false,
    val isCanceled: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "workout_templates")
data class WorkoutTemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String, // STRENGTH, RUNNING, REST
    val description: String = "",
    val runType: String? = null,
    val plannedDistanceKm: Double? = null,
    val targetPaceMinSec: Int? = null,
    val targetPaceMaxSec: Int? = null,
    val targetHrMin: Int? = null,
    val targetHrMax: Int? = null,
    val isSystemDefault: Boolean = false,
    val isArchived: Boolean = false,
    val version: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "scheduled_workouts",
    indices = [Index("programId"), Index("scheduledDateIso"), Index("phaseId")]
)
data class ScheduledWorkoutEntity(
    @PrimaryKey val id: String,
    val programId: String? = null,
    val phaseId: String? = null,
    val weekNumber: Int = 1,
    val scheduledDateIso: String,
    val title: String,
    val category: String, // STRENGTH, RUNNING, REST
    val workoutTemplateId: String? = null,
    val runType: String? = null,
    val plannedDistanceKm: Double? = null,
    val targetPaceMinSec: Int? = null,
    val targetPaceMaxSec: Int? = null,
    val targetHrMin: Int? = null,
    val targetHrMax: Int? = null,
    val status: String = "PLANNED", // PLANNED, IN_PROGRESS, COMPLETED, SKIPPED, CANCELED, MADE_UP
    val completedSessionId: String? = null,
    val notes: String = "",
    val orderInDay: Int = 0,
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "plan_revisions",
    indices = [Index("programId")]
)
data class PlanRevisionEntity(
    @PrimaryKey val id: String,
    val programId: String? = null,
    val actionType: String, // CREATE, EXTEND, SHORTEN, PAUSE, RESUME, SWITCH_PHASE, MOVE_WORKOUT, SWAP_DAYS, DELOAD_ADJUST, END_EARLY
    val summary: String,
    val detailsJson: String = "{}",
    val effectiveDateIso: String,
    val createdAt: Long = System.currentTimeMillis()
)
