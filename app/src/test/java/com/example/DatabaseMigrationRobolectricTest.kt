package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BodyOsDatabase
import com.example.data.local.entity.AdaptiveExerciseTemplateEntity
import com.example.data.local.entity.DailyNutritionMetaEntity
import com.example.data.local.entity.FoodServingOptionEntity
import com.example.data.local.entity.WeeklyReportEntity
import com.example.domain.model.FatigueLevel
import com.example.domain.model.NutritionLogCompleteness
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Real SQLite Room migration test (v2 -> v3).
 * Bootstraps an actual on-disk SQLite v2 database from Room's exported 2.json schema,
 * seeds realistic v2 user records, migrates using BodyOsDatabase.MIGRATION_2_3,
 * lets Room perform full v3 schema validation, and verifies 100% data survival plus new v3 tables.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseMigrationRobolectricTest {

    @Test
    fun `migration 2 to 3 preserves all existing v2 user data and validates v3 schema`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_v2_to_v3_test.db"
        context.deleteDatabase(dbName)

        val schemaFile = listOf(
            File("schemas/com.example.data.local.BodyOsDatabase/2.json"),
            File("app/schemas/com.example.data.local.BodyOsDatabase/2.json")
        ).firstOrNull { it.exists() }
        assertNotNull("Expected exported Room v2 schema 2.json to exist", schemaFile)

        val rootJson = JSONObject(schemaFile!!.readText())
        val dbJson = rootJson.getJSONObject("database")
        val entities = dbJson.getJSONArray("entities")
        val setupQueries = dbJson.getJSONArray("setupQueries")

        // 1. Create a real SQLite v2 database matching Room's exact 2.json schema
        val v2Helper = object : SQLiteOpenHelper(context, dbName, null, 2) {
            override fun onCreate(db: SQLiteDatabase) {
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val tableName = entity.getString("tableName")
                    val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                    db.execSQL(createSql)
                    val indices = entity.optJSONArray("indices")
                    if (indices != null) {
                        for (j in 0 until indices.length()) {
                            val idxSql = indices.getJSONObject(j)
                                .getString("createSql")
                                .replace("\${TABLE_NAME}", tableName)
                            db.execSQL(idxSql)
                        }
                    }
                }
                for (i in 0 until setupQueries.length()) {
                    db.execSQL(setupQueries.getString(i))
                }
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val rawV2 = v2Helper.writableDatabase
        // 2. Insert real v2 user records into tables modified by MIGRATION_2_3
        rawV2.execSQL(
            """
            INSERT INTO app_settings (
                id, themeMode, weightUnit, distanceUnit, carbCyclingEnabled,
                defaultRestSeconds, activeHrZoneModel, adaptivePromptBeforeWorkout,
                visibleTrendChartsCsv, onboardingCompleted, updatedAt
            ) VALUES (
                'default_settings', 'DARK', 'KG', 'KM', 1,
                120, 'LTHR_PERCENT', 1,
                'weight,calories', 1, 1700000000000
            )
            """.trimIndent()
        )
        rawV2.execSQL(
            """
            INSERT INTO foods (
                id, name, brand, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g,
                fiberPer100g, defaultServingAmount, defaultServingUnit, gramsPerUnit,
                weightState, sourceLabel, isEstimated, isFavorite, useCount, isCustom,
                isArchived, createdAt, updatedAt
            ) VALUES (
                'food_v2_egg', '鸡蛋', '', 144.0, 13.0, 1.1, 9.5,
                0.0, 1.0, '个', 55.0,
                'COOKED', '参考估算', 1, 1, 12, 0,
                0, 1700000000000, 1700000000000
            )
            """.trimIndent()
        )
        rawV2.execSQL(
            """
            INSERT INTO workout_sessions (
                id, scheduledWorkoutId, workoutTemplateId, programId, title, dateIso,
                status, fatigueLevel, preWorkoutEnergy, preWorkoutSleepHours,
                preWorkoutSoreness, preWorkoutRestingHr, ranEarlierToday, discomfortNotes,
                adaptiveStrategyApplied, startedAt, pausedElapsedSec, durationSec,
                finishedAt, notes, isArchived, dataSource, createdAt, updatedAt
            ) VALUES (
                'sess_v2_1', NULL, 'wt_upper_a', NULL, '历史v2上肢训练', '2026-03-10',
                'COMPLETED', 'FATIGUED', 3, 7.2,
                2, 48, 0, '',
                '疲劳降重', 1700000000000, 0, 2400,
                1700002400000, '老版本保留记录', 0, 'USER_MANUAL', 1700000000000, 1700002400000
            )
            """.trimIndent()
        )
        rawV2.execSQL(
            """
            INSERT INTO running_sessions (
                id, scheduledWorkoutId, programId, dateIso, title, runType,
                customTypeName, distanceKm, durationSec, avgPaceSecPerKm,
                avgHrBpm, maxHrBpm, cadenceSpm, elevationGainM, rpe,
                estimatedCaloriesKcal, isPb, pbCategory, notes, isArchived,
                dataSource, createdAt, updatedAt
            ) VALUES (
                'run_v2_1', NULL, NULL, '2026-03-11', '历史v2轻松跑', 'EASY',
                NULL, 8.0, 2400, 300,
                148, 160, 178, 35, 5.0,
                640, 0, NULL, '老版本跑步', 0,
                'USER_MANUAL', 1700000000000, 1700000000000
            )
            """.trimIndent()
        )
        rawV2.execSQL(
            """
            INSERT INTO body_measurements (
                id, dateIso, weightKg, waistCm, neckCm, chestCm, hipCm, thighCm,
                bodyFatPct, isBodyFatEstimated, restingHrBpm, sleepHours, sleepQuality,
                subjectiveFatigue, dailySteps, localPhotoUri, customMetricsJson, notes,
                dataSource, isArchived, createdAt, updatedAt
            ) VALUES (
                'bm_v2_1', '2026-03-11', 79.2, 84.5, NULL, NULL, NULL, NULL,
                NULL, 0, 47, 7.5, 4,
                2, 4200, NULL, '{}', '老版本体重记录',
                'USER_MANUAL', 0, 1700000000000, 1700000000000
            )
            """.trimIndent()
        )
        rawV2.execSQL(
            """
            INSERT INTO adjustment_rules (
                id, name, minDaysRequired, minWeightEntriesRequired, minFoodLogDaysRequired,
                targetWeeklyLossMinKg, targetWeeklyLossMaxKg, rapidLossThresholdKgPerWeek,
                waistDropToleranceCm, decreaseStepMinKcal, decreaseStepMaxKcal, increaseStepKcal,
                protectStrengthDropPct, highFatigueDaysThreshold, isActive, updatedAt
            ) VALUES (
                'default_cut_rule', '减脂规则', 14, 6, 10,
                0.25, 0.45, 0.70,
                0.5, 100, 150, 150,
                5.0, 4, 1, 1700000000000
            )
            """.trimIndent()
        )
        rawV2.close()
        v2Helper.close()

        // 3. Open the exact same on-disk database with Room v3 + MIGRATION_2_3
        val migratedDb = Room.databaseBuilder(context, BodyOsDatabase::class.java, dbName)
            .addMigrations(*BodyOsDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()

        try {
            // Triggers migration & Room's strict full v3 schema validation!
            val settings = migratedDb.profileDao().getSettingsOnce()
            assertNotNull(settings)
            assertEquals("DARK", settings!!.themeMode)
            assertEquals(2.5, settings.weightIncrementKg, 0.01)
            assertEquals(1, settings.weekStartDayOfWeek)

            val food = migratedDb.nutritionDao().getFoodById("food_v2_egg")
            assertNotNull(food)
            assertEquals("鸡蛋", food!!.name)
            assertEquals("常见食物", food.category)

            val session = migratedDb.strengthDao().getSessionByIdOnce("sess_v2_1")
            assertNotNull(session)
            assertEquals("历史v2上肢训练", session!!.title)
            assertEquals("PLANNED_COMPLETED", session.completionTag)

            val runs = migratedDb.runningDao().getAllRuns()
            assertEquals(1, runs.size)
            assertEquals(8.0, runs.first().distanceKm, 0.01)
            assertEquals(false, runs.first().isUserModified)

            val measurements = migratedDb.bodyRecoveryDao().getAllMeasurements()
            assertEquals(1, measurements.size)
            assertEquals(79.2, measurements.first().weightKg!!, 0.01)

            val rule = migratedDb.bodyRecoveryDao().getActiveRuleOnce()
            assertNotNull(rule)
            assertEquals(1600, rule!!.minCaloriesFloorKcal)
            assertEquals(14, rule.minDaysBetweenAdjustments)

            // 4. Verify all 4 new v3 tables work cleanly after migration
            migratedDb.nutritionDao().upsertFoodServing(
                FoodServingOptionEntity(id = "fs_mig_1", foodId = "food_v2_egg", label = "1个(55g)", gramsEquivalent = 55.0, isDefault = true)
            )
            assertEquals(1, migratedDb.nutritionDao().getServingsForFoodOnce("food_v2_egg").size)

            migratedDb.nutritionDao().upsertDailyMeta(
                DailyNutritionMetaEntity(dateIso = "2026-03-11", completenessStatus = NutritionLogCompleteness.COMPLETE.name)
            )
            assertEquals("COMPLETE", migratedDb.nutritionDao().getDailyMetaOnce("2026-03-11")?.completenessStatus)

            migratedDb.strengthDao().upsertAdaptiveTemplate(
                AdaptiveExerciseTemplateEntity(
                    id = "at_mig_1",
                    exerciseId = "ex_barbell_bench",
                    fatigueLevel = FatigueLevel.FATIGUED.name,
                    planLabel = "迁移后疲劳模板",
                    weightKg = 50.0,
                    sets = 4,
                    repsMin = 10,
                    repsMax = 12
                )
            )
            assertTrue(migratedDb.strengthDao().getAllActiveAdaptiveTemplatesOnce().any { it.id == "at_mig_1" })

            migratedDb.bodyRecoveryDao().upsertWeeklyReport(
                WeeklyReportEntity(id = "wr_mig_1", weekStartIso = "2026-03-09", weekEndIso = "2026-03-15", totalRunKm = 8.0)
            )
            assertEquals(1, migratedDb.bodyRecoveryDao().getReportsForWeekOnce("2026-03-09").size)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
