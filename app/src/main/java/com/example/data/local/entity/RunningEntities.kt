package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "running_sessions",
    indices = [Index("dateIso"), Index("scheduledWorkoutId")]
)
data class RunningSessionEntity(
    @PrimaryKey val id: String,
    val scheduledWorkoutId: String? = null,
    val programId: String? = null,
    val dateIso: String,
    val title: String = "跑步训练",
    val runType: String = "EASY", // RECOVERY, EASY, STEADY, LONG_SLOW, LACTATE_THRESHOLD, INTERVAL, RACE, CUSTOM
    val customTypeName: String? = null,
    val distanceKm: Double,
    val durationSec: Int,
    val avgPaceSecPerKm: Int,
    val avgHrBpm: Int? = null,
    val maxHrBpm: Int? = null,
    val cadenceSpm: Int? = null,
    val elevationGainM: Int? = null,
    val rpe: Double? = null, // 1..10
    val estimatedCaloriesKcal: Int? = null,
    val isPb: Boolean = false,
    val pbCategory: String? = null, // e.g., 5K, 10K, HALF_MARATHON
    val notes: String = "",
    val isArchived: Boolean = false,
    val dataSource: String = "USER_MANUAL",
    val externalRecordId: String? = null,
    val dedupKey: String? = null,
    val importedAt: Long? = null,
    val isUserModified: Boolean = false,
    val startTimeEpochMs: Long? = null,
    val endTimeEpochMs: Long? = null,
    val timezoneOffsetSec: Int? = null,
    val timerDurationSec: Int? = null,
    val elapsedDurationSec: Int? = null,
    val movingDurationSec: Int? = null,
    val avgPowerWatts: Int? = null,
    val maxPowerWatts: Int? = null,
    val elevationLossM: Int? = null,
    val deviceCaloriesKcal: Int? = null,
    val cadenceUnit: String = "SPM",
    val userModifiedFieldsCsv: String = "",
    val sourceAppName: String? = null,
    val sourceDeviceName: String? = null,
    val lastSyncedAt: Long? = null,
    val externalVersion: String? = null,
    val rawFileHash: String? = null,
    val syncStatus: String = "LOCAL_ONLY",
    val importBatchId: String? = null,
    val originalFieldValuesJson: String = "{}",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "heart_rate_zone_configs")
data class HeartRateZoneConfigEntity(
    @PrimaryKey val modelType: String, // MAX_HR_PERCENT, HRR_KARVONEN, LTHR_PERCENT, CUSTOM
    val z1MinBpm: Int,
    val z1MaxBpm: Int,
    val z2MinBpm: Int,
    val z2MaxBpm: Int,
    val z3MinBpm: Int,
    val z3MaxBpm: Int,
    val z4MinBpm: Int,
    val z4MaxBpm: Int,
    val z5MinBpm: Int,
    val z5MaxBpm: Int,
    val referenceMaxHr: Int? = null,
    val referenceRestingHr: Int? = null,
    val referenceLthr: Int? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
