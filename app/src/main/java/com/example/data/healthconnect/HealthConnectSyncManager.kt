package com.example.data.healthconnect

import com.example.data.ingestion.ImportRepository
import com.example.data.local.BodyOsDatabase
import com.example.data.local.entity.SyncCursorEntity

data class HealthConnectSyncReport(
    val availability: HealthConnectAvailability,
    val syncedTypes: List<String>,
    val deniedTypes: List<String>,
    val totalImported: Int,
    val totalMerged: Int,
    val totalSkipped: Int,
    val totalConflicts: Int,
    val totalDeletedHandled: Int,
    val tokenRecoveries: Int,
    val errors: List<String>
) {
    val summaryZh: String
        get() = when {
            availability != HealthConnectAvailability.AVAILABLE -> "Health Connect 不可用：${availability.labelZh}"
            syncedTypes.isEmpty() && deniedTypes.isNotEmpty() -> "未授予 Health Connect 任何读取权限，继续使用离线手动/文件模式"
            else -> buildString {
                append("同步完成：新增 $totalImported · 合并 $totalMerged · 跳过 $totalSkipped")
                if (totalConflicts > 0) append(" · 冲突 $totalConflicts")
                if (totalDeletedHandled > 0) append(" · 外部删除 $totalDeletedHandled")
                if (tokenRecoveries > 0) append(" · 令牌重建 $tokenRecoveries")
                if (errors.isNotEmpty()) append(" · 异常 ${errors.size}")
            }
        }
}

/**
 * Coordinates per-data-type incremental synchronization with Health Connect.
 * Safety guarantees:
 * - Cursor token is updated ONLY AFTER Room persistence succeeds.
 * - Supports partial permissions (syncs granted types, marks revoked/denied types gracefully).
 * - Handles multi-page Changes API pagination without losing intermediate pages on interruption.
 * - Handles expired ChangesToken via bounded window recovery without falsely deleting older local records.
 * - All writes flow exclusively through [ImportRepository].
 */
