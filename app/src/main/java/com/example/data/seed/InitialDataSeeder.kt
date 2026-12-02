package com.example.data.seed

import com.example.data.local.BodyOsDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.local.entity.AdaptiveExerciseTemplateEntity
import com.example.data.local.entity.AdjustmentRuleEntity
import com.example.data.local.entity.AppSettingsEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.ExercisePrescriptionEntity
import com.example.data.local.entity.FoodEntity
import com.example.data.local.entity.FoodServingOptionEntity
import com.example.data.local.entity.GoalEntity
import com.example.data.local.entity.MealTemplateEntity
import com.example.data.local.entity.MealTemplateItemEntity
import com.example.data.local.entity.NutritionTargetEntity
import com.example.data.local.entity.PlanTemplateEntity
import com.example.data.local.entity.UserProfileEntity
import com.example.data.local.entity.WorkoutTemplateEntity
import com.example.domain.engine.DateUtils
import com.example.domain.engine.HeartRateZoneCalculator
import com.example.domain.engine.PlanEngine
import com.example.domain.model.FoodWeightState
import com.example.domain.model.MealType
import com.example.domain.model.NutritionRuleScope
import com.example.domain.model.PhaseType
import com.example.domain.model.RunType
import com.example.domain.model.TrainingDayType
import com.example.domain.model.WeightMeasureType
import com.example.domain.model.WorkoutCategory
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Idempotent initial data seeder.
 * Guarantees that launching the app multiple times NEVER duplicates baseline data, templates, or programs.
 */
