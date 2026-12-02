package com.example.ui.nutrition

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.FoodEntity
import com.example.data.local.entity.MealTemplateEntity
import com.example.domain.engine.DateUtils
import com.example.domain.model.FoodWeightState
import com.example.domain.model.MealType
import com.example.domain.model.NutritionLogCompleteness
import com.example.domain.model.NutritionRuleScope
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCard
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsMenuAction
import com.example.ui.components.BodyOsOverflowMenu
import com.example.ui.components.BodyOsSegmentedControl
import com.example.ui.components.CalorieRingGauge
import com.example.ui.components.DateNavigatorBar
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.MacroProgressBars
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import java.util.Locale

@Composable
fun NutritionScreen(viewModel: NutritionViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    var foodToLog by remember { mutableStateOf<FoodEntity?>(null) }
    var foodToEdit by remember { mutableStateOf<FoodEntity?>(null) }
    var showCreateFood by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var showCanteenDialog by remember { mutableStateOf(false) }
    var showEditTargetDialog by remember { mutableStateOf(false) }
    var foodQuery by remember { mutableStateOf("") }
    var foodFilterMode by remember { mutableIntStateOf(0) } // 0=All, 1=Recent, 2=Fav

    foodToLog?.let { food ->
        LogFoodDialog(
            food = food,
            servingOptions = state.foodServings,
            onDismiss = { foodToLog = null },
            onConfirm = { meal, amount, unit, gramsOverride ->
                viewModel.logFood(food, meal, amount, unit, gramsOverride)
                foodToLog = null
            }
        )
    }

    if (showCanteenDialog) {
        CanteenEstimatorDialog(
            onDismiss = { showCanteenDialog = false },
            onSave = { meal, est, title, kcal, p, c, f ->
                viewModel.logCanteenEstimate(meal, est, title, kcal, p, c, f)
                showCanteenDialog = false
            }
        )
    }

    if (showCreateFood || foodToEdit != null) {
        FoodEditorDialog(
            existing = foodToEdit,
            onDismiss = {
                showCreateFood = false
                foodToEdit = null
            },
            onSave = { existingId, name, brand, aliases, kcal, p, c, f, fib, defAmt, defUnit, gPerU, ws, src, est ->
                viewModel.saveCustomOrEditFood(existingId, name, brand, aliases, kcal, p, c, f, fib, defAmt, defUnit, gPerU, ws, src, est)
                showCreateFood = false
                foodToEdit = null
            }
        )
    }

    if (showManualDialog) {
        ManualNutritionDialog(
            onDismiss = { showManualDialog = false },
            onSave = { meal, title, kcal, p, c, f ->
                viewModel.logManual(meal, title, kcal, p, c, f)
                showManualDialog = false
            }
        )
    }

    if (showEditTargetDialog) {
        EditTargetRuleDialog(
            selectedDateIso = state.selectedDateIso,
            currentKcal = state.target?.targetCaloriesKcal ?: 2700,
            currentP = state.target?.targetProteinG ?: 170,
            currentC = state.target?.targetCarbsG ?: 335,
            currentF = state.target?.targetFatG ?: 75,
            onDismiss = { showEditTargetDialog = false },
            onSave = { scope, key, label, kcal, p, c, f ->
                viewModel.saveTargetRule(scope, key, label, kcal, p, c, f)
                showEditTargetDialog = false
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            divider = { HorizontalDivider(color = BodyOsThemeTokens.surface.dividerHairline) }
        ) {
            listOf("今日饮食", "食物库与模板", "营养目标").forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label) },
                    modifier = Modifier.testTag("nutrition_tab_$idx")
                )
            }
        }

        state.message?.let { msg ->
            BodyOsBanner(
                message = msg,
                tone = BannerTone.SUCCESS,
                onDismiss = { viewModel.clearMessage() },
                modifier = Modifier.padding(horizontal = BodyOsSpacing.md, vertical = BodyOsSpacing.xs)
            )
        }

        when (selectedTab) {
            0 -> DailyNutritionTab(
                state = state,
                viewModel = viewModel,
                onOpenManual = { showManualDialog = true },
                onOpenCanteen = { showCanteenDialog = true },
                onPickFood = { selectedTab = 1 }
            )
            1 -> FoodAndTemplatesTab(
                state = state,
                query = foodQuery,
                filterMode = foodFilterMode,
                onFilterModeChange = { foodFilterMode = it },
                onQueryChange = { foodQuery = it },
                onLogFood = { foodToLog = it },
                onEditFood = { foodToEdit = it },
                onToggleFav = { viewModel.toggleFavorite(it) },
                onCreateFood = { showCreateFood = true },
                onApplyTemplate = { tpl, meal -> viewModel.applyMealTemplate(tpl, meal) }
            )
            2 -> NutritionRulesTab(
                state = state,
                onToggleCarbCycling = { viewModel.toggleCarbCycling(it) },
                onOpenEditRule = { showEditTargetDialog = true }
            )
        }
    }
}

