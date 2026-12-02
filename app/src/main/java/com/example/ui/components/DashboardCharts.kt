package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BodyOsRadius
import com.example.ui.theme.BodyOsThemeTokens
import com.example.ui.theme.MetricCompactStyle
import com.example.ui.theme.MetricNumberStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun CalorieRingGauge(
    consumedKcal: Double,
    targetKcal: Int,
    modifier: Modifier = Modifier
) {
    val semantic = BodyOsThemeTokens.semantic
    val surfaceTokens = BodyOsThemeTokens.surface
    val progress = if (targetKcal > 0) (consumedKcal / targetKcal).toFloat().coerceIn(0f, 1.25f) else 0f
    val clampedProgress = progress.coerceIn(0f, 1f)
    val remaining = targetKcal - consumedKcal.roundToInt()
    val isOver = remaining < 0
    val ringColor = if (isOver) semantic.danger else MaterialTheme.colorScheme.primary
    val trackColor = surfaceTokens.trackRecessed
    val innerRimColor = surfaceTokens.borderSpecularTop

    Box(
        modifier = modifier.size(138.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 11.dp.toPx()
            val glowStroke = 17.dp.toPx()
            val inset = glowStroke / 2f
            val arcSize = Size(size.width - glowStroke, size.height - glowStroke)
            val startAngle = 135f
            val totalSweep = 270f
            val activeSweep = totalSweep * clampedProgress

            // Subtle inner dial rim
            drawCircle(
                color = innerRimColor.copy(alpha = 0.35f),
                radius = (arcSize.width / 2f) - stroke * 0.85f,
                style = Stroke(width = 0.75.dp.toPx())
            )

            // Recessed background track
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )

            if (activeSweep > 0.5f) {
                // Soft ambient halo beneath active arc
                drawArc(
                    color = ringColor.copy(alpha = if (surfaceTokens.isDark) 0.18f else 0.14f),
                    startAngle = startAngle,
                    sweepAngle = activeSweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = glowStroke, cap = StrokeCap.Round)
                )

                // Crisp primary luminous arc
                drawArc(
                    brush = Brush.linearGradient(
                        colors = listOf(ringColor.copy(alpha = 0.72f), ringColor),
                        start = Offset(0f, size.height),
                        end = Offset(size.width, 0f)
                    ),
                    startAngle = startAngle,
                    sweepAngle = activeSweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )

                // Precision specular tip dot at leading edge of arc
                val tipAngleRad = ((startAngle + activeSweep) * PI / 180.0)
                val radius = arcSize.width / 2f
                val cx = size.width / 2f + (radius * cos(tipAngleRad)).toFloat()
                val cy = size.height / 2f + (radius * sin(tipAngleRad)).toFloat()
                drawCircle(
                    color = Color.White.copy(alpha = if (surfaceTokens.isDark) 0.88f else 0.92f),
                    radius = 2.6.dp.toPx(),
                    center = Offset(cx, cy)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (isOver) "超出" else "剩余",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${kotlin.math.abs(remaining)}",
                style = MetricNumberStyle,
                color = if (isOver) semantic.danger else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "kcal",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun MacroProgressBars(
    proteinG: Double,
    proteinTargetG: Int,
    carbsG: Double,
    carbsTargetG: Int,
    fatG: Double,
    fatTargetG: Int,
    modifier: Modifier = Modifier
) {
    val semantic = BodyOsThemeTokens.semantic
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MacroBarItem("蛋白质", proteinG, proteinTargetG, semantic.carbs)
        MacroBarItem("碳水", carbsG, carbsTargetG, semantic.protein)
        MacroBarItem("脂肪", fatG, fatTargetG, semantic.fat)
    }
}

@Composable
private fun MacroBarItem(
    label: String,
    current: Double,
    target: Int,
    color: Color
) {
    val ratio = if (target > 0) (current / target).toFloat().coerceIn(0f, 1f) else 0f
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(color)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = String.format(Locale.US, "%.0f / %dg", current, target),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        BodyOsProgressBar(
            progress = ratio,
            color = color,
            height = 7.dp
        )
    }
}

data class ChartPoint(
    val label: String,
    val primaryValue: Double,
    val secondaryValue: Double? = null
)

@Composable
fun TrendLineChart(
    title: String,
    subtitle: String,
    points: List<ChartPoint>,
    unit: String,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = BodyOsThemeTokens.semantic.info,
    primaryLegend: String = "实测",
    secondaryLegend: String? = null,
    modifier: Modifier = Modifier
) {
    val surfaceTokens = BodyOsThemeTokens.surface
    var selectedIdx by remember(points) {
        mutableStateOf<Int?>(null)
    }
    val inspected = selectedIdx?.let { points.getOrNull(it) } ?: points.lastOrNull()
    val focusIndex = selectedIdx ?: points.lastIndex.takeIf { it >= 0 }

    BodyOsCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (inspected != null) {
                Surface(
                    shape = RoundedCornerShape(BodyOsRadius.sm),
                    color = primaryColor.copy(alpha = if (surfaceTokens.isDark) 0.12f else 0.08f),
                    border = BorderStroke(0.75.dp, primaryColor.copy(alpha = 0.25f))
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1f %s", inspected.primaryValue, unit),
                            style = MetricCompactStyle,
                            color = primaryColor
                        )
                        val secText = inspected.secondaryValue?.let {
                            String.format(Locale.US, "%s %.1f", secondaryLegend ?: "均值", it)
                        }
                        Text(
                            text = listOfNotNull(inspected.label, secText).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        if (points.isEmpty()) {
            Text(
                text = "当前时间范围内暂无记录，持续记录后将自动绘制趋势。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 24.dp)
            )
        } else {
            val allVals = points.flatMap { listOfNotNull(it.primaryValue, it.secondaryValue) }
            val minVal = (allVals.minOrNull() ?: 0.0) - 0.5
            val maxVal = (allVals.maxOrNull() ?: 1.0) + 0.5
            val range = (maxVal - minVal).coerceAtLeast(1.0)
            val gridColor = surfaceTokens.dividerHairline
            val surfaceBg = MaterialTheme.colorScheme.surface

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .pointerInput(points) {
                        detectTapGestures { tap ->
                            if (points.size == 1) {
                                selectedIdx = 0
                            } else if (points.size > 1) {
                                val padX = 12.dp.toPx()
                                val plotW = (size.width - padX * 2).coerceAtLeast(1f)
                                val normX = ((tap.x - padX) / plotW).coerceIn(0f, 1f)
                                selectedIdx = (normX * (points.size - 1)).roundToInt().coerceIn(0, points.lastIndex)
                            }
                        }
                    }
            ) {
                val padX = 12.dp.toPx()
                val padY = 14.dp.toPx()
                val plotW = (size.width - padX * 2).coerceAtLeast(1f)
                val plotH = (size.height - padY * 2).coerceAtLeast(1f)
                val bottomY = size.height - padY

                for (i in 0..2) {
                    val y = padY + plotH * i / 2f
                    drawLine(
                        color = gridColor,
                        start = Offset(padX, y),
                        end = Offset(size.width - padX, y),
                        strokeWidth = 0.85.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f))
                    )
                }

                fun xFor(idx: Int): Float {
                    if (points.size <= 1) return padX + plotW / 2f
                    return padX + plotW * idx.toFloat() / (points.size - 1).toFloat()
                }

                fun yFor(v: Double): Float {
                    val norm = ((v - minVal) / range).toFloat().coerceIn(0f, 1f)
                    return padY + plotH * (1f - norm)
                }

                // Vertical cursor guide for active point
                focusIndex?.let { sIdx ->
                    if (sIdx in points.indices) {
                        val sx = xFor(sIdx)
                        drawLine(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = 0.05f),
                                    primaryColor.copy(alpha = 0.42f),
                                    primaryColor.copy(alpha = 0.05f)
                                ),
                                startY = padY,
                                endY = bottomY
                            ),
                            start = Offset(sx, padY),
                            end = Offset(sx, bottomY),
                            strokeWidth = 1.25.dp.toPx()
                        )
                    }
                }

                if (points.size >= 2) {
                    val linePath = Path()
                    val coords = points.mapIndexed { i, pt -> Offset(xFor(i), yFor(pt.primaryValue)) }
                    linePath.moveTo(coords.first().x, coords.first().y)
                    for (i in 0 until coords.lastIndex) {
                        val p0 = coords[i]
                        val p1 = coords[i + 1]
                        val midX = (p0.x + p1.x) / 2f
                        linePath.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                    }

                    // Soft luminous vertical area fill beneath curve
                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(coords.last().x, bottomY)
                        lineTo(coords.first().x, bottomY)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = if (surfaceTokens.isDark) 0.24f else 0.16f),
                                Color.Transparent
                            ),
                            startY = padY,
                            endY = bottomY
                        )
                    )

                    drawPath(
                        path = linePath,
                        color = primaryColor,
                        style = Stroke(
                            width = 2.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                val secPoints = points.mapIndexedNotNull { i, p -> p.secondaryValue?.let { Offset(xFor(i), yFor(it)) } }
                if (secPoints.size >= 2) {
                    val path2 = Path()
                    path2.moveTo(secPoints.first().x, secPoints.first().y)
                    for (i in 0 until secPoints.lastIndex) {
                        val p0 = secPoints[i]
                        val p1 = secPoints[i + 1]
                        val midX = (p0.x + p1.x) / 2f
                        path2.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                    }
                    drawPath(
                        path = path2,
                        color = secondaryColor.copy(alpha = 0.9f),
                        style = Stroke(
                            width = 1.8.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // Data nodes: clean subtle dots + glowing double-ring focus node
                points.forEachIndexed { i, pt ->
                    val center = Offset(xFor(i), yFor(pt.primaryValue))
                    val isFocus = focusIndex == i
                    if (isFocus) {
                        drawCircle(
                            color = primaryColor.copy(alpha = 0.22f),
                            radius = 9.5.dp.toPx(),
                            center = center
                        )
                        drawCircle(
                            color = surfaceBg,
                            radius = 5.5.dp.toPx(),
                            center = center
                        )
                        drawCircle(
                            color = primaryColor,
                            radius = 3.8.dp.toPx(),
                            center = center
                        )
                    } else if (points.size <= 16) {
                        drawCircle(
                            color = surfaceBg,
                            radius = 3.6.dp.toPx(),
                            center = center
                        )
                        drawCircle(
                            color = primaryColor.copy(alpha = 0.85f),
                            radius = 2.3.dp.toPx(),
                            center = center
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = points.first().label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(text = "● $primaryLegend", style = MaterialTheme.typography.labelSmall, color = primaryColor)
                    if (secondaryLegend != null) {
                        Text(text = "━ $secondaryLegend", style = MaterialTheme.typography.labelSmall, color = secondaryColor)
                    }
                }
                Text(
                    text = points.last().label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "点击图表数据点可查看具体数值",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
fun BarMetricChart(
    title: String,
    subtitle: String,
    bars: List<Pair<String, Double>>,
    unit: String,
    barColor: Color = BodyOsThemeTokens.semantic.info,
    referenceLineValue: Double? = null,
    modifier: Modifier = Modifier
) {
    val surfaceTokens = BodyOsThemeTokens.surface
    var selectedIdx by remember(bars) {
        mutableStateOf<Int?>(null)
    }
    val inspected = selectedIdx?.let { bars.getOrNull(it) }

    BodyOsCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            inspected?.let { (lbl, v) ->
                Surface(
                    shape = RoundedCornerShape(BodyOsRadius.sm),
                    color = barColor.copy(alpha = if (surfaceTokens.isDark) 0.14f else 0.10f),
                    border = BorderStroke(0.75.dp, barColor.copy(alpha = 0.28f))
                ) {
                    Text(
                        text = "$lbl · ${if (v >= 100) "${v.roundToInt()}" else String.format(Locale.US, "%.1f", v)} $unit",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = barColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        if (bars.isEmpty()) {
            Text(
                text = "暂无统计数据",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 20.dp)
            )
        } else {
            val maxVal = maxOf(bars.maxOf { it.second }, referenceLineValue ?: 0.0, 1.0) * 1.15
            val refColor = MaterialTheme.colorScheme.primary
            val baselineColor = surfaceTokens.dividerHairline
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(136.dp)
                    .pointerInput(bars) {
                        detectTapGestures { tap ->
                            if (bars.isNotEmpty() && size.width > 0) {
                                val slotW = size.width / bars.size.toFloat()
                                selectedIdx = (tap.x / slotW).toInt().coerceIn(0, bars.lastIndex)
                            }
                        }
                    }
            ) {
                val count = bars.size
                val slotW = size.width / count.toFloat()
                val barW = (slotW * 0.54f).coerceIn(8.dp.toPx(), 34.dp.toPx())

                // Subtle bottom baseline
                drawLine(
                    color = baselineColor,
                    start = Offset(0f, size.height - 0.5.dp.toPx()),
                    end = Offset(size.width, size.height - 0.5.dp.toPx()),
                    strokeWidth = 1.dp.toPx()
                )

                bars.forEachIndexed { idx, (_, value) ->
                    val frac = (value / maxVal).toFloat().coerceIn(0f, 1f)
                    val barH = (size.height * frac).coerceAtLeast(if (value > 0) 4.dp.toPx() else 0f)
                    val left = idx * slotW + (slotW - barW) / 2f
                    val top = size.height - barH
                    val isSel = selectedIdx == idx
                    val alphaMul = if (selectedIdx == null || isSel) 1f else 0.36f
                    if (barH > 0f) {
                        if (isSel) {
                            drawRoundRect(
                                color = barColor.copy(alpha = 0.2f),
                                topLeft = Offset(left - 2.dp.toPx(), top - 2.dp.toPx()),
                                size = Size(barW + 4.dp.toPx(), barH + 2.dp.toPx()),
                                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                            )
                        }
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    barColor.copy(alpha = 1f * alphaMul),
                                    barColor.copy(alpha = 0.48f * alphaMul)
                                ),
                                startY = top,
                                endY = size.height
                            ),
                            topLeft = Offset(left, top),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )
                    }
                }
                if (referenceLineValue != null && referenceLineValue > 0.0) {
                    val refY = size.height * (1f - (referenceLineValue / maxVal).toFloat().coerceIn(0f, 1f))
                    drawLine(
                        color = refColor.copy(alpha = 0.85f),
                        start = Offset(0f, refY),
                        end = Offset(size.width, refY),
                        strokeWidth = 1.35.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                bars.take(7).forEach { (label, v) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (v >= 100) "${v.roundToInt()}" else String.format(Locale.US, "%.1f", v),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (referenceLineValue != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "虚线参考：${referenceLineValue.roundToInt()} $unit",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun ScatterPlotChart(
    points: List<Pair<Double, Double>>,
    xAxisLabel: String,
    yAxisLabel: String,
    pointColor: Color = BodyOsThemeTokens.semantic.info,
    modifier: Modifier = Modifier
) {
    if (points.size < 2) return
    val minX = points.minOf { it.first }
    val maxX = points.maxOf { it.first }
    val minY = points.minOf { it.second }
    val maxY = points.maxOf { it.second }
    val rangeX = (maxX - minX).coerceAtLeast(0.01)
    val rangeY = (maxY - minY).coerceAtLeast(0.01)
    val axisColor = BodyOsThemeTokens.surface.dividerHairline

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(94.dp)
        ) {
            val pad = 10.dp.toPx()
            val w = (size.width - pad * 2).coerceAtLeast(1f)
            val h = (size.height - pad * 2).coerceAtLeast(1f)
            drawLine(axisColor, Offset(pad, size.height - pad), Offset(size.width - pad, size.height - pad), 1.dp.toPx())
            drawLine(axisColor, Offset(pad, pad), Offset(pad, size.height - pad), 1.dp.toPx())
            points.forEach { (xv, yv) ->
                val x = pad + w * ((xv - minX) / rangeX).toFloat().coerceIn(0f, 1f)
                val y = pad + h * (1f - ((yv - minY) / rangeY).toFloat().coerceIn(0f, 1f))
                drawCircle(color = pointColor.copy(alpha = 0.22f), radius = 6.dp.toPx(), center = Offset(x, y))
                drawCircle(color = pointColor, radius = 3.2.dp.toPx(), center = Offset(x, y))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(xAxisLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(yAxisLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun HrZoneBreakdownBar(
    hrZoneSeconds: Map<Int, Int>,
    modifier: Modifier = Modifier
) {
    val total = hrZoneSeconds.values.sum()
    if (total <= 0) return
    val semantic = BodyOsThemeTokens.semantic
    val colors = listOf(semantic.zone1, semantic.zone2, semantic.zone3, semantic.zone4, semantic.zone5)
    val activeZones = (1..5).mapNotNull { z ->
        val sec = hrZoneSeconds[z] ?: 0
        if (sec > 0) z to sec else null
    }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
        ) {
            val gap = if (activeZones.size > 1) 3.dp.toPx() else 0f
            val totalGap = gap * (activeZones.size - 1).coerceAtLeast(0)
            val usableW = (size.width - totalGap).coerceAtLeast(1f)
            val cr = CornerRadius(size.height / 2f, size.height / 2f)
            var x = 0f
            activeZones.forEach { (z, sec) ->
                val segW = (usableW * (sec.toFloat() / total.toFloat())).coerceAtLeast(4.dp.toPx())
                drawRoundRect(
                    color = colors.getOrElse(z - 1) { semantic.info },
                    topLeft = Offset(x, 0f),
                    size = Size(segW.coerceAtMost((size.width - x).coerceAtLeast(0f)), size.height),
                    cornerRadius = cr
                )
                x += segW + gap
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (z in 1..5) {
                val pct = ((hrZoneSeconds[z] ?: 0) * 100.0 / total).roundToInt()
                Text(
                    text = "Z$z $pct%",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.getOrElse(z - 1) { semantic.info }
                )
            }
        }
    }
}
