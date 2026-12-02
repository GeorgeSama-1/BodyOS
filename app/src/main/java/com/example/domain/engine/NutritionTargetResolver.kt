package com.example.domain.engine

import com.example.data.local.entity.DailyNutritionTargetEntity
import com.example.data.local.entity.FoodEntity
import com.example.data.local.entity.NutritionTargetEntity
import com.example.data.local.entity.ProgramPhaseEntity
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.domain.model.MacroSummary
import com.example.domain.model.NutritionRuleScope
import com.example.domain.model.RunType
import com.example.domain.model.TrainingDayType
import com.example.domain.model.WorkoutCategory
import com.example.domain.model.ResolvedNutritionTarget

/**
 * Resolves daily nutrition target following strict priority:
 * 1. Locked historical snapshot (past dates are never retroactively altered)
 * 2. DATE_OVERRIDE (effective on exact date)
 * 3. TRAINING_DAY_TYPE (if carb cycling enabled)
 * 4. DAY_OF_WEEK
 * 5. PHASE_TARGET
 * 6. GLOBAL_DEFAULT
 *
 * Also enforces: default calorie targets already account for routine training expenditure;
 * running calories are NOT automatically added on top to avoid double counting.
 */
object NutritionTargetResolver {

    fun inferTrainingDayType(scheduledForDate: List<ScheduledWorkoutEntity>): TrainingDayType {
        val active = scheduledForDate.filter {
            it.status != "CANCELED" && it.status != "SKIPPED" && it.category != WorkoutCategory.REST.name
        }
        if (active.isEmpty()) return TrainingDayType.REST_DAY

        val hasLongRun = active.any {
            it.category == WorkoutCategory.RUNNING.name &&
                (it.runType == RunType.LONG_SLOW.name || (it.plannedDistanceKm ?: 0.0) >= 11.0)
        }
        if (hasLongRun) return TrainingDayType.LONG_RUN

        val hasStrength = active.any { it.category == WorkoutCategory.STRENGTH.name }
        val hasRun = active.any { it.category == WorkoutCategory.RUNNING.name }
        return if (hasStrength && hasRun) {
            TrainingDayType.DOUBLE_SESSION
        } else {
            TrainingDayType.SINGLE_SESSION
        }
    }

