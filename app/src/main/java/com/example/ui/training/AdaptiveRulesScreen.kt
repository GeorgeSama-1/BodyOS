package com.example.ui.training

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.entity.AdaptiveExerciseTemplateEntity
import com.example.data.local.entity.AdaptiveRuleEntity
import com.example.data.local.entity.ExerciseEntity
import com.example.domain.engine.AdaptiveRuleAction
import com.example.domain.engine.AdaptiveRuleCondition
import com.example.domain.engine.RuleSimulationInput
import com.example.domain.engine.RuleSimulationResult
import com.example.domain.model.AdaptiveRuleActionType
import com.example.domain.model.FatigueLevel
import com.example.domain.model.RuleLogicOperator
import com.example.domain.model.RulePriorityTier
import com.example.domain.model.WeightMeasureType
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCard
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsDropdownField
import com.example.ui.components.BodyOsFormBottomSheet
import com.example.ui.components.BodyOsGroupedList
import com.example.ui.components.BodyOsMetricStrip
import com.example.ui.components.BodyOsSegmentedControl
import com.example.ui.components.MetricStripItem
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

data class AdaptiveRulesUiState(
    val exercises: List<ExerciseEntity> = emptyList(),
    val templates: List<AdaptiveExerciseTemplateEntity> = emptyList(),
    val rules: List<AdaptiveRuleEntity> = emptyList(),
    val simulationResult: RuleSimulationResult? = null,
    val message: String? = null
)

class AdaptiveRulesViewModel(private val container: AppContainer) : ViewModel() {

