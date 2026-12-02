package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BodyOsDatabase
import com.example.data.local.entity.AdaptiveRuleEntity
import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.RecoveryLogEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.data.local.entity.WorkoutSessionEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.domain.analytics.AdvancedAnalyticsEngine
import com.example.domain.engine.AdaptiveRuleAction
import com.example.domain.engine.AdaptiveRuleCondition
import com.example.domain.engine.AdaptiveRuleEngine
import com.example.domain.engine.DateUtils
import com.example.domain.engine.RuleSimulationInput
import com.example.domain.model.AdaptiveRuleActionType
import com.example.domain.model.FatigueLevel
import com.example.domain.model.RuleLogicOperator
import com.example.domain.model.RulePriorityTier
import com.example.domain.model.WeightMeasureType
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

/**
 * Verifies V1.5 Visual Adaptive Rule Engine (all 8 test scenarios) and Advanced Analytics Engine
 * (separate sRPE & TRIMP, HR zone distribution, RIR distribution, all 8 cross-module correlations, and sample guards).
 */
@RunWith(RobolectricTestRunner::class)
class AdaptiveRuleAndAnalyticsUnitTest {

    private lateinit var db: BodyOsDatabase
    private val ruleEngine = AdaptiveRuleEngine()

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, BodyOsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun rule1_andConditionsTriggerCorrectly() {
        val rules = ruleEngine.buildDefaultBuiltInRules()
        val result = ruleEngine.simulate(
            rules,
            RuleSimulationInput(
                baseWeightKg = 70.0,
                baseSets = 4,
                sleepHours = 5.5,
                todayRunKm = 10.0,
                fatigueLevel = FatigueLevel.GOOD
            )
        )
        assertTrue(result.matchedRules.any { it.ruleId == "builtin_daily_sleep_and_run" && !it.blockedByHigherPriority })
        assertEquals(62.5, result.afterPlan.weightKg!!, 0.01) // 70 * 0.9 = 63 -> rounded to 2.5kg = 62.5
        assertEquals(3, result.afterPlan.sets)
    }

    @Test
    fun rule2_orConditionsTriggerOnSingleCondition() {
        val rules = ruleEngine.buildDefaultBuiltInRules()
        val result = ruleEngine.simulate(
            rules,
            RuleSimulationInput(
                baseWeightKg = 80.0,
                fatigueLevel = FatigueLevel.GOOD,
                restingHrDeltaBpm = 8 // >= 7 triggers OR rule even when fatigue is GOOD
            )
        )
        assertTrue(result.matchedRules.any { it.ruleId == "builtin_daily_high_fatigue_or_rhr" })
        assertEquals(67.5, result.afterPlan.weightKg!!, 0.01) // 80 * 0.85 = 68 -> 67.5
        assertEquals(3.0, result.afterPlan.targetRir, 0.01)
    }

    @Test
    fun rule3_painSafetyRuleStrictlyBlocksProgressionRule() {
        val rules = ruleEngine.buildDefaultBuiltInRules()
        val result = ruleEngine.simulate(
            rules,
            RuleSimulationInput(
                baseWeightKg = 70.0,
                fatigueLevel = FatigueLevel.GOOD,
                consecutiveSuccessSessions = 3, // Would normally trigger +2.5kg progression!
                hasPain = true                  // Safety rule MUST block progression!
            )
        )
        assertTrue(result.afterPlan.isSkippedToRecovery)
        assertTrue(result.afterPlan.progressionBlocked)
        assertEquals(0, result.afterPlan.sets)
        assertEquals(70.0, result.afterPlan.weightKg!!, 0.01) // Did NOT increase to 72.5!
        assertTrue(result.matchedRules.any { it.ruleId == "builtin_progression_steady" && it.blockedByHigherPriority })
        assertTrue(result.conflictNotes.isNotEmpty())
    }

    @Test
    fun rule4_interSetNearFailureReducesNextWeightAndExtendsRest() {
        val rules = ruleEngine.buildDefaultBuiltInRules()
        val result = ruleEngine.simulate(
            rules,
            RuleSimulationInput(
                baseWeightKg = 60.0,
                baseRestSeconds = 120,
                lastSetRir = 0.5
            )
        )
        assertEquals(57.5, result.afterPlan.weightKg!!, 0.01)
        assertEquals(150, result.afterPlan.restSeconds)
    }