class HealthConnectSyncManager(
    private val database: BodyOsDatabase,
    private val gateway: HealthConnectGateway,
    private val importRepository: ImportRepository,
    private val defaultLookbackDays: Long = 30L,
    private val maxPagesPerSync: Int = 50,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val ingestionDao = database.ingestionDao()

    fun checkAvailability(): HealthConnectAvailability = gateway.checkAvailability()

    suspend fun getGrantedPermissions(): Set<String> = gateway.getGrantedPermissions()

    fun requiredPermissions(): Set<String> = gateway.allReadPermissions()

    suspend fun syncAll(
        types: List<HealthConnectDataType> = HealthConnectDataType.entries
    ): HealthConnectSyncReport {
        val availability = gateway.checkAvailability()
        if (availability != HealthConnectAvailability.AVAILABLE) {
            return HealthConnectSyncReport(
                availability = availability,
                syncedTypes = emptyList(),
                deniedTypes = emptyList(),
                totalImported = 0,
                totalMerged = 0,
                totalSkipped = 0,
                totalConflicts = 0,
                totalDeletedHandled = 0,
                tokenRecoveries = 0,
                errors = listOf("Health Connect 不可用 (${availability.labelZh})")
            )
        }

        val granted = gateway.getGrantedPermissions()
        val syncedTypes = mutableListOf<String>()
        val deniedTypes = mutableListOf<String>()
        val errors = mutableListOf<String>()
        var totalImported = 0
        var totalMerged = 0
        var totalSkipped = 0
        var totalConflicts = 0
        var totalDeleted = 0
        var tokenRecoveries = 0

        for (type in types) {
            if (type.permissionString !in granted) {
                deniedTypes += type.labelZh
                val prev = ingestionDao.getSyncCursorOnce(type.cursorKey)
                ingestionDao.upsertSyncCursor(
                    (prev ?: SyncCursorEntity(dataTypeKey = type.cursorKey)).copy(
                        lastAttemptEpochMs = clockMs(),
                        syncStatus = "PERMISSION_DENIED",
                        lastError = "未授权 ${type.labelZh}",
                        updatedAt = clockMs()
                    )
                )
                continue
            }

            try {
                val res = syncSingleType(type)
                syncedTypes += type.labelZh
                totalImported += res.imported
                totalMerged += res.merged
                totalSkipped += res.skipped
                totalConflicts += res.conflicts
                totalDeleted += res.deletedHandled
                if (res.tokenRecovered) tokenRecoveries++
            } catch (ex: Exception) {
                val msg = "${type.labelZh}: ${ex.message ?: "同步异常"}"
                errors += msg
                val prev = ingestionDao.getSyncCursorOnce(type.cursorKey)
                ingestionDao.upsertSyncCursor(
                    (prev ?: SyncCursorEntity(dataTypeKey = type.cursorKey)).copy(
                        lastAttemptEpochMs = clockMs(),
                        syncStatus = "FAILED",
                        lastError = msg,
                        retryCount = (prev?.retryCount ?: 0) + 1,
                        updatedAt = clockMs()
                    )
                )
            }
        }

        return HealthConnectSyncReport(
            availability = availability,
            syncedTypes = syncedTypes,
            deniedTypes = deniedTypes,
            totalImported = totalImported,
            totalMerged = totalMerged,
            totalSkipped = totalSkipped,
            totalConflicts = totalConflicts,
            totalDeletedHandled = totalDeleted,
            tokenRecoveries = tokenRecoveries,
            errors = errors
        )
    }

    private data class SingleTypeSyncResult(
        val imported: Int = 0,
        val merged: Int = 0,
        val skipped: Int = 0,
        val conflicts: Int = 0,
        val deletedHandled: Int = 0,
        val tokenRecovered: Boolean = false
    )

    private suspend fun syncSingleType(type: HealthConnectDataType): SingleTypeSyncResult {
        val now = clockMs()
        val existingCursor = ingestionDao.getSyncCursorOnce(type.cursorKey)

        // Case 1: First sync (no changesToken yet) -> obtain token + full lookback window -> commit data -> commit token
        if (existingCursor?.changesToken.isNullOrBlank()) {
            return performWindowSyncAndResetToken(
                type = type,
                existingCursor = existingCursor,
                startEpochMs = now - defaultLookbackDays * 86_400_000L,
                endEpochMs = now,
                tokenRecovered = false
            )
        }

        // Case 2: Incremental Changes API pagination
        var currentToken = existingCursor!!.changesToken!!
        var imported = 0
        var merged = 0
        var skipped = 0
        var conflicts = 0
        var deletedHandled = 0
        var pageCount = 0

        while (pageCount < maxPagesPerSync) {
            pageCount++
            val page = gateway.getChanges(type, currentToken)

            // Expired token recovery: bounded lookback from lastSuccessSyncEpochMs (never falsely deletes older data)
            if (page.changesTokenExpired) {
                val recoveryStart = (existingCursor.lastSuccessSyncEpochMs ?: (now - defaultLookbackDays * 86_400_000L)) - 86_400_000L
                val recovery = performWindowSyncAndResetToken(
                    type = type,
                    existingCursor = existingCursor,
                    startEpochMs = recoveryStart.coerceAtLeast(now - defaultLookbackDays * 86_400_000L),
                    endEpochMs = now,
                    tokenRecovered = true
                )
                return recovery.copy(
                    imported = imported + recovery.imported,
                    merged = merged + recovery.merged,
                    skipped = skipped + recovery.skipped,
                    conflicts = conflicts + recovery.conflicts,
                    deletedHandled = deletedHandled + recovery.deletedHandled,
                    tokenRecovered = true
                )
            }

            // Commit upserts via ImportRepository BEFORE updating cursor token
            if (page.workouts.isNotEmpty()) {
                val sum = importRepository.commitWorkoutRecords(page.workouts, "HEALTH_CONNECT")
                imported += sum.importedCount
                merged += sum.mergedCount
                skipped += sum.skippedCount
                conflicts += sum.conflictCount
            }
            if (page.bodyMetrics.isNotEmpty()) {
                val sum = importRepository.commitBodyMetrics(page.bodyMetrics, "HEALTH_CONNECT")
                imported += sum.importedCount
                merged += sum.mergedCount
                skipped += sum.skippedCount
            }
            for (delId in page.deletedRecordIds) {
                if (importRepository.handleExternalDeletion("HEALTH_CONNECT", delId)) {
                    deletedHandled++
                }
            }

            // Persist updated token ONLY AFTER Room persistence above succeeded
            val nextToken = page.nextChangesToken ?: currentToken
            currentToken = nextToken
            ingestionDao.upsertSyncCursor(
                existingCursor.copy(
                    changesToken = currentToken,
                    lastSuccessSyncEpochMs = if (!page.hasMore) clockMs() else existingCursor.lastSuccessSyncEpochMs,
                    lastAttemptEpochMs = clockMs(),
                    syncStatus = if (page.hasMore) "SYNCING" else "SUCCESS",
                    lastError = null,
                    retryCount = 0,
                    lastSyncedCount = imported + merged,
                    lastSkippedCount = skipped,
                    lastConflictCount = conflicts,
                    lastDeletedCount = deletedHandled,
                    updatedAt = clockMs()
                )
            )

            if (!page.hasMore) break
        }

        return SingleTypeSyncResult(
            imported = imported,
            merged = merged,
            skipped = skipped,
            conflicts = conflicts,
            deletedHandled = deletedHandled,
            tokenRecovered = false
        )
    }

    private suspend fun performWindowSyncAndResetToken(
        type: HealthConnectDataType,
        existingCursor: SyncCursorEntity?,
        startEpochMs: Long,
        endEpochMs: Long,
        tokenRecovered: Boolean
    ): SingleTypeSyncResult {
        val freshToken = gateway.getChangesToken(type)
        val full = gateway.readFullWindow(type, startEpochMs, endEpochMs)
        var imported = 0
        var merged = 0
        var skipped = 0
        var conflicts = 0

        if (full.workouts.isNotEmpty()) {
            val sum = importRepository.commitWorkoutRecords(full.workouts, "HEALTH_CONNECT")
            imported += sum.importedCount
            merged += sum.mergedCount
            skipped += sum.skippedCount
            conflicts += sum.conflictCount
        }
        if (full.bodyMetrics.isNotEmpty()) {
            val sum = importRepository.commitBodyMetrics(full.bodyMetrics, "HEALTH_CONNECT")
            imported += sum.importedCount
            merged += sum.mergedCount
            skipped += sum.skippedCount
        }

        val now = clockMs()
        ingestionDao.upsertSyncCursor(
            (existingCursor ?: SyncCursorEntity(dataTypeKey = type.cursorKey)).copy(
                changesToken = freshToken,
                lastSuccessSyncEpochMs = now,
                lastAttemptEpochMs = now,
                syncStatus = "SUCCESS",
                lastError = null,
                retryCount = 0,
                lastSyncedCount = imported + merged,
                lastSkippedCount = skipped,
                lastConflictCount = conflicts,
                updatedAt = now
            )
        )

        return SingleTypeSyncResult(
            imported = imported,
            merged = merged,
            skipped = skipped,
            conflicts = conflicts,
            tokenRecovered = tokenRecovered
        )
    }
}
