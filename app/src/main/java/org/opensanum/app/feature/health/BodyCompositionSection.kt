package org.opensanum.app.feature.health

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import org.opensanum.app.R
import org.opensanum.designsystem.components.HealthTrendChart
import org.opensanum.designsystem.components.OpenSanumChoiceChip
import org.opensanum.designsystem.components.OpenSanumGroupedCard
import org.opensanum.designsystem.components.OpenSanumHairlineDivider
import org.opensanum.designsystem.components.StatusPill
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.eyebrow
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.common.ObservationId
import org.opensanum.domain.health.BiologicalSex
import org.opensanum.domain.health.BmiCategory
import org.opensanum.domain.health.BmrMethod
import org.opensanum.domain.health.BodyCompositionCalculator
import org.opensanum.domain.health.BodyCompositionSnapshot
import org.opensanum.domain.health.BodyFatCategory
import org.opensanum.domain.health.BodyFatMethod
import org.opensanum.domain.health.BodyFatMethodPreference
import org.opensanum.domain.health.FfmiCategory
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.RiskBand
import org.opensanum.domain.health.UserHealthProfile
import org.opensanum.domain.health.VerificationStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BodyCompositionCard(
    profile: UserHealthProfile,
    observations: List<HealthObservation> = emptyList(),
    history: List<BodyCompositionSnapshot> = emptyList(),
    onEditMeasures: () -> Unit,
    onOpenPrecisionMeasures: () -> Unit = onEditMeasures,
    onSelectPreferredMethod: (BodyFatMethodPreference) -> Unit = {},
    onDeleteSnapshot: (String) -> Unit = {},
    onLogSnapshot: (Double) -> Unit,
    onExplainTopic: (HealthMetricTopic) -> Unit,
    onAskAssistant: (String) -> Unit,
) {
    val summary by produceState(
        initialValue = remember(profile) { profile.bodyComposition },
        key1 = profile,
        key2 = observations,
    ) {
        value = withContext(Dispatchers.Default) {
            BodyCompositionCalculator.calculate(profile, observations)
        }
    }
    val askPrompt = stringResource(R.string.body_comp_ask_ai_prompt)
    var showMethodsBreakdown by remember { mutableStateOf(false) }
    var showHistorySection by remember { mutableStateOf(false) }
    var historyMetricIdx by remember { mutableIntStateOf(0) }

    OpenSanumGroupedCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 3-column circumference strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .clickable(onClick = onEditMeasures),
            ) {
                MeasureStatCell(
                    label = stringResource(R.string.profile_waist),
                    value = profile.waistCm?.let { "${String.format(Locale.US, "%.1f", it)} cm" } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                VerticalHairline()
                MeasureStatCell(
                    label = stringResource(R.string.profile_neck),
                    value = profile.neckCm?.let { "${String.format(Locale.US, "%.1f", it)} cm" } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                VerticalHairline()
                MeasureStatCell(
                    label = stringResource(R.string.profile_hip),
                    value = profile.hipCm?.let { "${String.format(Locale.US, "%.1f", it)} cm" } ?: "—",
                    modifier = Modifier.weight(1f),
                )
            }

            if (summary.bodyFatPercent != null) {
                val bf = summary.bodyFatPercent!!
                OpenSanumHairlineDivider(insetStart = 16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showHistorySection = !showHistorySection }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.body_comp_history_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.body_comp_history_count, history.size),
                            style = MaterialTheme.typography.labelSmall.mono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = if (showHistorySection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                AnimatedVisibility(visible = showHistorySection) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (history.isEmpty()) {
                            Text(
                                text = stringResource(R.string.body_comp_history_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            if (history.size >= 2) {
                                val latest = history.first()
                                val oldest = history.last()
                                val deltas = buildList {
                                    if (latest.weightKg != null && oldest.weightKg != null) {
                                        val d = latest.weightKg!! - oldest.weightKg!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} kg")
                                    }
                                    if (latest.bodyFatPercent != null && oldest.bodyFatPercent != null) {
                                        val d = latest.bodyFatPercent!! - oldest.bodyFatPercent!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)}%")
                                    }
                                    if (latest.leanBodyMassKg != null && oldest.leanBodyMassKg != null) {
                                        val d = latest.leanBodyMassKg!! - oldest.leanBodyMassKg!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} kg LBM")
                                    }
                                    if (latest.waistCm != null && oldest.waistCm != null) {
                                        val d = latest.waistCm!! - oldest.waistCm!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} cm")
                                    }
                                }
                                if (deltas.isNotEmpty()) {
                                    Text(
                                        text = stringResource(R.string.body_comp_history_delta_summary, deltas.joinToString(" · ")),
                                        style = MaterialTheme.typography.labelSmall.mono(),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            val tabs = listOf(
                                stringResource(R.string.body_comp_history_tab_bf) to "%",
                                stringResource(R.string.body_comp_history_tab_weight) to "kg",
                                stringResource(R.string.body_comp_history_tab_lean) to "kg",
                                stringResource(R.string.body_comp_history_tab_waist) to "cm",
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                tabs.forEachIndexed { idx, (label, _) ->
                                    OpenSanumChoiceChip(
                                        label = label,
                                        selected = historyMetricIdx == idx,
                                        onClick = { historyMetricIdx = idx },
                                    )
                                }
                            }

                            val (metricLabel, metricUnit) = tabs[historyMetricIdx.coerceIn(0, tabs.lastIndex)]
                            val chartSeries = remember(history, historyMetricIdx) {
                                history.mapNotNull { snap ->
                                    val v = when (historyMetricIdx) {
                                        0 -> snap.bodyFatPercent
                                        1 -> snap.weightKg
                                        2 -> snap.leanBodyMassKg
                                        else -> snap.waistCm
                                    } ?: return@mapNotNull null
                                    HealthObservation(
                                        id = ObservationId(snap.id),
                                        code = "hist_$historyMetricIdx",
                                        label = metricLabel,
                                        rawValue = String.format(Locale.US, "%.1f", v),
                                        numericValue = BigDecimal.valueOf(v),
                                        unit = metricUnit,
                                        source = snap.source,
                                        verificationStatus = VerificationStatus.CONFIRMED,
                                        observedAt = snap.recordedAt,
                                    )
                                }
                            }
                            if (chartSeries.size >= 2) {
                                HealthTrendChart(label = metricLabel, observations = chartSeries)
                            }

                            history.take(8).forEach { snap ->
                                val dateStr = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(snap.recordedAt))
                                val summaryText = listOfNotNull(
                                    snap.bodyFatPercent?.let { "${String.format(Locale.US, "%.1f", it)}%" },
                                    snap.weightKg?.let { "${String.format(Locale.US, "%.1f", it)} kg" },
                                    snap.leanBodyMassKg?.let { "${String.format(Locale.US, "%.1f", it)} kg LBM" },
                                    snap.waistCm?.let { "${String.format(Locale.US, "%.1f", it)} cm" },
                                ).joinToString(" · ")
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dateStr,
                                            style = MaterialTheme.typography.labelSmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = summaryText.ifBlank { "—" },
                                            style = MaterialTheme.typography.bodySmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteSnapshot(snap.id) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = stringResource(R.string.body_comp_history_delete_cd),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OpenSanumHairlineDivider(insetStart = 0.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onExplainTopic(HealthMetricTopic.BODY_FAT) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.body_comp_body_fat).uppercase(),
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
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "${String.format(Locale.US, "%.1f", bf)}%",
                                    style = MaterialTheme.typography.headlineMedium.mono(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                val methodLabel = summary.bodyFatMethod?.let { bodyFatMethodLabel(it, profile.referenceBodyFatSource) }.orEmpty()
                                if (methodLabel.isNotBlank()) {
                                    Text(
                                        text = methodLabel,
                                        style = MaterialTheme.typography.labelSmall.mono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 4.dp),
                                    )
                                }
                            }
                        }
                        summary.bodyFatCategory?.let { cat ->
                            val (catLabel, catColor) = bodyFatCategoryLabelAndColor(cat)
                            StatusPill(
                                text = catLabel,
                                icon = null,
                                tint = catColor,
                                showDot = true,
                            )
                        }
                    }

                    BodyFatRangeBar(
                        sex = profile.sex,
                        bodyFatPercent = bf,
                    )

                    if (summary.bodyFatMethod == BodyFatMethod.RFM) {
                        Text(
                            text = stringResource(R.string.body_comp_add_neck_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    summary.calibrationOffsetPercent?.let { offset ->
                        val sign = if (offset >= 0.0) "+" else ""
                        val calSrc = summary.calibrationSource.orEmpty().ifBlank {
                            stringResource(R.string.body_comp_method_reference)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = stringResource(
                                    R.string.body_comp_calibrated_badge,
                                    calSrc,
                                    "$sign${String.format(Locale.US, "%.1f", offset)}",
                                ),
                                style = MaterialTheme.typography.labelSmall.mono(),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    if (summary.bodyFatRangeMin != null && summary.bodyFatRangeMax != null) {
                        val methodCount = summary.bodyFatEstimates.count { it.method != BodyFatMethod.TAPE_CONSENSUS }
                        Text(
                            text = stringResource(
                                R.string.body_comp_range_caption,
                                methodCount,
                                String.format(Locale.US, "%.1f", summary.bodyFatRangeMin),
                                String.format(Locale.US, "%.1f", summary.bodyFatRangeMax),
                            ),
                            style = MaterialTheme.typography.labelSmall.mono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (summary.bmiLikelyOverestimatesFat) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = null,
                                tint = OpenSanumTheme.colors.success,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.body_comp_bmi_muscle_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            } else {
                OpenSanumHairlineDivider(insetStart = 16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showHistorySection = !showHistorySection }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.body_comp_history_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.body_comp_history_count, history.size),
                            style = MaterialTheme.typography.labelSmall.mono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = if (showHistorySection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                AnimatedVisibility(visible = showHistorySection) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (history.isEmpty()) {
                            Text(
                                text = stringResource(R.string.body_comp_history_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            if (history.size >= 2) {
                                val latest = history.first()
                                val oldest = history.last()
                                val deltas = buildList {
                                    if (latest.weightKg != null && oldest.weightKg != null) {
                                        val d = latest.weightKg!! - oldest.weightKg!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} kg")
                                    }
                                    if (latest.bodyFatPercent != null && oldest.bodyFatPercent != null) {
                                        val d = latest.bodyFatPercent!! - oldest.bodyFatPercent!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)}%")
                                    }
                                    if (latest.leanBodyMassKg != null && oldest.leanBodyMassKg != null) {
                                        val d = latest.leanBodyMassKg!! - oldest.leanBodyMassKg!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} kg LBM")
                                    }
                                    if (latest.waistCm != null && oldest.waistCm != null) {
                                        val d = latest.waistCm!! - oldest.waistCm!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} cm")
                                    }
                                }
                                if (deltas.isNotEmpty()) {
                                    Text(
                                        text = stringResource(R.string.body_comp_history_delta_summary, deltas.joinToString(" · ")),
                                        style = MaterialTheme.typography.labelSmall.mono(),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            val tabs = listOf(
                                stringResource(R.string.body_comp_history_tab_bf) to "%",
                                stringResource(R.string.body_comp_history_tab_weight) to "kg",
                                stringResource(R.string.body_comp_history_tab_lean) to "kg",
                                stringResource(R.string.body_comp_history_tab_waist) to "cm",
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                tabs.forEachIndexed { idx, (label, _) ->
                                    OpenSanumChoiceChip(
                                        label = label,
                                        selected = historyMetricIdx == idx,
                                        onClick = { historyMetricIdx = idx },
                                    )
                                }
                            }

                            val (metricLabel, metricUnit) = tabs[historyMetricIdx.coerceIn(0, tabs.lastIndex)]
                            val chartSeries = remember(history, historyMetricIdx) {
                                history.mapNotNull { snap ->
                                    val v = when (historyMetricIdx) {
                                        0 -> snap.bodyFatPercent
                                        1 -> snap.weightKg
                                        2 -> snap.leanBodyMassKg
                                        else -> snap.waistCm
                                    } ?: return@mapNotNull null
                                    HealthObservation(
                                        id = ObservationId(snap.id),
                                        code = "hist_$historyMetricIdx",
                                        label = metricLabel,
                                        rawValue = String.format(Locale.US, "%.1f", v),
                                        numericValue = BigDecimal.valueOf(v),
                                        unit = metricUnit,
                                        source = snap.source,
                                        verificationStatus = VerificationStatus.CONFIRMED,
                                        observedAt = snap.recordedAt,
                                    )
                                }
                            }
                            if (chartSeries.size >= 2) {
                                HealthTrendChart(label = metricLabel, observations = chartSeries)
                            }

                            history.take(8).forEach { snap ->
                                val dateStr = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(snap.recordedAt))
                                val summaryText = listOfNotNull(
                                    snap.bodyFatPercent?.let { "${String.format(Locale.US, "%.1f", it)}%" },
                                    snap.weightKg?.let { "${String.format(Locale.US, "%.1f", it)} kg" },
                                    snap.leanBodyMassKg?.let { "${String.format(Locale.US, "%.1f", it)} kg LBM" },
                                    snap.waistCm?.let { "${String.format(Locale.US, "%.1f", it)} cm" },
                                ).joinToString(" · ")
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dateStr,
                                            style = MaterialTheme.typography.labelSmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = summaryText.ifBlank { "—" },
                                            style = MaterialTheme.typography.bodySmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteSnapshot(snap.id) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = stringResource(R.string.body_comp_history_delete_cd),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OpenSanumHairlineDivider(insetStart = 0.dp)
                val guidanceText = when {
                    profile.sex == BiologicalSex.UNSPECIFIED -> stringResource(R.string.body_comp_need_sex)
                    profile.sex == BiologicalSex.FEMALE -> stringResource(R.string.body_comp_need_measures_female)
                    else -> stringResource(R.string.body_comp_need_measures_male)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onEditMeasures)
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Straighten,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = guidanceText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (summary.leanBodyMassKg != null) {
                OpenSanumHairlineDivider(insetStart = 16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showHistorySection = !showHistorySection }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.body_comp_history_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.body_comp_history_count, history.size),
                            style = MaterialTheme.typography.labelSmall.mono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = if (showHistorySection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                AnimatedVisibility(visible = showHistorySection) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (history.isEmpty()) {
                            Text(
                                text = stringResource(R.string.body_comp_history_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            if (history.size >= 2) {
                                val latest = history.first()
                                val oldest = history.last()
                                val deltas = buildList {
                                    if (latest.weightKg != null && oldest.weightKg != null) {
                                        val d = latest.weightKg!! - oldest.weightKg!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} kg")
                                    }
                                    if (latest.bodyFatPercent != null && oldest.bodyFatPercent != null) {
                                        val d = latest.bodyFatPercent!! - oldest.bodyFatPercent!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)}%")
                                    }
                                    if (latest.leanBodyMassKg != null && oldest.leanBodyMassKg != null) {
                                        val d = latest.leanBodyMassKg!! - oldest.leanBodyMassKg!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} kg LBM")
                                    }
                                    if (latest.waistCm != null && oldest.waistCm != null) {
                                        val d = latest.waistCm!! - oldest.waistCm!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} cm")
                                    }
                                }
                                if (deltas.isNotEmpty()) {
                                    Text(
                                        text = stringResource(R.string.body_comp_history_delta_summary, deltas.joinToString(" · ")),
                                        style = MaterialTheme.typography.labelSmall.mono(),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            val tabs = listOf(
                                stringResource(R.string.body_comp_history_tab_bf) to "%",
                                stringResource(R.string.body_comp_history_tab_weight) to "kg",
                                stringResource(R.string.body_comp_history_tab_lean) to "kg",
                                stringResource(R.string.body_comp_history_tab_waist) to "cm",
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                tabs.forEachIndexed { idx, (label, _) ->
                                    OpenSanumChoiceChip(
                                        label = label,
                                        selected = historyMetricIdx == idx,
                                        onClick = { historyMetricIdx = idx },
                                    )
                                }
                            }

                            val (metricLabel, metricUnit) = tabs[historyMetricIdx.coerceIn(0, tabs.lastIndex)]
                            val chartSeries = remember(history, historyMetricIdx) {
                                history.mapNotNull { snap ->
                                    val v = when (historyMetricIdx) {
                                        0 -> snap.bodyFatPercent
                                        1 -> snap.weightKg
                                        2 -> snap.leanBodyMassKg
                                        else -> snap.waistCm
                                    } ?: return@mapNotNull null
                                    HealthObservation(
                                        id = ObservationId(snap.id),
                                        code = "hist_$historyMetricIdx",
                                        label = metricLabel,
                                        rawValue = String.format(Locale.US, "%.1f", v),
                                        numericValue = BigDecimal.valueOf(v),
                                        unit = metricUnit,
                                        source = snap.source,
                                        verificationStatus = VerificationStatus.CONFIRMED,
                                        observedAt = snap.recordedAt,
                                    )
                                }
                            }
                            if (chartSeries.size >= 2) {
                                HealthTrendChart(label = metricLabel, observations = chartSeries)
                            }

                            history.take(8).forEach { snap ->
                                val dateStr = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(snap.recordedAt))
                                val summaryText = listOfNotNull(
                                    snap.bodyFatPercent?.let { "${String.format(Locale.US, "%.1f", it)}%" },
                                    snap.weightKg?.let { "${String.format(Locale.US, "%.1f", it)} kg" },
                                    snap.leanBodyMassKg?.let { "${String.format(Locale.US, "%.1f", it)} kg LBM" },
                                    snap.waistCm?.let { "${String.format(Locale.US, "%.1f", it)} cm" },
                                ).joinToString(" · ")
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dateStr,
                                            style = MaterialTheme.typography.labelSmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = summaryText.ifBlank { "—" },
                                            style = MaterialTheme.typography.bodySmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteSnapshot(snap.id) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = stringResource(R.string.body_comp_history_delete_cd),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OpenSanumHairlineDivider(insetStart = 0.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                ) {
                    MeasureStatCell(
                        label = stringResource(R.string.body_comp_lean_mass),
                        value = "${String.format(Locale.US, "%.1f", summary.leanBodyMassKg)} kg",
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onExplainTopic(HealthMetricTopic.LEAN_FAT_MASS) },
                    )
                    VerticalHairline()
                    MeasureStatCell(
                        label = stringResource(R.string.body_comp_fat_mass),
                        value = summary.fatMassKg?.let { "${String.format(Locale.US, "%.1f", it)} kg" } ?: "—",
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onExplainTopic(HealthMetricTopic.LEAN_FAT_MASS) },
                    )
                    VerticalHairline()
                    MeasureStatCell(
                        label = stringResource(R.string.body_comp_ffmi),
                        value = summary.ffmi?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                        subtitle = summary.ffmiCategory?.let { ffmiCategoryLabel(it) },
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onExplainTopic(HealthMetricTopic.FFMI) },
                    )
                }
            }

            if (summary.waistToHeightRatio != null) {
                OpenSanumHairlineDivider(insetStart = 16.dp)
                val band = summary.waistToHeightBand
                IndexRow(
                    label = stringResource(R.string.body_comp_whtr),
                    value = String.format(Locale.US, "%.2f", summary.waistToHeightRatio),
                    pill = band?.let { riskBandLabelAndColor(it) },
                    onHelpClick = { onExplainTopic(HealthMetricTopic.WHTR) },
                )
            }

            if (summary.waistToHipRatio != null) {
                OpenSanumHairlineDivider(insetStart = 16.dp)
                val band = summary.waistToHipBand
                IndexRow(
                    label = stringResource(R.string.body_comp_whr),
                    value = String.format(Locale.US, "%.2f", summary.waistToHipRatio),
                    pill = band?.let { riskBandLabelAndColor(it) },
                    onHelpClick = { onExplainTopic(HealthMetricTopic.WHR) },
                )
            }

            summary.bmrKcal?.let { bmrKcal ->
                OpenSanumHairlineDivider(insetStart = 16.dp)
                val methodCaption = when (summary.bmrMethod) {
                    BmrMethod.KATCH_MCARDLE -> stringResource(R.string.body_comp_bmr_katch)
                    BmrMethod.MIFFLIN_ST_JEOR -> stringResource(R.string.body_comp_bmr_mifflin)
                    null -> null
                }
                IndexRow(
                    label = stringResource(R.string.body_comp_bmr),
                    value = stringResource(R.string.body_comp_bmr_unit, bmrKcal),
                    subtitle = methodCaption,
                    onHelpClick = { onExplainTopic(HealthMetricTopic.BMR) },
                )
            }

            if (summary.bmi != null) {
                OpenSanumHairlineDivider(insetStart = 16.dp)
                val bmiCatLabel = summary.bmiCategory?.let { bmiCategoryLabel(it) }
                val bmiSubtitle = if (summary.bmiLikelyOverestimatesFat && bmiCatLabel != null) {
                    stringResource(R.string.body_comp_bmi_muscle_subtitle, bmiCatLabel)
                } else {
                    bmiCatLabel
                }
                IndexRow(
                    label = stringResource(R.string.body_comp_bmi_ref),
                    value = String.format(Locale.US, "%.1f", summary.bmi),
                    subtitle = bmiSubtitle,
                    onHelpClick = { onExplainTopic(HealthMetricTopic.BMI) },
                )
            }

            if (summary.bodyFatPercent != null) {
                OpenSanumHairlineDivider(insetStart = 16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showMethodsBreakdown = !showMethodsBreakdown }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.body_comp_methods_precision),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (profile.preferredBodyFatMethod == BodyFatMethodPreference.AUTO) {
                                stringResource(R.string.body_comp_method_auto_short)
                            } else {
                                summary.bodyFatMethod?.let { bodyFatMethodLabel(it, profile.referenceBodyFatSource) }.orEmpty()
                            },
                            style = MaterialTheme.typography.labelSmall.mono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = if (showMethodsBreakdown) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                AnimatedVisibility(visible = showMethodsBreakdown) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MethodSelectionRow(
                            label = stringResource(R.string.body_comp_method_auto),
                            valueText = null,
                            selected = profile.preferredBodyFatMethod == BodyFatMethodPreference.AUTO,
                            onClick = { onSelectPreferredMethod(BodyFatMethodPreference.AUTO) },
                        )
                        summary.bodyFatEstimates.forEach { est ->
                            val pref = methodToPreference(est.method)
                            val displayPct = if (summary.calibrationOffsetPercent != null && est.method != BodyFatMethod.REFERENCE_SCAN) {
                                (est.percent + summary.calibrationOffsetPercent!!).coerceIn(2.0, 70.0)
                            } else {
                                est.percent
                            }
                            val baseLabel = bodyFatMethodLabel(est.method, profile.referenceBodyFatSource)
                            val samples = est.sampleCount
                            val rowLabel = if (est.method == BodyFatMethod.BIA_HEALTH_CONNECT && samples != null) {
                                stringResource(R.string.body_comp_bia_samples, baseLabel, samples)
                            } else {
                                baseLabel
                            }
                            MethodSelectionRow(
                                label = rowLabel,
                                valueText = "${String.format(Locale.US, "%.1f", displayPct)}%",
                                selected = profile.preferredBodyFatMethod == pref,
                                onClick = { onSelectPreferredMethod(pref) },
                            )
                        }
                        FilledTonalButton(
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            onClick = onOpenPrecisionMeasures,
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Icon(Icons.Rounded.Straighten, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.body_comp_add_precision_btn),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }

                OpenSanumHairlineDivider(insetStart = 16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showHistorySection = !showHistorySection }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.body_comp_history_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.body_comp_history_count, history.size),
                            style = MaterialTheme.typography.labelSmall.mono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = if (showHistorySection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                AnimatedVisibility(visible = showHistorySection) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (history.isEmpty()) {
                            Text(
                                text = stringResource(R.string.body_comp_history_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            if (history.size >= 2) {
                                val latest = history.first()
                                val oldest = history.last()
                                val deltas = buildList {
                                    if (latest.weightKg != null && oldest.weightKg != null) {
                                        val d = latest.weightKg!! - oldest.weightKg!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} kg")
                                    }
                                    if (latest.bodyFatPercent != null && oldest.bodyFatPercent != null) {
                                        val d = latest.bodyFatPercent!! - oldest.bodyFatPercent!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)}%")
                                    }
                                    if (latest.leanBodyMassKg != null && oldest.leanBodyMassKg != null) {
                                        val d = latest.leanBodyMassKg!! - oldest.leanBodyMassKg!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} kg LBM")
                                    }
                                    if (latest.waistCm != null && oldest.waistCm != null) {
                                        val d = latest.waistCm!! - oldest.waistCm!!
                                        add("${if (d >= 0) "+" else ""}${String.format(Locale.US, "%.1f", d)} cm")
                                    }
                                }
                                if (deltas.isNotEmpty()) {
                                    Text(
                                        text = stringResource(R.string.body_comp_history_delta_summary, deltas.joinToString(" · ")),
                                        style = MaterialTheme.typography.labelSmall.mono(),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            val tabs = listOf(
                                stringResource(R.string.body_comp_history_tab_bf) to "%",
                                stringResource(R.string.body_comp_history_tab_weight) to "kg",
                                stringResource(R.string.body_comp_history_tab_lean) to "kg",
                                stringResource(R.string.body_comp_history_tab_waist) to "cm",
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                tabs.forEachIndexed { idx, (label, _) ->
                                    OpenSanumChoiceChip(
                                        label = label,
                                        selected = historyMetricIdx == idx,
                                        onClick = { historyMetricIdx = idx },
                                    )
                                }
                            }

                            val (metricLabel, metricUnit) = tabs[historyMetricIdx.coerceIn(0, tabs.lastIndex)]
                            val chartSeries = remember(history, historyMetricIdx) {
                                history.mapNotNull { snap ->
                                    val v = when (historyMetricIdx) {
                                        0 -> snap.bodyFatPercent
                                        1 -> snap.weightKg
                                        2 -> snap.leanBodyMassKg
                                        else -> snap.waistCm
                                    } ?: return@mapNotNull null
                                    HealthObservation(
                                        id = ObservationId(snap.id),
                                        code = "hist_$historyMetricIdx",
                                        label = metricLabel,
                                        rawValue = String.format(Locale.US, "%.1f", v),
                                        numericValue = BigDecimal.valueOf(v),
                                        unit = metricUnit,
                                        source = snap.source,
                                        verificationStatus = VerificationStatus.CONFIRMED,
                                        observedAt = snap.recordedAt,
                                    )
                                }
                            }
                            if (chartSeries.size >= 2) {
                                HealthTrendChart(label = metricLabel, observations = chartSeries)
                            }

                            history.take(8).forEach { snap ->
                                val dateStr = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(snap.recordedAt))
                                val summaryText = listOfNotNull(
                                    snap.bodyFatPercent?.let { "${String.format(Locale.US, "%.1f", it)}%" },
                                    snap.weightKg?.let { "${String.format(Locale.US, "%.1f", it)} kg" },
                                    snap.leanBodyMassKg?.let { "${String.format(Locale.US, "%.1f", it)} kg LBM" },
                                    snap.waistCm?.let { "${String.format(Locale.US, "%.1f", it)} cm" },
                                ).joinToString(" · ")
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dateStr,
                                            style = MaterialTheme.typography.labelSmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = summaryText.ifBlank { "—" },
                                            style = MaterialTheme.typography.bodySmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteSnapshot(snap.id) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = stringResource(R.string.body_comp_history_delete_cd),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OpenSanumHairlineDivider(insetStart = 0.dp)
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        onClick = { onAskAssistant(askPrompt) },
                    ) {
                        Icon(Icons.Rounded.Biotech, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.body_comp_ask_ai), style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        onClick = { onLogSnapshot(summary.bodyFatPercent!!) },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.body_comp_log_snapshot), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun BodyCompositionLivePreview(
    profile: UserHealthProfile,
    observations: List<HealthObservation> = emptyList(),
) {
    val summary by produceState(
        initialValue = remember(profile) { profile.bodyComposition },
        key1 = profile,
        key2 = observations,
    ) {
        value = withContext(Dispatchers.Default) {
            BodyCompositionCalculator.calculate(profile, observations)
        }
    }
    if (!summary.hasAnyMetric) return

    OpenSanumGroupedCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.body_comp_live_preview).uppercase(),
                style = MaterialTheme.typography.labelSmall.eyebrow(),
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                summary.bodyFatPercent?.let { bf ->
                    PreviewStat(
                        label = stringResource(R.string.body_comp_body_fat),
                        value = "${String.format(Locale.US, "%.1f", bf)}%",
                        modifier = Modifier.weight(1f),
                    )
                }
                summary.leanBodyMassKg?.let { lbm ->
                    PreviewStat(
                        label = stringResource(R.string.body_comp_lean_mass),
                        value = "${String.format(Locale.US, "%.1f", lbm)} kg",
                        modifier = Modifier.weight(1f),
                    )
                }
                summary.waistToHeightRatio?.let { whtr ->
                    PreviewStat(
                        label = stringResource(R.string.body_comp_whtr),
                        value = String.format(Locale.US, "%.2f", whtr),
                        modifier = Modifier.weight(1f),
                    )
                }
                summary.bmrKcal?.let { kcal ->
                    PreviewStat(
                        label = stringResource(R.string.body_comp_bmr),
                        value = "$kcal",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun BodyFatRangeBar(
    sex: BiologicalSex,
    bodyFatPercent: Double,
) {
    val maxScale = if (sex == BiologicalSex.FEMALE) 42f else 35f
    val minScale = if (sex == BiologicalSex.FEMALE) 10f else 3f
    val cuts = if (sex == BiologicalSex.FEMALE) {
        listOf(14f, 21f, 25f, 32f)
    } else {
        listOf(6f, 14f, 18f, 25f)
    }
    val markerColor = MaterialTheme.colorScheme.onSurface
    val surfaceColor = MaterialTheme.colorScheme.surface

    val segmentColors = listOf(
        Color(0xFF38BDF8), // Essential: sky blue
        Color(0xFF10B981), // Athletic: emerald
        Color(0xFF2DD4BF), // Fitness: vivid mint/teal
        Color(0xFFF59E0B), // Acceptable: warm amber gold
        Color(0xFFEF4444), // High: coral red
    )

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp),
    ) {
        val barHeight = 8.dp.toPx()
        val top = (size.height - barHeight) / 2f
        val gap = 2.5.dp.toPx()
        val totalSpan = maxScale - minScale
        val boundaries = listOf(minScale) + cuts + listOf(maxScale)

        for (i in 0 until boundaries.lastIndex) {
            val startFrac = ((boundaries[i] - minScale) / totalSpan).coerceIn(0f, 1f)
            val endFrac = ((boundaries[i + 1] - minScale) / totalSpan).coerceIn(0f, 1f)
            val x = startFrac * size.width + if (i > 0) gap / 2f else 0f
            val w = ((endFrac - startFrac) * size.width - if (i > 0 && i < boundaries.lastIndex - 1) gap else gap / 2f)
                .coerceAtLeast(1f)
            drawRoundRect(
                color = segmentColors[i],
                topLeft = Offset(x, top),
                size = Size(w, barHeight),
                cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f),
            )
        }

        val markerFrac = ((bodyFatPercent.toFloat() - minScale) / totalSpan).coerceIn(0.02f, 0.98f)
        val cx = markerFrac * size.width
        val cy = size.height / 2f
        drawCircle(color = surfaceColor, radius = 7.dp.toPx(), center = Offset(cx, cy))
        drawCircle(color = markerColor, radius = 4.5.dp.toPx(), center = Offset(cx, cy))
    }
}

@Composable
private fun MeasureStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Column(
        modifier = modifier.padding(horizontal = 8.dp, vertical = 12.dp),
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
private fun IndexRow(
    label: String,
    value: String,
    subtitle: String? = null,
    pill: Pair<String, Color>? = null,
    onHelpClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onHelpClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Icon(
                    imageVector = Icons.Outlined.HelpOutline,
                    contentDescription = stringResource(R.string.health_help_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.mono(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (pill != null) {
                StatusPill(
                    text = pill.first,
                    icon = null,
                    tint = pill.second,
                    showDot = true,
                )
            }
        }
    }
}

@Composable
private fun PreviewStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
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
    }
}

@Composable
private fun VerticalHairline() {
    Box(
        modifier = Modifier
            .width(0.5.dp)
            .fillMaxHeight()
            .background(OpenSanumTheme.colors.subtleBorder),
    )
}

@Composable
private fun bodyFatCategoryLabelAndColor(category: BodyFatCategory): Pair<String, Color> = when (category) {
    BodyFatCategory.ESSENTIAL -> stringResource(R.string.bf_cat_essential) to MaterialTheme.colorScheme.primary
    BodyFatCategory.ATHLETIC -> stringResource(R.string.bf_cat_athletic) to OpenSanumTheme.colors.success
    BodyFatCategory.FITNESS -> stringResource(R.string.bf_cat_fitness) to OpenSanumTheme.colors.success
    BodyFatCategory.ACCEPTABLE -> stringResource(R.string.bf_cat_acceptable) to MaterialTheme.colorScheme.primary
    BodyFatCategory.HIGH -> stringResource(R.string.bf_cat_high) to MaterialTheme.colorScheme.error
}

@Composable
private fun ffmiCategoryLabel(category: FfmiCategory): String = when (category) {
    FfmiCategory.BELOW_AVERAGE -> stringResource(R.string.ffmi_cat_below_avg)
    FfmiCategory.AVERAGE -> stringResource(R.string.ffmi_cat_average)
    FfmiCategory.ABOVE_AVERAGE -> stringResource(R.string.ffmi_cat_above_avg)
    FfmiCategory.ATHLETIC -> stringResource(R.string.ffmi_cat_athletic)
    FfmiCategory.SUPERIOR -> stringResource(R.string.ffmi_cat_superior)
}

@Composable
private fun riskBandLabelAndColor(band: RiskBand): Pair<String, Color> = when (band) {
    RiskBand.LOW -> stringResource(R.string.risk_band_low) to MaterialTheme.colorScheme.primary
    RiskBand.HEALTHY -> stringResource(R.string.risk_band_healthy) to OpenSanumTheme.colors.success
    RiskBand.MODERATE -> stringResource(R.string.risk_band_moderate) to OpenSanumTheme.colors.warning
    RiskBand.HIGH -> stringResource(R.string.risk_band_high) to MaterialTheme.colorScheme.error
}

@Composable
private fun MethodSelectionRow(
    label: String,
    valueText: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                Spacer(Modifier.size(16.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (valueText != null) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.mono(),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun bodyFatMethodLabel(method: BodyFatMethod, referenceSource: String): String = when (method) {
    BodyFatMethod.REFERENCE_SCAN -> referenceSource.trim().ifBlank { stringResource(R.string.body_comp_method_reference) }
    BodyFatMethod.JACKSON_POLLOCK_7 -> stringResource(R.string.body_comp_method_jp7)
    BodyFatMethod.JACKSON_POLLOCK_3 -> stringResource(R.string.body_comp_method_jp3)
    BodyFatMethod.BIA_HEALTH_CONNECT -> stringResource(R.string.body_comp_method_bia)
    BodyFatMethod.TAPE_CONSENSUS -> stringResource(R.string.body_comp_method_consensus)
    BodyFatMethod.US_NAVY -> stringResource(R.string.body_comp_method_navy)
    BodyFatMethod.COVERT_BAILEY -> stringResource(R.string.body_comp_method_covert)
    BodyFatMethod.YMCA -> stringResource(R.string.body_comp_method_ymca)
    BodyFatMethod.RFM -> stringResource(R.string.body_comp_method_rfm)
}

private fun methodToPreference(method: BodyFatMethod): BodyFatMethodPreference = when (method) {
    BodyFatMethod.REFERENCE_SCAN -> BodyFatMethodPreference.REFERENCE_SCAN
    BodyFatMethod.JACKSON_POLLOCK_7 -> BodyFatMethodPreference.JACKSON_POLLOCK_7
    BodyFatMethod.JACKSON_POLLOCK_3 -> BodyFatMethodPreference.JACKSON_POLLOCK_3
    BodyFatMethod.BIA_HEALTH_CONNECT -> BodyFatMethodPreference.BIA_HEALTH_CONNECT
    BodyFatMethod.TAPE_CONSENSUS -> BodyFatMethodPreference.TAPE_CONSENSUS
    BodyFatMethod.US_NAVY -> BodyFatMethodPreference.US_NAVY
    BodyFatMethod.COVERT_BAILEY -> BodyFatMethodPreference.COVERT_BAILEY
    BodyFatMethod.YMCA -> BodyFatMethodPreference.YMCA
    BodyFatMethod.RFM -> BodyFatMethodPreference.RFM
}

@Composable
private fun bmiCategoryLabel(category: BmiCategory): String = when (category) {
    BmiCategory.UNDERWEIGHT -> stringResource(R.string.bmi_cat_underweight)
    BmiCategory.NORMAL -> stringResource(R.string.bmi_cat_normal)
    BmiCategory.OVERWEIGHT -> stringResource(R.string.bmi_cat_overweight)
    BmiCategory.OBESE -> stringResource(R.string.bmi_cat_obese)
}
