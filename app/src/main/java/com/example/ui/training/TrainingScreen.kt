package com.example.ui.training

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.domain.engine.DateUtils
import com.example.domain.engine.HeartRateZoneCalculator
import com.example.domain.model.HrZoneModel
import com.example.domain.model.RunType
import com.example.domain.model.ScheduledWorkoutStatus
import com.example.domain.model.WeightMeasureType
import com.example.domain.model.WorkoutCategory
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCard
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsDropdownField
import com.example.ui.components.BodyOsFormBottomSheet
import com.example.ui.components.BodyOsGroupedList
import com.example.ui.components.BodyOsMenuAction
import com.example.ui.components.BodyOsMetricStrip
import com.example.ui.components.BodyOsOverflowMenu
import com.example.ui.components.BodyOsSegmentedControl
import com.example.ui.components.BodyOsSettingsRow
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.MetricStripItem
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import java.util.Locale

@Composable
fun TrainingScreen(
    viewModel: TrainingViewModel,
    onNavigateToActiveWorkout: (String) -> Unit,
    onNavigateToRunningDetail: (String) -> Unit = {},
    onNavigateToDataSync: () -> Unit = {},
    onNavigateToAdaptiveRules: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var showRunDialog by remember { mutableStateOf(false) }
    var runPrefillWorkout by remember { mutableStateOf<ScheduledWorkoutEntity?>(null) }
    var showCustomExerciseDialog by remember { mutableStateOf(false) }
    var showAddAdHocDialog by remember { mutableStateOf(false) }
    var editScopeWorkout by remember { mutableStateOf<ScheduledWorkoutEntity?>(null) }
    var exerciseQuery by remember { mutableStateOf("") }

    state.pendingMoveConflict?.let { conflictReq ->
        MoveConflictDialog(
            request = conflictReq,
            onResolve = { viewModel.resolveMoveConflict(it) }
        )
    }

    editScopeWorkout?.let { sw ->
        EditScheduledScopeDialog(
            workout = sw,
            onDismiss = { editScopeWorkout = null },
            onConfirm = { scope, newTitle, newDist, newNotes ->
                viewModel.editWorkoutWithScope(sw.id, scope, newTitle, newDist, newNotes)
                editScopeWorkout = null
            }
        )
    }

    if (showAddAdHocDialog) {
        AddAdHocWorkoutDialog(
            dateIso = state.selectedDateIso,
            strengthTemplates = state.workoutTemplates.filter { it.category == WorkoutCategory.STRENGTH.name },
            onDismiss = { showAddAdHocDialog = false },
            onAdd = { title, cat, dist, runType, tplId, notes ->
                viewModel.addAdHocWorkout(state.selectedDateIso, title, cat, dist, runType, tplId, notes)
                showAddAdHocDialog = false
            }
        )
    }

    if (showRunDialog) {
        RunningLogDialog(
            defaultDateIso = state.selectedDateIso,
            prefillScheduled = runPrefillWorkout,
            onDismiss = {
                showRunDialog = false
                runPrefillWorkout = null
            },
            onSave = { date, title, rt, customRt, dist, min, sec, avgHr, maxHr, cad, elev, rpe, isPb, pbCat, notes, swId ->
                viewModel.logRun(date, title, rt, customRt, dist, min, sec, avgHr, maxHr, cad, elev, rpe, isPb, pbCat, notes, swId)
                showRunDialog = false
                runPrefillWorkout = null
            }
        )
    }

    if (showCustomExerciseDialog) {
        AddCustomExerciseDialog(
            onDismiss = { showCustomExerciseDialog = false },
            onSave = { zh, en, cat, muscle, equip, measure, notes ->
                viewModel.createCustomExercise(zh, en, cat, muscle, equip, measure, notes)
                showCustomExerciseDialog = false
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            divider = { HorizontalDivider(color = BodyOsThemeTokens.surface.dividerHairline) }
        ) {
            listOf("日程与模板", "跑步与心率", "动作库", "历史与PB").forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label, maxLines = 1) },
                    modifier = Modifier.testTag("training_tab_$idx")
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
            0 -> ScheduleAndTemplatesTab(
                state = state,
                viewModel = viewModel,
                onStartStrength = onNavigateToActiveWorkout,
                onOpenRunLog = { sw ->
                    runPrefillWorkout = sw
                    showRunDialog = true
                },
                onOpenAddAdHoc = { showAddAdHocDialog = true },
                onEditScope = { sw -> editScopeWorkout = sw }
            )
            1 -> RunningAndHrTab(
                state = state,
                viewModel = viewModel,
                onOpenRunLog = {
                    runPrefillWorkout = null
                    showRunDialog = true
                },
                onImportWatchFile = onNavigateToDataSync,
                onOpenAdaptiveRules = onNavigateToAdaptiveRules
            )
            2 -> ExerciseLibraryTab(
                state = state,
                query = exerciseQuery,
                onQueryChange = { exerciseQuery = it },
                onAddExercise = { showCustomExerciseDialog = true }
            )
            3 -> HistoryAndPbTab(
                state = state,
                onOpenRunningDetail = onNavigateToRunningDetail
            )
        }
    }
}

