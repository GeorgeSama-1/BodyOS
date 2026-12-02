package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.AdaptiveRuleDao
import com.example.data.local.dao.AiAgentDao
import com.example.data.local.dao.BodyRecoveryDao
import com.example.data.local.dao.IngestionDao
import com.example.data.local.dao.NutritionDao
import com.example.data.local.dao.PlanDao
import com.example.data.local.dao.ProfileDao
import com.example.data.local.dao.RunningDao
import com.example.data.local.dao.StrengthDao
import com.example.data.local.entity.AdaptiveExerciseTemplateEntity
import com.example.data.local.entity.AdaptiveRuleEntity
import com.example.data.local.entity.AdaptiveRuleVersionEntity
import com.example.data.local.entity.AdjustmentRuleEntity
import com.example.data.local.entity.AdjustmentSuggestionEntity
import com.example.data.local.entity.AiConversationEntity
import com.example.data.local.entity.AiMemoryEntity
import com.example.data.local.entity.AiMessageEntity
import com.example.data.local.entity.AiPrivacyConfigEntity
import com.example.data.local.entity.AiProviderConfigEntity
import com.example.data.local.entity.AiRunTraceEntity
import com.example.data.local.entity.AiSuggestionProposalEntity
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.DailyNutritionMetaEntity
import com.example.data.local.entity.DailyNutritionTargetEntity
import com.example.data.local.entity.DataConflictQueueEntity
import com.example.data.local.entity.DeletedExternalRecordEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.ExercisePrescriptionEntity
import com.example.data.local.entity.ExternalSourceLinkEntity
import com.example.data.local.entity.FoodEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.FoodServingOptionEntity
import com.example.data.local.entity.GoalEntity
import com.example.data.local.entity.HeartRateZoneConfigEntity
import com.example.data.local.entity.ImportBatchEntity
import com.example.data.local.entity.MealTemplateEntity
import com.example.data.local.entity.MealTemplateItemEntity
import com.example.data.local.entity.NutritionTargetEntity
import com.example.data.local.entity.PlanRevisionEntity
import com.example.data.local.entity.PlanTemplateEntity
import com.example.data.local.entity.ProgramEntity
import com.example.data.local.entity.ProgramPhaseEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.RunningSessionDetailEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.data.local.entity.SyncCursorEntity
import com.example.data.local.entity.UserProfileEntity
import com.example.data.local.entity.WeeklyReportEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.data.local.entity.WorkoutTemplateEntity

