package com.example.ui.nutrition

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.FoodEntity
import com.example.data.local.entity.FoodServingOptionEntity
import com.example.domain.engine.CanteenCookingStyle
import com.example.domain.engine.CanteenEstimateResult
import com.example.domain.engine.CanteenEstimatorEngine
import com.example.domain.engine.CanteenOilLevel
import com.example.domain.engine.CanteenProteinType
import com.example.domain.engine.CanteenStapleType
import com.example.domain.engine.NutritionTargetResolver
import com.example.domain.model.FoodWeightState
import com.example.domain.model.MealType
import com.example.domain.model.NutritionRuleScope
import com.example.domain.model.TrainingDayType
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsDropdownField
import com.example.ui.components.BodyOsFormBottomSheet
import com.example.ui.components.BodyOsMetricStrip
import com.example.ui.components.BodyOsSegmentedControl
import com.example.ui.components.MetricStripItem
import com.example.ui.theme.BodyOsRadius
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogFoodDialog(
    food: FoodEntity,
    servingOptions: List<FoodServingOptionEntity>,
    onDismiss: () -> Unit,
    onConfirm: (MealType, Double, String, Double?) -> Unit
) {
    val foodOptions = remember(food.id, servingOptions) {
        servingOptions.filter { it.foodId == food.id }
    }
    var meal by remember { mutableStateOf(MealType.LUNCH) }
    var amountText by remember { mutableStateOf(food.defaultServingAmount.toString()) }
    var unit by remember { mutableStateOf(food.defaultServingUnit) }
    var manualGramsText by remember { mutableStateOf("") }

    val amount = amountText.toDoubleOrNull() ?: 0.0
    val manualGrams = manualGramsText.toDoubleOrNull()
    val preview = if (manualGrams != null && manualGrams > 0.0) {
        NutritionTargetResolver.calculateMacrosIfKnown(food, manualGrams, "克", foodOptions)
    } else {
        NutritionTargetResolver.calculateMacrosIfKnown(food, amount, unit, foodOptions)
    }
    val semantic = BodyOsThemeTokens.semantic

    BodyOsFormBottomSheet(
        title = "记录 ${food.name}",
        subtitle = "${food.kcalPer100g.toInt()} kcal / 100g · 蛋白 ${food.proteinPer100g.toInt()}g",
        onDismiss = onDismiss,
        confirmText = "确认记录",
        confirmEnabled = preview != null,
        onConfirm = { onConfirm(meal, amount, unit, manualGrams) }
    ) {
        BodyOsDropdownField(
            label = "餐次*",
            options = MealType.entries.toList(),
            selected = meal,
            onSelect = { meal = it },
            labelProvider = { it.labelZh }
        )

        if (foodOptions.isNotEmpty()) {
            Text("常用份量规格", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                foodOptions.forEach { opt ->
                    val gramLabel = opt.gramsEquivalent?.toInt()?.let { "(${it}g)" } ?: ""
                    FilterChip(
                        selected = unit == opt.label,
                        onClick = {
                            unit = opt.label
                            amountText = "1"
                            manualGramsText = ""
                        },
                        label = { Text("${opt.label}$gramLabel", style = MaterialTheme.typography.labelSmall) }
                    )
                }
                FilterChip(
                    selected = unit == "克",
                    onClick = {
                        unit = "克"
                        amountText = "100"
                        manualGramsText = ""
                    },
                    label = { Text("按克(g)", style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text("数量*") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = unit,
                onValueChange = { unit = it },
                label = { Text("单位/规格") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        if (preview == null) {
            BodyOsBanner(
                message = "当前单位缺少克重换算，请输入实际克数后再保存。",
                tone = BannerTone.WARNING
            )
            OutlinedTextField(
                value = manualGramsText,
                onValueChange = { manualGramsText = it },
                label = { Text("实际克数 (g)*") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            val (g, m) = preview
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(BodyOsRadius.md),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(BodyOsSpacing.sm)) {
                    Text(
                        text = String.format(Locale.US, "本次折合 %.0f g 营养预览", g),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    BodyOsMetricStrip(
                        items = listOf(
                            MetricStripItem("热量", "${m.caloriesKcal.toInt()} kcal", MaterialTheme.colorScheme.primary),
                            MetricStripItem("蛋白", String.format(Locale.US, "%.1fg", m.proteinG), semantic.protein),
                            MetricStripItem("碳水", String.format(Locale.US, "%.1fg", m.carbsG), semantic.carbs),
                            MetricStripItem("脂肪", String.format(Locale.US, "%.1fg", m.fatG), semantic.fat)
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun CanteenEstimatorDialog(
    onDismiss: () -> Unit,
    onSave: (MealType, CanteenEstimateResult, String, Double, Double, Double, Double) -> Unit
) {
    var meal by remember { mutableStateOf(MealType.LUNCH) }
    var staple by remember { mutableStateOf(CanteenStapleType.RICE_ONE) }
    var protein by remember { mutableStateOf(CanteenProteinType.POULTRY_LEAN) }
    var proteinPortions by remember { mutableDoubleStateOf(1.0) }
    val vegPortions by remember { mutableDoubleStateOf(1.0) }
    var cooking by remember { mutableStateOf(CanteenCookingStyle.STIR_FRY) }
    var oil by remember { mutableStateOf(CanteenOilLevel.MEDIUM) }

    val estimate = remember(staple, protein, proteinPortions, vegPortions, cooking, oil) {
        CanteenEstimatorEngine.estimate(staple, protein, proteinPortions, vegPortions, cooking, oil)
    }
    var editedTitle by remember(estimate) { mutableStateOf(estimate.title) }
    var editedKcal by remember(estimate) { mutableStateOf(estimate.caloriesKcal.toString()) }
    var editedP by remember(estimate) { mutableStateOf(estimate.proteinG.toString()) }
    var editedC by remember(estimate) { mutableStateOf(estimate.carbsG.toString()) }
    var editedF by remember(estimate) { mutableStateOf(estimate.fatG.toString()) }

    val semantic = BodyOsThemeTokens.semantic

    BodyOsFormBottomSheet(
        title = "食堂快估助手",
        subtitle = "选择主食、荤菜与做法即可自动估算，数值可展开微调",
        onDismiss = onDismiss,
        confirmText = "保存估餐",
        confirmTestTag = "canteen_save_btn",
        onConfirm = {
            onSave(
                meal,
                estimate,
                editedTitle,
                editedKcal.toDoubleOrNull() ?: estimate.caloriesKcal.toDouble(),
                editedP.toDoubleOrNull() ?: estimate.proteinG.toDouble(),
                editedC.toDoubleOrNull() ?: estimate.carbsG.toDouble(),
                editedF.toDoubleOrNull() ?: estimate.fatG.toDouble()
            )
        }
    ) {
        // Live Auto-Estimate Summary Card (Always visible at top)
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(BodyOsRadius.md),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(BodyOsSpacing.sm), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BodyOsMetricStrip(
                    items = listOf(
                        MetricStripItem("估算热量", "${editedKcal.toIntOrNull() ?: estimate.caloriesKcal} kcal", MaterialTheme.colorScheme.primary),
                        MetricStripItem("蛋白", "${editedP.toIntOrNull() ?: estimate.proteinG}g", semantic.protein),
                        MetricStripItem("碳水", "${editedC.toIntOrNull() ?: estimate.carbsG}g", semantic.carbs),
                        MetricStripItem("脂肪", "${editedF.toIntOrNull() ?: estimate.fatG}g", semantic.fat)
                    )
                )
                Text(
                    text = estimate.explanation,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // P0: Smart Controls (SegmentedControl + Dropdowns instead of 20+ flat chips)
        BodyOsSegmentedControl(
            options = listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
            selected = meal,
            onSelect = { meal = it },
            labelProvider = { it.labelZh }
        )

        BodyOsDropdownField(
            label = "主食分量",
            options = CanteenStapleType.entries.toList(),
            selected = staple,
            onSelect = { staple = it },
            labelProvider = { it.labelZh }
        )

        BodyOsDropdownField(
            label = "主荤菜类型",
            options = CanteenProteinType.entries.toList(),
            selected = protein,
            onSelect = { protein = it },
            labelProvider = { it.labelZh }
        )

        Text("荤菜份数", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BodyOsSegmentedControl(
            options = listOf(0.5, 1.0, 1.5, 2.0),
            selected = proteinPortions,
            onSelect = { proteinPortions = it },
            labelProvider = { "${it}份" }
        )

        BodyOsDropdownField(
            label = "烹饪方式",
            options = CanteenCookingStyle.entries.toList(),
            selected = cooking,
            onSelect = { cooking = it },
            labelProvider = { it.labelZh }
        )

        Text("油度估计", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BodyOsSegmentedControl(
            options = CanteenOilLevel.entries.toList(),
            selected = oil,
            onSelect = { oil = it },
            labelProvider = { it.labelZh.substringBefore("(") }
        )

        // P1: Manual fine-tuning collapsed by default
        BodyOsCollapsibleSection(
            title = "微调餐名、热量与三大营养素",
            summaryBadge = "${editedKcal} kcal",
            initiallyExpanded = false
        ) {
            OutlinedTextField(
                value = editedTitle,
                onValueChange = { editedTitle = it },
                label = { Text("餐食名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = editedKcal,
                    onValueChange = { editedKcal = it },
                    label = { Text("热量 (kcal)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = editedP,
                    onValueChange = { editedP = it },
                    label = { Text("蛋白 (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = editedC,
                    onValueChange = { editedC = it },
                    label = { Text("碳水 (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = editedF,
                    onValueChange = { editedF = it },
                    label = { Text("脂肪 (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun ManualNutritionDialog(
    onDismiss: () -> Unit,
    onSave: (MealType, String, Double, Double, Double, Double) -> Unit
) {
    var meal by remember { mutableStateOf(MealType.LUNCH) }
    var title by remember { mutableStateOf("") }
    var kcalText by remember { mutableStateOf("") }
    var pText by remember { mutableStateOf("0") }
    var cText by remember { mutableStateOf("0") }
    var fText by remember { mutableStateOf("0") }

    val kcalVal = kcalText.toDoubleOrNull()
    val valid = kcalVal != null && kcalVal > 0.0

    BodyOsFormBottomSheet(
        title = "手动录入热量",
        subtitle = "仅需填写餐次与热量，宏量可按需补充",
        onDismiss = onDismiss,
        confirmText = "保存记录",
        confirmEnabled = valid,
        onConfirm = {
            if (valid && kcalVal != null) {
                onSave(
                    meal,
                    title.ifBlank { "手动录入" },
                    kcalVal,
                    pText.toDoubleOrNull() ?: 0.0,
                    cText.toDoubleOrNull() ?: 0.0,
                    fText.toDoubleOrNull() ?: 0.0
                )
            }
        }
    ) {
        BodyOsSegmentedControl(
            options = listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER, MealType.SNACK),
            selected = meal,
            onSelect = { meal = it },
            labelProvider = { it.labelZh }
        )
        OutlinedTextField(
            value = kcalText,
            onValueChange = { kcalText = it },
            label = { Text("总热量 (kcal)*") },
            isError = kcalText.isNotBlank() && !valid,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("餐食说明（可选）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        BodyOsCollapsibleSection(
            title = "三大营养素（蛋白 / 碳水 / 脂肪）",
            summaryBadge = "可选",
            initiallyExpanded = false
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pText,
                    onValueChange = { pText = it },
                    label = { Text("蛋白 (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = cText,
                    onValueChange = { cText = it },
                    label = { Text("碳水 (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = fText,
                onValueChange = { fText = it },
                label = { Text("脂肪 (g)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun FoodEditorDialog(
    existing: FoodEntity?,
    onDismiss: () -> Unit,
    onSave: (String?, String, String, String, Double, Double, Double, Double, Double?, Double, String, Double?, FoodWeightState, String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var brand by remember { mutableStateOf(existing?.brand ?: "") }
    var aliases by remember { mutableStateOf(existing?.aliases ?: "") }
    var kcal by remember { mutableStateOf(existing?.kcalPer100g?.toString() ?: "") }
    var protein by remember { mutableStateOf(existing?.proteinPer100g?.toString() ?: "") }
    var carbs by remember { mutableStateOf(existing?.carbsPer100g?.toString() ?: "") }
    var fat by remember { mutableStateOf(existing?.fatPer100g?.toString() ?: "") }
    val fiber by remember { mutableStateOf(existing?.fiberPer100g?.toString() ?: "") }
    var defAmt by remember { mutableStateOf(existing?.defaultServingAmount?.toString() ?: "100") }
    var defUnit by remember { mutableStateOf(existing?.defaultServingUnit ?: "克") }
    var gramsPerUnit by remember { mutableStateOf(existing?.gramsPerUnit?.toString() ?: "1") }
    var weightState by remember {
        mutableStateOf(existing?.weightState?.let { runCatching { FoodWeightState.valueOf(it) }.getOrNull() } ?: FoodWeightState.READY_TO_EAT)
    }
    var source by remember { mutableStateOf(existing?.sourceLabel ?: "包装营养成分表") }
    var isEstimated by remember { mutableStateOf(existing?.isEstimated ?: false) }

    val kcalVal = kcal.toDoubleOrNull()
    val valid = name.isNotBlank() && kcalVal != null && kcalVal >= 0.0

    BodyOsFormBottomSheet(
        title = if (existing == null) "添加自定义食物" else "编辑食物信息",
        subtitle = "修改仅影响未来记录，历史记录均保存营养快照",
        onDismiss = onDismiss,
        confirmText = "保存食物",
        confirmEnabled = valid,
        onConfirm = {
            if (valid && kcalVal != null) {
                onSave(
                    existing?.id, name.trim(), brand.trim(), aliases.trim(), kcalVal,
                    protein.toDoubleOrNull() ?: 0.0, carbs.toDoubleOrNull() ?: 0.0, fat.toDoubleOrNull() ?: 0.0,
                    fiber.toDoubleOrNull(), defAmt.toDoubleOrNull() ?: 100.0, defUnit.ifBlank { "克" },
                    gramsPerUnit.toDoubleOrNull(), weightState, source.trim(), isEstimated
                )
            }
        }
    ) {
        // P0: Name + 2x2 Per-100g Nutrition + Weight State
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("食物名称*") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = kcal,
                onValueChange = { kcal = it },
                label = { Text("热量 / 100g*") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = protein,
                onValueChange = { protein = it },
                label = { Text("蛋白 / 100g") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = carbs,
                onValueChange = { carbs = it },
                label = { Text("碳水 / 100g") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = fat,
                onValueChange = { fat = it },
                label = { Text("脂肪 / 100g") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        Text("称重状态", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BodyOsSegmentedControl(
            options = FoodWeightState.entries.toList(),
            selected = weightState,
            onSelect = { weightState = it },
            labelProvider = { it.labelZh }
        )

        // P1: Serving specs, brand, aliases, provenance collapsed by default
        BodyOsCollapsibleSection(
            title = "默认份量、品牌、别名与来源",
            summaryBadge = "${defAmt}${defUnit}",
            initiallyExpanded = false
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = defAmt,
                    onValueChange = { defAmt = it },
                    label = { Text("默认份量") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = defUnit,
                    onValueChange = { defUnit = it },
                    label = { Text("单位（如 个/份/克）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = gramsPerUnit,
                onValueChange = { gramsPerUnit = it },
                label = { Text("每单位折合克数 (g)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it },
                    label = { Text("品牌") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = aliases,
                    onValueChange = { aliases = it },
                    label = { Text("搜索别名") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = source,
                onValueChange = { source = it },
                label = { Text("数据来源") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("标记为估算数据", style = MaterialTheme.typography.bodySmall)
                Switch(checked = isEstimated, onCheckedChange = { isEstimated = it })
            }
        }
    }
}

/**
 * Upgraded Target Rule Editor (§8.2):
 * Supports Calorie-priority mode (with P/C/F locks) and Macro-priority mode (P×4 + C×4 + F×9).
 */
@Composable
fun EditTargetRuleDialog(
    selectedDateIso: String,
    currentKcal: Int,
    currentP: Int,
    currentC: Int,
    currentF: Int,
    onDismiss: () -> Unit,
    onSave: (NutritionRuleScope, String, String, Int, Int, Int, Int) -> Unit
) {
    var scope by remember { mutableStateOf(NutritionRuleScope.GLOBAL_DEFAULT) }
    var dayType by remember { mutableStateOf(TrainingDayType.SINGLE_SESSION) }
    var isCaloriePriority by remember { mutableStateOf(true) }
    var lockP by remember { mutableStateOf(true) }
    var lockC by remember { mutableStateOf(false) }
    var lockF by remember { mutableStateOf(true) }

    var kcal by remember { mutableStateOf(currentKcal.toString()) }
    var protein by remember { mutableStateOf(currentP.toString()) }
    var carbs by remember { mutableStateOf(currentC.toString()) }
    var fat by remember { mutableStateOf(currentF.toString()) }
    var warning by remember { mutableStateOf<String?>(null) }

    fun syncAfterCalorieChange(newKcalText: String) {
        kcal = newKcalText
        if (isCaloriePriority) {
            val k = newKcalText.toIntOrNull() ?: return
            val res = NutritionTargetResolver.recalculateFromCaloriesWithLocks(
                targetCaloriesKcal = k,
                proteinG = protein.toIntOrNull() ?: currentP,
                carbsG = carbs.toIntOrNull() ?: currentC,
                fatG = fat.toIntOrNull() ?: currentF,
                lockProtein = lockP,
                lockCarbs = lockC,
                lockFat = lockF
            )
            protein = res.proteinG.toString()
            carbs = res.carbsG.toString()
            fat = res.fatG.toString()
            warning = res.warning
        }
    }

    fun syncAfterMacroChange() {
        val p = protein.toIntOrNull() ?: 0
        val c = carbs.toIntOrNull() ?: 0
        val f = fat.toIntOrNull() ?: 0
        if (!isCaloriePriority) {
            val res = NutritionTargetResolver.recalculateCaloriesFromMacros(p, c, f)
            kcal = res.caloriesKcal.toString()
            warning = null
        } else {
            val k = kcal.toIntOrNull() ?: (p * 4 + c * 4 + f * 9)
            val diff = (p * 4 + c * 4 + f * 9) - k
            warning = if (kotlin.math.abs(diff) > 25) {
                "当前宏量折合 ${p * 4 + c * 4 + f * 9} kcal，与总热量相差 ${if (diff > 0) "+" else ""}$diff kcal"
            } else null
        }
    }

    val kcalInt = kcal.toIntOrNull()
    val valid = kcalInt != null && kcalInt in 1000..8000

    BodyOsFormBottomSheet(
        title = "编辑营养目标",
        subtitle = "仅影响当前与未来日期，历史目标保持锁定",
        onDismiss = onDismiss,
        confirmText = "保存生效",
        confirmEnabled = valid,
        onConfirm = {
            val k = kcal.toIntOrNull() ?: return@BodyOsFormBottomSheet
            val p = protein.toIntOrNull() ?: 170
            val c = carbs.toIntOrNull() ?: 335
            val f = fat.toIntOrNull() ?: 75
            val (key, label) = when (scope) {
                NutritionRuleScope.GLOBAL_DEFAULT -> "DEFAULT" to "全局默认目标"
                NutritionRuleScope.TRAINING_DAY_TYPE -> dayType.name to dayType.labelZh
                NutritionRuleScope.DATE_OVERRIDE -> selectedDateIso to "指定日期覆盖 ($selectedDateIso)"
                else -> "DEFAULT" to scope.labelZh
            }
            onSave(scope, key, label, k, p, c, f)
        }
    ) {
        Text("生效层级", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BodyOsSegmentedControl(
            options = listOf(
                NutritionRuleScope.GLOBAL_DEFAULT,
                NutritionRuleScope.TRAINING_DAY_TYPE,
                NutritionRuleScope.DATE_OVERRIDE
            ),
            selected = scope,
            onSelect = { scope = it },
            labelProvider = {
                when (it) {
                    NutritionRuleScope.GLOBAL_DEFAULT -> "全局默认"
                    NutritionRuleScope.TRAINING_DAY_TYPE -> "训练日类型"
                    NutritionRuleScope.DATE_OVERRIDE -> "当日覆盖"
                    else -> it.labelZh
                }
            }
        )

        if (scope == NutritionRuleScope.TRAINING_DAY_TYPE) {
            BodyOsDropdownField(
                label = "训练日类型",
                options = TrainingDayType.entries.toList(),
                selected = dayType,
                onSelect = { dayType = it },
                labelProvider = { it.labelZh }
            )
        }

        BodyOsSegmentedControl(
            options = listOf(true, false),
            selected = isCaloriePriority,
            onSelect = {
                isCaloriePriority = it
                if (!it) syncAfterMacroChange()
            },
            labelProvider = { if (it) "总热量优先" else "宏量优先 (4/4/9)" }
        )

        OutlinedTextField(
            value = kcal,
            onValueChange = { syncAfterCalorieChange(it) },
            label = { Text("每日热量目标 (kcal)*") },
            isError = kcal.isNotBlank() && !valid,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = protein,
                onValueChange = { protein = it; syncAfterMacroChange() },
                label = { Text("蛋白 (g)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = carbs,
                onValueChange = { carbs = it; syncAfterMacroChange() },
                label = { Text("碳水 (g)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = fat,
            onValueChange = { fat = it; syncAfterMacroChange() },
            label = { Text("脂肪 (g)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (isCaloriePriority) {
            BodyOsCollapsibleSection(
                title = "宏量联动锁定设置",
                summaryBadge = listOfNotNull(
                    if (lockP) "锁蛋白" else null,
                    if (lockC) "锁碳水" else null,
                    if (lockF) "锁脂肪" else null
                ).joinToString("/").ifBlank { "未锁定" },
                initiallyExpanded = false
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = lockP, onClick = { lockP = !lockP }, label = { Text("锁蛋白") })
                    FilterChip(selected = lockC, onClick = { lockC = !lockC }, label = { Text("锁碳水") })
                    FilterChip(selected = lockF, onClick = { lockF = !lockF }, label = { Text("锁脂肪") })
                }
                TextButton(onClick = { syncAfterCalorieChange(kcal) }) {
                    Text("按锁定项重算未锁定宏量")
                }
            }
        }

        warning?.let {
            BodyOsBanner(message = it, tone = BannerTone.WARNING)
        }
    }
}
