package com.example.ui.training

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.ingestion.RunningLapPoint
import com.example.data.ingestion.RunningSplitPoint
import com.example.data.ingestion.TelemetryPoint
import com.example.data.local.entity.ExternalSourceLinkEntity
import com.example.data.local.entity.RunningSessionDetailEntity
import com.example.data.local.entity.RunningSessionEntity
import com.example.domain.engine.DateUtils
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCard
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.BodyOsMetricStrip
import com.example.ui.components.MetricStripItem
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

data class RunningDetailUiState(
    val run: RunningSessionEntity? = null,
    val detail: RunningSessionDetailEntity? = null,
    val links: List<ExternalSourceLinkEntity> = emptyList(),
    val splits: List<RunningSplitPoint> = emptyList(),
    val laps: List<RunningLapPoint> = emptyList(),
    val hrSeries: List<TelemetryPoint> = emptyList(),
    val paceSeries: List<TelemetryPoint> = emptyList(),
    val cadenceSeries: List<TelemetryPoint> = emptyList(),
    val powerSeries: List<TelemetryPoint> = emptyList(),
    val elevationSeries: List<TelemetryPoint> = emptyList(),
    val hrZoneSeconds: Map<Int, Int> = emptyMap(),
    val modifiedFields: List<String> = emptyList(),
    val message: String? = null
)

