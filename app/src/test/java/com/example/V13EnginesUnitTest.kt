package com.example

import com.example.data.local.entity.AdaptiveExerciseTemplateEntity
import com.example.data.local.entity.AdjustmentRuleEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.DailyNutritionMetaEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.FoodEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.FoodServingOptionEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.domain.analytics.BodyOsAnalyticsEngine
import com.example.domain.engine.AdaptiveTrainingEngine
import com.example.domain.engine.CanteenCookingStyle
import com.example.domain.engine.CanteenEstimatorEngine
import com.example.domain.engine.CanteenOilLevel
import com.example.domain.engine.CanteenProteinType
import com.example.domain.engine.CanteenStapleType
import com.example.domain.engine.DateUtils
import com.example.domain.engine.DynamicAdjustmentEngine
import com.example.domain.engine.NutritionTargetResolver
import com.example.domain.model.FatigueLevel
import com.example.domain.model.NutritionLogCompleteness
import com.example.domain.model.PhaseType
import com.example.domain.model.RunType
import com.example.domain.model.SessionCompletionTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for BodyOS V1.1-V1.3 deterministic engines:
 * BodyOsAnalyticsEngine, CanteenEstimatorEngine, NutritionTargetResolver (v1.2+),
 * AdaptiveTrainingEngine (data-driven & inter-set), and DynamicAdjustmentEngine (phase-aware).
 */
class V13EnginesUnitTest {

    // --- 1. BodyOsAnalyticsEngine ---

    @Test
    fun `7-day moving average uses true calendar window and never zero-fills missing dates`() {
        val measurements = listOf(
            BodyMeasurementEntity(id = "m1", dateIso = "2026-04-01", weightKg = 80.0),
            // 2026-04-02..03 missing
            BodyMeasurementEntity(id = "m2", dateIso = "2026-04-04", weightKg = 79.0),
            BodyMeasurementEntity(id = "m3", dateIso = "2026-04-07", weightKg = 78.0),
            // 2026-04-10 is >6 days after 2026-04-01, so window [2026-04-04..2026-04-10] excludes 80.0
            BodyMeasurementEntity(id = "m4", dateIso = "2026-04-10", weightKg = 77.0)
        )
        val result = BodyOsAnalyticsEngine.analyzeBodyMetrics(measurements, todayIso = "2026-04-10")
        assertEquals(4, result.trendPoints.size)
        // On 2026-04-07 window is [04-01..04-07] -> avg(80, 79, 78) = 79.0
        assertEquals(79.0, result.trendPoints[2].movingAvg7dKg, 0.01)
        // On 2026-04-10 window is [04-04..04-10] -> avg(79, 78, 77) = 78.0 (80.0 dropped, missing days not zero-filled)
        assertEquals(78.0, result.trendPoints[3].movingAvg7dKg, 0.01)
    }

    @Test
    fun `dynamic TDEE returns insufficient when complete food days or span are below threshold`() {
        val measurements = listOf(
            BodyMeasurementEntity(id = "m1", dateIso = "2026-04-01", weightKg = 80.0),
            BodyMeasurementEntity(id = "m2", dateIso = "2026-04-05", weightKg = 79.5)
        )
        val tdee = BodyOsAnalyticsEngine.estimateDynamicTdee(
            startIso = "2026-04-01",
            endIso = "2026-04-14",
            measurements = measurements,
            foodLogs = emptyList(),
            dailyMetas = emptyList()
        )
        assertFalse(tdee.isSufficientData)
        assertNull(tdee.pointEstimateKcal)
    }

