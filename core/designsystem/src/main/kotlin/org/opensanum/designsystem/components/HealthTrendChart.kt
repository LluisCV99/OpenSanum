package org.opensanum.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.eyebrow
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.health.HealthObservation

@Composable
fun HealthTrendChart(
    label: String,
    observations: List<HealthObservation>,
    modifier: Modifier = Modifier,
) {
    val points = observations
        .mapNotNull { obs -> obs.numericValue?.toFloat()?.let { obs to it } }
        .sortedBy { it.first.observedAt }
    if (points.size < 2) return

    val haptic = LocalHapticFeedback.current
    var selectedIndex by remember(label, points.size) { mutableStateOf<Int?>(null) }
    val drawProgress = remember(label, points.size) { Animatable(0f) }

    LaunchedEffect(label, points.size) {
        drawProgress.snapTo(0f)
        drawProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        )
    }

    val unit = points.last().first.unit
    val minVal = points.minOf { it.second }
    val maxVal = points.maxOf { it.second }
    val avgVal = points.map { it.second }.average().toFloat()
    val delta = points.last().second - points[points.size - 2].second
    val span = (maxVal - minVal).takeIf { it > 0f } ?: 1f

    val activeObs = selectedIndex?.let { points.getOrNull(it)?.first } ?: points.last().first

    val lineColor = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val avgColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val gradientTop = OpenSanumTheme.colors.chartGradientTop
    val gradientBottom = OpenSanumTheme.colors.chartGradientBottom
    val deltaColor = if (delta >= 0f) OpenSanumTheme.colors.success else MaterialTheme.colorScheme.tertiary

    fun nearestIndexForX(xPos: Float, width: Float, padX: Float): Int? {
        val w = (width - padX * 2).coerceAtLeast(1f)
        return points.indices.minByOrNull { idx ->
            val x = padX + (idx.toFloat() / (points.size - 1)) * w
            abs(xPos - x)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "$label trend chart (${points.size} points)" },
        shape = RoundedCornerShape(22.dp),
        color = surfaceColor,
        border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val sub = if (selectedIndex != null) {
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(activeObs.observedAt))
                    } else {
                        unit.ifBlank { "${points.size} readings" }
                    }
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.labelSmall.mono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (selectedIndex != null && unit.isNotBlank()) "${activeObs.rawValue} $unit" else activeObs.rawValue,
                        style = MaterialTheme.typography.headlineSmall.mono(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (selectedIndex == null) {
                        val sign = if (delta >= 0f) "+" else ""
                        Surface(
                            shape = CircleShape,
                            color = deltaColor.copy(alpha = 0.12f),
                        ) {
                            Text(
                                text = "$sign${formatMetricValue(delta)}",
                                style = MaterialTheme.typography.labelSmall.mono(),
                                color = deltaColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .pointerInput(points) {
                        detectTapGestures { tapOffset ->
                            val padX = 12.dp.toPx()
                            val nearest = nearestIndexForX(tapOffset.x, size.width.toFloat(), padX)
                            if (nearest != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedIndex = if (selectedIndex == nearest) null else nearest
                            }
                        }
                    }
                    .pointerInput(points) {
                        detectHorizontalDragGestures(
                            onDragEnd = { selectedIndex = null },
                            onDragCancel = { selectedIndex = null },
                        ) { change, _ ->
                            val padX = 12.dp.toPx()
                            val nearest = nearestIndexForX(change.position.x, size.width.toFloat(), padX)
                            if (nearest != null && nearest != selectedIndex) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedIndex = nearest
                            }
                        }
                    },
            ) {
                val padX = 12.dp.toPx()
                val padY = 14.dp.toPx()
                val w = (size.width - padX * 2).coerceAtLeast(1f)
                val h = (size.height - padY * 2).coerceAtLeast(1f)

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
                listOf(padY, size.height - padY).forEach { y ->
                    drawLine(
                        color = gridColor,
                        start = Offset(padX, y),
                        end = Offset(size.width - padX, y),
                        strokeWidth = 0.8.dp.toPx(),
                    )
                }

                // Subtle average baseline
                val avgNormY = (avgVal - minVal) / span
                val avgY = size.height - padY - avgNormY * h
                drawLine(
                    color = avgColor,
                    start = Offset(padX, avgY),
                    end = Offset(size.width - padX, avgY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashEffect,
                )

                val offsets = points.mapIndexed { idx, (_, value) ->
                    val x = padX + (idx.toFloat() / (points.size - 1)) * w
                    val normY = (value - minVal) / span
                    val y = size.height - padY - normY * h
                    Offset(x, y)
                }

                val strokePath = Path()
                val fillPath = Path()
                offsets.forEachIndexed { idx, pt ->
                    if (idx == 0) {
                        strokePath.moveTo(pt.x, pt.y)
                        fillPath.moveTo(pt.x, size.height - padY)
                        fillPath.lineTo(pt.x, pt.y)
                    } else {
                        val prev = offsets[idx - 1]
                        val midX = (prev.x + pt.x) / 2f
                        strokePath.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
                        fillPath.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
                    }
                }
                fillPath.lineTo(offsets.last().x, size.height - padY)
                fillPath.close()

                clipRect(right = size.width * drawProgress.value) {
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(gradientTop, gradientBottom),
                            startY = padY,
                            endY = size.height - padY,
                        ),
                    )
                    drawPath(
                        path = strokePath,
                        color = lineColor,
                        style = Stroke(
                            width = 2.4.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    offsets.forEachIndexed { idx, pt ->
                        val isHighlighted = if (selectedIndex != null) idx == selectedIndex else idx == offsets.lastIndex
                        if (isHighlighted) {
                            if (selectedIndex != null) {
                                drawLine(
                                    color = lineColor.copy(alpha = 0.35f),
                                    start = Offset(pt.x, padY),
                                    end = Offset(pt.x, size.height - padY),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect = dashEffect,
                                )
                            }
                            drawCircle(color = lineColor.copy(alpha = 0.18f), radius = 8.dp.toPx(), center = pt)
                            drawCircle(color = surfaceColor, radius = 4.5.dp.toPx(), center = pt)
                            drawCircle(color = lineColor, radius = 3.dp.toPx(), center = pt)
                        } else {
                            drawCircle(color = surfaceColor, radius = 3.2.dp.toPx(), center = pt)
                            drawCircle(color = lineColor.copy(alpha = 0.7f), radius = 2.dp.toPx(), center = pt)
                        }
                    }
                }
            }

            OpenSanumHairlineDivider(insetStart = 0.dp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChartStatColumn(label = "MIN", value = formatMetricValue(minVal), modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .fillMaxHeight()
                        .background(OpenSanumTheme.colors.subtleBorder),
                )
                ChartStatColumn(label = "AVG", value = formatMetricValue(avgVal), modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .fillMaxHeight()
                        .background(OpenSanumTheme.colors.subtleBorder),
                )
                ChartStatColumn(label = "MAX", value = formatMetricValue(maxVal), modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ChartStatColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.eyebrow(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.mono(),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatMetricValue(value: Float): String {
    return if (value % 1f == 0f) {
        value.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}
