package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BodyOsDatabase
import com.example.data.local.entity.AdaptiveRuleEntity
import com.example.data.local.entity.ExternalSourceLinkEntity
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Verifies real non-destructive Room schema migration v3 -> v4 using the exported v3 schema file
 * (`app/schemas/com.example.data.local.BodyOsDatabase/3.json`), ensuring 100% v3 user data preservation
 * and full Room schema validation of all v4 tables and columns.
 */
@RunWith(RobolectricTestRunner::class)
class DatabaseMigrationV3ToV4RobolectricTest {

    private val dbName = "bodyos_migration_v3_v4_test.db"

    @After
    fun cleanup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.deleteDatabase(dbName)
    }

    @Test
    fun migration3To4_preservesV3DataAndCreatesV4Tables() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.deleteDatabase(dbName)

        // 1. Read exported v3 schema JSON (or build authentic v3 from exported 2.json + MIGRATION_2_3)
        val v3SchemaFile = listOf(
            File("schemas/com.example.data.local.BodyOsDatabase/3.json"),
            File("app/schemas/com.example.data.local.BodyOsDatabase/3.json")
        ).firstOrNull { it.exists() }
        val v2SchemaFile = listOf(
            File("schemas/com.example.data.local.BodyOsDatabase/2.json"),
            File("app/schemas/com.example.data.local.BodyOsDatabase/2.json")
        ).firstOrNull { it.exists() }
        val baseSchemaFile = v3SchemaFile ?: v2SchemaFile
        val applyMigration2To3 = v3SchemaFile == null
        assertNotNull("Expected exported Room 3.json or 2.json schema file to exist", baseSchemaFile)

        val schemaJson = JSONObject(baseSchemaFile!!.readText())
        val dbObj = schemaJson.getJSONObject("database")
        val entities = dbObj.getJSONArray("entities")
        val setupQueries = dbObj.optJSONArray("setupQueries")

        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    for (i in 0 until entities.length()) {
                        val entity = entities.getJSONObject(i)
                        val tableName = entity.getString("tableName")
                        val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                        db.execSQL(createSql)
                        val indices = entity.optJSONArray("indices")
                        if (indices != null) {
                            for (j in 0 until indices.length()) {
                                val idxSql = indices.getJSONObject(j).getString("createSql")
                                    .replace("\${TABLE_NAME}", tableName)
                                db.execSQL(idxSql)
                            }
                        }
                    }
                    if (setupQueries != null) {
                        for (i in 0 until setupQueries.length()) {
                            db.execSQL(setupQueries.getString(i))
                        }
                    }
                    if (applyMigration2To3) {
                        BodyOsDatabase.MIGRATION_2_3.migrate(db)
                    }
                    // Seed authentic v3 records before migration
                    db.execSQL(
                        """
                        INSERT INTO running_sessions (
                            id, scheduledWorkoutId, programId, dateIso, title, runType, customTypeName,
                            distanceKm, durationSec, avgPaceSecPerKm, avgHrBpm, maxHrBpm, cadenceSpm,
                            elevationGainM, rpe, estimatedCaloriesKcal, isPb, pbCategory, notes,
                            isArchived, dataSource, externalRecordId, dedupKey, importedAt, isUserModified,
                            createdAt, updatedAt
                        ) VALUES (
                            'v3_run_1', NULL, NULL, '2026-04-01', 'V3 历史轻松跑', 'EASY', NULL,
                            10.0, 2950, 295, 152, 166, 178,
                            45, 6.0, 650, 0, NULL, 'V3 原有备注',
                            0, 'USER_MANUAL', NULL, 'legacy_key_1', NULL, 0,
                            1700000000000, 1700000000000
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO body_measurements (
                            id, dateIso, weightKg, waistCm, neckCm, chestCm, hipCm, thighCm,
                            bodyFatPct, isBodyFatEstimated, restingHrBpm, sleepHours, sleepQuality,
                            subjectiveFatigue, dailySteps, localPhotoUri, customMetricsJson, notes,
                            dataSource, externalRecordId, dedupKey, importedAt, isUserModified,
                            isArchived, createdAt, updatedAt
                        ) VALUES (
                            'v3_body_1', '2026-04-01', 79.4, 83.5, NULL, NULL, NULL, NULL,
                            NULL, 0, 47, 7.5, 4, 2, 11200, NULL, '{}', 'V3 晨重',
                            'USER_MANUAL', NULL, NULL, NULL, 1,
                            0, 1700000000000, 1700000000000
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val rawHelper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        rawHelper.writableDatabase.close()
        rawHelper.close()

        // 2. Open with Room v4 + MIGRATION_3_4 (triggers Room's strict TableInfo schema validator)
        val migratedDb = Room.databaseBuilder(ctx, BodyOsDatabase::class.java, dbName)
            .addMigrations(*BodyOsDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()

        try {
            val runs = migratedDb.runningDao().getAllRuns()
            assertEquals(1, runs.size)
            assertEquals("v3_run_1", runs.first().id)
            assertEquals("V3 历史轻松跑", runs.first().title)
            assertEquals(10.0, runs.first().distanceKm, 0.001)
            assertEquals("LOCAL_ONLY", runs.first().syncStatus)
            assertEquals("SPM", runs.first().cadenceUnit)

            val measurements = migratedDb.bodyRecoveryDao().getAllMeasurements()
            assertEquals(1, measurements.size)
            assertEquals(79.4, measurements.first().weightKg!!, 0.001)
            assertTrue(measurements.first().isUserModified)

            // 3. Verify newly created v4 tables are writable and queryable
            migratedDb.ingestionDao().upsertLink(
                ExternalSourceLinkEntity(
                    id = "link_1",
                    entityType = "RUNNING_SESSION",
                    internalEntityId = "v3_run_1",
                    source = "FIT_IMPORT",
                    externalRecordId = "fit:test:1"
                )
            )
            assertEquals(1, migratedDb.ingestionDao().getLinksForEntityOnce("v3_run_1", "RUNNING_SESSION").size)

            migratedDb.adaptiveRuleDao().upsertRule(
                AdaptiveRuleEntity(
                    id = "rule_v4_1",
                    name = "疼痛保护规则",
                    priorityTier = "SAFETY",
                    priority = 100
                )
            )
            assertEquals(1, migratedDb.adaptiveRuleDao().getEnabledRulesOnce().size)
        } finally {
            migratedDb.close()
        }
    }
}