@Database(
    entities = [
        UserProfileEntity::class,
        GoalEntity::class,
        AppSettingsEntity::class,
        PlanTemplateEntity::class,
        ProgramEntity::class,
        ProgramPhaseEntity::class,
        WorkoutTemplateEntity::class,
        ScheduledWorkoutEntity::class,
        PlanRevisionEntity::class,
        ExerciseEntity::class,
        ExercisePrescriptionEntity::class,
        WorkoutSessionEntity::class,
        WorkoutSetEntity::class,
        AdaptiveExerciseTemplateEntity::class,
        RunningSessionEntity::class,
        HeartRateZoneConfigEntity::class,
        FoodEntity::class,
        FoodServingOptionEntity::class,
        MealTemplateEntity::class,
        MealTemplateItemEntity::class,
        FoodLogEntity::class,
        NutritionTargetEntity::class,
        DailyNutritionTargetEntity::class,
        DailyNutritionMetaEntity::class,
        BodyMeasurementEntity::class,
        RecoveryLogEntity::class,
        AdjustmentRuleEntity::class,
        AdjustmentSuggestionEntity::class,
        WeeklyReportEntity::class,
        // V4 additions (V1.4 Ingestion & Sync, V1.5 Rule Engine, V2.0 AI Agent)
        ExternalSourceLinkEntity::class,
        RunningSessionDetailEntity::class,
        ImportBatchEntity::class,
        DataConflictQueueEntity::class,
        DeletedExternalRecordEntity::class,
        SyncCursorEntity::class,
        AdaptiveRuleEntity::class,
        AdaptiveRuleVersionEntity::class,
        AiProviderConfigEntity::class,
        AiPrivacyConfigEntity::class,
        AiMemoryEntity::class,
        AiConversationEntity::class,
        AiMessageEntity::class,
        AiRunTraceEntity::class,
        AiSuggestionProposalEntity::class
    ],
    version = BodyOsDatabase.CURRENT_VERSION,
    exportSchema = true
)
abstract class BodyOsDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun planDao(): PlanDao
    abstract fun strengthDao(): StrengthDao
    abstract fun runningDao(): RunningDao
    abstract fun nutritionDao(): NutritionDao
    abstract fun bodyRecoveryDao(): BodyRecoveryDao
    abstract fun ingestionDao(): IngestionDao
    abstract fun adaptiveRuleDao(): AdaptiveRuleDao
    abstract fun aiAgentDao(): AiAgentDao

    companion object {
        const val DATABASE_NAME = "bodyos_local.db"
        const val CURRENT_VERSION = 4

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_body_measurements_dateIso ON body_measurements(dateIso)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_food_logs_dateIso ON food_logs(dateIso)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE app_settings ADD COLUMN todayModuleOrderCsv TEXT NOT NULL DEFAULT 'program,nutrition,quick_actions,weight_trend,suggestion,workouts,recovery'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN hiddenTodayModulesCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN weekStartDayOfWeek INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN reviewDayOfWeek INTEGER NOT NULL DEFAULT 7")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN weightIncrementKg REAL NOT NULL DEFAULT 2.5")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN secondaryMuscleWeight REAL NOT NULL DEFAULT 0.5")

                db.execSQL("ALTER TABLE foods ADD COLUMN aliases TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE foods ADD COLUMN category TEXT NOT NULL DEFAULT '常见食物'")

                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN completionTag TEXT NOT NULL DEFAULT 'PLANNED_COMPLETED'")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN adjustmentReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN adjustedAt INTEGER")

                db.execSQL("ALTER TABLE running_sessions ADD COLUMN externalRecordId TEXT")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN dedupKey TEXT")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN importedAt INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN isUserModified INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE body_measurements ADD COLUMN externalRecordId TEXT")
                db.execSQL("ALTER TABLE body_measurements ADD COLUMN dedupKey TEXT")
                db.execSQL("ALTER TABLE body_measurements ADD COLUMN importedAt INTEGER")
                db.execSQL("ALTER TABLE body_measurements ADD COLUMN isUserModified INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE adjustment_rules ADD COLUMN targetPhaseType TEXT NOT NULL DEFAULT 'FAT_LOSS'")
                db.execSQL("ALTER TABLE adjustment_rules ADD COLUMN minCaloriesFloorKcal INTEGER NOT NULL DEFAULT 1600")
                db.execSQL("ALTER TABLE adjustment_rules ADD COLUMN minDaysBetweenAdjustments INTEGER NOT NULL DEFAULT 14")
                db.execSQL("ALTER TABLE adjustment_rules ADD COLUMN ruleVersion TEXT NOT NULL DEFAULT 'v1.3'")

                db.execSQL("ALTER TABLE adjustment_suggestions ADD COLUMN suggestionType TEXT NOT NULL DEFAULT 'CALORIE_ADJUSTMENT'")
                db.execSQL("ALTER TABLE adjustment_suggestions ADD COLUMN analysisWindowLabel TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE adjustment_suggestions ADD COLUMN dataCompletenessPct INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE adjustment_suggestions ADD COLUMN riskWarning TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE adjustment_suggestions ADD COLUMN ruleVersion TEXT NOT NULL DEFAULT 'v1.3'")
                db.execSQL("ALTER TABLE adjustment_suggestions ADD COLUMN suggestedProteinG INTEGER")
                db.execSQL("ALTER TABLE adjustment_suggestions ADD COLUMN suggestedCarbsG INTEGER")
                db.execSQL("ALTER TABLE adjustment_suggestions ADD COLUMN suggestedFatG INTEGER")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `food_servings` (
                        `id` TEXT NOT NULL,
                        `foodId` TEXT NOT NULL,
                        `label` TEXT NOT NULL,
                        `gramsEquivalent` REAL,
                        `isDefault` INTEGER NOT NULL,
                        `orderIndex` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`foodId`) REFERENCES `foods`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_food_servings_foodId` ON `food_servings` (`foodId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_nutrition_meta` (
                        `dateIso` TEXT NOT NULL,
                        `completenessStatus` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`dateIso`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `adaptive_exercise_templates` (
                        `id` TEXT NOT NULL,
                        `exerciseId` TEXT NOT NULL,
                        `fatigueLevel` TEXT NOT NULL,
                        `planLabel` TEXT NOT NULL,
                        `weightKg` REAL,
                        `relativeWeightScale` REAL,
                        `sets` INTEGER NOT NULL,
                        `repsMin` INTEGER NOT NULL,
                        `repsMax` INTEGER NOT NULL,
                        `targetRir` REAL,
                        `restSeconds` INTEGER NOT NULL,
                        `orderIndex` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_adaptive_exercise_templates_exerciseId` ON `adaptive_exercise_templates` (`exerciseId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_adaptive_exercise_templates_fatigueLevel` ON `adaptive_exercise_templates` (`fatigueLevel`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `weekly_reports` (
                        `id` TEXT NOT NULL,
                        `weekStartIso` TEXT NOT NULL,
                        `weekEndIso` TEXT NOT NULL,
                        `isRecalculated` INTEGER NOT NULL,
                        `originalReportId` TEXT,
                        `ruleVersion` TEXT NOT NULL,
                        `avgWeightKg` REAL,
                        `prevAvgWeightKg` REAL,
                        `weightDeltaKg` REAL,
                        `waistDeltaCm` REAL,
                        `avgDailyCalories` REAL,
                        `avgDailyProteinG` REAL,
                        `avgDailyCarbsG` REAL,
                        `avgDailyFatG` REAL,
                        `calorieTargetDiffAvg` REAL,
                        `completeFoodDays` INTEGER NOT NULL,
                        `totalRunKm` REAL NOT NULL,
                        `runCount` INTEGER NOT NULL,
                        `totalRunDurationSec` INTEGER NOT NULL,
                        `strengthCount` INTEGER NOT NULL,
                        `strengthWorkingSets` INTEGER NOT NULL,
                        `adaptiveAdjustedSessions` INTEGER NOT NULL,
                        `avgSleepHours` REAL,
                        `avgRestingHr` REAL,
                        `restDaysCount` INTEGER NOT NULL,
                        `suggestionsJson` TEXT NOT NULL,
                        `summaryJson` TEXT NOT NULL,
                        `userReflectionNotes` TEXT NOT NULL,
                        `generatedAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_weekly_reports_weekStartIso` ON `weekly_reports` (`weekStartIso`)")
            }
        }

        /**
         * Non-destructive migration from v3 to v4 (V1.4-V2.0):
         * - Preserves 100% of existing v3 user records.
         * - Adds timing, power, multi-source provenance, field-level edit protection, and batch columns
         *   to running_sessions and body_measurements.
         * - Adds 15 new tables for unified ingestion, FIT/HC sync, conflict resolution,
         *   visual adaptive rule engine, and optional AI Agent runtime.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. running_sessions additive columns
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN startTimeEpochMs INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN endTimeEpochMs INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN timezoneOffsetSec INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN timerDurationSec INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN elapsedDurationSec INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN movingDurationSec INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN avgPowerWatts INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN maxPowerWatts INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN elevationLossM INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN deviceCaloriesKcal INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN cadenceUnit TEXT NOT NULL DEFAULT 'SPM'")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN userModifiedFieldsCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN sourceAppName TEXT")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN sourceDeviceName TEXT")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN lastSyncedAt INTEGER")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN externalVersion TEXT")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN rawFileHash TEXT")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN importBatchId TEXT")
                db.execSQL("ALTER TABLE running_sessions ADD COLUMN originalFieldValuesJson TEXT NOT NULL DEFAULT '{}'")

                // 2. body_measurements additive columns
                db.execSQL("ALTER TABLE body_measurements ADD COLUMN userModifiedFieldsCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE body_measurements ADD COLUMN sourceAppName TEXT")
                db.execSQL("ALTER TABLE body_measurements ADD COLUMN sourceDeviceName TEXT")
                db.execSQL("ALTER TABLE body_measurements ADD COLUMN lastSyncedAt INTEGER")
                db.execSQL("ALTER TABLE body_measurements ADD COLUMN externalVersion TEXT")
                db.execSQL("ALTER TABLE body_measurements ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE body_measurements ADD COLUMN importBatchId TEXT")
                db.execSQL("ALTER TABLE body_measurements ADD COLUMN originalFieldValuesJson TEXT NOT NULL DEFAULT '{}'")

                // 3. external_source_links
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `external_source_links` (
                        `id` TEXT NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `internalEntityId` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `sourceApp` TEXT,
                        `sourceDevice` TEXT,
                        `externalRecordId` TEXT,
                        `fileHash` TEXT,
                        `externalVersion` TEXT,
                        `originalTimeEpochMs` INTEGER,
                        `importedAt` INTEGER NOT NULL,
                        `lastSyncedAt` INTEGER NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `importBatchId` TEXT,
                        `fieldOwnershipJson` TEXT NOT NULL,
                        `rawSummaryJson` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_external_source_links_entityType` ON `external_source_links` (`entityType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_external_source_links_internalEntityId` ON `external_source_links` (`internalEntityId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_external_source_links_externalRecordId` ON `external_source_links` (`externalRecordId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_external_source_links_fileHash` ON `external_source_links` (`fileHash`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_external_source_links_importBatchId` ON `external_source_links` (`importBatchId`)")

                // 4. running_session_details
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `running_session_details` (
                        `runningSessionId` TEXT NOT NULL,
                        `splitsJson` TEXT NOT NULL,
                        `lapsJson` TEXT NOT NULL,
                        `hrSeriesJson` TEXT NOT NULL,
                        `paceSeriesJson` TEXT NOT NULL,
                        `cadenceSeriesJson` TEXT NOT NULL,
                        `powerSeriesJson` TEXT NOT NULL,
                        `elevationSeriesJson` TEXT NOT NULL,
                        `pauseEventsJson` TEXT NOT NULL,
                        `hrZoneSecondsJson` TEXT NOT NULL,
                        `gpsTrackLocalJson` TEXT,
                        `gpsPointCount` INTEGER NOT NULL,
                        `hasGpsTrack` INTEGER NOT NULL,
                        `startLat` REAL,
                        `startLon` REAL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`runningSessionId`),
                        FOREIGN KEY(`runningSessionId`) REFERENCES `running_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_running_session_details_runningSessionId` ON `running_session_details` (`runningSessionId`)")

                // 5. import_batches
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `import_batches` (
                        `id` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `fileNamesJson` TEXT NOT NULL,
                        `totalParsedCount` INTEGER NOT NULL,
                        `importedCount` INTEGER NOT NULL,
                        `mergedCount` INTEGER NOT NULL,
                        `skippedCount` INTEGER NOT NULL,
                        `conflictCount` INTEGER NOT NULL,
                        `failedCount` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `summaryText` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `undoneAt` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batches_createdAt` ON `import_batches` (`createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batches_source` ON `import_batches` (`source`)")

                // 6. data_conflict_queue
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `data_conflict_queue` (
                        `id` TEXT NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `candidateInternalId` TEXT NOT NULL,
                        `incomingSource` TEXT NOT NULL,
                        `incomingExternalId` TEXT,
                        `incomingFileHash` TEXT,
                        `incomingTitle` TEXT NOT NULL,
                        `incomingDateIso` TEXT NOT NULL,
                        `incomingSummaryText` TEXT NOT NULL,
                        `existingSummaryText` TEXT NOT NULL,
                        `matchScore` REAL NOT NULL,
                        `matchReason` TEXT NOT NULL,
                        `incomingPayloadJson` TEXT NOT NULL,
                        `incomingDetailJson` TEXT,
                        `status` TEXT NOT NULL,
                        `resolvedAt` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_data_conflict_queue_status` ON `data_conflict_queue` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_data_conflict_queue_entityType` ON `data_conflict_queue` (`entityType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_data_conflict_queue_candidateInternalId` ON `data_conflict_queue` (`candidateInternalId`)")

                // 7. deleted_external_records
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `deleted_external_records` (
                        `id` TEXT NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `externalRecordId` TEXT,
                        `fileHash` TEXT,
                        `deletedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_deleted_external_records_externalRecordId` ON `deleted_external_records` (`externalRecordId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_deleted_external_records_fileHash` ON `deleted_external_records` (`fileHash`)")

                // 8. sync_cursors
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_cursors` (
                        `dataTypeKey` TEXT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `changesToken` TEXT,
                        `lastSuccessSyncEpochMs` INTEGER,
                        `lastAttemptEpochMs` INTEGER,
                        `syncStatus` TEXT NOT NULL,
                        `lastError` TEXT,
                        `retryCount` INTEGER NOT NULL,
                        `lastSyncedCount` INTEGER NOT NULL,
                        `lastSkippedCount` INTEGER NOT NULL,
                        `lastConflictCount` INTEGER NOT NULL,
                        `lastDeletedCount` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`dataTypeKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_cursors_provider` ON `sync_cursors` (`provider`)")

                // 9. adaptive_rules
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `adaptive_rules` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `priorityTier` TEXT NOT NULL,
                        `priority` INTEGER NOT NULL,
                        `logicOperator` TEXT NOT NULL,
                        `conditionsJson` TEXT NOT NULL,
                        `actionsJson` TEXT NOT NULL,
                        `targetExerciseId` TEXT,
                        `targetCategory` TEXT,
                        `effectiveFromIso` TEXT,
                        `effectiveUntilIso` TEXT,
                        `isBuiltIn` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `version` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_adaptive_rules_isEnabled` ON `adaptive_rules` (`isEnabled`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_adaptive_rules_priority` ON `adaptive_rules` (`priority`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_adaptive_rules_targetExerciseId` ON `adaptive_rules` (`targetExerciseId`)")

                // 10. adaptive_rule_versions
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `adaptive_rule_versions` (
                        `id` TEXT NOT NULL,
                        `ruleId` TEXT NOT NULL,
                        `version` INTEGER NOT NULL,
                        `snapshotJson` TEXT NOT NULL,
                        `changeNote` TEXT NOT NULL,
                        `savedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_adaptive_rule_versions_ruleId` ON `adaptive_rule_versions` (`ruleId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_adaptive_rule_versions_savedAt` ON `adaptive_rule_versions` (`savedAt`)")

                // 11. ai_provider_configs
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_provider_configs` (
                        `id` TEXT NOT NULL,
                        `isAiEnabled` INTEGER NOT NULL,
                        `providerType` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `baseUrl` TEXT NOT NULL,
                        `modelName` TEXT NOT NULL,
                        `timeoutSec` INTEGER NOT NULL,
                        `maxTokens` INTEGER NOT NULL,
                        `maxToolRounds` INTEGER NOT NULL,
                        `temperature` REAL NOT NULL,
                        `supportsToolCalling` INTEGER NOT NULL,
                        `supportsStructuredOutput` INTEGER NOT NULL,
                        `hasApiKeyConfigured` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )

                // 12. ai_privacy_configs
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_privacy_configs` (
                        `id` TEXT NOT NULL,
                        `hasAcceptedPrivacyNotice` INTEGER NOT NULL,
                        `privacyNoticeVersion` TEXT NOT NULL,
                        `allowProfileSummary` INTEGER NOT NULL,
                        `allowTrainingSummary` INTEGER NOT NULL,
                        `allowNutritionSummary` INTEGER NOT NULL,
                        `allowBodyMetricsSummary` INTEGER NOT NULL,
                        `allowRecoverySummary` INTEGER NOT NULL,
                        `allowGpsTracks` INTEGER NOT NULL,
                        `allowBodyPhotos` INTEGER NOT NULL,
                        `allowRawHealthRecords` INTEGER NOT NULL,
                        `sanitizeTraceLogs` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )

                // 13. ai_memories
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_memories` (
                        `id` TEXT NOT NULL,
                        `memoryType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `isInferred` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `sourceRunId` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_memories_memoryType` ON `ai_memories` (`memoryType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_memories_isEnabled` ON `ai_memories` (`isEnabled`)")

                // 14. ai_conversations
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_conversations` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `skillId` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_conversations_updatedAt` ON `ai_conversations` (`updatedAt`)")

                // 15. ai_messages
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_messages` (
                        `id` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `runId` TEXT,
                        `role` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `structuredJson` TEXT,
                        `toolCallsSummaryJson` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`conversationId`) REFERENCES `ai_conversations`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_messages_conversationId` ON `ai_messages` (`conversationId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_messages_createdAt` ON `ai_messages` (`createdAt`)")

                // 16. ai_run_traces
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_run_traces` (
                        `runId` TEXT NOT NULL,
                        `conversationId` TEXT,
                        `skillId` TEXT,
                        `providerName` TEXT NOT NULL,
                        `modelName` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `roundsUsed` INTEGER NOT NULL,
                        `toolCallsCount` INTEGER NOT NULL,
                        `toolTraceJson` TEXT NOT NULL,
                        `promptTokens` INTEGER,
                        `completionTokens` INTEGER,
                        `totalTokens` INTEGER,
                        `isTokenUsageEstimated` INTEGER NOT NULL,
                        `estimatedLocalTokens` INTEGER,
                        `latencyMs` INTEGER NOT NULL,
                        `errorMessage` TEXT,
                        `startedAt` INTEGER NOT NULL,
                        `finishedAt` INTEGER,
                        PRIMARY KEY(`runId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_run_traces_conversationId` ON `ai_run_traces` (`conversationId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_run_traces_startedAt` ON `ai_run_traces` (`startedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_run_traces_status` ON `ai_run_traces` (`status`)")

                // 17. ai_suggestion_proposals
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_suggestion_proposals` (
                        `id` TEXT NOT NULL,
                        `runId` TEXT,
                        `conversationId` TEXT,
                        `proposalType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `riskWarning` TEXT NOT NULL,
                        `evidenceJson` TEXT NOT NULL,
                        `beforeSnapshotJson` TEXT NOT NULL,
                        `afterSnapshotJson` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `targetEntityVersion` INTEGER NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `appliedRevisionId` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `decidedAt` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_suggestion_proposals_status` ON `ai_suggestion_proposals` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_suggestion_proposals_runId` ON `ai_suggestion_proposals` (`runId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_suggestion_proposals_proposalType` ON `ai_suggestion_proposals` (`proposalType`)")
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)

        fun create(context: Context): BodyOsDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                BodyOsDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(*ALL_MIGRATIONS)
                // NEVER call fallbackToDestructiveMigration() in production releases.
                .build()
        }
    }
}
