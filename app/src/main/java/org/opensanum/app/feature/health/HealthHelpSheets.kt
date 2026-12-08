package org.opensanum.app.feature.health

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.opensanum.app.R
import org.opensanum.designsystem.components.OpenSanumChoiceChip
import org.opensanum.designsystem.components.OpenSanumGroupedCard
import org.opensanum.designsystem.components.OpenSanumHairlineDivider
import org.opensanum.designsystem.components.OpenSanumSectionEyebrow
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.eyebrow

internal enum class MeasurementStep(
    @StringRes val tabRes: Int,
    @StringRes val stepsRes: Int,
    @StringRes val mistakesRes: Int,
    @StringRes val whyRes: Int,
) {
    WAIST(
        tabRes = R.string.measure_tab_waist,
        stepsRes = R.string.measure_waist_steps,
        mistakesRes = R.string.measure_waist_mistakes,
        whyRes = R.string.measure_waist_why,
    ),
    NECK(
        tabRes = R.string.measure_tab_neck,
        stepsRes = R.string.measure_neck_steps,
        mistakesRes = R.string.measure_neck_mistakes,
        whyRes = R.string.measure_neck_why,
    ),
    HIP(
        tabRes = R.string.measure_tab_hip,
        stepsRes = R.string.measure_hip_steps,
        mistakesRes = R.string.measure_hip_mistakes,
        whyRes = R.string.measure_hip_why,
    ),
    CALIPER(
        tabRes = R.string.measure_tab_caliper,
        stepsRes = R.string.measure_caliper_steps,
        mistakesRes = R.string.measure_caliper_mistakes,
        whyRes = R.string.measure_caliper_why,
    ),
    RESTING_HR(
        tabRes = R.string.measure_tab_rhr,
        stepsRes = R.string.measure_rhr_steps,
        mistakesRes = R.string.measure_rhr_mistakes,
        whyRes = R.string.measure_rhr_why,
    ),
}