@Composable
private fun DailyNutritionTab(
    state: NutritionUiState,
    viewModel: NutritionViewModel,
    onOpenManual: () -> Unit,
    onOpenCanteen: () -> Unit,
    onPickFood: () -> Unit
) {
    val target = state.target
    val targetKcal = target?.targetCaloriesKcal ?: 2700
    val targetP = target?.targetProteinG ?: 170
    val targetC = target?.targetCarbsG ?: 335
    val targetF = target?.targetFatG ?: 75

    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        // Unified Date Navigator
        item {
            DateNavigatorBar(
                dateIso = state.selectedDateIso,
                todayIso = DateUtils.todayIso(),
                onPrevDay = { viewModel.shiftDate(-1) },
                onNextDay = { viewModel.shiftDate(1) },
                onJumpToday = {
                    val diff = DateUtils.daysBetween(state.selectedDateIso, DateUtils.todayIso())
                    if (diff != 0) viewModel.shiftDate(diff)
                }
            )
        }

        // Calorie & Macro Summary + Segmented Completeness Selector
        item {
            BodyOsCard(isHero = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("热量与宏量进度", style = MaterialTheme.typography.titleMedium)
                    StatusPill(
                        text = (target?.ruleLabel ?: "全局默认") + if (target?.isLockedHistory == true) " · 已锁定" else ""
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CalorieRingGauge(consumedKcal = state.consumed.caloriesKcal, targetKcal = targetKcal)
                    MacroProgressBars(
                        proteinG = state.consumed.proteinG,
                        proteinTargetG = targetP,
                        carbsG = state.consumed.carbsG,
                        carbsTargetG = targetC,
                        fatG = state.consumed.fatG,
                        fatTargetG = targetF,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "当日记录完整度（仅「完整」计入 TDEE 与动态调整）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                BodyOsSegmentedControl(
                    options = listOf(
                        NutritionLogCompleteness.COMPLETE,
                        NutritionLogCompleteness.PARTIAL,
                        NutritionLogCompleteness.UNLOGGED,
                        NutritionLogCompleteness.CONFIRMED_ZERO
                    ),
                    selected = state.dailyCompleteness,
                    onSelect = { viewModel.setDailyCompleteness(it) },
                    labelProvider = {
                        when (it) {
                            NutritionLogCompleteness.COMPLETE -> "完整"
                            NutritionLogCompleteness.PARTIAL -> "部分"
                            NutritionLogCompleteness.UNLOGGED -> "未记"
                            NutritionLogCompleteness.CONFIRMED_ZERO -> "零摄入"
                        }
                    },
                    optionTestTag = { "completeness_chip_${it.name.lowercase()}" }
                )
            }
        }

        // Clean Entry Bar: 1 Primary CTA + Tonal Canteen + Overflow/Manual + Subtle Quick Template Strip
        item {
            BodyOsCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("快速记录饮食", style = MaterialTheme.typography.titleSmall)
                    BodyOsOverflowMenu(
                        actions = listOf(
                            BodyOsMenuAction(
                                label = "复制昨日全部饮食",
                                icon = Icons.Default.ContentCopy,
                                onClick = { viewModel.copyYesterday(null) }
                            )
                        )
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onPickFood,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("pick_from_food_db_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("食物库", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onOpenCanteen,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1.1f)
                            .testTag("open_canteen_estimator_btn")
                    ) {
                        Icon(Icons.Default.RestaurantMenu, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("食堂估餐", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenManual,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .testTag("manual_nutrition_btn")
                    ) { Text("手动填", maxLines = 1) }
                }

                // Tonal One-Tap Meal Templates (calm secondary emphasis)
                val breakfastTpl = state.mealTemplates.firstOrNull { it.defaultMealType == MealType.BREAKFAST.name }
                val preWorkoutTpl = state.mealTemplates.firstOrNull { it.defaultMealType == MealType.PRE_WORKOUT.name }
                val dinnerTpl = state.mealTemplates.firstOrNull { it.defaultMealType == MealType.DINNER.name }
                if (breakfastTpl != null || preWorkoutTpl != null || dinnerTpl != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        if (breakfastTpl != null) {
                            OutlinedButton(
                                onClick = { viewModel.applyMealTemplate(breakfastTpl, MealType.BREAKFAST) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("apply_breakfast_tpl_btn")
                            ) { Text("常用早餐", maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                        }
                        if (preWorkoutTpl != null) {
                            OutlinedButton(
                                onClick = { viewModel.applyMealTemplate(preWorkoutTpl, MealType.PRE_WORKOUT) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("apply_preworkout_tpl_btn")
                            ) { Text("训前加餐", maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                        }
                        if (dinnerTpl != null) {
                            OutlinedButton(
                                onClick = { viewModel.applyMealTemplate(dinnerTpl, MealType.DINNER) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("apply_dinner_tpl_btn")
                            ) { Text("常用晚餐", maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                }
            }
        }

        // Meal Sections with hairline dividers between entries
        val grouped = state.logsForDate.groupBy { it.mealType }
        if (state.logsForDate.isEmpty()) {
            item {
                EmptyStateBanner(
                    icon = Icons.Default.Fastfood,
                    title = "当日暂无饮食记录",
                    description = "可从食物库选择、使用「食堂估餐」，或一键套用常用餐食模板。"
                )
            }
        } else {
            MealType.entries.forEach { meal ->
                val list = grouped[meal.name].orEmpty()
                if (list.isNotEmpty()) {
                    item(key = "meal_${meal.name}") {
                        val mealKcal = list.sumOf { it.snapshotCaloriesKcal }
                        val mealP = list.sumOf { it.snapshotProteinG }
                        BodyOsCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(meal.labelZh, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        String.format(Locale.US, "%.0f kcal · 蛋白 %.0fg", mealKcal, mealP),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    if (list.any { it.foodId != null }) {
                                        TextButton(
                                            onClick = { viewModel.saveMealAsTemplate("我的${meal.labelZh}模板", meal, list) },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                        ) { Text("存模板", style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            list.forEachIndexed { idx, log ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 4.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${log.foodNameSnapshot} · ${log.amount}${log.unit}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "%.0f kcal · P %.1fg / C %.1fg / F %.1fg · %s",
                                                log.snapshotCaloriesKcal,
                                                log.snapshotProteinG,
                                                log.snapshotCarbsG,
                                                log.snapshotFatG,
                                                if (log.snapshotIsEstimated) log.snapshotSourceLabel.ifBlank { "估算值" } else log.snapshotSourceLabel
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { viewModel.deleteLog(log.id) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "删除记录", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodAndTemplatesTab(
    state: NutritionUiState,
    query: String,
    filterMode: Int,
    onFilterModeChange: (Int) -> Unit,
    onQueryChange: (String) -> Unit,
    onLogFood: (FoodEntity) -> Unit,
    onEditFood: (FoodEntity) -> Unit,
    onToggleFav: (FoodEntity) -> Unit,
    onCreateFood: () -> Unit,
    onApplyTemplate: (MealTemplateEntity, MealType) -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    val recentSet = remember(state.recentFoodIds) { state.recentFoodIds.toSet() }
    val filtered = remember(state.foods, query, filterMode, recentSet) {
        val base = when (filterMode) {
            1 -> state.foods.filter { it.id in recentSet }
            2 -> state.foods.filter { it.isFavorite }
            else -> state.foods
        }
        if (query.isBlank()) base
        else base.filter {
            it.name.contains(query, true) ||
                it.brand.contains(query, true) ||
                it.aliases.contains(query, true)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionHeader("常用餐食模板", subtitle = "一键录入整餐组合")
        }
        items(state.mealTemplates, key = { it.id }) { tpl ->
            val itemsForTpl = state.mealTemplateItems.filter { it.mealTemplateId == tpl.id }
            val mealEnum = runCatching { MealType.valueOf(tpl.defaultMealType) }.getOrDefault(MealType.BREAKFAST)
            val foodMap = remember(state.foods) { state.foods.associateBy { it.id } }
            BodyOsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tpl.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            itemsForTpl.joinToString(" + ") { item ->
                                val fName = foodMap[item.foodId]?.name ?: item.foodId
                                "${item.quantity.toInt()}${item.unit}$fName"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = { onApplyTemplate(tpl, mealEnum) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text("录入") }
                }
            }
        }

        item {
            SectionHeader(
                title = "食物库",
                subtitle = "支持别名搜索与多规格换算"
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = { Text("搜索食物名称 / 品牌 / 别名") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = onCreateFood, modifier = Modifier.testTag("add_custom_food_btn")) {
                        Icon(Icons.Default.Add, contentDescription = "新增自定义食物")
                    }
                }
                BodyOsSegmentedControl(
                    options = listOf(0, 1, 2),
                    selected = filterMode,
                    onSelect = onFilterModeChange,
                    labelProvider = {
                        when (it) {
                            1 -> "最近使用"
                            2 -> "已收藏"
                            else -> "全部食物"
                        }
                    }
                )
            }
        }
        items(filtered, key = { it.id }) { food ->
            val stateLabel = runCatching { FoodWeightState.valueOf(food.weightState).labelZh }.getOrDefault("")
            val servingCount = state.foodServings.count { it.foodId == food.id }
            BodyOsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(food.name, style = MaterialTheme.typography.titleSmall)
                            StatusPill(
                                text = if (food.isEstimated) "估算" else "实测",
                                containerColor = if (food.isEstimated) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                                contentColor = if (food.isEstimated) semantic.warning else MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            String.format(
                                Locale.US,
                                "%.0f kcal/100g · P %.1f / C %.1f / F %.1f（%s）",
                                food.kcalPer100g, food.proteinPer100g, food.carbsPer100g, food.fatPer100g, stateLabel
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "默认 ${food.defaultServingAmount}${food.defaultServingUnit}" +
                                (food.gramsPerUnit?.let { "（约 ${it.toInt()}g）" } ?: "") +
                                (if (servingCount > 0) " · ${servingCount}种规格" else ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onToggleFav(food) }) {
                            Icon(
                                imageVector = if (food.isFavorite) Icons.Default.Star else Icons.Outlined.StarBorder,
                                contentDescription = "收藏",
                                tint = if (food.isFavorite) semantic.warning else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onEditFood(food) }) {
                            Icon(Icons.Default.Edit, contentDescription = "编辑食物", modifier = Modifier.size(18.dp))
                        }
                        FilledTonalButton(
                            onClick = { onLogFood(food) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text("记录") }
                    }
                }
            }
        }
    }
}

@Composable
private fun NutritionRulesTab(
    state: NutritionUiState,
    onToggleCarbCycling: (Boolean) -> Unit,
    onOpenEditRule: () -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        item {
            BodyOsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("碳水周期化模式", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "按休息日 / 单项 / 双项 / 长距离自动匹配不同营养目标",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.carbCyclingEnabled,
                        onCheckedChange = onToggleCarbCycling,
                        modifier = Modifier.testTag("carb_cycling_switch")
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onOpenEditRule,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_nutrition_target_rule_btn")
                ) { Text("新增 / 修改营养目标规则") }
                Spacer(modifier = Modifier.height(4.dp))
                BodyOsCollapsibleSection(
                    title = "目标优先级与宏量联动说明",
                    summaryBadge = "规则详情",
                    initiallyExpanded = false
                ) {
                    Text(
                        "生效顺序：指定日期覆盖 > 训练日类型 > 星期规则 > 当前阶段 > 全局默认。支持总热量优先（锁定宏量自动补齐）与宏量优先（4/4/9），修改绝不影响历史日期。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        items(state.targetRules, key = { it.id }) { rule ->
            val scopeLabel = runCatching { NutritionRuleScope.valueOf(rule.scope).labelZh }.getOrDefault(rule.scope)
            BodyOsCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(rule.label.ifBlank { scopeLabel }, style = MaterialTheme.typography.titleSmall)
                    StatusPill(text = scopeLabel)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "${rule.targetCaloriesKcal} kcal · 蛋白 ${rule.targetProteinG}g · 碳水 ${rule.targetCarbsG}g · 脂肪 ${rule.targetFatG}g",
                    style = MaterialTheme.typography.labelMedium,
                    color = semantic.info
                )
                Text(
                    "生效起始日 ${rule.effectiveFromDateIso} · 键 ${rule.scopeKey}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
