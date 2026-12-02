package com.example.ui.trends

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.entity.WeeklyReportEntity
import com.example.domain.engine.DateUtils
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCard
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsMetricStrip
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.MetricStripItem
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

data class WeeklyReviewUiState(
    val reports: List<WeeklyReportEntity> = emptyList(),
    val weekStartDayOfWeek: Int = 1,
    val message: String? = null
)

class WeeklyReviewViewModel(private val container: AppContainer) : ViewModel() {

    private val messageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<WeeklyReviewUiState> = combine(
        container.metricsRepository.weeklyReports,
        container.metricsRepository.settings,
        messageFlow
    ) { reports, settings, msg ->
        WeeklyReviewUiState(
            reports = reports,
            weekStartDayOfWeek = settings?.weekStartDayOfWeek ?: 1,
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WeeklyReviewUiState())

    fun generateCurrentWeekReport() {
        viewModelScope.launch {
            val (start, _) = container.weeklyReportEngine.weekBoundsFor(
                anchorDateIso = DateUtils.todayIso(),
                weekStartDayOfWeek = uiState.value.weekStartDayOfWeek
            )
            container.weeklyReportEngine.generateAndSaveWeeklyReport(
                weekStartIso = start,
                isRecalculated = false
            )
            messageFlow.value = "已生成本周复盘报告（$start 起）"
        }
    }

    fun generateLastWeekReport() {
        viewModelScope.launch {
            val lastWeekAnchor = DateUtils.plusDays(DateUtils.todayIso(), -7)
            val (start, _) = container.weeklyReportEngine.weekBoundsFor(
                anchorDateIso = lastWeekAnchor,
                weekStartDayOfWeek = uiState.value.weekStartDayOfWeek
            )
            container.weeklyReportEngine.generateAndSaveWeeklyReport(
                weekStartIso = start,
                isRecalculated = false
            )
            messageFlow.value = "已生成上周复盘报告（$start 起）"
        }
    }

    fun recalculateReport(original: WeeklyReportEntity) {
        viewModelScope.launch {
            container.weeklyReportEngine.generateAndSaveWeeklyReport(
                weekStartIso = original.weekStartIso,
                isRecalculated = true,
                originalReportId = original.originalReportId ?: original.id
            )
            messageFlow.value = "已基于最新历史数据重算 ${original.weekStartIso} 周报（原快照保留）"
        }
    }

    fun saveReflection(report: WeeklyReportEntity, notes: String) {
        viewModelScope.launch {
            container.weeklyReportEngine.updateReflectionNotes(report, notes)
            messageFlow.value = "已保存本周复盘笔记"
        }
    }

    fun clearMessage() {
        messageFlow.value = null
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = WeeklyReviewViewModel(container) as T
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeeklyReviewScreen(
    viewModel: WeeklyReviewViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToAiWeeklyReview: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    BackHandler { onNavigateBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("每周自动复盘") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("weekly_review_list"),
            contentPadding = PaddingValues(BodyOsSpacing.md),
            verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
        ) {
            state.message?.let { msg ->
                item {
                    BodyOsBanner(
                        message = msg,
                        tone = BannerTone.SUCCESS,
                        onDismiss = { viewModel.clearMessage() }
                    )
                }
            }

            item {
                BodyOsCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)) {
                    Text("自动汇总体重、饮食、跑量、力量与恢复", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "周报以快照留档，补录历史后可点右上角重算生成新版本而不覆盖原快照。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { viewModel.generateCurrentWeekReport() },
                            modifier = Modifier.weight(1.1f).testTag("generate_current_week_report_btn")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("生成本周周报")
                        }
                        OutlinedButton(
                            onClick = { viewModel.generateLastWeekReport() },
                            modifier = Modifier.weight(0.9f).testTag("generate_last_week_report_btn")
                        ) {
                            Text("上周周报")
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = onNavigateToAiWeeklyReview,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_interpret_weekly_review_btn")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("AI 深度解读本周复盘（可选 · 仅基于真实周报）")
                    }
                }
            }

            if (state.reports.isEmpty()) {
                item {
                    EmptyStateBanner(
                        icon = Icons.Default.Assessment,
                        title = "暂无周复盘报告",
                        description = "点击上方「生成本周周报」即可基于本周真实记录汇总生成确定性复盘与下周建议。"
                    )
                }
            } else {
                items(state.reports, key = { it.id }) { report ->
                    WeeklyReportCard(
                        report = report,
                        onRecalculate = { viewModel.recalculateReport(report) },
                        onSaveNotes = { notes -> viewModel.saveReflection(report, notes) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WeeklyReportCard(
    report: WeeklyReportEntity,
    onRecalculate: () -> Unit,
    onSaveNotes: (String) -> Unit
) {
    val semantic = BodyOsThemeTokens.semantic
    var reflection by remember(report.id, report.userReflectionNotes) { mutableStateOf(report.userReflectionNotes) }

    BodyOsCard(
        borderColor = if (report.isRecalculated) semantic.warning.copy(alpha = 0.55f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${report.weekStartIso} ～ ${report.weekEndIso}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "规则版本 ${report.ruleVersion} · 完整饮食 ${report.completeFoodDays}/7天",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(
                    text = if (report.isRecalculated) "重算版本" else "原始快照",
                    containerColor = if (report.isRecalculated) semantic.warning.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (report.isRecalculated) semantic.warning else MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = onRecalculate, modifier = Modifier.size(32.dp).testTag("recalc_report_${report.id}")) {
                    Icon(Icons.Default.Refresh, contentDescription = "重算此周报", modifier = Modifier.size(18.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(BodyOsSpacing.sm))
        val weightStr = report.avgWeightKg?.let { String.format(Locale.US, "%.1fkg", it) } ?: "--"
        val deltaStr = report.weightDeltaKg?.let { String.format(Locale.US, "%+.2f", it) } ?: ""
        val calStr = report.avgDailyCalories?.let { "${it.toInt()}" } ?: "--"
        val protStr = report.avgDailyProteinG?.let { "${it.toInt()}g" } ?: "--"

        BodyOsMetricStrip(
            items = listOf(
                MetricStripItem("均重", if (deltaStr.isNotBlank()) "$weightStr ($deltaStr)" else weightStr),
                MetricStripItem("日均热量", "$calStr kcal", semantic.info),
                MetricStripItem("跑步", "${String.format(Locale.US, "%.1f", report.totalRunKm)} km"),
                MetricStripItem("力量", "${report.strengthCount}次/${report.strengthWorkingSets}组")
            )
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            "蛋白均值 $protStr · 睡眠 ${report.avgSleepHours?.let { String.format(Locale.US, "%.1fh", it) } ?: "--"} · 静息心率 ${report.avgRestingHr?.toInt()?.toString() ?: "--"} bpm · 休息 ${report.restDaysCount}天 · 自适应 ${report.adaptiveAdjustedSessions}次",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (report.suggestionsJson.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text("下周调整建议：", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            report.suggestionsJson.lines().filter { it.isNotBlank() }.forEach { line ->
                Text("• $line", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        BodyOsCollapsibleSection(
            title = "个人复盘笔记",
            summaryBadge = if (reflection.isBlank()) "点击记录" else "已记录",
            initiallyExpanded = false
        ) {
            OutlinedTextField(
                value = reflection,
                onValueChange = { reflection = it },
                label = { Text("本周总结与体感备注") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 3
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onSaveNotes(reflection) }) {
                    Text("保存笔记")
                }
            }
        }
    }
}
