package com.example.data.ingestion

import com.squareup.moshi.JsonClass

/**
 * Standardized internal units for all external data sources (FIT, TCX, GPX, CSV, Health Connect, Manual).
 * Rules:
 * - Distance: meters (Double)
 * - Time: epoch milliseconds (Long) + timezone offset seconds (Int?) + duration seconds (Int)
 * - Speed: meters/second (Double?)
 * - Heart Rate: bpm (Int?)
 * - Power: watts (Int?)
 * - Weight: kg (Double?)
 * - Energy: kcal (Int?)
 * - Cadence: explicitly tagged as SPM or CYCLES_PER_MIN
 * - Unknown/missing values: ALWAYS null (never 0)
 */
@JsonClass(generateAdapter = true)
data class RunningSplitPoint(
    val kmIndex: Int,
    val distanceMeters: Double,
    val durationSec: Int,
    val paceSecPerKm: Int,
    val avgHrBpm: Int? = null,
    val avgCadenceSpm: Int? = null,
    val avgPowerWatts: Int? = null,
    val elevationDeltaM: Int? = null
)

@JsonClass(generateAdapter = true)
data class RunningLapPoint(
    val lapIndex: Int,
    val startOffsetSec: Int,
    val timerDurationSec: Int,
    val elapsedDurationSec: Int? = null,
    val distanceMeters: Double,
    val avgPaceSecPerKm: Int? = null,
    val avgHrBpm: Int? = null,
    val maxHrBpm: Int? = null,
    val avgCadenceSpm: Int? = null,
    val avgPowerWatts: Int? = null,
    val elevationGainM: Int? = null
)

@JsonClass(generateAdapter = true)
data class TelemetryPoint(
    val elapsedSec: Int,
    val value: Double
)

@JsonClass(generateAdapter = true)
data class PauseEventPoint(
    val startOffsetSec: Int,
    val endOffsetSec: Int? = null,
    val eventType: String = "PAUSE"
)

@JsonClass(generateAdapter = true)
data class LocalGpsPoint(
    val elapsedSec: Int,
    val lat: Double,
    val lon: Double,
    val altitudeM: Double? = null
)

@JsonClass(generateAdapter = true)
data class CanonicalRunningDetail(
    val splits: List<RunningSplitPoint> = emptyList(),
    val laps: List<RunningLapPoint> = emptyList(),
    val hrSeries: List<TelemetryPoint> = emptyList(),
    val paceSeries: List<TelemetryPoint> = emptyList(),
    val cadenceSeries: List<TelemetryPoint> = emptyList(),
    val powerSeries: List<TelemetryPoint> = emptyList(),
    val elevationSeries: List<TelemetryPoint> = emptyList(),
    val pauseEvents: List<PauseEventPoint> = emptyList(),
    val hrZoneSeconds: Map<String, Int> = emptyMap(),
    val gpsTrackLocal: List<LocalGpsPoint> = emptyList(),
    val startLat: Double? = null,
    val startLon: Double? = null
)

@JsonClass(generateAdapter = true)
data class CanonicalWorkoutRecord(
    val source: String, // FIT_IMPORT, TCX_IMPORT, GPX_IMPORT, CSV_IMPORT, HEALTH_CONNECT, MANUAL
    val sourceApp: String? = null,
    val sourceDevice: String? = null,
    val externalRecordId: String? = null,
    val fileHash: String? = null,
    val externalVersion: String? = null,
    val sportType: String = "RUNNING", // RUNNING, TRAIL_RUNNING, TREADMILL, OTHER
    val runType: String = "EASY",
    val title: String = "跑步训练",
    val dateIso: String,
    val startTimeEpochMs: Long? = null,
    val endTimeEpochMs: Long? = null,
    val timezoneOffsetSec: Int? = null,
    val distanceMeters: Double,
    val timerDurationSec: Int? = null,
    val elapsedDurationSec: Int? = null,
    val movingDurationSec: Int? = null,
    val avgSpeedMps: Double? = null,
    val avgHrBpm: Int? = null,
    val maxHrBpm: Int? = null,
    val cadenceRaw: Int? = null,
    val cadenceUnit: String = "SPM", // SPM or CYCLES_PER_MIN
    val avgPowerWatts: Int? = null,
    val maxPowerWatts: Int? = null,
    val elevationGainM: Int? = null,
    val elevationLossM: Int? = null,
    val deviceCaloriesKcal: Int? = null,
    val rpe: Double? = null,
    val notes: String = "",
    val detail: CanonicalRunningDetail? = null,
    val rawFileName: String? = null,
    val warnings: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class CanonicalBodyMetricRecord(
    val source: String,
    val sourceApp: String? = null,
    val sourceDevice: String? = null,
    val externalRecordId: String? = null,
    val externalVersion: String? = null,
    val dateIso: String,
    val recordedAtEpochMs: Long? = null,
    val weightKg: Double? = null,
    val restingHrBpm: Int? = null,
    val sleepHours: Double? = null,
    val dailySteps: Int? = null,
    val notes: String = ""
)

data class ValidationResult<T>(
    val isValid: Boolean,
    val normalized: T? = null,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

enum class PreviewMatchKind(val labelZh: String) {
    NEW_RECORD("新记录"),
    EXACT_DUPLICATE("重复记录（将跳过或更新来源）"),
    TOMBSTONED("曾被手动删除（将跳过）"),
    HIGH_CONFIDENCE_MERGE("高置信跨源匹配（自动合并补全）"),
    UNCERTAIN_CONFLICT("疑似重复（进入冲突待确认）")
}

data class ImportPreviewItem(
    val record: CanonicalWorkoutRecord,
    val fileName: String,
    val formatLabel: String,
    val matchKind: PreviewMatchKind,
    val matchedExistingId: String? = null,
    val matchedExistingSummary: String? = null,
    val matchScore: Double = 0.0,
    val matchReason: String = "",
    val warnings: List<String> = emptyList()
)

data class ImportBatchPreview(
    val items: List<ImportPreviewItem>,
    val parseErrors: List<String>
) {
    val newCount: Int get() = items.count { it.matchKind == PreviewMatchKind.NEW_RECORD }
    val mergeCount: Int get() = items.count { it.matchKind == PreviewMatchKind.HIGH_CONFIDENCE_MERGE }
    val duplicateCount: Int get() = items.count {
        it.matchKind == PreviewMatchKind.EXACT_DUPLICATE || it.matchKind == PreviewMatchKind.TOMBSTONED
    }
    val conflictCount: Int get() = items.count { it.matchKind == PreviewMatchKind.UNCERTAIN_CONFLICT }
}

data class ImportCommitSummary(
    val batchId: String,
    val importedCount: Int,
    val mergedCount: Int,
    val skippedCount: Int,
    val conflictCount: Int,
    val failedCount: Int,
    val messages: List<String> = emptyList()
)
