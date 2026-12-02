package com.example.data.backup

import androidx.room.withTransaction
import com.example.data.local.BodyOsDatabase
import com.example.data.local.entity.AdaptiveExerciseTemplateEntity
import com.example.data.local.entity.AdjustmentRuleEntity
import com.example.data.local.entity.AdjustmentSuggestionEntity
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.DailyNutritionMetaEntity
import com.example.data.local.entity.DailyNutritionTargetEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.ExercisePrescriptionEntity
import com.example.data.local.entity.FoodEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.FoodServingOptionEntity
import com.example.data.local.entity.GoalEntity
import com.example.data.local.entity.HeartRateZoneConfigEntity
import com.example.data.local.entity.MealTemplateEntity
import com.example.data.local.entity.MealTemplateItemEntity
import com.example.data.local.entity.NutritionTargetEntity
import com.example.data.local.entity.PlanRevisionEntity
import com.example.data.local.entity.PlanTemplateEntity
import com.example.data.local.entity.ProgramEntity
import com.example.data.local.entity.ProgramPhaseEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.data.local.entity.UserProfileEntity
import com.example.data.local.entity.WeeklyReportEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.data.local.entity.WorkoutTemplateEntity
import com.example.data.local.entity.AdaptiveRuleEntity
import com.example.data.local.entity.AdaptiveRuleVersionEntity
import com.example.data.local.entity.AiMemoryEntity
import com.example.data.local.entity.ExternalSourceLinkEntity
import com.example.data.local.entity.RunningSessionDetailEntity
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

@JsonClass(generateAdapter = true)
data class BodyOsBackupPayload(
    val backupFormatVersion: Int = SUPPORTED_BACKUP_VERSION,
    val dbSchemaVersion: Int = BodyOsDatabase.CURRENT_VERSION,
    val exportedAtEpochMs: Long = System.currentTimeMillis(),
    val profiles: List<UserProfileEntity> = emptyList(),
    val goals: List<GoalEntity> = emptyList(),
    val settings: List<AppSettingsEntity> = emptyList(),
    val planTemplates: List<PlanTemplateEntity> = emptyList(),
    val programs: List<ProgramEntity> = emptyList(),
    val phases: List<ProgramPhaseEntity> = emptyList(),
    val workoutTemplates: List<WorkoutTemplateEntity> = emptyList(),
    val scheduledWorkouts: List<ScheduledWorkoutEntity> = emptyList(),
    val planRevisions: List<PlanRevisionEntity> = emptyList(),
    val exercises: List<ExerciseEntity> = emptyList(),
    val prescriptions: List<ExercisePrescriptionEntity> = emptyList(),
    val adaptiveTemplates: List<AdaptiveExerciseTemplateEntity> = emptyList(),
    val adaptiveRules: List<AdaptiveRuleEntity> = emptyList(),
    val adaptiveRuleVersions: List<AdaptiveRuleVersionEntity> = emptyList(),
    val workoutSessions: List<WorkoutSessionEntity> = emptyList(),
    val workoutSets: List<WorkoutSetEntity> = emptyList(),
    val runningSessions: List<RunningSessionEntity> = emptyList(),
    val runningSessionDetails: List<RunningSessionDetailEntity> = emptyList(),
    val externalSourceLinks: List<ExternalSourceLinkEntity> = emptyList(),
    val hrZoneConfigs: List<HeartRateZoneConfigEntity> = emptyList(),
    val foods: List<FoodEntity> = emptyList(),
    val foodServings: List<FoodServingOptionEntity> = emptyList(),
    val mealTemplates: List<MealTemplateEntity> = emptyList(),
    val mealTemplateItems: List<MealTemplateItemEntity> = emptyList(),
    val foodLogs: List<FoodLogEntity> = emptyList(),
    val nutritionTargets: List<NutritionTargetEntity> = emptyList(),
    val dailyNutritionTargets: List<DailyNutritionTargetEntity> = emptyList(),
    val dailyNutritionMetas: List<DailyNutritionMetaEntity> = emptyList(),
    val bodyMeasurements: List<BodyMeasurementEntity> = emptyList(),
    val recoveryLogs: List<RecoveryLogEntity> = emptyList(),
    val adjustmentRules: List<AdjustmentRuleEntity> = emptyList(),
    val adjustmentSuggestions: List<AdjustmentSuggestionEntity> = emptyList(),
    val weeklyReports: List<WeeklyReportEntity> = emptyList(),
    val aiMemories: List<AiMemoryEntity> = emptyList()
    // NOTE: AI Provider configs & Keystore API keys are NEVER exported in plaintext backup JSON.
) {
    companion object {
        const val SUPPORTED_BACKUP_VERSION = 3
    }
}

