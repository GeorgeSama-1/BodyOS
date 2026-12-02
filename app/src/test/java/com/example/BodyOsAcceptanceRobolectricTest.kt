package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupExportManager
import com.example.data.local.BodyOsDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.repository.MetricsRepository
import com.example.data.repository.NutritionRepository
import com.example.data.repository.TrainingRepository
import com.example.data.seed.InitialDataSeeder
import com.example.domain.engine.AdaptiveTrainingEngine
import com.example.domain.engine.DateUtils
import com.example.domain.engine.PlanEngine
import com.example.domain.model.FatigueLevel
import com.example.domain.model.MealType
import com.example.domain.model.NutritionRuleScope
import com.example.domain.model.PhaseType
import com.example.domain.model.ProgramStatus
import com.example.domain.model.WorkoutCategory
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end integration tests verifying all core BodyOS acceptance criteria on local Room + Repositories.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BodyOsAcceptanceRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: BodyOsDatabase
    private lateinit var dataStore: SettingsDataStore
    private lateinit var planEngine: PlanEngine
    private lateinit var seeder: InitialDataSeeder
    private lateinit var trainingRepo: TrainingRepository
    private lateinit var nutritionRepo: NutritionRepository
    private lateinit var metricsRepo: MetricsRepository
    private lateinit var backupManager: BackupExportManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, BodyOsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dataStore = SettingsDataStore(context)
        planEngine = PlanEngine(db.planDao())
        seeder = InitialDataSeeder(db, dataStore, planEngine)
        trainingRepo = TrainingRepository(db.planDao(), db.strengthDao(), db.runningDao(), dataStore)
        nutritionRepo = NutritionRepository(db.nutritionDao(), db.planDao(), db.profileDao())
        metricsRepo = MetricsRepository(db.bodyRecoveryDao(), db.profileDao(), db.nutritionDao(), nutritionRepo)
        backupManager = BackupExportManager(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `criterion 1 - idempotent seeding preserves null unknown fields and creates 12-week plan once`() = runTest {
        // First launch sequence: base seed -> needsOnboarding == true -> user confirms onboarding -> false
        seeder.ensureBaseDataSeeded("2026-11-30")
        assertFalse("Before confirmation onboardingCompleted must be false", db.profileDao().getSettingsOnce()!!.onboardingCompleted)

        seeder.completeOnboarding(startWith12WeekPlan = true, startDateIso = "2026-11-30")
        assertTrue("After confirmation onboardingCompleted must be true", db.profileDao().getSettingsOnce()!!.onboardingCompleted)

        // Re-running must be strictly idempotent
        seeder.ensureBaseDataSeeded("2026-11-30")
        seeder.completeOnboarding(startWith12WeekPlan = true, startDateIso = "2026-11-30")

        val profile = db.profileDao().getProfileOnce()!!
        assertEquals(80.0, profile.currentWeightKg, 0.01)
        assertEquals(178.0, profile.heightCm, 0.01)
        assertEquals(1768, profile.estimatedBmrKcal)
        assertNull("Unknown waist must be null, never 0", profile.initialWaistCm)
        assertNull("Unknown neck must be null, never 0", profile.initialNeckCm)
        assertNull("Unknown body fat must be null, never 0", profile.initialBodyFatPct)

        val squat = db.strengthDao().getExerciseById("ex_barbell_squat")!!
        assertNull("Unknown squat baseline weight must be null", squat.baselineWeightKg)

        val programs = db.planDao().getAllPrograms()
        assertEquals("Idempotent onboarding must only create 1 program", 1, programs.size)
        assertEquals(12, programs.first().plannedWeeks)
    }

    @Test
    fun `criterion 2 and 3 - extend 12w to 24w without losing data and switch to indefinite maintenance`() = runTest {
        seeder.completeOnboarding(startWith12WeekPlan = true, startDateIso = "2026-11-30")
        val prog = db.planDao().getActiveProgramOnce()!!
        val week1Workout = db.planDao().getScheduledForDateOnce("2026-11-30").first()

        // Mark week 1 workout completed
        val session = trainingRepo.startStrengthSession("2026-11-30", scheduledWorkout = week1Workout)
        trainingRepo.finishSession(session.id, "第一周完成")

        // Extend 12 -> 24 weeks
        val extended = planEngine.extendProgram(prog.id, additionalWeeks = 12, todayIso = "2026-12-01")!!
        assertEquals(24, extended.plannedWeeks)
        assertEquals(DateUtils.plusDays("2026-11-30", 24 * 7 - 1), extended.endDateIso)
        // Prior completed session & scheduled workout remain intact
        assertEquals("COMPLETED", db.planDao().getScheduledWorkoutById(week1Workout.id)!!.status)
        assertNotNull(db.strengthDao().getSessionByIdOnce(session.id))

        // Switch to indefinite weight maintenance
        val maintenance = planEngine.switchToIndefiniteProgram(
            startDateIso = "2027-05-17",
            phaseType = PhaseType.MAINTENANCE
        )
        assertTrue(maintenance.isIndefinite)
        assertNull(maintenance.endDateIso)
        assertEquals(ProgramStatus.COMPLETED.name, db.planDao().getProgramById(prog.id)!!.status)
    }

    @Test
    fun `criterion 4 - log nutrition and training with zero active programs`() = runTest {
        seeder.completeOnboarding(startWith12WeekPlan = false, startDateIso = "2026-11-30")
        assertNull(db.planDao().getActiveProgramOnce())

        // Log breakfast template without any program
        val count = nutritionRepo.applyMealTemplate("mt_breakfast_default", "2026-11-30", MealType.BREAKFAST)
        assertEquals(2, count)
        assertEquals(2, db.nutritionDao().getFoodLogsForDateOnce("2026-11-30").size)

        // Log free strength & run without any program
        val freeSession = trainingRepo.startStrengthSession("2026-11-30", title = "无计划自由上肢")
        trainingRepo.finishSession(freeSession.id)
        val run = trainingRepo.logRunningSession(
            dateIso = "2026-11-30", title = "自由轻松跑", runType = "EASY", customTypeName = null,
            distanceKm = 6.0, durationSec = 1920, avgHrBpm = 142, maxHrBpm = 154,
            cadenceSpm = 176, elevationGainM = 20, rpe = 5.0, weightKgForKcalEstimate = 80.0,
            isPb = false, pbCategory = null, notes = ""
        )
        assertNotNull(run)
        assertEquals(1, db.runningDao().getAllRuns().size)
    }

    @Test
    fun `criterion 5, 6 and 10 - adjust bench press to 50kgx4x12 without altering plan and resume unfinished workout`() = runTest {
        seeder.completeOnboarding(startWith12WeekPlan = true, startDateIso = "2026-11-30")
        val mondayStrength = db.planDao().getScheduledForDateOnce("2026-11-30")
            .first { it.category == WorkoutCategory.STRENGTH.name }

        val origPrescriptions = db.strengthDao().getPrescriptionsForTemplateOnce(PlanEngine.TPL_UPPER_A)
        assertEquals(70.0, origPrescriptions.first().plannedWeightKg!!, 0.01)

        // Start session and apply FATIGUED adaptive plan (50kg x 4 x 12)
        val session = trainingRepo.startStrengthSession("2026-11-30", scheduledWorkout = mondayStrength)
        val fatiguedRec = AdaptiveTrainingEngine.recommend(FatigueLevel.FATIGUED)
        trainingRepo.applyAdaptiveRecommendation(session.id, fatiguedRec, 2, 6.0, 4, 52, true, "")

        val benchSets = db.strengthDao().getSetsForSessionOnce(session.id)
            .filter { it.exerciseId == "ex_barbell_bench" }
        assertEquals(4, benchSets.size)
        benchSets.forEach { set ->
            assertEquals(50.0, set.actualWeightKg!!, 0.01)
            // Mark first two completed, leave remaining in progress to simulate mid-workout exit!
            if (set.setOrder <= 2) {
                trainingRepo.upsertSet(set.copy(actualReps = 12, isCompleted = true))
            }
        }

        // Criterion 6: Original template prescription MUST remain 70kg
        val prescriptionAfter = db.strengthDao().getPrescriptionsForTemplateOnce(PlanEngine.TPL_UPPER_A)
        assertEquals(70.0, prescriptionAfter.first().plannedWeightKg!!, 0.01)

        // Criterion 10: Simulate relaunch lookup of unfinished workout
        val resumed = db.strengthDao().getActiveSessionOnce()
        assertNotNull("Unfinished workout must survive app exit", resumed)
        assertEquals(session.id, resumed!!.id)
        val restoredSets = db.strengthDao().getSetsForSessionOnce(resumed.id)
            .filter { it.exerciseId == "ex_barbell_bench" && it.isCompleted }
        assertEquals(2, restoredSets.size)
    }

    @Test
    fun `criterion 7 - move today run workout to tomorrow`() = runTest {
        seeder.completeOnboarding(startWith12WeekPlan = true, startDateIso = "2026-11-30")
        val todayRun = db.planDao().getScheduledForDateOnce("2026-11-30")
            .first { it.category == WorkoutCategory.RUNNING.name }

        planEngine.moveScheduledWorkout(todayRun.id, "2026-12-01")

        val remainingTodayRuns = db.planDao().getScheduledForDateOnce("2026-11-30")
            .filter { it.category == WorkoutCategory.RUNNING.name }
        val tomorrowRuns = db.planDao().getScheduledForDateOnce("2026-12-01")
            .filter { it.id == todayRun.id }
        assertTrue(remainingTodayRuns.isEmpty())
        assertEquals(1, tomorrowRuns.size)
    }

    @Test
    fun `criterion 8 and 9 - editing protein target or food nutrition does NOT mutate historical records`() = runTest {
        seeder.ensureBaseDataSeeded("2026-11-29")

        // Criterion 8: Materialize yesterday's target (170g protein)
        val yesterdayResolved = nutritionRepo.resolveAndSyncTargetForDate("2026-11-29", todayIso = "2026-11-29")
        assertEquals(170, yesterdayResolved.targetProteinG)

        // Next day (2026-11-30): update protein target to 190g effective from 2026-11-30
        nutritionRepo.saveTargetRuleEffectiveFrom(
            scope = NutritionRuleScope.GLOBAL_DEFAULT,
            scopeKey = "DEFAULT",
            label = "提升蛋白目标",
            caloriesKcal = 2750,
            proteinG = 190,
            carbsG = 330,
            fatG = 74,
            effectiveFromDateIso = "2026-11-30"
        )
        // Turn off carb cycling so global default applies cleanly
        nutritionRepo.setCarbCyclingEnabled(false, todayIso = "2026-11-30")

        val pastTargetCheck = nutritionRepo.resolveAndSyncTargetForDate("2026-11-29", todayIso = "2026-11-30")
        val todayTargetCheck = nutritionRepo.resolveAndSyncTargetForDate("2026-11-30", todayIso = "2026-11-30")
        assertEquals("Past protein target MUST stay 170g", 170, pastTargetCheck.targetProteinG)
        assertEquals("Today protein target MUST update to 190g", 190, todayTargetCheck.targetProteinG)

        // Criterion 9: Log meat bun yesterday, then edit meat bun calories in food DB
        val meatBun = db.nutritionDao().getFoodById("food_meat_bun")!!
        val logged = nutritionRepo.logFoodItem("2026-11-29", MealType.BREAKFAST, meatBun, 2.0, "个")!!
        val originalKcal = logged.snapshotCaloriesKcal

        // Update food database entry to completely different calories
        nutritionRepo.saveFood(meatBun.copy(kcalPer100g = 500.0))

        val historicalLog = db.nutritionDao().getFoodLogsForDateOnce("2026-11-29").first { it.id == logged.id }
        assertEquals("Historical food log calories MUST remain unchanged", originalKcal, historicalLog.snapshotCaloriesKcal, 0.01)
    }

    @Test
    fun `criterion 12 - export full JSON and restore cleanly to fresh database with dedup`() = runTest {
        seeder.completeOnboarding(startWith12WeekPlan = true, startDateIso = "2026-11-30")
        nutritionRepo.logManualNutrition("2026-11-30", MealType.LUNCH, "牛肉饭", 650.0, 42.0, 78.0, 16.0)
        trainingRepo.logRunningSession(
            dateIso = "2026-11-30", title = "恢复测试跑", runType = "EASY", customTypeName = null,
            distanceKm = 8.0, durationSec = 2400, avgHrBpm = 148, maxHrBpm = 160,
            cadenceSpm = 178, elevationGainM = 35, rpe = 6.0, weightKgForKcalEstimate = 80.0,
            isPb = false, pbCategory = null, notes = "backup test"
        )

        val backupJson = backupManager.exportFullJson()
        assertTrue(backupJson.contains("牛肉饭"))
        assertTrue(backupJson.contains("恢复测试跑"))

        // Simulate fresh reinstall database
        val freshDb = Room.inMemoryDatabaseBuilder(context, BodyOsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val freshBackupManager = BackupExportManager(freshDb)
            val restore1 = freshBackupManager.importFullJson(backupJson)
            assertTrue(restore1.isSuccess)
            assertEquals(1, freshDb.runningDao().getAllRuns().size)
            assertEquals("牛肉饭", freshDb.nutritionDao().getFoodLogsForDateOnce("2026-11-30").first().foodNameSnapshot)
            assertEquals(1, freshDb.planDao().getAllPrograms().size)

            // Re-importing same backup should deduplicate existing logs/runs without throwing
            val restore2 = freshBackupManager.importFullJson(backupJson, overwriteExisting = false)
            assertTrue(restore2.isSuccess)
            assertTrue(restore2.getOrNull()!!.skippedDuplicates >= 2)
            assertEquals(1, freshDb.runningDao().getAllRuns().size)
        } finally {
            freshDb.close()
        }
    }
}
