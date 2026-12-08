package org.opensanum.app.feature.health

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.opensanum.app.R
import org.opensanum.designsystem.components.OpenSanumChoiceChip
import org.opensanum.designsystem.components.OpenSanumGroupedCard
import org.opensanum.designsystem.components.OpenSanumHairlineDivider
import org.opensanum.designsystem.components.StatusPill
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.eyebrow
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.health.AcwrZone
import org.opensanum.domain.health.AnomalySeverity
import org.opensanum.domain.health.AnomalySignal
import org.opensanum.domain.health.AutonomicStatus
import org.opensanum.domain.health.CardiometabolicPillar
import org.opensanum.domain.health.CardiometabolicRating
import org.opensanum.domain.health.CardiovascularAnalyticsCalculator
import org.opensanum.domain.health.CardiovascularSummary
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.HeartRateZone
import org.opensanum.domain.health.PillarScore
import org.opensanum.domain.health.UserHealthProfile
import org.opensanum.domain.health.Vo2MaxCategory
import org.opensanum.domain.health.Vo2MaxSource
import org.opensanum.domain.health.WorkloadSource

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardiovascularDashboardCard(
    profile: UserHealthProfile,
    observations: List<HealthObservation>,
    onImportWearable: () -> Unit,
    onEditProfile: () -> Unit,
    onLogRestingHr: () -> Unit,
    onOpenMetricChart: (String?) -> Unit,
    onExplainTopic: (HealthMetricTopic) -> Unit,
    onAskAssistant: (String) -> Unit,
) {
    val summary by produceState(
        initialValue = CardiovascularSummary(),
        key1 = profile,
        key2 = observations,
    ) {
        value = withContext(Dispatchers.Default) {
            CardiovascularAnalyticsCalculator.calculate(profile, observations)
        }
    }
    val haptic = LocalHapticFeedback.current
    val askPrompt = stringResource(R.string.cardio_ask_ai_prompt)

    if (!summary.hasAnyMetric) {
        OpenSanumGroupedCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MonitorHeart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.cardio_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    onClick = onImportWearable,
                ) {
                    Icon(Icons.Rounded.Watch, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.import_wearable_data), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        return
    }

    var subTab by remember { mutableIntStateOf(0) }

    OpenSanumGroupedCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Interactive sub-tab pills
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    R.string.cardio_tab_overview,
                    R.string.cardio_tab_zones,
                    R.string.cardio_tab_recovery,
                ).forEachIndexed { idx, lblRes ->
                    OpenSanumChoiceChip(
                        label = stringResource(lblRes),
                        selected = subTab == idx,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            subTab = idx
                        },
                    )
                }
            }

            OpenSanumHairlineDivider(insetStart = 0.dp)

            AnimatedContent(
                targetState = subTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "cardio_subtab",
            ) { activeTab ->
                when (activeTab) {
                    0 -> CardioOverviewTab(
                        summary = summary,
                        onOpenMetricChart = onOpenMetricChart,
                        onExplainTopic = onExplainTopic,
                    )
                    1 -> CardioZonesTab(
                        summary = summary,
                        onEditProfile = onEditProfile,
                        onLogRestingHr = onLogRestingHr,
                        onExplainTopic = onExplainTopic,
                    )
                    else -> CardioRecoveryTab(
                        summary = summary,
                        onOpenMetricChart = onOpenMetricChart,
                        onExplainTopic = onExplainTopic,
                    )
                }
            }

            OpenSanumHairlineDivider(insetStart = 0.dp)

            // Footer actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    onClick = { onAskAssistant(askPrompt) },
                ) {
                    Icon(Icons.Rounded.Biotech, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.cardio_ask_ai), style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = { onOpenMetricChart(null) },
                ) {
                    Text(stringResource(R.string.cardio_view_charts), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(2.dp))
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardioOverviewTab(
    summary: CardiovascularSummary,
    onOpenMetricChart: (String?) -> Unit,
    onExplainTopic: (HealthMetricTopic) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val score = summary.cardiometabolicScore
        if (score != null) {
            val ratingPair = summary.cardiometabolicRating?.let { ratingLabelAndColor(it) }
            val accentColor = ratingPair?.second ?: MaterialTheme.colorScheme.primary

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardiometabolicArcGauge(
                    score = score,
                    accentColor = accentColor,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.clickable { onExplainTopic(HealthMetricTopic.CARDIOMETABOLIC) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.cardio_composite_title).uppercase(),
                            style = MaterialTheme.typography.labelSmall.eyebrow(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = Icons.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.health_help_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    ratingPair?.let { (lbl, color) ->
                        StatusPill(
                            text = lbl,
                            icon = null,
                            tint = color,
                            showDot = true,
                        )
                    }
                    if (summary.cardiometabolicPillars.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            summary.cardiometabolicPillars.forEach { p ->
                                PillarChip(pillar = p)
                            }
                        }
                    }
                }
            }
            OpenSanumHairlineDivider(insetStart = 0.dp)
        }

        // Anomaly watch strip
        if (summary.anomalySignalsEvaluated > 0) {
            AnomalyWatchStrip(
                summary = summary,
                onOpenMetricChart = onOpenMetricChart,
            )
            OpenSanumHairlineDivider(insetStart = 0.dp)
        }

        // 3-column Quick Vitals Strip (VO2 max | RHR | HRV)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            val vo2 = summary.vo2Max
            val vo2Subtitle = listOfNotNull(
                when (summary.vo2MaxSource) {
                    Vo2MaxSource.MEASURED -> stringResource(R.string.cardio_vo2_measured)
                    Vo2MaxSource.ESTIMATED_UTH -> stringResource(R.string.cardio_vo2_estimated)
                    null -> null
                },
                summary.vo2MaxCategory?.let { vo2CategoryLabel(it) },
            ).joinToString(" · ").ifBlank { null }

            QuickVitalCell(
                label = stringResource(R.string.cardio_vo2_label),
                value = vo2?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                subtitle = vo2Subtitle,
                onClick = { onOpenMetricChart("VO2 Max") },
                modifier = Modifier.weight(1f),
            )
            CardioVerticalHairline()

            val rhr = summary.restingHrBpm
            val rhrDelta = summary.restingHrDeltaBpm?.let { d ->
                val sign = if (d >= 0) "+" else ""
                "$sign${String.format(Locale.US, "%.0f", d)} bpm"
            }
            QuickVitalCell(
                label = stringResource(R.string.cardio_rhr_7d),
                value = rhr?.let { "${String.format(Locale.US, "%.0f", it)} bpm" } ?: "—",
                subtitle = rhrDelta,
                onClick = { onOpenMetricChart("Resting Heart Rate") },
                modifier = Modifier.weight(1f),
            )
            CardioVerticalHairline()

            val hrv = summary.hrv7dAvgMs
            val hrvDelta = summary.hrvDeltaPct?.let { d ->
                val sign = if (d >= 0) "+" else ""
                "$sign${String.format(Locale.US, "%.0f", d)}%"
            }
            QuickVitalCell(
                label = stringResource(R.string.cardio_hrv_7d),
                value = hrv?.let { "${String.format(Locale.US, "%.0f", it)} ms" } ?: "—",
                subtitle = hrvDelta,
                onClick = { onOpenMetricChart("HRV") },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CardioZonesTab(
    summary: CardiovascularSummary,
    onEditProfile: () -> Unit,
    onLogRestingHr: () -> Unit,
    onExplainTopic: (HealthMetricTopic) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var expandedZone by remember { mutableStateOf<Int?>(2) }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (summary.maxHrBpm != null || summary.restingHrBpm != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
            ) {
                QuickVitalCell(
                    label = stringResource(R.string.cardio_hrmax),
                    value = summary.maxHrBpm?.let { "$it bpm" } ?: "—",
                    subtitle = null,
                    onClick = onEditProfile,
                    modifier = Modifier.weight(1f),
                )
                CardioVerticalHairline()
                QuickVitalCell(
                    label = stringResource(R.string.cardio_rhr_7d),
                    value = summary.restingHrBpm?.let { "${String.format(Locale.US, "%.0f", it)} bpm" } ?: "—",
                    subtitle = null,
                    onClick = onLogRestingHr,
                    modifier = Modifier.weight(1f),
                )
                CardioVerticalHairline()
                QuickVitalCell(
                    label = stringResource(R.string.cardio_hrr),
                    value = summary.heartRateReserveBpm?.let { "$it bpm" } ?: "—",
                    subtitle = null,
                    onClick = {},
                    modifier = Modifier.weight(1f),
                )
            }
            OpenSanumHairlineDivider(insetStart = 0.dp)
        }

        if (summary.karvonenZones.isEmpty()) {
            val missingRhrOnly = summary.maxHrBpm != null && summary.restingHrBpm == null
            val missingAgeOnly = summary.maxHrBpm == null && summary.restingHrBpm != null
            val msgRes = when {
                missingRhrOnly -> R.string.cardio_zones_need_rhr
                missingAgeOnly -> R.string.cardio_zones_need_age
                else -> R.string.cardio_zones_need_data
            }
            val ctaRes = if (missingRhrOnly) R.string.cardio_zones_log_rhr else R.string.edit_health_profile
            val onCta = if (missingRhrOnly) onLogRestingHr else onEditProfile

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(msgRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    onClick = onCta,
                ) {
                    Text(stringResource(ctaRes), style = MaterialTheme.typography.labelMedium)
                }
            }
            return
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onExplainTopic(HealthMetricTopic.KARVONEN_ZONES) }
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = stringResource(R.string.cardio_zones_subtitle).uppercase(),
                style = MaterialTheme.typography.labelSmall.eyebrow(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                imageVector = Icons.Outlined.HelpOutline,
                contentDescription = stringResource(R.string.health_help_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
        }
        summary.karvonenZones.forEachIndexed { idx, zone ->
            val isExpanded = expandedZone == zone.zone
            KarvonenZoneRow(
                zone = zone,
                expanded = isExpanded,
                onToggle = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    expandedZone = if (isExpanded) null else zone.zone
                },
            )
            if (idx < summary.karvonenZones.lastIndex) {
                OpenSanumHairlineDivider(insetStart = 16.dp)
            }
        }
    }
}

