package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

/**
 * Multi-source provenance link (N:1): allows a single internal business record
 * (e.g., one running session or daily body measurement) to link multiple external
 * sources such as a COROS/Garmin FIT file AND Health Connect ExerciseSessionRecord.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "external_source_links",
    indices = [
        Index("entityType"),
        Index("internalEntityId"),
        Index("externalRecordId"),
        Index("fileHash"),
        Index("importBatchId")
    ]
)
data class ExternalSourceLinkEntity(
    @PrimaryKey val id: String,
    val entityType: String, // RUNNING_SESSION, BODY_MEASUREMENT
    val internalEntityId: String,
    val source: String, // FIT_IMPORT, TCX_IMPORT, GPX_IMPORT, CSV_IMPORT, HEALTH_CONNECT, MANUAL
    val sourceApp: String? = null,
    val sourceDevice: String? = null,
    val externalRecordId: String? = null,
    val fileHash: String? = null,
    val externalVersion: String? = null,
    val originalTimeEpochMs: Long? = null,
    val importedAt: Long = System.currentTimeMillis(),
    val lastSyncedAt: Long = System.currentTimeMillis(),
    val syncStatus: String = "SYNCED", // SYNCED, DELETED_EXTERNALLY, CONFLICT, FAILED
    val importBatchId: String? = null,
    val fieldOwnershipJson: String = "{}", // Maps fieldName -> source label
    val rawSummaryJson: String = "{}" // Structured summary metadata (excludes raw GPS unless local)
)

/**
 * Local-only high-resolution running telemetry (splits, laps, HR/Pace/Cadence/Power/Elevation series,
 * pause events, HR zone seconds, and local-only GPS polyline).
 * GPS data stays strictly on-device and is never uploaded or exposed to AI unless explicitly allowed.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "running_session_details",
    foreignKeys = [
        ForeignKey(
            entity = RunningSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["runningSessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("runningSessionId", unique = true)]
)
data class RunningSessionDetailEntity(
    @PrimaryKey val runningSessionId: String,
    val splitsJson: String = "[]",
    val lapsJson: String = "[]",
    val hrSeriesJson: String = "[]",
    val paceSeriesJson: String = "[]",
    val cadenceSeriesJson: String = "[]",
    val powerSeriesJson: String = "[]",
    val elevationSeriesJson: String = "[]",
    val pauseEventsJson: String = "[]",
    val hrZoneSecondsJson: String = "{}",
    val gpsTrackLocalJson: String? = null, // Local-only downsampled track points
    val gpsPointCount: Int = 0,
    val hasGpsTrack: Boolean = false,
    val startLat: Double? = null,
    val startLon: Double? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Tracks each file import batch or sync run so users can inspect history and undo an import batch.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "import_batches",
    indices = [Index("createdAt"), Index("source")]
)
data class ImportBatchEntity(
    @PrimaryKey val id: String,
    val source: String, // FIT_IMPORT, HEALTH_CONNECT, BATCH_FILE_IMPORT, etc.
    val fileNamesJson: String = "[]",
    val totalParsedCount: Int = 0,
    val importedCount: Int = 0,
    val mergedCount: Int = 0,
    val skippedCount: Int = 0,
    val conflictCount: Int = 0,
    val failedCount: Int = 0,
    val status: String = "COMPLETED", // COMPLETED, PARTIAL, UNDONE, FAILED
    val summaryText: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val undoneAt: Long? = null
)

/**
 * Uncertain cross-source duplicate candidates awaiting explicit user confirmation
 * (merge into existing vs keep as separate record vs ignore).
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "data_conflict_queue",
    indices = [Index("status"), Index("entityType"), Index("candidateInternalId")]
)
data class DataConflictQueueEntity(
    @PrimaryKey val id: String,
    val entityType: String, // RUNNING_SESSION, BODY_MEASUREMENT
    val candidateInternalId: String,
    val incomingSource: String,
    val incomingExternalId: String? = null,
    val incomingFileHash: String? = null,
    val incomingTitle: String = "",
    val incomingDateIso: String = "",
    val incomingSummaryText: String = "",
    val existingSummaryText: String = "",
    val matchScore: Double = 0.0,
    val matchReason: String = "",
    val incomingPayloadJson: String = "{}",
    val incomingDetailJson: String? = null,
    val status: String = "PENDING", // PENDING, MERGED, KEPT_SEPARATE, IGNORED
    val resolvedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Tombstone table for external records explicitly deleted by the user inside BodyOS,
 * preventing future Health Connect syncs or batch re-imports from resurrecting them.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "deleted_external_records",
    indices = [Index("externalRecordId"), Index("fileHash")]
)
data class DeletedExternalRecordEntity(
    @PrimaryKey val id: String,
    val entityType: String,
    val source: String,
    val externalRecordId: String? = null,
    val fileHash: String? = null,
    val deletedAt: Long = System.currentTimeMillis()
)

/**
 * Per-data-type incremental sync cursor for Health Connect Changes API (and future sources).
 * Cursor token is committed ONLY after Room persistence succeeds.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "sync_cursors",
    indices = [Index("provider")]
)
data class SyncCursorEntity(
    @PrimaryKey val dataTypeKey: String, // e.g. HC_EXERCISE, HC_STEPS, HC_SLEEP, HC_RESTING_HR, HC_WEIGHT
    val provider: String = "HEALTH_CONNECT",
    val changesToken: String? = null,
    val lastSuccessSyncEpochMs: Long? = null,
    val lastAttemptEpochMs: Long? = null,
    val syncStatus: String = "IDLE", // IDLE, SYNCING, SUCCESS, PARTIAL, TOKEN_EXPIRED, PERMISSION_DENIED, FAILED
    val lastError: String? = null,
    val retryCount: Int = 0,
    val lastSyncedCount: Int = 0,
    val lastSkippedCount: Int = 0,
    val lastConflictCount: Int = 0,
    val lastDeletedCount: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)
