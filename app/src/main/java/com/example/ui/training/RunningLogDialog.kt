package com.example.ui.training

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.domain.engine.DateUtils
import com.example.domain.model.RunType
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsDatePickerField
import com.example.ui.components.BodyOsDropdownField
import com.example.ui.components.BodyOsFormBottomSheet
import com.example.ui.components.BodyOsSliderRow
import com.example.ui.components.MetricStripItem
import com.example.ui.components.BodyOsMetricStrip
import com.example.ui.theme.BodyOsRadius
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun RunningLogDialog(
    defaultDateIso: String,
    prefillScheduled: ScheduledWorkoutEntity? = null,
    onDismiss: () -> Unit,
    onSave: (
        dateIso: String,
        title: String,
        runType: String,
        customType: String?,
        distanceKm: Double,
        durMin: Int,
        durSec: Int,
        avgHr: Int?,
        maxHr: Int?,
        cadence: Int?,
        elevationM: Int?,
        rpe: Double?,
        isPb: Boolean,
        pbCategory: String?,
        notes: String,
        scheduledId: String?
    ) -> Unit
) {
    var dateIso by remember { mutableStateOf(prefillScheduled?.scheduledDateIso ?: defaultDateIso) }
    var selectedType by remember {
        mutableStateOf(
            prefillScheduled?.runType?.let { runCatching { RunType.valueOf(it) }.getOrNull() } ?: RunType.EASY
        )
    }
    var customTypeName by remember { mutableStateOf("") }
    var title by remember { mutableStateOf(prefillScheduled?.title ?: selectedType.labelZh) }
    var distanceText by remember { mutableStateOf(prefillScheduled?.plannedDistanceKm?.toString() ?: "6.0") }
    var durMinText by remember { mutableStateOf("32") }
    var durSecText by remember { mutableStateOf("0") }
    var avgHrText by remember { mutableStateOf("") }
    var maxHrText by remember { mutableStateOf("") }
    var cadenceText by remember { mutableStateOf("") }
    var elevationText by remember { mutableStateOf("") }
    var rpeEnabled by remember { mutableStateOf(false) }
    var rpeSlider by remember { mutableFloatStateOf(6f) }
    var isPb by remember { mutableStateOf(false) }
    var pbCategory by remember { mutableStateOf("10K") }
    var notes by remember { mutableStateOf("") }

    val distVal = distanceText.toDoubleOrNull()
    val minVal = durMinText.toIntOrNull() ?: 0
    val secVal = durSecText.toIntOrNull() ?: 0
    val totalSec = minVal * 60 + secVal
    val distValid = distVal != null && distVal > 0.0 && distVal <= 300.0
    val durValid = totalSec > 0 && secVal in 0..59
    val previewPace = if (distValid && durValid && distVal != null) {
        DateUtils.formatPace((totalSec / distVal).toInt())
    } else "--:--"

    val semantic = BodyOsThemeTokens.semantic

    BodyOsFormBottomSheet(
        title = "记录跑步训练",
        subtitle = "仅需填写日期、类型、距离与时长，心率与进阶参数可按需展开",
        onDismiss = onDismiss,
        confirmText = "保存跑步",
        confirmEnabled = distValid && durValid,
        confirmTestTag = "save_run_btn",
        onConfirm = {
            if (distValid && durValid && distVal != null) {
                onSave(
                    dateIso,
                    title.ifBlank { selectedType.labelZh },
                    selectedType.name,
                    customTypeName.takeIf { it.isNotBlank() },
                    distVal,
                    minVal,
                    secVal,
                    avgHrText.toIntOrNull(),
                    maxHrText.toIntOrNull(),
                    cadenceText.toIntOrNull(),
                    elevationText.toIntOrNull(),
                    if (rpeEnabled) rpeSlider.roundToInt().toDouble() else null,
                    isPb,
                    if (isPb) pbCategory else null,
                    notes.trim(),
                    prefillScheduled?.id
                )
            }
        }
    ) {
        // Live Pace & Duration Preview Bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(BodyOsRadius.md),
            modifier = Modifier.fillMaxWidth()
        ) {
            BodyOsMetricStrip(
                items = listOf(
                    MetricStripItem("估算均配速", previewPace, MaterialTheme.colorScheme.primary),
                    MetricStripItem("总时长", if (durValid) DateUtils.formatDuration(totalSec) else "--", semantic.info),
                    MetricStripItem("热量叠加", "默认不重复加", MaterialTheme.colorScheme.onSurfaceVariant)
                ),
                modifier = Modifier.padding(horizontal = BodyOsSpacing.sm, vertical = BodyOsSpacing.xs)
            )
        }

        // P0: Date Picker (no raw YYYY-MM-DD typing)
        BodyOsDatePickerField(
            label = "训练日期",
            dateIso = dateIso,
            onDateChange = { dateIso = it }
        )

        // P0: Dropdown for 8 RunTypes (replaces 8-chip wall)
        BodyOsDropdownField(
            label = "跑步类型*",
            options = RunType.entries.toList(),
            selected = selectedType,
            onSelect = { rt ->
                selectedType = rt
                if (prefillScheduled == null) title = rt.labelZh
            },
            labelProvider = { it.labelZh }
        )

        if (selectedType == RunType.CUSTOM) {
            OutlinedTextField(
                value = customTypeName,
                onValueChange = { customTypeName = it },
                label = { Text("自定义跑步类型名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // P0: Distance & Duration (clean 2-row spacious layout with instant validation)
        OutlinedTextField(
            value = distanceText,
            onValueChange = { distanceText = it },
            label = { Text("跑步距离 (km)*") },
            isError = distanceText.isNotBlank() && !distValid,
            supportingText = if (distanceText.isNotBlank() && !distValid) {
                { Text("请输入大于 0 的有效公里数") }
            } else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("run_distance_input")
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = durMinText,
                onValueChange = { durMinText = it },
                label = { Text("时长 · 分钟*") },
                isError = !durValid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = durSecText,
                onValueChange = { durSecText = it },
                label = { Text("秒 (0-59)") },
                isError = secVal !in 0..59,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        // P1: Advanced Physiology & Metadata (Progressive Disclosure)
        val advancedSummary = listOfNotNull(
            avgHrText.toIntOrNull()?.let { "HR $it" },
            cadenceText.toIntOrNull()?.let { "步频 $it" },
            if (rpeEnabled) "RPE ${rpeSlider.roundToInt()}" else null,
            if (isPb) "PB $pbCategory" else null
        ).joinToString(" · ").ifBlank { "可选" }

        BodyOsCollapsibleSection(
            title = "进阶数据（心率 / 步频 / 爬升 / RPE / PB）",
            summaryBadge = advancedSummary,
            initiallyExpanded = false
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("自定义训练标题") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = avgHrText,
                    onValueChange = { avgHrText = it },
                    label = { Text("平均心率 (bpm)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = maxHrText,
                    onValueChange = { maxHrText = it },
                    label = { Text("最大心率 (bpm)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = cadenceText,
                    onValueChange = { cadenceText = it },
                    label = { Text("步频 (spm)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = elevationText,
                    onValueChange = { elevationText = it },
                    label = { Text("累计爬升 (m)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = rpeEnabled, onCheckedChange = { rpeEnabled = it })
                Text("记录主观强度 (RPE 1-10)", style = MaterialTheme.typography.bodySmall)
            }
            if (rpeEnabled) {
                BodyOsSliderRow(
                    label = "主观强度 RPE",
                    value = rpeSlider,
                    valueText = String.format(Locale.US, "%d / 10", rpeSlider.roundToInt()),
                    valueRange = 1f..10f,
                    steps = 8,
                    onValueChange = { rpeSlider = it }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isPb, onCheckedChange = { isPb = it })
                Text("标记为个人最佳 (PB)", style = MaterialTheme.typography.bodySmall)
            }
            if (isPb) {
                OutlinedTextField(
                    value = pbCategory,
                    onValueChange = { pbCategory = it },
                    label = { Text("PB 类别（如 5K / 10K / 半马）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("跑步感受与备注") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
