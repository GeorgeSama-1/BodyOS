package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(tableName = "foods")
data class FoodEntity(
    @PrimaryKey val id: String,
    val name: String,
    val brand: String = "",
    val aliases: String = "",
    val category: String = "常见食物",
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val fiberPer100g: Double? = null,
    val defaultServingAmount: Double = 100.0,
    val defaultServingUnit: String = "克", // 克, 毫升, 个, 份, 碗
    val gramsPerUnit: Double? = 100.0, // null if conversion weight is unknown (disables auto kcal calc)
    val weightState: String = "READY_TO_EAT", // RAW, COOKED, READY_TO_EAT
    val sourceLabel: String = "常见食物营养参考估算",
    val isEstimated: Boolean = true,
    val isFavorite: Boolean = false,
    val useCount: Int = 0,
    val isCustom: Boolean = false,
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "meal_templates")
data class MealTemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val defaultMealType: String = "BREAKFAST",
    val description: String = "",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "meal_template_items",
    foreignKeys = [
        ForeignKey(
            entity = MealTemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["mealTemplateId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("mealTemplateId"), Index("foodId")]
)
data class MealTemplateItemEntity(
    @PrimaryKey val id: String,
    val mealTemplateId: String,
    val foodId: String,
    val foodNameSnapshot: String,
    val quantity: Double,
    val unit: String,
    val gramsOverride: Double? = null,
    val orderIndex: Int = 0
)

/**
 * FoodLog stores a full snapshot of the nutrition values used at log time.
 * Editing a FoodEntity later will NEVER alter past FoodLog records.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "food_logs",
    indices = [Index("dateIso"), Index("foodId")]
)
data class FoodLogEntity(
    @PrimaryKey val id: String,
    val dateIso: String,
    val mealType: String, // BREAKFAST, LUNCH, DINNER, SNACK, PRE_WORKOUT, POST_WORKOUT, CUSTOM
    val customMealName: String? = null,
    val foodId: String? = null, // null when manually entering raw calories/macros
    val foodNameSnapshot: String,
    val amount: Double,
    val unit: String,
    val gramsEquivalent: Double? = null,
    val snapshotCaloriesKcal: Double,
    val snapshotProteinG: Double,
    val snapshotCarbsG: Double,
    val snapshotFatG: Double,
    val snapshotFiberG: Double? = null,
    val snapshotSourceLabel: String = "手动输入",
    val snapshotIsEstimated: Boolean = true,
    val notes: String = "",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Configurable Nutrition Target Rules across priority scopes.
 * effectiveFromDateIso ensures changing targets starting today does NOT rewrite historical target snapshots.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "nutrition_targets",
    indices = [Index("scope"), Index("effectiveFromDateIso")]
)
data class NutritionTargetEntity(
    @PrimaryKey val id: String,
    val scope: String, // DATE_OVERRIDE, TRAINING_DAY_TYPE, DAY_OF_WEEK, PHASE_TARGET, GLOBAL_DEFAULT
    val scopeKey: String = "DEFAULT", // dateIso, TrainingDayType name, "1".."7", phaseId, or "DEFAULT"
    val label: String = "",
    val targetCaloriesKcal: Int,
    val targetProteinG: Int,
    val targetCarbsG: Int,
    val targetFatG: Int,
    val effectiveFromDateIso: String = "2020-01-01",
    val isActive: Boolean = true,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Daily materialized/locked nutrition target snapshot per date.
 * Preserves historical targets when current or future rules change.
 */
@JsonClass(generateAdapter = true)
@Entity(tableName = "daily_nutrition_targets")
data class DailyNutritionTargetEntity(
    @PrimaryKey val dateIso: String,
    val targetCaloriesKcal: Int,
    val targetProteinG: Int,
    val targetCarbsG: Int,
    val targetFatG: Int,
    val resolvedScope: String,
    val resolvedRuleLabel: String,
    val trainingDayType: String,
    val isLocked: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Multi-specification serving options per food (e.g., Egg: 1个=55g, 50g, 100g; Milk: 100ml, 250ml, 500ml; Meat bun: 小/中/大份).
 * gramsEquivalent is nullable when weight is unknown so no false precision is ever computed.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "food_servings",
    foreignKeys = [
        ForeignKey(
            entity = FoodEntity::class,
            parentColumns = ["id"],
            childColumns = ["foodId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("foodId")]
)
data class FoodServingOptionEntity(
    @PrimaryKey val id: String,
    val foodId: String,
    val label: String,
    val gramsEquivalent: Double? = null,
    val isDefault: Boolean = false,
    val orderIndex: Int = 0
)

/**
 * Per-day nutrition logging completeness marker:
 * UNLOGGED / PARTIAL / COMPLETE / CONFIRMED_ZERO
 * Prevents partial or unlogged days from distorting dynamic calorie adjustments and TDEE estimation.
 */
@JsonClass(generateAdapter = true)
@Entity(tableName = "daily_nutrition_meta")
data class DailyNutritionMetaEntity(
    @PrimaryKey val dateIso: String,
    val completenessStatus: String = "PARTIAL",
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)
