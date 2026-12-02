package com.example.domain.model

/**
 * Reserved extension interfaces for future versions (v2+).
 * First version operates 100% offline/local-first without blocking on external integrations.
 */
interface CloudSyncPort {
    suspend fun pushLocalChanges(): Result<Int>
    suspend fun pullRemoteChanges(): Result<Int>
}

interface HealthConnectPort {
    suspend fun isAvailable(): Boolean
    suspend fun readRecentRuns(startDateIso: String, endDateIso: String): Result<Int>
}

interface WorkoutFileImporterPort {
    suspend fun importGpx(rawXml: String): Result<Long>
    suspend fun importTcx(rawXml: String): Result<Long>
    suspend fun importFit(bytes: ByteArray): Result<Long>
}

interface AiCoachingPort {
    suspend fun summarizeTrainingBlock(startDateIso: String, endDateIso: String): Result<String>
}