class InitialDataSeeder(
    private val database: BodyOsDatabase,
    private val settingsDataStore: SettingsDataStore,
    private val planEngine: PlanEngine
) {
    private val mutex = Mutex()

    suspend fun ensureBaseDataSeeded(todayIso: String = DateUtils.todayIso()) = mutex.withLock {
        ensureBaseDataSeededLocked(todayIso)
    }

    private suspend fun ensureBaseDataSeededLocked(todayIso: String) {
        val profileDao = database.profileDao()
        val planDao = database.planDao()
        val strengthDao = database.strengthDao()
        val runningDao = database.runningDao()
        val nutritionDao = database.nutritionDao()
        val bodyDao = database.bodyRecoveryDao()

        // 1. Default User Profile (null for unknown waist, neck, bodyFat)
        profileDao.insertProfileIfAbsent(UserProfileEntity())
        profileDao.insertSettingsIfAbsent(AppSettingsEntity())

        // 2. Default Goals
        val defaultGoals = listOf(
            GoalEntity(
                id = "goal_stage1_weight",
                title = "第一阶段评估体重",
                category = "WEIGHT",
                targetValue = 77.0,
                currentValue = 80.0,
                unit = "kg",
                notes = "减脂同时维持肌肉与跑步能力"
            ),
            GoalEntity(
                id = "goal_stage2_weight",
                title = "第二阶段参考体重",
                category = "WEIGHT",
                targetValue = 75.0,
                currentValue = 80.0,
                unit = "kg",
                notes = "根据围度与状态灵活评估"
            ),
            GoalEntity(
                id = "goal_weekly_run",
                title = "每周跑步频次与跑量",
                category = "RUNNING",
                targetValue = 37.0,
                currentValue = 37.0,
                unit = "km/周",
                notes = "每周至少 5 次跑步，保留完整休息日"
            ),
            GoalEntity(
                id = "goal_weekly_strength",
                title = "每周力量训练",
                category = "STRENGTH",
                targetValue = 3.0,
                currentValue = 3.0,
                unit = "次/周",
                notes = "上肢A + 下肢核心 + 上肢B"
            )
        )
        defaultGoals.forEach { profileDao.insertGoalIfAbsent(it) }

        // 3. Initial Body Measurement (only if zero measurements exist)
        if (bodyDao.getAllMeasurements().isEmpty()) {
            bodyDao.upsertMeasurement(
                BodyMeasurementEntity(
                    id = "bm_initial_baseline",
                    dateIso = todayIso,
                    weightKg = 80.0,
                    waistCm = null,
                    neckCm = null,
                    bodyFatPct = null,
                    isBodyFatEstimated = false,
                    restingHrBpm = 47,
                    sleepHours = 7.5,
                    dailySteps = 3000,
                    notes = "初始建档基准（腰围/颈围/体脂待实测录入）",
                    dataSource = "SEED_DEFAULT"
                )
            )
        }

        // 4. Heart Rate Zone Models (4 strictly separated models)
        HeartRateZoneCalculator.buildDefaultConfigs(maxHr = 189, restingHr = 47, lthr = 175)
            .forEach { runningDao.insertHrZoneIfAbsent(it) }

        // 5. Default Adjustment Rule
        bodyDao.insertRuleIfAbsent(AdjustmentRuleEntity())

        // 6. Exercise Library & Default Adaptive Exercise Templates (data-driven, fully editable)
        seedExercises(strengthDao)
        seedAdaptiveTemplates(strengthDao)

        // 7. Workout Templates & Exercise Prescriptions
        seedWorkoutTemplates(planDao, strengthDao)

        // 8. Default Plan Template (12-Week Fat-Loss)
        planDao.insertPlanTemplateIfAbsent(
            PlanTemplateEntity(
                id = PlanEngine.DEFAULT_12W_TEMPLATE_ID,
                name = "12周减脂与体能保持模板",
                description = "适应(1-2w) → 稳定(3-6w) → 减量(7w) → 持续减脂(8-10w) → 评估(11-12w)；每周5跑+3力量+1完整休息",
                defaultWeeks = 12,
                category = PhaseType.FAT_LOSS.name,
                weeklyRunDays = 5,
                weeklyStrengthDays = 3,
                defaultTargetKcal = 2700,
                defaultProteinG = 170,
                defaultCarbsG = 335,
                defaultFatG = 75,
                weeklyScheduleJson = """{"1":["run_6k","upper_a"],"2":["run_8k_quality"],"3":["lower_core"],"4":["run_6k"],"5":["run_5k_recovery","upper_b"],"6":["rest"],"7":["run_12k_long"]}""",
                isSystemDefault = true
            )
        )

        // 9. Food Database & Meal Templates & Nutrition Target Rules
        seedNutritionData(nutritionDao)

        settingsDataStore.markSeedInitialized()
    }

    /**
     * Completes onboarding by either creating the initial 12-week program from [startDateIso]
     * or entering plan-free logging mode.
     */
    suspend fun completeOnboarding(startWith12WeekPlan: Boolean, startDateIso: String) = mutex.withLock {
        ensureBaseDataSeededLocked(startDateIso)
        if (startWith12WeekPlan) {
            val existingPrograms = database.planDao().getAllPrograms()
            if (existingPrograms.isEmpty()) {
                planEngine.createDefault12WeekProgram(
                    startDateIso = startDateIso,
                    programId = "prog_initial_12w"
                )
            }
        }
        val settings = database.profileDao().getSettingsOnce() ?: AppSettingsEntity()
        database.profileDao().upsertSettings(settings.copy(onboardingCompleted = true, updatedAt = System.currentTimeMillis()))
        settingsDataStore.setOnboardingCompleted(true)
    }

    private suspend fun seedExercises(strengthDao: com.example.data.local.dao.StrengthDao) {
        val exercises = listOf(
            ExerciseEntity(
                id = "ex_barbell_bench",
                nameZh = "杠铃卧推",
                nameEn = "Barbell Bench Press",
                category = "推类",
                primaryMuscle = "胸大肌",
                secondaryMuscles = "三角肌前束、肱三头肌",
                equipmentType = "杠铃",
                weightMeasureType = WeightMeasureType.BARBELL_TOTAL.name,
                instructions = "肩胛骨收紧下沉，控制下放至胸骨下缘后稳定推起。",
                baselineSummary = "顶组 70kg×1×5；常规 60kg×4×10；疲劳 50kg×4×12",
                baselineWeightKg = 70.0,
                baselineSets = 4,
                baselineReps = 10
            ),
            ExerciseEntity(
                id = "ex_pull_up",
                nameZh = "引体向上",
                nameEn = "Pull-Up",
                category = "拉类",
                primaryMuscle = "背阔肌",
                secondaryMuscles = "肱二头肌、中下斜方肌",
                equipmentType = "自重",
                weightMeasureType = WeightMeasureType.BODYWEIGHT.name,
                instructions = "正手略宽于肩，启动肩胛下沉拉至下巴过杠。",
                baselineSummary = "自重 × 8 次",
                baselineWeightKg = 0.0,
                baselineSets = 3,
                baselineReps = 8
            ),
            ExerciseEntity(
                id = "ex_lat_pulldown",
                nameZh = "高位下拉",
                nameEn = "Lat Pulldown",
                category = "拉类",
                primaryMuscle = "背阔肌",
                secondaryMuscles = "大圆肌、肱二头肌",
                equipmentType = "器械",
                weightMeasureType = WeightMeasureType.MACHINE_STACK.name,
                instructions = "躯干微后倾，肘部向下内收拉至锁骨上方。",
                baselineSummary = "55kg × 4组 × 12次",
                baselineWeightKg = 55.0,
                baselineSets = 4,
                baselineReps = 12
            ),
            ExerciseEntity(
                id = "ex_seated_row",
                nameZh = "坐姿划船",
                nameEn = "Seated Cable Row",
                category = "拉类",
                primaryMuscle = "中背部",
                secondaryMuscles = "背阔肌、菱形肌、肱二头肌",
                equipmentType = "器械",
                weightMeasureType = WeightMeasureType.MACHINE_STACK.name,
                instructions = "核心稳定避免晃腰，肘部贴近身体向后夹紧肩胛。",
                baselineSummary = "65kg × 4组 × 12次",
                baselineWeightKg = 65.0,
                baselineSets = 4,
                baselineReps = 12
            ),
            ExerciseEntity(
                id = "ex_db_ohp",
                nameZh = "哑铃推举",
                nameEn = "Dumbbell Overhead Press",
                category = "推类",
                primaryMuscle = "三角肌前中束",
                secondaryMuscles = "肱三头肌、上胸",
                equipmentType = "哑铃",
                weightMeasureType = WeightMeasureType.DUMBBELL_SINGLE.name,
                instructions = "记录单只哑铃重量；收紧核心避免腰椎过度反弓。",
                baselineSummary = "单只 17.5kg × 4组 × 12次",
                baselineWeightKg = 17.5,
                baselineSets = 4,
                baselineReps = 12
            ),
            ExerciseEntity(
                id = "ex_db_lateral_raise",
                nameZh = "哑铃侧平举",
                nameEn = "Dumbbell Lateral Raise",
                category = "孤立",
                primaryMuscle = "三角肌中束",
                secondaryMuscles = "斜方肌上束",
                equipmentType = "哑铃",
                weightMeasureType = WeightMeasureType.DUMBBELL_SINGLE.name,
                instructions = "微屈肘沿肩胛平面抬至与肩齐平，顶峰短暂停顿。",
                baselineSummary = null
            ),
            ExerciseEntity(
                id = "ex_cable_tricep_pushdown",
                nameZh = "绳索下压",
                nameEn = "Cable Triceps Pushdown",
                category = "孤立",
                primaryMuscle = "肱三头肌",
                secondaryMuscles = "",
                equipmentType = "绳索",
                weightMeasureType = WeightMeasureType.MACHINE_STACK.name,
                instructions = "大臂贴紧体侧固定，专注伸肘发力。",
                baselineSummary = null
            ),
            ExerciseEntity(
                id = "ex_incline_db_bench",
                nameZh = "上斜哑铃卧推",
                nameEn = "Incline Dumbbell Bench Press",
                category = "推类",
                primaryMuscle = "上胸肌",
                secondaryMuscles = "三角肌前束、肱三头肌",
                equipmentType = "哑铃",
                weightMeasureType = WeightMeasureType.DUMBBELL_SINGLE.name,
                instructions = "凳面约 30°，记录单只哑铃重量。",
                baselineSummary = null
            ),
            ExerciseEntity(
                id = "ex_cable_face_pull",
                nameZh = "绳索面拉",
                nameEn = "Cable Face Pull",
                category = "拉类",
                primaryMuscle = "三角肌后束",
                secondaryMuscles = "肩袖肌群、中斜方肌",
                equipmentType = "绳索",
                weightMeasureType = WeightMeasureType.MACHINE_STACK.name,
                instructions = "向眉心方向拉动并做肩外旋，保护肩关节健康。",
                baselineSummary = null
            ),
            ExerciseEntity(
                id = "ex_db_curl",
                nameZh = "哑铃弯举",
                nameEn = "Dumbbell Biceps Curl",
                category = "孤立",
                primaryMuscle = "肱二头肌",
                secondaryMuscles = "肱肌、前臂",
                equipmentType = "哑铃",
                weightMeasureType = WeightMeasureType.DUMBBELL_SINGLE.name,
                instructions = "控制离心下放，避免借力摆动。",
                baselineSummary = null
            ),
            // Lower body & Core (nullable baselines where unknown)
            ExerciseEntity(
                id = "ex_barbell_squat",
                nameZh = "杠铃深蹲",
                nameEn = "Barbell Back Squat",
                category = "下肢",
                primaryMuscle = "股四头肌",
                secondaryMuscles = "臀大肌、核心",
                equipmentType = "杠铃",
                weightMeasureType = WeightMeasureType.BARBELL_TOTAL.name,
                instructions = "历史数据未知，建议从轻重量建立动作模式。",
                baselineSummary = null,
                baselineWeightKg = null
            ),
            ExerciseEntity(
                id = "ex_deadlift",
                nameZh = "硬拉",
                nameEn = "Deadlift",
                category = "下肢",
                primaryMuscle = "后链肌群",
                secondaryMuscles = "臀大肌、腘绳肌、竖脊肌",
                equipmentType = "杠铃",
                weightMeasureType = WeightMeasureType.BARBELL_TOTAL.name,
                instructions = "初始档案备注：基本不做；可按需启用或使用哑铃RDL替代。",
                userNotes = "基本不做",
                baselineSummary = null,
                baselineWeightKg = null
            ),
            ExerciseEntity(
                id = "ex_goblet_squat",
                nameZh = "高脚杯深蹲",
                nameEn = "Goblet Squat",
                category = "下肢",
                primaryMuscle = "股四头肌",
                secondaryMuscles = "臀大肌、核心",
                equipmentType = "哑铃",
                weightMeasureType = WeightMeasureType.DUMBBELL_SINGLE.name,
                instructions = "胸前抱一只哑铃，膝盖沿脚尖方向下蹲；前两周可做2组适应。",
                baselineSummary = null,
                baselineWeightKg = null
            ),
            ExerciseEntity(
                id = "ex_db_rdl",
                nameZh = "哑铃罗马尼亚硬拉",
                nameEn = "Dumbbell Romanian Deadlift",
                category = "下肢",
                primaryMuscle = "腘绳肌",
                secondaryMuscles = "臀大肌、下背",
                equipmentType = "哑铃",
                weightMeasureType = WeightMeasureType.DUMBBELL_SINGLE.name,
                instructions = "髋关节铰链后推，背部保持中立，感受大腿后侧拉伸。",
                baselineSummary = null,
                baselineWeightKg = null
            ),
            ExerciseEntity(
                id = "ex_leg_press",
                nameZh = "器械腿举",
                nameEn = "Machine Leg Press",
                category = "下肢",
                primaryMuscle = "股四头肌",
                secondaryMuscles = "臀大肌",
                equipmentType = "器械",
                weightMeasureType = WeightMeasureType.MACHINE_STACK.name,
                instructions = "下背紧贴靠垫，膝盖不锁死，初始重量待确认。",
                baselineSummary = null,
                baselineWeightKg = null
            ),
            ExerciseEntity(
                id = "ex_bulgarian_split_squat",
                nameZh = "保加利亚分腿蹲",
                nameEn = "Bulgarian Split Squat",
                category = "下肢",
                primaryMuscle = "臀大肌与股四头肌",
                secondaryMuscles = "髋稳定肌群",
                equipmentType = "哑铃",
                weightMeasureType = WeightMeasureType.DUMBBELL_SINGLE.name,
                instructions = "单腿稳定发力，对跑者单腿力量非常友好，可先自重或轻哑铃。",
                baselineSummary = null,
                baselineWeightKg = null
            ),
            ExerciseEntity(
                id = "ex_standing_calf_raise",
                nameZh = "站姿提踵",
                nameEn = "Standing Calf Raise",
                category = "下肢",
                primaryMuscle = "小腿三头肌",
                secondaryMuscles = "跟腱稳定性",
                equipmentType = "器械",
                weightMeasureType = WeightMeasureType.MACHINE_STACK.name,
                instructions = "底部充分拉伸，顶峰停顿 1 秒，保护跑者小腿与跟腱。",
                baselineSummary = null,
                baselineWeightKg = null
            ),
            ExerciseEntity(
                id = "ex_dead_bug",
                nameZh = "死虫式",
                nameEn = "Dead Bug",
                category = "核心",
                primaryMuscle = "深层核心",
                secondaryMuscles = "腹横肌、骨盆稳定",
                equipmentType = "自重",
                weightMeasureType = WeightMeasureType.BODYWEIGHT.name,
                instructions = "下腰始终紧贴地面，对侧手脚缓慢伸展并配合呼气。",
                baselineSummary = null,
                baselineWeightKg = null
            ),
            ExerciseEntity(
                id = "ex_plank",
                nameZh = "平板支撑",
                nameEn = "Plank",
                category = "核心",
                primaryMuscle = "核心肌群",
                secondaryMuscles = "肩胛稳定",
                equipmentType = "自重",
                weightMeasureType = WeightMeasureType.BODYWEIGHT.name,
                instructions = "次数栏可记录保持秒数（如 60 秒），收腹夹臀不塌腰。",
                baselineSummary = null,
                baselineWeightKg = null
            )
        )
        exercises.forEach { strengthDao.insertExerciseIfAbsent(it) }
    }

    private suspend fun seedAdaptiveTemplates(strengthDao: com.example.data.local.dao.StrengthDao) {
        val defaults = listOf(
            AdaptiveExerciseTemplateEntity(
                id = "aet_bench_good_1",
                exerciseId = "ex_barbell_bench",
                fatigueLevel = "GOOD",
                planLabel = "杠铃卧推顶组",
                weightKg = 70.0,
                sets = 1,
                repsMin = 3,
                repsMax = 5,
                targetRir = 2.0,
                restSeconds = 180,
                orderIndex = 1,
                notes = "状态良好时执行顶组"
            ),
            AdaptiveExerciseTemplateEntity(
                id = "aet_bench_good_2",
                exerciseId = "ex_barbell_bench",
                fatigueLevel = "GOOD",
                planLabel = "杠铃卧推退阶组",
                weightKg = 60.0,
                sets = 3,
                repsMin = 8,
                repsMax = 10,
                targetRir = 2.0,
                restSeconds = 150,
                orderIndex = 2,
                notes = "控制节奏完成容量组"
            ),
            AdaptiveExerciseTemplateEntity(
                id = "aet_bench_normal_1",
                exerciseId = "ex_barbell_bench",
                fatigueLevel = "NORMAL",
                planLabel = "杠铃卧推温和容量组",
                weightKg = 57.5,
                sets = 3,
                repsMin = 8,
                repsMax = 12,
                targetRir = 2.0,
                restSeconds = 120,
                orderIndex = 1,
                notes = "状态一般参考 55～60kg × 3～4组 × 8～12次"
            ),
            AdaptiveExerciseTemplateEntity(
                id = "aet_bench_fatigued_1",
                exerciseId = "ex_barbell_bench",
                fatigueLevel = "FATIGUED",
                planLabel = "杠铃卧推疲劳适应组",
                weightKg = 50.0,
                sets = 4,
                repsMin = 10,
                repsMax = 12,
                targetRir = 2.0,
                restSeconds = 120,
                orderIndex = 1,
                notes = "疲劳期 50kg × 2～4组 × 10～12次，优先按热身与 RIR 灵活增减组数"
            ),
            AdaptiveExerciseTemplateEntity(
                id = "aet_bench_severe_1",
                exerciseId = "ex_barbell_bench",
                fatigueLevel = "SEVERE",
                planLabel = "轻量技术练习（可选）",
                weightKg = 40.0,
                sets = 2,
                repsMin = 10,
                repsMax = 12,
                targetRir = 4.0,
                restSeconds = 90,
                orderIndex = 1,
                notes = "非常疲劳时优先休息或极轻量技术保持"
            )
        )
        defaults.forEach { strengthDao.insertAdaptiveTemplateIfAbsent(it) }
    }

    private suspend fun seedWorkoutTemplates(
        planDao: com.example.data.local.dao.PlanDao,
        strengthDao: com.example.data.local.dao.StrengthDao
    ) {
        val templates = listOf(
            WorkoutTemplateEntity(
                id = PlanEngine.TPL_UPPER_A,
                name = "上肢A训练",
                category = WorkoutCategory.STRENGTH.name,
                description = "卧推顶组+退阶组、引体、划船、推举、侧平举、绳索下压",
                isSystemDefault = true
            ),
            WorkoutTemplateEntity(
                id = PlanEngine.TPL_LOWER_CORE,
                name = "下肢力量+核心",
                category = WorkoutCategory.STRENGTH.name,
                description = "高脚杯深蹲、哑铃RDL、腿举、保加利亚分腿蹲、提踵、死虫式、平板支撑（初始重量待确认）",
                isSystemDefault = true
            ),
            WorkoutTemplateEntity(
                id = PlanEngine.TPL_UPPER_B,
                name = "上肢B训练",
                category = WorkoutCategory.STRENGTH.name,
                description = "杠铃卧推容量组、上斜哑铃卧推、高位下拉、坐姿划船、侧平举、面拉、弯举",
                isSystemDefault = true
            ),
            WorkoutTemplateEntity(
                id = PlanEngine.TPL_RUN_EASY_6K,
                name = "6km 轻松跑",
                category = WorkoutCategory.RUNNING.name,
                runType = RunType.EASY.name,
                plannedDistanceKm = 6.0,
                targetPaceMinSec = 315,
                targetPaceMaxSec = 350,
                targetHrMin = 135,
                targetHrMax = 150,
                isSystemDefault = true
            ),
            WorkoutTemplateEntity(
                id = PlanEngine.TPL_RUN_QUALITY_8K,
                name = "8km 质量跑",
                category = WorkoutCategory.RUNNING.name,
                runType = RunType.STEADY.name,
                plannedDistanceKm = 8.0,
                targetPaceMinSec = 275,
                targetPaceMaxSec = 295,
                targetHrMin = 150,
                targetHrMax = 165,
                isSystemDefault = true
            ),
            WorkoutTemplateEntity(
                id = PlanEngine.TPL_RUN_RECOVERY_5K,
                name = "5km 恢复跑",
                category = WorkoutCategory.RUNNING.name,
                runType = RunType.RECOVERY.name,
                plannedDistanceKm = 5.0,
                targetPaceMinSec = 340,
                targetPaceMaxSec = 380,
                targetHrMin = 125,
                targetHrMax = 140,
                isSystemDefault = true
            ),
            WorkoutTemplateEntity(
                id = PlanEngine.TPL_RUN_LONG_12K,
                name = "12km 长距离有氧跑",
                category = WorkoutCategory.RUNNING.name,
                runType = RunType.LONG_SLOW.name,
                plannedDistanceKm = 12.0,
                targetPaceMinSec = 315,
                targetPaceMaxSec = 350,
                targetHrMin = 135,
                targetHrMax = 150,
                isSystemDefault = true
            )
        )
        templates.forEach { planDao.insertWorkoutTemplateIfAbsent(it) }

        val prescriptions = listOf(
            // Upper A
            ExercisePrescriptionEntity("pr_ua_1", PlanEngine.TPL_UPPER_A, "ex_barbell_bench", 1, "顶组", 1, 3, 5, 70.0, 180, "状态良好执行 70kg 顶组；疲劳可自适应下调"),
            ExercisePrescriptionEntity("pr_ua_2", PlanEngine.TPL_UPPER_A, "ex_barbell_bench", 2, "退阶组", 3, 8, 10, 60.0, 150, "控制节奏完成退阶容量组"),
            ExercisePrescriptionEntity("pr_ua_3", PlanEngine.TPL_UPPER_A, "ex_pull_up", 3, "", 3, 5, 6, 0.0, 120, "自重标准动作"),
            ExercisePrescriptionEntity("pr_ua_4", PlanEngine.TPL_UPPER_A, "ex_seated_row", 4, "", 3, 10, 12, 62.5, 90, "参考范围 60～65kg"),
            ExercisePrescriptionEntity("pr_ua_5", PlanEngine.TPL_UPPER_A, "ex_db_ohp", 5, "", 3, 10, 12, 17.5, 120, "单只哑铃重量"),
            ExercisePrescriptionEntity("pr_ua_6", PlanEngine.TPL_UPPER_A, "ex_db_lateral_raise", 6, "", 3, 12, 15, null, 60, "初始重量待确认"),
            ExercisePrescriptionEntity("pr_ua_7", PlanEngine.TPL_UPPER_A, "ex_cable_tricep_pushdown", 7, "", 2, 12, 15, null, 60, "初始重量待确认"),

            // Lower + Core (all initial weights null = TBD, never auto-assigned)
            ExercisePrescriptionEntity("pr_lc_1", PlanEngine.TPL_LOWER_CORE, "ex_goblet_squat", 1, "", 3, 8, 10, null, 120, "前两周可先做2组"),
            ExercisePrescriptionEntity("pr_lc_2", PlanEngine.TPL_LOWER_CORE, "ex_db_rdl", 2, "", 3, 8, 10, null, 120, "前两周可先做2组"),
            ExercisePrescriptionEntity("pr_lc_3", PlanEngine.TPL_LOWER_CORE, "ex_leg_press", 3, "", 2, 10, 12, null, 120, "重量待确认"),
            ExercisePrescriptionEntity("pr_lc_4", PlanEngine.TPL_LOWER_CORE, "ex_bulgarian_split_squat", 4, "", 2, 8, 8, null, 90, "每侧 8 次"),
            ExercisePrescriptionEntity("pr_lc_5", PlanEngine.TPL_LOWER_CORE, "ex_standing_calf_raise", 5, "", 3, 12, 15, null, 60, "跑者小腿强化"),
            ExercisePrescriptionEntity("pr_lc_6", PlanEngine.TPL_LOWER_CORE, "ex_dead_bug", 6, "", 2, 12, 16, null, 45, "自重核心控制"),
            ExercisePrescriptionEntity("pr_lc_7", PlanEngine.TPL_LOWER_CORE, "ex_plank", 7, "", 2, 45, 60, null, 45, "次数栏记秒数"),

            // Upper B
            ExercisePrescriptionEntity("pr_ub_1", PlanEngine.TPL_UPPER_B, "ex_barbell_bench", 1, "", 4, 8, 10, 60.0, 150, "60kg 常规容量组"),
            ExercisePrescriptionEntity("pr_ub_2", PlanEngine.TPL_UPPER_B, "ex_incline_db_bench", 2, "", 3, 10, 12, null, 120, "单只哑铃，重量待确认"),
            ExercisePrescriptionEntity("pr_ub_3", PlanEngine.TPL_UPPER_B, "ex_lat_pulldown", 3, "", 3, 10, 12, 55.0, 90, "55kg"),
            ExercisePrescriptionEntity("pr_ub_4", PlanEngine.TPL_UPPER_B, "ex_seated_row", 4, "", 3, 10, 12, 62.5, 90, "参考 60～65kg"),
            ExercisePrescriptionEntity("pr_ub_5", PlanEngine.TPL_UPPER_B, "ex_db_lateral_raise", 5, "", 3, 12, 15, null, 60, ""),
            ExercisePrescriptionEntity("pr_ub_6", PlanEngine.TPL_UPPER_B, "ex_cable_face_pull", 6, "", 2, 15, 15, null, 60, ""),
            ExercisePrescriptionEntity("pr_ub_7", PlanEngine.TPL_UPPER_B, "ex_db_curl", 7, "", 2, 10, 12, null, 60, "")
        )
        prescriptions.forEach { strengthDao.insertPrescriptionIfAbsent(it) }
    }

    private suspend fun seedNutritionData(nutritionDao: com.example.data.local.dao.NutritionDao) {
        val foods = listOf(
            FoodEntity(id = "food_meat_bun", name = "肉包", brand = "早餐常见", aliases = "猪肉包,大肉包,鲜肉包", category = "主食点心", kcalPer100g = 227.0, proteinPer100g = 7.8, carbsPer100g = 30.5, fatPer100g = 8.2, fiberPer100g = 1.5, defaultServingAmount = 1.0, defaultServingUnit = "个", gramsPerUnit = 100.0, weightState = FoodWeightState.READY_TO_EAT.name, sourceLabel = "常见中式点心估算值", isEstimated = true, isFavorite = true),
            FoodEntity(id = "food_mantou", name = "馒头", brand = "主食常见", aliases = "白馒头,刀切馒头", category = "主食", kcalPer100g = 223.0, proteinPer100g = 7.0, carbsPer100g = 47.0, fatPer100g = 1.1, fiberPer100g = 1.3, defaultServingAmount = 1.0, defaultServingUnit = "个", gramsPerUnit = 100.0, weightState = FoodWeightState.COOKED.name, sourceLabel = "中国食物成分表参考估算", isEstimated = true, isFavorite = true),
            FoodEntity(id = "food_egg", name = "鸡蛋（带壳/水煮）", brand = "日常", aliases = "水煮蛋,白煮蛋,全蛋", category = "蛋奶蛋白", kcalPer100g = 144.0, proteinPer100g = 13.0, carbsPer100g = 1.1, fatPer100g = 9.5, fiberPer100g = 0.0, defaultServingAmount = 1.0, defaultServingUnit = "个", gramsPerUnit = 55.0, weightState = FoodWeightState.COOKED.name, sourceLabel = "中国食物成分表参考估算（按可食部约55g/个）", isEstimated = true, isFavorite = true),
            FoodEntity(id = "food_milk", name = "纯牛奶", brand = "乳制品", aliases = "全脂牛奶,鲜奶", category = "蛋奶蛋白", kcalPer100g = 64.0, proteinPer100g = 3.2, carbsPer100g = 4.8, fatPer100g = 3.6, fiberPer100g = 0.0, defaultServingAmount = 250.0, defaultServingUnit = "毫升", gramsPerUnit = 1.0, weightState = FoodWeightState.READY_TO_EAT.name, sourceLabel = "市售全脂纯牛奶营养标签估算", isEstimated = true, isFavorite = true),
            FoodEntity(id = "food_rice_cooked", name = "米饭（熟）", brand = "主食", aliases = "白米饭,大米饭", category = "主食", kcalPer100g = 116.0, proteinPer100g = 2.6, carbsPer100g = 25.9, fatPer100g = 0.3, fiberPer100g = 0.3, defaultServingAmount = 1.0, defaultServingUnit = "碗", gramsPerUnit = 150.0, weightState = FoodWeightState.COOKED.name, sourceLabel = "中国食物成分表参考估算（1碗约150g）", isEstimated = true, isFavorite = true),
            FoodEntity(id = "food_chicken_breast", name = "鸡胸肉（生重）", brand = "高蛋白", aliases = "鸡小胸,鸡肉", category = "肉类蛋白", kcalPer100g = 118.0, proteinPer100g = 24.0, carbsPer100g = 0.5, fatPer100g = 1.9, fiberPer100g = 0.0, defaultServingAmount = 150.0, defaultServingUnit = "克", gramsPerUnit = 1.0, weightState = FoodWeightState.RAW.name, sourceLabel = "中国食物成分表参考估算", isEstimated = true, isFavorite = true),
            FoodEntity(id = "food_beef_lean", name = "瘦牛肉（生重）", brand = "高蛋白", aliases = "牛腱子,牛里脊", category = "肉类蛋白", kcalPer100g = 125.0, proteinPer100g = 21.5, carbsPer100g = 0.2, fatPer100g = 4.2, fiberPer100g = 0.0, defaultServingAmount = 150.0, defaultServingUnit = "克", gramsPerUnit = 1.0, weightState = FoodWeightState.RAW.name, sourceLabel = "中国食物成分表参考估算", isEstimated = true, isFavorite = false),
            FoodEntity(id = "food_fish_fillet", name = "鱼肉（清蒸/去骨）", brand = "高蛋白", aliases = "巴沙鱼,鲈鱼,鳕鱼", category = "肉类蛋白", kcalPer100g = 112.0, proteinPer100g = 20.5, carbsPer100g = 0.0, fatPer100g = 3.0, fiberPer100g = 0.0, defaultServingAmount = 150.0, defaultServingUnit = "克", gramsPerUnit = 1.0, weightState = FoodWeightState.COOKED.name, sourceLabel = "常见低脂鱼类估算值", isEstimated = true, isFavorite = false),
            FoodEntity(id = "food_banana", name = "香蕉（去皮）", brand = "水果", aliases = "训前香蕉", category = "水果", kcalPer100g = 89.0, proteinPer100g = 1.1, carbsPer100g = 22.8, fatPer100g = 0.3, fiberPer100g = 2.6, defaultServingAmount = 1.0, defaultServingUnit = "个", gramsPerUnit = 115.0, weightState = FoodWeightState.READY_TO_EAT.name, sourceLabel = "USDA/通用估算值（1根可食部约115g）", isEstimated = true, isFavorite = true),
            FoodEntity(id = "food_oats", name = "燕麦片（干重）", brand = "主食", aliases = "即食燕麦,纯燕麦", category = "主食", kcalPer100g = 377.0, proteinPer100g = 13.5, carbsPer100g = 66.0, fatPer100g = 6.8, fiberPer100g = 10.0, defaultServingAmount = 50.0, defaultServingUnit = "克", gramsPerUnit = 1.0, weightState = FoodWeightState.RAW.name, sourceLabel = "常见纯燕麦片标签估算", isEstimated = true, isFavorite = false),
            FoodEntity(id = "food_vegetables", name = "绿叶蔬菜（清炒/水煮少油）", brand = "蔬菜", aliases = "青菜,西兰花,菠菜,生菜", category = "蔬菜", kcalPer100g = 30.0, proteinPer100g = 2.0, carbsPer100g = 4.2, fatPer100g = 0.6, fiberPer100g = 2.2, defaultServingAmount = 1.0, defaultServingUnit = "份", gramsPerUnit = 200.0, weightState = FoodWeightState.COOKED.name, sourceLabel = "混合蔬菜估算值（1份约200g，不含重油）", isEstimated = true, isFavorite = true),
            FoodEntity(id = "food_whey_protein", name = "乳清蛋白粉", brand = "补剂", aliases = "蛋白粉,分离乳清", category = "运动补剂", kcalPer100g = 390.0, proteinPer100g = 78.0, carbsPer100g = 8.0, fatPer100g = 5.0, fiberPer100g = 0.0, defaultServingAmount = 1.0, defaultServingUnit = "份", gramsPerUnit = 30.0, weightState = FoodWeightState.READY_TO_EAT.name, sourceLabel = "常见分离/浓缩乳清估算（1勺约30g）", isEstimated = true, isFavorite = true)
        )
        foods.forEach { nutritionDao.insertFoodIfAbsent(it) }

        // Multi-specification servings per food (V1.1 §4.4)
        val servings = listOf(
            FoodServingOptionEntity("fs_egg_1", "food_egg", "1个 (约55g)", 55.0, true, 1),
            FoodServingOptionEntity("fs_egg_2", "food_egg", "50g", 50.0, false, 2),
            FoodServingOptionEntity("fs_egg_3", "food_egg", "100g", 100.0, false, 3),
            FoodServingOptionEntity("fs_milk_1", "food_milk", "100ml", 100.0, false, 1),
            FoodServingOptionEntity("fs_milk_2", "food_milk", "250ml (1盒)", 250.0, true, 2),
            FoodServingOptionEntity("fs_milk_3", "food_milk", "500ml", 500.0, false, 3),
            FoodServingOptionEntity("fs_bun_1", "food_meat_bun", "小份 (70g)", 70.0, false, 1),
            FoodServingOptionEntity("fs_bun_2", "food_meat_bun", "中份/1个 (100g)", 100.0, true, 2),
            FoodServingOptionEntity("fs_bun_3", "food_meat_bun", "大份 (130g)", 130.0, false, 3),
            FoodServingOptionEntity("fs_mantou_1", "food_mantou", "小个 (80g)", 80.0, false, 1),
            FoodServingOptionEntity("fs_mantou_2", "food_mantou", "常规1个 (100g)", 100.0, true, 2),
            FoodServingOptionEntity("fs_mantou_3", "food_mantou", "大个 (130g)", 130.0, false, 3),
            FoodServingOptionEntity("fs_rice_1", "food_rice_cooked", "半碗 (100g)", 100.0, false, 1),
            FoodServingOptionEntity("fs_rice_2", "food_rice_cooked", "1碗 (150g)", 150.0, true, 2),
            FoodServingOptionEntity("fs_rice_3", "food_rice_cooked", "大碗 (220g)", 220.0, false, 3),
            FoodServingOptionEntity("fs_whey_1", "food_whey_protein", "1勺 (30g)", 30.0, true, 1),
            FoodServingOptionEntity("fs_whey_2", "food_whey_protein", "1.5勺 (45g)", 45.0, false, 2)
        )
        servings.forEach { nutritionDao.insertFoodServingIfAbsent(it) }

        // Default Meal Templates (Shortcuts ONLY — never auto-logged!)
        nutritionDao.insertMealTemplateIfAbsent(
            MealTemplateEntity(
                id = "mt_breakfast_default",
                name = "常用早餐（2肉包 + 2鸡蛋）",
                defaultMealType = MealType.BREAKFAST.name,
                description = "快捷录入常用早餐组合，可随时调整数量或食材"
            )
        )
        nutritionDao.insertMealTemplateItemIfAbsent(
            MealTemplateItemEntity("mti_b1", "mt_breakfast_default", "food_meat_bun", "肉包", 2.0, "个", null, 1)
        )
        nutritionDao.insertMealTemplateItemIfAbsent(
            MealTemplateItemEntity("mti_b2", "mt_breakfast_default", "food_egg", "鸡蛋（带壳/水煮）", 2.0, "个", null, 2)
        )

        nutritionDao.insertMealTemplateIfAbsent(
            MealTemplateEntity(
                id = "mt_dinner_default",
                name = "常用晚餐（2馒头+2鸡蛋+500ml牛奶+蔬菜）",
                defaultMealType = MealType.DINNER.name,
                description = "快捷录入常用晚餐组合，可按需修改份量"
            )
        )
        nutritionDao.insertMealTemplateItemIfAbsent(
            MealTemplateItemEntity("mti_d1", "mt_dinner_default", "food_mantou", "馒头", 2.0, "个", null, 1)
        )
        nutritionDao.insertMealTemplateItemIfAbsent(
            MealTemplateItemEntity("mti_d2", "mt_dinner_default", "food_egg", "鸡蛋（带壳/水煮）", 2.0, "个", null, 2)
        )
        nutritionDao.insertMealTemplateItemIfAbsent(
            MealTemplateItemEntity("mti_d3", "mt_dinner_default", "food_milk", "纯牛奶", 500.0, "毫升", null, 3)
        )
        nutritionDao.insertMealTemplateItemIfAbsent(
            MealTemplateItemEntity("mti_d4", "mt_dinner_default", "food_vegetables", "绿叶蔬菜（清炒/水煮少油）", 1.0, "份", null, 4)
        )

        // Recommended Pre-Workout Snack Template (V1.1 §4.3)
        nutritionDao.insertMealTemplateIfAbsent(
            MealTemplateEntity(
                id = "mt_pre_workout_default",
                name = "推荐训练前加餐（香蕉+馒头+乳清蛋白粉）",
                defaultMealType = MealType.PRE_WORKOUT.name,
                description = "快捷补碳与易吸收蛋白组合，仅作为快捷选择，不会自动计入当日记录"
            )
        )
        nutritionDao.insertMealTemplateItemIfAbsent(
            MealTemplateItemEntity("mti_pw1", "mt_pre_workout_default", "food_banana", "香蕉（去皮）", 1.0, "个", null, 1)
        )
        nutritionDao.insertMealTemplateItemIfAbsent(
            MealTemplateItemEntity("mti_pw2", "mt_pre_workout_default", "food_mantou", "馒头", 1.0, "个", null, 2)
        )
        nutritionDao.insertMealTemplateItemIfAbsent(
            MealTemplateItemEntity("mti_pw3", "mt_pre_workout_default", "food_whey_protein", "乳清蛋白粉", 1.0, "份", null, 3)
        )

        // Default Nutrition Target Rules (Global + Training Day Carb Cycling)
        val rules = listOf(
            NutritionTargetEntity(
                id = "nt_global_default",
                scope = NutritionRuleScope.GLOBAL_DEFAULT.name,
                scopeKey = "DEFAULT",
                label = "全局平均每日目标（已含常规训练消耗）",
                targetCaloriesKcal = 2700,
                targetProteinG = 170,
                targetCarbsG = 335,
                targetFatG = 75,
                effectiveFromDateIso = "2020-01-01"
            ),
            NutritionTargetEntity(
                id = "nt_rest_day",
                scope = NutritionRuleScope.TRAINING_DAY_TYPE.name,
                scopeKey = TrainingDayType.REST_DAY.name,
                label = "休息日目标",
                targetCaloriesKcal = 2450,
                targetProteinG = 170,
                targetCarbsG = 275,
                targetFatG = 74,
                effectiveFromDateIso = "2020-01-01"
            ),
            NutritionTargetEntity(
                id = "nt_single_session",
                scope = NutritionRuleScope.TRAINING_DAY_TYPE.name,
                scopeKey = TrainingDayType.SINGLE_SESSION.name,
                label = "单项训练日目标",
                targetCaloriesKcal = 2650,
                targetProteinG = 170,
                targetCarbsG = 325,
                targetFatG = 74,
                effectiveFromDateIso = "2020-01-01"
            ),
            NutritionTargetEntity(
                id = "nt_double_session",
                scope = NutritionRuleScope.TRAINING_DAY_TYPE.name,
                scopeKey = TrainingDayType.DOUBLE_SESSION.name,
                label = "双项训练日目标",
                targetCaloriesKcal = 2800,
                targetProteinG = 170,
                targetCarbsG = 360,
                targetFatG = 75,
                effectiveFromDateIso = "2020-01-01"
            ),
            NutritionTargetEntity(
                id = "nt_long_run",
                scope = NutritionRuleScope.TRAINING_DAY_TYPE.name,
                scopeKey = TrainingDayType.LONG_RUN.name,
                label = "长距离跑步日目标",
                targetCaloriesKcal = 2850,
                targetProteinG = 170,
                targetCarbsG = 385,
                targetFatG = 70,
                effectiveFromDateIso = "2020-01-01"
            )
        )
        rules.forEach { nutritionDao.insertTargetRuleIfAbsent(it) }
    }
}