    @Test
    fun `dynamic TDEE computes realistic band when 14d complete food and weight data exist`() {
        val start = "2026-04-01"
        val end = "2026-04-21"
        val measurements = (0..20 step 2).map { i ->
            val d = DateUtils.plusDays(start, i)
            // Losing ~0.5kg across 20 days (~0.05kg/day in second half vs first half)
            BodyMeasurementEntity(id = "m$i", dateIso = d, weightKg = 80.0 - i * 0.04)
        }
        val foodLogs = (0..20).map { i ->
            val d = DateUtils.plusDays(start, i)
            FoodLogEntity(
                id = "fl$i",
                dateIso = d,
                mealType = "LUNCH",
                foodNameSnapshot = "完整三餐合计",
                amount = 1.0,
                unit = "份",
                snapshotCaloriesKcal = 2500.0,
                snapshotProteinG = 170.0,
                snapshotCarbsG = 300.0,
                snapshotFatG = 68.0
            )
        }
        val metas = (0..20).map { i ->
            DailyNutritionMetaEntity(
                dateIso = DateUtils.plusDays(start, i),
                completenessStatus = NutritionLogCompleteness.COMPLETE.name
            )
        }
        val tdee = BodyOsAnalyticsEngine.estimateDynamicTdee(
            startIso = start,
            endIso = end,
            measurements = measurements,
            foodLogs = foodLogs,
            dailyMetas = metas
        )
        assertTrue(tdee.isSufficientData)
        val point = tdee.pointEstimateKcal!!
        assertTrue("Expected TDEE > intake since weight dropped, got $point", point > 2600)
        assertTrue(tdee.estimatedMinKcal!! < point)
        assertTrue(tdee.estimatedMaxKcal!! > point)
    }

    @Test
    fun `validated Epley 1RM rejects reps above 12 and RIR above 4`() {
        val valid = BodyOsAnalyticsEngine.estimate1RmValidated(weightKg = 70.0, reps = 5, rir = 2.0)
        assertNotNull(valid)
        assertEquals(70.0 * (1.0 + 5.0 / 30.0), valid!!, 0.01)

        assertEquals(80.0, BodyOsAnalyticsEngine.estimate1RmValidated(80.0, 1, 0.0)!!, 0.01)
        assertNull(BodyOsAnalyticsEngine.estimate1RmValidated(50.0, reps = 15, rir = 2.0))
        assertNull(BodyOsAnalyticsEngine.estimate1RmValidated(60.0, reps = 8, rir = 5.0))
        assertNull(BodyOsAnalyticsEngine.estimate1RmValidated(0.0, reps = 5, rir = 1.0))
    }

    @Test
    fun `muscle group volume applies configurable secondary weight without double counting`() {
        val bench = ExerciseEntity(
            id = "ex_bench",
            nameZh = "杠铃卧推",
            category = "推类",
            primaryMuscle = "胸大肌",
            secondaryMuscles = "三角肌前束、肱三头肌",
            equipmentType = "杠铃",
            weightMeasureType = "BARBELL_TOTAL"
        )
        val sets = (1..4).map { idx ->
            WorkoutSetEntity(
                id = "s$idx",
                sessionId = "sess1",
                exerciseId = "ex_bench",
                exerciseNameSnapshot = "杠铃卧推",
                weightMeasureTypeSnapshot = "BARBELL_TOTAL",
                exerciseOrder = 0,
                setOrder = idx,
                actualWeightKg = 60.0,
                actualReps = 10,
                isCompleted = true,
                isWorkingSet = true
            )
        }
        val groups = BodyOsAnalyticsEngine.analyzeMuscleGroups(sets, listOf(bench), secondaryWeight = 0.5)
        val chest = groups.first { it.groupName == "胸部" }
        val shoulder = groups.first { it.groupName == "肩部" }
        val arm = groups.first { it.groupName == "手臂" }
        assertEquals(4.0, chest.primarySets, 0.01)
        assertEquals(4.0, chest.effectiveSets, 0.01)
        assertEquals(2.0, shoulder.secondarySets, 0.01)
        assertEquals(2.0, arm.effectiveSets, 0.01)
    }

