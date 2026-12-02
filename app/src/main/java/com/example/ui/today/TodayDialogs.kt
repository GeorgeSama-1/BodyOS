package com.example.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.engine.DateUtils
import com.example.domain.model.FatigueLevel
import com.example.domain.model.TodayModuleKey
import com.example.domain.model.WorkoutCategory
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsDatePickerField
import com.example.ui.components.BodyOsFormBottomSheet
import com.example.ui.components.BodyOsSegmentedControl
import com.example.ui.components.BodyOsSliderRow
import com.example.ui.components.QuickActionChip
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalQuickLogSheet(
    dateIso: String,
    onDismiss: () -> Unit,
    onLogWeight: () -> Unit,
    onLogFood: () -> Unit,
    onStartStrength: () -> Unit,
    onLogRun: () -> Unit,
    onLogRecovery: () -> Unit,
    onAddAdHoc: () -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = BodyOsSpacing.md, vertical = BodyOsSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
        ) {
            Text("快速记录 · $dateIso", style = MaterialTheme.typography.titleMedium)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickActionChip(
                    icon = Icons.Default.Restaurant,
                    label = "记饮食",
                    onClick = { onDismiss(); onLogFood() },
                    testTagName = "sheet_quick_food",
                    accentColor = semantic.warning,
                    modifier = Modifier.weight(1f)
                )
                QuickActionChip(
                    icon = Icons.Default.MonitorWeight,
                    label = "记体重",
                    onClick = { onDismiss(); onLogWeight() },
                    testTagName = "sheet_quick_weight",
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                QuickActionChip(
                    icon = Icons.AutoMirrored.Filled.DirectionsRun,
                    label = "记跑步",
                    onClick = { onDismiss(); onLogRun() },
                    testTagName = "sheet_quick_run",
                    accentColor = semantic.info,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickActionChip(
                    icon = Icons.Default.FitnessCenter,
                    label = "开力量",
                    onClick = { onDismiss(); onStartStrength() },
                    testTagName = "sheet_quick_strength",
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                QuickActionChip(
                    icon = Icons.Default.BatteryChargingFull,
                    label = "记恢复",
                    onClick = { onDismiss(); onLogRecovery() },
                    testTagName = "sheet_quick_recovery",
                    accentColor = semantic.info,
                    modifier = Modifier.weight(1f)
                )
                QuickActionChip(
                    icon = Icons.Default.Event,
                    label = "临时加练",
                    onClick = { onDismiss(); onAddAdHoc() },
                    testTagName = "sheet_quick_adhoc",
                    accentColor = semantic.warning,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(BodyOsSpacing.sm))
        }
    }
}

@Composable
fun TodayLayoutCustomizerDialog(
    moduleOrder: List<TodayModuleKey>,
    hiddenModules: Set<TodayModuleKey>,
    onMove: (TodayModuleKey, Boolean) -> Unit,
    onToggleHidden: (TodayModuleKey) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    BodyOsFormBottomSheet(
        title = "自定义今日页模块",
        subtitle = "调整卡片排序或隐藏低频模块，保持首屏清爽",
        onDismiss = onDismiss,
        confirmText = "完成",
        onConfirm = onDismiss,
        dismissText = "关闭"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            moduleOrder.forEachIndexed { idx, key ->
                val isHidden = key in hiddenModules
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = key.labelZh,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isHidden) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onMove(key, true) }, enabled = idx > 0) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "上移")
                    }
                    IconButton(onClick = { onMove(key, false) }, enabled = idx < moduleOrder.lastIndex) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "下移")
                    }
                    IconButton(onClick = { onToggleHidden(key) }) {
                        Icon(
                            imageVector = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (isHidden) "显示模块" else "隐藏模块"
                        )
                    }
                }
                if (idx < moduleOrder.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            TextButton(onClick = onReset, modifier = Modifier.align(Alignment.End)) {
                Text("恢复默认排序")
            }
        }
    }
}

