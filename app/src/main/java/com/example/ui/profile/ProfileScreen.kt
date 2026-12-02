package com.example.ui.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.local.entity.UserProfileEntity
import com.example.domain.engine.DateUtils
import com.example.domain.model.DistanceUnit
import com.example.domain.model.ProgramStatus
import com.example.domain.model.SuggestionStatus
import com.example.domain.model.ThemeMode
import com.example.domain.model.WeightUnit
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCard
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsDatePickerField
import com.example.ui.components.BodyOsFormBottomSheet
import com.example.ui.components.BodyOsGroupedList
import com.example.ui.components.BodyOsMenuAction
import com.example.ui.components.BodyOsOverflowMenu
import com.example.ui.components.BodyOsSegmentedControl
import com.example.ui.components.BodyOsSettingsRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens

@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onNavigateToDataSync: () -> Unit = {},
    onNavigateToAdaptiveRules: () -> Unit = {},
    onNavigateToAiAssistant: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val semantic = BodyOsThemeTokens.semantic

    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showBodyMetricDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showRevisionsDialog by remember { mutableStateOf(false) }
    var showSwitchPhaseDialog by remember { mutableStateOf(false) }
    var showAdvancedSettingsDialog by remember { mutableStateOf(false) }
    var pendingExportContent by remember { mutableStateOf<String?>(null) }

    val saveDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val content = pendingExportContent
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
            }
        }
        pendingExportContent = null
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val content = pendingExportContent
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
            }
        }
        pendingExportContent = null
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                viewModel.requestBackupPreview(raw)
            }
        }
    }

    state.pendingBackupRestore?.let { pending ->
        BackupPreviewDialog(
            pending = pending,
            onDismiss = { viewModel.dismissBackupPreview() },
            onConfirm = { overwrite -> viewModel.confirmBackupRestore(overwrite) }
        )
    }

    if (showAdvancedSettingsDialog) {
        AdvancedSettingsDialog(
            settings = state.settings,
            rule = state.adjustmentRule,
            onDismiss = { showAdvancedSettingsDialog = false },
            onSave = { weekStart, weightStep, secWeight, minFloor, cooldown ->
                viewModel.updateAdvancedSettings(weekStart, weightStep, secWeight, minFloor, cooldown)
                showAdvancedSettingsDialog = false
            }
        )
    }

    if (showEditProfileDialog && state.profile != null) {
        EditProfileDialog(
            profile = state.profile!!,
            onDismiss = { showEditProfileDialog = false },
            onSave = { updated ->
                viewModel.updateProfile(updated)
                showEditProfileDialog = false
            }
        )
    }

    if (showBodyMetricDialog) {
        DetailedBodyMetricDialog(
            defaultDateIso = DateUtils.todayIso(),
            onDismiss = { showBodyMetricDialog = false },
            onSave = { d, w, waist, neck, chest, hip, thigh, bf, useNavy, rhr, sleep, steps, photoUri, notes ->
                viewModel.logDetailedMeasurement(d, w, waist, neck, chest, hip, thigh, bf, useNavy, rhr, sleep, steps, photoUri, notes)
                showBodyMetricDialog = false
            }
        )
    }

    if (showRestoreDialog) {
        var jsonInput by remember { mutableStateOf("") }
        BodyOsFormBottomSheet(
            title = "从 JSON 恢复数据",
            subtitle = "自动校验架构版本并跳过重复项，不损坏已有数据",
            onDismiss = { showRestoreDialog = false },
            confirmText = "校验并预览",
            confirmEnabled = jsonInput.isNotBlank(),
            onConfirm = {
                if (jsonInput.isNotBlank()) {
                    viewModel.requestBackupPreview(jsonInput)
                    showRestoreDialog = false
                }
            }
        ) {
            FilledTonalButton(
                onClick = {
                    showRestoreDialog = false
                    openBackupLauncher.launch(arrayOf("application/json", "text/plain"))
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("选择本地 JSON 备份文件")
            }
            OutlinedTextField(
                value = jsonInput,
                onValueChange = { jsonInput = it },
                label = { Text("或粘贴完整 JSON 内容") },
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showRevisionsDialog) {
        AlertDialog(
            onDismissRequest = { showRevisionsDialog = false },
            title = { Text("计划修改历史") },
            text = {
                LazyColumn(modifier = Modifier.height(300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(state.revisions, key = { it.id }) { rev ->
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp)
                            ) {
                                Text("${rev.actionType} · ${rev.effectiveDateIso}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(rev.summary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showRevisionsDialog = false }) { Text("关闭") } }
        )
    }

    if (showSwitchPhaseDialog) {
        TransitionPhaseDialog(
            onDismiss = { showSwitchPhaseDialog = false },
            onConfirm = { phaseType, name, weeks, kcal, p, c, f ->
                viewModel.transitionToNewPhase(phaseType, name, weeks, kcal, p, c, f)
                showSwitchPhaseDialog = false
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("profile_screen_list"),
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        // Header
        item {
            Column {
                Text("我的与系统设置", style = MaterialTheme.typography.headlineSmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                    Text("本地优先离线存储 · 个人数据默认不出设备", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        state.message?.let { msg ->
            item {
                BodyOsBanner(
                    message = msg,
                    tone = BannerTone.SUCCESS,
                    onDismiss = { viewModel.clearMessage() }
                )
            }
        }

        // Section 1: Athlete Profile Hero Card + Collapsible Baselines
        item {
            val p = state.profile
            val displayName = p?.displayName?.ifBlank { "BodyOS 用户" } ?: "BodyOS 用户"
            val initialChar = displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "B"
            BodyOsCard(isHero = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                                            semantic.info.copy(alpha = 0.16f)
                                        )
                                    )
                                )
                                .border(
                                    1.dp,
                                    Brush.verticalGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                        )
                                    ),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = initialChar,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${p?.gender ?: "男性"} · ${p?.age ?: 30}岁 · ${p?.heightCm?.toInt() ?: 178}cm · ${p?.currentWeightKg ?: 80.0}kg",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = { showEditProfileDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("edit_profile_btn")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("编辑")
                    }
                }
                if (!p?.currentGoalSummary.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "目标：${p?.currentGoalSummary}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                BodyOsCollapsibleSection(
                    title = "运动能力与心率基准",
                    summaryBadge = "VO2 ${p?.vo2Max ?: "--"} · LTHR ${p?.lactateThresholdHrBpm ?: "--"}",
                    initiallyExpanded = false
                ) {
                    Text(
                        "BMR ${p?.estimatedBmrKcal ?: 1768} kcal · VO2 Max ${p?.vo2Max ?: "--"} · 跑步评分 ${p?.runningScore ?: "--"} · 乳酸阈 ${p?.lactateThresholdPaceSecPerKm?.let { DateUtils.formatPace(it) } ?: "--"} (${p?.lactateThresholdHrBpm ?: "--"} bpm)",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.info
                    )
                    Text(
                        "静息心率 ${p?.restingHrBpm ?: "--"} · 最大心率 ${p?.measuredMaxHrBpm ?: "--"} · 半马 PB ${p?.halfMarathonPbSec?.let { DateUtils.formatDuration(it) } ?: "--"} · 腰围 ${p?.initialWaistCm?.toString() ?: "未知"} / 体脂 ${p?.initialBodyFatPct?.toString() ?: "未知"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Section 2: Automation, Rules & Optional AI Hub (Clean Grouped Settings Rows)
        item {
            SectionHeader("智能工具与数据中心")
        }
        item {
            BodyOsGroupedList {
                BodyOsSettingsRow(
                    title = "数据同步与多源导入",
                    subtitle = "二进制 FIT / TCX / GPX / CSV 预览导入与 Health Connect 同步",
                    leadingIcon = Icons.Default.Sync,
                    leadingTint = semantic.info,
                    onClick = onNavigateToDataSync,
                    modifier = Modifier.testTag("profile_open_data_sync_btn")
                )
                BodyOsSettingsRow(
                    title = "自适应规则引擎与模拟器",
                    subtitle = "可视化编排训练负荷规则与多维状态推演",
                    leadingIcon = Icons.Default.Tune,
                    leadingTint = MaterialTheme.colorScheme.primary,
                    onClick = onNavigateToAdaptiveRules,
                    modifier = Modifier.testTag("profile_open_adaptive_rules_btn")
                )
                BodyOsSettingsRow(
                    title = "AI 智能助手",
                    subtitle = "基于本地真实数据的可选深度分析与周复盘解读",
                    leadingIcon = Icons.Default.AutoAwesome,
                    leadingTint = semantic.warning,
                    trailingBadge = "可选",
                    onClick = onNavigateToAiAssistant,
                    showBottomDivider = false,
                    modifier = Modifier.testTag("profile_open_ai_btn")
                )
            }
        }

        // Section 3: Long-Term Program Manager (1 Primary CTA + Secondary + Overflow Menu)
        item {
            val active = state.activeProgram
            BodyOsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("长期计划引擎", style = MaterialTheme.typography.titleMedium)
                        if (active != null) {
                            Text(
                                text = active.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (active != null) {
                        BodyOsOverflowMenu(
                            actions = listOf(
                                BodyOsMenuAction("查看修改历史", Icons.Default.History, onClick = { showRevisionsDialog = true }),
                                BodyOsMenuAction("暂停当前计划", Icons.Default.Pause, onClick = { viewModel.setProgramStatus(active.id, ProgramStatus.PAUSED) }),
                                BodyOsMenuAction("复制为新计划", Icons.Default.ContentCopy, onClick = { viewModel.duplicateProgram(active.id) }),
                                BodyOsMenuAction("存为复用模板", Icons.Default.Save, onClick = { viewModel.saveProgramAsTemplate(active.id) })
                            )
                        )
                    } else {
                        TextButton(onClick = { showRevisionsDialog = true }) {
                            Text("历史")
                        }
                    }
                }

                if (active != null) {
                    Text(
                        text = if (active.isIndefinite) {
                            "起始日 ${active.startDateIso} · 无限期循环"
                        } else {
                            "${active.startDateIso} ～ ${active.endDateIso ?: "--"} · 共 ${active.plannedWeeks ?: 12} 周"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (!active.isIndefinite) {
                            Button(
                                onClick = { viewModel.extendActiveProgram(12) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("extend_program_12w_btn")
                            ) { Text("延长 +12周") }
                        }
                        OutlinedButton(
                            onClick = { showSwitchPhaseDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("switch_indefinite_btn")
                        ) { Text("切换阶段") }
                    }
                    if (state.activePhases.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        BodyOsCollapsibleSection(
                            title = "阶段排期与减量周管理",
                            summaryBadge = "${state.activePhases.size} 阶段",
                            initiallyExpanded = false
                        ) {
                            state.activePhases.forEach { ph ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${ph.name}（W${ph.startWeek}${ph.endWeek?.let { "～W$it" } ?: "+"}）" + if (ph.isCanceled) " [已取消]" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (ph.isDeload) {
                                        TextButton(
                                            onClick = { viewModel.adjustDeloadWeek(ph, ph.startWeek + 1, false) },
                                            contentPadding = PaddingValues(horizontal = 6.dp)
                                        ) { Text("延后", style = MaterialTheme.typography.labelSmall) }
                                        TextButton(
                                            onClick = { viewModel.adjustDeloadWeek(ph, null, !ph.isCanceled) },
                                            contentPadding = PaddingValues(horizontal = 6.dp)
                                        ) { Text(if (ph.isCanceled) "恢复" else "取消", style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("当前为自由记录模式，可随时新建周期或进入无限期维持。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.createNew12WeekProgram() }, modifier = Modifier.weight(1f)) { Text("新建12周减脂") }
                        OutlinedButton(onClick = { showSwitchPhaseDialog = true }, modifier = Modifier.weight(1f)) { Text("开无限期维持") }
                    }
                }
            }
        }

        // Section 4: Body Measurements & Backup/Export
        item {
            BodyOsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("身体围度与形体照", style = MaterialTheme.typography.titleMedium)
                        Text("照片仅保存在本地设备，绝不上传", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(
                        onClick = { showBodyMetricDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("log_detailed_body_metric_btn")
                    ) { Text("记录围度") }
                }
                val latestPhoto = state.recentMeasurements.firstOrNull { !it.localPhotoUri.isNullOrBlank() }
                if (latestPhoto != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AsyncImage(
                            model = latestPhoto.localPhotoUri,
                            contentDescription = "本地体态记录照片",
                            modifier = Modifier.size(52.dp)
                        )
                        Text("最近本地照片 · ${latestPhoto.dateIso}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            BodyOsCard {
                SectionHeader("离线备份与数据导出", subtitle = "完整 JSON 重装恢复与 CSV 表格分析")
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = {
                            viewModel.generateBackupJson { json ->
                                pendingExportContent = json
                                saveDocLauncher.launch("bodyos_backup_${DateUtils.todayIso()}.json")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_json_btn")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("导出 JSON")
                    }
                    OutlinedButton(
                        onClick = { showRestoreDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("restore_json_btn")
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("恢复 JSON")
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                BodyOsCollapsibleSection(
                    title = "分模块 CSV 导出（训练 / 饮食 / 体测）",
                    summaryBadge = "3 项",
                    initiallyExpanded = false
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                viewModel.generateCsv("training") { csv ->
                                    pendingExportContent = csv
                                    saveCsvLauncher.launch("bodyos_training_${DateUtils.todayIso()}.csv")
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("训练 CSV", maxLines = 1) }
                        OutlinedButton(
                            onClick = {
                                viewModel.generateCsv("nutrition") { csv ->
                                    pendingExportContent = csv
                                    saveCsvLauncher.launch("bodyos_nutrition_${DateUtils.todayIso()}.csv")
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("饮食 CSV", maxLines = 1) }
                        OutlinedButton(
                            onClick = {
                                viewModel.generateCsv("body") { csv ->
                                    pendingExportContent = csv
                                    saveCsvLauncher.launch("bodyos_body_${DateUtils.todayIso()}.csv")
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("体测 CSV", maxLines = 1) }
                    }
                }
                state.lastExportPreview?.let { preview ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("已生成 ${state.lastExportKind}（${preview.length} 字符）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        TextButton(onClick = { clipboard.setText(AnnotatedString(preview)) }) { Text("复制文本") }
                    }
                }
            }
        }

        // Section 5: Appearance, Units & Advanced Parameters (SegmentedControls!)
        item {
            val currentTheme = runCatching { ThemeMode.valueOf(state.settings.themeMode) }.getOrDefault(ThemeMode.DARK)
            val currentWeightUnit = runCatching { WeightUnit.valueOf(state.settings.weightUnit) }.getOrDefault(WeightUnit.KG)
            val currentDistUnit = runCatching { DistanceUnit.valueOf(state.settings.distanceUnit) }.getOrDefault(DistanceUnit.KM)

            BodyOsCard {
                Text("外观与偏好设置", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))
                Text("主题外观", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(4.dp))
                BodyOsSegmentedControl(
                    options = ThemeMode.entries.toList(),
                    selected = currentTheme,
                    onSelect = { viewModel.setThemeMode(it) },
                    labelProvider = { it.labelZh }
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("重量单位", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(4.dp))
                        BodyOsSegmentedControl(
                            options = WeightUnit.entries.toList(),
                            selected = currentWeightUnit,
                            onSelect = { viewModel.setWeightUnit(it) },
                            labelProvider = { it.symbol }
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("距离单位", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(4.dp))
                        BodyOsSegmentedControl(
                            options = DistanceUnit.entries.toList(),
                            selected = currentDistUnit,
                            onSelect = { viewModel.setDistanceUnit(it) },
                            labelProvider = { it.symbol }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("力量训练前提示状态评估", style = MaterialTheme.typography.bodySmall)
                    Switch(
                        checked = state.settings.adaptivePromptBeforeWorkout,
                        onCheckedChange = { viewModel.setAdaptivePromptEnabled(it) }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showAdvancedSettingsDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_advanced_settings_btn")
                ) {
                    Text("高级分析与动态规则阈值（周起始 / 步长 / 保护下限）")
                }
            }
        }

        // Section 6: Suggestion History (Collapsible P1/P2 — zero nested cards)
        if (state.suggestionHistory.isNotEmpty()) {
            item {
                BodyOsCard {
                    BodyOsCollapsibleSection(
                        title = "动态建议决策历史",
                        subtitle = "支持撤销已采纳的建议并恢复原目标",
                        summaryBadge = "${state.suggestionHistory.size} 条",
                        initiallyExpanded = false,
                        showTopDivider = false
                    ) {
                        state.suggestionHistory.forEachIndexed { idx, sug ->
                            if (idx > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                            }
                            val st = runCatching { SuggestionStatus.valueOf(sug.status) }.getOrDefault(SuggestionStatus.PENDING)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${sug.generatedDateIso} · ${sug.triggerCondition}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                    StatusPill(text = st.labelZh)
                                }
                                Text(
                                    "${sug.currentValueKcal} → ${sug.suggestedValueKcal} kcal（生效日 ${sug.effectiveDateIso}）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.info
                                )
                                if (st == SuggestionStatus.ACCEPTED || st == SuggestionStatus.ACCEPTED_MODIFIED) {
                                    TextButton(
                                        onClick = { viewModel.revokeSuggestion(sug) },
                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                    ) { Text("撤销采纳并恢复原目标") }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun EditProfileDialog(
    profile: UserProfileEntity,
    onDismiss: () -> Unit,
    onSave: (UserProfileEntity) -> Unit
) {
    var name by remember { mutableStateOf(profile.displayName) }
    var age by remember { mutableStateOf(profile.age.toString()) }
    var height by remember { mutableStateOf(profile.heightCm.toString()) }
    var weight by remember { mutableStateOf(profile.currentWeightKg.toString()) }
    var waist by remember { mutableStateOf(profile.initialWaistCm?.toString() ?: "") }
    var neck by remember { mutableStateOf(profile.initialNeckCm?.toString() ?: "") }
    var bodyFat by remember { mutableStateOf(profile.initialBodyFatPct?.toString() ?: "") }
    var bmr by remember { mutableStateOf(profile.estimatedBmrKcal.toString()) }
    var vo2 by remember { mutableStateOf(profile.vo2Max?.toString() ?: "") }
    var rhr by remember { mutableStateOf(profile.restingHrBpm?.toString() ?: "") }
    var maxHr by remember { mutableStateOf(profile.measuredMaxHrBpm?.toString() ?: "") }
    var lthr by remember { mutableStateOf(profile.lactateThresholdHrBpm?.toString() ?: "") }
    var goalSummary by remember { mutableStateOf(profile.currentGoalSummary) }
    var injuries by remember { mutableStateOf(profile.recentInjuries) }

    BodyOsFormBottomSheet(
        title = "编辑个人档案",
        subtitle = "未知指标请保持留空（存储为 null），切勿填 0",
        onDismiss = onDismiss,
        confirmText = "保存档案",
        onConfirm = {
            onSave(
                profile.copy(
                    displayName = name.ifBlank { profile.displayName },
                    age = age.toIntOrNull() ?: profile.age,
                    heightCm = height.toDoubleOrNull() ?: profile.heightCm,
                    currentWeightKg = weight.toDoubleOrNull() ?: profile.currentWeightKg,
                    initialWaistCm = waist.toDoubleOrNull(),
                    initialNeckCm = neck.toDoubleOrNull(),
                    initialBodyFatPct = bodyFat.toDoubleOrNull(),
                    estimatedBmrKcal = bmr.toIntOrNull() ?: profile.estimatedBmrKcal,
                    vo2Max = vo2.toDoubleOrNull(),
                    restingHrBpm = rhr.toIntOrNull(),
                    lactateThresholdHrBpm = lthr.toIntOrNull(),
                    measuredMaxHrBpm = maxHr.toIntOrNull(),
                    currentGoalSummary = goalSummary,
                    recentInjuries = injuries,
                    dataSource = "USER_MANUAL"
                )
            )
        }
    ) {
        // P0: Basic Identity & Goal (2-column spacious layout)
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("昵称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = age, onValueChange = { age = it }, label = { Text("年龄") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = height, onValueChange = { height = it }, label = { Text("身高 (cm)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
        }
        OutlinedTextField(value = weight, onValueChange = { weight = it }, label = { Text("当前体重 (kg)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = goalSummary, onValueChange = { goalSummary = it }, label = { Text("当前阶段目标描述") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        // P1: Circumferences & Body Fat
        BodyOsCollapsibleSection(
            title = "初始围度与体脂（未知留空）",
            summaryBadge = listOfNotNull(
                waist.toDoubleOrNull()?.let { "腰 ${it}cm" },
                bodyFat.toDoubleOrNull()?.let { "体脂 ${it}%" }
            ).joinToString(" · ").ifBlank { "可选" },
            initiallyExpanded = false
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = waist, onValueChange = { waist = it }, label = { Text("腰围 (cm)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = neck, onValueChange = { neck = it }, label = { Text("颈围 (cm)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            }
            OutlinedTextField(value = bodyFat, onValueChange = { bodyFat = it }, label = { Text("体脂率 (%)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
        }

        // P1: Athletic & Heart-Rate Baselines
        BodyOsCollapsibleSection(
            title = "跑步体能与心率基准 (BMR / VO2 / HR)",
            summaryBadge = "VO2 ${vo2.ifBlank { "--" }} · RHR ${rhr.ifBlank { "--" }}",
            initiallyExpanded = false
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = bmr, onValueChange = { bmr = it }, label = { Text("BMR (kcal)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = vo2, onValueChange = { vo2 = it }, label = { Text("VO2 Max") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = rhr, onValueChange = { rhr = it }, label = { Text("静息心率") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = lthr, onValueChange = { lthr = it }, label = { Text("乳酸阈心率") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
            }
            OutlinedTextField(value = maxHr, onValueChange = { maxHr = it }, label = { Text("实测最大心率") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = injuries, onValueChange = { injuries = it }, label = { Text("近期伤病与注意事项") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun DetailedBodyMetricDialog(
    defaultDateIso: String,
    onDismiss: () -> Unit,
    onSave: (String, Double?, Double?, Double?, Double?, Double?, Double?, Double?, Boolean, Int?, Double?, Int?, String?, String) -> Unit
) {
    var dateIso by remember { mutableStateOf(defaultDateIso) }
    var weight by remember { mutableStateOf("") }
    var waist by remember { mutableStateOf("") }
    var neck by remember { mutableStateOf("") }
    var chest by remember { mutableStateOf("") }
    var hip by remember { mutableStateOf("") }
    var thigh by remember { mutableStateOf("") }
    var manualBf by remember { mutableStateOf("") }
    var useNavyEstimate by remember { mutableStateOf(true) }
    var rhr by remember { mutableStateOf("") }
    var sleep by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf("") }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) photoUri = uri.toString()
    }

    BodyOsFormBottomSheet(
        title = "记录身体围度与指标",
        subtitle = "只填本次测量项即可，未测项自动留空",
        onDismiss = onDismiss,
        confirmText = "保存记录",
        onConfirm = {
            onSave(
                dateIso, weight.toDoubleOrNull(), waist.toDoubleOrNull(), neck.toDoubleOrNull(),
                chest.toDoubleOrNull(), hip.toDoubleOrNull(), thigh.toDoubleOrNull(),
                manualBf.toDoubleOrNull(), useNavyEstimate, rhr.toIntOrNull(), sleep.toDoubleOrNull(),
                steps.toIntOrNull(), photoUri, notes.trim()
            )
        }
    ) {
        // P0: Date Picker + Core Weight & Waist
        BodyOsDatePickerField(
            label = "测量日期",
            dateIso = dateIso,
            onDateChange = { dateIso = it }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = weight, onValueChange = { weight = it }, label = { Text("体重 (kg)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = waist, onValueChange = { waist = it }, label = { Text("腰围 (cm)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
        }

        // P1: Additional Circumferences
        BodyOsCollapsibleSection(
            title = "其他身体围度（颈 / 胸 / 臀 / 大腿）",
            summaryBadge = "可选",
            initiallyExpanded = false
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = neck, onValueChange = { neck = it }, label = { Text("颈围 (cm)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = chest, onValueChange = { chest = it }, label = { Text("胸围 (cm)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = hip, onValueChange = { hip = it }, label = { Text("臀围 (cm)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = thigh, onValueChange = { thigh = it }, label = { Text("大腿围 (cm)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            }
        }

        // P1: Body Fat, Recovery & Local Photo
        BodyOsCollapsibleSection(
            title = "体脂、恢复指标与本地照片",
            summaryBadge = if (photoUri != null) "已选照片" else "可选",
            initiallyExpanded = false
        ) {
            OutlinedTextField(value = manualBf, onValueChange = { manualBf = it }, label = { Text("实测体脂率 (%)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("无实测时按围度粗略估算体脂", style = MaterialTheme.typography.bodySmall)
                Switch(checked = useNavyEstimate, onCheckedChange = { useNavyEstimate = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = rhr, onValueChange = { rhr = it }, label = { Text("静息心率") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = sleep, onValueChange = { sleep = it }, label = { Text("睡眠 (h)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            }
            OutlinedTextField(value = steps, onValueChange = { steps = it }, label = { Text("日步数") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedButton(
                onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (photoUri == null) "选择本地体态照片（不上传）" else "已选择本地照片 ✓")
            }
            OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("备注") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }
}
