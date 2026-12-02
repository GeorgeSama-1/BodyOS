package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.local.entity.AdjustmentRuleEntity
import com.example.data.local.entity.AdjustmentSuggestionEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.WeeklyReportEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BodyRecoveryDao {
    // Body Measurements
    @Query("SELECT * FROM body_measurements WHERE isArchived = 0 ORDER BY dateIso DESC, createdAt DESC")
    fun observeAllMeasurements(): Flow<List<BodyMeasurementEntity>>

    @Query("SELECT * FROM body_measurements WHERE dateIso = :dateIso AND isArchived = 0 LIMIT 1")
    fun observeMeasurementForDate(dateIso: String): Flow<BodyMeasurementEntity?>

    @Query("SELECT * FROM body_measurements WHERE dateIso = :dateIso AND isArchived = 0 LIMIT 1")
    suspend fun getMeasurementForDateOnce(dateIso: String): BodyMeasurementEntity?

    @Query("SELECT * FROM body_measurements WHERE dateIso BETWEEN :startIso AND :endIso AND isArchived = 0 ORDER BY dateIso ASC")
    fun observeMeasurementsInRange(startIso: String, endIso: String): Flow<List<BodyMeasurementEntity>>

    @Query("SELECT * FROM body_measurements WHERE dateIso BETWEEN :startIso AND :endIso AND isArchived = 0 ORDER BY dateIso ASC")
    suspend fun getMeasurementsInRangeOnce(startIso: String, endIso: String): List<BodyMeasurementEntity>

    @Query("SELECT * FROM body_measurements")
    suspend fun getAllMeasurements(): List<BodyMeasurementEntity>

    @Query("SELECT * FROM body_measurements WHERE id = :id LIMIT 1")
    suspend fun getMeasurementByIdOnce(id: String): BodyMeasurementEntity?

    @Upsert
    suspend fun upsertMeasurement(measurement: BodyMeasurementEntity)

    @Query("DELETE FROM body_measurements WHERE id = :id")
    suspend fun deleteMeasurement(id: String)

    // Recovery Logs
    @Query("SELECT * FROM recovery_logs ORDER BY dateIso DESC, createdAt DESC")
    fun observeAllRecoveryLogs(): Flow<List<RecoveryLogEntity>>

    @Query("SELECT * FROM recovery_logs WHERE dateIso = :dateIso ORDER BY createdAt DESC LIMIT 1")
    fun observeRecoveryForDate(dateIso: String): Flow<RecoveryLogEntity?>

    @Query("SELECT * FROM recovery_logs WHERE dateIso BETWEEN :startIso AND :endIso ORDER BY dateIso ASC")
    fun observeRecoveryInRange(startIso: String, endIso: String): Flow<List<RecoveryLogEntity>>

    @Query("SELECT * FROM recovery_logs WHERE dateIso BETWEEN :startIso AND :endIso ORDER BY dateIso ASC")
    suspend fun getRecoveryInRangeOnce(startIso: String, endIso: String): List<RecoveryLogEntity>

    @Query("SELECT * FROM recovery_logs")
    suspend fun getAllRecoveryLogs(): List<RecoveryLogEntity>

    @Upsert
    suspend fun upsertRecoveryLog(log: RecoveryLogEntity)

    // Adjustment Rules
    @Query("SELECT * FROM adjustment_rules WHERE isActive = 1 LIMIT 1")
    fun observeActiveRule(): Flow<AdjustmentRuleEntity?>

    @Query("SELECT * FROM adjustment_rules WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveRuleOnce(): AdjustmentRuleEntity?

    @Query("SELECT * FROM adjustment_rules")
    suspend fun getAllAdjustmentRules(): List<AdjustmentRuleEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRuleIfAbsent(rule: AdjustmentRuleEntity): Long

    @Upsert
    suspend fun upsertRule(rule: AdjustmentRuleEntity)

    // Adjustment Suggestions
    @Query("SELECT * FROM adjustment_suggestions ORDER BY createdAt DESC LIMIT 50")
    fun observeSuggestions(): Flow<List<AdjustmentSuggestionEntity>>

    @Query("SELECT * FROM adjustment_suggestions")
    suspend fun getAllSuggestions(): List<AdjustmentSuggestionEntity>

    @Query("SELECT * FROM adjustment_suggestions WHERE id = :id LIMIT 1")
    suspend fun getSuggestionByIdOnce(id: String): AdjustmentSuggestionEntity?

    @Upsert
    suspend fun upsertSuggestion(suggestion: AdjustmentSuggestionEntity)

    // Weekly Reports
    @Query("SELECT * FROM weekly_reports ORDER BY weekStartIso DESC, generatedAt DESC")
    fun observeWeeklyReports(): Flow<List<WeeklyReportEntity>>

    @Query("SELECT * FROM weekly_reports WHERE weekStartIso = :weekStartIso ORDER BY generatedAt DESC")
    suspend fun getReportsForWeekOnce(weekStartIso: String): List<WeeklyReportEntity>

    @Query("SELECT * FROM weekly_reports")
    suspend fun getAllWeeklyReports(): List<WeeklyReportEntity>

    @Upsert
    suspend fun upsertWeeklyReport(report: WeeklyReportEntity)

    @Query("SELECT * FROM body_measurements WHERE dedupKey = :dedupKey LIMIT 1")
    suspend fun getMeasurementByDedupKey(dedupKey: String): BodyMeasurementEntity?
}
