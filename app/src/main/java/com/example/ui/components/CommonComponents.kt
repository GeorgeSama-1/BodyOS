package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BodyOsRadius
import com.example.ui.theme.BodyOsThemeTokens
import com.example.ui.theme.MetricCompactStyle
import com.example.ui.theme.MetricNumberStyle

/**
 * Tactile precision card with top-edge specular rim lighting, subtle vertical surface sheen,
 * light-mode floating shadow lift, and optional ambient corner glow for hero focal cards.
 */
@Composable
fun BodyOsCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color? = null,
    isHero: Boolean = false,
    accentGlow: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val surfaceTokens = BodyOsThemeTokens.surface
    val shape = MaterialTheme.shapes.medium
    val borderBrush = if (borderColor != null) {
        Brush.verticalGradient(
            colors = listOf(
                borderColor.copy(alpha = 0.78f),
                borderColor.copy(alpha = 0.28f)
            )
        )
    } else if (isHero) {
        Brush.verticalGradient(
            colors = listOf(
                MaterialTheme.colorScheme.primary.copy(alpha = if (surfaceTokens.isDark) 0.28f else 0.22f),
                surfaceTokens.borderSpecularBottom
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                surfaceTokens.borderSpecularTop,
                surfaceTokens.borderSpecularBottom
            )
        )
    }

    val clickMod = if (onClick != null) {
        modifier.clip(shape).clickable(onClick = onClick)
    } else {
        modifier
    }

    Surface(
        modifier = clickMod,
        shape = shape,
        color = containerColor,
        shadowElevation = if (isHero && !surfaceTokens.isDark) 3.dp else surfaceTokens.cardElevation,
        border = BorderStroke(if (isHero) 1.dp else 0.85.dp, borderBrush)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    // Subtle top-to-bottom material sheen
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                surfaceTokens.cardTopSheen,
                                Color.Transparent,
                                surfaceTokens.cardBottomShade
                            )
                        )
                    )
                    // Ambient corner glow for Hero cards or explicitly accented cards
                    val glowColor = accentGlow ?: if (isHero) surfaceTokens.heroGlowPrimary else null
                    if (glowColor != null && size.maxDimension > 0f) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(glowColor, Color.Transparent),
                                center = Offset(size.width * 0.92f, size.height * 0.08f),
                                radius = size.maxDimension * 0.78f
                            )
                        )
                    }
                    if (isHero && size.maxDimension > 0f) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(surfaceTokens.heroGlowSecondary, Color.Transparent),
                                center = Offset(size.width * 0.08f, size.height * 0.95f),
                                radius = size.maxDimension * 0.6f
                            )
                        )
                    }
                }
                .padding(16.dp),
            content = content
        )
    }
}

/**
 * Precision rounded-square icon medallion with soft accent tint and subtle hairline border.
 */
@Composable
fun BodyOsIconBadge(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    cornerRadius: Dp = 10.dp,
    contentDescription: String? = null
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        tint.copy(alpha = 0.18f),
                        tint.copy(alpha = 0.09f)
                    )
                )
            )
            .border(0.75.dp, tint.copy(alpha = 0.24f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Sleek luminous rounded-capsule progress bar with recessed track and gradient fill.
 */
@Composable
fun BodyOsProgressBar(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 7.dp,
    trackColor: Color = BodyOsThemeTokens.surface.trackRecessed
) {
    val clamped = progress.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val radius = size.height / 2f
        val cr = CornerRadius(radius, radius)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = cr
        )
        if (clamped > 0f) {
            val fillWidth = (size.width * clamped).coerceAtLeast(size.height)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        color.copy(alpha = 0.78f),
                        color
                    ),
                    startX = 0f,
                    endX = fillWidth
                ),
                topLeft = Offset.Zero,
                size = Size(fillWidth, size.height),
                cornerRadius = cr
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (actionLabel != null && onActionClick != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onActionClick)
                    .minimumInteractiveComponentSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(BodyOsRadius.pill),
        border = BorderStroke(0.75.dp, contentColor.copy(alpha = 0.22f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.5.dp)
        )
    }
}

@Composable
fun KpiTile(
    label: String,
    value: String,
    unit: String = "",
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    BodyOsCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = MetricCompactStyle,
                color = accentColor,
                maxLines = 1
            )
            if (unit.isNotBlank()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
        }
    }
}

