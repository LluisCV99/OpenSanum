package org.opensanum.app.feature.documents

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opensanum.app.OpenSanumContainer
import org.opensanum.app.R
import org.opensanum.application.anatomy.DeterministicAnatomyClassifier
import org.opensanum.application.anatomy.DocumentClassificationUseCase
import org.opensanum.application.anatomy.RegionHistoryFilter
import org.opensanum.application.anatomy.RegionHistorySnapshot
import org.opensanum.designsystem.components.MarkdownText
import org.opensanum.designsystem.components.OpenSanumChoiceChip
import org.opensanum.designsystem.components.OpenSanumGroupedCard
import org.opensanum.designsystem.components.OpenSanumHairlineDivider
import org.opensanum.designsystem.components.OpenSanumSectionEyebrow
import org.opensanum.designsystem.components.StatusPill
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.anatomy.ClassificationSource
import org.opensanum.domain.anatomy.ClassificationStatus
import org.opensanum.domain.anatomy.ClinicalConditionKind
import org.opensanum.domain.anatomy.ClinicalDocumentType
import org.opensanum.domain.anatomy.ClinicalEpisode
import org.opensanum.domain.anatomy.ClinicalEpisodeStatus
import org.opensanum.domain.anatomy.DefaultAnatomicalTaxonomy
import org.opensanum.domain.anatomy.DocumentAnatomyLink
import org.opensanum.domain.anatomy.DocumentClinicalMetadata
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.AnatomyLinkId
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.EpisodeId
import org.opensanum.domain.common.ThemeMode
import org.opensanum.domain.documents.HealthDocument

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun RegionDetailSheet(
    container: OpenSanumContainer,
    initialNodeId: AnatomicalNodeId,
    initialLaterality: Laterality,
    onDismiss: () -> Unit,
    onNavigateRegion: (AnatomicalNodeId, Laterality) -> Unit,
    onOpenDocument: (HealthDocument) -> Unit,
    onEditClassification: (HealthDocument) -> Unit,
    onAskAssistant: (String) -> Unit,
    onStateChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val systemDark = isSystemInDarkTheme()
    val isDark = when (container.preferences.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    var activeNodeId by remember(initialNodeId) { mutableStateOf(initialNodeId) }
    var activeLaterality by remember(initialLaterality) { mutableStateOf(initialLaterality) }
    var selectedTypeFilter by remember { mutableStateOf<ClinicalDocumentType?>(null) }
    var selectedEpisodeFilter by remember { mutableStateOf<EpisodeId?>(null) }
    var snapshot by remember { mutableStateOf<RegionHistorySnapshot?>(null) }
    var summaryBusy by remember { mutableStateOf(false) }
    var showAddEpisodeDialog by remember { mutableStateOf(false) }
    var showLinkDocsDialog by remember { mutableStateOf(false) }
    var allDocuments by remember { mutableStateOf<List<HealthDocument>>(emptyList()) }
    var existingRegionLinks by remember { mutableStateOf<List<DocumentAnatomyLink>>(emptyList()) }
    var importBusy by remember { mutableStateOf(false) }

    suspend fun reloadRegion() {
        val filter = RegionHistoryFilter(
            documentTypes = selectedTypeFilter?.let { setOf(it) } ?: emptySet(),
            episodeId = selectedEpisodeFilter,
            includeDescendants = true,
        )
        snapshot = container.anatomicalHistoryQueryService.getRegionHistory(
            nodeId = activeNodeId,
            laterality = activeLaterality,
            filter = filter,
        )
    }

    val regionFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                importBusy = true
                runCatching {
                    val imported = container.documentStorage.importDocument(uri)
                    val now = System.currentTimeMillis()
                    val candidate = DeterministicAnatomyClassifier.classify(imported, "", DefaultAnatomicalTaxonomy, now)
                    val normLat = DefaultAnatomicalTaxonomy.normalizeLaterality(activeNodeId, activeLaterality)
                    container.anatomyRepo.upsertDocumentMetadata(
                        DocumentClinicalMetadata(
                            documentId = imported.id,
                            clinicalTitle = candidate.suggestedTitle ?: imported.displayName,
                            documentType = candidate.documentType,
                            studyDateMillis = candidate.studyDateMillis,
                            classificationStatus = ClassificationStatus.USER_VERIFIED,
                            classificationConfidence = 1.0f,
                            classificationSource = ClassificationSource.MANUAL,
                            userLockedFields = setOf(DocumentClassificationUseCase.FIELD_ANATOMY),
                        ),
                    )
                    container.anatomyRepo.upsertAnatomyLink(
                        DocumentAnatomyLink(
                            id = AnatomyLinkId.random(),
                            documentId = imported.id,
                            nodeId = activeNodeId,
                            laterality = normLat,
                            isPrimary = true,
                            source = ClassificationSource.MANUAL,
                            confidence = 1.0f,
                            userConfirmed = true,
                            createdAt = now,
                        ),
                    )
                    reloadRegion()
                    onStateChanged()
                }
                importBusy = false
            }
        }
    }

    LaunchedEffect(activeNodeId, activeLaterality, selectedTypeFilter, selectedEpisodeFilter) {
        reloadRegion()
    }

    if (showLinkDocsDialog) {
        val normLat = DefaultAnatomicalTaxonomy.normalizeLaterality(activeNodeId, activeLaterality)
        val initialLinkedIds = remember(existingRegionLinks) {
            existingRegionLinks.map { it.documentId }.toSet()
        }
        LinkExistingDocumentsDialog(
            documents = allDocuments,
            initiallySelected = initialLinkedIds,
            onDismiss = { showLinkDocsDialog = false },
            onSave = { selectedIds ->
                showLinkDocsDialog = false
                scope.launch {
                    val now = System.currentTimeMillis()
                    // Remove unchecked direct links for this region
                    for (link in existingRegionLinks) {
                        if (link.documentId !in selectedIds) {
                            container.anatomyRepo.deleteAnatomyLink(link.id)
                        }
                    }
                    // Add newly checked links (N:M without removing other regions)
                    val docsById = allDocuments.associateBy { it.id }
                    for (docId in selectedIds - initialLinkedIds) {
                        val doc = docsById[docId] ?: continue
                        val existingMeta = container.anatomyRepo.getDocumentMetadata(docId)
                            ?: DocumentClinicalMetadata(
                                documentId = docId,
                                clinicalTitle = doc.clinicalTitle,
                                documentType = doc.documentType,
                                studyDateMillis = doc.studyDateMillis,
                            )
                        container.anatomyRepo.upsertDocumentMetadata(
                            existingMeta.copy(
                                classificationStatus = ClassificationStatus.USER_VERIFIED,
                                classificationConfidence = 1.0f,
                                classificationSource = ClassificationSource.MANUAL,
                                userLockedFields = existingMeta.userLockedFields + DocumentClassificationUseCase.FIELD_ANATOMY,
                            ),
                        )
                        container.anatomyRepo.upsertAnatomyLink(
                            DocumentAnatomyLink(
                                id = AnatomyLinkId.random(),
                                documentId = docId,
                                nodeId = activeNodeId,
                                laterality = normLat,
                                isPrimary = container.anatomyRepo.listAnatomyLinks(docId).isEmpty(),
                                source = ClassificationSource.MANUAL,
                                confidence = 1.0f,
                                userConfirmed = true,
                                createdAt = now,
                            ),
                        )
                    }
                    reloadRegion()
                    onStateChanged()
                }
            },
        )
    }

    if (showAddEpisodeDialog) {
        AddClinicalEpisodeDialog(
            nodeId = activeNodeId,
            laterality = activeLaterality,
            onDismiss = { showAddEpisodeDialog = false },
            onSave = { title, pathology, kind ->
                showAddEpisodeDialog = false
                scope.launch {
                    val now = System.currentTimeMillis()
                    container.anatomyRepo.upsertEpisode(
                        ClinicalEpisode(
                            id = EpisodeId.random(),
                            title = title,
                            pathologyLabel = pathology,
                            conditionKind = kind,
                            status = ClinicalEpisodeStatus.ACTIVE,
                            primaryNodeId = activeNodeId,
                            laterality = DefaultAnatomicalTaxonomy.normalizeLaterality(activeNodeId, activeLaterality),
                            onsetDateMillis = now,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    reloadRegion()
                    onStateChanged()
                }
            },
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        val snap = snapshot
        if (snap == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
                contentAlignment = Alignment.Center,
            ) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(0.5f))
            }
            return@ModalBottomSheet
        }

        val childNodes = remember(activeNodeId) { DefaultAnatomicalTaxonomy.childrenOf(activeNodeId) }
        val toneColor = visualToneColor(snap.visualState.tone, isDark)
        val regionTitle = stringResource(anatomyLabelRes(snap.node.labelKey))
        val latTitle = if (snap.laterality != Laterality.NOT_APPLICABLE) {
            " · ${stringResource(lateralityLabelRes(snap.laterality))}"
        } else {
            ""
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Editorial header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(toneColor),
                        )
                        Text(
                            text = "$regionTitle$latTitle",
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    }
                    Text(
                        text = "${snap.documents.size} ${stringResource(R.string.nav_documents).lowercase()} · ${snap.visualState.activeEpisodeCount} ${stringResource(R.string.episode_status_active).lowercase()}",
                        style = MaterialTheme.typography.labelMedium.mono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val askRegionPrompt = stringResource(
                    R.string.region_ask_ai_prompt,
                    "$regionTitle$latTitle",
                    snap.documents.size,
                )
                OutlinedButton(
                    onClick = { onAskAssistant(askRegionPrompt) },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Rounded.Biotech, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.atlas_ask_region), style = MaterialTheme.typography.labelMedium)
                }
            }

            // Paired laterality quick-switcher
            if (DefaultAnatomicalTaxonomy.isPaired(activeNodeId)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Laterality.RIGHT, Laterality.LEFT, Laterality.BILATERAL).forEach { lat ->
                        OpenSanumChoiceChip(
                            label = stringResource(lateralityLabelRes(lat)),
                            selected = activeLaterality == lat,
                            onClick = {
                                activeLaterality = lat
                                onNavigateRegion(activeNodeId, lat)
                            },
                        )
                    }
                }
            }

            // Progressive drill-down to child anatomical structures / organs
            if (childNodes.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    childNodes.forEach { child ->
                        val childLat = DefaultAnatomicalTaxonomy.normalizeLaterality(child.id, activeLaterality)
                        OpenSanumChoiceChip(
                            label = stringResource(anatomyLabelRes(child.labelKey)),
                            selected = false,
                            onClick = {
                                activeNodeId = child.id
                                activeLaterality = childLat
                                selectedTypeFilter = null
                                selectedEpisodeFilter = null
                                onNavigateRegion(child.id, childLat)
                            },
                        )
                    }
                }
            }

            // Local AI Regional Summary Card (clearly separated from original documents)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Biotech,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.atlas_ai_summary_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                        FilledTonalButton(
                            enabled = !summaryBusy && (snap.documents.isNotEmpty() || snap.episodes.isNotEmpty()),
                            onClick = {
                                scope.launch {
                                    summaryBusy = true
                                    val loc = container.preferences.uiLocale.let { if (it == AppLocale.SYSTEM) AppLocale.EN else it }
                                    container.anatomicalHistoryQueryService.generateOrRefreshRegionSummary(
                                        nodeId = activeNodeId,
                                        laterality = activeLaterality,
                                        targetLocale = loc,
                                        backendPreference = container.preferences.backendPreference,
                                    )
                                    reloadRegion()
                                    summaryBusy = false
                                }
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(
                                    if (snap.aiSummary == null) R.string.atlas_generate_summary else R.string.atlas_refresh_summary,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }

                    val regionAiSummary = snap.aiSummary
                    if (summaryBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else if (regionAiSummary != null) {
                        MarkdownText(
                            markdown = regionAiSummary.summaryMarkdown,
                        )
                    }

                    Text(
                        text = stringResource(R.string.atlas_ai_summary_disclaimer),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Clinical Episodes & Ailments (with 1-tap Mark Healed / Reopen)
            OpenSanumSectionEyebrow(
                text = stringResource(R.string.atlas_index_by_episodes),
                trailing = {
                    TextButton(onClick = { showAddEpisodeDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.episode_add_title))
                    }
                },
            )
            if (snap.episodes.isNotEmpty()) {
                OpenSanumGroupedCard {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        snap.episodes.forEachIndexed { idx, ep ->
                            val isResolved = ep.status == ClinicalEpisodeStatus.RESOLVED || ep.status == ClinicalEpisodeStatus.ARCHIVED
                            val epSelected = selectedEpisodeFilter == ep.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedEpisodeFilter = if (epSelected) null else ep.id
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = ep.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (epSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                    val statusText = stringResource(episodeStatusLabelRes(ep.status))
                                    val kindText = stringResource(conditionKindLabelRes(ep.conditionKind))
                                    Text(
                                        text = "$kindText · $statusText",
                                        style = MaterialTheme.typography.labelSmall.mono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            val now = System.currentTimeMillis()
                                            val next = if (isResolved) {
                                                ep.copy(status = ClinicalEpisodeStatus.ACTIVE, resolvedDateMillis = null, updatedAt = now)
                                            } else {
                                                ep.copy(status = ClinicalEpisodeStatus.RESOLVED, resolvedDateMillis = now, updatedAt = now)
                                            }
                                            container.anatomyRepo.upsertEpisode(next)
                                            reloadRegion()
                                            onStateChanged()
                                        }
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(
                                            if (isResolved) R.string.episode_reopen else R.string.episode_mark_resolved,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                            if (idx < snap.episodes.lastIndex) {
                                OpenSanumHairlineDivider(insetStart = 14.dp)
                            }
                        }
                    }
                }
            }

            // Modality Filters
            if (snap.documentTypesPresent.size > 1) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OpenSanumChoiceChip(
                        label = stringResource(R.string.atlas_filter_all),
                        selected = selectedTypeFilter == null,
                        onClick = { selectedTypeFilter = null },
                    )
                    snap.documentTypesPresent.forEach { t ->
                        OpenSanumChoiceChip(
                            label = stringResource(docTypeLabelRes(t)),
                            selected = selectedTypeFilter == t,
                            onClick = { selectedTypeFilter = if (selectedTypeFilter == t) null else t },
                        )
                    }
                }
            }

            // Chronological Document Cards with WebP thumbnails + manual add/link actions
            OpenSanumSectionEyebrow(text = stringResource(R.string.nav_documents))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    enabled = !importBusy,
                    onClick = {
                        regionFilePicker.launch(arrayOf("application/pdf", "image/*", "text/plain"))
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.atlas_import_to_region), style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    enabled = !importBusy,
                    onClick = {
                        scope.launch {
                            val normLat = DefaultAnatomicalTaxonomy.normalizeLaterality(activeNodeId, activeLaterality)
                            allDocuments = container.documentRepo.listDocuments()
                            existingRegionLinks = container.anatomyRepo.listAnatomyLinksForNode(activeNodeId, normLat)
                                .filter { it.laterality == normLat }
                            showLinkDocsDialog = true
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.atlas_link_existing_docs), style = MaterialTheme.typography.labelMedium)
                }
            }
            if (importBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (snap.documents.isEmpty()) {
                Text(
                    text = stringResource(R.string.atlas_no_docs_region),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    snap.documents.forEach { doc ->
                        RegionDocumentCard(
                            container = container,
                            document = doc,
                            onOpen = { onOpenDocument(doc) },
                            onEditClassification = { onEditClassification(doc) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun RegionDocumentCard(
    container: OpenSanumContainer,
    document: HealthDocument,
    onOpen: () -> Unit,
    onEditClassification: () -> Unit,
) {
    var thumbBitmap by remember(document.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(document.id) {
        thumbBitmap = withContext(Dispatchers.IO) {
            val file = container.documentStorage.getOrGenerateThumbnailFile(document) ?: return@withContext null
            runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull()
        }
    }

    val dateStr = remember(document.effectiveDateMillis) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(document.effectiveDateMillis))
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(54.dp),
            ) {
                val bmp = thumbBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = document.effectiveTitle,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusPill(text = docTypeShortCode(document.documentType), icon = null)
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall.mono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (document.classificationStatus == ClassificationStatus.USER_VERIFIED) {
                        Text(
                            text = stringResource(R.string.atlas_verified_badge),
                            style = MaterialTheme.typography.labelSmall.mono(),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else if (document.classificationStatus == ClassificationStatus.AI_AUTO) {
                        Text(
                            text = stringResource(R.string.atlas_ai_badge),
                            style = MaterialTheme.typography.labelSmall.mono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val docAiSummary = document.aiSummary
                if (!docAiSummary.isNullOrBlank()) {
                    Text(
                        text = docAiSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            IconButton(onClick = onEditClassification) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.atlas_edit_classification),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun LinkExistingDocumentsDialog(
    documents: List<HealthDocument>,
    initiallySelected: Set<DocumentId>,
    onDismiss: () -> Unit,
    onSave: (Set<DocumentId>) -> Unit,
) {
    var selectedIds by remember(initiallySelected) { mutableStateOf(initiallySelected) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.atlas_link_docs_dialog_title)) },
        text = {
            if (documents.isEmpty()) {
                Text(
                    text = stringResource(R.string.documents_empty_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(documents, key = { it.id.value }) { doc ->
                        val checked = doc.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedIds = if (checked) selectedIds - doc.id else selectedIds + doc.id
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedIds = if (isChecked) selectedIds + doc.id else selectedIds - doc.id
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = doc.effectiveTitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = docTypeShortCode(doc.documentType),
                                    style = MaterialTheme.typography.labelSmall.mono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selectedIds) },
                shape = CircleShape,
            ) {
                Text(stringResource(R.string.save_health_entry))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddClinicalEpisodeDialog(
    nodeId: AnatomicalNodeId,
    laterality: Laterality,
    onDismiss: () -> Unit,
    onSave: (title: String, pathology: String, kind: ClinicalConditionKind) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var pathology by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(ClinicalConditionKind.DISCOMFORT) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.episode_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(140) },
                    label = { Text(stringResource(R.string.episode_name_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pathology,
                    onValueChange = { pathology = it.take(120) },
                    label = { Text(stringResource(R.string.episode_pathology_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ClinicalConditionKind.entries.forEach { k ->
                        OpenSanumChoiceChip(
                            label = stringResource(conditionKindLabelRes(k)),
                            selected = kind == k,
                            onClick = { kind = k },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = { onSave(title.trim(), pathology.trim(), kind) },
                shape = CircleShape,
            ) {
                Text(stringResource(R.string.save_health_entry))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
