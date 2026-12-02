package com.example.ui.training

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.ExerciseEntity
import com.example.data.local.entity.WorkoutSetEntity
import com.example.domain.engine.AdaptiveTrainingEngine
import com.example.domain.engine.DateUtils
import com.example.domain.model.FatigueLevel
import com.example.domain.model.SessionStatus
import com.example.domain.model.WeightMeasureType
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCard
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsFormBottomSheet
import com.example.ui.components.BodyOsMenuAction
import com.example.ui.components.BodyOsOverflowMenu
import com.example.ui.components.BodyOsSegmentedControl
import com.example.ui.components.LargeMetricStepper
import com.example.ui.components.StatusPill
import com.example.ui.theme.BodyOsRadius
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import com.example.ui.theme.MetricCompactStyle
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveWorkoutScreen(
    viewModel: ActiveWorkoutViewModel,
    onNavigateBack: () -> Unit
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val sets by viewModel.sets.collectAsStateWithLifecycle()
    val exercises by viewModel.allExercises.collectAsStateWithLifecycle()
    val previewRec by viewModel.previewRecommendation.collectAsStateWithLifecycle()
    val interSetSuggestion by viewModel.interSetSuggestion.collectAsStateWithLifecycle()
    val historyMap by viewModel.exerciseHistoryMap.collectAsStateWithLifecycle()
    val weightStepKg by viewModel.weightIncrementKg.collectAsStateWithLifecycle()
    val restEndEpochMs by viewModel.restTimerEndEpochMs.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val semantic = BodyOsThemeTokens.semantic

    var showAdaptiveDialog by remember { mutableStateOf(false) }
    var showAddExerciseDialog by remember { mutableStateOf(false) }
    var replaceTargetExerciseId by remember { mutableStateOf<String?>(null) }
    var showFinishDialog by remember { mutableStateOf(false) }

    // Persisted rest countdown driven by DataStore restTimerEndEpochMs (survives background/re-entry)
    var restRemainingSec by remember { mutableIntStateOf(0) }
    LaunchedEffect(restEndEpochMs) {
        while (true) {
            val end = restEndEpochMs
            if (end == null) {
                restRemainingSec = 0
                break
            }
            val rem = ((end - System.currentTimeMillis()) / 1000L).toInt()
            if (rem <= 0) {
                restRemainingSec = 0
                viewModel.skipRestTimer()
                break
            }
            restRemainingSec = rem
            delay(500L)
        }
    }

    BackHandler { onNavigateBack() }

    if (showAdaptiveDialog) {
        AdaptiveCheckDialog(
            previewRec = previewRec,
            onRequestPreview = { f, e, sl, sor, rhr, ran, disc ->
                viewModel.computeAdaptivePreview(f, e, sl, sor, rhr, ran, disc)
            },
            onConfirmApply = { rec, e, sl, sor, rhr, ran, discText ->
                viewModel.confirmAdaptiveAdjustment(rec, e, sl, sor, rhr, ran, discText)
                showAdaptiveDialog = false
            },
            onDismiss = { showAdaptiveDialog = false }
        )
    }

    if (showAddExerciseDialog) {
        ExercisePickerDialog(
            title = "添加动作到本次训练",
            exercises = exercises,
            onSelect = { ex ->
                viewModel.addSet(ex)
                showAddExerciseDialog = false
            },
            onDismiss = { showAddExerciseDialog = false }
        )
    }

    replaceTargetExerciseId?.let { oldId ->
        ExercisePickerDialog(
            title = "临时替换动作",
            exercises = exercises,
            onSelect = { ex ->
                viewModel.replaceExercise(oldId, ex)
                replaceTargetExerciseId = null
            },
            onDismiss = { replaceTargetExerciseId = null }
        )
    }

    if (showFinishDialog) {
        val evaluation = AdaptiveTrainingEngine.evaluateSession(
            sets = sets,
            fatigueLevel = session?.fatigueLevel?.let { runCatching { FatigueLevel.valueOf(it) }.getOrNull() },
            hadAdaptiveAdjustment = !session?.adaptiveStrategyApplied.isNullOrBlank()
        )
        var finalNotes by remember { mutableStateOf(session?.notes ?: "") }
        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
            title = { Text("完成本次训练 · ${evaluation.qualityLabel}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(text = "完成标签：${evaluation.completionTag.labelZh}")
                    Text(evaluation.coachingNote, style = MaterialTheme.typography.bodySmall)
                    evaluation.bestEstimated1RmKg?.let {
                        Text(
                            String.format(Locale.US, "最佳估算 1RM：%.1f kg · 有效正式组：%d 组", it, evaluation.effectiveWorkingSets),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedTextField(
                        value = finalNotes,
                        onValueChange = { finalNotes = it },
                        label = { Text("训练总结备注（可选）") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.finishWorkout(finalNotes) {
                            showFinishDialog = false
                            onNavigateBack()
                        }
                    },
                    modifier = Modifier.testTag("confirm_finish_workout_btn")
                ) {
                    Text("保存并结束")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFinishDialog = false }) { Text("继续训练") }
            }
        )
    }

    val isPaused = session?.status == SessionStatus.PAUSED.name
    val groupedOrdered = remember(sets) {
        sets.groupBy { it.exerciseId }
            .entries
            .sortedBy { it.value.minOf { s -> s.exerciseOrder } }
            .map { it.key to it.value.sortedBy { s -> s.setOrder } }
    }
    val exerciseLookup = remember(exercises) { exercises.associateBy { it.id } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(session?.title ?: "力量训练记录", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (isPaused) "已暂停 · 进度已自动保存" else "进行中 · 退出后可随时恢复",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isPaused) semantic.warning else MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.togglePause() }, modifier = Modifier.testTag("pause_resume_workout_btn")) {
                        Icon(if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = "暂停或恢复")
                    }
                    Button(
                        onClick = { showFinishDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 8.dp).testTag("finish_workout_btn")
                    ) {
                        Text("完成")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(BodyOsSpacing.md),
            verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
        ) {
            message?.let { msg ->
                item {
                    BodyOsBanner(
                        message = msg,
                        tone = BannerTone.INFO,
                        onDismiss = { viewModel.clearMessage() }
                    )
                }
            }

            // Inter-set dynamic suggestion banner (RIR / RPE / discomfort)
            interSetSuggestion?.let { (_, sug) ->
                item {
                    val accent = if (sug.shouldStopExercise) semantic.danger else semantic.warning
                    BodyOsCard(
                        containerColor = accent.copy(alpha = 0.12f),
                        borderColor = accent.copy(alpha = 0.7f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = accent)
                            Text(sug.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(sug.message, style = MaterialTheme.typography.bodySmall)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.applyInterSetSuggestion() },
                                modifier = Modifier.testTag("apply_interset_suggestion_btn")
                            ) {
                                Text(if (sug.shouldStopExercise) "跳过剩余组" else "应用到后续组")
                            }
                            TextButton(onClick = { viewModel.dismissInterSetSuggestion() }) {
                                Text("忽略")
                            }
                        }
                    }
                }
            }

            // Adaptive Readiness, Segmented Weight Step, and Persisted Rest Timer Card
            item {
                BodyOsCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("自适应状态评估", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = session?.adaptiveStrategyApplied ?: "按当日精力/疲劳微调负荷（不覆盖原计划）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                viewModel.computeAdaptivePreview(FatigueLevel.GOOD, 4, 7.5, 2, 47, false, false)
                                showAdaptiveDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("open_adaptive_check_btn")
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("调整")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    // Weight Increment Segmented Control
                    Text("加减重步长", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(4.dp))
                    val stepOptions = listOf(1.25, 2.5, 5.0)
                    val selectedStep = stepOptions.minByOrNull { kotlin.math.abs(it - weightStepKg) } ?: 2.5
                    BodyOsSegmentedControl(
                        options = stepOptions,
                        selected = selectedStep,
                        onSelect = { viewModel.setWeightIncrementKg(it) },
                        labelProvider = { "${it}kg" },
                        optionTestTag = { "weight_step_$it" }
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    // Persisted Rest Timer Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Timer, contentDescription = "休息计时器", tint = semantic.info, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (restRemainingSec > 0) "组间休息 ${DateUtils.formatDuration(restRemainingSec)}" else "组间休息倒计时",
                                style = MetricCompactStyle,
                                color = if (restRemainingSec > 0) semantic.info else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (restRemainingSec > 0) {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                TextButton(onClick = { viewModel.adjustRestTimer(-15) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                    Text("-15s", style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(onClick = { viewModel.adjustRestTimer(15) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                    Text("+15s", style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(onClick = { viewModel.skipRestTimer() }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                    Text("跳过", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(60, 90, 120, 180).forEach { sec ->
                            FilterChip(
                                selected = restRemainingSec in (sec - 5)..sec,
                                onClick = { viewModel.startRestTimer(sec) },
                                label = { Text("${sec}s", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            // Exercise Groups with History/PR & Clean Overflow Menu
            groupedOrdered.forEachIndexed { groupIdx, (exerciseId, exSets) ->
                item(key = "ex_group_$exerciseId") {
                    val exEntity = exerciseLookup[exerciseId]
                    val first = exSets.first()
                    val measureLabel = runCatching {
                        WeightMeasureType.valueOf(first.weightMeasureTypeSnapshot).labelZh
                    }.getOrDefault("总重")
                    val hist = historyMap[exerciseId]

                    val overflowActions = buildList {
                        if (groupIdx > 0) {
                            add(
                                BodyOsMenuAction(
                                    label = "上移该动作",
                                    icon = Icons.Default.KeyboardArrowUp,
                                    onClick = { viewModel.reorderExercise(exerciseId, moveUp = true) }
                                )
                            )
                        }
                        if (groupIdx < groupedOrdered.lastIndex) {
                            add(
                                BodyOsMenuAction(
                                    label = "下移该动作",
                                    icon = Icons.Default.KeyboardArrowDown,
                                    onClick = { viewModel.reorderExercise(exerciseId, moveUp = false) }
                                )
                            )
                        }
                        add(
                            BodyOsMenuAction(
                                label = "临时替换动作",
                                icon = Icons.Default.SwapHoriz,
                                onClick = { replaceTargetExerciseId = exerciseId }
                            )
                        )
                        add(
                            BodyOsMenuAction(
                                label = "报告关节/肌肉不适",
                                icon = Icons.Default.WarningAmber,
                                isDestructive = true,
                                onClick = { viewModel.reportExerciseDiscomfort(exerciseId, first) }
                            )
                        )
                    }

                    BodyOsCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(first.exerciseNameSnapshot, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "$measureLabel · 计划 ${first.plannedWeightKg?.let { "${it}kg" } ?: "待确认"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (hist?.lastSessionText != null || hist?.bestEstimated1RmKg != null) {
                                    val parts = buildList {
                                        hist.lastSessionText?.let { add("上次：$it") }
                                        hist.bestEstimated1RmKg?.let {
                                            add(String.format(Locale.US, "历史1RM %.1fkg", it))
                                        }
                                    }
                                    Text(
                                        text = parts.joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.info
                                    )
                                }
                            }
                            BodyOsOverflowMenu(
                                actions = overflowActions,
                                contentDescription = "动作更多操作"
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))

                        exSets.forEach { set ->
                            WorkoutSetRow(
                                set = set,
                                weightStepKg = weightStepKg,
                                onUpdate = { updated ->
                                    viewModel.updateSet(updated, wasCompletedBefore = set.isCompleted)
                                },
                                onAutoFillLast = { viewModel.autoFillLastWeight(set) },
                                onDelete = { viewModel.deleteSet(set.id) }
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    val entity = exEntity ?: ExerciseEntity(
                                        id = exerciseId,
                                        nameZh = first.exerciseNameSnapshot,
                                        category = "自定义",
                                        primaryMuscle = "综合",
                                        equipmentType = "器械",
                                        weightMeasureType = first.weightMeasureTypeSnapshot
                                    )
                                    viewModel.addSet(entity, null)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("加一组")
                            }
                            OutlinedButton(
                                onClick = {
                                    val entity = exEntity ?: ExerciseEntity(
                                        id = exerciseId,
                                        nameZh = first.exerciseNameSnapshot,
                                        category = "自定义",
                                        primaryMuscle = "综合",
                                        equipmentType = "器械",
                                        weightMeasureType = first.weightMeasureTypeSnapshot
                                    )
                                    viewModel.addSet(entity, exSets.lastOrNull())
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("复制上组")
                            }
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { showAddExerciseDialog = true },
                    modifier = Modifier.fillMaxWidth().testTag("add_exercise_to_session_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("向本次训练添加动作")
                }
            }

            item {
                TextButton(
                    onClick = { viewModel.discardWorkout(onNavigateBack) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("放弃本次训练", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun WorkoutSetRow(
    set: WorkoutSetEntity,
    weightStepKg: Double,
    onUpdate: (WorkoutSetEntity) -> Unit,
    onAutoFillLast: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    val curWeight = set.actualWeightKg ?: 0.0
    val curReps = set.actualReps ?: 0

    Surface(
        color = if (set.isCompleted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(BodyOsRadius.sm),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(
                        text = if (set.isWarmup) "热身 #${set.setOrder}" else "正式 #${set.setOrder}",
                        containerColor = if (set.isWarmup) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surface,
                        contentColor = if (set.isWarmup) semantic.warning else MaterialTheme.colorScheme.onSurface
                    )
                    if (set.notes.isNotBlank()) {
                        Text(set.notes, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (set.isSkipped) {
                        StatusPill(text = "已跳过", containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.error)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { onUpdate(set.copy(isWarmup = !set.isWarmup, isWorkingSet = set.isWarmup)) },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Text(if (set.isWarmup) "转正式" else "转热身", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = onAutoFillLast, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text("上次重量", style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "删除该组", modifier = Modifier.size(18.dp))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LargeMetricStepper(
                    label = "重量(±${weightStepKg}kg)",
                    valueText = if (set.actualWeightKg == null) "--" else String.format(Locale.US, "%.2f", curWeight).trimEnd('0').trimEnd('.'),
                    onDecrement = { onUpdate(set.copy(actualWeightKg = (curWeight - weightStepKg).coerceAtLeast(0.0))) },
                    onIncrement = { onUpdate(set.copy(actualWeightKg = curWeight + weightStepKg)) },
                    decTag = "set_weight_dec_${set.id}",
                    incTag = "set_weight_inc_${set.id}",
                    modifier = Modifier.weight(1.1f)
                )
                LargeMetricStepper(
                    label = "次数",
                    valueText = "$curReps",
                    onDecrement = { onUpdate(set.copy(actualReps = (curReps - 1).coerceAtLeast(0))) },
                    onIncrement = { onUpdate(set.copy(actualReps = curReps + 1)) },
                    decTag = "set_reps_dec_${set.id}",
                    incTag = "set_reps_inc_${set.id}",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = set.rir != null,
                        onClick = {
                            val nextRir = when (set.rir) {
                                null -> 2.0
                                2.0 -> 1.0
                                1.0 -> 0.0
                                0.0 -> 4.0
                                else -> null
                            }
                            onUpdate(set.copy(rir = nextRir))
                        },
                        label = { Text(set.rir?.let { "RIR ${it.toInt()}" } ?: "RIR(可选)", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = set.rpe != null,
                        onClick = {
                            val nextRpe = when (set.rpe) {
                                null -> 8.0
                                8.0 -> 9.0
                                9.0 -> 10.0
                                10.0 -> 7.0
                                else -> null
                            }
                            onUpdate(set.copy(rpe = nextRpe))
                        },
                        label = { Text(set.rpe?.let { "RPE ${it.toInt()}" } ?: "RPE(可选)", style = MaterialTheme.typography.labelSmall) }
                    )
                }
                Button(
                    onClick = { onUpdate(set.copy(isCompleted = !set.isCompleted, isSkipped = false)) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (set.isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        contentColor = if (set.isCompleted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("complete_set_btn_${set.id}")
                ) {
                    Icon(Icons.Default.Check, contentDescription = "完成该组", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (set.isCompleted) "已完成" else "完成此组")
                }
            }
        }
    }
}

@Composable
private fun AdaptiveCheckDialog(
    previewRec: com.example.domain.model.AdaptiveRecommendation?,
    onRequestPreview: (FatigueLevel, Int?, Double?, Int?, Int?, Boolean, Boolean) -> Unit,
    onConfirmApply: (com.example.domain.model.AdaptiveRecommendation, Int?, Double?, Int?, Int?, Boolean, String) -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    var selectedFatigue by remember { mutableStateOf(FatigueLevel.GOOD) }
    var sleepText by remember { mutableStateOf("7.5") }
    var rhrText by remember { mutableStateOf("47") }
    var ranToday by remember { mutableStateOf(false) }
    var discomfort by remember { mutableStateOf("") }

    fun triggerPreview(level: FatigueLevel = selectedFatigue, ran: Boolean = ranToday, disc: String = discomfort) {
        onRequestPreview(level, null, sleepText.toDoubleOrNull(), null, rhrText.toIntOrNull(), ran, disc.isNotBlank())
    }

    BodyOsFormBottomSheet(
        title = "训前状态与自适应负荷建议",
        subtitle = "仅微调本次训练重量与组数，绝不覆盖长期模板",
        confirmText = "确认应用建议",
        dismissText = "保持原计划",
        confirmTestTag = "confirm_apply_adaptive_btn",
        onDismiss = onDismiss,
        onConfirm = {
            val rec = previewRec ?: AdaptiveTrainingEngine.recommend(selectedFatigue)
            onConfirmApply(rec, null, sleepText.toDoubleOrNull(), null, rhrText.toIntOrNull(), ranToday, discomfort)
        }
    ) {
        Text("当日主观疲劳等级", style = MaterialTheme.typography.labelLarge)
        BodyOsSegmentedControl(
            options = FatigueLevel.entries,
            selected = selectedFatigue,
            onSelect = { level ->
                selectedFatigue = level
                triggerPreview(level = level)
            },
            labelProvider = { it.labelZh },
            optionTestTag = { "adaptive_level_${it.name}" }
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = ranToday,
                onCheckedChange = {
                    ranToday = it
                    triggerPreview(ran = it)
                }
            )
            Text("今天已经跑过步（纳入下肢/整体疲劳）", style = MaterialTheme.typography.bodySmall)
        }

        // P1: Optional physiological & discomfort fields collapsed for quick gym-floor usage
        BodyOsCollapsibleSection(
            title = "补充睡眠、静息心率与疼痛反馈",
            summaryBadge = if (discomfort.isNotBlank()) "含不适反馈" else "睡眠 ${sleepText}h · RHR $rhrText",
            initiallyExpanded = false
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)) {
                OutlinedTextField(
                    value = sleepText,
                    onValueChange = { sleepText = it },
                    label = { Text("睡眠 (h)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = rhrText,
                    onValueChange = { rhrText = it },
                    label = { Text("静息心率 (bpm)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = discomfort,
                onValueChange = {
                    discomfort = it
                    triggerPreview(disc = it)
                },
                label = { Text("关节/肌肉疼痛或不适（可选）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        previewRec?.let { rec ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(BodyOsRadius.md),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(rec.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text(rec.rationale, style = MaterialTheme.typography.bodySmall)
                    rec.benchPressPlan.forEach { bp ->
                        Text(
                            "· ${bp.label}：${bp.weightKg ?: "--"}kg × ${bp.sets}组 × ${bp.repsMin}～${bp.repsMax}次",
                            style = MaterialTheme.typography.labelMedium,
                            color = semantic.info
                        )
                    }
                    rec.recoveryWarning?.let { warn ->
                        Text(warn, style = MaterialTheme.typography.labelSmall, color = semantic.warning)
                    }
                }
            }
        }
    }
}

/**
 * Searchable Exercise Picker BottomSheet (follows UI/UX Guideline: Large Lists -> Searchable Picker).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExercisePickerDialog(
    title: String,
    exercises: List<ExerciseEntity>,
    onSelect: (ExerciseEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val filtered = remember(exercises, query) {
        val q = query.trim().lowercase()
        if (q.isBlank()) exercises
        else exercises.filter {
            it.nameZh.lowercase().contains(q) ||
                it.primaryMuscle.lowercase().contains(q) ||
                it.equipmentType.lowercase().contains(q) ||
                it.category.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = BodyOsRadius.sheet, topEnd = BodyOsRadius.sheet),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = BodyOsSpacing.md)
                .padding(bottom = BodyOsSpacing.md),
            verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "关闭")
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索动作名、肌群或器械（共 ${exercises.size} 个）") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (query.isNotBlank()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "清空搜索")
                        }
                    }
                } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
            ) {
                items(filtered, key = { it.id }) { ex ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(ex) }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ex.nameZh, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                            Text(
                                "${ex.primaryMuscle} · ${ex.equipmentType}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text("选择", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}