@Composable
fun QuickActionChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTagName: String,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val surfaceTokens = BodyOsThemeTokens.surface
    val shape = MaterialTheme.shapes.medium
    Surface(
        modifier = modifier
            .testTag(testTagName)
            .clip(shape)
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize(),
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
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
                }
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.24f),
                                accentColor.copy(alpha = 0.08f)
                            )
                        )
                    )
                    .border(0.75.dp, accentColor.copy(alpha = 0.28f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Large one-handed stepper built for in-workout weight/reps adjustments (>= 48dp targets).
 */
@Composable
fun LargeMetricStepper(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    decTag: String,
    incTag: String,
    modifier: Modifier = Modifier
) {
    val surfaceTokens = BodyOsThemeTokens.surface
    val trackShape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .clip(trackShape)
            .background(surfaceTokens.trackRecessed)
            .border(0.75.dp, surfaceTokens.borderSpecularTop, trackShape)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(
            modifier = Modifier
                .testTag(decTag)
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onDecrement),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(0.75.dp, surfaceTokens.borderSpecularTop),
            shadowElevation = if (surfaceTokens.isDark) 0.dp else 1.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Remove,
                    contentDescription = "减少$label",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = valueText,
                style = MetricCompactStyle,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Surface(
            modifier = Modifier
                .testTag(incTag)
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onIncrement),
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            shadowElevation = if (surfaceTokens.isDark) 0.dp else 1.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "增加$label",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun EmptyStateBanner(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    BodyOsCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BodyOsIconBadge(
                icon = icon,
                tint = MaterialTheme.colorScheme.primary,
                size = 40.dp,
                iconSize = 20.dp,
                cornerRadius = 12.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun HeroMetricRow(
    primaryLabel: String,
    primaryValue: String,
    primaryUnit: String,
    secondaryText: String
) {
    Column {
        Text(
            text = primaryLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = primaryValue,
                style = MetricNumberStyle,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = primaryUnit,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        Text(
            text = secondaryText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Tactile machined capsule date navigator with subtle specular hairline border and today dot indicator.
 */
@Composable
fun DateNavigatorBar(
    dateIso: String,
    todayIso: String,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onJumpToday: () -> Unit,
    modifier: Modifier = Modifier
) {
    val surfaceTokens = BodyOsThemeTokens.surface
    val dowLabel = com.example.domain.engine.DateUtils.dayOfWeekLabelZh(
        com.example.domain.engine.DateUtils.dayOfWeekIso(dateIso)
    )
    val isToday = dateIso == todayIso
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(BodyOsRadius.lg),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = surfaceTokens.cardElevation,
        border = BorderStroke(
            0.85.dp,
            Brush.verticalGradient(
                listOf(surfaceTokens.borderSpecularTop, surfaceTokens.borderSpecularBottom)
            )
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onPrevDay,
                modifier = Modifier.testTag("date_nav_prev")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "前一天",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isToday) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
                Text(
                    text = "$dateIso · $dowLabel",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!isToday) {
                    StatusPill(
                        text = "回今天",
                        modifier = Modifier
                            .testTag("date_nav_jump_today")
                            .clickable(onClick = onJumpToday)
                    )
                }
            }
            IconButton(
                onClick = onNextDay,
                modifier = Modifier.testTag("date_nav_next")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "后一天",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun SuggestionCard(
    suggestion: com.example.data.local.entity.AdjustmentSuggestionEntity,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    modifier: Modifier = Modifier
) {
    BodyOsCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
        accentGlow = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("待确认调整建议", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            StatusPill(
                text = if (suggestion.suggestedDeltaKcal == 0) "建议维持"
                else "${if (suggestion.suggestedDeltaKcal > 0) "+" else ""}${suggestion.suggestedDeltaKcal} kcal"
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(suggestion.triggerCondition, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(4.dp))
        Text(suggestion.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        if (suggestion.analysisWindowLabel.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "分析窗口：${suggestion.analysisWindowLabel} · 饮食完整度 ${suggestion.dataCompletenessPct}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        suggestion.riskWarning?.let { warn ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "风险提示：$warn",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onAccept,
                modifier = Modifier.weight(1f).testTag("today_accept_suggestion_btn")
            ) {
                Text(if (suggestion.suggestedDeltaKcal == 0) "确认已知" else "采纳并更新")
            }
            OutlinedButton(
                onClick = onReject,
                modifier = Modifier.weight(1f).testTag("today_reject_suggestion_btn")
            ) {
                Text("暂不采纳")
            }
        }
    }
}

@Composable
fun ErrorStateBanner(
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    BodyOsCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) {
                    Text("重试")
                }
            }
        }
    }
}
