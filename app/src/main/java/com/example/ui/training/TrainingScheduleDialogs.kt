package com.example.ui.training

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.data.local.entity.WorkoutTemplateEntity
import com.example.domain.model.ConflictResolution
import com.example.domain.model.PlanEditScope
import com.example.domain.model.RunType
import com.example.domain.model.WorkoutCategory
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsDropdownField
import com.example.ui.components.BodyOsFormBottomSheet
import com.example.ui.components.BodyOsSegmentedControl
import com.example.ui.theme.BodyOsThemeTokens

@Composable
fun MoveConflictDialog(
    request: PendingMoveRequest,
    onResolve: (ConflictResolution) -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    AlertDialog(
        onDismissRequest = { onResolve(ConflictResolution.CANCEL) },
        title = { Text("目标日期已有安排") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "将「${request.workout.title}」移动至 ${request.targetDateIso}，但当日已有：",
                    style = MaterialTheme.typography.bodySmall
                )
                request.conflict.existingWorkouts.forEach { existingTitle ->
                    Text("· $existingTitle", style = MaterialTheme.typography.labelMedium, color = semantic.warning)
                }
                Text(
                    text = "选择处理方式（已完成历史训练不受影响）：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = { onResolve(ConflictResolution.REPLACE_TARGET) },
                    modifier = Modifier.testTag("conflict_replace_btn")
                ) { Text("替换目标") }
                Button(
                    onClick = { onResolve(ConflictResolution.KEEP_BOTH) },
                    modifier = Modifier.testTag("conflict_keep_both_btn")
                ) { Text("同时保留") }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onResolve(ConflictResolution.CANCEL) },
                modifier = Modifier.testTag("conflict_cancel_btn")
            ) { Text("取消") }
        }
    )
}

@Composable
fun EditScheduledScopeDialog(
    workout: ScheduledWorkoutEntity,
    onDismiss: () -> Unit,
    onConfirm: (PlanEditScope, String, Double?, String) -> Unit
) {
    var title by remember { mutableStateOf(workout.title) }
    var distanceText by remember { mutableStateOf(workout.plannedDistanceKm?.toString() ?: "") }
    var notes by remember { mutableStateOf(workout.notes) }
    var scope by remember { mutableStateOf(PlanEditScope.THIS_ONLY) }

    BodyOsFormBottomSheet(
        title = "编辑训练计划",
        subtitle = "历史已完成记录受快照保护，不会被修改",
        onDismiss = onDismiss,
        confirmText = "保存修改",
        confirmEnabled = title.isNotBlank(),
        confirmTestTag = "confirm_edit_scope_btn",
        onConfirm = {
            onConfirm(scope, title.trim(), distanceText.toDoubleOrNull(), notes.trim())
        }
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("训练名称*") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("edit_scope_title_input")
        )
        if (workout.category == WorkoutCategory.RUNNING.name) {
            OutlinedTextField(
                value = distanceText,
                onValueChange = { distanceText = it },
                label = { Text("计划距离 (km)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        BodyOsDropdownField(
            label = "修改生效范围*",
            options = PlanEditScope.entries.toList(),
            selected = scope,
            onSelect = { scope = it },
            labelProvider = { it.labelZh },
            optionTestTag = { "edit_scope_${it.name}" }
        )
        BodyOsCollapsibleSection(
            title = "训练备注",
            summaryBadge = if (notes.isBlank()) "可选" else "已填",
            initiallyExpanded = notes.isNotBlank()
        ) {
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("备注") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun AddAdHocWorkoutDialog(
    dateIso: String,
    strengthTemplates: List<WorkoutTemplateEntity>,
    onDismiss: () -> Unit,
    onAdd: (String, WorkoutCategory, Double?, RunType?, String?, String) -> Unit
) {
    var category by remember { mutableStateOf(WorkoutCategory.RUNNING) }
    var title by remember { mutableStateOf("") }
    var distanceText by remember { mutableStateOf("6.0") }
    var selectedRunType by remember { mutableStateOf(RunType.EASY) }
    var selectedTemplateId by remember { mutableStateOf<String?>(strengthTemplates.firstOrNull()?.id) }
    var notes by remember { mutableStateOf("") }

    BodyOsFormBottomSheet(
        title = "添加临时训练",
        subtitle = dateIso,
        onDismiss = onDismiss,
        confirmText = "添加到当日",
        confirmTestTag = "confirm_adhoc_btn",
        onConfirm = {
            val dist = if (category == WorkoutCategory.RUNNING) distanceText.toDoubleOrNull() else null
            val resolvedTitle = title.ifBlank {
                when (category) {
                    WorkoutCategory.RUNNING -> "${dist ?: 5.0}km ${selectedRunType.labelZh}"
                    WorkoutCategory.STRENGTH -> strengthTemplates.firstOrNull { it.id == selectedTemplateId }?.name ?: "临时力量加练"
                    else -> "临时休息日"
                }
            }
            onAdd(
                resolvedTitle,
                category,
                dist,
                if (category == WorkoutCategory.RUNNING) selectedRunType else null,
                if (category == WorkoutCategory.STRENGTH) selectedTemplateId else null,
                notes.trim()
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
            label = { Text("任务标题（留空按类型生成）") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("adhoc_title_input")
        )
        if (category == WorkoutCategory.RUNNING) {
            BodyOsDropdownField(
                label = "跑步类型",
                options = listOf(RunType.EASY, RunType.LACTATE_THRESHOLD, RunType.RECOVERY, RunType.LONG_SLOW, RunType.INTERVAL),
                selected = selectedRunType,
                onSelect = { selectedRunType = it },
                labelProvider = { it.labelZh }
            )
            OutlinedTextField(
                value = distanceText,
                onValueChange = { distanceText = it },
                label = { Text("计划距离 (km)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        } else if (category == WorkoutCategory.STRENGTH && strengthTemplates.isNotEmpty()) {
            val options = listOf<WorkoutTemplateEntity?>(null) + strengthTemplates
            val current = strengthTemplates.firstOrNull { it.id == selectedTemplateId }
            BodyOsDropdownField(
                label = "关联力量模板（可选）",
                options = options,
                selected = current,
                onSelect = { selectedTemplateId = it?.id },
                labelProvider = { it?.name ?: "不关联模板（自由力量）" }
            )
        }
        BodyOsCollapsibleSection(
            title = "补充备注",
            summaryBadge = if (notes.isBlank()) "可选" else "已填",
            initiallyExpanded = false
        ) {
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("备注") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
