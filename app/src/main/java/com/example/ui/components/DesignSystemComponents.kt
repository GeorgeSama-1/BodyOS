package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.engine.DateUtils
import com.example.ui.theme.BodyOsRadius
import com.example.ui.theme.BodyOsSpacing
import com.example.ui.theme.BodyOsThemeTokens
import com.example.ui.theme.MetricCompactStyle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Restrained studio-grade atmospheric radial backdrop applied to the root navigation canvas.
 * Adds subtle architectural depth without adding visual clutter or affecting readability.
 */
fun Modifier.bodyOsScreenBackdrop(): Modifier = composed {
    val surfaceTokens = BodyOsThemeTokens.surface
    val bgColor = MaterialTheme.colorScheme.background
    this.drawBehind {
        drawRect(bgColor)
        if (size.maxDimension > 0f) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(surfaceTokens.screenBackdropGlow, Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.04f),
                    radius = size.width * 0.95f
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(surfaceTokens.screenBackdropSecondaryGlow, Color.Transparent),
                    center = Offset(size.width * 0.10f, size.height * 0.16f),
                    radius = size.width * 0.72f
                )
            )
        }
    }
}

enum class BannerTone {
    INFO,
    SUCCESS,
    WARNING,
    ERROR
}

/**
 * Unified dismissible feedback / status banner with leading semantic accent bar & specular border.
 */