class RunningDetailViewModel(
    private val container: AppContainer,
    private val runId: String
) : ViewModel() {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val splitsAdapter = moshi.adapter<List<RunningSplitPoint>>(
        Types.newParameterizedType(List::class.java, RunningSplitPoint::class.java)
    )
    private val lapsAdapter = moshi.adapter<List<RunningLapPoint>>(
        Types.newParameterizedType(List::class.java, RunningLapPoint::class.java)
    )
    private val seriesAdapter = moshi.adapter<List<TelemetryPoint>>(
        Types.newParameterizedType(List::class.java, TelemetryPoint::class.java)
    )

    private val messageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<RunningDetailUiState> = combine(
        container.database.runningDao().observeAllRuns(),
        container.importRepository.observeRunDetail(runId),
        container.importRepository.observeLinksForRun(runId),
        messageFlow
    ) { runs, detail, links, msg ->
        val run = runs.firstOrNull { it.id == runId }
        val splits = detail?.splitsJson?.let { runCatching { splitsAdapter.fromJson(it) }.getOrNull() }.orEmpty()
        val laps = detail?.lapsJson?.let { runCatching { lapsAdapter.fromJson(it) }.getOrNull() }.orEmpty()
        val hrSeries = detail?.hrSeriesJson?.let { runCatching { seriesAdapter.fromJson(it) }.getOrNull() }.orEmpty()
        val paceSeries = detail?.paceSeriesJson?.let { runCatching { seriesAdapter.fromJson(it) }.getOrNull() }.orEmpty()
        val cadenceSeries = detail?.cadenceSeriesJson?.let { runCatching { seriesAdapter.fromJson(it) }.getOrNull() }.orEmpty()
        val powerSeries = detail?.powerSeriesJson?.let { runCatching { seriesAdapter.fromJson(it) }.getOrNull() }.orEmpty()
        val elevationSeries = detail?.elevationSeriesJson?.let { runCatching { seriesAdapter.fromJson(it) }.getOrNull() }.orEmpty()
        val zones = parseZones(detail?.hrZoneSecondsJson)
        val modFields = run?.userModifiedFieldsCsv
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()

        RunningDetailUiState(
            run = run,
            detail = detail,
            links = links,
            splits = splits,
            laps = laps,
            hrSeries = hrSeries,
            paceSeries = paceSeries,
            cadenceSeries = cadenceSeries,
            powerSeries = powerSeries,
            elevationSeries = elevationSeries,
            hrZoneSeconds = zones,
            modifiedFields = modFields,
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RunningDetailUiState())

    private fun parseZones(json: String?): Map<Int, Int> {
        if (json.isNullOrBlank() || json == "{}") return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val map = mutableMapOf<Int, Int>()
            obj.keys().forEach { k ->
                val zoneIdx = k.removePrefix("Z").removePrefix("z").toIntOrNull()
                if (zoneIdx != null) map[zoneIdx] = obj.optInt(k, 0)
            }
            map.toSortedMap()
        }.getOrDefault(emptyMap())
    }

    fun restoreOriginalField(fieldName: String) {
        viewModelScope.launch {
            val restored = container.importRepository.restoreOriginalRunField(runId, fieldName)
            messageFlow.value = if (restored != null) {
                "已恢复字段「$fieldName」为导入原始值"
            } else {
                "该字段无导入原始值可恢复"
            }
        }
    }

    fun clearMessage() {
        messageFlow.value = null
    }

    class Factory(private val container: AppContainer, private val runId: String) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = RunningDetailViewModel(container, runId) as T
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RunningDetailScreen(
    viewModel: RunningDetailViewModel,
    onNavigateBack: () -> Unit
) {
    BackHandler(onBack = onNavigateBack)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val run = state.run
    val semantic = BodyOsThemeTokens.semantic

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(run?.title ?: "跑步详情") },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("running_detail_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        if (run == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("未找到该跑步记录", style = MaterialTheme.typography.titleMedium)
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("running_detail_list"),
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

            // P0: Core Summary & Timing Breakdown
            item {
                BodyOsCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(run.dateIso, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        StatusPill(text = run.sourceDeviceName ?: run.sourceAppName ?: run.dataSource)
                    }
                    Spacer(modifier = Modifier.height(BodyOsSpacing.sm))
                    BodyOsMetricStrip(
                        items = listOf(
                            MetricStripItem("距离", String.format(Locale.US, "%.2f km", run.distanceKm), MaterialTheme.colorScheme.primary),
                            MetricStripItem("平均配速", DateUtils.formatPace(run.avgPaceSecPerKm), semantic.info),
                            MetricStripItem("均心率", run.avgHrBpm?.let { "$it bpm" } ?: "—"),
                            MetricStripItem("最大心率", run.maxHrBpm?.let { "$it bpm" } ?: "—")
                        )
                    )
                    Spacer(modifier = Modifier.height(BodyOsSpacing.sm))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(BodyOsSpacing.xs))
                    Text("计时口径拆解", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(6.dp))
                    BodyOsMetricStrip(
                        items = listOf(
                            MetricStripItem("计时 (Timer)", formatSec(run.timerDurationSec ?: run.durationSec)),
                            MetricStripItem("总经过 (Elapsed)", run.elapsedDurationSec?.let { formatSec(it) } ?: "—"),
                            MetricStripItem("移动 (Moving)", run.movingDurationSec?.let { formatSec(it) } ?: "—")
                        )
                    )
                    val extraMetrics = buildList {
                        run.cadenceSpm?.let { add("步频 $it spm") }
                        run.avgPowerWatts?.let { add("均功率 $it W") }
                        run.maxPowerWatts?.let { add("最大功率 $it W") }
                        run.elevationGainM?.let { add("爬升 +${it}m") }
                        run.elevationLossM?.let { add("下降 -${it}m") }
                        run.rpe?.let { add("RPE ${String.format(Locale.US, "%.1f", it)}") }
                    }
                    if (extraMetrics.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(BodyOsSpacing.xs))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            extraMetrics.forEach { metric ->
                                Text(metric, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            // P0/P1: HR Zones breakdown
            if (state.hrZoneSeconds.isNotEmpty()) {
                item {
                    BodyOsCard {
                        SectionHeader("心率区间分布", "基于本地记录心率序列与阈值模型")
                        Spacer(modifier = Modifier.height(BodyOsSpacing.xs))
                        val totalSec = state.hrZoneSeconds.values.sum().coerceAtLeast(1)
                        val zoneColors = listOf(semantic.zone1, semantic.zone2, semantic.zone3, semantic.zone4, semantic.zone5)
                        state.hrZoneSeconds.forEach { (z, sec) ->
                            val pct = (sec * 100.0 / totalSec).toInt()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Z$z", style = MaterialTheme.typography.labelMedium, color = zoneColors.getOrElse(z - 1) { semantic.info })
                                Text("${formatSec(sec)} ($pct%)", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            // Telemetry curves (hide gracefully when series missing)
            val hrPts = state.hrSeries.map { it.elapsedSec to it.value }
            if (hrPts.size >= 2) {
                item { SeriesCurveCard("心率曲线", "bpm", hrPts, semantic.danger) }
            }
            val pacePts = state.paceSeries.mapNotNull { pt -> pt.value.takeIf { it in 150.0..900.0 }?.let { pt.elapsedSec to (it / 60.0) } }
            if (pacePts.size >= 2) {
                item { SeriesCurveCard("配速曲线", "min/km", pacePts, semantic.info) }
            }
            val cadPts = state.cadenceSeries.map { it.elapsedSec to it.value }
            if (cadPts.size >= 2) {
                item { SeriesCurveCard("步频曲线", "spm", cadPts, semantic.warning) }
            }
            val pwrPts = state.powerSeries.map { it.elapsedSec to it.value }
            if (pwrPts.size >= 2) {
                item { SeriesCurveCard("功率曲线", "W", pwrPts, MaterialTheme.colorScheme.primary) }
            }
            val elevPts = state.elevationSeries.map { it.elapsedSec to it.value }
            if (elevPts.size >= 2) {
                item { SeriesCurveCard("海拔曲线", "m", elevPts, semantic.positive) }
            }

            // P1: Per-km Splits table (collapsible for long runs)
            if (state.splits.isNotEmpty()) {
                item {
                    BodyOsCard {
                        BodyOsCollapsibleSection(
                            title = "每公里分段 (Splits)",
                            summaryBadge = "共 ${state.splits.size} 段",
                            initiallyExpanded = state.splits.size <= 10,
                            showTopDivider = false
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("分段", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text("配速", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text("心率", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text("爬升", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            state.splits.forEach { sp ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("第 ${sp.kmIndex} km", style = MaterialTheme.typography.bodySmall)
                                    Text(DateUtils.formatPace(sp.paceSecPerKm), style = MaterialTheme.typography.bodySmall, color = semantic.info)
                                    Text(sp.avgHrBpm?.let { "$it bpm" } ?: "—", style = MaterialTheme.typography.bodySmall)
                                    Text(sp.elevationDeltaM?.let { if (it >= 0) "+${it}m" else "${it}m" } ?: "—", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }

            // P1: Laps table (collapsed by default)
            if (state.laps.isNotEmpty()) {
                item {
                    BodyOsCard {
                        BodyOsCollapsibleSection(
                            title = "计圈数据 (Laps)",
                            summaryBadge = "共 ${state.laps.size} 圈",
                            initiallyExpanded = false,
                            showTopDivider = false
                        ) {
                            state.laps.forEach { lap ->
                                Text(
                                    text = "Lap ${lap.lapIndex} · ${String.format(Locale.US, "%.2f km", lap.distanceMeters / 1000.0)} · ${formatSec(lap.timerDurationSec)} · ${lap.avgPaceSecPerKm?.let { DateUtils.formatPace(it) } ?: "—"} · HR ${lap.avgHrBpm ?: "—"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Local-only GPS privacy notice
            if (state.detail?.hasGpsTrack == true) {
                item {
                    BodyOsCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Lock, contentDescription = "隐私保护", tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("本地 GPS 轨迹隐私保护", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "本记录包含已压缩的本地 GPS 轨迹，仅保存在设备 Room 数据库中，默认严格禁止向 AI 发送，也不会自动上传至任何云端。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // P2: Multi-source provenance & restore original field
            item {
                BodyOsCard {
                    BodyOsCollapsibleSection(
                        title = "数据来源与修改保护",
                        subtitle = "多源融合可追溯，手动修改优先于后续同步",
                        summaryBadge = if (state.modifiedFields.isNotEmpty()) "${state.modifiedFields.size} 项保护" else run.dataSource,
                        initiallyExpanded = state.modifiedFields.isNotEmpty(),
                        showTopDivider = false
                    ) {
                        if (state.links.isEmpty()) {
                            Text("主来源：${run.dataSource}", style = MaterialTheme.typography.bodySmall)
                        } else {
                            state.links.forEach { link ->
                                Text(
                                    "• ${link.source} · ${link.sourceApp ?: link.sourceDevice ?: "本地记录"} (${link.syncStatus})",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        if (state.modifiedFields.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("已受保护的手动修改字段（点击可恢复导入原始值）：", style = MaterialTheme.typography.labelMedium, color = semantic.warning)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.modifiedFields.forEach { field ->
                                    OutlinedButton(
                                        onClick = { viewModel.restoreOriginalField(field) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("restore_field_$field")
                                    ) {
                                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("恢复 $field", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesCurveCard(
    title: String,
    unit: String,
    points: List<Pair<Int, Double>>,
    lineColor: Color
) {
    val minV = points.minOf { it.second }
    val maxV = points.maxOf { it.second }
    val avgV = points.map { it.second }.average()
    BodyOsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                String.format(Locale.US, "均 %.1f · 极值 %.1f~%.1f %s", avgV, minV, maxV, unit),
                style = MaterialTheme.typography.labelSmall,
                color = lineColor
            )
        }
        Spacer(modifier = Modifier.height(BodyOsSpacing.xs))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
        ) {
            val range = (maxV - minV).coerceAtLeast(1.0)
            val pad = 8.dp.toPx()
            val w = (size.width - pad * 2).coerceAtLeast(1f)
            val h = (size.height - pad * 2).coerceAtLeast(1f)
            val path = Path()
            points.forEachIndexed { idx, (_, v) ->
                val x = pad + w * idx.toFloat() / (points.size - 1).coerceAtLeast(1).toFloat()
                val y = pad + h * (1f - ((v - minV) / range).toFloat().coerceIn(0f, 1f))
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            drawLine(
                color = lineColor.copy(alpha = 0.2f),
                start = Offset(pad, size.height - pad),
                end = Offset(size.width - pad, size.height - pad),
                strokeWidth = 1.dp.toPx()
            )
        }
    }
}

private fun formatSec(totalSec: Int): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}