@Composable
private fun CardioRecoveryTab(
    summary: CardiovascularSummary,
    onOpenMetricChart: (String?) -> Unit,
    onExplainTopic: (HealthMetricTopic) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Autonomic HRV baseline
        val hrv7 = summary.hrv7dAvgMs
        val hrvBase = summary.hrvBaselineMs
        val hrvDelta = summary.hrvDeltaPct
        if (hrv7 != null && hrvBase != null && hrvDelta != null) {
            val statusPair = summary.autonomicStatus?.let { autonomicStatusLabelAndColor(it) }
            val barColor = statusPair?.second ?: MaterialTheme.colorScheme.primary
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenMetricChart("HRV") }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.clickable { onExplainTopic(HealthMetricTopic.HRV_AUTONOMIC) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.cardio_autonomic_title).uppercase(),
                            style = MaterialTheme.typography.labelSmall.eyebrow(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = Icons.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.health_help_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    statusPair?.let { (lbl, color) ->
                        StatusPill(text = lbl, icon = null, tint = color, showDot = true)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    val sign = if (hrvDelta >= 0) "+" else ""
                    Text(
                        text = "$sign${String.format(Locale.US, "%.1f", hrvDelta)}%",
                        style = MaterialTheme.typography.headlineSmall.mono(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(
                                R.string.cardio_hrv_baseline_detail,
                                String.format(Locale.US, "%.0f", hrv7),
                                String.format(Locale.US, "%.0f", hrvBase),
                            ),
                            style = MaterialTheme.typography.labelSmall.mono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        summary.hrvCvPercent?.let { cv ->
                            Text(
                                text = stringResource(R.string.cardio_hrv_cv_label, String.format(Locale.US, "%.0f", cv)),
                                style = MaterialTheme.typography.labelSmall.mono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                CenteredDeviationBar(
                    deltaPercent = hrvDelta,
                    accentColor = barColor,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.cardio_hrv_need_data),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        OpenSanumHairlineDivider(insetStart = 0.dp)

        // ACWR Training Load
        val acwr = summary.acwr
        val acute = summary.acuteLoad7d
        val chronic = summary.chronicLoad28d
        if (acwr != null && acute != null && chronic != null) {
            val zonePair = summary.acwrZone?.let { acwrZoneLabelAndColor(it) }
            val chartTarget = when (summary.workloadSource) {
                WorkloadSource.STRAIN -> "Day Strain"
                WorkloadSource.ENERGY_BURNED -> "Energy Burned"
                null -> null
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenMetricChart(chartTarget) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.clickable { onExplainTopic(HealthMetricTopic.ACWR) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.cardio_acwr_title).uppercase(),
                            style = MaterialTheme.typography.labelSmall.eyebrow(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = Icons.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.health_help_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    zonePair?.let { (lbl, color) ->
                        StatusPill(text = lbl, icon = null, tint = color, showDot = true)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = String.format(Locale.US, "%.2f", acwr),
                        style = MaterialTheme.typography.headlineSmall.mono(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(
                            R.string.cardio_acwr_detail,
                            String.format(Locale.US, "%.1f", acute),
                            String.format(Locale.US, "%.1f", chronic),
                        ),
                        style = MaterialTheme.typography.labelSmall.mono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AcwrSweetSpotBar(acwr = acwr)
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.cardio_acwr_need_data),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnomalyWatchStrip(
    summary: CardiovascularSummary,
    onOpenMetricChart: (String?) -> Unit,
) {
    val severity = summary.anomalySeverity
    if (severity == AnomalySeverity.NONE) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Verified,
                contentDescription = null,
                tint = OpenSanumTheme.colors.success,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.cardio_anomaly_ok),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        val tint = if (severity == AnomalySeverity.ALERT) {
            MaterialTheme.colorScheme.error
        } else {
            OpenSanumTheme.colors.warning
        }
        val title = if (severity == AnomalySeverity.ALERT) {
            stringResource(R.string.cardio_anomaly_alert)
        } else {
            stringResource(R.string.cardio_anomaly_watch)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(tint.copy(alpha = 0.08f))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(tint, CircleShape),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = tint,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                summary.anomalyFlags.forEach { flag ->
                    val (sigName, chartLabel) = when (flag.signal) {
                        AnomalySignal.RHR_ELEVATED -> stringResource(R.string.cardio_signal_rhr) to "Resting Heart Rate"
                        AnomalySignal.HRV_SUPPRESSED -> stringResource(R.string.cardio_signal_hrv) to "HRV"
                        AnomalySignal.SKIN_TEMP_ELEVATED -> stringResource(R.string.cardio_signal_temp) to "Skin Temp"
                        AnomalySignal.RESP_RATE_ELEVATED -> stringResource(R.string.cardio_signal_resp) to "Respiratory Rate"
                        AnomalySignal.SPO2_LOW -> stringResource(R.string.cardio_signal_spo2) to "SpO2"
                    }
                    val sign = if (flag.delta >= 0) "+" else ""
                    val deltaText = "$sign${String.format(Locale.US, "%.1f", flag.delta)} ${flag.unit}"
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.75.dp, tint.copy(alpha = 0.45f)),
                        modifier = Modifier.clickable { onOpenMetricChart(chartLabel) },
                    ) {
                        Text(
                            text = "$sigName $deltaText",
                            style = MaterialTheme.typography.labelSmall.mono(),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CardiometabolicArcGauge(
    score: Int,
    accentColor: Color,
) {
    val trackColor = OpenSanumTheme.colors.subtleBorder
    Box(
        modifier = Modifier
            .width(120.dp)
            .height(74.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp),
        ) {
            val strokePx = 9.dp.toPx()
            val arcSize = Size(size.width - strokePx, (size.width - strokePx))
            val topLeft = Offset(strokePx / 2f, strokePx / 2f)
            drawArc(
                color = trackColor,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            val sweep = 180f * (score.coerceIn(0, 100) / 100f)
            drawArc(
                color = accentColor,
                startAngle = 180f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(bottom = 2.dp),
        ) {
            Text(
                text = score.toString(),
                style = MaterialTheme.typography.headlineMedium.mono(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "/100",
                style = MaterialTheme.typography.labelSmall.mono(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PillarChip(pillar: PillarScore) {
    val label = when (pillar.pillar) {
        CardiometabolicPillar.RESTING_HR -> stringResource(R.string.cardio_pillar_rhr)
        CardiometabolicPillar.VO2_MAX -> stringResource(R.string.cardio_pillar_vo2)
        CardiometabolicPillar.WHTR -> stringResource(R.string.cardio_pillar_whtr)
    }
    val dotColor = when {
        pillar.score >= 75 -> OpenSanumTheme.colors.success
        pillar.score >= 50 -> OpenSanumTheme.colors.warning
        else -> MaterialTheme.colorScheme.error
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(dotColor, CircleShape),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun KarvonenZoneRow(
    zone: HeartRateZone,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val (zoneName, zoneDesc, zoneColor) = when (zone.zone) {
        1 -> Triple(
            stringResource(R.string.cardio_zone_1_name),
            stringResource(R.string.cardio_zone_1_desc),
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        2 -> Triple(
            stringResource(R.string.cardio_zone_2_name),
            stringResource(R.string.cardio_zone_2_desc),
            OpenSanumTheme.colors.success,
        )
        3 -> Triple(
            stringResource(R.string.cardio_zone_3_name),
            stringResource(R.string.cardio_zone_3_desc),
            MaterialTheme.colorScheme.primary,
        )
        4 -> Triple(
            stringResource(R.string.cardio_zone_4_name),
            stringResource(R.string.cardio_zone_4_desc),
            OpenSanumTheme.colors.warning,
        )
        else -> Triple(
            stringResource(R.string.cardio_zone_5_name),
            stringResource(R.string.cardio_zone_5_desc),
            MaterialTheme.colorScheme.error,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = zoneColor.copy(alpha = 0.14f),
            ) {
                Text(
                    text = "Z${zone.zone}",
                    style = MaterialTheme.typography.labelSmall.mono(),
                    color = zoneColor,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = zoneName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${zone.minBpm}–${zone.maxBpm} bpm",
                        style = MaterialTheme.typography.titleSmall.mono(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                val trackColor = OpenSanumTheme.colors.subtleBorder
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp),
                ) {
                    drawRoundRect(
                        color = trackColor,
                        size = size,
                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                    )
                    val fillFrac = (zone.maxPct / 100f).coerceIn(0.15f, 1f)
                    drawRoundRect(
                        color = zoneColor,
                        size = Size(size.width * fillFrac, size.height),
                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                    )
                }
            }
        }
        AnimatedVisibility(visible = expanded) {
            Text(
                text = "$zoneDesc (${zone.minPct}–${zone.maxPct}% HRR)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 38.dp),
            )
        }
    }
}

@Composable
private fun CenteredDeviationBar(
    deltaPercent: Double,
    accentColor: Color,
) {
    val trackColor = OpenSanumTheme.colors.subtleBorder
    val centerLineColor = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp),
    ) {
        val barHeight = 6.dp.toPx()
        val top = (size.height - barHeight) / 2f
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, top),
            size = Size(size.width, barHeight),
            cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f),
        )
        val clamped = (deltaPercent.toFloat() / 25f).coerceIn(-1f, 1f)
        val halfW = size.width / 2f
        val startX = if (clamped >= 0f) halfW else halfW + halfW * clamped
        val widthPx = kotlin.math.abs(halfW * clamped).coerceAtLeast(3.dp.toPx())
        drawRoundRect(
            color = accentColor,
            topLeft = Offset(startX, top),
            size = Size(widthPx, barHeight),
            cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f),
        )
        drawLine(
            color = centerLineColor,
            start = Offset(halfW, 0f),
            end = Offset(halfW, size.height),
            strokeWidth = 1.5.dp.toPx(),
        )
    }
}

@Composable
private fun AcwrSweetSpotBar(acwr: Double) {
    val minScale = 0.4f
    val maxScale = 1.8f
    val cuts = listOf(0.8f, 1.3f, 1.5f)
    val segmentColors = listOf(
        MaterialTheme.colorScheme.primary.copy(alpha = 0.40f),
        OpenSanumTheme.colors.success.copy(alpha = 0.72f),
        OpenSanumTheme.colors.warning.copy(alpha = 0.65f),
        MaterialTheme.colorScheme.error.copy(alpha = 0.65f),
    )
    val markerColor = MaterialTheme.colorScheme.onSurface
    val surfaceColor = MaterialTheme.colorScheme.surface

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp),
    ) {
        val barHeight = 6.dp.toPx()
        val top = (size.height - barHeight) / 2f
        val gap = 2.dp.toPx()
        val span = maxScale - minScale
        val bounds = listOf(minScale) + cuts + listOf(maxScale)

        for (i in 0 until bounds.lastIndex) {
            val s = ((bounds[i] - minScale) / span).coerceIn(0f, 1f)
            val e = ((bounds[i + 1] - minScale) / span).coerceIn(0f, 1f)
            val x = s * size.width + if (i > 0) gap / 2f else 0f
            val w = ((e - s) * size.width - if (i > 0 && i < bounds.lastIndex - 1) gap else gap / 2f).coerceAtLeast(1f)
            drawRoundRect(
                color = segmentColors[i],
                topLeft = Offset(x, top),
                size = Size(w, barHeight),
                cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f),
            )
        }
        val frac = ((acwr.toFloat() - minScale) / span).coerceIn(0.02f, 0.98f)
        val cx = frac * size.width
        val cy = size.height / 2f
        drawCircle(color = surfaceColor, radius = 6.dp.toPx(), center = Offset(cx, cy))
        drawCircle(color = markerColor, radius = 4.dp.toPx(), center = Offset(cx, cy))
    }
}

@Composable
private fun QuickVitalCell(
    label: String,
    value: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.eyebrow(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.mono(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CardioVerticalHairline() {
    Box(
        modifier = Modifier
            .width(0.5.dp)
            .fillMaxHeight()
            .background(OpenSanumTheme.colors.subtleBorder),
    )
}

@Composable
private fun ratingLabelAndColor(rating: CardiometabolicRating): Pair<String, Color> = when (rating) {
    CardiometabolicRating.OPTIMAL -> stringResource(R.string.cardio_rating_optimal) to OpenSanumTheme.colors.success
    CardiometabolicRating.GOOD -> stringResource(R.string.cardio_rating_good) to MaterialTheme.colorScheme.primary
    CardiometabolicRating.MODERATE -> stringResource(R.string.cardio_rating_moderate) to OpenSanumTheme.colors.warning
    CardiometabolicRating.ATTENTION -> stringResource(R.string.cardio_rating_attention) to MaterialTheme.colorScheme.error
}

@Composable
private fun vo2CategoryLabel(cat: Vo2MaxCategory): String = when (cat) {
    Vo2MaxCategory.POOR -> stringResource(R.string.cardio_vo2_poor)
    Vo2MaxCategory.FAIR -> stringResource(R.string.cardio_vo2_fair)
    Vo2MaxCategory.GOOD -> stringResource(R.string.cardio_vo2_good)
    Vo2MaxCategory.EXCELLENT -> stringResource(R.string.cardio_vo2_excellent)
    Vo2MaxCategory.SUPERIOR -> stringResource(R.string.cardio_vo2_superior)
}

@Composable
private fun autonomicStatusLabelAndColor(status: AutonomicStatus): Pair<String, Color> = when (status) {
    AutonomicStatus.PRIMED -> stringResource(R.string.cardio_autonomic_primed) to OpenSanumTheme.colors.success
    AutonomicStatus.BALANCED -> stringResource(R.string.cardio_autonomic_balanced) to MaterialTheme.colorScheme.primary
    AutonomicStatus.STRAINED -> stringResource(R.string.cardio_autonomic_strained) to OpenSanumTheme.colors.warning
    AutonomicStatus.FATIGUED -> stringResource(R.string.cardio_autonomic_fatigued) to MaterialTheme.colorScheme.error
}

@Composable
private fun acwrZoneLabelAndColor(zone: AcwrZone): Pair<String, Color> = when (zone) {
    AcwrZone.UNDERLOAD -> stringResource(R.string.cardio_acwr_underload) to MaterialTheme.colorScheme.primary
    AcwrZone.OPTIMAL -> stringResource(R.string.cardio_acwr_optimal) to OpenSanumTheme.colors.success
    AcwrZone.CAUTION -> stringResource(R.string.cardio_acwr_caution) to OpenSanumTheme.colors.warning
    AcwrZone.OVERLOAD -> stringResource(R.string.cardio_acwr_overload) to MaterialTheme.colorScheme.error
}