    @Test
    fun `cumulative fatigue does not trigger on a single off day but triggers on 3 consecutive declining sessions`() {
        val s1 = WorkoutSessionEntity(id = "s1", title = "上肢A", dateIso = "2026-04-01", status = "COMPLETED")
        val s2 = WorkoutSessionEntity(id = "s2", title = "上肢A", dateIso = "2026-04-04", status = "COMPLETED")
        val s3 = WorkoutSessionEntity(id = "s3", title = "上肢A", dateIso = "2026-04-08", status = "COMPLETED")

        // Only 2 sessions -> single off day must NOT trigger
        val twoSessionSets = listOf(
            workingSet("w1", "s1", "ex_barbell_bench", 70.0, 5),
            workingSet("w2", "s2", "ex_barbell_bench", 60.0, 5)
        )
        val alertOffDay = BodyOsAnalyticsEngine.detectCumulativeFatigue(listOf(s1, s2), twoSessionSets, emptyList())
        assertFalse(alertOffDay.isTriggered)

        // 3 consecutive declining sessions (>4% drop) -> MUST trigger
        val threeDecliningSets = listOf(
            workingSet("w1", "s1", "ex_barbell_bench", 70.0, 5), // e1RM ~81.7
            workingSet("w2", "s2", "ex_barbell_bench", 65.0, 5), // e1RM ~75.8
            workingSet("w3", "s3", "ex_barbell_bench", 60.0, 5)  // e1RM ~70.0
        )
        val alertTriggered = BodyOsAnalyticsEngine.detectCumulativeFatigue(listOf(s1, s2, s3), threeDecliningSets, emptyList())
        assertTrue(alertTriggered.isTriggered)
        assertEquals(1, alertTriggered.declinedSessionsCount)
        assertTrue(alertTriggered.checklist.isNotEmpty())
    }

    @Test
    fun `running analytics calculates distance-weighted average pace`() {
        val runs = listOf(
            // 2km in 800s (400s/km)
            RunningSessionEntity(id = "r1", dateIso = "2026-04-01", distanceKm = 2.0, durationSec = 800, avgPaceSecPerKm = 400, runType = RunType.RECOVERY.name),
            // 10km in 3000s (300s/km)
            RunningSessionEntity(id = "r2", dateIso = "2026-04-03", distanceKm = 10.0, durationSec = 3000, avgPaceSecPerKm = 300, runType = RunType.STEADY.name)
        )
        val stats = BodyOsAnalyticsEngine.analyzeRunning(runs)
        // Simple avg would be 350s/km; true distance-weighted is 3800 / 12 = 317s/km
        assertEquals(317, stats.distanceWeightedAvgPaceSecPerKm)
        assertEquals(12.0, stats.totalDistanceKm, 0.01)
        assertEquals(2, stats.totalRuns)
    }

    @Test
    fun `cross-module correlations guard insufficient samples and compute valid Pearson r when sufficient`() {
        val insufficient = BodyOsAnalyticsEngine.analyzeCrossModuleCorrelations(
            measurements = emptyList(),
            foodLogs = emptyList(),
            runs = emptyList(),
            sessions = emptyList(),
            sets = emptyList(),
            recoveryLogs = listOf(
                RecoveryLogEntity(id = "r1", dateIso = "2026-04-01", fatigueLevel = FatigueLevel.GOOD.name, restingHrBpm = 46),
                RecoveryLogEntity(id = "r2", dateIso = "2026-04-02", fatigueLevel = FatigueLevel.FATIGUED.name, restingHrBpm = 54)
            ),
            minSamples = 5
        )
        assertTrue(insufficient.all { !it.isSufficient && it.conclusion.contains("暂无法判断") })

        // 6 strongly correlated RHR vs Fatigue samples
        val logs = listOf(
            RecoveryLogEntity(id = "r1", dateIso = "2026-04-01", fatigueLevel = FatigueLevel.GOOD.name, restingHrBpm = 45),
            RecoveryLogEntity(id = "r2", dateIso = "2026-04-02", fatigueLevel = FatigueLevel.GOOD.name, restingHrBpm = 46),
            RecoveryLogEntity(id = "r3", dateIso = "2026-04-03", fatigueLevel = FatigueLevel.NORMAL.name, restingHrBpm = 49),
            RecoveryLogEntity(id = "r4", dateIso = "2026-04-04", fatigueLevel = FatigueLevel.NORMAL.name, restingHrBpm = 50),
            RecoveryLogEntity(id = "r5", dateIso = "2026-04-05", fatigueLevel = FatigueLevel.FATIGUED.name, restingHrBpm = 54),
            RecoveryLogEntity(id = "r6", dateIso = "2026-04-06", fatigueLevel = FatigueLevel.SEVERE.name, restingHrBpm = 58)
        )
        val sufficient = BodyOsAnalyticsEngine.analyzeCrossModuleCorrelations(
            measurements = emptyList(),
            foodLogs = emptyList(),
            runs = emptyList(),
            sessions = emptyList(),
            sets = emptyList(),
            recoveryLogs = logs,
            minSamples = 5
        )
        val rhrCorr = sufficient.first { it.id == "rhr_vs_fatigue" }
        assertTrue(rhrCorr.isSufficient)
        assertNotNull(rhrCorr.pearsonR)
        assertTrue("Expected strong positive r, got ${rhrCorr.pearsonR}", rhrCorr.pearsonR!! > 0.90)
    }