data class BackupPreviewInfo(
    val backupFormatVersion: Int,
    val dbSchemaVersion: Int,
    val exportedAtEpochMs: Long,
    val totalRecords: Int,
    val workoutSessionCount: Int,
    val runningSessionCount: Int,
    val foodLogCount: Int,
    val bodyMeasurementCount: Int,
    val programCount: Int,
    val weeklyReportCount: Int,
    val detectedDuplicates: Int,
    val integrityWarnings: List<String>
)

data class RestoreSummary(
    val totalRestoredRecords: Int,
    val skippedDuplicates: Int,
    val message: String
)

/**
 * Full offline JSON backup/restore (with schema version validation, pre-restore preview,
 * deduplication, and atomic transaction rollback on failure) plus CSV exporters.
 */
class BackupExportManager(private val database: BodyOsDatabase) {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val payloadAdapter = moshi.adapter(BodyOsBackupPayload::class.java).indent("  ")

    suspend fun exportFullJson(): String {
        val payload = BodyOsBackupPayload(
            profiles = database.profileDao().getAllProfiles(),
            goals = database.profileDao().getAllGoals(),
            settings = listOfNotNull(database.profileDao().getSettingsOnce()),
            planTemplates = database.planDao().getAllPlanTemplates(),
            programs = database.planDao().getAllPrograms(),
            phases = database.planDao().getAllPhases(),
            workoutTemplates = database.planDao().getAllWorkoutTemplates(),
            scheduledWorkouts = database.planDao().getAllScheduledWorkouts(),
            planRevisions = database.planDao().getAllRevisions(),
            exercises = database.strengthDao().getAllExercises(),
            prescriptions = database.strengthDao().getAllPrescriptions(),
            adaptiveTemplates = database.strengthDao().getAllAdaptiveTemplates(),
            adaptiveRules = database.adaptiveRuleDao().getAllRulesOnce(),
            adaptiveRuleVersions = database.adaptiveRuleDao().getAllRuleVersions(),
            workoutSessions = database.strengthDao().getAllSessions(),
            workoutSets = database.strengthDao().getAllSets(),
            runningSessions = database.runningDao().getAllRuns(),
            runningSessionDetails = database.ingestionDao().getAllRunDetails(),
            externalSourceLinks = database.ingestionDao().getAllLinks(),
            hrZoneConfigs = database.runningDao().getAllHrZoneConfigs(),
            foods = database.nutritionDao().getAllFoods(),
            foodServings = database.nutritionDao().getAllFoodServings(),
            mealTemplates = database.nutritionDao().getAllMealTemplates(),
            mealTemplateItems = database.nutritionDao().getAllMealTemplateItems(),
            foodLogs = database.nutritionDao().getAllFoodLogs(),
            nutritionTargets = database.nutritionDao().getAllTargetRules(),
            dailyNutritionTargets = database.nutritionDao().getAllDailyTargets(),
            dailyNutritionMetas = database.nutritionDao().getAllDailyMetas(),
            bodyMeasurements = database.bodyRecoveryDao().getAllMeasurements(),
            recoveryLogs = database.bodyRecoveryDao().getAllRecoveryLogs(),
            adjustmentRules = database.bodyRecoveryDao().getAllAdjustmentRules(),
            adjustmentSuggestions = database.bodyRecoveryDao().getAllSuggestions(),
            weeklyReports = database.bodyRecoveryDao().getAllWeeklyReports(),
            aiMemories = database.aiAgentDao().getAllMemoriesOnce()
        )
        return payloadAdapter.toJson(payload)
    }

