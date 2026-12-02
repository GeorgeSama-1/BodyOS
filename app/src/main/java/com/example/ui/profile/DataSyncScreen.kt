package com.example.ui.profile

import android.content.Context
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.healthconnect.HealthConnectAvailability
import com.example.data.healthconnect.HealthConnectSyncWorker
import com.example.data.ingestion.ImportBatchPreview
import com.example.data.local.entity.DataConflictQueueEntity
import com.example.data.local.entity.ImportBatchEntity
import com.example.data.local.entity.SyncCursorEntity
import com.example.ui.components.BannerTone
import com.example.ui.components.BodyOsBanner
import com.example.ui.components.BodyOsCard
import com.example.ui.components.BodyOsCollapsibleSection
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import com.example.ui.training.ImportPreviewDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DataSyncUiState(
    val hcAvailability: HealthConnectAvailability = HealthConnectAvailability.NOT_SUPPORTED,
    val grantedPermissionsCount: Int = 0,
    val requiredPermissionsCount: Int = 9,
    val isSyncing: Boolean = false,
    val cursors: List<SyncCursorEntity> = emptyList(),
    val pendingConflicts: List<DataConflictQueueEntity> = emptyList(),
    val importBatches: List<ImportBatchEntity> = emptyList(),
    val pendingPreview: ImportBatchPreview? = null,
    val message: String? = null
)

class DataSyncViewModel(private val container: AppContainer) : ViewModel() {

