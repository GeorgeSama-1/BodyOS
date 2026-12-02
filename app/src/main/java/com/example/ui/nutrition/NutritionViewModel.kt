package com.example.ui.nutrition

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.entity.DailyNutritionMetaEntity
import com.example.data.local.entity.FoodEntity
import com.example.data.local.entity.FoodLogEntity
import com.example.data.local.entity.FoodServingOptionEntity
import com.example.data.local.entity.MealTemplateEntity
import com.example.data.local.entity.MealTemplateItemEntity
import com.example.data.local.entity.NutritionTargetEntity
import com.example.domain.analytics.BodyOsAnalyticsEngine
import com.example.domain.engine.CanteenEstimateResult
import com.example.domain.engine.DateUtils
import com.example.domain.model.FoodWeightState
import com.example.domain.model.MacroSummary
import com.example.domain.model.MealType
import com.example.domain.model.NutritionLogCompleteness
import com.example.domain.model.NutritionRuleScope
import com.example.domain.model.ResolvedNutritionTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class NutritionUiState(
    val selectedDateIso: String = DateUtils.todayIso(),
    val target: ResolvedNutritionTarget? = null,
    val consumed: MacroSummary = MacroSummary(0.0, 0.0, 0.0, 0.0, 0.0),
    val logsForDate: List<FoodLogEntity> = emptyList(),
    val dailyCompleteness: NutritionLogCompleteness = NutritionLogCompleteness.UNLOGGED,
    val isCompletenessExplicit: Boolean = false,
    val foods: List<FoodEntity> = emptyList(),
    val foodServings: List<FoodServingOptionEntity> = emptyList(),
    val recentFoodIds: List<String> = emptyList(),
    val mealTemplates: List<MealTemplateEntity> = emptyList(),
    val mealTemplateItems: List<MealTemplateItemEntity> = emptyList(),
    val targetRules: List<NutritionTargetEntity> = emptyList(),
    val carbCyclingEnabled: Boolean = true,
    val message: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class NutritionViewModel(private val container: AppContainer) : ViewModel() {

    private val selectedDateFlow = MutableStateFlow(DateUtils.todayIso())
    private val resolvedTargetFlow = MutableStateFlow<ResolvedNutritionTarget?>(null)
    private val messageFlow = MutableStateFlow<String?>(null)

    init {
        refreshTargetForSelectedDate()
    }

    private val dateRecordsFlow = selectedDateFlow.flatMapLatest { date ->
        combine(
            container.nutritionRepository.observeFoodLogsForDate(date),
            container.nutritionRepository.observeDailyMeta(date)
        ) { logs, meta -> logs to meta }
    }

    private val dbStaticFlow = combine(
        container.nutritionRepository.foods,
        container.nutritionRepository.foodServings,
        container.nutritionRepository.recentFoodIds,
        container.nutritionRepository.mealTemplates,
        container.nutritionRepository.mealTemplateItems,
        container.nutritionRepository.activeTargetRules,
        container.metricsRepository.settings
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        NutritionCatalog(
            foods = arr[0] as List<FoodEntity>,
            servings = arr[1] as List<FoodServingOptionEntity>,
            recentIds = arr[2] as List<String>,
            templates = arr[3] as List<MealTemplateEntity>,
            items = arr[4] as List<MealTemplateItemEntity>,
            rules = arr[5] as List<NutritionTargetEntity>,
            carbCyclingEnabled = (arr[6] as com.example.data.local.entity.AppSettingsEntity?)?.carbCyclingEnabled ?: true
        )
    }

    val uiState: StateFlow<NutritionUiState> = combine(
        selectedDateFlow,
        resolvedTargetFlow,
        dateRecordsFlow,
        dbStaticFlow,
        messageFlow
    ) { date, target, records, catalog, msg ->
        val (logs, meta) = records
        val completeness = BodyOsAnalyticsEngine.inferDayCompleteness(logs, meta)
        NutritionUiState(
            selectedDateIso = date,
            target = target,
            consumed = MacroSummary(
                caloriesKcal = logs.sumOf { it.snapshotCaloriesKcal },
                proteinG = logs.sumOf { it.snapshotProteinG },
                carbsG = logs.sumOf { it.snapshotCarbsG },
                fatG = logs.sumOf { it.snapshotFatG },
                fiberG = logs.sumOf { it.snapshotFiberG ?: 0.0 }
            ),
            logsForDate = logs,
            dailyCompleteness = completeness,
            isCompletenessExplicit = meta != null,
            foods = catalog.foods,
            foodServings = catalog.servings,
            recentFoodIds = catalog.recentIds,
            mealTemplates = catalog.templates,
            mealTemplateItems = catalog.items,
            targetRules = catalog.rules,
            carbCyclingEnabled = catalog.carbCyclingEnabled,
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NutritionUiState())

    fun selectDate(dateIso: String) {
        selectedDateFlow.value = dateIso
        refreshTargetForSelectedDate()
    }

    fun shiftDate(deltaDays: Int) {
        selectDate(DateUtils.plusDays(selectedDateFlow.value, deltaDays))
    }

    fun jumpToday() {
        selectDate(DateUtils.todayIso())
    }

    fun setDailyCompleteness(status: NutritionLogCompleteness) {
        val date = selectedDateFlow.value
        viewModelScope.launch {
            container.nutritionRepository.setDailyCompleteness(date, status)
            messageFlow.value = "已将 $date 标记为「${status.labelZh}」（不完整日期不会被规则引擎误判为低热量）"
        }
    }

    fun refreshTargetForSelectedDate() {
        viewModelScope.launch {
            val sel = selectedDateFlow.value
            resolvedTargetFlow.value = container.nutritionRepository.resolveAndSyncTargetForDate(sel, DateUtils.todayIso())
        }
    }

    fun logFood(food: FoodEntity, mealType: MealType, amount: Double, unit: String, gramsOverride: Double? = null) {
        viewModelScope.launch {
            val logged = container.nutritionRepository.logFoodItem(
                dateIso = selectedDateFlow.value,
                mealType = mealType,
                food = food,
                amount = amount,
                unit = unit,
                manualGramsOverride = gramsOverride
            )
            messageFlow.value = if (logged != null) {
                "已记录 ${food.name}（${logged.snapshotCaloriesKcal.toInt()} kcal）"
            } else {
                "该单位缺少克重换算关系，请输入克数或改用手动营养录入"
            }
        }
    }

    fun logManual(
        mealType: MealType,
        title: String,
        kcal: Double,
        protein: Double,
        carbs: Double,
        fat: Double,
        customMealName: String? = null
    ) {
        viewModelScope.launch {
            container.nutritionRepository.logManualNutrition(
                dateIso = selectedDateFlow.value,
                mealType = mealType,
                title = title,
                caloriesKcal = kcal,
                proteinG = protein,
                carbsG = carbs,
                fatG = fat,
                customMealName = customMealName
            )
            messageFlow.value = "已手动录入「$title」（${kcal.toInt()} kcal）"
        }
    }

    fun logCanteenEstimate(
        mealType: MealType,
        estimate: CanteenEstimateResult,
        editedTitle: String,
        editedKcal: Double,
        editedProtein: Double,
        editedCarbs: Double,
        editedFat: Double
    ) {
        viewModelScope.launch {
            container.nutritionRepository.logCanteenEstimate(
                dateIso = selectedDateFlow.value,
                mealType = mealType,
                estimate = estimate,
                editedTitle = editedTitle,
                editedKcal = editedKcal,
                editedProteinG = editedProtein,
                editedCarbsG = editedCarbs,
                editedFatG = editedFat
            )
            messageFlow.value = "已记录食堂估餐「$editedTitle」（${editedKcal.toInt()} kcal，含 ±15% 误差标记）"
        }
    }

    fun applyMealTemplate(template: MealTemplateEntity, mealType: MealType) {
        viewModelScope.launch {
            val count = container.nutritionRepository.applyMealTemplate(template.id, selectedDateFlow.value, mealType)
            messageFlow.value = "已套用「${template.name}」（录入 $count 项食物）"
        }
    }

    fun saveMealAsTemplate(name: String, mealType: MealType, mealLogs: List<FoodLogEntity>) {
        viewModelScope.launch {
            val tpl = container.nutritionRepository.createMealTemplateFromLogs(name, mealType, mealLogs)
            messageFlow.value = if (tpl != null) {
                "已保存餐食模板「${tpl.name}」"
            } else {
                "该餐次无关联食物库条目，无法生成模板"
            }
        }
    }

    fun copyYesterday(mealTypeFilter: MealType? = null) {
        viewModelScope.launch {
            val yesterday = DateUtils.plusDays(selectedDateFlow.value, -1)
            val count = container.nutritionRepository.copyLogsFromDate(yesterday, selectedDateFlow.value, mealTypeFilter)
            messageFlow.value = if (count > 0) "已从昨日复制 $count 条记录" else "昨日暂无对应餐次记录"
        }
    }

    fun deleteLog(logId: String) {
        viewModelScope.launch {
            container.nutritionRepository.deleteFoodLog(logId)
        }
    }

    fun saveCustomOrEditFood(
        existingId: String?,
        name: String,
        brand: String,
        aliases: String,
        kcal100: Double,
        protein100: Double,
        carbs100: Double,
        fat100: Double,
        fiber100: Double?,
        defaultAmount: Double,
        defaultUnit: String,
        gramsPerUnit: Double?,
        weightState: FoodWeightState,
        sourceLabel: String,
        isEstimated: Boolean
    ) {
        viewModelScope.launch {
            val entity = FoodEntity(
                id = existingId ?: "food_custom_${UUID.randomUUID().toString().take(8)}",
                name = name.trim(),
                brand = brand.trim(),
                aliases = aliases.trim(),
                kcalPer100g = kcal100,
                proteinPer100g = protein100,
                carbsPer100g = carbs100,
                fatPer100g = fat100,
                fiberPer100g = fiber100,
                defaultServingAmount = defaultAmount,
                defaultServingUnit = defaultUnit,
                gramsPerUnit = gramsPerUnit,
                weightState = weightState.name,
                sourceLabel = sourceLabel.ifBlank { "用户自定义" },
                isEstimated = isEstimated,
                isCustom = existingId == null || existingId.startsWith("food_custom_")
            )
            container.nutritionRepository.saveFood(entity)
            messageFlow.value = "已保存食物「${entity.name}」（历史饮食记录快照保持不变）"
        }
    }

    fun toggleFavorite(food: FoodEntity) {
        viewModelScope.launch { container.nutritionRepository.toggleFoodFavorite(food) }
    }

    fun archiveFood(foodId: String) {
        viewModelScope.launch {
            container.nutritionRepository.archiveFood(foodId)
            messageFlow.value = "已从常用食物库移除"
        }
    }

    fun updateTemplateItemQty(item: MealTemplateItemEntity, newQty: Double) {
        viewModelScope.launch {
            container.nutritionRepository.updateMealTemplateItemQuantity(item, newQty)
        }
    }

    fun toggleCarbCycling(enabled: Boolean) {
        viewModelScope.launch {
            container.nutritionRepository.setCarbCyclingEnabled(enabled)
            refreshTargetForSelectedDate()
            messageFlow.value = if (enabled) "已开启碳水周期化（按训练日类型动态匹配目标）" else "已关闭碳水周期化（使用统一每日目标）"
        }
    }

    fun saveTargetRule(
        scope: NutritionRuleScope,
        scopeKey: String,
        label: String,
        kcal: Int,
        protein: Int,
        carbs: Int,
        fat: Int
    ) {
        viewModelScope.launch {
            val effectiveFrom = if (scope == NutritionRuleScope.DATE_OVERRIDE) selectedDateFlow.value else DateUtils.todayIso()
            container.nutritionRepository.saveTargetRuleEffectiveFrom(
                scope = scope,
                scopeKey = scopeKey,
                label = label,
                caloriesKcal = kcal,
                proteinG = protein,
                carbsG = carbs,
                fatG = fat,
                effectiveFromDateIso = effectiveFrom
            )
            refreshTargetForSelectedDate()
            messageFlow.value = "已更新营养目标（自 $effectiveFrom 起生效，历史日期不受影响）"
        }
    }

    fun clearMessage() {
        messageFlow.value = null
    }

    private data class NutritionCatalog(
        val foods: List<FoodEntity>,
        val servings: List<FoodServingOptionEntity>,
        val recentIds: List<String>,
        val templates: List<MealTemplateEntity>,
        val items: List<MealTemplateItemEntity>,
        val rules: List<NutritionTargetEntity>,
        val carbCyclingEnabled: Boolean
    )

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = NutritionViewModel(container) as T
    }
}
