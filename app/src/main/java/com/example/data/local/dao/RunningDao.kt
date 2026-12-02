package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.local.entity.HeartRateZoneConfigEntity
import com.example.data.local.entity.RunningSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RunningDao {
    @Query("SELECT * FROM running_sessions WHERE isArchived = 0 ORDER BY dateIso DESC, createdAt DESC")
    fun observeAllRuns(): Flow<List<RunningSessionEntity>>

    @Query("SELECT * FROM running_sessions WHERE dateIso = :dateIso AND isArchived = 0 ORDER BY createdAt DESC")
    fun observeRunsForDate(dateIso: String): Flow<List<RunningSessionEntity>>

    @Query("SELECT * FROM running_sessions WHERE dateIso BETWEEN :startIso AND :endIso AND isArchived = 0 ORDER BY dateIso ASC")
    fun observeRunsInRange(startIso: String, endIso: String): Flow<List<RunningSessionEntity>>

    @Query("SELECT * FROM running_sessions WHERE isPb = 1 AND isArchived = 0 ORDER BY dateIso DESC")
    fun observePersonalBests(): Flow<List<RunningSessionEntity>>

    @Query("SELECT * FROM running_sessions")
    suspend fun getAllRuns(): List<RunningSessionEntity>

    @Query("SELECT * FROM running_sessions WHERE dateIso BETWEEN :startIso AND :endIso AND isArchived = 0 ORDER BY dateIso ASC")
    suspend fun getRunsInRangeOnce(startIso: String, endIso: String): List<RunningSessionEntity>

    @Query("SELECT * FROM running_sessions WHERE id = :id LIMIT 1")
    suspend fun getRunByIdOnce(id: String): RunningSessionEntity?

    @Query("SELECT * FROM running_sessions WHERE id = :id LIMIT 1")
    fun observeRunById(id: String): Flow<RunningSessionEntity?>

    @Query("SELECT * FROM running_sessions WHERE importBatchId = :batchId")
    suspend fun getRunsByBatchId(batchId: String): List<RunningSessionEntity>

    @Query("SELECT * FROM running_sessions WHERE dedupKey = :dedupKey LIMIT 1")
    suspend fun getRunByDedupKey(dedupKey: String): RunningSessionEntity?

    @Upsert
    suspend fun upsertRun(run: RunningSessionEntity)

    @Query("DELETE FROM running_sessions WHERE id = :id")
    suspend fun deleteRun(id: String)

    // Heart rate zone models — strictly stored separately per modelType
    @Query("SELECT * FROM heart_rate_zone_configs ORDER BY modelType ASC")
    fun observeAllHrZoneConfigs(): Flow<List<HeartRateZoneConfigEntity>>

    @Query("SELECT * FROM heart_rate_zone_configs WHERE modelType = :modelType LIMIT 1")
    suspend fun getHrZoneConfigOnce(modelType: String): HeartRateZoneConfigEntity?

    @Query("SELECT * FROM heart_rate_zone_configs")
    suspend fun getAllHrZoneConfigs(): List<HeartRateZoneConfigEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHrZoneIfAbsent(config: HeartRateZoneConfigEntity): Long

    @Upsert
    suspend fun upsertHrZoneConfig(config: HeartRateZoneConfigEntity)
}
