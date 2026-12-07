package org.opensanum.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.domain.health.BiologicalSex
import org.opensanum.domain.health.BodyRegion
import org.opensanum.domain.health.BodySymptomEntry

private val bodyRegionCoords: Map<BodyRegion, Pair<Float, Float>> = mapOf(
    BodyRegion.HEAD to (0.50f to 0.085f),
    BodyRegion.NECK to (0.50f to 0.165f),
    BodyRegion.RIGHT_SHOULDER to (0.31f to 0.22f),
    BodyRegion.LEFT_SHOULDER to (0.69f to 0.22f),
    BodyRegion.CHEST to (0.50f to 0.28f),
    BodyRegion.RIGHT_ARM to (0.21f to 0.39f),
    BodyRegion.LEFT_ARM to (0.79f to 0.39f),
    BodyRegion.ABDOMEN to (0.50f to 0.405f),
    BodyRegion.LOWER_BACK to (0.50f to 0.495f),
    BodyRegion.PELVIS to (0.50f to 0.565f),
    BodyRegion.RIGHT_KNEE to (0.395f to 0.72f),
    BodyRegion.LEFT_KNEE to (0.605f to 0.72f),
    BodyRegion.RIGHT_FOOT to (0.39f to 0.91f),
    BodyRegion.LEFT_FOOT to (0.61f to 0.91f),
)

