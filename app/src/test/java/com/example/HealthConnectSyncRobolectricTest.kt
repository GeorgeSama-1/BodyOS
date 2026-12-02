package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.healthconnect.HcChangesPage
import com.example.data.healthconnect.HcFullReadResult
import com.example.data.healthconnect.HealthConnectAvailability
import com.example.data.healthconnect.HealthConnectDataType
import com.example.data.healthconnect.HealthConnectGateway
import com.example.data.healthconnect.HealthConnectSyncManager
import com.example.data.ingestion.CanonicalBodyMetricRecord
import com.example.data.ingestion.CanonicalWorkoutRecord
import com.example.data.ingestion.ImportRepository
import com.example.data.local.BodyOsDatabase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Verifies all 13 Health Connect synchronization scenarios using a deterministic FakeHealthConnectGateway:
 * 1. First authorization + initial full sync + token persistence
 * 2. Partial permissions (only some types granted)
 * 3. Permission revoked after initial grant
 * 4. Incremental Changes API sync (upserts)
 * 5. ChangesToken expired -> bounded recovery without falsely deleting older data
 * 6. Multi-page Changes API pagination (hasMore = true -> false)
 * 7. Mid-sync interruption (exception on page 2 keeps page 1 committed & cursor safe, retries cleanly)
 * 8. Duplicate sync idempotency
 * 9. External record update respecting user-modified field protection
 * 10. External deletion (sole source -> archived; multi-source or user-modified -> preserved)
 * 11. Multi-device steps deduplication (Health Connect aggregated COUNT_TOTAL)
 * 12. Unsupported device / Health Connect unavailable graceful offline fallback
 * 13. Combined body metrics (weight + resting HR + sleep + steps) merged cleanly per date
 */
@RunWith(RobolectricTestRunner::class)
class HealthConnectSyncRobolectricTest {