    private val simResultFlow = MutableStateFlow<RuleSimulationResult?>(null)
    private val messageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<AdaptiveRulesUiState> = combine(
        container.database.strengthDao().observeExercises(),
        container.database.strengthDao().observeAdaptiveTemplates(),
        container.database.adaptiveRuleDao().observeAllRules(),
        simResultFlow,
        messageFlow
    ) { exercises, templates, rules, sim, msg ->
        AdaptiveRulesUiState(exercises, templates, rules, sim, msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AdaptiveRulesUiState())

    fun ensureSeeded() {
        viewModelScope.launch {
            container.adaptiveRuleEngine.ensureBuiltInRulesSeeded(container.database.adaptiveRuleDao())
        }
    }

    fun toggleRule(rule: AdaptiveRuleEntity, enabled: Boolean) {
        viewModelScope.launch {
            container.adaptiveRuleEngine.saveRuleWithVersion(
                dao = container.database.adaptiveRuleDao(),
                rule = rule.copy(isEnabled = enabled),
                changeNote = if (enabled) "启用规则" else "停用规则"
            )
        }
    }

    fun createCustomRule(
        name: String,
        description: String,
        tier: RulePriorityTier,
        field: String,
        operator: String,
        numericValue: Double?,
        stringValue: String?,
        actionType: AdaptiveRuleActionType,
        actionDelta: Double?,
        actionNote: String
    ) {
        viewModelScope.launch {
            val engine = container.adaptiveRuleEngine
            val conds = listOf(AdaptiveRuleCondition(field, operator, numericValue, stringValue))
            val actions = listOf(AdaptiveRuleAction(actionType.name, actionDelta, null, actionNote))
            val rule = AdaptiveRuleEntity(
                id = "rule_custom_${UUID.randomUUID().toString().take(8)}",
                name = name.trim(),
                description = description.trim(),
                priorityTier = tier.name,
                priority = tier.level,
                logicOperator = RuleLogicOperator.AND.name,
                conditionsJson = engine.serializeConditions(conds),
                actionsJson = engine.serializeActions(actions),
                isBuiltIn = false,
                isEnabled = true
            )
            engine.saveRuleWithVersion(container.database.adaptiveRuleDao(), rule, "新建自定义规则")
            messageFlow.value = "已保存规则「${rule.name}」（版本号 v1）"
        }
    }

    fun saveExerciseTemplate(
        exercise: ExerciseEntity,
        fatigueLevel: FatigueLevel,
        weightKg: Double?,
        sets: Int,
        repsMin: Int,
        repsMax: Int,
        notes: String
    ) {
        viewModelScope.launch {
            val existing = uiState.value.templates.firstOrNull {
                it.exerciseId == exercise.id && it.fatigueLevel == fatigueLevel.name && it.orderIndex == 1
            } ?: uiState.value.templates.firstOrNull {
                it.exerciseId == exercise.id && it.fatigueLevel == fatigueLevel.name
            }
            val entity = AdaptiveExerciseTemplateEntity(
                id = existing?.id ?: "atpl_${exercise.id}_${fatigueLevel.name.lowercase()}",
                exerciseId = exercise.id,
                fatigueLevel = fatigueLevel.name,
                planLabel = "${exercise.nameZh} · ${fatigueLevel.labelZh}",
                weightKg = weightKg,
                sets = sets.coerceIn(1, 10),
                repsMin = repsMin.coerceIn(1, 30),
                repsMax = repsMax.coerceAtLeast(repsMin),
                orderIndex = existing?.orderIndex ?: 1,
                notes = notes
            )
            container.database.strengthDao().upsertAdaptiveTemplate(entity)
            messageFlow.value = "已更新「${exercise.nameZh}」在 ${fatigueLevel.labelZh} 状态下的推荐模板"
        }
    }

    /** Pure dry-run simulation: NEVER mutates Room tables. */
    fun runSimulation(input: RuleSimulationInput) {
        val enabledRules = uiState.value.rules.filter { it.isEnabled }
        simResultFlow.value = container.adaptiveRuleEngine.simulate(enabledRules, input)
    }

    fun clearMessage() {
        messageFlow.value = null
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = AdaptiveRulesViewModel(container) as T
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdaptiveRulesScreen(
    viewModel: AdaptiveRulesViewModel,
    onNavigateBack: () -> Unit
) {
    BackHandler(onBack = onNavigateBack)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateRuleDialog by remember { mutableStateOf(false) }
    var selectedExerciseId by remember { mutableStateOf("ex_barbell_bench") }

    LaunchedEffect(Unit) { viewModel.ensureSeeded() }

    if (showCreateRuleDialog) {
        CreateRuleDialog(
            onDismiss = { showCreateRuleDialog = false },
            onCreate = { name, desc, tier, field, op, numVal, strVal, actType, actDelta, actNote ->
                viewModel.createCustomRule(name, desc, tier, field, op, numVal, strVal, actType, actDelta, actNote)
                showCreateRuleDialog = false
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("自适应规则引擎与模拟器") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("adaptive_rules_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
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
                listOf("动作模板", "规则列表", "规则模拟器").forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title, maxLines = 1) },
                        modifier = Modifier.testTag("adaptive_tab_$idx")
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
                0 -> ExerciseTemplatesTab(
                    exercises = state.exercises,
                    templates = state.templates,
                    selectedExerciseId = selectedExerciseId,
                    onSelectExercise = { selectedExerciseId = it },
                    onSaveTemplate = { ex, fl, w, s, rMin, rMax, note ->
                        viewModel.saveExerciseTemplate(ex, fl, w, s, rMin, rMax, note)
                    }
                )
                1 -> VisualRulesTab(
                    rules = state.rules,
                    onToggle = { rule, en -> viewModel.toggleRule(rule, en) },
                    onOpenCreate = { showCreateRuleDialog = true }
                )
                2 -> RuleSimulatorTab(
                    exercises = state.exercises,
                    result = state.simulationResult,
                    onSimulate = { viewModel.runSimulation(it) }
                )
            }
        }
    }
}

@Composable
private fun ExerciseTemplatesTab(
    exercises: List<ExerciseEntity>,
    templates: List<AdaptiveExerciseTemplateEntity>,
    selectedExerciseId: String,
    onSelectExercise: (String) -> Unit,
    onSaveTemplate: (ExerciseEntity, FatigueLevel, Double?, Int, Int, Int, String) -> Unit
) {
    val activeExercise = exercises.firstOrNull { it.id == selectedExerciseId } ?: exercises.firstOrNull()
    val semantic = BodyOsThemeTokens.semantic
    var editTier by remember { mutableStateOf<FatigueLevel?>(null) }

    if (editTier != null && activeExercise != null) {
        val existing = templates.firstOrNull { it.exerciseId == activeExercise.id && it.fatigueLevel == editTier!!.name }
        var weightText by remember(existing) { mutableStateOf(existing?.weightKg?.toString() ?: activeExercise.baselineWeightKg?.toString() ?: "") }
        var setsText by remember(existing) { mutableStateOf((existing?.sets ?: 3).toString()) }
        var repsMinText by remember(existing) { mutableStateOf((existing?.repsMin ?: 6).toString()) }
        var repsMaxText by remember(existing) { mutableStateOf((existing?.repsMax ?: 10).toString()) }
        var notesText by remember(existing) { mutableStateOf(existing?.notes ?: "") }

        BodyOsFormBottomSheet(
            title = "${activeExercise.nameZh} · ${editTier!!.labelZh}",
            subtitle = "配置该疲劳档位下的目标重量与组次范围",
            confirmText = "保存模板",
            onDismiss = { editTier = null },
            onConfirm = {
                onSaveTemplate(
                    activeExercise,
                    editTier!!,
                    weightText.toDoubleOrNull(),
                    setsText.toIntOrNull() ?: 3,
                    repsMinText.toIntOrNull() ?: 6,
                    repsMaxText.toIntOrNull() ?: 10,
                    notesText
                )
                editTier = null
            }
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = weightText,
                    onValueChange = { weightText = it },
                    label = { Text("目标重量 (kg)") },
                    supportingText = { Text(activeExercise.weightMeasureType) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = setsText,
                    onValueChange = { setsText = it },
                    label = { Text("目标组数") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = repsMinText,
                    onValueChange = { repsMinText = it },
                    label = { Text("最小次数") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = repsMaxText,
                    onValueChange = { repsMaxText = it },
                    label = { Text("最大次数") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }
            BodyOsCollapsibleSection(
                title = "补充备注",
                summaryBadge = if (notesText.isBlank()) "可选" else "已填",
                initiallyExpanded = notesText.isNotBlank()
            ) {
                OutlinedTextField(
                    value = notesText,
                    onValueChange = { notesText = it },
                    label = { Text("训练提示或备注") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        item {
            SectionHeader("通用动作 4 档疲劳模板", "可为任意力量动作配置 4 档状态推荐")
            Spacer(modifier = Modifier.height(8.dp))
            if (activeExercise != null) {
                BodyOsDropdownField(
                    label = "选择力量动作（共 ${exercises.size} 个）",
                    options = exercises,
                    selected = activeExercise,
                    onSelect = { onSelectExercise(it.id) },
                    labelProvider = { it.nameZh },
                    subtitleProvider = { "${it.primaryMuscle} · ${it.equipmentType}" }
                )
            }
        }
        if (activeExercise != null) {
            item {
                BodyOsGroupedList {
                    FatigueLevel.entries.forEachIndexed { idx, fl ->
                        val tpls = templates.filter { it.exerciseId == activeExercise.id && it.fatigueLevel == fl.name }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = BodyOsSpacing.md, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(fl.labelZh, style = MaterialTheme.typography.titleSmall)
                                if (tpls.isEmpty()) {
                                    Text("未自定义，将使用通用比例规则", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    tpls.forEach { t ->
                                        Text(
                                            "${t.weightKg?.let { "${it}kg" } ?: "自重/按感"} × ${t.sets}组 × ${t.repsMin}-${t.repsMax}次",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.info
                                        )
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { editTier = fl },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) { Text("配置") }
                        }
                        if (idx < FatigueLevel.entries.lastIndex) {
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
private fun VisualRulesTab(
    rules: List<AdaptiveRuleEntity>,
    onToggle: (AdaptiveRuleEntity, Boolean) -> Unit,
    onOpenCreate: () -> Unit
) {
    val sortedRules = remember(rules) { rules.sortedByDescending { it.priority } }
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
                    Text("优先级规则链", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "安全规则 > 用户指定 > 当日状态 > 组间反馈 > 基准 > 进阶",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(onClick = onOpenCreate, modifier = Modifier.testTag("add_adaptive_rule_btn")) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("新建")
                }
            }
        }
        item {
            BodyOsGroupedList {
                sortedRules.forEachIndexed { idx, rule ->
                    val tier = runCatching { RulePriorityTier.valueOf(rule.priorityTier) }.getOrNull()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = BodyOsSpacing.md, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(rule.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                StatusPill(text = "${tier?.labelZh ?: rule.priorityTier} · v${rule.version}")
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(rule.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = rule.isEnabled,
                            onCheckedChange = { onToggle(rule, it) },
                            modifier = Modifier.testTag("toggle_rule_${rule.id}")
                        )
                    }
                    if (idx < sortedRules.lastIndex) {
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

@Composable
private fun RuleSimulatorTab(
    exercises: List<ExerciseEntity>,
    result: RuleSimulationResult?,
    onSimulate: (RuleSimulationInput) -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    var sleepText by remember { mutableStateOf("5.5") }
    var runKmText by remember { mutableStateOf("10") }
    var fatigue by remember { mutableStateOf(FatigueLevel.FATIGUED) }
    var hasPain by remember { mutableStateOf(false) }
    var lastRirText by remember { mutableStateOf("1.0") }
    var weightText by remember { mutableStateOf("70") }
    var setsText by remember { mutableStateOf("4") }

    LazyColumn(
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        item {
            BodyOsCard {
                SectionHeader("纯只读规则模拟器 (Dry-Run)", "测试条件组合与优先级冲突，绝不写入或修改真实计划")
                Spacer(modifier = Modifier.height(10.dp))
                Text("疲劳等级", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                BodyOsSegmentedControl(
                    options = FatigueLevel.entries,
                    selected = fatigue,
                    onSelect = { fatigue = it },
                    labelProvider = { it.labelZh }
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)) {
                    OutlinedTextField(
                        value = sleepText,
                        onValueChange = { sleepText = it },
                        label = { Text("睡眠 (h)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = runKmText,
                        onValueChange = { runKmText = it },
                        label = { Text("当日跑量 (km)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("存在关节/肌肉明显疼痛（触发安全拦截）", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = hasPain, onCheckedChange = { hasPain = it }, modifier = Modifier.testTag("sim_pain_switch"))
                }

                // P1: Advanced baseline inputs collapsed cleanly
                BodyOsCollapsibleSection(
                    title = "高级模拟基准参数",
                    summaryBadge = "${weightText}kg · ${setsText}组 · RIR $lastRirText",
                    initiallyExpanded = false
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)) {
                        OutlinedTextField(
                            value = weightText,
                            onValueChange = { weightText = it },
                            label = { Text("原计划重量 (kg)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = setsText,
                            onValueChange = { setsText = it },
                            label = { Text("原计划组数") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                    OutlinedTextField(
                        value = lastRirText,
                        onValueChange = { lastRirText = it },
                        label = { Text("上组 RIR") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        val ex = exercises.firstOrNull { it.id == "ex_barbell_bench" }
                        onSimulate(
                            RuleSimulationInput(
                                exerciseId = ex?.id ?: "ex_barbell_bench",
                                exerciseName = ex?.nameZh ?: "杠铃卧推",
                                weightMeasureType = ex?.weightMeasureType?.let {
                                    runCatching { WeightMeasureType.valueOf(it) }.getOrNull()
                                } ?: WeightMeasureType.BARBELL_TOTAL,
                                baseWeightKg = weightText.toDoubleOrNull() ?: 70.0,
                                baseSets = setsText.toIntOrNull() ?: 4,
                                sleepHours = sleepText.toDoubleOrNull(),
                                todayRunKm = runKmText.toDoubleOrNull() ?: 0.0,
                                fatigueLevel = fatigue,
                                hasPain = hasPain,
                                lastSetRir = lastRirText.toDoubleOrNull(),
                                consecutiveSuccessSessions = 2
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("run_rule_simulator_btn")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Text("运行模拟推演")
                }
            }
        }

        result?.let { res ->
            item {
                BodyOsCard(borderColor = if (res.afterPlan.progressionBlocked) semantic.danger else semantic.info) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("模拟输出对比", style = MaterialTheme.typography.titleMedium)
                        if (res.afterPlan.isSkippedToRecovery) {
                            StatusPill(
                                text = "转为恢复/停止负荷",
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = semantic.danger
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(BodyOsSpacing.sm))
                    BodyOsMetricStrip(
                        items = listOf(
                            MetricStripItem("调整前", String.format(Locale.US, "%.1fkg×%d", res.beforePlan.weightKg ?: 0.0, res.beforePlan.sets)),
                            MetricStripItem("调整后", String.format(Locale.US, "%.1fkg×%d", res.afterPlan.weightKg ?: 0.0, res.afterPlan.sets), semantic.info),
                            MetricStripItem("目标 RIR", String.format(Locale.US, "%.1f", res.afterPlan.targetRir)),
                            MetricStripItem("组休", "${res.afterPlan.restSeconds}s")
                        )
                    )
                    Spacer(modifier = Modifier.height(BodyOsSpacing.xs))
                    Text(res.summaryExplanation, style = MaterialTheme.typography.bodySmall)
                    if (res.conflictNotes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        res.conflictNotes.forEach { note ->
                            Text("⚠ $note", style = MaterialTheme.typography.labelSmall, color = semantic.warning)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("命中规则 (${res.matchedRules.size})：", style = MaterialTheme.typography.labelMedium)
                    res.matchedRules.forEach { tr ->
                        Text("✓ [${tr.priorityTier}] ${tr.ruleName} — ${tr.detail}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateRuleDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, RulePriorityTier, String, String, Double?, String?, AdaptiveRuleActionType, Double?, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var sleepThreshold by remember { mutableStateOf("6.0") }
    var weightPct by remember { mutableStateOf("-10") }
    var showError by remember { mutableStateOf(false) }

    BodyOsFormBottomSheet(
        title = "新建自定义自适应规则",
        subtitle = "基于当日恢复状态自动动态调整力量负荷",
        confirmText = "保存规则",
        onDismiss = onDismiss,
        onConfirm = {
            if (name.isBlank()) {
                showError = true
            } else {
                onCreate(
                    name,
                    desc.ifBlank { "睡眠低于 ${sleepThreshold}h 时自动调整负荷" },
                    RulePriorityTier.DAILY_STATE,
                    "SLEEP_HOURS",
                    "LT",
                    sleepThreshold.toDoubleOrNull() ?: 6.0,
                    null,
                    AdaptiveRuleActionType.ADJUST_WEIGHT_PCT,
                    weightPct.toDoubleOrNull() ?: -10.0,
                    "自定义低睡眠保守负荷"
                )
            }
        }
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it
                showError = false
            },
            label = { Text("规则名称 *") },
            isError = showError,
            supportingText = if (showError) { { Text("请输入规则名称") } } else null,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = sleepThreshold,
                onValueChange = { sleepThreshold = it },
                label = { Text("睡眠低于 (h)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            OutlinedTextField(
                value = weightPct,
                onValueChange = { weightPct = it },
                label = { Text("重量调整 (%)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
                singleLine = true
            )
        }
        BodyOsCollapsibleSection(
            title = "规则说明（可选）",
            summaryBadge = if (desc.isBlank()) "自动生成" else "自定义",
            initiallyExpanded = false
        ) {
            OutlinedTextField(
                value = desc,
                onValueChange = { desc = it },
                label = { Text("自定义说明") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
    }
}
