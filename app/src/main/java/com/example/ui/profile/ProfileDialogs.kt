package com.example.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.AdjustmentRuleEntity
import com.example.data.local.entity.AppSettingsEntity
import com.example.domain.model.PhaseType
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsDropdownField
import com.example.ui.components.BodyOsFormBottomSheet
import com.example.ui.components.BodyOsSegmentedControl
import com.example.ui.theme.BodyOsThemeTokens

@Composable
fun BackupPreviewDialog(
    pending: PendingBackupRestore,
    onDismiss: () -> Unit,
    onConfirm: (overwriteExisting: Boolean) -> Unit
) {
    var overwrite by remember { mutableStateOf(false) }
    val p = pending.preview
    val semantic = BodyOsThemeTokens.semantic

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("备份校验预览") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "格式 v${p.backupFormatVersion} · Schema v${p.dbSchemaVersion} · 共 ${p.totalRecords} 条记录",
                    style = MaterialTheme.typography.labelMedium,
                    color = semantic.info
                )
                Text(
                    "计划 ${p.programCount} · 力量 ${p.workoutSessionCount} · 跑步 ${p.runningSessionCount} · 饮食 ${p.foodLogCount} · 体测 ${p.bodyMeasurementCount} · 周报 ${p.weeklyReportCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (p.detectedDuplicates > 0) {
                    BodyOsBanner(
                        message = "检测到本地同 ID 重复记录 ${p.detectedDuplicates} 条（默认跳过不覆盖）",
                        tone = BannerTone.WARNING
                    )
                }
                if (p.integrityWarnings.isNotEmpty()) {
                    p.integrityWarnings.forEach { w ->
                        BodyOsBanner(message = w, tone = BannerTone.ERROR)
                    }
                } else {
                    Text(
                        "✓ 完整性校验通过（事务写入，失败自动回滚）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = overwrite, onCheckedChange = { overwrite = it })
                    Text("覆盖本地同 ID 记录", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(overwrite) },
                modifier = Modifier.testTag("confirm_backup_restore_btn")
            ) { Text("确认导入") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun TransitionPhaseDialog(
    onDismiss: () -> Unit,
    onConfirm: (PhaseType, String, Int?, Int, Int, Int, Int) -> Unit
) {
    var selectedType by remember { mutableStateOf(PhaseType.MAINTENANCE) }
    var name by remember { mutableStateOf("长期体重维持期") }
    var isIndefinite by remember { mutableStateOf(true) }
    var weeksText by remember { mutableStateOf("8") }
    var kcalText by remember { mutableStateOf("2900") }
    var proteinText by remember { mutableStateOf("170") }
    var carbsText by remember { mutableStateOf("375") }
    var fatText by remember { mutableStateOf("80") }

    val types = listOf(
        PhaseType.FAT_LOSS, PhaseType.MAINTENANCE, PhaseType.MUSCLE_GAIN,
        PhaseType.RACE_PREP, PhaseType.STRENGTH, PhaseType.RECOVERY, PhaseType.CUSTOM
    )

    BodyOsFormBottomSheet(
        title = "切换长期训练阶段",
        subtitle = "平滑过渡至新阶段，保留所有历史训练与饮食快照",
        onDismiss = onDismiss,
        confirmText = "确认切换",
        confirmEnabled = name.isNotBlank(),
        confirmTestTag = "confirm_switch_indefinite_btn",
        onConfirm = {
            val weeks = if (isIndefinite) null else (weeksText.toIntOrNull() ?: 8).coerceAtLeast(1)
            onConfirm(
                selectedType,
                name.trim(),
                weeks,
                kcalText.toIntOrNull() ?: 2900,
                proteinText.toIntOrNull() ?: 170,
                carbsText.toIntOrNull() ?: 375,
                fatText.toIntOrNull() ?: 80
            )
        }
    ) {
        // P0: Phase dropdown + Name + Duration
        BodyOsDropdownField(
            label = "目标阶段类型*",
            options = types,
            selected = selectedType,
            onSelect = { pt ->
                selectedType = pt
                name = if (isIndefinite) "长期${pt.labelZh}" else "${pt.labelZh}阶段"
                when (pt) {
                    PhaseType.FAT_LOSS -> { kcalText = "2700"; proteinText = "170"; carbsText = "335"; fatText = "75" }
                    PhaseType.MAINTENANCE -> { kcalText = "2900"; proteinText = "170"; carbsText = "375"; fatText = "80" }
                    PhaseType.MUSCLE_GAIN -> { kcalText = "3150"; proteinText = "175"; carbsText = "425"; fatText = "82" }
                    else -> {}
                }
            },
            labelProvider = { it.labelZh }
        )

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("新阶段名称*") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("不设结束日期（无限期循环）", style = MaterialTheme.typography.bodyMedium)
                Text("适合长期维持期或自由训练", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = isIndefinite, onCheckedChange = { isIndefinite = it })
        }

        if (!isIndefinite) {
            OutlinedTextField(
                value = weeksText,
                onValueChange = { weeksText = it },
                label = { Text("计划周数（如 4 / 8 / 12）") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // P1: Nutrition targets auto-filled and collapsible
        BodyOsCollapsibleSection(
            title = "阶段营养参考目标（已自动预设）",
            summaryBadge = "${kcalText} kcal · P${proteinText}/C${carbsText}/F${fatText}",
            initiallyExpanded = false
        ) {
            OutlinedTextField(
                value = kcalText,
                onValueChange = { kcalText = it },
                label = { Text("参考每日热量 (kcal)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = proteinText,
                    onValueChange = { proteinText = it },
                    label = { Text("蛋白 (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = carbsText,
                    onValueChange = { carbsText = it },
                    label = { Text("碳水 (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = fatText,
                onValueChange = { fatText = it },
                label = { Text("脂肪 (g)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun AdvancedSettingsDialog(
    settings: AppSettingsEntity,
    rule: AdjustmentRuleEntity?,
    onDismiss: () -> Unit,
    onSave: (Int, Double, Double, Int, Int) -> Unit
) {
    var weekStart by remember { mutableIntStateOf(settings.weekStartDayOfWeek) }
    var weightStep by remember { mutableStateOf(settings.weightIncrementKg.toString()) }
    var secMuscleWeight by remember { mutableStateOf(settings.secondaryMuscleWeight.toString()) }
    var minKcalFloor by remember { mutableStateOf((rule?.minCaloriesFloorKcal ?: 1800).toString()) }
    var cooldownDays by remember { mutableStateOf((rule?.minDaysBetweenAdjustments ?: 14).toString()) }

    BodyOsFormBottomSheet(
        title = "高级分析与规则参数",
        subtitle = "影响周报边界、力量组数折算与热量建议保护阈值",
        onDismiss = onDismiss,
        confirmText = "保存配置",
        confirmTestTag = "save_advanced_settings_btn",
        onConfirm = {
            onSave(
                weekStart,
                weightStep.toDoubleOrNull() ?: 2.5,
                secMuscleWeight.toDoubleOrNull() ?: 0.5,
                minKcalFloor.toIntOrNull() ?: 1800,
                cooldownDays.toIntOrNull() ?: 14
            )
        }
    ) {
        Text("每周起始日（周报与周跑量边界）", style = MaterialTheme.typography.labelLarge)
        BodyOsSegmentedControl(
            options = listOf(1, 7),
            selected = weekStart,
            onSelect = { weekStart = it },
            labelProvider = { if (it == 1) "周一" else "周日" }
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = weightStep,
                onValueChange = { weightStep = it },
                label = { Text("力量加减步长 (kg)") },
                supportingText = { Text("常用 1.25 / 2.5 / 5.0") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = secMuscleWeight,
                onValueChange = { secMuscleWeight = it },
                label = { Text("协同肌群权重") },
                supportingText = { Text("0.0～1.0，默认 0.5") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = minKcalFloor,
                onValueChange = { minKcalFloor = it },
                label = { Text("热量保护下限 (kcal)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = cooldownDays,
                onValueChange = { cooldownDays = it },
                label = { Text("调整冷却期 (天)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