@Composable
fun BodyOsBanner(
    message: String,
    modifier: Modifier = Modifier,
    tone: BannerTone = BannerTone.INFO,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null
) {
    val semantic = BodyOsThemeTokens.semantic
    val containerColor = when (tone) {
        BannerTone.INFO -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        BannerTone.SUCCESS -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        BannerTone.WARNING -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
        BannerTone.ERROR -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
    }
    val accentColor = when (tone) {
        BannerTone.INFO -> semantic.info
        BannerTone.SUCCESS -> semantic.positive
        BannerTone.WARNING -> semantic.warning
        BannerTone.ERROR -> semantic.danger
    }
    val icon = when (tone) {
        BannerTone.WARNING, BannerTone.ERROR -> Icons.Default.WarningAmber
        else -> Icons.Default.Info
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        shape = RoundedCornerShape(BodyOsRadius.md),
        border = BorderStroke(
            0.85.dp,
            Brush.verticalGradient(
                listOf(accentColor.copy(alpha = 0.48f), accentColor.copy(alpha = 0.18f))
            )
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BodyOsSpacing.sm, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(accentColor)
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(actionLabel, style = MaterialTheme.typography.labelMedium)
                }
            }
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "关闭提示",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Clean Material 3 segmented control styled with bespoke BodyOS tonal contrast & crisp borders.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> BodyOsSegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    optionTestTag: ((T) -> String)? = null
) {
    val segColors = SegmentedButtonDefaults.colors(
        activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
        activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        activeBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
        inactiveContainerColor = MaterialTheme.colorScheme.surface,
        inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant
    )
    SingleChoiceSegmentedButtonRow(
        modifier = modifier.fillMaxWidth()
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            val itemMod = if (optionTestTag != null) {
                Modifier.testTag(optionTestTag(option))
            } else {
                Modifier
            }
            SegmentedButton(
                selected = isSelected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                colors = segColors,
                icon = {},
                modifier = itemMod
            ) {
                Text(
                    text = labelProvider(option),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Material 3 ExposedDropdownMenu selector for 4+ fixed enum or categorical options.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> BodyOsDropdownField(
    label: String,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    subtitleProvider: ((T) -> String?)? = null,
    fieldTestTag: String? = null,
    optionTestTag: ((T) -> String)? = null
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = labelProvider(selected),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            supportingText = supportingText?.let { { Text(it) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            singleLine = true,
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                val sub = subtitleProvider?.invoke(option)
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = labelProvider(option),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (option == selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (option == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            if (!sub.isNullOrBlank()) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                    modifier = if (optionTestTag != null) Modifier.testTag(optionTestTag(option)) else Modifier
                )
            }
        }
    }
}

/**
 * Interactive Date Picker field backed by Material 3 DatePickerDialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BodyOsDatePickerField(
    label: String,
    dateIso: String,
    onDateChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTagName: String? = null,
    showQuickPresets: Boolean = true
) {
    var showPicker by remember { mutableStateOf(false) }
    val displayText = remember(dateIso) {
        val dow = runCatching {
            DateUtils.dayOfWeekLabelZh(DateUtils.dayOfWeekIso(dateIso))
        }.getOrNull()
        if (dow != null) "$dateIso · $dow" else dateIso
    }

    if (showPicker) {
        val initialMillis = remember(dateIso) {
            runCatching {
                LocalDate.parse(dateIso).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }.getOrElse {
                LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            onDateChange(picked.toString())
                        }
                        showPicker = false
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text("取消")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = displayText,
                onValueChange = {},
                readOnly = true,
                label = { Text(label) },
                trailingIcon = {
                    IconButton(onClick = { showPicker = true }) {
                        Icon(
                            imageVector = Icons.Default.CalendarToday,
                            contentDescription = "选择日期",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(BodyOsRadius.sm))
                    .clickable { showPicker = true }
            )
        }
        if (showQuickPresets) {
            val today = DateUtils.todayIso()
            val yesterday = DateUtils.plusDays(today, -1)
            val monday = runCatching {
                LocalDate.parse(today).with(java.time.DayOfWeek.MONDAY).toString()
            }.getOrDefault(today)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickPresetTag("今天", selected = dateIso == today) { onDateChange(today) }
                QuickPresetTag("昨天", selected = dateIso == yesterday) { onDateChange(yesterday) }
                if (monday != today && monday != yesterday) {
                    QuickPresetTag("本周一", selected = dateIso == monday) { onDateChange(monday) }
                }
            }
        }
    }
}

@Composable
private fun QuickPresetTag(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(BodyOsRadius.pill))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(BodyOsRadius.pill),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            0.75.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

/**
 * Progressive Disclosure section (P1 / P2):
 * Clean collapsible header with optional collapsed summary badge and animated content body.
 */
@Composable
fun BodyOsCollapsibleSection(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    summaryBadge: String? = null,
    initiallyExpanded: Boolean = false,
    forceExpandKey: Any? = null,
    headerTestTag: String? = null,
    showTopDivider: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val surfaceTokens = BodyOsThemeTokens.surface
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    LaunchedEffect(forceExpandKey) {
        if (forceExpandKey != null && forceExpandKey != false) {
            expanded = true
        }
    }
    val rotation by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "chevron")

    Column(modifier = modifier.fillMaxWidth()) {
        if (showTopDivider) {
            HorizontalDivider(color = surfaceTokens.dividerHairline)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(BodyOsRadius.sm))
                .clickable { expanded = !expanded }
                .then(if (headerTestTag != null) Modifier.testTag(headerTestTag) else Modifier)
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!expanded && !summaryBadge.isNullOrBlank()) {
                    StatusPill(
                        text = summaryBadge,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "收起$title" else "展开$title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(rotation)
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = BodyOsSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm),
                content = content
            )
        }
    }
}

/**
 * Keyboard-safe standardized ModalBottomSheet with refined drag handle and tonal sticky footer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BodyOsFormBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    subtitle: String? = null,
    dismissText: String = "取消",
    confirmEnabled: Boolean = true,
    confirmTestTag: String? = null,
    dismissTestTag: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val surfaceTokens = BodyOsThemeTokens.surface
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = BodyOsRadius.sheet, topEnd = BodyOsRadius.sheet),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Sticky Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BodyOsSpacing.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "关闭",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.height(BodyOsSpacing.xs))
            HorizontalDivider(color = surfaceTokens.dividerHairline)

            // Scrollable Form Body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = BodyOsSpacing.md, vertical = BodyOsSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm),
                content = content
            )

            // Sticky Bottom Action Bar
            HorizontalDivider(color = surfaceTokens.dividerHairline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    .padding(horizontal = BodyOsSpacing.md, vertical = BodyOsSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (dismissTestTag != null) Modifier.testTag(dismissTestTag) else Modifier)
                ) {
                    Text(dismissText)
                }
                Button(
                    onClick = onConfirm,
                    enabled = confirmEnabled,
                    modifier = Modifier
                        .weight(1.4f)
                        .then(if (confirmTestTag != null) Modifier.testTag(confirmTestTag) else Modifier)
                ) {
                    Text(confirmText)
                }
            }
        }
    }
}

data class BodyOsMenuAction(
    val label: String,
    val icon: ImageVector? = null,
    val isDestructive: Boolean = false,
    val testTag: String? = null,
    val onClick: () -> Unit
)

/**
 * Compact overflow menu (MoreVert) for P1/P2 low-frequency actions.
 */
@Composable
fun BodyOsOverflowMenu(
    actions: List<BodyOsMenuAction>,
    modifier: Modifier = Modifier,
    contentDescription: String = "更多操作",
    buttonTestTag: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = if (buttonTestTag != null) Modifier.testTag(buttonTestTag) else Modifier
        ) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = action.label,
                            color = if (action.isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    leadingIcon = action.icon?.let { ic ->
                        {
                            Icon(
                                imageVector = ic,
                                contentDescription = null,
                                tint = if (action.isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        action.onClick()
                    },
                    modifier = if (action.testTag != null) Modifier.testTag(action.testTag) else Modifier
                )
            }
        }
    }
}

