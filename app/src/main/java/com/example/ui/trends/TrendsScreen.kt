package com.example.ui.trends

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.data.local.entity.AdjustmentSuggestionEntity
import com.example.domain.engine.DateUtils
import com.example.domain.model.SuggestionStatus
import com.example.domain.model.TimeRangeFilter
import com.example.ui.components.BannerTone
import com.example.ui.components.BarMetricChart
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCard
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsFormBottomSheet
import com.example.ui.components.BodyOsMetricStrip
import com.example.ui.components.BodyOsSegmentedControl
import com.example.ui.components.ChartPoint
import com.example.ui.components.HrZoneBreakdownBar
import com.example.ui.components.MetricStripItem
import com.example.ui.components.ScatterPlotChart
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TrendLineChart
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrendsScreen(
    viewModel: TrendsViewModel,
    onNavigateToWeeklyReview: () -> Unit = {},
    onNavigateToAiAssistant: (String?) -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val semantic = BodyOsThemeTokens.semantic
    var modifySuggestionTarget by remember { mutableStateOf<AdjustmentSuggestionEntity?>(null) }

    modifySuggestionTarget?.let { sug ->
        var kcalText by remember(sug.id) { mutableStateOf(sug.suggestedValueKcal.toString()) }
        val customVal = kcalText.toIntOrNull()
        BodyOsFormBottomSheet(
            title = "微调后采纳建议",
            subtitle = "原建议 ${sug.suggestedValueKcal} kcal（当前 ${sug.currentValueKcal} kcal）",
            onDismiss = { modifySuggestionTarget = null },
            confirmText = "确认采纳",
            confirmEnabled = customVal != null && customVal in 1000..8000,
            onConfirm = {
                val custom = customVal ?: sug.suggestedValueKcal
                viewModel.decideSuggestion(sug, accept = true, customKcalOverride = custom)
                modifySuggestionTarget = null
            }
        ) {
            OutlinedTextField(
                value = kcalText,
                onValueChange = { kcalText = it },
                label = { Text("自定义目标热量 (kcal)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("trends_screen_list"),
        contentPadding = PaddingValues(BodyOsSpacing.md),
        verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
    ) {
        // Concise Header + 2 Clear Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("趋势与分析", style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { onNavigateToAiAssistant("fat-loss-plateau") },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("trends_open_ai_btn")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("AI 分析", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onNavigateToWeeklyReview,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("open_weekly_review_btn")
                    ) {
                        Icon(Icons.Default.Assessment, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("周复盘", maxLines = 1)
                    }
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

        // Time Range Segmented Control
        item {
            BodyOsSegmentedControl(
                options = TimeRangeFilter.entries.toList(),
                selected = state.range,
                onSelect = { viewModel.selectRange(it) },
                labelProvider = { it.labelZh }
            )
        }

        // Cumulative Fatigue Alert Banner (only shown if triggered)
        state.fatigueAlert?.takeIf { it.isTriggered }?.let { alert ->
            item {
                BodyOsCard(
                    containerColor = semantic.danger.copy(alpha = 0.12f),
                    borderColor = semantic.danger
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = semantic.danger)
                        Text("累积疲劳预警", style = MaterialTheme.typography.titleSmall, color = semantic.danger)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(alert.message, style = MaterialTheme.typography.bodySmall)
                    if (alert.checklist.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        BodyOsCollapsibleSection(
                            title = "恢复检查清单",
                            summaryBadge = "${alert.checklist.size}项",
                            initiallyExpanded = false
                        ) {
                            alert.checklist.forEach { itemText ->
                                Text("• $itemText", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // Dynamic Calorie Adjustment Card (Single Primary CTA)
        item {
            val latestSuggestion = state.suggestions.firstOrNull()
            BodyOsCard(
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("动态热量调整建议", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "仅基于完整记录天数评估，需确认后作用于未来",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { viewModel.evaluateDynamicAdjustment() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("run_adjustment_eval_btn")
                    ) {
                        Text("立即评估")
                    }
                }
                if (latestSuggestion != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val statusEnum = runCatching { SuggestionStatus.valueOf(latestSuggestion.status) }.getOrDefault(SuggestionStatus.PENDING)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (latestSuggestion.isInsufficientData) "数据不足 · 暂不调整" else latestSuggestion.triggerCondition,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (latestSuggestion.isInsufficientData) semantic.warning else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(text = statusEnum.labelZh)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(latestSuggestion.reason, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "${latestSuggestion.currentValueKcal} → ${latestSuggestion.suggestedValueKcal} kcal（生效日 ${latestSuggestion.effectiveDateIso}）",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.info
                    )
                    if (statusEnum == SuggestionStatus.PENDING && !latestSuggestion.isInsufficientData && latestSuggestion.suggestedDeltaKcal != 0) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                onClick = { viewModel.decideSuggestion(latestSuggestion, true) },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("采纳", maxLines = 1) }
                            OutlinedButton(
                                onClick = { modifySuggestionTarget = latestSuggestion },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("微调", maxLines = 1) }
                            OutlinedButton(
                                onClick = { viewModel.decideSuggestion(latestSuggestion, false) },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("拒绝", maxLines = 1) }
                        }
                    } else if (statusEnum == SuggestionStatus.ACCEPTED || statusEnum == SuggestionStatus.ACCEPTED_MODIFIED) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { viewModel.revokeSuggestion(latestSuggestion) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("撤销采纳并恢复原目标") }
                    }
                }
            }
        }

        // Dynamic TDEE Estimate Card (Concise + Collapsible Methodology)
        state.tdeeEstimate?.let { tdee ->
            item {
                BodyOsCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("动态总消耗 (TDEE)", style = MaterialTheme.typography.titleSmall)
                        StatusPill(
                            text = if (tdee.isSufficientData) "完整度 ${tdee.dataCompletenessPct}%" else "样本累积中",
                            containerColor = if (tdee.isSufficientData) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (tdee.isSufficientData) MaterialTheme.colorScheme.primary else semantic.warning
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    if (tdee.isSufficientData && tdee.estimatedMinKcal != null && tdee.estimatedMaxKcal != null) {
                        Text(
                            text = "${tdee.estimatedMinKcal} ～ ${tdee.estimatedMaxKcal} kcal/日（中心 ${tdee.pointEstimateKcal}）",
                            style = MaterialTheme.typography.titleMedium,
                            color = semantic.info,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Text(
                            text = "完整饮食 ${tdee.completeFoodDays} 天 · 体重 ${tdee.weightDaysCount} 次（样本累积中）",
                            style = MaterialTheme.typography.labelMedium,
                            color = semantic.warning
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    BodyOsCollapsibleSection(
                        title = "估算依据与误差说明",
                        summaryBadge = "展开详情",
                        initiallyExpanded = false
                    ) {
                        Text(tdee.sourceExplanation, style = MaterialTheme.typography.bodySmall)
                        Text(
                            tdee.uncertaintyNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // P1 Collapsible Chart Filter (removes full-width chip wall from default view)
        item {
            val chartLabels = listOf(
                "weight" to "体重/7日均线",
                "waist" to "腰围",
                "calories" to "热量摄入",
                "protein" to "蛋白达标",
                "strength" to "力量/肌群",
                "running" to "跑量/配速",
                "recovery" to "静息心率/睡眠"
            )
            BodyOsCard {
                BodyOsCollapsibleSection(
                    title = "自定义显示图表",
                    summaryBadge = "已选 ${state.visibleCharts.size}/${chartLabels.size}",
                    initiallyExpanded = false,
                    showTopDivider = false
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        chartLabels.forEach { (key, label) ->
                            FilterChip(
                                selected = key in state.visibleCharts,
                                onClick = { viewModel.toggleChartVisibility(key) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }
        }

        if ("weight" in state.visibleCharts) {
            item {
                TrendLineChart(
                    title = "体重与 7 日移动平均",
                    subtitle = state.bodyAnalytics?.targetRangeProgressText ?: "按日历 7 天窗口平滑，不补零",
                    points = state.weightPoints.map {
                        ChartPoint(DateUtils.shortLabel(it.dateIso), it.weightKg, it.movingAvg7dKg)
                    },
                    unit = "kg",
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = semantic.info,
                    primaryLegend = "每日体重",
                    secondaryLegend = "7日均值"
                )
            }
        }

        if ("waist" in state.visibleCharts) {
            item {
                TrendLineChart(
                    title = "腰围变化趋势",
                    subtitle = "体重平台期结合腰围评估体成分变化",
                    points = state.waistPoints,
                    unit = "cm",
                    primaryColor = semantic.warning,
                    primaryLegend = "实测腰围"
                )
            }
        }

        if ("calories" in state.visibleCharts) {
            item {
                val nut = state.nutritionAnalytics
                val sub = if (nut != null) {
                    "完整 ${nut.completeLoggedDays}天 · 部分 ${nut.partialLoggedDays}天 · 未记 ${nut.unloggedDays}天"
                } else "基于历史营养快照"
                BarMetricChart(
                    title = "近 7 日热量摄入",
                    subtitle = sub,
                    bars = state.calorieBars,
                    unit = "kcal",
                    barColor = MaterialTheme.colorScheme.primary,
                    referenceLineValue = state.targetKcalRef
                )
            }
        }

        if ("protein" in state.visibleCharts) {
            item {
                BarMetricChart(
                    title = "蛋白质达标情况",
                    subtitle = "优先保障每日蛋白质摄入稳定",
                    bars = state.proteinBars,
                    unit = "g",
                    barColor = semantic.protein,
                    referenceLineValue = state.targetProteinRef
                )
            }
        }

        if ("strength" in state.visibleCharts) {
            item {
                TrendLineChart(
                    title = "${state.benchStats?.exerciseName ?: "核心复合动作"} 估算 1RM",
                    subtitle = state.benchStats?.e1RmFormulaNote ?: "仅统计 1～12 次且 RIR≤4 正式组",
                    points = state.benchE1RmPoints,
                    unit = "kg",
                    primaryColor = MaterialTheme.colorScheme.primary,
                    primaryLegend = "估算 1RM"
                )
            }
            if (state.muscleGroupVolumes.isNotEmpty()) {
                item {
                    BodyOsCard {
                        BodyOsCollapsibleSection(
                            title = "9 大肌群有效组数分布",
                            summaryBadge = "${state.muscleGroupVolumes.size} 肌群",
                            initiallyExpanded = false,
                            showTopDivider = false
                        ) {
                            Text(
                                "计算口径：主练 1.0 + 协同 ${state.secondaryMuscleWeight}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            state.muscleGroupVolumes.forEach { m ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "${m.groupName}（主 ${String.format(Locale.US, "%.0f", m.primarySets)} · 协 ${String.format(Locale.US, "%.1f", m.secondarySets)}）",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        String.format(Locale.US, "%.1f 组", m.effectiveSets),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if ("running" in state.visibleCharts) {
            val runStats = state.runningAnalytics
            item {
                val avgPaceStr = runStats?.distanceWeightedAvgPaceSecPerKm?.let { DateUtils.formatPace(it) } ?: "--"
                BarMetricChart(
                    title = "每周跑量统计",
                    subtitle = "距离加权均配速 $avgPaceStr · 总计 ${String.format(Locale.US, "%.1f", runStats?.totalDistanceKm ?: 0.0)}km",
                    bars = runStats?.weeklyMileageBars?.takeLast(6).orEmpty(),
                    unit = "km",
                    barColor = semantic.info,
                    referenceLineValue = 37.0
                )
            }
            if (!runStats?.paceHrHighlights.isNullOrEmpty()) {
                item {
                    BodyOsCard {
                        BodyOsCollapsibleSection(
                            title = "跑步配速与心率关系",
                            summaryBadge = "${runStats!!.paceHrHighlights.size} 条",
                            initiallyExpanded = false,
                            showTopDivider = false
                        ) {
                            runStats.paceHrHighlights.forEach { line ->
                                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                runStats.uncertaintyCaveat,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
        }

        if ("recovery" in state.visibleCharts) {
            item {
                TrendLineChart(
                    title = "静息心率趋势",
                    subtitle = "持续高于基准可能提示恢复压力累积",
                    points = state.restingHrPoints,
                    unit = "bpm",
                    primaryColor = semantic.info,
                    primaryLegend = "静息心率"
                )
            }
            item {
                TrendLineChart(
                    title = "睡眠时长趋势",
                    subtitle = "追踪睡眠与训练恢复的长期关系",
                    points = state.sleepPoints,
                    unit = "h",
                    primaryColor = semantic.warning,
                    primaryLegend = "睡眠时长"
                )
            }
        }

        // P1 Collapsible Advanced Load & RIR Analytics
        state.runningLoadAnalytics?.let { load ->
            item {
                BodyOsCard {
                    SectionHeader("跑步负荷与强度分布", "sRPE 负荷与 Banister TRIMP 严格分离")
                    Spacer(modifier = Modifier.height(10.dp))
                    BodyOsMetricStrip(
                        items = listOf(
                            MetricStripItem(
                                "sRPE 负荷",
                                load.totalSessionRpeLoad?.let { String.format(Locale.US, "%.0f", it) } ?: "—",
                                semantic.info
                            ),
                            MetricStripItem(
                                "TRIMP",
                                load.totalBanisterTrimp?.let { String.format(Locale.US, "%.0f", it) } ?: "—",
                                semantic.warning
                            ),
                            MetricStripItem(
                                "近7天跑量",
                                String.format(Locale.US, "%.1f km", load.acute7dKm)
                            ),
                            MetricStripItem(
                                "急慢性比",
                                load.acuteToChronicVolumeRatio?.let { String.format(Locale.US, "%.2f", it) } ?: "—"
                            )
                        )
                    )
                    if (load.hrZoneSeconds.values.sum() > 0) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val zoneIntMap = load.hrZoneSeconds.entries
                            .mapNotNull { (k, v) -> k.removePrefix("Z").removePrefix("z").toIntOrNull()?.let { it to v } }
                            .toMap()
                        HrZoneBreakdownBar(zoneIntMap)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    BodyOsCollapsibleSection(
                        title = "跑量结构与口径说明",
                        summaryBadge = "28天周均 ${String.format(Locale.US, "%.1f", load.chronicWeeklyAvg28dKm)}km",
                        initiallyExpanded = false
                    ) {
                        Text(
                            String.format(
                                Locale.US,
                                "28天周均 %.1f km · 高强度占比 %s · 长距离占比 %s",
                                load.chronicWeeklyAvg28dKm,
                                load.highIntensityRunRatioPct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "—",
                                load.longRunRatioPct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "—"
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(load.volumeChangeCaveat, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        state.enhancedStrengthAnalytics?.let { str ->
            val rir = str.rirDistribution
            val totalRir = rir.rir0To1Count + rir.rir1_5To2_5Count + rir.rir3PlusCount + rir.unrecordedRirCount
            if (totalRir > 0) {
                item {
                    BodyOsCard {
                        SectionHeader("力量 RIR 强度分布", "自适应调整课次：${str.adaptiveAdjustedSessionsCount} 次")
                        Spacer(modifier = Modifier.height(8.dp))
                        BodyOsMetricStrip(
                            items = listOf(
                                MetricStripItem("接近力竭", "${rir.rir0To1Count}组", semantic.danger),
                                MetricStripItem("理想区", "${rir.rir1_5To2_5Count}组", MaterialTheme.colorScheme.primary),
                                MetricStripItem("轻松区", "${rir.rir3PlusCount}组", semantic.info),
                                MetricStripItem("未填", "${rir.unrecordedRirCount}组")
                            )
                        )
                        if (str.referenceModalWeightKg != null && str.sameWeightBestRepsTrend.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "常用重量 ${str.referenceModalWeightKg}kg 次数走势：${str.sameWeightBestRepsTrend.takeLast(5).joinToString(" → ") { "${it.second}次" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.info
                            )
                        }
                    }
                }
            }
        }

        // Cross-Module 8 Correlations (Flat hairline-divided collapsible items — zero nested cards!)
        if (state.advancedCorrelations.isNotEmpty()) {
            val sufficientCount = state.advancedCorrelations.count { it.isSufficient }
            item {
                BodyOsCard {
                    BodyOsCollapsibleSection(
                        title = "8 大跨模块关联分析",
                        subtitle = "严格限制最小配对样本量，样本不足不妄下结论",
                        summaryBadge = "$sufficientCount/${state.advancedCorrelations.size} 样本充足",
                        initiallyExpanded = sufficientCount > 0,
                        showTopDivider = false
                    ) {
                        state.advancedCorrelations.forEachIndexed { idx, corr ->
                            if (idx > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Analytics, contentDescription = null, modifier = Modifier.size(16.dp), tint = semantic.info)
                                        Text(corr.title, style = MaterialTheme.typography.labelLarge)
                                    }
                                    StatusPill(
                                        text = if (corr.isSufficient) {
                                            "n=${corr.sampleCount} · r=${String.format(Locale.US, "%.2f", corr.pearsonR ?: 0.0)}"
                                        } else {
                                            "样本 ${corr.sampleCount}/${corr.minSamplesRequired}"
                                        },
                                        containerColor = if (corr.isSufficient) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = if (corr.isSufficient) MaterialTheme.colorScheme.primary else semantic.warning
                                    )
                                }
                                Text(corr.conclusion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (corr.scatterPoints.size >= 3) {
                                    BodyOsCollapsibleSection(
                                        title = "查看散点分布图",
                                        summaryBadge = "${corr.scatterPoints.size}点",
                                        initiallyExpanded = false,
                                        showTopDivider = false
                                    ) {
                                        ScatterPlotChart(
                                            points = corr.scatterPoints.map { it.x to it.y },
                                            xAxisLabel = corr.xAxisLabel,
                                            yAxisLabel = corr.yAxisLabel
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = "注：相关性不等于因果关系；作息、气温与课型差异均可能带来干扰。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
