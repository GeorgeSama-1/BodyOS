package com.example.data.repository

import com.example.data.local.dao.NutritionDao
import com.example.data.local.dao.PlanDao
import com.example.data.local.dao.ProfileDao
import com.example.data.local.entity.DailyNutritionMetaEntity
import com.example.data.local.entity.DailyNutritionTargetEntity
import com.example.data.local.entity.FoodEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.FoodServingOptionEntity
import com.example.data.local.entity.MealTemplateEntity
import com.example.data.local.entity.MealTemplateItemEntity
import com.example.data.local.entity.NutritionTargetEntity
import com.example.domain.engine.CanteenEstimateResult
import com.example.domain.engine.DateUtils
import com.example.domain.engine.NutritionTargetResolver
import com.example.domain.model.MealType
import com.example.domain.model.NutritionLogCompleteness
import com.example.domain.model.NutritionRuleScope
import com.example.domain.model.ResolvedNutritionTarget
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class NutritionRepository(
    private val nutritionDao: NutritionDao,
    private val planDao: PlanDao,
    private val profileDao: ProfileDao
) {
    val foods: Flow<List<FoodEntity>> = nutritionDao.observeFoods()
    val foodServings: Flow<List<FoodServingOptionEntity>> = nutritionDao.observeAllFoodServings()
    val recentFoodIds: Flow<List<String>> = nutritionDao.observeRecentFoodIds()
    val mealTemplates: Flow<List<MealTemplateEntity>> = nutritionDao.observeMealTemplates()
    val mealTemplateItems: Flow<List<MealTemplateItemEntity>> = nutritionDao.observeAllMealTemplateItems()
    val activeTargetRules: Flow<List<NutritionTargetEntity>> = nutritionDao.observeActiveTargetRules()

    fun observeFoodLogsForDate(dateIso: String) = nutritionDao.observeFoodLogsForDate(dateIso)
    fun observeFoodLogsInRange(startIso: String, endIso: String) = nutritionDao.observeFoodLogsInRange(startIso, endIso)
    fun observeDailyTarget(dateIso: String) = nutritionDao.observeDailyTarget(dateIso)
    fun observeDailyTargetsInRange(startIso: String, endIso: String) = nutritionDao.observeDailyTargetsInRange(startIso, endIso)
    fun observeDailyMeta(dateIso: String) = nutritionDao.observeDailyMeta(dateIso)
    fun observeDailyMetaInRange(startIso: String, endIso: String) = nutritionDao.observeDailyMetaInRange(startIso, endIso)

    suspend fun setDailyCompleteness(dateIso: String, status: NutritionLogCompleteness, note: String = "") {
        nutritionDao.upsertDailyMeta(
            DailyNutritionMetaEntity(
                dateIso = dateIso,
                completenessStatus = status.name,
                notes = note,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /**
     * Resolves and caches the daily nutrition target for [dateIso].
     * Locks any past dates (< todayIso) so future rule changes NEVER overwrite past targets.
     */
    suspend fun resolveAndSyncTargetForDate(
        dateIso: String,
        todayIso: String = DateUtils.todayIso()
    ): ResolvedNutritionTarget {
        nutritionDao.lockPastDailyTargets(todayIso)

        val settings = profileDao.getSettingsOnce()
        val carbCyclingEnabled = settings?.carbCyclingEnabled ?: true
        val rules = nutritionDao.getActiveTargetRulesOnce()
        val existingSnapshot = nutritionDao.getDailyTargetOnce(dateIso)
        val scheduled = planDao.getScheduledForDateOnce(dateIso)
        val activeProgram = planDao.getActiveProgramOnce()
        val activePhase = if (activeProgram != null) {
            val phases = planDao.getPhasesForProgramOnce(activeProgram.id)
            val weekNum = (DateUtils.daysBetween(activeProgram.startDateIso, dateIso).coerceAtLeast(0) / 7) + 1
            phases.firstOrNull { !it.isCanceled && weekNum >= it.startWeek && (it.endWeek == null || weekNum <= it.endWeek) }
        } else null

        val resolved = NutritionTargetResolver.resolveForDate(
            dateIso = dateIso,
            todayIso = todayIso,
            rules = rules,
            existingDailySnapshot = existingSnapshot,
            scheduledWorkoutsForDate = scheduled,
            activePhase = activePhase,
            carbCyclingEnabled = carbCyclingEnabled
        )

        if (existingSnapshot == null || (!existingSnapshot.isLocked && dateIso >= todayIso)) {
            nutritionDao.upsertDailyTarget(
                DailyNutritionTargetEntity(
                    dateIso = dateIso,
                    targetCaloriesKcal = resolved.targetCaloriesKcal,
                    targetProteinG = resolved.targetProteinG,
                    targetCarbsG = resolved.targetCarbsG,
                    targetFatG = resolved.targetFatG,
                    resolvedScope = resolved.sourceScope.name,
                    resolvedRuleLabel = resolved.ruleLabel,
                    trainingDayType = resolved.trainingDayType.name,
                    isLocked = dateIso < todayIso
                )
            )
        }
        return resolved
    }

    /**
     * Logs a food item with an immutable nutrition snapshot at log time, supporting multi-specification serving options.
     * Editing the FoodEntity later will NEVER change historical FoodLog rows.
     */
    suspend fun logFoodItem(
        dateIso: String,
        mealType: MealType,
        food: FoodEntity,
        amount: Double,
        unit: String,
        customMealName: String? = null,
        manualGramsOverride: Double? = null
    ): FoodLogEntity? {
        val servings = nutritionDao.getServingsForFoodOnce(food.id)
        val calc = if (manualGramsOverride != null && manualGramsOverride > 0.0) {
            NutritionTargetResolver.calculateMacrosIfKnown(food, manualGramsOverride, "克", servings)
        } else {
            NutritionTargetResolver.calculateMacrosIfKnown(food, amount, unit, servings)
        } ?: return null

        val (grams, macros) = calc
        val log = FoodLogEntity(
            id = "fl_${UUID.randomUUID().toString().take(8)}",
            dateIso = dateIso,
            mealType = mealType.name,
            customMealName = customMealName,
            foodId = food.id,
            foodNameSnapshot = food.name,
            amount = amount,
            unit = unit,
            gramsEquivalent = grams,
            snapshotCaloriesKcal = macros.caloriesKcal,
            snapshotProteinG = macros.proteinG,
            snapshotCarbsG = macros.carbsG,
            snapshotFatG = macros.fatG,
            snapshotFiberG = macros.fiberG,
            snapshotSourceLabel = food.sourceLabel,
            snapshotIsEstimated = food.isEstimated
        )
        nutritionDao.upsertFoodLog(log)
        nutritionDao.incrementFoodUseCount(food.id)
        return log
    }

    /**
     * Logs raw manual calories & macros without needing a food database entry.
     */
    suspend fun logManualNutrition(
        dateIso: String,
        mealType: MealType,
        title: String,
        caloriesKcal: Double,
        proteinG: Double,
        carbsG: Double,
        fatG: Double,
        customMealName: String? = null,
        notes: String = ""
    ): FoodLogEntity {
        val log = FoodLogEntity(
            id = "fl_${UUID.randomUUID().toString().take(8)}",
            dateIso = dateIso,
            mealType = mealType.name,
            customMealName = customMealName,
            foodId = null,
            foodNameSnapshot = title.ifBlank { "手动录入营养" },
            amount = 1.0,
            unit = "次",
            gramsEquivalent = null,
            snapshotCaloriesKcal = caloriesKcal,
            snapshotProteinG = proteinG,
            snapshotCarbsG = carbsG,
            snapshotFatG = fatG,
            snapshotSourceLabel = "用户手动输入",
            snapshotIsEstimated = true,
            notes = notes
        )
        nutritionDao.upsertFoodLog(log)
        return log
    }

    /**
     * Logs a Canteen Meal Estimate with explicit uncertainty range preserved in notes.
     */
    suspend fun logCanteenEstimate(
        dateIso: String,
        mealType: MealType,
        estimate: CanteenEstimateResult,
        editedTitle: String = estimate.title,
        editedKcal: Double = estimate.caloriesKcal.toDouble(),
        editedProteinG: Double = estimate.proteinG.toDouble(),
        editedCarbsG: Double = estimate.carbsG.toDouble(),
        editedFatG: Double = estimate.fatG.toDouble()
    ): FoodLogEntity {
        val log = FoodLogEntity(
            id = "fl_${UUID.randomUUID().toString().take(8)}",
            dateIso = dateIso,
            mealType = mealType.name,
            foodId = null,
            foodNameSnapshot = editedTitle.ifBlank { estimate.title },
            amount = 1.0,
            unit = "餐",
            gramsEquivalent = null,
            snapshotCaloriesKcal = editedKcal,
            snapshotProteinG = editedProteinG,
            snapshotCarbsG = editedCarbsG,
            snapshotFatG = editedFatG,
            snapshotSourceLabel = "食堂估餐(±15%)",
            snapshotIsEstimated = true,
            notes = estimate.explanation
        )
        nutritionDao.upsertFoodLog(log)
        return log
    }

    /**
     * Applies a MealTemplate to [dateIso] & [mealType], snapshotting each item's current nutrition.
     */
    suspend fun applyMealTemplate(templateId: String, dateIso: String, mealType: MealType): Int {
        val items = nutritionDao.getItemsForMealTemplateOnce(templateId)
        var count = 0
        for (item in items) {
            val food = nutritionDao.getFoodById(item.foodId) ?: continue
            val logged = logFoodItem(
                dateIso = dateIso,
                mealType = mealType,
                food = food,
                amount = item.quantity,
                unit = item.unit,
                manualGramsOverride = item.gramsOverride
            )
            if (logged != null) count++
        }
        return count
    }

    /**
     * Creates a custom MealTemplate from an existing day's meal logs (or selected food items).
     */
    suspend fun createMealTemplateFromLogs(
        name: String,
        defaultMealType: MealType,
        sourceLogs: List<FoodLogEntity>,
        notes: String = ""
    ): MealTemplateEntity? {
        val valid = sourceLogs.filter { it.foodId != null }
        if (valid.isEmpty()) return null
        val tplId = "mt_custom_${UUID.randomUUID().toString().take(8)}"
        val tpl = MealTemplateEntity(
            id = tplId,
            name = name.ifBlank { "自定义${defaultMealType.labelZh}模板" },
            defaultMealType = defaultMealType.name,
            description = notes
        )
        nutritionDao.upsertMealTemplate(tpl)
        valid.forEachIndexed { idx, log ->
            nutritionDao.upsertMealTemplateItem(
                MealTemplateItemEntity(
                    id = "mti_${UUID.randomUUID().toString().take(8)}",
                    mealTemplateId = tplId,
                    foodId = log.foodId!!,
                    foodNameSnapshot = log.foodNameSnapshot,
                    quantity = log.amount,
                    unit = log.unit,
                    gramsOverride = log.gramsEquivalent,
                    orderIndex = idx + 1
                )
            )
        }
        return tpl
    }

    /**
     * Copies all logs from [sourceDateIso] (e.g. yesterday) or a specific [mealTypeFilter] into [targetDateIso].
     */
    suspend fun copyLogsFromDate(
        sourceDateIso: String,
        targetDateIso: String,
        mealTypeFilter: MealType? = null
    ): Int {
        val sourceLogs = nutritionDao.getFoodLogsForDateOnce(sourceDateIso)
            .filter { mealTypeFilter == null || it.mealType == mealTypeFilter.name }
        if (sourceLogs.isEmpty()) return 0
        val now = System.currentTimeMillis()
        val copied = sourceLogs.map {
            it.copy(
                id = "fl_${UUID.randomUUID().toString().take(8)}",
                dateIso = targetDateIso,
                createdAt = now,
                updatedAt = now
            )
        }
        nutritionDao.upsertFoodLogs(copied)
        return copied.size
    }

    suspend fun deleteFoodLog(logId: String) = nutritionDao.deleteFoodLog(logId)

    suspend fun saveFood(food: FoodEntity) =
        nutritionDao.upsertFood(food.copy(updatedAt = System.currentTimeMillis()))

    suspend fun saveFoodServing(option: FoodServingOptionEntity) =
        nutritionDao.upsertFoodServing(option)

    suspend fun archiveFood(foodId: String) = nutritionDao.archiveFood(foodId)

    suspend fun toggleFoodFavorite(food: FoodEntity) =
        nutritionDao.upsertFood(food.copy(isFavorite = !food.isFavorite, updatedAt = System.currentTimeMillis()))

    suspend fun updateMealTemplateItemQuantity(item: MealTemplateItemEntity, newQuantity: Double) {
        if (newQuantity > 0.0) {
            nutritionDao.upsertMealTemplateItem(item.copy(quantity = newQuantity))
        }
    }

    /**
     * Updates a nutrition target rule effective from [effectiveFromDateIso] (default today).
     * First locks all past date snapshots (< effectiveFromDateIso) so modifying current protein/calorie targets
     * NEVER alters historical target records!
     */
    suspend fun saveTargetRuleEffectiveFrom(
        scope: NutritionRuleScope,
        scopeKey: String,
        label: String,
        caloriesKcal: Int,
        proteinG: Int,
        carbsG: Int,
        fatG: Int,
        effectiveFromDateIso: String = DateUtils.todayIso()
    ) {
        nutritionDao.lockPastDailyTargets(effectiveFromDateIso)

        val rule = NutritionTargetEntity(
            id = "nt_${scope.name.lowercase()}_${scopeKey.lowercase()}_${effectiveFromDateIso}",
            scope = scope.name,
            scopeKey = scopeKey,
            label = label,
            targetCaloriesKcal = caloriesKcal,
            targetProteinG = proteinG,
            targetCarbsG = carbsG,
            targetFatG = fatG,
            effectiveFromDateIso = effectiveFromDateIso,
            isActive = true,
            updatedAt = System.currentTimeMillis()
        )
        nutritionDao.upsertTargetRule(rule)
        resolveAndSyncTargetForDate(effectiveFromDateIso, effectiveFromDateIso)
    }

    suspend fun setCarbCyclingEnabled(enabled: Boolean, todayIso: String = DateUtils.todayIso()) {
        val current = profileDao.getSettingsOnce() ?: com.example.data.local.entity.AppSettingsEntity()
        profileDao.upsertSettings(current.copy(carbCyclingEnabled = enabled, updatedAt = System.currentTimeMillis()))
        resolveAndSyncTargetForDate(todayIso, todayIso)
    }
}