    // --- 2. CanteenEstimatorEngine ---

    @Test
    fun `canteen estimator returns plus-minus 15 pct uncertainty bounds and reflects oil level`() {
        val light = CanteenEstimatorEngine.estimate(
            staple = CanteenStapleType.RICE_ONE,
            protein = CanteenProteinType.POULTRY_LEAN,
            proteinPortions = 1.0,
            vegPortions = 1.0,
            cookingStyle = CanteenCookingStyle.STIR_FRY,
            oilLevel = CanteenOilLevel.LIGHT
        )
        val heavy = CanteenEstimatorEngine.estimate(
            staple = CanteenStapleType.RICE_ONE,
            protein = CanteenProteinType.POULTRY_LEAN,
            proteinPortions = 1.0,
            vegPortions = 1.0,
            cookingStyle = CanteenCookingStyle.STIR_FRY,
            oilLevel = CanteenOilLevel.HEAVY
        )
        assertTrue(heavy.caloriesKcal > light.caloriesKcal)
        assertTrue(heavy.fatG > light.fatG)
        assertEquals(light.caloriesKcal * 0.85, light.uncertaintyRangeKcal.first.toDouble(), 2.0)
        assertEquals(light.caloriesKcal * 1.15, light.uncertaintyRangeKcal.second.toDouble(), 2.0)
    }

    // --- 3. NutritionTargetResolver (Multi-serving & Lock Recalc) ---

    @Test
    fun `multi-serving option resolves grams and unknown serving option returns null`() {
        val egg = FoodEntity(
            id = "food_egg",
            name = "煮鸡蛋",
            kcalPer100g = 144.0,
            proteinPer100g = 13.0,
            carbsPer100g = 1.1,
            fatPer100g = 9.5,
            defaultServingUnit = "个",
            gramsPerUnit = 55.0
        )
        val servings = listOf(
            FoodServingOptionEntity(id = "fs1", foodId = "food_egg", label = "1个(55g)", gramsEquivalent = 55.0, isDefault = true),
            FoodServingOptionEntity(id = "fs2", foodId = "food_egg", label = "未知份量", gramsEquivalent = null, isDefault = false)
        )
        val known = NutritionTargetResolver.calculateMacrosIfKnown(egg, 2.0, "1个(55g)", servings)
        assertNotNull(known)
        assertEquals(110.0, known!!.first, 0.01)
        assertEquals(144.0 * 1.1, known.second.caloriesKcal, 0.1)

        val unknown = NutritionTargetResolver.calculateMacrosIfKnown(egg, 1.0, "未知份量", servings)
        assertNull(unknown)
    }

    @Test
    fun `calorie-priority recalculation respects locked protein and warns when locked exceeds target`() {
        val macroPriority = NutritionTargetResolver.recalculateCaloriesFromMacros(170, 335, 75)
        assertEquals(170 * 4 + 335 * 4 + 75 * 9, macroPriority.caloriesKcal)

        // Lock protein (170g = 680 kcal) and fat (75g = 675 kcal), lower total calories to 2400 -> carbs = (2400 - 1355)/4 = 261g
        val lockedRes = NutritionTargetResolver.recalculateFromCaloriesWithLocks(
            targetCaloriesKcal = 2400,
            proteinG = 170,
            carbsG = 335,
            fatG = 75,
            lockProtein = true,
            lockCarbs = false,
            lockFat = true
        )
        assertEquals(170, lockedRes.proteinG)
        assertEquals(75, lockedRes.fatG)
        assertEquals(261, lockedRes.carbsG)
        assertNull(lockedRes.warning)

        // Locked calories exceed target -> warning emitted
        val overLocked = NutritionTargetResolver.recalculateFromCaloriesWithLocks(
            targetCaloriesKcal = 1200,
            proteinG = 200,
            carbsG = 200,
            fatG = 60,
            lockProtein = true,
            lockCarbs = true,
            lockFat = false
        )
        assertNotNull(overLocked.warning)
    }