    fun resolveForDate(
        dateIso: String,
        todayIso: String,
        rules: List<NutritionTargetEntity>,
        existingDailySnapshot: DailyNutritionTargetEntity?,
        scheduledWorkoutsForDate: List<ScheduledWorkoutEntity>,
        activePhase: ProgramPhaseEntity?,
        carbCyclingEnabled: Boolean
    ): ResolvedNutritionTarget {
        val dayType = inferTrainingDayType(scheduledWorkoutsForDate)

        // Past dates with an existing snapshot are strictly preserved (never retroactively overwritten)
        if (existingDailySnapshot != null && (existingDailySnapshot.isLocked || dateIso < todayIso)) {
            return ResolvedNutritionTarget(
                dateIso = dateIso,
                targetCaloriesKcal = existingDailySnapshot.targetCaloriesKcal,
                targetProteinG = existingDailySnapshot.targetProteinG,
                targetCarbsG = existingDailySnapshot.targetCarbsG,
                targetFatG = existingDailySnapshot.targetFatG,
                sourceScope = runCatching { NutritionRuleScope.valueOf(existingDailySnapshot.resolvedScope) }
                    .getOrDefault(NutritionRuleScope.GLOBAL_DEFAULT),
                ruleLabel = existingDailySnapshot.resolvedRuleLabel,
                trainingDayType = runCatching { TrainingDayType.valueOf(existingDailySnapshot.trainingDayType) }
                    .getOrDefault(dayType),
                isLockedHistory = true
            )
        }

        // Only consider active rules effective on or before target dateIso
        val eligibleRules = rules
            .filter { it.isActive && it.effectiveFromDateIso <= dateIso }
            .sortedByDescending { it.effectiveFromDateIso }

        fun findRule(scope: NutritionRuleScope, key: String): NutritionTargetEntity? =
            eligibleRules.firstOrNull { it.scope == scope.name && it.scopeKey == key }

        // Priority 1: Specific date override
        findRule(NutritionRuleScope.DATE_OVERRIDE, dateIso)?.let {
            return it.toResolved(dateIso, NutritionRuleScope.DATE_OVERRIDE, dayType, false)
        }

        // Priority 2: Training day type (when carb cycling is enabled)
        if (carbCyclingEnabled) {
            findRule(NutritionRuleScope.TRAINING_DAY_TYPE, dayType.name)?.let {
                return it.toResolved(dateIso, NutritionRuleScope.TRAINING_DAY_TYPE, dayType, false)
            }
        }

        // Priority 3: Day of week (1=Mon .. 7=Sun)
        val dow = DateUtils.dayOfWeekIso(dateIso).toString()
        findRule(NutritionRuleScope.DAY_OF_WEEK, dow)?.let {
            return it.toResolved(dateIso, NutritionRuleScope.DAY_OF_WEEK, dayType, false)
        }

        // Priority 4: Active phase rule or phase target fields
        if (activePhase != null) {
            findRule(NutritionRuleScope.PHASE_TARGET, activePhase.id)?.let {
                return it.toResolved(dateIso, NutritionRuleScope.PHASE_TARGET, dayType, false)
            }
            val pKcal = activePhase.targetCaloriesKcal
            val pProt = activePhase.targetProteinG
            val pCarbs = activePhase.targetCarbsG
            val pFat = activePhase.targetFatG
            if (pKcal != null && pProt != null && pCarbs != null && pFat != null) {
                return ResolvedNutritionTarget(
                    dateIso = dateIso,
                    targetCaloriesKcal = pKcal,
                    targetProteinG = pProt,
                    targetCarbsG = pCarbs,
                    targetFatG = pFat,
                    sourceScope = NutritionRuleScope.PHASE_TARGET,
                    ruleLabel = "阶段目标：${activePhase.name}",
                    trainingDayType = dayType,
                    isLockedHistory = false
                )
            }
        }

        // Priority 5: Global default
        val globalRule = findRule(NutritionRuleScope.GLOBAL_DEFAULT, "DEFAULT")
        if (globalRule != null) {
            return globalRule.toResolved(dateIso, NutritionRuleScope.GLOBAL_DEFAULT, dayType, false)
        }

        // Fallback safety default
        return ResolvedNutritionTarget(
            dateIso = dateIso,
            targetCaloriesKcal = 2700,
            targetProteinG = 170,
            targetCarbsG = 335,
            targetFatG = 75,
            sourceScope = NutritionRuleScope.GLOBAL_DEFAULT,
            ruleLabel = "全局默认目标",
            trainingDayType = dayType,
            isLockedHistory = false
        )
    }

    private fun NutritionTargetEntity.toResolved(
        dateIso: String,
        scope: NutritionRuleScope,
        dayType: TrainingDayType,
        locked: Boolean
    ): ResolvedNutritionTarget = ResolvedNutritionTarget(
        dateIso = dateIso,
        targetCaloriesKcal = targetCaloriesKcal,
        targetProteinG = targetProteinG,
        targetCarbsG = targetCarbsG,
        targetFatG = targetFatG,
        sourceScope = scope,
        ruleLabel = label.ifBlank { scope.labelZh },
        trainingDayType = dayType,
        isLockedHistory = locked
    )

    /**
     * Computes macros for a food serving ONLY when grams conversion is explicitly known
     * (either gram/ml, food's defaultServingUnit, or a matching FoodServingOptionEntity).
     * Returns null if weight/conversion is unknown so caller prompts for grams or manual entry.
     */
    fun calculateMacrosIfKnown(
        food: FoodEntity,
        amount: Double,
        unit: String,
        servingOptions: List<com.example.data.local.entity.FoodServingOptionEntity> = emptyList()
    ): Pair<Double, MacroSummary>? {
        if (amount <= 0.0) return null
        val matchedOption = servingOptions.firstOrNull {
            it.foodId == food.id && it.label == unit
        }
        val grams: Double? = when {
            unit in setOf("克", "g", "毫升", "ml") -> amount
            matchedOption != null -> matchedOption.gramsEquivalent?.let { it * amount }
            unit == food.defaultServingUnit -> food.gramsPerUnit?.let { it * amount }
            else -> null
        }
        val validGrams = grams ?: return null
        val factor = validGrams / 100.0
        return validGrams to MacroSummary(
            caloriesKcal = food.kcalPer100g * factor,
            proteinG = food.proteinPer100g * factor,
            carbsG = food.carbsPer100g * factor,
            fatG = food.fatPer100g * factor,
            fiberG = (food.fiberPer100g ?: 0.0) * factor
        )
    }

