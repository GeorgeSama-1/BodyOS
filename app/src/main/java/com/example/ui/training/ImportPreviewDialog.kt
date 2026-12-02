package com.example.ui.training

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ingestion.ImportBatchPreview
import com.example.data.ingestion.PreviewMatchKind
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberPulse
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.ElectricCyan
import java.util.Locale

/**
 * Dry-run preview dialog before committing single or multi-file SAF imports (.fit / .gpx / .tcx / .csv).
 * Shows format badge, summary metrics, exact duplicate / cross-source merge / conflict markers, and parse errors.
 */
@Composable
fun ImportPreviewDialog(
    preview: ImportBatchPreview,
    onDismiss: () -> Unit,
    onConfirmImport: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入预览（共 ${preview.items.size} 条）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "新增 ${preview.newCount} · 自动合并 ${preview.mergeCount} · 重复跳过 ${preview.duplicateCount} · 待确认冲突 ${preview.conflictCount}",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                if (preview.parseErrors.isNotEmpty()) {
                    Surface(
                        color = CoralAlert.copy(alpha = 0.12f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text("解析异常文件（已隔离，不影响其他文件）：", style = MaterialTheme.typography.labelSmall, color = CoralAlert)
                            preview.parseErrors.take(5).forEach { err ->
                                Text("• $err", style = MaterialTheme.typography.bodySmall, color = CoralAlert)
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(preview.items) { item ->
                        val badgeColor = when (item.matchKind) {
                            PreviewMatchKind.NEW_RECORD -> MaterialTheme.colorScheme.primary
                            PreviewMatchKind.HIGH_CONFIDENCE_MERGE -> ElectricCyan
                            PreviewMatchKind.EXACT_DUPLICATE, PreviewMatchKind.TOMBSTONED -> MaterialTheme.colorScheme.onSurfaceVariant
                            PreviewMatchKind.UNCERTAIN_CONFLICT -> AmberPulse
                        }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${item.record.dateIso} · ${item.record.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusPill(text = item.formatLabel)
                            }
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%.2f km · 计时 %d 分钟 · 心率 %s",
                                    item.record.distanceMeters / 1000.0,
                                    (item.record.timerDurationSec ?: item.record.elapsedDurationSec ?: 0) / 60,
                                    item.record.avgHrBpm?.let { "$it bpm" } ?: "—"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${item.matchKind.labelZh}${if (item.matchReason.isNotBlank()) " · ${item.matchReason}" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmImport,
                enabled = preview.items.isNotEmpty(),
                modifier = Modifier.testTag("confirm_import_preview_btn")
            ) {
                Text("确认导入")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_import_preview_btn")
            ) {
                Text("取消")
            }
        }
    )
}