/**
 * Tactile grouped list container with top-edge specular rim lighting and light-mode elevation,
 * designed to hold multiple BodyOsSettingsRows without card-inside-card nesting.
 */
@Composable
fun BodyOsGroupedList(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit
) {
    val surfaceTokens = BodyOsThemeTokens.surface
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        shadowElevation = surfaceTokens.cardElevation,
        border = BorderStroke(
            0.85.dp,
            Brush.verticalGradient(
                listOf(surfaceTokens.borderSpecularTop, surfaceTokens.borderSpecularBottom)
            )
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(
                            listOf(surfaceTokens.cardTopSheen, Color.Transparent, surfaceTokens.cardBottomShade)
                        )
                    )
                },
            content = content
        )
    }
}

/**
 * Standard list / settings navigation row with tactile rounded-square leading icon badge,
 * title, subtitle, trailing badge, and chevron.
 */
@Composable
fun BodyOsSettingsRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    leadingTint: Color = MaterialTheme.colorScheme.primary,
    trailingBadge: String? = null,
    trailingBadgeColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    trailingBadgeTextColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    showChevron: Boolean = true,
    showBottomDivider: Boolean = true
) {
    val surfaceTokens = BodyOsThemeTokens.surface
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = BodyOsSpacing.md, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BodyOsSpacing.sm)
        ) {
            if (leadingIcon != null) {
                BodyOsIconBadge(
                    icon = leadingIcon,
                    tint = leadingTint,
                    size = 34.dp,
                    iconSize = 18.dp,
                    cornerRadius = 10.dp
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!trailingBadge.isNullOrBlank()) {
                StatusPill(
                    text = trailingBadge,
                    containerColor = trailingBadgeColor,
                    contentColor = trailingBadgeTextColor
                )
            }
            if (showChevron) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (showBottomDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = if (leadingIcon != null) 62.dp else 16.dp),
                color = surfaceTokens.dividerHairline
            )
        }
    }
}

/**
 * Interactive range slider row for bounded ratings & scales (RPE 1-10, soreness 1-5, sleep hours).
 */
@Composable
fun BodyOsSliderRow(
    label: String,
    value: Float,
    valueText: String,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                if (!hint.isNullOrBlank()) {
                    Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                text = valueText,
                style = MetricCompactStyle,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

data class MetricStripItem(
    val label: String,
    val value: String,
    val accent: Color? = null
)

/**
 * High-signal horizontal metric strip (2-4 KPIs) with subtle vertical telemetry dividers.
 */
@Composable
fun BodyOsMetricStrip(
    items: List<MetricStripItem>,
    modifier: Modifier = Modifier
) {
    val surfaceTokens = BodyOsThemeTokens.surface
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { idx, item ->
            if (idx > 0) {
                VerticalDivider(
                    modifier = Modifier
                        .height(26.dp)
                        .padding(horizontal = 4.dp),
                    thickness = 0.75.dp,
                    color = surfaceTokens.dividerHairline
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = if (idx == 0) Alignment.Start else if (idx == items.lastIndex) Alignment.End else Alignment.CenterHorizontally
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = item.value,
                    style = MetricCompactStyle,
                    color = item.accent ?: MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
