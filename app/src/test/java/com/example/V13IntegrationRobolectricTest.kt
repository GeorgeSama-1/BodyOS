package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupExportManager
import com.example.data.importexport.WorkoutFileImporter
import com.example.data.local.BodyOsDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.DailyNutritionMetaEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.data.repository.MetricsRepository
import com.example.data.repository.NutritionRepository
import com.example.data.seed.InitialDataSeeder
import com.example.domain.agent.BodyOsAgentTools
import com.example.domain.engine.DateUtils
import com.example.domain.engine.PlanEngine
import com.example.domain.engine.WeeklyReportEngine
import com.example.domain.model.ConflictResolution
import com.example.domain.model.FatigueLevel
import com.example.domain.model.NutritionLogCompleteness
import com.example.domain.model.PhaseType
import com.example.domain.model.PlanEditScope
import com.example.domain.model.ScheduledWorkoutStatus
import com.example.domain.model.SuggestionStatus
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
import org.robolectric.annotation.Config

/**
 * End-to-end Robolectric integration tests for BodyOS V1.1-V1.3 features:
 * - 5-level PlanEditScope & move conflict resolution (preserving completed history)
 * - Indefinite rolling window & phase transition
 * - Transactional suggestion accept/modify/reject/revoke
 * - Weekly Review original vs recalculated snapshots & reflection notes
 * - Offline GPX / TCX / COROS CSV watch import with deduplication
 * - Backup preview, corrupt-file rollback protection, and full v2 roundtrip
 * - 16 AI Agent tools with user-confirmation write gate
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class V13IntegrationRobolectricTest {

    private lateinit var db: BodyOsDatabase
    private lateinit var settingsStore: SettingsDataStore
    private lateinit var planEngine: PlanEngine
    private lateinit var nutritionRepo: NutritionRepository
    private lateinit var metricsRepo: MetricsRepository
    private lateinit var weeklyReportEngine: WeeklyReportEngine
    private lateinit var backupManager: BackupExportManager
    private lateinit var agentTools: BodyOsAgentTools

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BodyOsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsStore = SettingsDataStore(context)
        planEngine = PlanEngine(db.planDao())
        nutritionRepo = NutritionRepository(db.nutritionDao(), db.planDao(), db.profileDao())
        metricsRepo = MetricsRepository(
            db.bodyRecoveryDao(),
            db.profileDao(),
            db.nutritionDao(),
            nutritionRepo,
            db.planDao(),
            db
        )
        weeklyReportEngine = WeeklyReportEngine(db)
        backupManager = BackupExportManager(db)
        agentTools = BodyOsAgentTools(db, nutritionRepo, metricsRepo, weeklyReportEngine)
    }

    private suspend fun seedDefaultProgram(startDateIso: String) {
        InitialDataSeeder(db, settingsStore, planEngine).completeOnboarding(
            startWith12WeekPlan = true,
            startDateIso = startDateIso
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `plan edit scopes never mutate completed history and move conflict handles all resolutions`() = runTest {
        seedDefaultProgram("2026-04-06") // Monday

        val program = db.planDao().getActiveProgramOnce()!!
        val allScheduled = db.planDao().getScheduledForProgramOnce(program.id)
        val week1MonRun = allScheduled.first { it.scheduledDateIso == "2026-04-06" && it.category == "RUNNING" }
        val week2MonRun = allScheduled.first { it.scheduledDateIso == "2026-04-13" && it.category == "RUNNING" }

        // Mark week 1 Monday run as COMPLETED
        planEngine.updateScheduledStatus(week1MonRun.id, ScheduledWorkoutStatus.COMPLETED)

        // Edit week 2 Monday run with THIS_AND_FUTURE scope
        val affected = planEngine.editScheduledWorkoutWithScope(
            workoutId = week2MonRun.id,
            scope = PlanEditScope.THIS_AND_FUTURE,
            newTitle = "7km 节奏轻松跑",
            newPlannedDistanceKm = 7.0,
            newNotes = "范围更新测试",
            todayIso = "2026-04-13"
        )
        assertTrue("Expected multiple future Mondays updated, got $affected", affected >= 10)

        // Week 1 completed run MUST remain untouched
        val wk1After = db.planDao().getScheduledWorkoutById(week1MonRun.id)!!
        assertEquals(week1MonRun.title, wk1After.title)
        assertEquals(ScheduledWorkoutStatus.COMPLETED.name, wk1After.status)

        // Conflict detection: move week 2 Monday run to Tuesday 2026-04-14 (which already has 8km Quality Run)
        val conflict = planEngine.detectMoveConflict(week2MonRun.id, "2026-04-14")
        assertTrue(conflict.hasConflict)
        assertTrue(conflict.existingWorkouts.isNotEmpty())

        // CANCEL leaves workout on original date
        val canceled = planEngine.moveScheduledWorkoutWithResolution(week2MonRun.id, "2026-04-14", ConflictResolution.CANCEL)
        assertEquals(null, canceled)
        assertEquals("2026-04-13", db.planDao().getScheduledWorkoutById(week2MonRun.id)!!.scheduledDateIso)

        // KEEP_BOTH places both on 2026-04-14
        val moved = planEngine.moveScheduledWorkoutWithResolution(week2MonRun.id, "2026-04-14", ConflictResolution.KEEP_BOTH)
        assertNotNull(moved)
        val tueItems = db.planDao().getScheduledForDateOnce("2026-04-14").filter { it.status == ScheduledWorkoutStatus.PLANNED.name }
        assertTrue(tueItems.size >= 2)
    }

    @Test
    fun `indefinite rolling window extends idempotently and phase transition preserves prior program`() = runTest {
        seedDefaultProgram("2026-04-06")
        val initialProg = db.planDao().getActiveProgramOnce()!!

        val newProg = planEngine.transitionToNewPhaseProgram(
            startDateIso = "2026-07-01",
            name = "长期维持阶段",
            phaseType = PhaseType.MAINTENANCE,
            plannedWeeks = null,
            targetKcal = 2900,
            targetProteinG = 170,
            targetCarbsG = 375,
            targetFatG = 80
        )
        assertTrue(newProg.isIndefinite)
        // Prior program marked COMPLETED, never deleted
        assertEquals("COMPLETED", db.planDao().getProgramById(initialProg.id)!!.status)

        // Extend rolling window far into the future (e.g. +12 weeks)
        val added1 = planEngine.ensureIndefiniteWindowPopulated(newProg.id, "2026-10-01", lookaheadWeeks = 4)
        assertTrue("Expected rolling workouts generated", added1 > 0)
        // Calling again for same target date must be idempotent (0 duplicates added)
        val added2 = planEngine.ensureIndefiniteWindowPopulated(newProg.id, "2026-10-01", lookaheadWeeks = 4)
        assertEquals(0, added2)
    }

    @Test
    fun `suggestion accept, modify, and revoke update future targets without rewriting past snapshots`() = runTest {
        seedDefaultProgram("2026-04-01")

        // Lock yesterday's target snapshot (2026-04-14 is Tuesday -> SINGLE_SESSION = 2650 kcal under default carb cycling)
        val yesterdayTarget = nutritionRepo.resolveAndSyncTargetForDate("2026-04-14", todayIso = "2026-04-15")
        val initialTargetKcal = yesterdayTarget.targetCaloriesKcal
        assertEquals(2650, initialTargetKcal)

        // Seed 14 days of flat weight and complete food logs so dynamic adjustment suggests cutting
        for (i in 0..13) {
            val d = DateUtils.plusDays("2026-04-02", i)
            db.bodyRecoveryDao().upsertMeasurement(BodyMeasurementEntity(id = "bm_$i", dateIso = d, weightKg = 80.0))
            db.nutritionDao().upsertFoodLog(
                FoodLogEntity(
                    id = "fl_$i",
                    dateIso = d,
                    mealType = "LUNCH",
                    foodNameSnapshot = "完整饮食",
                    amount = 1.0,
                    unit = "份",
                    snapshotCaloriesKcal = 2650.0,
                    snapshotProteinG = 170.0,
                    snapshotCarbsG = 320.0,
                    snapshotFatG = 72.0
                )
            )
            db.nutritionDao().upsertDailyMeta(DailyNutritionMetaEntity(dateIso = d, completenessStatus = NutritionLogCompleteness.COMPLETE.name))
        }

        val sug = metricsRepo.runDynamicAdjustmentEvaluation(todayIso = "2026-04-15")
        assertEquals(SuggestionStatus.PENDING.name, sug.status)
        assertTrue(sug.suggestedDeltaKcal < 0)

        // Accept with custom override (-100 kcal -> 2550 kcal) -> ACCEPTED_MODIFIED
        metricsRepo.decideSuggestion(sug, accept = true, customKcalOverride = 2550, todayIso = "2026-04-15")
        val updatedSug = db.bodyRecoveryDao().getSuggestionByIdOnce(sug.id)!!
        assertEquals(SuggestionStatus.ACCEPTED_MODIFIED.name, updatedSug.status)

        // Future target updated to 2550, yesterday locked snapshot STILL 2650
        val todayAfterAccept = nutritionRepo.resolveAndSyncTargetForDate("2026-04-15", todayIso = "2026-04-15")
        assertEquals(2550, todayAfterAccept.targetCaloriesKcal)
        val yesterdayAfterAccept = nutritionRepo.resolveAndSyncTargetForDate("2026-04-14", todayIso = "2026-04-15")
        assertEquals(2650, yesterdayAfterAccept.targetCaloriesKcal)

        // Revoke restores 2650 effective today
        metricsRepo.revokeSuggestion(updatedSug, todayIso = "2026-04-15")
        val revokedSug = db.bodyRecoveryDao().getSuggestionByIdOnce(sug.id)!!
        assertEquals(SuggestionStatus.REVOKED.name, revokedSug.status)
        val todayAfterRevoke = nutritionRepo.resolveAndSyncTargetForDate("2026-04-15", todayIso = "2026-04-15")
        assertEquals(2650, todayAfterRevoke.targetCaloriesKcal)
    }

    @Test
    fun `weekly review distinguishes original snapshot from recalculated report and persists reflection notes`() = runTest {
        db.runningDao().upsertRun(
            RunningSessionEntity(id = "r1", dateIso = "2026-04-07", distanceKm = 8.0, durationSec = 2400, avgPaceSecPerKm = 300)
        )
        val original = weeklyReportEngine.generateAndSaveWeeklyReport("2026-04-06", isRecalculated = false)
        assertFalse(original.entity.isRecalculated)
        assertEquals(8.0, original.entity.totalRunKm, 0.01)

        // Save user reflection notes
        weeklyReportEngine.updateReflectionNotes(original.entity, "本周状态稳定，周日长距离感觉轻松")

        // User backfills a missed run later and recalculates
        db.runningDao().upsertRun(
            RunningSessionEntity(id = "r2", dateIso = "2026-04-12", distanceKm = 12.0, durationSec = 3900, avgPaceSecPerKm = 325)
        )
        val recalc = weeklyReportEngine.generateAndSaveWeeklyReport("2026-04-06", isRecalculated = true, originalReportId = original.entity.id)
        assertTrue(recalc.entity.isRecalculated)
        assertEquals(original.entity.id, recalc.entity.originalReportId)
        assertEquals(20.0, recalc.entity.totalRunKm, 0.01)
        assertEquals("本周状态稳定，周日长距离感觉轻松", recalc.entity.userReflectionNotes)

        // Both original and recalculated snapshots coexist in Room
        val allForWeek = db.bodyRecoveryDao().getReportsForWeekOnce("2026-04-06")
        assertEquals(2, allForWeek.size)
        assertTrue(allForWeek.any { !it.isRecalculated && it.totalRunKm == 8.0 })
        assertTrue(allForWeek.any { it.isRecalculated && it.totalRunKm == 20.0 })
    }

    @Test
    fun `offline watch file importer parses GPX, TCX, and COROS CSV and deduplicates re-imports`() = runTest {
        val importer = WorkoutFileImporter(db.runningDao())

        val sampleGpx = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1"><trk><name>COROS 晨跑</name><trkseg>
              <trkpt lat="31.2300" lon="121.4700"><ele>10</ele><time>2026-04-10T06:00:00Z</time><extensions><gpxtpx:hr>142</gpxtpx:hr></extensions></trkpt>
              <trkpt lat="31.2400" lon="121.4700"><ele>18</ele><time>2026-04-10T06:06:00Z</time><extensions><gpxtpx:hr>148</gpxtpx:hr></extensions></trkpt>
              <trkpt lat="31.2500" lon="121.4700"><ele>22</ele><time>2026-04-10T06:12:00Z</time><extensions><gpxtpx:hr>150</gpxtpx:hr></extensions></trkpt>
            </trkseg></trk></gpx>
        """.trimIndent()

        val gpxFirst = importer.importContent("coros_run.gpx", sampleGpx, 80.0).getOrThrow()
        assertEquals(1, gpxFirst.importedCount)
        assertEquals(0, gpxFirst.skippedDuplicates)
        assertEquals("GPX", gpxFirst.format)

        // Re-importing the exact same GPX must skip duplicate
        val gpxDup = importer.importContent("coros_run.gpx", sampleGpx, 80.0).getOrThrow()
        assertEquals(0, gpxDup.importedCount)
        assertEquals(1, gpxDup.skippedDuplicates)

        val sampleTcx = """
            <TrainingCenterDatabase>
              <Activities>
                <Activity Sport="Running">
                  <Id>2026-04-11T07:00:00Z</Id>
                  <Lap StartTime="2026-04-11T07:00:00Z">
                    <TotalTimeSeconds>2400</TotalTimeSeconds>
                    <DistanceMeters>8000</DistanceMeters>
                    <AverageHeartRateBpm><Value>156</Value></AverageHeartRateBpm>
                    <MaximumHeartRateBpm><Value>172</Value></MaximumHeartRateBpm>
                  </Lap>
                </Activity>
              </Activities>
            </TrainingCenterDatabase>
        """.trimIndent()
        val tcxRes = importer.importContent("coros_run.tcx", sampleTcx, 80.0).getOrThrow()
        assertEquals(1, tcxRes.importedCount)
        assertEquals("TCX", tcxRes.format)

        val sampleCsv = """
            Date,Title,Distance(km),Duration,Avg HR,Max HR
            2026-04-12,高驰周日长距离,12.5,01:05:00,149,163
        """.trimIndent()
        val csvRes = importer.importContent("coros_export.csv", sampleCsv, 80.0).getOrThrow()
        assertEquals(1, csvRes.importedCount)
        assertEquals("CSV", csvRes.format)

        assertEquals(3, db.runningDao().getAllRuns().size)
    }

    @Test
    fun `backup preview counts duplicates and corrupt JSON fails cleanly without modifying existing DB`() = runTest {
        seedDefaultProgram("2026-04-06")
        db.bodyRecoveryDao().upsertMeasurement(BodyMeasurementEntity(id = "bm_safe", dateIso = "2026-04-07", weightKg = 79.5))
        weeklyReportEngine.generateAndSaveWeeklyReport("2026-04-06")

        val exportedJson = backupManager.exportFullJson()
        val preview = backupManager.previewBackup(exportedJson).getOrThrow()
        assertEquals(com.example.data.backup.BodyOsBackupPayload.SUPPORTED_BACKUP_VERSION, preview.backupFormatVersion)
        assertEquals(BodyOsDatabase.CURRENT_VERSION, preview.dbSchemaVersion)
        // Includes bm_initial_baseline (2026-04-06) + bm_safe (2026-04-07)
        assertEquals(2, preview.bodyMeasurementCount)
        assertEquals(1, preview.weeklyReportCount)
        assertTrue("Expected duplicates detected against current DB", preview.detectedDuplicates >= 3)

        // Corrupt JSON must fail and leave existing data untouched
        val corruptResult = backupManager.importFullJson("{not valid json")
        assertTrue(corruptResult.isFailure)
        assertEquals(79.5, db.bodyRecoveryDao().getMeasurementForDateOnce("2026-04-07")!!.weightKg!!, 0.01)

        // Future incompatible version must fail
        val futureJson = exportedJson.replace(
            "\"backupFormatVersion\": ${com.example.data.backup.BodyOsBackupPayload.SUPPORTED_BACKUP_VERSION}",
            "\"backupFormatVersion\": 99"
        )
        val futureResult = backupManager.importFullJson(futureJson)
        assertTrue(futureResult.isFailure)
    }

    @Test
    fun `agent tools provide read-only analytics and block unconfirmed writes`() = runTest {
        seedDefaultProgram("2026-04-06")

        assertNotNull(agentTools.getUserProfile())
        assertNotNull(agentTools.getActivePlan().program)
        assertTrue(agentTools.getPlanHistory().isNotEmpty())

        val readiness = agentTools.evaluateTrainingReadiness("2026-04-06")
        assertTrue(readiness.isReadyForHighIntensity)

        val trainingSug = agentTools.generateTrainingSuggestion(FatigueLevel.FATIGUED, "2026-04-06")
        assertEquals(FatigueLevel.FATIGUED, trainingSug.fatigueLevel)

        // Generate a nutrition suggestion and verify userConfirmed=false is strictly blocked
        val nutSug = agentTools.generateNutritionSuggestion(todayIso = "2026-04-06")
        val blocked = agentTools.applyConfirmedSuggestion(nutSug.id, userConfirmed = false)
        assertFalse(blocked.success)
        assertEquals(SuggestionStatus.PENDING, blocked.appliedStatus)

        // With explicit userConfirmed=true it succeeds cleanly
        val applied = agentTools.applyConfirmedSuggestion(nutSug.id, userConfirmed = true)
        assertTrue(applied.success)
        assertEquals(SuggestionStatus.ACCEPTED, applied.appliedStatus)
    }
}
