package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.local.entity.DailyNutritionMetaEntity
import com.example.data.local.entity.DailyNutritionTargetEntity
import com.example.data.local.entity.FoodEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.FoodServingOptionEntity
import com.example.data.local.entity.MealTemplateEntity
import com.example.data.local.entity.MealTemplateItemEntity
import com.example.data.local.entity.NutritionTargetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NutritionDao {
    // Foods
    @Query("SELECT * FROM foods WHERE isArchived = 0 ORDER BY isFavorite DESC, useCount DESC, name ASC")
    fun observeFoods(): Flow<List<FoodEntity>>

    @Query("SELECT * FROM foods WHERE id = :id LIMIT 1")
    suspend fun getFoodById(id: String): FoodEntity?

    @Query("SELECT * FROM foods")
    suspend fun getAllFoods(): List<FoodEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFoodIfAbsent(food: FoodEntity): Long

    @Upsert
    suspend fun upsertFood(food: FoodEntity)

    @Query("UPDATE foods SET useCount = useCount + 1, updatedAt = :now WHERE id = :foodId")
    suspend fun incrementFoodUseCount(foodId: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE foods SET isArchived = 1, updatedAt = :now WHERE id = :foodId")
    suspend fun archiveFood(foodId: String, now: Long = System.currentTimeMillis())

    // Meal Templates
    @Query("SELECT * FROM meal_templates WHERE isArchived = 0 ORDER BY createdAt ASC")
    fun observeMealTemplates(): Flow<List<MealTemplateEntity>>

    @Query("SELECT * FROM meal_templates")
    suspend fun getAllMealTemplates(): List<MealTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMealTemplateIfAbsent(template: MealTemplateEntity): Long

    @Upsert
    suspend fun upsertMealTemplate(template: MealTemplateEntity)

    @Query("SELECT * FROM meal_template_items WHERE mealTemplateId = :templateId ORDER BY orderIndex ASC")
    suspend fun getItemsForMealTemplateOnce(templateId: String): List<MealTemplateItemEntity>

    @Query("SELECT * FROM meal_template_items ORDER BY mealTemplateId ASC, orderIndex ASC")
    fun observeAllMealTemplateItems(): Flow<List<MealTemplateItemEntity>>

    @Query("SELECT * FROM meal_template_items")
    suspend fun getAllMealTemplateItems(): List<MealTemplateItemEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMealTemplateItemIfAbsent(item: MealTemplateItemEntity): Long

    @Upsert
    suspend fun upsertMealTemplateItem(item: MealTemplateItemEntity)

    @Query("DELETE FROM meal_template_items WHERE id = :itemId")
    suspend fun deleteMealTemplateItem(itemId: String)

    // Food Logs (Snapshot-protected historical records)
    @Query("SELECT * FROM food_logs WHERE dateIso = :dateIso AND isArchived = 0 ORDER BY createdAt ASC")
    fun observeFoodLogsForDate(dateIso: String): Flow<List<FoodLogEntity>>

    @Query("SELECT * FROM food_logs WHERE dateIso = :dateIso AND isArchived = 0 ORDER BY createdAt ASC")
    suspend fun getFoodLogsForDateOnce(dateIso: String): List<FoodLogEntity>

    @Query("SELECT * FROM food_logs WHERE dateIso BETWEEN :startIso AND :endIso AND isArchived = 0 ORDER BY dateIso ASC")
    fun observeFoodLogsInRange(startIso: String, endIso: String): Flow<List<FoodLogEntity>>

    @Query("SELECT * FROM food_logs WHERE dateIso BETWEEN :startIso AND :endIso AND isArchived = 0 ORDER BY dateIso ASC")
    suspend fun getFoodLogsInRangeOnce(startIso: String, endIso: String): List<FoodLogEntity>

    @Query("SELECT * FROM food_logs")
    suspend fun getAllFoodLogs(): List<FoodLogEntity>

    @Upsert
    suspend fun upsertFoodLog(log: FoodLogEntity)

    @Upsert
    suspend fun upsertFoodLogs(logs: List<FoodLogEntity>)

    @Query("DELETE FROM food_logs WHERE id = :id")
    suspend fun deleteFoodLog(id: String)

    // Nutrition Target Rules
    @Query("SELECT * FROM nutrition_targets WHERE isActive = 1 ORDER BY scope ASC, effectiveFromDateIso DESC")
    fun observeActiveTargetRules(): Flow<List<NutritionTargetEntity>>

    @Query("SELECT * FROM nutrition_targets WHERE isActive = 1")
    suspend fun getActiveTargetRulesOnce(): List<NutritionTargetEntity>

    @Query("SELECT * FROM nutrition_targets")
    suspend fun getAllTargetRules(): List<NutritionTargetEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTargetRuleIfAbsent(rule: NutritionTargetEntity): Long

    @Upsert
    suspend fun upsertTargetRule(rule: NutritionTargetEntity)

    @Query("DELETE FROM nutrition_targets WHERE id = :id")
    suspend fun deleteTargetRule(id: String)

    // Daily Nutrition Target Snapshots (locks historical dates)
    @Query("SELECT * FROM daily_nutrition_targets WHERE dateIso = :dateIso LIMIT 1")
    fun observeDailyTarget(dateIso: String): Flow<DailyNutritionTargetEntity?>

    @Query("SELECT * FROM daily_nutrition_targets WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getDailyTargetOnce(dateIso: String): DailyNutritionTargetEntity?

    @Query("SELECT * FROM daily_nutrition_targets WHERE dateIso BETWEEN :startIso AND :endIso ORDER BY dateIso ASC")
    fun observeDailyTargetsInRange(startIso: String, endIso: String): Flow<List<DailyNutritionTargetEntity>>

    @Query("SELECT * FROM daily_nutrition_targets")
    suspend fun getAllDailyTargets(): List<DailyNutritionTargetEntity>

    @Upsert
    suspend fun upsertDailyTarget(target: DailyNutritionTargetEntity)

    @Query("UPDATE daily_nutrition_targets SET isLocked = 1 WHERE dateIso < :beforeDateIso")
    suspend fun lockPastDailyTargets(beforeDateIso: String)

    // Food multi-specification serving options
    @Query("SELECT * FROM food_servings ORDER BY foodId ASC, orderIndex ASC")
    fun observeAllFoodServings(): Flow<List<FoodServingOptionEntity>>

    @Query("SELECT * FROM food_servings WHERE foodId = :foodId ORDER BY orderIndex ASC")
    suspend fun getServingsForFoodOnce(foodId: String): List<FoodServingOptionEntity>

    @Query("SELECT * FROM food_servings")
    suspend fun getAllFoodServings(): List<FoodServingOptionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFoodServingIfAbsent(option: FoodServingOptionEntity): Long

    @Upsert
    suspend fun upsertFoodServing(option: FoodServingOptionEntity)

    @Query("DELETE FROM food_servings WHERE id = :id")
    suspend fun deleteFoodServing(id: String)

    // Daily nutrition logging completeness metadata
    @Query("SELECT * FROM daily_nutrition_meta WHERE dateIso = :dateIso LIMIT 1")
    fun observeDailyMeta(dateIso: String): Flow<DailyNutritionMetaEntity?>

    @Query("SELECT * FROM daily_nutrition_meta WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getDailyMetaOnce(dateIso: String): DailyNutritionMetaEntity?

    @Query("SELECT * FROM daily_nutrition_meta WHERE dateIso BETWEEN :startIso AND :endIso ORDER BY dateIso ASC")
    fun observeDailyMetaInRange(startIso: String, endIso: String): Flow<List<DailyNutritionMetaEntity>>

    @Query("SELECT * FROM daily_nutrition_meta WHERE dateIso BETWEEN :startIso AND :endIso ORDER BY dateIso ASC")
    suspend fun getDailyMetaInRangeOnce(startIso: String, endIso: String): List<DailyNutritionMetaEntity>

    @Query("SELECT * FROM daily_nutrition_meta")
    suspend fun getAllDailyMetas(): List<DailyNutritionMetaEntity>

    @Upsert
    suspend fun upsertDailyMeta(meta: DailyNutritionMetaEntity)

    @Query("SELECT DISTINCT foodId FROM food_logs WHERE foodId IS NOT NULL ORDER BY createdAt DESC LIMIT 15")
    fun observeRecentFoodIds(): Flow<List<String>>
}