    /**
     * Parses, validates version & data integrity, and counts duplicates BEFORE writing anything to Room.
     */
    suspend fun previewBackup(rawJson: String): Result<BackupPreviewInfo> = runCatching {
        val payload = parseAndValidate(rawJson)
        val existingFoodLogIds = database.nutritionDao().getAllFoodLogs().map { it.id }.toSet()
        val existingRunIds = database.runningDao().getAllRuns().map { it.id }.toSet()
        val existingSessionIds = database.strengthDao().getAllSessions().map { it.id }.toSet()
        val existingMeasurementIds = database.bodyRecoveryDao().getAllMeasurements().map { it.id }.toSet()
        val existingReportIds = database.bodyRecoveryDao().getAllWeeklyReports().map { it.id }.toSet()

        val dupCount = payload.foodLogs.count { it.id in existingFoodLogIds } +
            payload.runningSessions.count { it.id in existingRunIds } +
            payload.workoutSessions.count { it.id in existingSessionIds } +
            payload.bodyMeasurements.count { it.id in existingMeasurementIds } +
            payload.weeklyReports.count { it.id in existingReportIds }

        val warnings = mutableListOf<String>()
        val sessionIdSet = payload.workoutSessions.map { it.id }.toSet()
        val orphanSets = payload.workoutSets.count { it.sessionId !in sessionIdSet }
        if (orphanSets > 0) {
            warnings += "检测到 $orphanSets 条孤立训练组记录，恢复时将自动跳过"
        }
        if (payload.backupFormatVersion < BodyOsBackupPayload.SUPPORTED_BACKUP_VERSION) {
            warnings += "旧版备份格式（v${payload.backupFormatVersion}），将以兼容模式恢复"
        }

        val total = payload.profiles.size + payload.goals.size + payload.settings.size +
            payload.planTemplates.size + payload.programs.size + payload.phases.size +
            payload.workoutTemplates.size + payload.scheduledWorkouts.size + payload.planRevisions.size +
            payload.exercises.size + payload.prescriptions.size + payload.adaptiveTemplates.size +
            payload.workoutSessions.size + payload.workoutSets.size + payload.runningSessions.size +
            payload.hrZoneConfigs.size + payload.foods.size + payload.foodServings.size +
            payload.mealTemplates.size + payload.mealTemplateItems.size + payload.foodLogs.size +
            payload.nutritionTargets.size + payload.dailyNutritionTargets.size +
            payload.dailyNutritionMetas.size + payload.bodyMeasurements.size +
            payload.recoveryLogs.size + payload.adjustmentRules.size +
            payload.adjustmentSuggestions.size + payload.weeklyReports.size

        BackupPreviewInfo(
            backupFormatVersion = payload.backupFormatVersion,
            dbSchemaVersion = payload.dbSchemaVersion,
            exportedAtEpochMs = payload.exportedAtEpochMs,
            totalRecords = total,
            workoutSessionCount = payload.workoutSessions.size,
            runningSessionCount = payload.runningSessions.size,
            foodLogCount = payload.foodLogs.size,
            bodyMeasurementCount = payload.bodyMeasurements.size,
            programCount = payload.programs.size,
            weeklyReportCount = payload.weeklyReports.size,
            detectedDuplicates = dupCount,
            integrityWarnings = warnings
        )
    }

