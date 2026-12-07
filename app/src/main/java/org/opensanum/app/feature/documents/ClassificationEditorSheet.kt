package org.opensanum.app.feature.documents

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import org.opensanum.app.OpenSanumContainer
import org.opensanum.app.R
import org.opensanum.designsystem.components.OpenSanumChoiceChip
import org.opensanum.designsystem.components.OpenSanumSectionEyebrow
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.domain.anatomy.ClinicalDocumentType
import org.opensanum.domain.anatomy.ClinicalEpisode
import org.opensanum.domain.anatomy.DefaultAnatomicalTaxonomy
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.EpisodeId
import org.opensanum.domain.documents.HealthDocument

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ClassificationEditorSheet(
    container: OpenSanumContainer,
    document: HealthDocument,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var titleText by remember(document.id) { mutableStateOf(document.clinicalTitle ?: document.displayName) }
    var docType by remember(document.id) { mutableStateOf(document.documentType) }
    var dateText by remember(document.id) {
        mutableStateOf(
            document.studyDateMillis?.let {
                DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC))
            }.orEmpty(),
        )
    }
    var links by remember(document.id) { mutableStateOf<List<Pair<AnatomicalNodeId, Laterality>>>(emptyList()) }
    var selectedEpisodeIds by remember(document.id) { mutableStateOf<Set<EpisodeId>>(emptySet()) }
    var allEpisodes by remember { mutableStateOf<List<ClinicalEpisode>>(emptyList()) }
    var showRegionPicker by remember { mutableStateOf(false) }

    LaunchedEffect(document.id) {
        links = container.anatomyRepo.listAnatomyLinks(document.id).map { it.nodeId to it.laterality }
        selectedEpisodeIds = container.anatomyRepo.listEpisodeLinks(documentId = document.id).map { it.episodeId }.toSet()
        allEpisodes = container.anatomyRepo.listEpisodes(includeArchived = false)
    }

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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.atlas_edit_classification),
                style = MaterialTheme.typography.headlineSmall,
            )

            OutlinedTextField(
                value = titleText,
                onValueChange = { titleText = it.take(160) },
                label = { Text(stringResource(R.string.atlas_clinical_title_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = dateText,
                onValueChange = { dateText = it.take(10) },
                label = { Text(stringResource(R.string.atlas_study_date_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OpenSanumSectionEyebrow(text = stringResource(R.string.doc_type_other))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ClinicalDocumentType.entries.forEach { t ->
                    OpenSanumChoiceChip(
                        label = stringResource(docTypeLabelRes(t)),
                        selected = docType == t,
                        onClick = { docType = t },
                    )
                }
            }

            OpenSanumSectionEyebrow(
                text = stringResource(R.string.atlas_index_by_anatomy),
                trailing = {
                    OutlinedButton(
                        onClick = { showRegionPicker = !showRegionPicker },
                        shape = CircleShape,
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.atlas_add_region_link), style = MaterialTheme.typography.labelMedium)
                    }
                },
            )

            if (links.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    links.forEachIndexed { idx, (nodeId, lat) ->
                        val node = DefaultAnatomicalTaxonomy.get(nodeId)
                        if (node != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(anatomyLabelRes(node.labelKey)),
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        IconButton(
                                            onClick = { links = links.filterIndexed { i, _ -> i != idx } },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    if (DefaultAnatomicalTaxonomy.isPaired(nodeId)) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            node.supportedLateralities.forEach { option ->
                                                OpenSanumChoiceChip(
                                                    label = stringResource(lateralityLabelRes(option)),
                                                    selected = lat == option,
                                                    onClick = {
                                                        links = links.mapIndexed { i, item ->
                                                            if (i == idx) nodeId to option else item
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showRegionPicker) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DefaultAnatomicalTaxonomy.allNodes().forEach { node ->
                            val defaultLat = DefaultAnatomicalTaxonomy.normalizeLaterality(
                                node.id,
                                if (DefaultAnatomicalTaxonomy.isPaired(node.id)) Laterality.RIGHT else Laterality.NOT_APPLICABLE,
                            )
                            val alreadyAdded = links.any { it.first == node.id }
                            OpenSanumChoiceChip(
                                label = stringResource(anatomyLabelRes(node.labelKey)),
                                selected = alreadyAdded,
                                onClick = {
                                    if (!alreadyAdded) {
                                        links = links + (node.id to defaultLat)
                                    }
                                    showRegionPicker = false
                                },
                            )
                        }
                    }
                }
            }

            if (allEpisodes.isNotEmpty()) {
                OpenSanumSectionEyebrow(text = stringResource(R.string.atlas_index_by_episodes))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    allEpisodes.forEach { ep ->
                        val selected = ep.id in selectedEpisodeIds
                        OpenSanumChoiceChip(
                            label = ep.title,
                            selected = selected,
                            onClick = {
                                selectedEpisodeIds = if (selected) selectedEpisodeIds - ep.id else selectedEpisodeIds + ep.id
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    scope.launch {
                        val parsedDate = runCatching {
                            if (dateText.isBlank()) null
                            else LocalDate.parse(dateText.trim()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                        }.getOrNull()
                        container.documentClassificationUseCase.applyManualClassification(
                            documentId = document.id,
                            clinicalTitle = titleText,
                            documentType = docType,
                            studyDateMillis = parsedDate,
                            anatomyLinks = links,
                            episodeIds = selectedEpisodeIds,
                        )
                        onSaved()
                    }
                },
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.save_health_entry))
            }
        }
    }
}
