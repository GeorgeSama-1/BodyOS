package com.example.data.ingestion

import androidx.room.withTransaction
import com.example.data.local.BodyOsDatabase
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.DataConflictQueueEntity
import com.example.data.local.entity.DeletedExternalRecordEntity
import com.example.data.local.entity.ExternalSourceLinkEntity
import com.example.data.local.entity.ImportBatchEntity
import com.example.data.local.entity.RunningSessionEntity
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Single transactional gateway for all external/imported data entering BodyOS.
 * Parsers and Health Connect clients NEVER write directly to business DAOs — all data flows through:
 *   Parser / Gateway -> DataNormalizer -> DataValidator -> DeduplicationEngine -> ConflictResolver -> ImportRepository
 */
class ImportRepository(
    private val database: BodyOsDatabase,
    private val deduplicationEngine: DeduplicationEngine = DeduplicationEngine(),
    private val conflictResolver: ConflictResolver = ConflictResolver(),
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
) {
    private val runningDao = database.runningDao()
    private val bodyRecoveryDao = database.bodyRecoveryDao()
    private val ingestionDao = database.ingestionDao()

    private val workoutAdapter = moshi.adapter(CanonicalWorkoutRecord::class.java)
    private val detailAdapter = moshi.adapter(CanonicalRunningDetail::class.java)
    private val stringListAdapter = moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java)
    )

    fun observeImportBatches(): Flow<List<ImportBatchEntity>> = ingestionDao.observeImportBatches()
    fun observePendingConflicts(): Flow<List<DataConflictQueueEntity>> = ingestionDao.observePendingConflicts()
    fun observeAllConflicts(): Flow<List<DataConflictQueueEntity>> = ingestionDao.observeAllConflicts()
    fun observeSyncCursors() = ingestionDao.observeAllSyncCursors()
    fun observeRunDetail(runId: String) = ingestionDao.observeRunDetail(runId)
    fun observeLinksForRun(runId: String) = ingestionDao.observeLinksForEntity(runId, "RUNNING_SESSION")

    /**
     * Dry-run preview for SAF single/batch import before writing anything to Room.
     */
    suspend fun previewWorkoutRecords(
        parsedRecords: List<CanonicalWorkoutRecord>,
        parseErrors: List<String> = emptyList()
    ): ImportBatchPreview {
        val existingRuns = runningDao.getAllRuns()
        val existingDetails = ingestionDao.getAllRunDetails().associateBy { it.runningSessionId }
        val previewItems = mutableListOf<ImportPreviewItem>()
        val errors = parseErrors.toMutableList()

        for (raw in parsedRecords) {
            val validation = DataValidator.validateWorkout(raw)
            if (!validation.isValid || validation.normalized == null) {
                errors += "${raw.rawFileName ?: raw.title}: ${validation.errors.joinToString("; ")}"
                continue
            }
            val norm = validation.normalized
            val exactByExt = norm.externalRecordId?.let { ingestionDao.findLinkByExternalId(norm.source, it) }
            val exactByHash = norm.fileHash?.let { ingestionDao.findLinkByFileHash(it) }
            val isTombstoned = (norm.externalRecordId?.let { ingestionDao.findTombstoneByExternalId(it) } != null) ||
                (norm.fileHash?.let { ingestionDao.findTombstoneByFileHash(it) } != null)

            val decision = deduplicationEngine.evaluateWorkout(
                incoming = norm,
                existingRuns = existingRuns,
                existingDetailsByRunId = existingDetails,
                exactLinkByExternalId = exactByExt,
                exactLinkByFileHash = exactByHash,
                isTombstoned = isTombstoned
            )

            val formatLabel = when (norm.source) {
                "FIT_IMPORT" -> "FIT"
                "TCX_IMPORT" -> "TCX"
                "GPX_IMPORT" -> "GPX"
                "CSV_IMPORT" -> "CSV"
                "HEALTH_CONNECT" -> "Health Connect"
                else -> norm.source
            }

            val item = when (decision) {
                is DeduplicationDecision.NewRecord -> ImportPreviewItem(
                    record = norm,
                    fileName = norm.rawFileName ?: norm.title,
                    formatLabel = formatLabel,
                    matchKind = PreviewMatchKind.NEW_RECORD,
                    warnings = validation.warnings
                )
                is DeduplicationDecision.ExactMatch -> ImportPreviewItem(
                    record = norm,
                    fileName = norm.rawFileName ?: norm.title,
                    formatLabel = formatLabel,
                    matchKind = PreviewMatchKind.EXACT_DUPLICATE,
                    matchedExistingId = decision.existingRun.id,
                    matchedExistingSummary = formatRunSummary(decision.existingRun),
                    matchScore = 1.0,
                    matchReason = decision.reason,
                    warnings = validation.warnings
                )
                is DeduplicationDecision.Tombstoned -> ImportPreviewItem(
                    record = norm,
                    fileName = norm.rawFileName ?: norm.title,
                    formatLabel = formatLabel,
                    matchKind = PreviewMatchKind.TOMBSTONED,
                    matchReason = decision.reason,
                    warnings = validation.warnings
                )
                is DeduplicationDecision.HighConfidenceCrossSourceMatch -> ImportPreviewItem(
                    record = norm,
                    fileName = norm.rawFileName ?: norm.title,
                    formatLabel = formatLabel,
                    matchKind = PreviewMatchKind.HIGH_CONFIDENCE_MERGE,
                    matchedExistingId = decision.existingRun.id,
                    matchedExistingSummary = formatRunSummary(decision.existingRun),
                    matchScore = decision.score,
                    matchReason = decision.reason,
                    warnings = validation.warnings
                )
                is DeduplicationDecision.UncertainConflict -> ImportPreviewItem(
                    record = norm,
                    fileName = norm.rawFileName ?: norm.title,
                    formatLabel = formatLabel,
                    matchKind = PreviewMatchKind.UNCERTAIN_CONFLICT,
                    matchedExistingId = decision.existingRun.id,
                    matchedExistingSummary = formatRunSummary(decision.existingRun),
                    matchScore = decision.score,
                    matchReason = decision.reason,
                    warnings = validation.warnings
                )
            }
            previewItems += item
        }

        return ImportBatchPreview(items = previewItems, parseErrors = errors)
    }

    /**
     * Atomically commits validated workout records through normalization, deduplication,
     * multi-source linking, user-edit protection, conflict queueing, and batch tracking.
     */
    suspend fun commitWorkoutRecords(
        records: List<CanonicalWorkoutRecord>,
        batchSource: String,
        fileNames: List<String> = emptyList(),
        allowUpdateOnExactMatch: Boolean = true
    ): ImportCommitSummary {
        val batchId = UUID.randomUUID().toString()
        val nowMs = System.currentTimeMillis()
        var importedCount = 0
        var mergedCount = 0
        var skippedCount = 0
        var conflictCount = 0
        var failedCount = 0
        val messages = mutableListOf<String>()

        database.withTransaction {
            val workingRuns = runningDao.getAllRuns().toMutableList()
            val workingDetails = ingestionDao.getAllRunDetails().associateBy { it.runningSessionId }.toMutableMap()

            for (raw in records) {
                val validation = DataValidator.validateWorkout(raw)
                if (!validation.isValid || validation.normalized == null) {
                    failedCount++
                    messages += "跳过无效记录 (${raw.rawFileName ?: raw.title}): ${validation.errors.joinToString("; ")}"
                    continue
                }
                val norm = validation.normalized
                val exactByExt = norm.externalRecordId?.let { ingestionDao.findLinkByExternalId(norm.source, it) }
                val exactByHash = norm.fileHash?.let { ingestionDao.findLinkByFileHash(it) }
                val isTombstoned = (norm.externalRecordId?.let { ingestionDao.findTombstoneByExternalId(it) } != null) ||
                    (norm.fileHash?.let { ingestionDao.findTombstoneByFileHash(it) } != null)

                when (
                    val decision = deduplicationEngine.evaluateWorkout(
                        incoming = norm,
                        existingRuns = workingRuns,
                        existingDetailsByRunId = workingDetails,
                        exactLinkByExternalId = exactByExt,
                        exactLinkByFileHash = exactByHash,
                        isTombstoned = isTombstoned
                    )
                ) {
                    is DeduplicationDecision.Tombstoned -> {
                        skippedCount++
                    }

                    is DeduplicationDecision.ExactMatch -> {
                        val existing = decision.existingRun
                        val linkChanged = decision.matchedLink != null &&
                            norm.externalVersion != null &&
                            norm.externalVersion != decision.matchedLink.externalVersion

                        if (allowUpdateOnExactMatch && (linkChanged || norm.detail != null)) {
                            val merged = conflictResolver.mergeRunningSession(existing, norm, nowMs)
                            runningDao.upsertRun(merged)
                            updateInMemory(workingRuns, merged)
                            conflictResolver.mergeRunningDetail(existing.id, workingDetails[existing.id], norm.detail, nowMs)?.let { d ->
                                ingestionDao.upsertRunDetail(d)
                                workingDetails[existing.id] = d
                            }
                            if (decision.matchedLink != null) {
                                ingestionDao.upsertLink(
                                    decision.matchedLink.copy(
                                        externalVersion = norm.externalVersion ?: decision.matchedLink.externalVersion,
                                        lastSyncedAt = nowMs,
                                        syncStatus = "SYNCED"
                                    )
                                )
                            } else {
                                upsertSourceLink(existing.id, "RUNNING_SESSION", norm, batchId, nowMs)
                            }
                        }
                        skippedCount++
                    }

                    is DeduplicationDecision.HighConfidenceCrossSourceMatch -> {
                        val existing = decision.existingRun
                        val merged = conflictResolver.mergeRunningSession(existing, norm, nowMs)
                        runningDao.upsertRun(merged)
                        updateInMemory(workingRuns, merged)
                        conflictResolver.mergeRunningDetail(existing.id, workingDetails[existing.id], norm.detail, nowMs)?.let { d ->
                            ingestionDao.upsertRunDetail(d)
                            workingDetails[existing.id] = d
                        }
                        upsertSourceLink(existing.id, "RUNNING_SESSION", norm, batchId, nowMs)
                        mergedCount++
                    }

                    is DeduplicationDecision.UncertainConflict -> {
                        val existing = decision.existingRun
                        val conflict = DataConflictQueueEntity(
                            id = UUID.randomUUID().toString(),
                            entityType = "RUNNING_SESSION",
                            candidateInternalId = existing.id,
                            incomingSource = norm.source,
                            incomingExternalId = norm.externalRecordId,
                            incomingFileHash = norm.fileHash,
                            incomingTitle = norm.title,
                            incomingDateIso = norm.dateIso,
                            incomingSummaryText = formatCanonicalSummary(norm),
                            existingSummaryText = formatRunSummary(existing),
                            matchScore = decision.score,
                            matchReason = decision.reason,
                            incomingPayloadJson = workoutAdapter.toJson(norm.copy(detail = null)),
                            incomingDetailJson = norm.detail?.let { detailAdapter.toJson(it) },
                            status = "PENDING",
                            createdAt = nowMs
                        )
                        ingestionDao.upsertConflict(conflict)
                        conflictCount++
                    }

                    is DeduplicationDecision.NewRecord -> {
                        val newRun = buildNewRunningSession(norm, batchId, nowMs)
                        runningDao.upsertRun(newRun)
                        workingRuns += newRun
                        conflictResolver.mergeRunningDetail(newRun.id, null, norm.detail, nowMs)?.let { d ->
                            ingestionDao.upsertRunDetail(d)
                            workingDetails[newRun.id] = d
                        }
                        upsertSourceLink(newRun.id, "RUNNING_SESSION", norm, batchId, nowMs)
                        importedCount++
                    }
                }
            }

            val summaryText = "新增 $importedCount · 合并 $mergedCount · 跳过 $skippedCount · 待确认冲突 $conflictCount" +
                if (failedCount > 0) " · 失败 $failedCount" else ""

            ingestionDao.upsertImportBatch(
                ImportBatchEntity(
                    id = batchId,
                    source = batchSource,
                    fileNamesJson = stringListAdapter.toJson(fileNames),
                    totalParsedCount = records.size,
                    importedCount = importedCount,
                    mergedCount = mergedCount,
                    skippedCount = skippedCount,
                    conflictCount = conflictCount,
                    failedCount = failedCount,
                    status = if (failedCount > 0 && importedCount == 0 && mergedCount == 0) "FAILED" else "COMPLETED",
                    summaryText = summaryText,
                    createdAt = nowMs
                )
            )
        }

        return ImportCommitSummary(
            batchId = batchId,
            importedCount = importedCount,
            mergedCount = mergedCount,
            skippedCount = skippedCount,
            conflictCount = conflictCount,
            failedCount = failedCount,
            messages = messages
        )
    }

    /**
     * Commits body/recovery metrics (weight, resting HR, sleep, steps) from Health Connect or imports
     * with strict field-level user-modification protection and provenance links.
     */
    suspend fun commitBodyMetrics(
        records: List<CanonicalBodyMetricRecord>,
        batchSource: String
    ): ImportCommitSummary {
        val batchId = UUID.randomUUID().toString()
        val nowMs = System.currentTimeMillis()
        var imported = 0
        var merged = 0
        var skipped = 0
        var failed = 0

        database.withTransaction {
            for (raw in records) {
                val validation = DataValidator.validateBodyMetric(raw)
                if (!validation.isValid || validation.normalized == null) {
                    failed++
                    continue
                }
                val norm = validation.normalized
                if (norm.externalRecordId != null && ingestionDao.findTombstoneByExternalId(norm.externalRecordId) != null) {
                    skipped++
                    continue
                }

                val existing = bodyRecoveryDao.getMeasurementForDateOnce(norm.dateIso)
                if (existing == null) {
                    val newId = UUID.randomUUID().toString()
                    val entity = BodyMeasurementEntity(
                        id = newId,
                        dateIso = norm.dateIso,
                        weightKg = norm.weightKg,
                        restingHrBpm = norm.restingHrBpm,
                        sleepHours = norm.sleepHours,
                        dailySteps = norm.dailySteps,
                        notes = norm.notes,
                        dataSource = norm.source,
                        externalRecordId = norm.externalRecordId,
                        dedupKey = "${norm.source}_${norm.dateIso}",
                        importedAt = nowMs,
                        sourceAppName = norm.sourceApp,
                        sourceDeviceName = norm.sourceDevice,
                        lastSyncedAt = nowMs,
                        externalVersion = norm.externalVersion,
                        syncStatus = "SYNCED",
                        importBatchId = batchId,
                        createdAt = nowMs,
                        updatedAt = nowMs
                    )
                    bodyRecoveryDao.upsertMeasurement(entity)
                    if (norm.externalRecordId != null) {
                        ingestionDao.upsertLink(
                            ExternalSourceLinkEntity(
                                id = UUID.randomUUID().toString(),
                                entityType = "BODY_MEASUREMENT",
                                internalEntityId = newId,
                                source = norm.source,
                                sourceApp = norm.sourceApp,
                                sourceDevice = norm.sourceDevice,
                                externalRecordId = norm.externalRecordId,
                                externalVersion = norm.externalVersion,
                                originalTimeEpochMs = norm.recordedAtEpochMs,
                                importedAt = nowMs,
                                lastSyncedAt = nowMs,
                                syncStatus = "SYNCED",
                                importBatchId = batchId
                            )
                        )
                    }
                    imported++
                } else {
                    val updated = conflictResolver.mergeBodyMeasurement(existing, norm, nowMs)
                    if (updated != existing) {
                        bodyRecoveryDao.upsertMeasurement(updated)
                        merged++
                    } else {
                        skipped++
                    }
                    if (norm.externalRecordId != null) {
                        val existingLink = ingestionDao.findLinkByExternalId(norm.source, norm.externalRecordId)
                        ingestionDao.upsertLink(
                            existingLink?.copy(lastSyncedAt = nowMs, syncStatus = "SYNCED")
                                ?: ExternalSourceLinkEntity(
                                    id = UUID.randomUUID().toString(),
                                    entityType = "BODY_MEASUREMENT",
                                    internalEntityId = existing.id,
                                    source = norm.source,
                                    sourceApp = norm.sourceApp,
                                    sourceDevice = norm.sourceDevice,
                                    externalRecordId = norm.externalRecordId,
                                    externalVersion = norm.externalVersion,
                                    originalTimeEpochMs = norm.recordedAtEpochMs,
                                    importedAt = nowMs,
                                    lastSyncedAt = nowMs,
                                    syncStatus = "SYNCED",
                                    importBatchId = batchId
                                )
                        )
                    }
                }
            }
        }

        return ImportCommitSummary(
            batchId = batchId,
            importedCount = imported,
            mergedCount = merged,
            skippedCount = skipped,
            conflictCount = 0,
            failedCount = failed
        )
    }

    /**
     * Resolves an uncertain cross-source duplicate in the conflict queue.
     */
    suspend fun resolveConflict(conflictId: String, resolution: String): Boolean {
        val nowMs = System.currentTimeMillis()
        var resolved = false
        database.withTransaction {
            val conflict = ingestionDao.getConflictByIdOnce(conflictId) ?: return@withTransaction
            if (conflict.status != "PENDING") return@withTransaction

            val incomingBase = workoutAdapter.fromJson(conflict.incomingPayloadJson)
            val incomingDetail = conflict.incomingDetailJson?.let { detailAdapter.fromJson(it) }
            val incoming = incomingBase?.copy(detail = incomingDetail)

            when (resolution) {
                "MERGED" -> {
                    val existing = runningDao.getRunByIdOnce(conflict.candidateInternalId)
                    if (existing != null && incoming != null) {
                        val merged = conflictResolver.mergeRunningSession(existing, incoming, nowMs)
                        runningDao.upsertRun(merged)
                        val existingDetail = ingestionDao.getRunDetailOnce(existing.id)
                        conflictResolver.mergeRunningDetail(existing.id, existingDetail, incoming.detail, nowMs)?.let {
                            ingestionDao.upsertRunDetail(it)
                        }
                        upsertSourceLink(existing.id, "RUNNING_SESSION", incoming, null, nowMs)
                    }
                    ingestionDao.upsertConflict(conflict.copy(status = "MERGED", resolvedAt = nowMs))
                    resolved = true
                }

                "KEPT_SEPARATE" -> {
                    if (incoming != null) {
                        val newRun = buildNewRunningSession(incoming, null, nowMs)
                        runningDao.upsertRun(newRun)
                        conflictResolver.mergeRunningDetail(newRun.id, null, incoming.detail, nowMs)?.let {
                            ingestionDao.upsertRunDetail(it)
                        }
                        upsertSourceLink(newRun.id, "RUNNING_SESSION", incoming, null, nowMs)
                    }
                    ingestionDao.upsertConflict(conflict.copy(status = "KEPT_SEPARATE", resolvedAt = nowMs))
                    resolved = true
                }

                "IGNORED" -> {
                    ingestionDao.upsertConflict(conflict.copy(status = "IGNORED", resolvedAt = nowMs))
                    resolved = true
                }
            }
        }
        return resolved
    }

    /**
     * Handles an external deletion notification (e.g. Health Connect DeletionChange):
     * - If the internal record still has other active linked sources OR user modifications,
     *   ONLY mark/remove the deleted external link and preserve the user's record!
     * - Only archive the internal record when this was its sole source and user never modified it.
     */
    suspend fun handleExternalDeletion(source: String, externalRecordId: String): Boolean {
        val nowMs = System.currentTimeMillis()
        var affected = false
        database.withTransaction {
            val link = ingestionDao.findLinkByExternalId(source, externalRecordId)
                ?: ingestionDao.findAnyLinkByExternalId(externalRecordId)
                ?: return@withTransaction

            ingestionDao.upsertLink(link.copy(syncStatus = "DELETED_EXTERNALLY", lastSyncedAt = nowMs))
            val remainingActiveLinks = ingestionDao.getLinksForEntityOnce(link.internalEntityId, link.entityType)
                .filter { it.id != link.id && it.syncStatus != "DELETED_EXTERNALLY" }

            if (link.entityType == "RUNNING_SESSION") {
                val run = runningDao.getRunByIdOnce(link.internalEntityId)
                if (run != null) {
                    if (remainingActiveLinks.isEmpty() && !run.isUserModified) {
                        runningDao.upsertRun(run.copy(isArchived = true, syncStatus = "DELETED_EXTERNALLY", updatedAt = nowMs))
                    } else {
                        // Preserve record because another source (e.g. FIT) or user edits exist!
                        runningDao.upsertRun(run.copy(updatedAt = nowMs))
                    }
                    affected = true
                }
            } else if (link.entityType == "BODY_MEASUREMENT") {
                val m = bodyRecoveryDao.getMeasurementByIdOnce(link.internalEntityId)
                if (m != null && remainingActiveLinks.isEmpty() && !m.isUserModified) {
                    bodyRecoveryDao.upsertMeasurement(m.copy(syncStatus = "DELETED_EXTERNALLY", updatedAt = nowMs))
                    affected = true
                }
            }
        }
        return affected
    }

    /**
     * User-initiated deletion of an imported run: creates tombstones for all linked external IDs / file hashes
     * so future syncs do NOT resurrect the deleted workout.
     */
    suspend fun deleteRunWithTombstone(runId: String) {
        val nowMs = System.currentTimeMillis()
        database.withTransaction {
            val run = runningDao.getRunByIdOnce(runId)
            val links = ingestionDao.getLinksForEntityOnce(runId, "RUNNING_SESSION")
            for (link in links) {
                if (link.externalRecordId != null || link.fileHash != null) {
                    ingestionDao.upsertTombstone(
                        DeletedExternalRecordEntity(
                            id = UUID.randomUUID().toString(),
                            entityType = "RUNNING_SESSION",
                            source = link.source,
                            externalRecordId = link.externalRecordId,
                            fileHash = link.fileHash,
                            deletedAt = nowMs
                        )
                    )
                }
            }
            if (run != null && (run.externalRecordId != null || run.rawFileHash != null)) {
                ingestionDao.upsertTombstone(
                    DeletedExternalRecordEntity(
                        id = UUID.randomUUID().toString(),
                        entityType = "RUNNING_SESSION",
                        source = run.dataSource,
                        externalRecordId = run.externalRecordId,
                        fileHash = run.rawFileHash,
                        deletedAt = nowMs
                    )
                )
            }
            ingestionDao.deleteLinksForEntity(runId, "RUNNING_SESSION")
            ingestionDao.deleteRunDetail(runId)
            runningDao.deleteRun(runId)
        }
    }

    /**
     * Safely undoes a previous import batch without deleting any runs the user has since manually modified.
     */
    suspend fun undoImportBatch(batchId: String): Int {
        val nowMs = System.currentTimeMillis()
        var removedCount = 0
        database.withTransaction {
            val batch = ingestionDao.getImportBatchOnce(batchId) ?: return@withTransaction
            if (batch.status == "UNDONE") return@withTransaction

            val runsFromBatch = runningDao.getRunsByBatchId(batchId)
            for (run in runsFromBatch) {
                if (!run.isUserModified) {
                    ingestionDao.deleteLinksForEntity(run.id, "RUNNING_SESSION")
                    ingestionDao.deleteRunDetail(run.id)
                    runningDao.deleteRun(run.id)
                    removedCount++
                }
            }
            val linksFromBatch = ingestionDao.getLinksByBatch(batchId)
            for (link in linksFromBatch) {
                ingestionDao.deleteLink(link.id)
            }
            ingestionDao.upsertImportBatch(
                batch.copy(
                    status = "UNDONE",
                    undoneAt = nowMs,
                    summaryText = "${batch.summaryText}（已撤销 $removedCount 条未编辑记录）"
                )
            )
        }
        return removedCount
    }

    /**
     * Updates a running session from user edit UI while recording field-level modification protection
     * and preserving original imported values for restoration.
     */
    suspend fun saveUserEditedRun(edited: RunningSessionEntity): RunningSessionEntity {
        val existing = runningDao.getRunByIdOnce(edited.id)
        val result = if (existing != null) {
            conflictResolver.applyUserRunEdit(existing, edited)
        } else {
            edited.copy(isUserModified = true, updatedAt = System.currentTimeMillis())
        }
        runningDao.upsertRun(result)
        return result
    }

    suspend fun restoreOriginalRunField(runId: String, fieldName: String): RunningSessionEntity? {
        val existing = runningDao.getRunByIdOnce(runId) ?: return null
        val restored = conflictResolver.restoreOriginalRunField(existing, fieldName)
        runningDao.upsertRun(restored)
        return restored
    }

    private fun buildNewRunningSession(
        norm: CanonicalWorkoutRecord,
        batchId: String?,
        nowMs: Long
    ): RunningSessionEntity {
        val distKm = (norm.distanceMeters / 10.0).roundToInt() / 100.0
        val durSec = norm.timerDurationSec
            ?: norm.movingDurationSec
            ?: norm.elapsedDurationSec
            ?: 1
        val paceSecPerKm = if (distKm > 0.01) (durSec / distKm).roundToInt() else 0
        return RunningSessionEntity(
            id = UUID.randomUUID().toString(),
            dateIso = norm.dateIso,
            title = norm.title.ifBlank { "跑步训练" },
            runType = norm.runType,
            distanceKm = distKm,
            durationSec = durSec,
            avgPaceSecPerKm = paceSecPerKm,
            avgHrBpm = norm.avgHrBpm,
            maxHrBpm = norm.maxHrBpm,
            cadenceSpm = norm.cadenceRaw,
            elevationGainM = norm.elevationGainM,
            elevationLossM = norm.elevationLossM,
            avgPowerWatts = norm.avgPowerWatts,
            maxPowerWatts = norm.maxPowerWatts,
            deviceCaloriesKcal = norm.deviceCaloriesKcal,
            estimatedCaloriesKcal = norm.deviceCaloriesKcal ?: (distKm * 65.0).roundToInt(),
            rpe = norm.rpe,
            notes = norm.notes,
            dataSource = norm.source,
            externalRecordId = norm.externalRecordId,
            dedupKey = DataNormalizer.buildStableDedupKey(norm),
            importedAt = nowMs,
            isUserModified = false,
            startTimeEpochMs = norm.startTimeEpochMs,
            endTimeEpochMs = norm.endTimeEpochMs,
            timezoneOffsetSec = norm.timezoneOffsetSec,
            timerDurationSec = norm.timerDurationSec,
            elapsedDurationSec = norm.elapsedDurationSec,
            movingDurationSec = norm.movingDurationSec,
            cadenceUnit = norm.cadenceUnit,
            sourceAppName = norm.sourceApp,
            sourceDeviceName = norm.sourceDevice,
            lastSyncedAt = nowMs,
            externalVersion = norm.externalVersion,
            rawFileHash = norm.fileHash,
            syncStatus = "SYNCED",
            importBatchId = batchId,
            createdAt = nowMs,
            updatedAt = nowMs
        )
    }

    private suspend fun upsertSourceLink(
        internalId: String,
        entityType: String,
        norm: CanonicalWorkoutRecord,
        batchId: String?,
        nowMs: Long
    ) {
        val existing = norm.externalRecordId?.let { ingestionDao.findLinkByExternalId(norm.source, it) }
            ?: norm.fileHash?.let { ingestionDao.findLinkByFileHash(it) }
        ingestionDao.upsertLink(
            existing?.copy(
                internalEntityId = internalId,
                externalVersion = norm.externalVersion ?: existing.externalVersion,
                lastSyncedAt = nowMs,
                syncStatus = "SYNCED"
            ) ?: ExternalSourceLinkEntity(
                id = UUID.randomUUID().toString(),
                entityType = entityType,
                internalEntityId = internalId,
                source = norm.source,
                sourceApp = norm.sourceApp,
                sourceDevice = norm.sourceDevice,
                externalRecordId = norm.externalRecordId,
                fileHash = norm.fileHash,
                externalVersion = norm.externalVersion,
                originalTimeEpochMs = norm.startTimeEpochMs,
                importedAt = nowMs,
                lastSyncedAt = nowMs,
                syncStatus = "SYNCED",
                importBatchId = batchId
            )
        )
    }

    private fun updateInMemory(list: MutableList<RunningSessionEntity>, updated: RunningSessionEntity) {
        val idx = list.indexOfFirst { it.id == updated.id }
        if (idx >= 0) list[idx] = updated else list += updated
    }

    private fun formatRunSummary(run: RunningSessionEntity): String {
        val min = run.durationSec / 60
        val sec = run.durationSec % 60
        return "${run.dateIso} · ${"%.2f".format(run.distanceKm)}km · ${min}m${sec}s (${run.dataSource})"
    }

    private fun formatCanonicalSummary(rec: CanonicalWorkoutRecord): String {
        val dur = rec.timerDurationSec ?: rec.movingDurationSec ?: rec.elapsedDurationSec ?: 0
        val min = dur / 60
        val sec = dur % 60
        return "${rec.dateIso} · ${"%.2f".format(rec.distanceMeters / 1000.0)}km · ${min}m${sec}s (${rec.source})"
    }
}