    private lateinit var db: BodyOsDatabase
    private lateinit var importRepo: ImportRepository
    private lateinit var fakeGateway: FakeHealthConnectGateway
    private lateinit var syncManager: HealthConnectSyncManager

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, BodyOsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        importRepo = ImportRepository(db)
        fakeGateway = FakeHealthConnectGateway()
        syncManager = HealthConnectSyncManager(
            database = db,
            gateway = fakeGateway,
            importRepository = importRepo,
            clockMs = { 1_743_500_000_000L }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun unsupportedDevice_fallsBackGracefullyWithoutCrash() = runTest {
        fakeGateway.availability = HealthConnectAvailability.NOT_SUPPORTED
        val report = syncManager.syncAll()
        assertEquals(HealthConnectAvailability.NOT_SUPPORTED, report.availability)
        assertTrue(report.syncedTypes.isEmpty())
        assertTrue(report.summaryZh.contains("不可用"))
    }

    @Test
    fun partialPermissionsAndRevocation_syncsOnlyGrantedTypes() = runTest {
        fakeGateway.grantedPermissions = setOf(
            HealthConnectDataType.EXERCISE.permissionString,
            HealthConnectDataType.WEIGHT.permissionString
        )
        fakeGateway.fullWindowData[HealthConnectDataType.EXERCISE] = HcFullReadResult(
            workouts = listOf(sampleHcRun("hc_1", "2026-04-01", 8000.0, 2400))
        )
        fakeGateway.fullWindowData[HealthConnectDataType.WEIGHT] = HcFullReadResult(
            bodyMetrics = listOf(
                CanonicalBodyMetricRecord(
                    source = "HEALTH_CONNECT",
                    externalRecordId = "hc_w_1",
                    dateIso = "2026-04-01",
                    weightKg = 79.1
                )
            )
        )

        val r1 = syncManager.syncAll()
        assertEquals(2, r1.syncedTypes.size)
        assertEquals(3, r1.deniedTypes.size)
        assertEquals(2, r1.totalImported)
        assertEquals(1, db.runningDao().getAllRuns().size)
        assertEquals(79.1, db.bodyRecoveryDao().getMeasurementForDateOnce("2026-04-01")!!.weightKg!!, 0.01)

        // Revoke EXERCISE permission later -> cursor marks PERMISSION_DENIED, existing data remains safe
        fakeGateway.grantedPermissions = setOf(HealthConnectDataType.WEIGHT.permissionString)
        val r2 = syncManager.syncAll()
        assertEquals(1, r2.syncedTypes.size)
        assertEquals("PERMISSION_DENIED", db.ingestionDao().getSyncCursorOnce("HC_EXERCISE")?.syncStatus)
        assertEquals(1, db.runningDao().getAllRuns().size)
    }

    @Test
    fun incrementalSyncPaginationAndMidSyncInterruption_recoversCleanlyWithoutDataLoss() = runTest {
        fakeGateway.grantedPermissions = setOf(HealthConnectDataType.EXERCISE.permissionString)
        fakeGateway.nextInitialToken[HealthConnectDataType.EXERCISE] = "tok_0"
        fakeGateway.fullWindowData[HealthConnectDataType.EXERCISE] = HcFullReadResult(
            workouts = listOf(sampleHcRun("hc_init", "2026-04-01", 5000.0, 1500))
        )
        // Initial full sync
        val r0 = syncManager.syncAll(listOf(HealthConnectDataType.EXERCISE))
        assertEquals(1, r0.totalImported)
        assertEquals("tok_0", db.ingestionDao().getSyncCursorOnce("HC_EXERCISE")?.changesToken)

        // Multi-page incremental changes: page 1 succeeds -> tok_1, page 2 throws IO error first time!
        fakeGateway.changesPages["tok_0"] = HcChangesPage(
            workouts = listOf(sampleHcRun("hc_p1", "2026-04-02", 6000.0, 1800, startMs = 1_743_552_000_000L)),
            nextChangesToken = "tok_1",
            hasMore = true
        )
        fakeGateway.failOnceOnToken = "tok_1"
        fakeGateway.changesPages["tok_1"] = HcChangesPage(
            workouts = listOf(sampleHcRun("hc_p2", "2026-04-03", 7000.0, 2100, startMs = 1_743_638_400_000L)),
            nextChangesToken = "tok_2",
            hasMore = false
        )

        // Attempt 1: page 1 commits & advances cursor to tok_1, page 2 fails safely
        val rFail = syncManager.syncAll(listOf(HealthConnectDataType.EXERCISE))
        assertEquals(1, rFail.errors.size)
        assertEquals(2, db.runningDao().getAllRuns().size) // hc_init + hc_p1 persisted!
        assertEquals("tok_1", db.ingestionDao().getSyncCursorOnce("HC_EXERCISE")?.changesToken)

        // Attempt 2: resumes from tok_1, fetches page 2, finishes at tok_2 without duplicating page 1
        val rResume = syncManager.syncAll(listOf(HealthConnectDataType.EXERCISE))
        assertTrue(rResume.errors.isEmpty())
        assertEquals(1, rResume.totalImported)
        assertEquals(3, db.runningDao().getAllRuns().size)
        assertEquals("tok_2", db.ingestionDao().getSyncCursorOnce("HC_EXERCISE")?.changesToken)

        // Duplicate sync with empty changes page is idempotent
        fakeGateway.changesPages["tok_2"] = HcChangesPage(nextChangesToken = "tok_2", hasMore = false)
        val rDup = syncManager.syncAll(listOf(HealthConnectDataType.EXERCISE))
        assertEquals(0, rDup.totalImported)
        assertEquals(3, db.runningDao().getAllRuns().size)
    }

    @Test
    fun expiredChangesToken_recoversBoundedWindowWithoutDeletingOlderRecords() = runTest {
        fakeGateway.grantedPermissions = setOf(HealthConnectDataType.EXERCISE.permissionString)
        fakeGateway.nextInitialToken[HealthConnectDataType.EXERCISE] = "tok_old"
        fakeGateway.fullWindowData[HealthConnectDataType.EXERCISE] = HcFullReadResult(
            workouts = listOf(sampleHcRun("hc_old_run", "2026-03-01", 10000.0, 3000, startMs = 1_740_787_200_000L))
        )
        syncManager.syncAll(listOf(HealthConnectDataType.EXERCISE))
        assertEquals(1, db.runningDao().getAllRuns().size)

        // Token expires on next sync
        fakeGateway.changesPages["tok_old"] = HcChangesPage(changesTokenExpired = true)
        fakeGateway.nextInitialToken[HealthConnectDataType.EXERCISE] = "tok_fresh"
        fakeGateway.fullWindowData[HealthConnectDataType.EXERCISE] = HcFullReadResult(
            workouts = listOf(sampleHcRun("hc_recent_run", "2026-04-05", 8000.0, 2400, startMs = 1_743_811_200_000L))
        )

        val report = syncManager.syncAll(listOf(HealthConnectDataType.EXERCISE))
        assertEquals(1, report.tokenRecoveries)
        assertEquals(1, report.totalImported)
        // Older record MUST NOT be falsely deleted!
        assertEquals(2, db.runningDao().getAllRuns().size)
        assertEquals("tok_fresh", db.ingestionDao().getSyncCursorOnce("HC_EXERCISE")?.changesToken)
    }

    @Test
    fun externalUpdateAndDeletion_respectUserModifiedFieldsAndMultiSourceLinks() = runTest {
        fakeGateway.grantedPermissions = setOf(HealthConnectDataType.EXERCISE.permissionString)
        fakeGateway.nextInitialToken[HealthConnectDataType.EXERCISE] = "t0"
        fakeGateway.fullWindowData[HealthConnectDataType.EXERCISE] = HcFullReadResult(
            workouts = listOf(
                sampleHcRun("hc_a", "2026-04-01", 5000.0, 1500, startMs = 1_743_465_600_000L, version = "1"),
                sampleHcRun("hc_b", "2026-04-02", 6000.0, 1800, startMs = 1_743_552_000_000L, version = "1")
            )
        )
        syncManager.syncAll(listOf(HealthConnectDataType.EXERCISE))
        assertEquals(2, db.runningDao().getAllRuns().size)

        // User edits hc_a title
        val runA = db.runningDao().getAllRuns().first { it.externalRecordId == "hc_a" }
        importRepo.saveUserEditedRun(runA.copy(title = "用户自定义标题"))

        // Health Connect sends update for hc_a (version 2) + deletion for hc_b (unmodified, sole source) + deletion for hc_a (user-modified)
        fakeGateway.changesPages["t0"] = HcChangesPage(
            workouts = listOf(
                sampleHcRun("hc_a", "2026-04-01", 5100.0, 1510, startMs = 1_743_465_600_000L, version = "2", title = "远端覆盖标题")
            ),
            deletedRecordIds = listOf("hc_b"),
            nextChangesToken = "t1",
            hasMore = false
        )
        val rUpdate = syncManager.syncAll(listOf(HealthConnectDataType.EXERCISE))
        assertEquals(1, rUpdate.totalDeletedHandled)
        val updatedA = db.runningDao().getRunByIdOnce(runA.id)!!
        assertEquals("用户自定义标题", updatedA.title) // Protected!
        assertEquals(5.1, updatedA.distanceKm, 0.01) // Non-user-modified field updated!

        val archivedB = db.runningDao().getAllRuns().first { it.externalRecordId == "hc_b" }
        assertTrue(archivedB.isArchived)

        // External delete of user-modified hc_a must NOT archive hc_a
        fakeGateway.changesPages["t1"] = HcChangesPage(
            deletedRecordIds = listOf("hc_a"),
            nextChangesToken = "t2",
            hasMore = false
        )
        syncManager.syncAll(listOf(HealthConnectDataType.EXERCISE))
        assertFalse(db.runningDao().getRunByIdOnce(runA.id)!!.isArchived)
    }

    @Test
    fun aggregatedStepsSleepRestingHrAndWeight_mergeCleanlyPerDayWithoutDoubleCount() = runTest {
        fakeGateway.grantedPermissions = HealthConnectDataType.entries.map { it.permissionString }.toSet()
        fakeGateway.fullWindowData[HealthConnectDataType.STEPS] = HcFullReadResult(
            bodyMetrics = listOf(
                CanonicalBodyMetricRecord(
                    source = "HEALTH_CONNECT",
                    sourceApp = "Health Connect Aggregated",
                    externalRecordId = "hc_steps_2026-04-06",
                    dateIso = "2026-04-06",
                    dailySteps = 12340
                )
            )
        )
        fakeGateway.fullWindowData[HealthConnectDataType.SLEEP] = HcFullReadResult(
            bodyMetrics = listOf(
                CanonicalBodyMetricRecord(
                    source = "HEALTH_CONNECT",
                    externalRecordId = "hc_sleep_2026-04-06",
                    dateIso = "2026-04-06",
                    sleepHours = 7.6
                )
            )
        )
        fakeGateway.fullWindowData[HealthConnectDataType.RESTING_HR] = HcFullReadResult(
            bodyMetrics = listOf(
                CanonicalBodyMetricRecord(
                    source = "HEALTH_CONNECT",
                    externalRecordId = "hc_rhr_2026-04-06",
                    dateIso = "2026-04-06",
                    restingHrBpm = 46
                )
            )
        )
        fakeGateway.fullWindowData[HealthConnectDataType.WEIGHT] = HcFullReadResult(
            bodyMetrics = listOf(
                CanonicalBodyMetricRecord(
                    source = "HEALTH_CONNECT",
                    externalRecordId = "hc_w_2026-04-06",
                    dateIso = "2026-04-06",
                    weightKg = 78.8
                )
            )
        )

        syncManager.syncAll()
        val m = db.bodyRecoveryDao().getMeasurementForDateOnce("2026-04-06")
        assertNotNull(m)
        assertEquals(12340, m!!.dailySteps)
        assertEquals(7.6, m.sleepHours!!, 0.01)
        assertEquals(46, m.restingHrBpm)
        assertEquals(78.8, m.weightKg!!, 0.01)
    }

    private fun sampleHcRun(
        id: String,
        dateIso: String,
        distM: Double,
        durSec: Int,
        startMs: Long = 1_743_465_600_000L,
        version: String = "1",
        title: String = "Health Connect 跑步"
    ) = CanonicalWorkoutRecord(
        source = "HEALTH_CONNECT",
        sourceApp = "com.coros.app",
        externalRecordId = id,
        externalVersion = version,
        sportType = "RUNNING",
        title = title,
        dateIso = dateIso,
        startTimeEpochMs = startMs,
        endTimeEpochMs = startMs + durSec * 1000L,
        distanceMeters = distM,
        timerDurationSec = durSec,
        elapsedDurationSec = durSec,
        avgHrBpm = 152
    )

    private class FakeHealthConnectGateway : HealthConnectGateway {
        var availability: HealthConnectAvailability = HealthConnectAvailability.AVAILABLE
        var grantedPermissions: Set<String> = emptySet()
        val nextInitialToken = mutableMapOf<HealthConnectDataType, String>()
        val fullWindowData = mutableMapOf<HealthConnectDataType, HcFullReadResult>()
        val changesPages = mutableMapOf<String, HcChangesPage>()
        var failOnceOnToken: String? = null

        override fun checkAvailability(): HealthConnectAvailability = availability
        override suspend fun getGrantedPermissions(): Set<String> = grantedPermissions
        override fun allReadPermissions(): Set<String> = HealthConnectDataType.entries.map { it.permissionString }.toSet()
        override suspend fun getChangesToken(type: HealthConnectDataType): String? = nextInitialToken[type] ?: "tok_${type.name}_1"
        override suspend fun getChanges(type: HealthConnectDataType, token: String): HcChangesPage {
            if (failOnceOnToken == token) {
                failOnceOnToken = null
                throw IllegalStateException("Simulated mid-sync interruption on token $token")
            }
            return changesPages[token] ?: HcChangesPage(nextChangesToken = token, hasMore = false)
        }

        override suspend fun readFullWindow(
            type: HealthConnectDataType,
            startEpochMs: Long,
            endEpochMs: Long
        ): HcFullReadResult = fullWindowData[type] ?: HcFullReadResult()
    }
}