    suspend fun importFullJson(rawJson: String, overwriteExisting: Boolean = false): Result<RestoreSummary> {
        return runCatching {
            val payload = parseAndValidate(rawJson)
            var restored = 0
            var skipped = 0

            database.withTransaction {
                val existingFoodLogIds = database.nutritionDao().getAllFoodLogs().map { it.id }.toSet()
                val existingRunIds = database.runningDao().getAllRuns().map { it.id }.toSet()
                val existingSessionIds = database.strengthDao().getAllSessions().map { it.id }.toSet()
                val existingMeasurementIds = database.bodyRecoveryDao().getAllMeasurements().map { it.id }.toSet()
                val existingReportIds = database.bodyRecoveryDao().getAllWeeklyReports().map { it.id }.toSet()

                // Parent tables first to satisfy foreign keys
                payload.profiles.forEach { database.profileDao().upsertProfile(it); restored++ }
                payload.goals.forEach { database.profileDao().upsertGoal(it); restored++ }
                payload.settings.forEach { database.profileDao().upsertSettings(it); restored++ }
                payload.planTemplates.forEach { database.planDao().upsertPlanTemplate(it); restored++ }
                payload.programs.forEach { database.planDao().upsertProgram(it); restored++ }
                payload.phases.forEach { database.planDao().upsertPhase(it); restored++ }
                payload.workoutTemplates.forEach { database.planDao().upsertWorkoutTemplate(it); restored++ }
                payload.scheduledWorkouts.forEach { database.planDao().upsertScheduledWorkout(it); restored++ }
                payload.planRevisions.forEach { database.planDao().insertRevision(it); restored++ }
                payload.exercises.forEach { database.strengthDao().upsertExercise(it); restored++ }
                payload.prescriptions.forEach { database.strengthDao().upsertPrescription(it); restored++ }
                payload.adaptiveTemplates.forEach { database.strengthDao().upsertAdaptiveTemplate(it); restored++ }
                payload.adaptiveRules.forEach { database.adaptiveRuleDao().upsertRule(it); restored++ }
                payload.adaptiveRuleVersions.forEach { database.adaptiveRuleDao().upsertRuleVersion(it); restored++ }

                val validSessionIds = existingSessionIds.toMutableSet()
                payload.workoutSessions.forEach {
                    if (!overwriteExisting && it.id in existingSessionIds) {
                        skipped++
                    } else {
                        database.strengthDao().upsertSession(it)
                        validSessionIds.add(it.id)
                        restored++
                    }
                }
                payload.workoutSets.forEach {
                    if (it.sessionId in validSessionIds) {
                        database.strengthDao().upsertSet(it)
                        restored++
                    } else {
                        skipped++
                    }
                }

                val validRunIds = existingRunIds.toMutableSet()
                payload.runningSessions.forEach {
                    if (!overwriteExisting && it.id in existingRunIds) {
                        skipped++
                    } else {
                        database.runningDao().upsertRun(it)
                        validRunIds.add(it.id)
                        restored++
                    }
                }
                payload.runningSessionDetails.forEach {
                    if (it.runningSessionId in validRunIds) {
                        database.ingestionDao().upsertRunDetail(it)
                        restored++
                    } else {
                        skipped++
                    }
                }
                payload.externalSourceLinks.forEach { database.ingestionDao().upsertLink(it); restored++ }
                payload.hrZoneConfigs.forEach { database.runningDao().upsertHrZoneConfig(it); restored++ }
                payload.foods.forEach { database.nutritionDao().upsertFood(it); restored++ }
                payload.foodServings.forEach { database.nutritionDao().upsertFoodServing(it); restored++ }
                payload.mealTemplates.forEach { database.nutritionDao().upsertMealTemplate(it); restored++ }
                payload.mealTemplateItems.forEach { database.nutritionDao().upsertMealTemplateItem(it); restored++ }

                payload.foodLogs.forEach {
                    if (!overwriteExisting && it.id in existingFoodLogIds) {
                        skipped++
                    } else {
                        database.nutritionDao().upsertFoodLog(it)
                        restored++
                    }
                }
                payload.nutritionTargets.forEach { database.nutritionDao().upsertTargetRule(it); restored++ }
                payload.dailyNutritionTargets.forEach { database.nutritionDao().upsertDailyTarget(it); restored++ }
                payload.dailyNutritionMetas.forEach { database.nutritionDao().upsertDailyMeta(it); restored++ }

                payload.bodyMeasurements.forEach {
                    if (!overwriteExisting && it.id in existingMeasurementIds) {
                        skipped++
                    } else {
                        database.bodyRecoveryDao().upsertMeasurement(it)
                        restored++
                    }
                }
                payload.recoveryLogs.forEach { database.bodyRecoveryDao().upsertRecoveryLog(it); restored++ }
                payload.adjustmentRules.forEach { database.bodyRecoveryDao().upsertRule(it); restored++ }
                payload.adjustmentSuggestions.forEach { database.bodyRecoveryDao().upsertSuggestion(it); restored++ }
                payload.weeklyReports.forEach {
                    if (!overwriteExisting && it.id in existingReportIds) {
                        skipped++
                    } else {
                        database.bodyRecoveryDao().upsertWeeklyReport(it)
                        restored++
                    }
                }
                payload.aiMemories.forEach { database.aiAgentDao().upsertMemory(it); restored++ }
            }

            RestoreSummary(
                totalRestoredRecords = restored,
                skippedDuplicates = skipped,
                message = "已恢复 $restored 条记录" + if (skipped > 0) "（跳过 $skipped 条重复记录）" else ""
            )
        }
    }

