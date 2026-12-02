package com.example

import com.example.data.local.entity.AdjustmentRuleEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.DailyNutritionTargetEntity
import com.example.data.local.entity.FoodEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.NutritionTargetEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.domain.engine.AdaptiveTrainingEngine
import com.example.domain.engine.DateUtils
import com.example.domain.engine.DynamicAdjustmentEngine
import com.example.domain.engine.HeartRateZoneCalculator
import com.example.domain.engine.NutritionTargetResolver
import com.example.domain.model.FatigueLevel
import com.example.domain.model.NutritionRuleScope
import com.example.domain.model.RunType
import com.example.domain.model.TrainingDayType
import com.example.domain.model.WorkoutCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainEnginesUnitTest {

    @Test
    fun `date utils iso arithmetic and day of week`() {
        assertEquals("2026-12-01", DateUtils.plusDays("2026-11-30", 1))
        assertEquals(1, DateUtils.dayOfWeekIso("2026-11-30")) // Monday
        assertEquals(7, DateUtils.dayOfWeekIso("2026-12-06")) // Sunday
        assertEquals(84, DateUtils.daysBetween("2026-11-30", DateUtils.plusDays("2026-11-30", 84)))
        assertEquals("3'56\"/km", DateUtils.formatPace(236))
    }

    @Test
    fun `adaptive training bench press fatigued recommends 50kg and never marks as failure`() {
        val rec = AdaptiveTrainingEngine.recommend(
            selectedFatigue = FatigueLevel.FATIGUED,
            ranEarlierToday = true
        )
        assertFalse(rec.isRestSuggested)
        assertEquals(50.0, rec.benchPressPlan.first().weightKg!!, 0.01)
        assertEquals(4, rec.benchPressPlan.first().sets)
        assertEquals(10, rec.benchPressPlan.first().repsMin)
        assertEquals(12, rec.benchPressPlan.first().repsMax)

        val loggedSets = (1..4).map { idx ->
            WorkoutSetEntity(
                id = "s$idx",
                sessionId = "sess1",
                exerciseId = "ex_barbell_bench",
                exerciseNameSnapshot = "杠铃卧推",
                weightMeasureTypeSnapshot = "BARBELL_TOTAL",
                exerciseOrder = 1,
                setOrder = idx,
                plannedWeightKg = 70.0,
                actualWeightKg = 50.0,
                actualReps = 12,
                rir = 2.0,
                isCompleted = true
            )
        }
        val eval = AdaptiveTrainingEngine.evaluateSession(loggedSets, FatigueLevel.FATIGUED)
        assertEquals(4, eval.effectiveWorkingSets)
        assertTrue(eval.qualityLabel.contains("高质量"))
        assertFalse(eval.qualityLabel.contains("失败"))
    }

    @Test
    fun `heart rate zone models stay strictly separated`() {
        val configs = HeartRateZoneCalculator.buildDefaultConfigs(maxHr = 189, restingHr = 47, lthr = 175)
        assertEquals(4, configs.size)
        val maxHrZ2 = configs.first { it.modelType == "MAX_HR_PERCENT" }.z2MaxBpm
        val hrrZ2 = configs.first { it.modelType == "HRR_KARVONEN" }.z2MaxBpm
        val lthrZ2 = configs.first { it.modelType == "LTHR_PERCENT" }.z2MaxBpm
        assertTrue("Karvonen Z2 max should differ from MaxHR% Z2 max", hrrZ2 != maxHrZ2)
        assertTrue("LTHR Z2 max should differ from MaxHR% Z2 max", lthrZ2 != maxHrZ2)
    }

    @Test
    fun `nutrition target resolver respects priority and locked past snapshot`() {
        val rules = listOf(
            NutritionTargetEntity("r1", NutritionRuleScope.GLOBAL_DEFAULT.name, "DEFAULT", "全局", 2700, 170, 335, 75, "2020-01-01"),
            NutritionTargetEntity("r2", NutritionRuleScope.TRAINING_DAY_TYPE.name, TrainingDayType.DOUBLE_SESSION.name, "双项日", 2800, 170, 360, 75, "2020-01-01"),
            NutritionTargetEntity("r3", NutritionRuleScope.DATE_OVERRIDE.name, "2026-12-01", "临时覆盖", 3000, 180, 400, 70, "2026-12-01")
        )
        val doubleDayWorkouts = listOf(
            ScheduledWorkoutEntity("w1", null, null, 1, "2026-11-30", "6km跑", WorkoutCategory.RUNNING.name, runType = RunType.EASY.name, plannedDistanceKm = 6.0),
            ScheduledWorkoutEntity("w2", null, null, 1, "2026-11-30", "上肢A", WorkoutCategory.STRENGTH.name)
        )

        // Double session rule applies on 2026-11-30 when carb cycling is ON
        val resolvedDouble = NutritionTargetResolver.resolveForDate(
            dateIso = "2026-11-30",
            todayIso = "2026-11-30",
            rules = rules,
            existingDailySnapshot = null,
            scheduledWorkoutsForDate = doubleDayWorkouts,
            activePhase = null,
            carbCyclingEnabled = true
        )
        assertEquals(2800, resolvedDouble.targetCaloriesKcal)
        assertEquals(NutritionRuleScope.TRAINING_DAY_TYPE, resolvedDouble.sourceScope)

        // Date override wins over training day type
        val resolvedOverride = NutritionTargetResolver.resolveForDate(
            dateIso = "2026-12-01",
            todayIso = "2026-11-30",
            rules = rules,
            existingDailySnapshot = null,
            scheduledWorkoutsForDate = doubleDayWorkouts,
            activePhase = null,
            carbCyclingEnabled = true
        )
        assertEquals(3000, resolvedOverride.targetCaloriesKcal)
        assertEquals(NutritionRuleScope.DATE_OVERRIDE, resolvedOverride.sourceScope)

        // Locked historical snapshot is never overwritten by newer rules
        val lockedPast = DailyNutritionTargetEntity("2026-11-25", 2500, 160, 300, 70, "GLOBAL_DEFAULT", "历史", "REST_DAY", isLocked = true)
        val resolvedPast = NutritionTargetResolver.resolveForDate(
            dateIso = "2026-11-25",
            todayIso = "2026-11-30",
            rules = rules,
            existingDailySnapshot = lockedPast,
            scheduledWorkoutsForDate = emptyList(),
            activePhase = null,
            carbCyclingEnabled = true
        )
        assertEquals(2500, resolvedPast.targetCaloriesKcal)
        assertEquals(160, resolvedPast.targetProteinG)
        assertTrue(resolvedPast.isLockedHistory)
    }

    @Test
    fun `food macro calculation returns null when unit conversion is unknown`() {
        val unknownUnitFood = FoodEntity(
            id = "f_test",
            name = "自定义菜品",
            kcalPer100g = 150.0,
            proteinPer100g = 10.0,
            carbsPer100g = 15.0,
            fatPer100g = 5.0,
            defaultServingAmount = 1.0,
            defaultServingUnit = "份",
            gramsPerUnit = null
        )
        assertNull(NutritionTargetResolver.calculateMacrosIfKnown(unknownUnitFood, 1.0, "份"))
        assertNotNull(NutritionTargetResolver.calculateMacrosIfKnown(unknownUnitFood, 200.0, "克"))
    }

    @Test
    fun `dynamic adjustment returns insufficient data without misleading calorie cut`() {
        val rule = AdjustmentRuleEntity()
        val onlyTwoWeights = listOf(
            BodyMeasurementEntity("m1", "2026-11-28", weightKg = 80.0),
            BodyMeasurementEntity("m2", "2026-11-30", weightKg = 80.0)
        )
        val suggestion = DynamicAdjustmentEngine.evaluate(
            todayIso = "2026-11-30",
            currentTargetKcal = 2700,
            rule = rule,
            measurements = onlyTwoWeights,
            foodLogs = emptyList(),
            recoveryLogs = emptyList()
        )
        assertTrue(suggestion.isInsufficientData)
        assertEquals(0, suggestion.suggestedDeltaKcal)
        assertEquals(2700, suggestion.suggestedValueKcal)
    }

    @Test
    fun `dynamic adjustment protects against calorie cut when fatigued or strength drops`() {
        val rule = AdjustmentRuleEntity()
        val measurements = (0..14 step 2).map { dayOffset ->
            BodyMeasurementEntity(
                id = "m$dayOffset",
                dateIso = DateUtils.plusDays("2026-11-15", dayOffset),
                weightKg = 80.0
            )
        }
        val foodLogs = (0..14).map { dayOffset ->
            FoodLogEntity(
                id = "fl$dayOffset",
                dateIso = DateUtils.plusDays("2026-11-15", dayOffset),
                mealType = "LUNCH",
                foodNameSnapshot = "餐食",
                amount = 1.0,
                unit = "份",
                snapshotCaloriesKcal = 2700.0,
                snapshotProteinG = 170.0,
                snapshotCarbsG = 335.0,
                snapshotFatG = 75.0
            )
        }
        val highFatigue = (0..5).map { d ->
            RecoveryLogEntity(
                id = "r$d",
                dateIso = DateUtils.plusDays("2026-11-20", d),
                fatigueLevel = FatigueLevel.FATIGUED.name
            )
        }
        val suggestion = DynamicAdjustmentEngine.evaluate(
            todayIso = "2026-11-29",
            currentTargetKcal = 2700,
            rule = rule,
            measurements = measurements,
            foodLogs = foodLogs,
            recoveryLogs = highFatigue,
            strengthChangePct = -6.0
        )
        assertFalse(suggestion.isInsufficientData)
        assertEquals(0, suggestion.suggestedDeltaKcal)
        assertTrue(suggestion.reason.contains("不应继续下调热量"))
    }
}
