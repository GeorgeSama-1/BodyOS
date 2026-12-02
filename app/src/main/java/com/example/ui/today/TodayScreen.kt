package com.example.ui.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.domain.model.FatigueLevel
import com.example.domain.model.ScheduledWorkoutStatus
import com.example.domain.model.TodayModuleKey
import com.example.domain.model.WorkoutCategory
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCard
import com.example.ui.components.BodyOsIconBadge
import com.example.ui.components.BodyOsMetricStrip
import com.example.ui.components.BodyOsProgressBar
import com.example.ui.components.CalorieRingGauge
import com.example.ui.components.DateNavigatorBar
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.MacroProgressBars
import com.example.ui.components.MetricStripItem
import com.example.ui.components.QuickActionChip
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.SuggestionCard
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import java.util.Locale

@Composable
fun TodayScreen(
    viewModel: TodayViewModel,
    onNavigateToActiveWorkout: (String) -> Unit,
    onNavigateToNutrition: () -> Unit,
    onNavigateToTraining: () -> Unit,
    onNavigateToPlanManager: () -> Unit,
    onNavigateToWeeklyReview: () -> Unit = {},
    onNavigateToAiAssistant: (String?) -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val semantic = BodyOsThemeTokens.semantic
    var showWeightDialog by remember { mutableStateOf(false) }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var showQuickSheet by remember { mutableStateOf(false) }
    var showLayoutDialog by remember { mutableStateOf(false) }
    var showAdHocDialog by remember { mutableStateOf(false) }

    if (state.needsOnboarding) {
        OnboardingInitDialog(
            defaultStartDateIso = state.todayIso,
            isSubmitting = state.isSubmittingOnboarding,
            onConfirmWithPlan = { startDate -> viewModel.confirmOnboarding(true, startDate) },
            onSkipPlan = { viewModel.confirmOnboarding(false, state.todayIso) }
        )
    }

    if (showQuickSheet) {
        GlobalQuickLogSheet(
            dateIso = state.selectedDateIso,
            onDismiss = { showQuickSheet = false },
            onLogWeight = { showWeightDialog = true },
            onLogFood = onNavigateToNutrition,
            onStartStrength = {
                val active = state.activeUnfinishedSession
                if (active != null) onNavigateToActiveWorkout(active.id)
                else viewModel.startFreeStrengthWorkout(onNavigateToActiveWorkout)
            },
            onLogRun = onNavigateToTraining,
            onLogRecovery = { showRecoveryDialog = true },
            onAddAdHoc = { showAdHocDialog = true }
        )
    }

    if (showLayoutDialog) {
        TodayLayoutCustomizerDialog(
            moduleOrder = state.moduleOrder,
            hiddenModules = state.hiddenModules,
            onMove = { key, up -> viewModel.moveTodayModule(key, up) },
            onToggleHidden = { key -> viewModel.toggleTodayModuleHidden(key) },
            onReset = { viewModel.resetTodayLayout() },
            onDismiss = { showLayoutDialog = false }
        )
    }

    if (showAdHocDialog) {
        QuickAdHocWorkoutDialog(
            dateIso = state.selectedDateIso,
            onDismiss = { showAdHocDialog = false },
            onConfirm = { title, cat, dist ->
                viewModel.addQuickAdHocWorkout(title, cat, dist)
                showAdHocDialog = false
            }
        )
    }

    if (showWeightDialog) {
        QuickWeightDialog(
            initialWeight = state.todayMeasurement?.weightKg ?: state.latestMeasurement?.weightKg ?: state.profile?.currentWeightKg ?: 80.0,
            initialWaist = state.todayMeasurement?.waistCm,
            initialRestingHr = state.todayMeasurement?.restingHrBpm ?: state.profile?.restingHrBpm,
            initialSleep = state.todayMeasurement?.sleepHours,
            onDismiss = { showWeightDialog = false },
            onSave = { w, waist, rhr, sleep ->
                viewModel.quickLogWeight(w, waist, rhr, sleep)
                showWeightDialog = false
            }
        )
    }

    if (showRecoveryDialog) {
        QuickRecoveryDialog(
            initialFatigue = state.todayRecovery?.fatigueLevel?.let {
                runCatching { FatigueLevel.valueOf(it) }.getOrDefault(FatigueLevel.GOOD)
            } ?: FatigueLevel.GOOD,
            onDismiss = { showRecoveryDialog = false },
            onSave = { fatigue, sleep, soreness, notes ->
                viewModel.quickLogRecovery(fatigue, sleep, soreness, notes)
                showRecoveryDialog = false
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("today_screen_list"),
            contentPadding = PaddingValues(start = BodyOsSpacing.md, end = BodyOsSpacing.md, top = BodyOsSpacing.sm, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
        ) {
            // Precision Athletic Top Header: Brand + Subtle Live Accent Dot + Utility Medallions
            item {
                val surfaceTokens = BodyOsThemeTokens.surface
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                text = "BodyOS",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Text(
                            text = state.programProgress?.currentPhaseName ?: "个人运动与营养系统",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 15.dp)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            onClick = { onNavigateToAiAssistant("training-adjustment") },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.75.dp, surfaceTokens.borderSpecularTop),
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("today_open_ai_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = "打开 AI 智能助手",
                                    tint = semantic.info,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Surface(
                            onClick = { showLayoutDialog = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.75.dp, surfaceTokens.borderSpecularTop),
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("today_customize_layout_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Tune,
                                    contentDescription = "自定义今日页布局",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        val fatigueEnum = state.todayRecovery?.fatigueLevel?.let {
                            runCatching { FatigueLevel.valueOf(it) }.getOrNull()
                        }
                        StatusPill(
                            text = fatigueEnum?.labelZh ?: "待评估",
                            containerColor = when (fatigueEnum) {
                                FatigueLevel.GOOD -> MaterialTheme.colorScheme.primaryContainer
                                FatigueLevel.NORMAL -> MaterialTheme.colorScheme.secondaryContainer
                                FatigueLevel.FATIGUED -> MaterialTheme.colorScheme.tertiaryContainer
                                FatigueLevel.SEVERE -> MaterialTheme.colorScheme.errorContainer
                                null -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            contentColor = when (fatigueEnum) {
                                FatigueLevel.GOOD -> MaterialTheme.colorScheme.primary
                                FatigueLevel.NORMAL -> semantic.info
                                FatigueLevel.FATIGUED -> semantic.warning
                                FatigueLevel.SEVERE -> MaterialTheme.colorScheme.error
                                null -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .testTag("today_recovery_pill")
                                .clickable { showRecoveryDialog = true }
                        )
                    }
                }
            }

            // Date Navigator Bar
            item {
                DateNavigatorBar(
                    dateIso = state.selectedDateIso,
                    todayIso = state.todayIso,
                    onPrevDay = { viewModel.shiftSelectedDate(-1) },
                    onNextDay = { viewModel.shiftSelectedDate(1) },
                    onJumpToday = { viewModel.jumpToToday() }
                )
            }

            // Unified Status Banner
            state.statusBannerMessage?.let { msg ->
                item {
                    BodyOsBanner(
                        message = msg,
                        tone = BannerTone.SUCCESS,
                        onDismiss = { viewModel.clearBanner() }
                    )
                }
            }

            // Unfinished Workout Recovery Banner (pinned top P0)
            state.activeUnfinishedSession?.let { activeSession ->
                item {
                    BodyOsCard(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        borderColor = MaterialTheme.colorScheme.primary,
                        onClick = { onNavigateToActiveWorkout(activeSession.id) },
                        modifier = Modifier.testTag("resume_active_workout_banner")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "未完成训练 · 点击继续",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${activeSession.title}（${activeSession.dateIso}）",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "恢复未完成训练",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }

            // User-ordered modules
            val visibleModules = state.moduleOrder.filter { it !in state.hiddenModules }
            visibleModules.forEach { moduleKey ->
                when (moduleKey) {
                    TodayModuleKey.SUGGESTION -> {
                        state.pendingSuggestion?.let { sug ->
                            item(key = "mod_suggestion") {
                                SuggestionCard(
                                    suggestion = sug,
                                    onAccept = { viewModel.acceptPendingSuggestion(sug) },
                                    onReject = { viewModel.rejectPendingSuggestion(sug) }
                                )
                            }
                        }
                    }

                    TodayModuleKey.PROGRAM -> {
                        item(key = "mod_program") {
                            ProgramProgressCard(
                                state = state,
                                onNavigateToPlanManager = onNavigateToPlanManager,
                                onNavigateToWeeklyReview = onNavigateToWeeklyReview,
                                onSwitchToMaintenance = { viewModel.switchToMaintenanceAfterCompletion() }
                            )
                        }
                    }

                    TodayModuleKey.NUTRITION -> {
                        item(key = "mod_nutrition") {
                            TodayNutritionCard(state = state, onClick = onNavigateToNutrition)
                        }
                    }

                    TodayModuleKey.QUICK_ACTIONS -> {
                        item(key = "mod_quick") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(BodyOsSpacing.xs)
                            ) {
                                QuickActionChip(
                                    icon = Icons.Default.MonitorWeight,
                                    label = "记体重",
                                    onClick = { showWeightDialog = true },
                                    testTagName = "quick_log_weight_btn",
                                    accentColor = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                QuickActionChip(
                                    icon = Icons.Default.Restaurant,
                                    label = "记饮食",
                                    onClick = onNavigateToNutrition,
                                    testTagName = "quick_log_food_btn",
                                    accentColor = semantic.warning,
                                    modifier = Modifier.weight(1f)
                                )
                                QuickActionChip(
                                    icon = Icons.Default.FitnessCenter,
                                    label = "开训练",
                                    onClick = {
                                        val active = state.activeUnfinishedSession
                                        if (active != null) {
                                            onNavigateToActiveWorkout(active.id)
                                        } else {
                                            val planned = state.todayScheduledWorkouts.firstOrNull {
                                                it.category == WorkoutCategory.STRENGTH.name && it.status == ScheduledWorkoutStatus.PLANNED.name
                                            }
                                            if (planned != null) {
                                                viewModel.startScheduledStrengthWorkout(planned, onNavigateToActiveWorkout)
                                            } else {
                                                viewModel.startFreeStrengthWorkout(onNavigateToActiveWorkout)
                                            }
                                        }
                                    },
                                    testTagName = "quick_start_workout_btn",
                                    accentColor = semantic.info,
                                    modifier = Modifier.weight(1f)
                                )
                                QuickActionChip(
                                    icon = Icons.Default.BatteryChargingFull,
                                    label = "恢复",
                                    onClick = { showRecoveryDialog = true },
                                    testTagName = "quick_recovery_btn",
                                    accentColor = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    TodayModuleKey.WORKOUTS -> {
                        item(key = "mod_workout_header") {
                            SectionHeader(
                                title = if (state.selectedDateIso == state.todayIso) "今日训练" else "${state.selectedDateIso} 训练",
                                subtitle = if (state.todayScheduledWorkouts.isEmpty()) "支持自由力量 / 跑步录入" else "共 ${state.todayScheduledWorkouts.size} 项安排",
                                actionLabel = "完整日程 ›",
                                onActionClick = onNavigateToTraining
                            )
                        }
                        if (state.todayScheduledWorkouts.isEmpty()) {
                            item(key = "mod_workout_empty") {
                                EmptyStateBanner(
                                    icon = Icons.Default.SelfImprovement,
                                    title = "当日暂无预设任务",
                                    description = "点击右下角「+」可快速加练或自由记录力量/跑步。"
                                )
                            }
                        } else {
                            items(state.todayScheduledWorkouts.size, key = { "sw_${state.todayScheduledWorkouts[it].id}" }) { index ->
                                val item = state.todayScheduledWorkouts[index]
                                TodayWorkoutCard(
                                    workout = item,
                                    onStartStrength = { viewModel.startScheduledStrengthWorkout(item, onNavigateToActiveWorkout) },
                                    onGoToTraining = onNavigateToTraining
                                )
                            }
                        }
                    }

                    TodayModuleKey.WEIGHT_TREND, TodayModuleKey.RECOVERY -> {
                        if (moduleKey == TodayModuleKey.RECOVERY || TodayModuleKey.RECOVERY in state.hiddenModules) {
                            item(key = "mod_body_${moduleKey.key}") {
                                BodyRecoverySnapshotCard(state = state, onClick = { showWeightDialog = true })
                            }
                        }
                    }
                }
            }
        }

        // Single Primary Global Quick-Log FAB
        FloatingActionButton(
            onClick = { showQuickSheet = true },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(BodyOsSpacing.md)
                .testTag("today_global_quick_fab")
        ) {
            Icon(Icons.Default.Add, contentDescription = "全局快速记录")
        }
    }
}

@Composable
private fun ProgramProgressCard(
    state: TodayUiState,
    onNavigateToPlanManager: () -> Unit,
    onNavigateToWeeklyReview: () -> Unit,
    onSwitchToMaintenance: () -> Unit
) {
    val progress = state.programProgress
    val semantic = BodyOsThemeTokens.semantic

    BodyOsCard(
        onClick = onNavigateToPlanManager,
        modifier = Modifier.testTag("today_program_card")
    ) {
        if (progress != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(text = progress.currentPhaseName)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (progress.isIndefinite) {
                            "无限期 · 第 ${progress.currentWeekNumber} 周"
                        } else {
                            "第 ${progress.currentWeekNumber}/${progress.totalPlannedWeeks ?: 12} 周 · Day ${progress.currentDayNumber}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusPill(
                        text = "周报",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = semantic.info,
                        modifier = Modifier
                            .testTag("today_weekly_review_chip")
                            .clickable { onNavigateToWeeklyReview() }
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = progress.programName, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = progress.currentPhaseObjective,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (progress.progressFraction != null) {
                Spacer(modifier = Modifier.height(10.dp))
                BodyOsProgressBar(
                    progress = progress.progressFraction,
                    color = MaterialTheme.colorScheme.primary,
                    height = 6.dp
                )
            }
            if (progress.isCompletedTimeframe) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onSwitchToMaintenance, modifier = Modifier.weight(1f)) {
                        Text("进入无限期维持")
                    }
                    OutlinedButton(onClick = onNavigateToPlanManager, modifier = Modifier.weight(1f)) {
                        Text("延长 / 新阶段")
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = "自由记录模式",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = semantic.info
                )
                Text("管理计划 ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("随时记录饮食、力量与跑步", style = MaterialTheme.typography.titleSmall)
            Text(
                "无需绑定固定周期，随时可在“我的”中创建阶段计划。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TodayNutritionCard(state: TodayUiState, onClick: () -> Unit) {
    val target = state.todayTarget
    val targetKcal = target?.targetCaloriesKcal ?: 2700
    val targetP = target?.targetProteinG ?: 170
    val targetC = target?.targetCarbsG ?: 335
    val targetF = target?.targetFatG ?: 75

    BodyOsCard(
        onClick = onClick,
        isHero = true,
        modifier = Modifier.testTag("today_nutrition_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "能量与营养素", style = MaterialTheme.typography.titleMedium)
            StatusPill(text = target?.ruleLabel ?: "全局默认")
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CalorieRingGauge(consumedKcal = state.consumedMacros.caloriesKcal, targetKcal = targetKcal)
            Column(modifier = Modifier.weight(1f)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("已摄入", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "${state.consumedMacros.caloriesKcal.toInt()} / $targetKcal kcal",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                MacroProgressBars(
                    proteinG = state.consumedMacros.proteinG,
                    proteinTargetG = targetP,
                    carbsG = state.consumedMacros.carbsG,
                    carbsTargetG = targetC,
                    fatG = state.consumedMacros.fatG,
                    fatTargetG = targetF
                )
            }
        }
    }
}

@Composable
private fun BodyRecoverySnapshotCard(state: TodayUiState, onClick: () -> Unit) {
    val bm = state.todayMeasurement ?: state.latestMeasurement
    BodyOsCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "身体与恢复", style = MaterialTheme.typography.titleMedium)
            val maText = state.movingAvg7dWeightKg?.let { ma ->
                val deltaStr = state.movingAvg7dDeltaKg?.let { d ->
                    String.format(Locale.US, " (%+.2f)", d)
                } ?: ""
                String.format(Locale.US, "7日均 %.1fkg%s", ma, deltaStr)
            } ?: (bm?.dateIso ?: "尚未记录")
            Text(
                text = maText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        BodyOsMetricStrip(
            items = listOf(
                MetricStripItem("体重", bm?.weightKg?.let { String.format(Locale.US, "%.1f kg", it) } ?: "—"),
                MetricStripItem("腰围", bm?.waistCm?.let { String.format(Locale.US, "%.1f cm", it) } ?: "—"),
                MetricStripItem("静息心率", (bm?.restingHrBpm ?: state.profile?.restingHrBpm)?.let { "$it bpm" } ?: "—"),
                MetricStripItem("睡眠", bm?.sleepHours?.let { String.format(Locale.US, "%.1f h", it) } ?: "—")
            )
        )
    }
}

@Composable
private fun TodayWorkoutCard(
    workout: ScheduledWorkoutEntity,
    onStartStrength: () -> Unit,
    onGoToTraining: () -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    val isStrength = workout.category == WorkoutCategory.STRENGTH.name
    val isRun = workout.category == WorkoutCategory.RUNNING.name
    val isCompleted = workout.status == ScheduledWorkoutStatus.COMPLETED.name

    BodyOsCard(
        borderColor = if (isCompleted) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else null
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                val badgeTint = when {
                    isCompleted -> MaterialTheme.colorScheme.primary
                    isRun -> semantic.info
                    isStrength -> MaterialTheme.colorScheme.primary
                    else -> semantic.warning
                }
                BodyOsIconBadge(
                    icon = when {
                        isCompleted -> Icons.Default.CheckCircle
                        isStrength -> Icons.Default.FitnessCenter
                        isRun -> Icons.AutoMirrored.Filled.DirectionsRun
                        else -> Icons.Default.SelfImprovement
                    },
                    tint = badgeTint,
                    size = 40.dp,
                    iconSize = 20.dp,
                    cornerRadius = 12.dp,
                    contentDescription = workout.title
                )
                Column {
                    Text(
                        text = workout.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    val detail = buildString {
                        if (isRun && workout.plannedDistanceKm != null) {
                            append("计划 ${workout.plannedDistanceKm}km")
                            if (workout.targetHrMin != null && workout.targetHrMax != null) {
                                append(" · 心率 ${workout.targetHrMin}～${workout.targetHrMax}")
                            }
                        } else if (workout.notes.isNotBlank()) {
                            append(workout.notes)
                        } else {
                            append(runCatching { ScheduledWorkoutStatus.valueOf(workout.status).labelZh }.getOrDefault(workout.status))
                        }
                    }
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (isStrength && !isCompleted) {
                FilledTonalButton(
                    onClick = onStartStrength,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("start_scheduled_strength_${workout.id}")
                ) {
                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("开始")
                }
            } else if (isRun && !isCompleted) {
                OutlinedButton(
                    onClick = onGoToTraining,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) { Text("去记录") }
            } else {
                StatusPill(text = runCatching { ScheduledWorkoutStatus.valueOf(workout.status).labelZh }.getOrDefault("已完成"))
            }
        }
    }
}