internal enum class HealthMetricTopic(
    @StringRes val titleRes: Int,
    @StringRes val whatRes: Int,
    @StringRes val readRes: Int,
    @StringRes val tipRes: Int,
    val isBodyGroup: Boolean,
    val relatedMeasure: MeasurementStep? = null,
) {
    BODY_FAT(
        titleRes = R.string.body_comp_body_fat,
        whatRes = R.string.help_bf_what,
        readRes = R.string.help_bf_read,
        tipRes = R.string.help_bf_tip,
        isBodyGroup = true,
        relatedMeasure = MeasurementStep.WAIST,
    ),
    LEAN_FAT_MASS(
        titleRes = R.string.body_comp_lean_mass,
        whatRes = R.string.help_lean_what,
        readRes = R.string.help_lean_read,
        tipRes = R.string.help_lean_tip,
        isBodyGroup = true,
        relatedMeasure = MeasurementStep.WAIST,
    ),
    FFMI(
        titleRes = R.string.body_comp_ffmi,
        whatRes = R.string.help_ffmi_what,
        readRes = R.string.help_ffmi_read,
        tipRes = R.string.help_ffmi_tip,
        isBodyGroup = true,
    ),
    WHTR(
        titleRes = R.string.body_comp_whtr,
        whatRes = R.string.help_whtr_what,
        readRes = R.string.help_whtr_read,
        tipRes = R.string.help_whtr_tip,
        isBodyGroup = true,
        relatedMeasure = MeasurementStep.WAIST,
    ),
    WHR(
        titleRes = R.string.body_comp_whr,
        whatRes = R.string.help_whr_what,
        readRes = R.string.help_whr_read,
        tipRes = R.string.help_whr_tip,
        isBodyGroup = true,
        relatedMeasure = MeasurementStep.HIP,
    ),
    BMR(
        titleRes = R.string.body_comp_bmr,
        whatRes = R.string.help_bmr_what,
        readRes = R.string.help_bmr_read,
        tipRes = R.string.help_bmr_tip,
        isBodyGroup = true,
    ),
    BMI(
        titleRes = R.string.body_comp_bmi_ref,
        whatRes = R.string.help_bmi_what,
        readRes = R.string.help_bmi_read,
        tipRes = R.string.help_bmi_tip,
        isBodyGroup = true,
    ),
    CARDIOMETABOLIC(
        titleRes = R.string.cardio_composite_title,
        whatRes = R.string.help_cardiomet_what,
        readRes = R.string.help_cardiomet_read,
        tipRes = R.string.help_cardiomet_tip,
        isBodyGroup = false,
        relatedMeasure = MeasurementStep.RESTING_HR,
    ),
    VO2_MAX(
        titleRes = R.string.cardio_vo2_label,
        whatRes = R.string.help_vo2_what,
        readRes = R.string.help_vo2_read,
        tipRes = R.string.help_vo2_tip,
        isBodyGroup = false,
        relatedMeasure = MeasurementStep.RESTING_HR,
    ),
    KARVONEN_ZONES(
        titleRes = R.string.cardio_tab_zones,
        whatRes = R.string.help_zones_what,
        readRes = R.string.help_zones_read,
        tipRes = R.string.help_zones_tip,
        isBodyGroup = false,
        relatedMeasure = MeasurementStep.RESTING_HR,
    ),
    HRV_AUTONOMIC(
        titleRes = R.string.cardio_autonomic_title,
        whatRes = R.string.help_hrv_what,
        readRes = R.string.help_hrv_read,
        tipRes = R.string.help_hrv_tip,
        isBodyGroup = false,
    ),
    ACWR(
        titleRes = R.string.cardio_acwr_title,
        whatRes = R.string.help_acwr_what,
        readRes = R.string.help_acwr_read,
        tipRes = R.string.help_acwr_tip,
        isBodyGroup = false,
    ),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun HealthGuideHubSheet(
    initialTab: Int,
    initialStep: MeasurementStep,
    onDismiss: () -> Unit,
    onEditProfile: () -> Unit,
    onLogRestingHr: () -> Unit,
    onSelectTopic: (HealthMetricTopic) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var selectedStep by remember(initialStep) { mutableStateOf(initialStep) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.health_help_hub_title),
                style = MaterialTheme.typography.headlineSmall,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OpenSanumChoiceChip(
                    label = stringResource(R.string.health_help_tab_measure),
                    selected = activeTab == 0,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeTab = 0
                    },
                )
                OpenSanumChoiceChip(
                    label = stringResource(R.string.health_help_tab_glossary),
                    selected = activeTab == 1,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeTab = 1
                    },
                )
            }

            AnimatedContent(
                targetState = activeTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "health_help_hub_tab",
            ) { tab ->
                if (tab == 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MeasurementStep.entries.forEach { step ->
                                OpenSanumChoiceChip(
                                    label = stringResource(step.tabRes),
                                    selected = selectedStep == step,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedStep = step
                                    },
                                )
                            }
                        }

                        OpenSanumGroupedCard {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                MeasurementDiagramCanvas(step = selectedStep)
                            }
                        }

                        OpenSanumGroupedCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.health_help_steps_title).uppercase(),
                                    style = MaterialTheme.typography.labelSmall.eyebrow(),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = stringResource(selectedStep.stepsRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        OpenSanumGroupedCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.health_help_mistakes_title).uppercase(),
                                    style = MaterialTheme.typography.labelSmall.eyebrow(),
                                    color = OpenSanumTheme.colors.warning,
                                )
                                Text(
                                    text = stringResource(selectedStep.mistakesRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = stringResource(R.string.health_help_why_title).uppercase(),
                                style = MaterialTheme.typography.labelSmall.eyebrow(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(selectedStep.whyRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            shape = CircleShape,
                            onClick = {
                                onDismiss()
                                if (selectedStep == MeasurementStep.RESTING_HR) {
                                    onLogRestingHr()
                                } else {
                                    onEditProfile()
                                }
                            },
                        ) {
                            Icon(
                                imageVector = if (selectedStep == MeasurementStep.RESTING_HR) {
                                    Icons.Rounded.Favorite
                                } else {
                                    Icons.Rounded.Straighten
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (selectedStep == MeasurementStep.RESTING_HR) {
                                    stringResource(R.string.cardio_zones_log_rhr)
                                } else {
                                    stringResource(R.string.edit_health_profile)
                                },
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OpenSanumSectionEyebrow(text = stringResource(R.string.health_help_group_body))
                        val bodyTopics = HealthMetricTopic.entries.filter { it.isBodyGroup }
                        OpenSanumGroupedCard {
                            bodyTopics.forEachIndexed { idx, topic ->
                                GlossaryTopicRow(
                                    topic = topic,
                                    onClick = { onSelectTopic(topic) },
                                )
                                if (idx < bodyTopics.lastIndex) {
                                    OpenSanumHairlineDivider(insetStart = 16.dp)
                                }
                            }
                        }

                        OpenSanumSectionEyebrow(
                            text = stringResource(R.string.health_help_group_cardio),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        val cardioTopics = HealthMetricTopic.entries.filter { !it.isBodyGroup }
                        OpenSanumGroupedCard {
                            cardioTopics.forEachIndexed { idx, topic ->
                                GlossaryTopicRow(
                                    topic = topic,
                                    onClick = { onSelectTopic(topic) },
                                )
                                if (idx < cardioTopics.lastIndex) {
                                    OpenSanumHairlineDivider(insetStart = 16.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MetricHelpSheet(
    topic: HealthMetricTopic,
    onDismiss: () -> Unit,
    onOpenMeasureTutorial: (MeasurementStep) -> Unit,
    onAskAssistant: (String) -> Unit,
) {
    val topicTitle = stringResource(topic.titleRes)
    val askPrompt = stringResource(R.string.health_help_ask_ai_metric_prompt, topicTitle)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = topicTitle,
                style = MaterialTheme.typography.headlineSmall,
            )

            OpenSanumGroupedCard {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.health_help_what_is).uppercase(),
                        style = MaterialTheme.typography.labelSmall.eyebrow(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(topic.whatRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            OpenSanumGroupedCard {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.health_help_how_to_read).uppercase(),
                        style = MaterialTheme.typography.labelSmall.eyebrow(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(topic.readRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            OpenSanumGroupedCard {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.health_help_how_to_get).uppercase(),
                        style = MaterialTheme.typography.labelSmall.eyebrow(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(topic.tipRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            topic.relatedMeasure?.let { measureStep ->
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    onClick = {
                        onDismiss()
                        onOpenMeasureTutorial(measureStep)
                    },
                ) {
                    Icon(Icons.Rounded.Straighten, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.health_help_open_measure_guide))
                }
            }

            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                onClick = {
                    onDismiss()
                    onAskAssistant(askPrompt)
                },
            ) {
                Icon(Icons.Rounded.Biotech, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.health_help_ask_ai_metric))
            }
        }
    }
}

@Composable
private fun GlossaryTopicRow(
    topic: HealthMetricTopic,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(topic.titleRes),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(topic.whatRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun MeasurementDiagramCanvas(step: MeasurementStep) {
    val outlineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val fillTint = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
    val accent = MaterialTheme.colorScheme.primary
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) }

    Canvas(
        modifier = Modifier
            .width(176.dp)
            .height(186.dp),
    ) {
        val w = size.width
        val h = size.height
        val cx = w / 2f

        // Head
        val headRadius = w * 0.12f
        val headCy = h * 0.13f
        drawCircle(
            color = fillTint,
            radius = headRadius,
            center = Offset(cx, headCy),
        )
        drawCircle(
            color = outlineColor,
            radius = headRadius,
            center = Offset(cx, headCy),
            style = Stroke(width = 1.6.dp.toPx()),
        )

        // Torso & hip silhouette path
        val neckTopY = headCy + headRadius
        val neckBotY = h * 0.30f
        val shoulderY = h * 0.34f
        val chestY = h * 0.48f
        val waistY = h * 0.62f
        val hipY = h * 0.78f
        val thighY = h * 0.94f

        val bodyPath = Path().apply {
            moveTo(cx - w * 0.065f, neckTopY)
            lineTo(cx - w * 0.068f, neckBotY)
            quadraticTo(cx - w * 0.24f, shoulderY, cx - w * 0.26f, chestY * 0.85f)
            lineTo(cx - w * 0.21f, chestY)
            quadraticTo(cx - w * 0.16f, waistY, cx - w * 0.22f, hipY)
            lineTo(cx - w * 0.19f, thighY)
            lineTo(cx - w * 0.04f, thighY)
            lineTo(cx - w * 0.02f, hipY + h * 0.05f)
            lineTo(cx + w * 0.02f, hipY + h * 0.05f)
            lineTo(cx + w * 0.04f, thighY)
            lineTo(cx + w * 0.19f, thighY)
            lineTo(cx + w * 0.22f, hipY)
            quadraticTo(cx + w * 0.16f, waistY, cx + w * 0.21f, chestY)
            lineTo(cx + w * 0.26f, chestY * 0.85f)
            quadraticTo(cx + w * 0.24f, shoulderY, cx + w * 0.068f, neckBotY)
            lineTo(cx + w * 0.065f, neckTopY)
            close()
        }

        drawPath(path = bodyPath, color = fillTint)
        drawPath(
            path = bodyPath,
            color = outlineColor,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        when (step) {
            MeasurementStep.NECK -> {
                val y = (neckTopY + neckBotY) / 2f
                val halfSpan = w * 0.105f
                drawLine(
                    color = accent.copy(alpha = 0.26f),
                    start = Offset(cx - halfSpan, y),
                    end = Offset(cx + halfSpan, y + 3.dp.toPx()),
                    strokeWidth = 7.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = accent,
                    start = Offset(cx - halfSpan, y),
                    end = Offset(cx + halfSpan, y + 3.dp.toPx()),
                    strokeWidth = 2.4.dp.toPx(),
                    pathEffect = dashEffect,
                    cap = StrokeCap.Round,
                )
                drawCircle(color = accent, radius = 4.dp.toPx(), center = Offset(cx, y + 1.5.dp.toPx()))
            }
            MeasurementStep.WAIST -> {
                val halfSpan = w * 0.205f
                drawLine(
                    color = accent.copy(alpha = 0.24f),
                    start = Offset(cx - halfSpan, waistY),
                    end = Offset(cx + halfSpan, waistY),
                    strokeWidth = 8.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = accent,
                    start = Offset(cx - halfSpan, waistY),
                    end = Offset(cx + halfSpan, waistY),
                    strokeWidth = 2.6.dp.toPx(),
                    pathEffect = dashEffect,
                    cap = StrokeCap.Round,
                )
                drawCircle(color = accent, radius = 4.5.dp.toPx(), center = Offset(cx, waistY))
            }
            MeasurementStep.HIP -> {
                val halfSpan = w * 0.255f
                drawLine(
                    color = accent.copy(alpha = 0.24f),
                    start = Offset(cx - halfSpan, hipY),
                    end = Offset(cx + halfSpan, hipY),
                    strokeWidth = 8.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = accent,
                    start = Offset(cx - halfSpan, hipY),
                    end = Offset(cx + halfSpan, hipY),
                    strokeWidth = 2.6.dp.toPx(),
                    pathEffect = dashEffect,
                    cap = StrokeCap.Round,
                )
                drawCircle(color = accent, radius = 4.5.dp.toPx(), center = Offset(cx, hipY))
            }
            MeasurementStep.RESTING_HR -> {
                val heartCenter = Offset(cx + w * 0.055f, chestY * 0.92f)
                drawCircle(
                    color = accent.copy(alpha = 0.18f),
                    radius = 18.dp.toPx(),
                    center = heartCenter,
                )
                drawCircle(
                    color = accent.copy(alpha = 0.45f),
                    radius = 12.dp.toPx(),
                    center = heartCenter,
                    style = Stroke(width = 1.4.dp.toPx()),
                )
                drawCircle(
                    color = accent,
                    radius = 5.5.dp.toPx(),
                    center = heartCenter,
                )
            }
            MeasurementStep.CALIPER -> {
                val pinchPoints = listOf(
                    Offset(cx - w * 0.09f, chestY * 0.88f),
                    Offset(cx + w * 0.05f, waistY + 2.dp.toPx()),
                    Offset(cx - w * 0.11f, thighY - 6.dp.toPx()),
                    Offset(cx + w * 0.22f, chestY * 0.82f),
                    Offset(cx - w * 0.15f, (waistY + hipY) * 0.5f),
                )
                pinchPoints.forEach { pt ->
                    drawCircle(
                        color = accent.copy(alpha = 0.22f),
                        radius = 8.dp.toPx(),
                        center = pt,
                    )
                    drawCircle(
                        color = accent,
                        radius = 3.5.dp.toPx(),
                        center = pt,
                    )
                }
            }
        }
    }
}
