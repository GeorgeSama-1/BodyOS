package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.local.entity.PlanRevisionEntity
import com.example.data.local.entity.PlanTemplateEntity
import com.example.data.local.entity.ProgramEntity
import com.example.data.local.entity.ProgramPhaseEntity
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.data.local.entity.WorkoutTemplateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlanDao {
    // Programs
    @Query("SELECT * FROM programs WHERE isArchived = 0 ORDER BY createdAt DESC")
    fun observePrograms(): Flow<List<ProgramEntity>>

    @Query("SELECT * FROM programs WHERE status = 'ACTIVE' AND isArchived = 0 LIMIT 1")
    fun observeActiveProgram(): Flow<ProgramEntity?>

    @Query("SELECT * FROM programs WHERE status = 'ACTIVE' AND isArchived = 0 LIMIT 1")
    suspend fun getActiveProgramOnce(): ProgramEntity?

    @Query("SELECT * FROM programs WHERE id = :id LIMIT 1")
    suspend fun getProgramById(id: String): ProgramEntity?

    @Query("SELECT * FROM programs")
    suspend fun getAllPrograms(): List<ProgramEntity>

    @Upsert
    suspend fun upsertProgram(program: ProgramEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertProgramIfAbsent(program: ProgramEntity): Long

    // Phases
    @Query("SELECT * FROM program_phases WHERE programId = :programId ORDER BY orderIndex ASC")
    fun observePhasesForProgram(programId: String): Flow<List<ProgramPhaseEntity>>

    @Query("SELECT * FROM program_phases WHERE programId = :programId ORDER BY orderIndex ASC")
    suspend fun getPhasesForProgramOnce(programId: String): List<ProgramPhaseEntity>

    @Query("SELECT * FROM program_phases")
    suspend fun getAllPhases(): List<ProgramPhaseEntity>

    @Upsert
    suspend fun upsertPhases(phases: List<ProgramPhaseEntity>)

    @Upsert
    suspend fun upsertPhase(phase: ProgramPhaseEntity)

    @Query("DELETE FROM program_phases WHERE id = :phaseId")
    suspend fun deletePhase(phaseId: String)

    // Plan Templates
    @Query("SELECT * FROM plan_templates WHERE isArchived = 0 ORDER BY isSystemDefault DESC, createdAt DESC")
    fun observePlanTemplates(): Flow<List<PlanTemplateEntity>>

    @Query("SELECT * FROM plan_templates")
    suspend fun getAllPlanTemplates(): List<PlanTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlanTemplateIfAbsent(template: PlanTemplateEntity): Long

    @Upsert
    suspend fun upsertPlanTemplate(template: PlanTemplateEntity)

    // Workout Templates
    @Query("SELECT * FROM workout_templates WHERE isArchived = 0 ORDER BY category ASC, name ASC")
    fun observeWorkoutTemplates(): Flow<List<WorkoutTemplateEntity>>

    @Query("SELECT * FROM workout_templates WHERE id = :id LIMIT 1")
    suspend fun getWorkoutTemplateById(id: String): WorkoutTemplateEntity?

    @Query("SELECT * FROM workout_templates")
    suspend fun getAllWorkoutTemplates(): List<WorkoutTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWorkoutTemplateIfAbsent(template: WorkoutTemplateEntity): Long

    @Upsert
    suspend fun upsertWorkoutTemplate(template: WorkoutTemplateEntity)

    // Scheduled Workouts
    @Query("SELECT * FROM scheduled_workouts WHERE scheduledDateIso = :dateIso AND isArchived = 0 ORDER BY orderInDay ASC")
    fun observeScheduledForDate(dateIso: String): Flow<List<ScheduledWorkoutEntity>>

    @Query("SELECT * FROM scheduled_workouts WHERE scheduledDateIso = :dateIso AND isArchived = 0 ORDER BY orderInDay ASC")
    suspend fun getScheduledForDateOnce(dateIso: String): List<ScheduledWorkoutEntity>

    @Query("SELECT * FROM scheduled_workouts WHERE scheduledDateIso BETWEEN :startIso AND :endIso AND isArchived = 0 ORDER BY scheduledDateIso ASC, orderInDay ASC")
    fun observeScheduledInRange(startIso: String, endIso: String): Flow<List<ScheduledWorkoutEntity>>

    @Query("SELECT * FROM scheduled_workouts WHERE programId = :programId AND isArchived = 0 ORDER BY scheduledDateIso ASC, orderInDay ASC")
    suspend fun getScheduledForProgramOnce(programId: String): List<ScheduledWorkoutEntity>

    @Query("SELECT * FROM scheduled_workouts WHERE id = :id LIMIT 1")
    suspend fun getScheduledWorkoutById(id: String): ScheduledWorkoutEntity?

    @Query("SELECT * FROM scheduled_workouts")
    suspend fun getAllScheduledWorkouts(): List<ScheduledWorkoutEntity>

    @Upsert
    suspend fun upsertScheduledWorkouts(workouts: List<ScheduledWorkoutEntity>)

    @Upsert
    suspend fun upsertScheduledWorkout(workout: ScheduledWorkoutEntity)

    @Query("DELETE FROM scheduled_workouts WHERE programId = :programId AND scheduledDateIso >= :fromDateIso AND status = 'PLANNED'")
    suspend fun deleteFuturePlannedWorkouts(programId: String, fromDateIso: String)

    // Plan Revisions
    @Query("SELECT * FROM plan_revisions ORDER BY createdAt DESC LIMIT 100")
    fun observeRevisions(): Flow<List<PlanRevisionEntity>>

    @Query("SELECT * FROM plan_revisions WHERE programId = :programId ORDER BY createdAt DESC")
    fun observeRevisionsForProgram(programId: String): Flow<List<PlanRevisionEntity>>

    @Query("SELECT * FROM plan_revisions")
    suspend fun getAllRevisions(): List<PlanRevisionEntity>

    @Upsert
    suspend fun insertRevision(revision: PlanRevisionEntity)
}