    // --- 4. AdaptiveTrainingEngine ---

    @Test
    fun `adaptive engine reads DB templates first and evaluates inter-set suggestions accurately`() {
        val customTemplate = AdaptiveExerciseTemplateEntity(
            id = "at_custom_bench",
            exerciseId = "ex_barbell_bench",
            fatigueLevel = FatigueLevel.FATIGUED.name,
            planLabel = "自定义疲劳卧推",
            weightKg = 52.5,
            sets = 4,
            repsMin = 10,
            repsMax = 12
        )
        val rec = AdaptiveTrainingEngine.recommend(
            selectedFatigue = FatigueLevel.FATIGUED,
            adaptiveTemplates = listOf(customTemplate)
        )
        assertEquals("自定义疲劳卧推", rec.benchPressPlan.first().label)
        assertEquals(52.5, rec.benchPressPlan.first().weightKg!!, 0.01)

        // Inter-set: hit failure (RIR = 0.0) -> suggest weight drop and longer rest
        val hardSet = workingSet("s1", "sess", "ex_barbell_bench", 60.0, 8, rir = 0.0, restSec = 120)
        val hardSug = AdaptiveTrainingEngine.suggestNextSet(hardSet, remainingSetsCount = 2, weightIncrementKg = 2.5)
        assertTrue(hardSug.shouldAlert)
        assertEquals(57.5, hardSug.suggestedNextWeightKg!!, 0.01)
        assertEquals(150, hardSug.suggestedRestSeconds)

        // Inter-set: discomfort -> stop exercise immediately
        val discomfortSug = AdaptiveTrainingEngine.suggestNextSet(hardSet, remainingSetsCount = 2, hasDiscomfort = true)
        assertTrue(discomfortSug.shouldStopExercise)

        // Session evaluation with fatigue adjustment -> ADAPTIVE_COMPLETED (not failure)
        val eval = AdaptiveTrainingEngine.evaluateSession(
            sets = listOf(
                workingSet("s1", "sess", "ex_barbell_bench", 50.0, 12, rir = 2.0),
                workingSet("s2", "sess", "ex_barbell_bench", 50.0, 12, rir = 2.0),
                workingSet("s3", "sess", "ex_barbell_bench", 50.0, 12, rir = 1.5),
                workingSet("s4", "sess", "ex_barbell_bench", 50.0, 12, rir = 1.5)
            ),
            fatigueLevel = FatigueLevel.FATIGUED,
            hadAdaptiveAdjustment = true
        )
        assertEquals(SessionCompletionTag.ADAPTIVE_COMPLETED, eval.completionTag)
        assertEquals(4, eval.effectiveWorkingSets)
    }

    // --- 5. DynamicAdjustmentEngine (V1.2+ Phase-aware, Completeness, Floor, Cooldown) ---