@Composable
fun QuickAdHocWorkoutDialog(
    dateIso: String,
    onDismiss: () -> Unit,
    onConfirm: (String, WorkoutCategory, Double?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(WorkoutCategory.RUNNING) }
    var distText by remember { mutableStateOf("6.0") }

    BodyOsFormBottomSheet(
        title = "添加临时安排",
        subtitle = dateIso,
        onDismiss = onDismiss,
        confirmText = "添加安排",
        onConfirm = {
            onConfirm(
                title.ifBlank { category.labelZh },
                category,
                if (category == WorkoutCategory.RUNNING) distText.toDoubleOrNull() else null
            )
        }
    ) {
        BodyOsSegmentedControl(
            options = listOf(WorkoutCategory.RUNNING, WorkoutCategory.STRENGTH, WorkoutCategory.REST),
            selected = category,
            onSelect = { category = it },
            labelProvider = { it.labelZh }
        )
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("任务名称（可选，如 5km 轻松跑）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (category == WorkoutCategory.RUNNING) {
            OutlinedTextField(
                value = distText,
                onValueChange = { distText = it },
                label = { Text("计划距离 (km，可选)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun OnboardingInitDialog(
    defaultStartDateIso: String,
    isSubmitting: Boolean,
    onConfirmWithPlan: (String) -> Unit,
    onSkipPlan: () -> Unit
) {
    var startDate by remember { mutableStateOf(defaultStartDateIso) }
    val trimmedDate = startDate.trim()
    val validDate = DateUtils.isValidIso(trimmedDate)

    AlertDialog(
        onDismissRequest = {},
        title = {
            Column {
                Text("欢迎使用 BodyOS", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "个人长期运动与营养操作系统",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "已载入默认初始档案（178cm / 80kg，可在“我的”随时编辑）。选择起始日期以启用默认 12 周减脂模板，或跳过周期直接自由记录：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                BodyOsDatePickerField(
                    label = "计划起始日期",
                    dateIso = startDate,
                    onDateChange = { if (!isSubmitting) startDate = it },
                    testTagName = "onboarding_start_date_input",
                    showQuickPresets = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (validDate && !isSubmitting) onConfirmWithPlan(trimmedDate) },
                enabled = validDate && !isSubmitting,
                modifier = Modifier.testTag("onboarding_confirm_plan_btn")
            ) {
                Text(if (isSubmitting) "初始化中..." else "启用 12 周计划")
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (!isSubmitting) onSkipPlan() },
                enabled = !isSubmitting,
                modifier = Modifier.testTag("onboarding_skip_plan_btn")
            ) {
                Text("暂不设周期")
            }
        }
    )
}

@Composable
fun QuickWeightDialog(
    initialWeight: Double,
    initialWaist: Double?,
    initialRestingHr: Int?,
    initialSleep: Double?,
    onDismiss: () -> Unit,
    onSave: (Double, Double?, Int?, Double?) -> Unit
) {
    var weightText by remember { mutableStateOf(String.format(Locale.US, "%.1f", initialWeight)) }
    var waistText by remember { mutableStateOf(initialWaist?.let { String.format(Locale.US, "%.1f", it) } ?: "") }
    var rhrText by remember { mutableStateOf(initialRestingHr?.toString() ?: "") }
    var sleepText by remember { mutableStateOf(initialSleep?.let { String.format(Locale.US, "%.1f", it) } ?: "") }

    val parsedWeight = weightText.toDoubleOrNull()
    val weightValid = parsedWeight != null && parsedWeight in 25.0..250.0

    BodyOsFormBottomSheet(
        title = "记录今日体重",
        subtitle = "必填仅体重，其他体征按需展开",
        onDismiss = onDismiss,
        confirmText = "保存记录",
        confirmEnabled = weightValid,
        confirmTestTag = "quick_weight_save_btn",
        onConfirm = {
            if (weightValid && parsedWeight != null) {
                onSave(parsedWeight, waistText.toDoubleOrNull(), rhrText.toIntOrNull(), sleepText.toDoubleOrNull())
            }
        }
    ) {
        // P0: Required Weight with quick ±0.1kg adjustment
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    val cur = weightText.toDoubleOrNull() ?: initialWeight
                    weightText = String.format(Locale.US, "%.1f", (cur - 0.1).coerceAtLeast(25.0))
                }
            ) { Text("-0.1") }
            OutlinedTextField(
                value = weightText,
                onValueChange = { weightText = it },
                label = { Text("体重 (kg)*") },
                isError = weightText.isNotBlank() && !weightValid,
                supportingText = if (weightText.isNotBlank() && !weightValid) {
                    { Text("请输入 25～250 kg 之间的数值") }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("quick_weight_input")
            )
            OutlinedButton(
                onClick = {
                    val cur = weightText.toDoubleOrNull() ?: initialWeight
                    weightText = String.format(Locale.US, "%.1f", (cur + 0.1).coerceAtMost(250.0))
                }
            ) { Text("+0.1") }
        }

        // P1: Optional Vitals collapsed by default
        val optionalSummary = listOfNotNull(
            waistText.toDoubleOrNull()?.let { "腰围 ${it}cm" },
            rhrText.toIntOrNull()?.let { "心率 $it" },
            sleepText.toDoubleOrNull()?.let { "睡眠 ${it}h" }
        ).joinToString(" · ").ifBlank { "可选" }

        BodyOsCollapsibleSection(
            title = "更多体征（腰围 / 静息心率 / 睡眠）",
            summaryBadge = optionalSummary,
            initiallyExpanded = false
        ) {
            OutlinedTextField(
                value = waistText,
                onValueChange = { waistText = it },
                label = { Text("腰围 (cm，未测留空)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rhrText,
                    onValueChange = { rhrText = it },
                    label = { Text("静息心率 (bpm)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = sleepText,
                    onValueChange = { sleepText = it },
                    label = { Text("睡眠 (小时)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun QuickRecoveryDialog(
    initialFatigue: FatigueLevel,
    onDismiss: () -> Unit,
    onSave: (FatigueLevel, Double?, Int?, String) -> Unit
) {
    var selected by remember { mutableStateOf(initialFatigue) }
    var sleepHours by remember { mutableFloatStateOf(7.5f) }
    var soreness by remember { mutableFloatStateOf(2f) }
    var notes by remember { mutableStateOf("") }

    val sorenessLabels = mapOf(1 to "无酸痛", 2 to "轻微", 3 to "中等", 4 to "明显", 5 to "严重")
    val sorenessInt = soreness.roundToInt().coerceIn(1, 5)
    val snappedSleep = (sleepHours * 2f).roundToInt() / 2.0

    BodyOsFormBottomSheet(
        title = "恢复状态评估",
        subtitle = "用于自适应训练负荷推荐与恢复趋势分析",
        onDismiss = onDismiss,
        confirmText = "保存状态",
        onConfirm = {
            onSave(selected, snappedSleep, sorenessInt, notes.trim())
        }
    ) {
        // P0: Mutually exclusive 4-state Segmented Control
        Text("整体精力 / 疲劳感", style = MaterialTheme.typography.labelLarge)
        BodyOsSegmentedControl(
            options = FatigueLevel.entries.toList(),
            selected = selected,
            onSelect = { selected = it },
            labelProvider = { it.labelZh }
        )

        // P0/P1: Interactive sliders instead of raw numeric keyboard inputs
        BodyOsSliderRow(
            label = "昨晚睡眠时长",
            value = sleepHours,
            valueText = String.format(Locale.US, "%.1f h", snappedSleep),
            valueRange = 4.0f..11.0f,
            steps = 13,
            onValueChange = { sleepHours = it }
        )

        BodyOsSliderRow(
            label = "肌肉酸痛程度",
            value = soreness,
            valueText = "$sorenessInt / 5 · ${sorenessLabels[sorenessInt] ?: ""}",
            valueRange = 1f..5f,
            steps = 3,
            onValueChange = { soreness = it }
        )

        // P1: Optional discomfort notes collapsed by default
        BodyOsCollapsibleSection(
            title = "不适部位与补充备注",
            summaryBadge = if (notes.isBlank()) "可选" else "已填",
            initiallyExpanded = false
        ) {
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("如：左肩略紧 / 昨晚熬夜") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