@Composable
private fun ScheduleAndTemplatesTab(
    state: TrainingUiState,
    viewModel: TrainingViewModel,
    onStartStrength: (String) -> Unit,
    onOpenRunLog: (ScheduledWorkoutEntity?) -> Unit,
    onOpenAddAdHoc: () -> Unit,
    onEditScope: (ScheduledWorkoutEntity) -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        state.activeSession?.let { active ->
            item {
                BodyOsCard(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    borderColor = MaterialTheme.colorScheme.primary,
                    onClick = { onStartStrength(active.id) }
                ) {
                    Text("进行中的力量训练 · 点击继续", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text("${active.title} (${active.dateIso})", style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        // Calendar Card with Segmented Control for Day / Week / Month
        item {
            BodyOsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BodyOsSegmentedControl(
                        options = CalendarViewMode.entries.toList(),
                        selected = state.calendarMode,
                        onSelect = { viewModel.setCalendarMode(it) },
                        labelProvider = { it.labelZh },
                        optionTestTag = { "calendar_mode_${it.name}" },
                        modifier = Modifier.weight(1f)
                    )
                    if (state.selectedDateIso != DateUtils.todayIso()) {
                        TextButton(onClick = { viewModel.jumpToToday() }) {
                            Text("今天", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        when (state.calendarMode) {
                            CalendarViewMode.DAY -> viewModel.shiftDate(-1)
                            CalendarViewMode.WEEK -> viewModel.shiftWeek(-1)
                            CalendarViewMode.MONTH -> viewModel.shiftMonth(-1)
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "上一周期")
                    }
                    Text(
                        text = if (state.calendarMode == CalendarViewMode.MONTH) {
                            "${state.selectedDateIso.substring(0, 7)}（已选 ${state.selectedDateIso.takeLast(2)}日）"
                        } else {
                            "${state.selectedDateIso} (${DateUtils.dayOfWeekLabelZh(DateUtils.dayOfWeekIso(state.selectedDateIso))})"
                        },
                        style = MaterialTheme.typography.titleSmall
                    )
                    IconButton(onClick = {
                        when (state.calendarMode) {
                            CalendarViewMode.DAY -> viewModel.shiftDate(1)
                            CalendarViewMode.WEEK -> viewModel.shiftWeek(1)
                            CalendarViewMode.MONTH -> viewModel.shiftMonth(1)
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "下一周期")
                    }
                }

                when (state.calendarMode) {
                    CalendarViewMode.DAY -> {
                        Text(
                            text = "单日聚焦：下方展示 ${state.selectedDateIso} 的计划与临时训练。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    CalendarViewMode.WEEK -> {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            state.weekDates.forEach { d ->
                                val selected = d == state.selectedDateIso
                                val hasWorkout = state.weekScheduled.any {
                                    it.scheduledDateIso == d && it.category != WorkoutCategory.REST.name
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { viewModel.selectDate(d) }
                                        .testTag("calendar_day_$d"),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = DateUtils.dayOfWeekLabelZh(DateUtils.dayOfWeekIso(d)).replace("周", ""),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = d.takeLast(2),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (hasWorkout) "●" else "·",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                    CalendarViewMode.MONTH -> {
                        Spacer(modifier = Modifier.height(4.dp))
                        val currentMonthPrefix = state.selectedDateIso.substring(0, 7)
                        Row(modifier = Modifier.fillMaxWidth()) {
                            listOf("一", "二", "三", "四", "五", "六", "日").forEach { lbl ->
                                Text(
                                    text = lbl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        state.monthGridDates.chunked(7).forEach { weekRow ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                weekRow.forEach { d ->
                                    val selected = d == state.selectedDateIso
                                    val inMonth = d.startsWith(currentMonthPrefix)
                                    val dayItems = state.monthScheduled.filter {
                                        it.scheduledDateIso == d && it.category != WorkoutCategory.REST.name
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { viewModel.selectDate(d) },
                                        color = if (selected) MaterialTheme.colorScheme.primary
                                        else if (inMonth) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                        else MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = d.takeLast(2),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = when {
                                                    selected -> MaterialTheme.colorScheme.onPrimary
                                                    inMonth -> MaterialTheme.colorScheme.onSurface
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                                }
                                            )
                                            Text(
                                                text = when {
                                                    dayItems.size >= 2 -> "●●"
                                                    dayItems.size == 1 -> "●"
                                                    else -> " "
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) MaterialTheme.colorScheme.onPrimary else semantic.info
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val tomorrow = DateUtils.plusDays(state.selectedDateIso, 1)
                            viewModel.swapDays(state.selectedDateIso, tomorrow)
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("swap_with_tomorrow_btn")
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("与次日交换", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenAddAdHoc,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_adhoc_workout_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("临时加练", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = { viewModel.startStrengthFromTemplate(null, onStartStrength) },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("start_free_strength_btn")
                    ) {
                        Text("自由力量", maxLines = 1)
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "当日训练安排",
                subtitle = "支持调期冲突检测与 5 级生效范围编辑"
            )
        }

        if (state.scheduledForSelectedDate.isEmpty()) {
            item {
                EmptyStateBanner(
                    icon = Icons.Default.CalendarMonth,
                    title = "当日暂无计划任务",
                    description = "可点击「临时加练」添加任务，或从下方力量模板快速开始。"
                )
            }
        } else {
            items(state.scheduledForSelectedDate, key = { it.id }) { sw ->
                ScheduledItemCard(
                    workout = sw,
                    onStartStrength = { viewModel.startStrengthFromScheduled(sw, onStartStrength) },
                    onLogRun = { onOpenRunLog(sw) },
                    onMoveTomorrow = { viewModel.requestMoveWorkout(sw, DateUtils.plusDays(sw.scheduledDateIso, 1)) },
                    onEditScope = { onEditScope(sw) },
                    onSkip = { viewModel.updateWorkoutStatus(sw.id, ScheduledWorkoutStatus.SKIPPED) },
                    onMakeUp = { viewModel.updateWorkoutStatus(sw.id, ScheduledWorkoutStatus.MADE_UP) }
                )
            }
        }

        val strengthTemplates = state.workoutTemplates.filter { it.category == WorkoutCategory.STRENGTH.name }
        if (strengthTemplates.isNotEmpty()) {
            item {
                SectionHeader(title = "力量训练模板", subtitle = "随时独立发起，不绑定固定周期")
            }
            item {
                BodyOsGroupedList {
                    strengthTemplates.forEachIndexed { idx, tpl ->
                        BodyOsSettingsRow(
                            title = tpl.name,
                            subtitle = tpl.description,
                            leadingIcon = Icons.Default.Bolt,
                            leadingTint = MaterialTheme.colorScheme.primary,
                            onClick = { viewModel.startStrengthFromTemplate(tpl, onStartStrength) },
                            showBottomDivider = idx < strengthTemplates.lastIndex
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduledItemCard(
    workout: ScheduledWorkoutEntity,
    onStartStrength: () -> Unit,
    onLogRun: () -> Unit,
    onMoveTomorrow: () -> Unit,
    onEditScope: () -> Unit,
    onSkip: () -> Unit,
    onMakeUp: () -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    val isStrength = workout.category == WorkoutCategory.STRENGTH.name
    val isRun = workout.category == WorkoutCategory.RUNNING.name
    val statusEnum = runCatching { ScheduledWorkoutStatus.valueOf(workout.status) }.getOrDefault(ScheduledWorkoutStatus.PLANNED)

    BodyOsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (isRun) Icons.AutoMirrored.Filled.DirectionsRun else Icons.Default.FitnessCenter,
                    contentDescription = null,
                    tint = if (isRun) semantic.info else MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(workout.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (isRun && workout.plannedDistanceKm != null) {
                        Text(
                            "目标 ${workout.plannedDistanceKm}km · 心率 ${workout.targetHrMin ?: "--"}～${workout.targetHrMax ?: "--"} bpm",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (workout.notes.isNotBlank()) {
                        Text(workout.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                StatusPill(text = statusEnum.labelZh)
                if (statusEnum != ScheduledWorkoutStatus.COMPLETED) {
                    IconButton(
                        onClick = onEditScope,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("edit_scope_btn_${workout.id}")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "编辑训练计划范围", modifier = Modifier.size(18.dp))
                    }
                }
                if (workout.category != WorkoutCategory.REST.name && (statusEnum == ScheduledWorkoutStatus.SKIPPED || statusEnum == ScheduledWorkoutStatus.PLANNED)) {
                    val menuItems = buildList {
                        if (statusEnum == ScheduledWorkoutStatus.SKIPPED) {
                            add(BodyOsMenuAction("标记为已补做", onClick = onMakeUp))
                        } else if (statusEnum == ScheduledWorkoutStatus.PLANNED) {
                            add(BodyOsMenuAction("跳过本次安排", onClick = onSkip))
                        }
                    }
                    if (menuItems.isNotEmpty()) {
                        BodyOsOverflowMenu(actions = menuItems)
                    }
                }
            }
        }
        if (isStrength || isRun || workout.category != WorkoutCategory.REST.name) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (isStrength) {
                    Button(onClick = onStartStrength, modifier = Modifier.weight(1.3f)) { Text("开始力量") }
                } else if (isRun) {
                    Button(onClick = onLogRun, modifier = Modifier.weight(1.3f)) { Text("记录跑步") }
                }
                if (workout.category != WorkoutCategory.REST.name) {
                    OutlinedButton(
                        onClick = onMoveTomorrow,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("move_tomorrow_${workout.id}")
                    ) {
                        Text("移至次日", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun RunningAndHrTab(
    state: TrainingUiState,
    viewModel: TrainingViewModel,
    onOpenRunLog: () -> Unit,
    onImportWatchFile: () -> Unit,
    onOpenAdaptiveRules: () -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        // Unified Running Volume KPI Strip
        item {
            BodyOsCard {
                BodyOsMetricStrip(
                    items = listOf(
                        MetricStripItem("近7天跑量", String.format(Locale.US, "%.1f km", state.weeklyRunMileageKm), semantic.info),
                        MetricStripItem("近30天跑量", String.format(Locale.US, "%.1f km", state.monthlyRunMileageKm), MaterialTheme.colorScheme.primary),
                        MetricStripItem("近一年跑量", String.format(Locale.US, "%.0f km", state.yearlyRunMileageKm), semantic.warning)
                    )
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onOpenRunLog,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_run_log_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.DirectionsRun, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("手动记跑", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onImportWatchFile,
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("import_watch_file_btn")
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("导入与同步", maxLines = 1)
                    }
                }
            }
        }

        // Clean Entry Row to Adaptive Rules Engine
        item {
            BodyOsGroupedList {
                BodyOsSettingsRow(
                    title = "自适应训练规则与模拟器",
                    subtitle = "自定义疲劳 / 跑步负荷 / 睡眠联动规则并实时预演",
                    leadingIcon = Icons.Default.Tune,
                    leadingTint = MaterialTheme.colorScheme.primary,
                    onClick = onOpenAdaptiveRules,
                    showBottomDivider = false,
                    modifier = Modifier.testTag("open_adaptive_rules_from_training_btn")
                )
            }
        }

        // Heart-Rate Zone Model Card (Dropdown instead of 4 wide chips)
        item {
            BodyOsCard {
                Text("心率区间模型", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(8.dp))
                BodyOsDropdownField(
                    label = "当前区间算法（独立保存，互不覆盖）",
                    options = HrZoneModel.entries.toList(),
                    selected = state.activeHrModel,
                    onSelect = { viewModel.selectHrZoneModel(it) },
                    labelProvider = { it.labelZh }
                )
                Spacer(modifier = Modifier.height(10.dp))
                val activeConfig = state.hrZoneConfigs.firstOrNull { it.modelType == state.activeHrModel.name }
                if (activeConfig != null) {
                    HeartRateZoneCalculator.toBands(activeConfig).forEachIndexed { idx, band ->
                        if (idx > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${band.nameZh} · ${band.purposeZh}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Text(
                                "${band.minBpm}～${band.maxBpm} bpm",
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.info
                            )
                        }
                    }
                }

                // P1 Reference Pace Table tucked cleanly into Collapsible Section
                Spacer(modifier = Modifier.height(4.dp))
                BodyOsCollapsibleSection(
                    title = "建议配速与心率参考表",
                    summaryBadge = "${HeartRateZoneCalculator.defaultPaceReferences.size} 课型",
                    initiallyExpanded = false
                ) {
                    HeartRateZoneCalculator.defaultPaceReferences.forEach { ref ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(ref.runType.labelZh, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text(ref.paceRangeText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(ref.hrRangeText, style = MaterialTheme.typography.labelMedium, color = semantic.info)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExerciseLibraryTab(
    state: TrainingUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onAddExercise: () -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    val filtered = remember(state.exercises, query) {
        if (query.isBlank()) state.exercises
        else state.exercises.filter {
            it.nameZh.contains(query, true) || it.nameEn.contains(query, true) || it.primaryMuscle.contains(query, true)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("搜索动作 / 肌群") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = onAddExercise, modifier = Modifier.testTag("add_custom_exercise_btn")) {
                    Icon(Icons.Default.Add, contentDescription = "新增动作")
                }
            }
        }
        items(filtered, key = { it.id }) { ex ->
            val measureLabel = runCatching { WeightMeasureType.valueOf(ex.weightMeasureType).labelZh }.getOrDefault(ex.weightMeasureType)
            BodyOsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ex.nameZh, style = MaterialTheme.typography.titleSmall)
                        if (ex.nameEn.isNotBlank()) {
                            Text(ex.nameEn, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    StatusPill(text = measureLabel)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${ex.category} · 主练 ${ex.primaryMuscle} · ${ex.equipmentType}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "历史基准：${ex.baselineSummary ?: "待实测记录"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (ex.baselineSummary != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (ex.userNotes.isNotBlank()) {
                    Text("备注：${ex.userNotes}", style = MaterialTheme.typography.labelSmall, color = semantic.warning)
                }
            }
        }
    }
}

@Composable
private fun HistoryAndPbTab(
    state: TrainingUiState,
    onOpenRunningDetail: (String) -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        if (state.personalBestRuns.isNotEmpty()) {
            item { SectionHeader("个人最佳 (PB)", subtitle = "历史突破记录") }
            item {
                BodyOsGroupedList {
                    state.personalBestRuns.forEachIndexed { idx, pb ->
                        BodyOsSettingsRow(
                            title = "${pb.pbCategory ?: "PB"} · ${pb.distanceKm} km",
                            subtitle = "${pb.dateIso} · ${DateUtils.formatDuration(pb.durationSec)} · 配速 ${DateUtils.formatPace(pb.avgPaceSecPerKm)}",
                            leadingIcon = Icons.Default.EmojiEvents,
                            leadingTint = semantic.warning,
                            onClick = { onOpenRunningDetail(pb.id) },
                            showBottomDivider = idx < state.personalBestRuns.lastIndex
                        )
                    }
                }
            }
        }

        item { SectionHeader("近期跑步记录", subtitle = "共 ${state.recentRuns.size} 次 · 点击查看分段与曲线") }
        if (state.recentRuns.isEmpty()) {
            item { EmptyStateBanner(Icons.AutoMirrored.Filled.DirectionsRun, "暂无跑步记录", "在「跑步与心率」页手动录入或批量导入手表记录。") }
        } else {
            item {
                BodyOsGroupedList {
                    state.recentRuns.forEachIndexed { idx, r ->
                        val typeLabel = runCatching { RunType.valueOf(r.runType).labelZh }.getOrDefault(r.runType)
                        BodyOsSettingsRow(
                            title = "${r.title} ($typeLabel)",
                            subtitle = "${r.dateIso} · ${r.distanceKm}km · ${DateUtils.formatPace(r.avgPaceSecPerKm)}" +
                                (r.avgHrBpm?.let { " · HR ${it}" } ?: ""),
                            leadingIcon = Icons.AutoMirrored.Filled.DirectionsRun,
                            leadingTint = semantic.info,
                            onClick = { onOpenRunningDetail(r.id) },
                            showBottomDivider = idx < state.recentRuns.lastIndex,
                            modifier = Modifier.testTag("run_history_card_${r.id}")
                        )
                    }
                }
            }
        }

        item { SectionHeader("近期力量训练", subtitle = "共 ${state.recentStrengthSessions.size} 次已完成") }
        if (state.recentStrengthSessions.isEmpty()) {
            item { EmptyStateBanner(Icons.Default.FitnessCenter, "暂无力量训练历史", "完成力量训练后会在此展示记录与评估。") }
        } else {
            item {
                BodyOsGroupedList {
                    state.recentStrengthSessions.forEachIndexed { idx, s ->
                        BodyOsSettingsRow(
                            title = s.title,
                            subtitle = "${s.dateIso} · 时长 ${DateUtils.formatDuration(s.durationSec)}" +
                                (s.adaptiveStrategyApplied?.let { " · $it" } ?: ""),
                            leadingIcon = Icons.Default.FitnessCenter,
                            leadingTint = MaterialTheme.colorScheme.primary,
                            showChevron = false,
                            onClick = {},
                            showBottomDivider = idx < state.recentStrengthSessions.lastIndex
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddCustomExerciseDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, WeightMeasureType, String) -> Unit
) {
    var nameZh by remember { mutableStateOf("") }
    var nameEn by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("推类") }
    var muscle by remember { mutableStateOf("") }
    var equipment by remember { mutableStateOf("哑铃") }
    var measureType by remember { mutableStateOf(WeightMeasureType.DUMBBELL_SINGLE) }
    var notes by remember { mutableStateOf("") }

    BodyOsFormBottomSheet(
        title = "新建自定义动作",
        subtitle = "保存后即可在训练计划与力量记录中使用",
        onDismiss = onDismiss,
        confirmText = "添加动作",
        confirmEnabled = nameZh.isNotBlank(),
        onConfirm = {
            if (nameZh.isNotBlank()) {
                onSave(nameZh.trim(), nameEn.trim(), category, muscle.trim(), equipment, measureType, notes.trim())
            }
        }
    ) {
        OutlinedTextField(
            value = nameZh,
            onValueChange = { nameZh = it },
            label = { Text("动作中文名*") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = muscle,
                onValueChange = { muscle = it },
                label = { Text("主要肌群") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = equipment,
                onValueChange = { equipment = it },
                label = { Text("器械") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        BodyOsDropdownField(
            label = "重量计量方式*",
            options = WeightMeasureType.entries.toList(),
            selected = measureType,
            onSelect = { measureType = it },
            labelProvider = { it.labelZh }
        )
        BodyOsCollapsibleSection(
            title = "分类、英文名与动作备注",
            summaryBadge = "可选",
            initiallyExpanded = false
        ) {
            BodyOsDropdownField(
                label = "动作分类",
                options = listOf("推类", "拉类", "下肢", "核心", "有氧/功能性"),
                selected = category,
                onSelect = { category = it },
                labelProvider = { it }
            )
            OutlinedTextField(
                value = nameEn,
                onValueChange = { nameEn = it },
                label = { Text("英文名（可选）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("动作要点/备注") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
