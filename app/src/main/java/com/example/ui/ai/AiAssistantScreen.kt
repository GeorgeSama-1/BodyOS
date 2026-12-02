package com.example.ui.ai

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.AiMemoryEntity
import com.example.data.local.entity.AiPrivacyConfigEntity
import com.example.data.local.entity.AiProviderConfigEntity
import com.example.data.local.entity.AiRunTraceEntity
import com.example.data.local.entity.AiSuggestionProposalEntity
import com.example.domain.agent.runtime.ProposalEditOverrides
import com.example.domain.agent.runtime.SkillRegistry
import com.example.domain.engine.DateUtils
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCard
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsDatePickerField
import com.example.ui.components.BodyOsFormBottomSheet
import com.example.ui.components.BodyOsGroupedList
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
    viewModel: AiAssistantViewModel,
    initialSkillId: String? = null,
    onNavigateBack: () -> Unit
) {
    BackHandler(onBack = onNavigateBack)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    var inputText by remember { mutableStateOf("") }
    var editProposalTarget by remember { mutableStateOf<AiSuggestionProposalEntity?>(null) }

    LaunchedEffect(initialSkillId) {
        val skill = SkillRegistry.getSkillById(initialSkillId)
        if (skill != null && inputText.isBlank()) {
            inputText = skill.shortPrompt
        }
    }

    editProposalTarget?.let { prop ->
        var kcalOverride by remember(prop.id) { mutableStateOf("") }
        var targetDateIso by remember(prop.id) { mutableStateOf(DateUtils.todayIso()) }
        var noteOverride by remember(prop.id) { mutableStateOf("") }
        BodyOsFormBottomSheet(
            title = "微调后采纳提案",
            subtitle = prop.title,
            confirmText = "确认采纳",
            onDismiss = { editProposalTarget = null },
            onConfirm = {
                val ov = ProposalEditOverrides(
                    suggestedKcal = kcalOverride.toIntOrNull(),
                    targetDateIso = if (prop.proposalType == "SCHEDULE_ADJUSTMENT") targetDateIso else null,
                    note = noteOverride.takeIf { it.isNotBlank() }
                )
                viewModel.approveProposal(prop.id, ov)
                editProposalTarget = null
            }
        ) {
            Text(prop.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (prop.proposalType == "NUTRITION_ADJUSTMENT") {
                OutlinedTextField(
                    value = kcalOverride,
                    onValueChange = { kcalOverride = it },
                    label = { Text("自定义目标热量 (kcal)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            } else if (prop.proposalType == "SCHEDULE_ADJUSTMENT") {
                BodyOsDatePickerField(
                    label = "目标调整日期",
                    dateIso = targetDateIso,
                    onDateChange = { targetDateIso = it }
                )
            }
            OutlinedTextField(
                value = noteOverride,
                onValueChange = { noteOverride = it },
                label = { Text("补充说明（可选）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AI 智能分析助手（可选）") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("ai_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    StatusPill(text = if (state.providerConfig.isAiEnabled) "已开启" else "离线默认关闭")
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                listOf("对话与建议", "配置与隐私", "记忆管理", "运行追踪").forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label, maxLines = 1) },
                        modifier = Modifier.testTag("ai_tab_$idx")
                    )
                }
            }

            state.statusBanner?.let { msg ->
                BodyOsBanner(
                    message = msg,
                    tone = BannerTone.INFO,
                    onDismiss = { viewModel.clearBanner() },
                    modifier = Modifier.padding(horizontal = BodyOsSpacing.md, vertical = BodyOsSpacing.xs)
                )
            }

            when (selectedTab) {
                0 -> AiChatAndProposalsTab(
                    state = state,
                    inputText = inputText,
                    onInputChange = { inputText = it },
                    onSend = { prompt, skillId ->
                        viewModel.sendPrompt(prompt, skillId)
                        inputText = ""
                    },
                    onCancel = { viewModel.cancelRun() },
                    onOpenSettingsTab = { selectedTab = 1 },
                    onApproveProposal = { viewModel.approveProposal(it) },
                    onEditProposal = { editProposalTarget = it },
                    onRejectProposal = { viewModel.rejectProposal(it) },
                    onDeferProposal = { viewModel.deferProposal(it) }
                )
                1 -> AiSettingsAndPrivacyTab(
                    provider = state.providerConfig,
                    privacy = state.privacyConfig,
                    maskedApiKey = state.maskedApiKey,
                    onSaveProvider = { en, name, url, model, to, maxTok, rounds, temp, toolCall, structOut, key ->
                        viewModel.saveProviderConfig(en, name, url, model, to, maxTok, rounds, temp, toolCall, structOut, key)
                    },
                    onClearKey = { viewModel.clearApiKey() },
                    onUpdatePrivacy = { viewModel.updatePrivacyConfig(it) }
                )
                2 -> AiMemoryTab(
                    memories = state.memories,
                    onAdd = { t, title, content -> viewModel.addMemory(t, title, content) },
                    onToggle = { m, en -> viewModel.toggleMemory(m, en) },
                    onDelete = { viewModel.deleteMemory(it) },
                    onClearAll = { viewModel.clearAllMemories() }
                )
                3 -> AiRunTracesTab(traces = state.runTraces)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiChatAndProposalsTab(
    state: AiAssistantUiState,
    inputText: String,
    onInputChange: (String) -> Unit,
    onSend: (String, String?) -> Unit,
    onCancel: () -> Unit,
    onOpenSettingsTab: () -> Unit,
    onApproveProposal: (String) -> Unit,
    onEditProposal: (AiSuggestionProposalEntity) -> Unit,
    onRejectProposal: (String) -> Unit,
    onDeferProposal: (String) -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    val topSkills = remember { SkillRegistry.allSkills.take(3) }
    val moreSkills = remember { SkillRegistry.allSkills.drop(3) }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("ai_chat_list"),
            contentPadding = PaddingValues(BodyOsSpacing.md),
            verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
        ) {
            if (!state.providerConfig.isAiEnabled || !state.privacyConfig.hasAcceptedPrivacyNotice) {
                item {
                    BodyOsCard(borderColor = semantic.warning.copy(alpha = 0.6f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = semantic.warning)
                            Text("AI 助手默认关闭 · 本地优先保护", style = MaterialTheme.typography.titleSmall, color = semantic.warning)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "关闭状态下不会发起任何外部请求，所有核心记录、分析与规则引擎均可 100% 离线使用。如需启用，请配置您的 OpenAI 兼容接口。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = onOpenSettingsTab,
                            modifier = Modifier.testTag("go_to_ai_settings_btn")
                        ) {
                            Text("前往配置与隐私授权")
                        }
                    }
                }
            }

            // P0 Top 3 Skills + P1 Collapsible Remaining Skills
            item {
                BodyOsCard {
                    SectionHeader("快捷分析技能", "基于真实本地数据按结构化规则分析")
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        topSkills.forEach { skill ->
                            FilterChip(
                                selected = false,
                                onClick = { onSend(skill.shortPrompt, skill.id) },
                                label = { Text(skill.title, style = MaterialTheme.typography.labelSmall) },
                                leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                modifier = Modifier.testTag("skill_chip_${skill.id}")
                            )
                        }
                    }
                    if (moreSkills.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        BodyOsCollapsibleSection(
                            title = "更多分析技能",
                            summaryBadge = "其余 ${moreSkills.size} 项",
                            initiallyExpanded = false
                        ) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                moreSkills.forEach { skill ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { onSend(skill.shortPrompt, skill.id) },
                                        label = { Text(skill.title, style = MaterialTheme.typography.labelSmall) },
                                        leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                        modifier = Modifier.testTag("skill_chip_${skill.id}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Pending AI Proposals requiring explicit user confirmation
            if (state.pendingProposals.isNotEmpty()) {
                item {
                    SectionHeader("待您确认的变更提案 (${state.pendingProposals.size})", "AI 绝不直接修改计划或营养目标，点击下方按钮才生效")
                }
                items(state.pendingProposals, key = { it.id }) { prop ->
                    BodyOsCard(borderColor = semantic.info.copy(alpha = 0.6f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(prop.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            StatusPill(text = prop.proposalType)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(prop.summary, style = MaterialTheme.typography.bodyMedium, color = semantic.info)
                        Text("理由：${prop.reason}", style = MaterialTheme.typography.bodySmall)
                        if (prop.riskWarning.isNotBlank()) {
                            Text("风险提示：${prop.riskWarning}", style = MaterialTheme.typography.labelSmall, color = semantic.warning)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { onApproveProposal(prop.id) },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("approve_prop_${prop.id}")
                            ) { Text("确认执行", maxLines = 1) }
                            OutlinedButton(
                                onClick = { onEditProposal(prop) },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("微调采纳", maxLines = 1) }
                            TextButton(onClick = { onDeferProposal(prop.id) }) { Text("延后") }
                            TextButton(onClick = { onRejectProposal(prop.id) }) { Text("拒绝", color = semantic.danger) }
                        }
                    }
                }
            }

            // Active running progress indicator
            if (state.runProgress.isRunning) {
                item {
                    BodyOsCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(state.runProgress.statusText, style = MaterialTheme.typography.labelMedium, color = semantic.info, modifier = Modifier.weight(1f))
                            TextButton(onClick = onCancel, modifier = Modifier.testTag("cancel_ai_run_btn")) {
                                Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("取消")
                            }
                        }
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            // Conversation messages
            items(state.messages, key = { it.id }) { msg ->
                val isUser = msg.role == "USER"
                BodyOsCard(
                    containerColor = if (isUser) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = if (isUser) "我" else "BodyOS AI 教练",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) MaterialTheme.colorScheme.primary else semantic.info
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(msg.content, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // Keyboard-safe Bottom Prompt Bar
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = onInputChange,
                    placeholder = { Text("提问：如分析本周减脂趋势或今日训练调整...") },
                    maxLines = 3,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_prompt_input")
                )
                IconButton(
                    onClick = { onSend(inputText, null) },
                    enabled = inputText.isNotBlank() && !state.runProgress.isRunning,
                    modifier = Modifier.testTag("ai_send_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "发送")
                }
            }
        }
    }
}

@Composable
private fun AiSettingsAndPrivacyTab(
    provider: AiProviderConfigEntity,
    privacy: AiPrivacyConfigEntity,
    maskedApiKey: String,
    onSaveProvider: (Boolean, String, String, String, Int, Int, Int, Double, Boolean, Boolean, String?) -> Unit,
    onClearKey: () -> Unit,
    onUpdatePrivacy: (AiPrivacyConfigEntity) -> Unit
) {
    var isEnabled by remember(provider) { mutableStateOf(provider.isAiEnabled) }
    var displayName by remember(provider) { mutableStateOf(provider.displayName) }
    var baseUrl by remember(provider) { mutableStateOf(provider.baseUrl) }
    var modelName by remember(provider) { mutableStateOf(provider.modelName) }
    var apiKeyInput by remember { mutableStateOf("") }
    var timeoutSec by remember(provider) { mutableStateOf(provider.timeoutSec.toString()) }
    var maxTokens by remember(provider) { mutableStateOf(provider.maxTokens.toString()) }
    var maxRounds by remember(provider) { mutableStateOf(provider.maxToolRounds.toString()) }
    var temperature by remember(provider) { mutableStateOf(provider.temperature.toString()) }
    var supportsTools by remember(provider) { mutableStateOf(provider.supportsToolCalling) }
    var supportsStruct by remember(provider) { mutableStateOf(provider.supportsStructuredOutput) }

    val enabledPrivacyCount = listOf(
        privacy.allowProfileSummary,
        privacy.allowTrainingSummary,
        privacy.allowNutritionSummary,
        privacy.allowBodyMetricsSummary,
        privacy.allowRecoverySummary,
        privacy.allowGpsTracks,
        privacy.allowBodyPhotos,
        privacy.allowRawHealthRecords
    ).count { it }

    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        // P0: Enable + Privacy Consent
        item {
            BodyOsCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)) {
                SectionHeader("AI 开关与隐私同意", "默认关闭；仅在同意后向您配置的接口发送授权摘要")
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("启用 AI 智能助手（可选）", style = MaterialTheme.typography.titleSmall)
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { isEnabled = it },
                        modifier = Modifier.testTag("ai_master_enable_switch")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = privacy.hasAcceptedPrivacyNotice,
                        onCheckedChange = { onUpdatePrivacy(privacy.copy(hasAcceptedPrivacyNotice = it)) },
                        modifier = Modifier.testTag("ai_privacy_consent_checkbox")
                    )
                    Text(
                        "我已知悉：仅会向我自己填写的 Base URL 发送已授权摘要；API Key 仅加密存于本地 Keystore。",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // P0: Essential Connection Fields + P2 Collapsible Advanced Parameters
        item {
            BodyOsCard {
                SectionHeader("OpenAI 兼容接口配置", "支持云端 API 或局域网自建服务 (Ollama / vLLM / LM Studio)")
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL (http:// 或 https://)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text("模型名称 (如 gpt-4o-mini / qwen2.5)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text("API Key（当前：$maskedApiKey）") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(6.dp))

                // P2: Advanced Model & Tool Parameters folded cleanly
                BodyOsCollapsibleSection(
                    title = "高级模型参数与工具调用",
                    summaryBadge = "${timeoutSec}s · $maxTokens tok",
                    initiallyExpanded = false
                ) {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("配置名称") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)) {
                        OutlinedTextField(
                            value = timeoutSec,
                            onValueChange = { timeoutSec = it },
                            label = { Text("超时 (秒)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = maxTokens,
                            onValueChange = { maxTokens = it },
                            label = { Text("MaxTokens") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)) {
                        OutlinedTextField(
                            value = maxRounds,
                            onValueChange = { maxRounds = it },
                            label = { Text("工具轮数上限") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = temperature,
                            onValueChange = { temperature = it },
                            label = { Text("Temperature") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("支持 Function Calling 工具调用", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = supportsTools, onCheckedChange = { supportsTools = it })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("支持结构化输出", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = supportsStruct, onCheckedChange = { supportsStruct = it })
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            onSaveProvider(
                                isEnabled,
                                displayName,
                                baseUrl,
                                modelName,
                                timeoutSec.toIntOrNull() ?: 45,
                                maxTokens.toIntOrNull() ?: 1200,
                                maxRounds.toIntOrNull() ?: 6,
                                temperature.toDoubleOrNull() ?: 0.2,
                                supportsTools,
                                supportsStruct,
                                apiKeyInput.takeIf { it.isNotBlank() }
                            )
                            apiKeyInput = ""
                        },
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("save_ai_provider_btn")
                    ) { Text("保存配置") }
                    OutlinedButton(
                        onClick = onClearKey,
                        modifier = Modifier.weight(0.7f)
                    ) { Text("清除 Key") }
                }
            }
        }

        // P1: Granular Privacy Toggles collapsed by default with summary badge
        item {
            BodyOsCard {
                BodyOsCollapsibleSection(
                    title = "数据类别细粒度授权",
                    subtitle = "GPS 轨迹、体型照与原始健康记录默认严格禁止",
                    summaryBadge = "已授权 $enabledPrivacyCount/8 项",
                    initiallyExpanded = false,
                    showTopDivider = false
                ) {
                    PrivacyToggleRow("个人档案摘要", privacy.allowProfileSummary) { onUpdatePrivacy(privacy.copy(allowProfileSummary = it)) }
                    PrivacyToggleRow("训练与跑步摘要", privacy.allowTrainingSummary) { onUpdatePrivacy(privacy.copy(allowTrainingSummary = it)) }
                    PrivacyToggleRow("饮食与营养摘要", privacy.allowNutritionSummary) { onUpdatePrivacy(privacy.copy(allowNutritionSummary = it)) }
                    PrivacyToggleRow("体重与围度趋势", privacy.allowBodyMetricsSummary) { onUpdatePrivacy(privacy.copy(allowBodyMetricsSummary = it)) }
                    PrivacyToggleRow("恢复与睡眠趋势", privacy.allowRecoverySummary) { onUpdatePrivacy(privacy.copy(allowRecoverySummary = it)) }
                    PrivacyToggleRow("本地 GPS 坐标轨迹（高敏感 · 默认关）", privacy.allowGpsTracks) { onUpdatePrivacy(privacy.copy(allowGpsTracks = it)) }
                    PrivacyToggleRow("本地体型照片（高敏感 · 默认关）", privacy.allowBodyPhotos) { onUpdatePrivacy(privacy.copy(allowBodyPhotos = it)) }
                    PrivacyToggleRow("原始外部健康记录（默认关）", privacy.allowRawHealthRecords) { onUpdatePrivacy(privacy.copy(allowRawHealthRecords = it)) }
                }
            }
        }
    }
}

@Composable
private fun PrivacyToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AiMemoryTab(
    memories: List<AiMemoryEntity>,
    onAdd: (String, String, String) -> Unit,
    onToggle: (AiMemoryEntity, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onClearAll: () -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    var showAddDialog by remember { mutableStateOf(false) }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var content by remember { mutableStateOf("") }
        var showError by remember { mutableStateOf(false) }
        BodyOsFormBottomSheet(
            title = "新增 AI 偏好记忆",
            subtitle = "仅存个人偏好与长期习惯摘要，不影响真实业务数据",
            confirmText = "保存记忆",
            onDismiss = { showAddDialog = false },
            onConfirm = {
                if (title.isBlank() || content.isBlank()) {
                    showError = true
                } else {
                    onAdd("USER_PREFERENCE", title.trim(), content.trim())
                    showAddDialog = false
                }
            }
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    showError = false
                },
                label = { Text("标题（如：偏好晨跑）*") },
                isError = showError && title.isBlank(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = content,
                onValueChange = {
                    content = it
                    showError = false
                },
                label = { Text("内容说明 *") },
                isError = showError && content.isBlank(),
                supportingText = if (showError) { { Text("请填写标题与内容说明") } } else null,
                modifier = Modifier.fillMaxWidth(),
                maxLines = 3
            )
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("可审阅记忆库 (${memories.size})", style = MaterialTheme.typography.titleMedium)
                    Text("业务数据库永远是唯一事实源；记忆仅存偏好与摘要", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { showAddDialog = true }, modifier = Modifier.testTag("add_ai_memory_btn")) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("新增")
                    }
                    if (memories.isNotEmpty()) {
                        OutlinedButton(onClick = onClearAll) { Text("清空") }
                    }
                }
            }
        }
        if (memories.isNotEmpty()) {
            item {
                BodyOsGroupedList {
                    memories.forEachIndexed { idx, m ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = BodyOsSpacing.md, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(m.title, style = MaterialTheme.typography.titleSmall)
                                    StatusPill(text = if (m.isInferred) "推断" else "明确")
                                }
                                Text(m.content, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = m.isEnabled, onCheckedChange = { onToggle(m, it) })
                            IconButton(onClick = { onDelete(m.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除记忆", tint = semantic.danger)
                            }
                        }
                        if (idx < memories.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = BodyOsSpacing.md),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiRunTracesTab(traces: List<AiRunTraceEntity>) {
    val semantic = BodyOsThemeTokens.semantic
    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        item {
            SectionHeader("脱敏运行追踪 (Run Traces)", "区分模型真实返回 Token 与本地估算值，绝不记录 API Key 或 GPS")
        }
        if (traces.isEmpty()) {
            item {
                BodyOsCard {
                    Text("暂无运行记录。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            items(traces, key = { it.runId }) { tr ->
                BodyOsCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${tr.skillId ?: "自由对话"} · ${tr.modelName}", style = MaterialTheme.typography.titleSmall)
                        StatusPill(text = tr.status)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    val tokenLabel = if (!tr.isTokenUsageEstimated && tr.totalTokens != null) {
                        "真实 Token：${tr.totalTokens}（入 ${tr.promptTokens ?: "—"} / 出 ${tr.completionTokens ?: "—"}）"
                    } else {
                        "Provider 未返回 Usage · 本地估算约 ${tr.estimatedLocalTokens ?: "—"} tokens"
                    }
                    Text("轮次 ${tr.roundsUsed} · 工具调用 ${tr.toolCallsCount} 次 · 耗时 ${tr.latencyMs}ms", style = MaterialTheme.typography.bodySmall)
                    Text(tokenLabel, style = MaterialTheme.typography.labelSmall, color = semantic.info)
                    tr.errorMessage?.let { err ->
                        Text("说明：$err", style = MaterialTheme.typography.labelSmall, color = semantic.warning)
                    }
                }
            }
        }
    }
}
