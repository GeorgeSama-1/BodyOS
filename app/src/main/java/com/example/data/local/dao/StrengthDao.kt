package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.local.entity.AdaptiveExerciseTemplateEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.ExercisePrescriptionEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.data.local.entity.WorkoutSetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StrengthDao {
    // Exercises
    @Query("SELECT * FROM exercises WHERE isArchived = 0 ORDER BY category ASC, nameZh ASC")
    fun observeExercises(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises WHERE id = :id LIMIT 1")
    suspend fun getExerciseById(id: String): ExerciseEntity?

    @Query("SELECT * FROM exercises")
    suspend fun getAllExercises(): List<ExerciseEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExerciseIfAbsent(exercise: ExerciseEntity): Long

    @Upsert
    suspend fun upsertExercise(exercise: ExerciseEntity)

    // Exercise Prescriptions (linked to WorkoutTemplate — NEVER overwritten by actual workout logs)
    @Query("SELECT * FROM exercise_prescriptions WHERE workoutTemplateId = :templateId ORDER BY orderIndex ASC")
    fun observePrescriptionsForTemplate(templateId: String): Flow<List<ExercisePrescriptionEntity>>

    @Query("SELECT * FROM exercise_prescriptions WHERE workoutTemplateId = :templateId ORDER BY orderIndex ASC")
    suspend fun getPrescriptionsForTemplateOnce(templateId: String): List<ExercisePrescriptionEntity>

    @Query("SELECT * FROM exercise_prescriptions")
    suspend fun getAllPrescriptions(): List<ExercisePrescriptionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPrescriptionIfAbsent(prescription: ExercisePrescriptionEntity): Long

    @Upsert
    suspend fun upsertPrescription(prescription: ExercisePrescriptionEntity)

    @Query("DELETE FROM exercise_prescriptions WHERE id = :id")
    suspend fun deletePrescription(id: String)

    // Workout Sessions
    @Query("SELECT * FROM workout_sessions WHERE isArchived = 0 ORDER BY dateIso DESC, startedAt DESC")
    fun observeAllSessions(): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_sessions WHERE status IN ('IN_PROGRESS', 'PAUSED') AND isArchived = 0 ORDER BY updatedAt DESC LIMIT 1")
    fun observeActiveSession(): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_sessions WHERE status IN ('IN_PROGRESS', 'PAUSED') AND isArchived = 0 ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getActiveSessionOnce(): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_sessions WHERE id = :id LIMIT 1")
    fun observeSessionById(id: String): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_sessions WHERE id = :id LIMIT 1")
    suspend fun getSessionByIdOnce(id: String): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_sessions WHERE dateIso BETWEEN :startIso AND :endIso AND status = 'COMPLETED' AND isArchived = 0 ORDER BY dateIso ASC")
    fun observeCompletedSessionsInRange(startIso: String, endIso: String): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_sessions")
    suspend fun getAllSessions(): List<WorkoutSessionEntity>

    @Upsert
    suspend fun upsertSession(session: WorkoutSessionEntity)

    // Workout Sets
    @Query("SELECT * FROM workout_sets WHERE sessionId = :sessionId ORDER BY exerciseOrder ASC, setOrder ASC")
    fun observeSetsForSession(sessionId: String): Flow<List<WorkoutSetEntity>>

    @Query("SELECT * FROM workout_sets WHERE sessionId = :sessionId ORDER BY exerciseOrder ASC, setOrder ASC")
    suspend fun getSetsForSessionOnce(sessionId: String): List<WorkoutSetEntity>

    @Query("""
        SELECT ws.* FROM workout_sets ws
        INNER JOIN workout_sessions s ON ws.sessionId = s.id
        WHERE ws.exerciseId = :exerciseId AND ws.isCompleted = 1 AND s.status = 'COMPLETED'
        ORDER BY s.dateIso DESC, ws.setOrder ASC
        LIMIT 50
    """)
    suspend fun getRecentCompletedSetsForExercise(exerciseId: String): List<WorkoutSetEntity>

    @Query("""
        SELECT ws.* FROM workout_sets ws
        INNER JOIN workout_sessions s ON ws.sessionId = s.id
        WHERE ws.isCompleted = 1 AND s.status = 'COMPLETED' AND s.dateIso BETWEEN :startIso AND :endIso
        ORDER BY s.dateIso ASC
    """)
    fun observeCompletedSetsInRange(startIso: String, endIso: String): Flow<List<WorkoutSetEntity>>

    @Query("SELECT * FROM workout_sets")
    suspend fun getAllSets(): List<WorkoutSetEntity>

    @Upsert
    suspend fun upsertSet(set: WorkoutSetEntity)

    @Upsert
    suspend fun upsertSets(sets: List<WorkoutSetEntity>)

    @Query("DELETE FROM workout_sets WHERE id = :setId")
    suspend fun deleteSet(setId: String)

    @Query("""
        SELECT ws.* FROM workout_sets ws
        INNER JOIN workout_sessions s ON ws.sessionId = s.id
        WHERE ws.isCompleted = 1 AND s.status = 'COMPLETED' AND s.dateIso BETWEEN :startIso AND :endIso
        ORDER BY s.dateIso ASC
    """)
    suspend fun getCompletedSetsInRangeOnce(startIso: String, endIso: String): List<WorkoutSetEntity>

    @Query("SELECT * FROM workout_sessions WHERE dateIso BETWEEN :startIso AND :endIso AND status = 'COMPLETED' AND isArchived = 0 ORDER BY dateIso ASC")
    suspend fun getCompletedSessionsInRangeOnce(startIso: String, endIso: String): List<WorkoutSessionEntity>

    // Configurable per-exercise adaptive templates
    @Query("SELECT * FROM adaptive_exercise_templates WHERE isActive = 1 ORDER BY exerciseId ASC, orderIndex ASC")
    fun observeAdaptiveTemplates(): Flow<List<AdaptiveExerciseTemplateEntity>>

    @Query("SELECT * FROM adaptive_exercise_templates WHERE exerciseId = :exerciseId AND fatigueLevel = :fatigueLevel AND isActive = 1 ORDER BY orderIndex ASC")
    suspend fun getAdaptiveTemplatesForExerciseOnce(exerciseId: String, fatigueLevel: String): List<AdaptiveExerciseTemplateEntity>

    @Query("SELECT * FROM adaptive_exercise_templates WHERE isActive = 1 ORDER BY exerciseId ASC, orderIndex ASC")
    suspend fun getAllActiveAdaptiveTemplatesOnce(): List<AdaptiveExerciseTemplateEntity>

    @Query("SELECT * FROM adaptive_exercise_templates")
    suspend fun getAllAdaptiveTemplates(): List<AdaptiveExerciseTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAdaptiveTemplateIfAbsent(template: AdaptiveExerciseTemplateEntity): Long

    @Upsert
    suspend fun upsertAdaptiveTemplate(template: AdaptiveExerciseTemplateEntity)

    @Query("DELETE FROM adaptive_exercise_templates WHERE id = :id")
    suspend fun deleteAdaptiveTemplate(id: String)
}