    @Test
    fun rule5_bodyweightAndTimedExercisesDoNotBlindlyApplyKgAdjustments() {
        val rules = ruleEngine.buildDefaultBuiltInRules()
        val result = ruleEngine.simulate(
            rules,
            RuleSimulationInput(
                exerciseId = "ex_pull_up",
                exerciseName = "引体向上",
                weightMeasureType = WeightMeasureType.BODYWEIGHT,
                baseWeightKg = null,
                baseRepsMin = 6,
                baseRepsMax = 10,
                sleepHours = 5.0,
                todayRunKm = 9.0
            )
        )
        assertNull(result.afterPlan.weightKg)
        assertEquals(8, result.afterPlan.repsMax) // Adapted reps instead of kg!
    }

    @Test
    fun rule6_disabledAndOutOfDateRulesAreIgnored() {
        val customRule = AdaptiveRuleEntity(
            id = "custom_expired",
            name = "已过期减重规则",
            priorityTier = RulePriorityTier.DAILY_STATE.name,
            priority = 60,
            logicOperator = RuleLogicOperator.AND.name,
            conditionsJson = ruleEngine.serializeConditions(listOf(AdaptiveRuleCondition("TODAY_RUN_KM", "GTE", 1.0))),
            actionsJson = ruleEngine.serializeActions(listOf(AdaptiveRuleAction(AdaptiveRuleActionType.ADJUST_WEIGHT_KG.name, -5.0))),
            effectiveFromIso = "2025-01-01",
            effectiveUntilIso = "2025-01-31",
            isEnabled = true
        )
        val disabledRule = customRule.copy(id = "custom_disabled", effectiveUntilIso = null, isEnabled = false)

        val result = ruleEngine.simulate(
            listOf(customRule, disabledRule),
            RuleSimulationInput(dateIso = "2026-04-06", baseWeightKg = 70.0, todayRunKm = 5.0)
        )
        assertTrue(result.matchedRules.isEmpty())
        assertEquals(70.0, result.afterPlan.weightKg!!, 0.01)
    }

    @Test
    fun rule7_ruleVersioningAndPureDryRunNeverMutateDb() = runTest {
        ruleEngine.ensureBuiltInRulesSeeded(db.adaptiveRuleDao())
        val initialRules = db.adaptiveRuleDao().getAllRulesOnce()
        assertEquals(5, initialRules.size)

        val edited = ruleEngine.saveRuleWithVersion(
            db.adaptiveRuleDao(),
            initialRules.first().copy(description = "更新说明"),
            changeNote = "测试版本保存"
        )
        assertEquals(2, edited.version)
        val versions = db.adaptiveRuleDao().getRuleVersionsOnce(edited.id)
        assertEquals(1, versions.size)
        assertEquals(2, versions.first().version)

        // Dry run simulation must NOT create any sessions or modify rules
        val sim = ruleEngine.simulate(db.adaptiveRuleDao().getEnabledRulesOnce(), RuleSimulationInput(hasPain = true))
        assertTrue(sim.afterPlan.isSkippedToRecovery)
        assertEquals(0, db.strengthDao().getAllSessions().size)
    }

    @Test
    fun rule8_customSubstituteActionAppliesCleanly() {
        val subRule = AdaptiveRuleEntity(
            id = "sub_1",
            name = "下肢酸痛替换为轻器械",
            priorityTier = RulePriorityTier.DAILY_STATE.name,
            priority = 65,
            logicOperator = RuleLogicOperator.AND.name,
            conditionsJson = ruleEngine.serializeConditions(listOf(AdaptiveRuleCondition("SORENESS_LEVEL", "GTE", 4.0))),
            actionsJson = ruleEngine.serializeActions(
                listOf(AdaptiveRuleAction(AdaptiveRuleActionType.SWITCH_EXERCISE.name, targetValue = "坐姿器械腿举"))
            ),
            isEnabled = true
        )
        val result = ruleEngine.simulate(
            listOf(subRule),
            RuleSimulationInput(exerciseName = "杠铃深蹲", sorenessLevel = 4)
        )
        assertEquals("坐姿器械腿举", result.afterPlan.exerciseName)
        assertEquals("坐姿器械腿举", result.afterPlan.substituteExerciseName)
    }