@Composable
fun AnatomicalBodyMap(
    sex: BiologicalSex,
    symptoms: Map<BodyRegion, BodySymptomEntry>,
    selectedRegion: BodyRegion?,
    onSelectRegion: (BodyRegion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val fillColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
    val strokeColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.46f)
    val guideColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.14f)
    val inactiveDot = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val selectionRingColor = MaterialTheme.colorScheme.primary

    val mildColor = OpenSanumTheme.colors.warning
    val moderateColor = MaterialTheme.colorScheme.tertiary
    val severeColor = MaterialTheme.colorScheme.error

    Canvas(
        modifier = modifier
            .widthIn(max = 240.dp)
            .aspectRatio(0.66f)
            .semantics {
                contentDescription = "Interactive anatomical body map (${symptoms.size} active regions)"
            }
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val maxRadiusPx = 38.dp.toPx()

                    var bestRegion: BodyRegion? = null
                    var bestDist = Float.MAX_VALUE
                    for ((region, norm) in bodyRegionCoords) {
                        val px = norm.first * w
                        val py = norm.second * h
                        val dist = hypot(tap.x - px, tap.y - py)
                        if (dist < maxRadiusPx && dist < bestDist) {
                            bestDist = dist
                            bestRegion = region
                        }
                    }
                    if (bestRegion != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectRegion(bestRegion)
                    }
                }
            },
    ) {
        val w = size.width
        val h = size.height

        fun x(nx: Float) = nx * w
        fun y(ny: Float) = ny * h

        // Proportions adapt cleanly by biological sex
        val shoulderHalf = when (sex) {
            BiologicalSex.MALE -> 0.21f
            BiologicalSex.FEMALE -> 0.175f
            BiologicalSex.UNSPECIFIED -> 0.19f
        }
        val waistHalf = when (sex) {
            BiologicalSex.MALE -> 0.135f
            BiologicalSex.FEMALE -> 0.108f
            BiologicalSex.UNSPECIFIED -> 0.122f
        }
        val hipHalf = when (sex) {
            BiologicalSex.MALE -> 0.145f
            BiologicalSex.FEMALE -> 0.165f
            BiologicalSex.UNSPECIFIED -> 0.155f
        }

        // Head
        val headPath = Path().apply {
            addOval(
                androidx.compose.ui.geometry.Rect(
                    left = x(0.415f),
                    top = y(0.03f),
                    right = x(0.585f),
                    bottom = y(0.145f),
                ),
            )
        }
        drawPath(headPath, color = fillColor)
        drawPath(headPath, color = strokeColor, style = Stroke(width = 1.25.dp.toPx()))

        // Torso + Arms + Legs silhouette
        val bodyPath = Path().apply {
            val neckHalf = 0.045f
            moveTo(x(0.50f - neckHalf), y(0.145f))
            lineTo(x(0.50f - neckHalf), y(0.18f))

            // Right shoulder & outer arm
            cubicTo(
                x(0.50f - shoulderHalf * 0.65f), y(0.19f),
                x(0.50f - shoulderHalf), y(0.20f),
                x(0.50f - shoulderHalf - 0.03f), y(0.24f),
            )
            lineTo(x(0.50f - shoulderHalf - 0.095f), y(0.49f))
            cubicTo(
                x(0.50f - shoulderHalf - 0.10f), y(0.525f),
                x(0.50f - shoulderHalf - 0.055f), y(0.53f),
                x(0.50f - shoulderHalf - 0.045f), y(0.49f),
            )
            // Inner right arm -> armpit
            lineTo(x(0.50f - shoulderHalf + 0.02f), y(0.28f))

            // Right torso -> waist -> hip
            cubicTo(
                x(0.50f - waistHalf), y(0.37f),
                x(0.50f - waistHalf), y(0.44f),
                x(0.50f - hipHalf), y(0.53f),
            )

            // Right outer leg -> foot
            lineTo(x(0.50f - hipHalf + 0.025f), y(0.73f))
            lineTo(x(0.50f - 0.115f), y(0.93f))
            cubicTo(
                x(0.50f - 0.12f), y(0.965f),
                x(0.50f - 0.055f), y(0.965f),
                x(0.50f - 0.05f), y(0.925f),
            )
            // Right inner leg -> pelvis
            lineTo(x(0.50f - 0.02f), y(0.59f))
            lineTo(x(0.50f + 0.02f), y(0.59f))

            // Left inner leg -> foot
            lineTo(x(0.50f + 0.05f), y(0.925f))
            cubicTo(
                x(0.50f + 0.055f), y(0.965f),
                x(0.50f + 0.12f), y(0.965f),
                x(0.50f + 0.115f), y(0.93f),
            )
            lineTo(x(0.50f + hipHalf - 0.025f), y(0.73f))
            lineTo(x(0.50f + hipHalf), y(0.53f))

            // Left hip -> waist -> armpit
            cubicTo(
                x(0.50f + waistHalf), y(0.44f),
                x(0.50f + waistHalf), y(0.37f),
                x(0.50f + shoulderHalf - 0.02f), y(0.28f),
            )

            // Left inner arm -> hand -> outer arm -> shoulder
            lineTo(x(0.50f + shoulderHalf + 0.045f), y(0.49f))
            cubicTo(
                x(0.50f + shoulderHalf + 0.055f), y(0.53f),
                x(0.50f + shoulderHalf + 0.10f), y(0.525f),
                x(0.50f + shoulderHalf + 0.095f), y(0.49f),
            )
            lineTo(x(0.50f + shoulderHalf + 0.03f), y(0.24f))
            cubicTo(
                x(0.50f + shoulderHalf), y(0.20f),
                x(0.50f + shoulderHalf * 0.65f), y(0.19f),
                x(0.50f + neckHalf), y(0.18f),
            )
            lineTo(x(0.50f + neckHalf), y(0.145f))
            close()
        }

        drawPath(bodyPath, color = fillColor)
        drawPath(
            path = bodyPath,
            color = strokeColor,
            style = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // Subtle anatomical centerline & reference hairlines
        drawLine(
            color = guideColor,
            start = Offset(x(0.50f), y(0.19f)),
            end = Offset(x(0.50f), y(0.56f)),
            strokeWidth = 0.6.dp.toPx(),
        )
        drawLine(
            color = guideColor,
            start = Offset(x(0.50f - shoulderHalf * 0.85f), y(0.22f)),
            end = Offset(x(0.50f + shoulderHalf * 0.85f), y(0.22f)),
            strokeWidth = 0.6.dp.toPx(),
        )
        drawLine(
            color = guideColor,
            start = Offset(x(0.50f - hipHalf * 0.85f), y(0.53f)),
            end = Offset(x(0.50f + hipHalf * 0.85f), y(0.53f)),
            strokeWidth = 0.6.dp.toPx(),
        )

        // Interactive region markers
        for ((region, norm) in bodyRegionCoords) {
            val center = Offset(x(norm.first), y(norm.second))
            val symptom = symptoms[region]
            val isSelected = region == selectedRegion

            if (symptom != null) {
                val color: Color = when {
                    symptom.severity >= 7 -> severeColor
                    symptom.severity >= 4 -> moderateColor
                    else -> mildColor
                }
                drawCircle(color = color.copy(alpha = 0.22f), radius = 12.dp.toPx(), center = center)
                drawCircle(color = surfaceColor, radius = 6.5.dp.toPx(), center = center)
                drawCircle(color = color, radius = 4.5.dp.toPx(), center = center)
                if (isSelected) {
                    drawCircle(
                        color = selectionRingColor,
                        radius = 14.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.2.dp.toPx()),
                    )
                }
            } else {
                drawCircle(
                    color = if (isSelected) selectionRingColor else inactiveDot,
                    radius = if (isSelected) 5.dp.toPx() else 3.2.dp.toPx(),
                    center = center,
                )
            }
        }
    }
}
