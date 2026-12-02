package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.local.entity.DataConflictQueueEntity
import com.example.data.local.entity.DeletedExternalRecordEntity
import com.example.data.local.entity.ExternalSourceLinkEntity
import com.example.data.local.entity.ImportBatchEntity
import com.example.data.local.entity.RunningSessionDetailEntity
import com.example.data.local.entity.SyncCursorEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface IngestionDao {
    // External Source Links
    @Query("SELECT * FROM external_source_links WHERE internalEntityId = :internalId AND entityType = :entityType ORDER BY importedAt DESC")
    fun observeLinksForEntity(internalId: String, entityType: String): Flow<List<ExternalSourceLinkEntity>>

    @Query("SELECT * FROM external_source_links WHERE internalEntityId = :internalId AND entityType = :entityType ORDER BY importedAt DESC")
    suspend fun getLinksForEntityOnce(internalId: String, entityType: String): List<ExternalSourceLinkEntity>

    @Query("SELECT * FROM external_source_links WHERE source = :source AND externalRecordId = :externalRecordId LIMIT 1")
    suspend fun findLinkByExternalId(source: String, externalRecordId: String): ExternalSourceLinkEntity?

    @Query("SELECT * FROM external_source_links WHERE externalRecordId = :externalRecordId LIMIT 1")
    suspend fun findAnyLinkByExternalId(externalRecordId: String): ExternalSourceLinkEntity?

    @Query("SELECT * FROM external_source_links WHERE fileHash = :fileHash LIMIT 1")
    suspend fun findLinkByFileHash(fileHash: String): ExternalSourceLinkEntity?

    @Query("SELECT * FROM external_source_links WHERE importBatchId = :batchId")
    suspend fun getLinksByBatch(batchId: String): List<ExternalSourceLinkEntity>

    @Query("SELECT * FROM external_source_links")
    suspend fun getAllLinks(): List<ExternalSourceLinkEntity>

    @Upsert
    suspend fun upsertLink(link: ExternalSourceLinkEntity)

    @Query("DELETE FROM external_source_links WHERE id = :id")
    suspend fun deleteLink(id: String)

    @Query("DELETE FROM external_source_links WHERE internalEntityId = :internalId AND entityType = :entityType")
    suspend fun deleteLinksForEntity(internalId: String, entityType: String)

    // Running Session Details
    @Query("SELECT * FROM running_session_details WHERE runningSessionId = :runId LIMIT 1")
    fun observeRunDetail(runId: String): Flow<RunningSessionDetailEntity?>

    @Query("SELECT * FROM running_session_details WHERE runningSessionId = :runId LIMIT 1")
    suspend fun getRunDetailOnce(runId: String): RunningSessionDetailEntity?

    @Query("SELECT * FROM running_session_details")
    suspend fun getAllRunDetails(): List<RunningSessionDetailEntity>

    @Upsert
    suspend fun upsertRunDetail(detail: RunningSessionDetailEntity)

    @Query("DELETE FROM running_session_details WHERE runningSessionId = :runId")
    suspend fun deleteRunDetail(runId: String)

    // Import Batches
    @Query("SELECT * FROM import_batches ORDER BY createdAt DESC LIMIT 50")
    fun observeImportBatches(): Flow<List<ImportBatchEntity>>

    @Query("SELECT * FROM import_batches WHERE id = :batchId LIMIT 1")
    suspend fun getImportBatchOnce(batchId: String): ImportBatchEntity?

    @Query("SELECT * FROM import_batches")
    suspend fun getAllImportBatches(): List<ImportBatchEntity>

    @Upsert
    suspend fun upsertImportBatch(batch: ImportBatchEntity)

    // Data Conflict Queue
    @Query("SELECT * FROM data_conflict_queue WHERE status = 'PENDING' ORDER BY createdAt DESC")
    fun observePendingConflicts(): Flow<List<DataConflictQueueEntity>>

    @Query("SELECT * FROM data_conflict_queue ORDER BY createdAt DESC LIMIT 100")
    fun observeAllConflicts(): Flow<List<DataConflictQueueEntity>>

    @Query("SELECT * FROM data_conflict_queue WHERE id = :id LIMIT 1")
    suspend fun getConflictByIdOnce(id: String): DataConflictQueueEntity?

    @Query("SELECT * FROM data_conflict_queue")
    suspend fun getAllConflicts(): List<DataConflictQueueEntity>

    @Upsert
    suspend fun upsertConflict(conflict: DataConflictQueueEntity)

    // Deleted External Record Tombstones
    @Query("SELECT * FROM deleted_external_records WHERE externalRecordId = :externalRecordId LIMIT 1")
    suspend fun findTombstoneByExternalId(externalRecordId: String): DeletedExternalRecordEntity?

    @Query("SELECT * FROM deleted_external_records WHERE fileHash = :fileHash LIMIT 1")
    suspend fun findTombstoneByFileHash(fileHash: String): DeletedExternalRecordEntity?

    @Query("SELECT * FROM deleted_external_records")
    suspend fun getAllTombstones(): List<DeletedExternalRecordEntity>

    @Upsert
    suspend fun upsertTombstone(tombstone: DeletedExternalRecordEntity)

    @Query("DELETE FROM deleted_external_records WHERE id = :id")
    suspend fun deleteTombstone(id: String)

    // Sync Cursors
    @Query("SELECT * FROM sync_cursors ORDER BY dataTypeKey ASC")
    fun observeAllSyncCursors(): Flow<List<SyncCursorEntity>>

    @Query("SELECT * FROM sync_cursors WHERE dataTypeKey = :dataTypeKey LIMIT 1")
    suspend fun getSyncCursorOnce(dataTypeKey: String): SyncCursorEntity?

    @Query("SELECT * FROM sync_cursors")
    suspend fun getAllSyncCursors(): List<SyncCursorEntity>

    @Upsert
    suspend fun upsertSyncCursor(cursor: SyncCursorEntity)
}