    @Test
    fun `dynamic adjustment excludes partial days, enforces calorie floor and cooldown, and handles maintenance and muscle gain`() {
        val rule = AdjustmentRuleEntity(
            minDaysRequired = 14,
            minWeightEntriesRequired = 6,
            minFoodLogDaysRequired = 10,
            minCaloriesFloorKcal = 1800,
            minDaysBetweenAdjustments = 14
        )
        val start = "2026-04-01"
        val today = "2026-04-14"
        val flatWeights = (0..13 step 2).map { i ->
            BodyMeasurementEntity(id = "m$i", dateIso = DateUtils.plusDays(start, i), weightKg = 80.0)
        }
        val completeFoods = (0..13).map { i ->
            FoodLogEntity(
                id = "f$i",
                dateIso = DateUtils.plusDays(start, i),
                mealType = "LUNCH",
                foodNameSnapshot = "餐食",
                amount = 1.0,
                unit = "份",
                snapshotCaloriesKcal = 2500.0,
                snapshotProteinG = 170.0,
                snapshotCarbsG = 300.0,
                snapshotFatG = 68.0
            )
        }
        // Mark all days as PARTIAL -> should NOT recommend cutting calories
        val partialMetas = (0..13).map { i ->
            DailyNutritionMetaEntity(dateIso = DateUtils.plusDays(start, i), completenessStatus = NutritionLogCompleteness.PARTIAL.name)
        }
        val sugPartial = DynamicAdjustmentEngine.evaluate(
            todayIso = today,
            currentTargetKcal = 2600,
            rule = rule,
            measurements = flatWeights,
            foodLogs = completeFoods,
            recoveryLogs = emptyList(),
            dailyMetas = partialMetas,
            activePhaseType = PhaseType.FAT_LOSS
        )
        assertEquals(0, sugPartial.suggestedDeltaKcal)

        // All COMPLETE, but current target already at calorie floor (1800) -> should NOT drop below floor
        val completeMetas = (0..13).map { i ->
            DailyNutritionMetaEntity(dateIso = DateUtils.plusDays(start, i), completenessStatus = NutritionLogCompleteness.COMPLETE.name)
        }
        val sugFloor = DynamicAdjustmentEngine.evaluate(
            todayIso = today,
            currentTargetKcal = 1800,
            rule = rule,
            measurements = flatWeights,
            foodLogs = completeFoods,
            recoveryLogs = emptyList(),
            dailyMetas = completeMetas,
            activePhaseType = PhaseType.FAT_LOSS
        )
        assertEquals(1800, sugFloor.suggestedValueKcal)
        assertTrue(sugFloor.riskWarning.isNotBlank())

        // Cooldown guard: accepted 5 days ago -> must hold steady
        val sugCooldown = DynamicAdjustmentEngine.evaluate(
            todayIso = today,
            currentTargetKcal = 2600,
            rule = rule,
            measurements = flatWeights,
            foodLogs = completeFoods,
            recoveryLogs = emptyList(),
            dailyMetas = completeMetas,
            activePhaseType = PhaseType.FAT_LOSS,
            lastAcceptedSuggestionDateIso = "2026-04-09"
        )
        assertEquals(0, sugCooldown.suggestedDeltaKcal)
        assertTrue(sugCooldown.triggerCondition.contains("观察期"))

        // MUSCLE_GAIN phase with flat weight -> should suggest increasing calories
        val sugBulk = DynamicAdjustmentEngine.evaluate(
            todayIso = today,
            currentTargetKcal = 2800,
            rule = rule,
            measurements = flatWeights,
            foodLogs = completeFoods,
            recoveryLogs = emptyList(),
            dailyMetas = completeMetas,
            activePhaseType = PhaseType.MUSCLE_GAIN
        )
        assertTrue("Expected positive calorie delta in muscle gain with flat weight", sugBulk.suggestedDeltaKcal > 0)

        // MAINTENANCE phase with stable weight -> should hold calories
        val sugMaint = DynamicAdjustmentEngine.evaluate(
            todayIso = today,
            currentTargetKcal = 2800,
            rule = rule,
            measurements = flatWeights,
            foodLogs = completeFoods,
            recoveryLogs = emptyList(),
            dailyMetas = completeMetas,
            activePhaseType = PhaseType.MAINTENANCE
        )
        assertEquals(0, sugMaint.suggestedDeltaKcal)
    }

    private fun workingSet(
        id: String,
        sessionId: String,
        exerciseId: String,
        weightKg: Double,
        reps: Int,
        rir: Double = 2.0,
        restSec: Int = 120
    ) = WorkoutSetEntity(
        id = id,
        sessionId = sessionId,
        exerciseId = exerciseId,
        exerciseNameSnapshot = "杠铃卧推",
        weightMeasureTypeSnapshot = "BARBELL_TOTAL",
        exerciseOrder = 0,
        setOrder = 1,
        plannedRepsMin = 8,
        plannedRepsMax = 12,
        actualWeightKg = weightKg,
        actualReps = reps,
        rir = rir,
        restSeconds = restSec,
        isCompleted = true,
        isWorkingSet = true
    )
}