    private fun parseAndValidate(rawJson: String): BodyOsBackupPayload {
        val payload = payloadAdapter.fromJson(rawJson)
            ?: throw IllegalArgumentException("备份 JSON 格式无效，无法解析")
        if (payload.backupFormatVersion > BodyOsBackupPayload.SUPPORTED_BACKUP_VERSION) {
            throw IllegalArgumentException(
                "备份格式版本过高（v${payload.backupFormatVersion}），请先升级 BodyOS 再恢复"
            )
        }
        if (payload.dbSchemaVersion > BodyOsDatabase.CURRENT_VERSION) {
            throw IllegalArgumentException(
                "数据库架构版本不兼容（备份 v${payload.dbSchemaVersion} > 当前 v${BodyOsDatabase.CURRENT_VERSION}）"
            )
        }
        return payload
    }

    suspend fun exportTrainingCsv(): String {
        val sb = StringBuilder()
        sb.appendLine("type,date,title,exercise_or_run_type,planned_weight_kg,actual_weight_kg,actual_reps,rir,rpe,distance_km,duration_sec,avg_hr,notes")
        val sessions = database.strengthDao().getAllSessions().associateBy { it.id }
        val sets = database.strengthDao().getAllSets()
        sets.forEach { set ->
            val session = sessions[set.sessionId]
            sb.appendLine(
                listOf(
                    "STRENGTH",
                    session?.dateIso ?: "",
                    escapeCsv(session?.title ?: ""),
                    escapeCsv(set.exerciseNameSnapshot),
                    set.plannedWeightKg?.toString() ?: "",
                    set.actualWeightKg?.toString() ?: "",
                    set.actualReps?.toString() ?: "",
                    set.rir?.toString() ?: "",
                    set.rpe?.toString() ?: "",
                    "",
                    "",
                    "",
                    escapeCsv(set.notes)
                ).joinToString(",")
            )
        }
        database.runningDao().getAllRuns().forEach { run ->
            sb.appendLine(
                listOf(
                    "RUNNING",
                    run.dateIso,
                    escapeCsv(run.title),
                    run.runType,
                    "",
                    "",
                    "",
                    "",
                    run.rpe?.toString() ?: "",
                    run.distanceKm.toString(),
                    run.durationSec.toString(),
                    run.avgHrBpm?.toString() ?: "",
                    escapeCsv(run.notes)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    suspend fun exportNutritionCsv(): String {
        val sb = StringBuilder()
        sb.appendLine("date,meal_type,food_name,amount,unit,grams,calories_kcal,protein_g,carbs_g,fat_g,source,is_estimated")
        database.nutritionDao().getAllFoodLogs().forEach { log ->
            sb.appendLine(
                listOf(
                    log.dateIso,
                    log.mealType,
                    escapeCsv(log.foodNameSnapshot),
                    log.amount.toString(),
                    escapeCsv(log.unit),
                    log.gramsEquivalent?.toString() ?: "",
                    "%.1f".format(log.snapshotCaloriesKcal),
                    "%.1f".format(log.snapshotProteinG),
                    "%.1f".format(log.snapshotCarbsG),
                    "%.1f".format(log.snapshotFatG),
                    escapeCsv(log.snapshotSourceLabel),
                    log.snapshotIsEstimated.toString()
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    suspend fun exportBodyMetricsCsv(): String {
        val sb = StringBuilder()
        sb.appendLine("date,weight_kg,waist_cm,neck_cm,chest_cm,hip_cm,thigh_cm,body_fat_pct,body_fat_estimated,resting_hr,sleep_hours,steps,notes")
        database.bodyRecoveryDao().getAllMeasurements().forEach { m ->
            sb.appendLine(
                listOf(
                    m.dateIso,
                    m.weightKg?.toString() ?: "",
                    m.waistCm?.toString() ?: "",
                    m.neckCm?.toString() ?: "",
                    m.chestCm?.toString() ?: "",
                    m.hipCm?.toString() ?: "",
                    m.thighCm?.toString() ?: "",
                    m.bodyFatPct?.toString() ?: "",
                    m.isBodyFatEstimated.toString(),
                    m.restingHrBpm?.toString() ?: "",
                    m.sleepHours?.toString() ?: "",
                    m.dailySteps?.toString() ?: "",
                    escapeCsv(m.notes)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    private fun escapeCsv(raw: String): String {
        val cleaned = raw.replace("\"", "\"\"")
        return if (cleaned.contains(",") || cleaned.contains("\n") || cleaned.contains("\"")) {
            "\"$cleaned\""
        } else cleaned
    }
}