    /**
     * Macro-priority mode (§8.2): computes total calories directly from P×4 + C×4 + F×9.
     */
    fun recalculateCaloriesFromMacros(
        proteinG: Int,
        carbsG: Int,
        fatG: Int
    ): com.example.domain.model.MacroCalculationResult {
        val p = proteinG.coerceAtLeast(0)
        val c = carbsG.coerceAtLeast(0)
        val f = fatG.coerceAtLeast(0)
        val kcal = p * 4 + c * 4 + f * 9
        return com.example.domain.model.MacroCalculationResult(
            caloriesKcal = kcal,
            proteinG = p,
            carbsG = c,
            fatG = f
        )
    }

    /**
     * Calorie-priority mode (§8.2): keeps locked macros fixed and redistributes remaining calories
     * cleanly across unlocked macros (preferring carbs if carbs is unlocked, or proportional split).
     */
    fun recalculateFromCaloriesWithLocks(
        targetCaloriesKcal: Int,
        proteinG: Int,
        carbsG: Int,
        fatG: Int,
        lockProtein: Boolean,
        lockCarbs: Boolean,
        lockFat: Boolean
    ): com.example.domain.model.MacroCalculationResult {
        val target = targetCaloriesKcal.coerceAtLeast(800)
        var p = proteinG.coerceAtLeast(0)
        var c = carbsG.coerceAtLeast(0)
        var f = fatG.coerceAtLeast(0)

        val lockedKcal = (if (lockProtein) p * 4 else 0) +
            (if (lockCarbs) c * 4 else 0) +
            (if (lockFat) f * 9 else 0)

        val unlockedCount = listOf(!lockProtein, !lockCarbs, !lockFat).count { it }
        if (unlockedCount == 0) {
            val actual = p * 4 + c * 4 + f * 9
            return com.example.domain.model.MacroCalculationResult(
                caloriesKcal = actual,
                proteinG = p,
                carbsG = c,
                fatG = f,
                warning = "三项宏量均已锁定，总热量已同步为 ${actual} kcal。"
            )
        }

        val remainingKcal = target - lockedKcal
        if (remainingKcal < 0) {
            return com.example.domain.model.MacroCalculationResult(
                caloriesKcal = lockedKcal,
                proteinG = if (lockProtein) p else 0,
                carbsG = if (lockCarbs) c else 0,
                fatG = if (lockFat) f else 0,
                warning = "已锁定宏量热量（${lockedKcal} kcal）高于目标热量（${target} kcal），请先解锁一项或提高总热量。"
            )
        }

        when {
            !lockCarbs && lockProtein && lockFat -> {
                c = remainingKcal / 4
            }
            !lockFat && lockProtein && lockCarbs -> {
                f = remainingKcal / 9
            }
            !lockProtein && lockCarbs && lockFat -> {
                p = remainingKcal / 4
            }
            else -> {
                val curUnlockedKcal = (if (!lockProtein) p * 4 else 0) +
                    (if (!lockCarbs) c * 4 else 0) +
                    (if (!lockFat) f * 9 else 0)
                if (curUnlockedKcal > 0) {
                    val scale = remainingKcal.toDouble() / curUnlockedKcal.toDouble()
                    if (!lockProtein) p = (p * scale).toInt().coerceAtLeast(0)
                    if (!lockFat) f = (f * scale).toInt().coerceAtLeast(0)
                    if (!lockCarbs) {
                        val usedNow = p * 4 + f * 9
                        c = ((target - usedNow) / 4).coerceAtLeast(0)
                    }
                } else {
                    if (!lockCarbs) c = remainingKcal / 4
                    else if (!lockProtein) p = remainingKcal / 4
                    else f = remainingKcal / 9
                }
            }
        }
        return com.example.domain.model.MacroCalculationResult(
            caloriesKcal = p * 4 + c * 4 + f * 9,
            proteinG = p,
            carbsG = c,
            fatG = f
        )
    }
}