    private val hcStateFlow = MutableStateFlow(
        Triple(HealthConnectAvailability.NOT_SUPPORTED, 0, false)
    )
    private val previewFlow = MutableStateFlow<ImportBatchPreview?>(null)
    private val messageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<DataSyncUiState> = combine(
        hcStateFlow,
        container.importRepository.observeSyncCursors(),
        container.importRepository.observePendingConflicts(),
        container.importRepository.observeImportBatches(),
        combine(previewFlow, messageFlow) { p, m -> p to m }
    ) { (avail, granted, syncing), cursors, conflicts, batches, (preview, msg) ->
        DataSyncUiState(
            hcAvailability = avail,
            grantedPermissionsCount = granted,
            requiredPermissionsCount = container.healthConnectSyncManager.requiredPermissions().size,
            isSyncing = syncing,
            cursors = cursors,
            pendingConflicts = conflicts,
            importBatches = batches,
            pendingPreview = preview,
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DataSyncUiState())

    fun refreshHealthConnectStatus() {
        viewModelScope.launch {
            val avail = container.healthConnectSyncManager.checkAvailability()
            val granted = if (avail == HealthConnectAvailability.AVAILABLE) {
                container.healthConnectSyncManager.getGrantedPermissions().size
            } else 0
            hcStateFlow.value = Triple(avail, granted, false)
        }
    }

    fun triggerHealthConnectSync() {
        viewModelScope.launch {
            val avail = container.healthConnectSyncManager.checkAvailability()
            hcStateFlow.value = hcStateFlow.value.copy(first = avail, third = true)
            val report = container.healthConnectSyncManager.syncAll()
            val granted = container.healthConnectSyncManager.getGrantedPermissions().size
            hcStateFlow.value = Triple(report.availability, granted, false)
            messageFlow.value = report.summaryZh
        }
    }

    fun previewBatchFiles(files: List<Pair<String, ByteArray>>) {
        viewModelScope.launch {
            val preview = withContext(Dispatchers.IO) {
                container.workoutFileImporter.previewFiles(files)
            }
            previewFlow.value = preview
        }
    }

    fun dismissPreview() {
        previewFlow.value = null
    }

    fun commitPendingPreview() {
        val current = previewFlow.value ?: return
        previewFlow.value = null
        viewModelScope.launch {
            val summary = withContext(Dispatchers.IO) {
                container.workoutFileImporter.commitPreview(current)
            }
            messageFlow.value = "导入完成：新增 ${summary.importedCount} · 合并 ${summary.mergedCount} · 跳过 ${summary.skippedCount} · 冲突 ${summary.conflictCount}"
        }
    }

    fun resolveConflict(conflictId: String, resolution: String) {
        viewModelScope.launch {
            val ok = container.importRepository.resolveConflict(conflictId, resolution)
            messageFlow.value = if (ok) "已处理冲突（$resolution）" else "处理冲突失败"
        }
    }

    fun undoImportBatch(batchId: String) {
        viewModelScope.launch {
            val count = container.importRepository.undoImportBatch(batchId)
            messageFlow.value = "已撤销导入批次，清理新增记录 $count 条（保留手动修改记录）"
        }
    }

    fun requiredPermissions(): Set<String> = container.healthConnectSyncManager.requiredPermissions()

    fun togglePeriodicSync(context: Context, enabled: Boolean) {
        if (enabled) {
            HealthConnectSyncWorker.schedulePeriodicSync(context)
            messageFlow.value = "已开启后台每 6 小时自动同步 Health Connect（仅在已授权时静默执行）"
        } else {
            HealthConnectSyncWorker.cancelPeriodicSync(context)
            messageFlow.value = "已关闭后台定期同步"
        }
    }

    fun clearMessage() {
        messageFlow.value = null
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = DataSyncViewModel(container) as T
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataSyncScreen(
    viewModel: DataSyncViewModel,
    onNavigateBack: () -> Unit
) {
    BackHandler(onBack = onNavigateBack)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val semantic = BodyOsThemeTokens.semantic
    var periodicEnabled by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshHealthConnectStatus()
    }

    // Official Health Connect runtime permission launcher
    val hcPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) {
        viewModel.refreshHealthConnectStatus()
    }

    // Zero-permission SAF multi-file picker for .fit / .gpx / .tcx / .csv
    val batchFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val files = uris.mapNotNull { uri ->
                runCatching {
                    var name = "workout.fit"
                    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: name
                    }
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes != null) name to bytes else null
                }.getOrNull()
            }
            if (files.isNotEmpty()) {
                viewModel.previewBatchFiles(files)
            }
        }
    }

    state.pendingPreview?.let { preview ->
        ImportPreviewDialog(
            preview = preview,
            onDismiss = { viewModel.dismissPreview() },
            onConfirmImport = { viewModel.commitPendingPreview() }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("数据同步与多源导入") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("data_sync_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("data_sync_list"),
            contentPadding = PaddingValues(BodyOsSpacing.md),
            verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
        ) {
            state.message?.let { msg ->
                item {
                    BodyOsBanner(
                        message = msg,
                        tone = BannerTone.INFO,
                        onDismiss = { viewModel.clearMessage() }
                    )
                }
            }

            // 1. P0: Health Connect Card
            item {
                BodyOsCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.HealthAndSafety, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Health Connect 自动同步", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusPill(text = state.hcAvailability.labelZh)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "仅请求只读权限（步数、睡眠、静息心率、运动会话与体重），绝不覆写手动修改记录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "已授权只读权限：${state.grantedPermissionsCount} / ${state.requiredPermissionsCount}",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.info
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                if (state.hcAvailability == HealthConnectAvailability.AVAILABLE) {
                                    hcPermissionLauncher.launch(viewModel.requiredPermissions())
                                } else {
                                    viewModel.refreshHealthConnectStatus()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hc_request_permission_btn")
                        ) {
                            Text("授权/检查")
                        }
                        Button(
                            onClick = { viewModel.triggerHealthConnectSync() },
                            enabled = !state.isSyncing,
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("hc_sync_now_btn")
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (state.isSyncing) "同步中..." else "立即同步")
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("后台每 6 小时自动增量同步", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = periodicEnabled,
                            onCheckedChange = {
                                periodicEnabled = it
                                viewModel.togglePeriodicSync(context, it)
                            },
                            modifier = Modifier.testTag("hc_periodic_sync_switch")
                        )
                    }
                    // P2: Sync cursors folded cleanly
                    if (state.cursors.isNotEmpty()) {
                        BodyOsCollapsibleSection(
                            title = "各数据类型同步游标",
                            summaryBadge = "${state.cursors.size} 类",
                            initiallyExpanded = false
                        ) {
                            state.cursors.forEach { c ->
                                Text(
                                    "• ${c.dataTypeKey}: ${c.syncStatus} · 最近同步 ${c.lastSyncedCount} 条${c.lastError?.let { " ($it)" } ?: ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 2. P0: Batch File Import Card
            item {
                BodyOsCard {
                    SectionHeader("批量导入手表文件 (SAF)", "支持高驰 / Garmin .fit、.tcx、.gpx、.csv，导入前自动预览去重")
                    Spacer(modifier = Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = { batchFileLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("batch_import_files_btn")
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("选择 FIT / TCX / GPX / CSV 文件")
                    }
                }
            }

            // 3. Pending Conflicts Queue (highlighted only when non-empty)
            if (state.pendingConflicts.isNotEmpty()) {
                item {
                    SectionHeader("待处理跨源冲突 (${state.pendingConflicts.size})", "中等置信度跨源记录暂停自动合并，由您确认")
                }
                items(state.pendingConflicts, key = { it.id }) { conflict ->
                    BodyOsCard(borderColor = semantic.warning.copy(alpha = 0.6f)) {
                        Text("疑似重复 · 置信度 ${(conflict.matchScore * 100).toInt()}%", style = MaterialTheme.typography.titleSmall, color = semantic.warning)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(conflict.matchReason, style = MaterialTheme.typography.bodySmall)
                        Text("新来源：${conflict.incomingSource} (${conflict.incomingSummaryText})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FilledTonalButton(
                                onClick = { viewModel.resolveConflict(conflict.id, "MERGE_EXISTING") },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("合并", maxLines = 1) }
                            OutlinedButton(
                                onClick = { viewModel.resolveConflict(conflict.id, "KEEP_SEPARATE") },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("保留独立", maxLines = 1) }
                            TextButton(
                                onClick = { viewModel.resolveConflict(conflict.id, "IGNORE") }
                            ) { Text("忽略") }
                        }
                    }
                }
            } else {
                item {
                    BodyOsBanner(
                        message = "跨源冲突队列为空，所有已同步记录状态正常。",
                        tone = BannerTone.SUCCESS
                    )
                }
            }

            // 4. P1: Import Batch History with Undo (collapsed cleanly inside one card with hairline dividers)
            if (state.importBatches.isNotEmpty()) {
                item {
                    BodyOsCard {
                        BodyOsCollapsibleSection(
                            title = "导入批次历史与撤销",
                            subtitle = "支持一键撤销未手工修改的新增导入记录",
                            summaryBadge = "${state.importBatches.size} 批",
                            initiallyExpanded = state.pendingConflicts.isEmpty() && state.importBatches.size <= 5,
                            showTopDivider = false
                        ) {
                            val visibleBatches = state.importBatches.take(15)
                            visibleBatches.forEachIndexed { idx, batch ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${batch.source} · ${batch.status}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                                        Text(
                                            "新增 ${batch.importedCount} · 合并 ${batch.mergedCount} · 跳过 ${batch.skippedCount} · 冲突 ${batch.conflictCount}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (batch.status != "UNDONE" && batch.importedCount > 0) {
                                        OutlinedButton(
                                            onClick = { viewModel.undoImportBatch(batch.id) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.testTag("undo_batch_${batch.id}")
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("撤销")
                                        }
                                    }
                                }
                                if (idx < visibleBatches.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