    @Test
    fun advancedAnalytics_separatesSrpeAndTrimpAndGuardsInsufficientCorrelations() {
        val runs = (0..9).map { idx ->
            RunningSessionEntity(
                id = "r_$idx",
                dateIso = DateUtils.plusDays("2026-04-01", idx),
                runType = if (idx % 3 == 0) "LACTATE_THRESHOLD" else "EASY",
                distanceKm = 8.0 + idx * 0.5,
                durationSec = 2400,
                avgPaceSecPerKm = 300 - idx * 2,
                avgHrBpm = 152 + idx,
                rpe = 6.0
            )
        }

        val load = AdvancedAnalyticsEngine.analyzeRunningLoad(
            allRuns = runs,
            runDetailsByRunId = emptyMap(),
            startIso = "2026-04-01",
            endIso = "2026-04-10",
            restingHrBpm = 47,
            maxHrBpm = 189
        )
        assertNotNull(load.totalSessionRpeLoad)
        assertNotNull(load.totalBanisterTrimp)
        // sRPE = 10 runs * 40 min * 6.0 = 2400.0
        assertEquals(2400.0, load.totalSessionRpeLoad!!, 0.1)
        assertTrue(load.totalBanisterTrimp!! > 0.0)
        assertTrue(load.trimpFormulaNote.contains("不混算"))
        assertTrue(load.volumeChangeCaveat.contains("并非伤病概率预测"))

        // Missing HR returns null TRIMP cleanly
        assertNull(AdvancedAnalyticsEngine.computeBanisterTrimp(2400, null, 47, 189))

        // 8 cross-module correlations: with only 2 sessions -> insufficient -> MUST say "暂无法判断"
        val twoSessions = listOf(
            WorkoutSessionEntity(id = "s1", dateIso = "2026-04-02", title = "上肢", status = "COMPLETED"),
            WorkoutSessionEntity(id = "s2", dateIso = "2026-04-05", title = "下肢", status = "COMPLETED")
        )
        val sets = listOf(
            WorkoutSetEntity(
                id = "st1",
                sessionId = "s1",
                exerciseId = "ex_barbell_bench",
                exerciseNameSnapshot = "卧推",
                weightMeasureTypeSnapshot = "BARBELL_TOTAL",
                exerciseOrder = 0,
                setOrder = 1,
                actualWeightKg = 70.0,
                actualReps = 5,
                rir = 2.0,
                isCompleted = true
            ),
            WorkoutSetEntity(
                id = "st2",
                sessionId = "s2",
                exerciseId = "ex_squat",
                exerciseNameSnapshot = "深蹲",
                weightMeasureTypeSnapshot = "BARBELL_TOTAL",
                exerciseOrder = 0,
                setOrder = 1,
                actualWeightKg = 80.0,
                actualReps = 8,
                rir = 2.0,
                isCompleted = true
            )
        )
        val exercises = listOf(
            ExerciseEntity(
                id = "ex_barbell_bench",
                nameZh = "杠铃卧推",
                category = "推类",
                primaryMuscle = "胸部",
                equipmentType = "杠铃",
                weightMeasureType = "BARBELL_TOTAL"
            ),
            ExerciseEntity(
                id = "ex_squat",
                nameZh = "深蹲",
                category = "下肢",
                primaryMuscle = "股四头肌",
                equipmentType = "杠铃",
                weightMeasureType = "BARBELL_TOTAL"
            )
        )
        val measurements = (0..9).map { idx ->
            BodyMeasurementEntity(
                id = "m_$idx",
                dateIso = DateUtils.plusDays("2026-04-01", idx),
                weightKg = 80.0 - idx * 0.1,
                restingHrBpm = 47 + (idx % 3),
                sleepHours = 7.5
            )
        }
        val foods = (0..9).map { idx ->
            FoodLogEntity(
                id = "f_$idx",
                dateIso = DateUtils.plusDays("2026-04-01", idx),
                foodNameSnapshot = "套餐",
                mealType = "LUNCH",
                amount = 1.0,
                unit = "份",
                snapshotCaloriesKcal = 2000.0 + idx * 50.0,
                snapshotProteinG = 150.0,
                snapshotCarbsG = 220.0,
                snapshotFatG = 60.0
            )
        }

        val correlations = AdvancedAnalyticsEngine.analyzeAll8Correlations(
            startIso = "2026-04-01",
            endIso = "2026-04-10",
            measurements = measurements,
            foodLogs = foods,
            runs = runs,
            sessions = twoSessions,
            sets = sets,
            exercises = exercises,
            recoveryLogs = emptyList<RecoveryLogEntity>(),
            minSamples = 5
        )
        assertEquals(8, correlations.size)
        val upperCard = correlations.first { it.id == "run_load_vs_upper" }
        assertFalse(upperCard.isSufficient)
        assertTrue(upperCard.conclusion.contains("暂无法判断"))

        val weightVsPace = correlations.first { it.id == "weight_vs_pace" }
        assertTrue(weightVsPace.isSufficient)
        assertEquals(10, weightVsPace.sampleCount)
        assertEquals(10, weightVsPace.scatterPoints.size)
    }
}
