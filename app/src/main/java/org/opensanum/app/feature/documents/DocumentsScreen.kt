package org.opensanum.app.feature.documents

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.collectAsState
import org.opensanum.anatomy3d.Anatomical3DViewport
import org.opensanum.anatomy3d.AnatomicalSceneState
import org.opensanum.anatomy3d.RenderQualityTier
import org.opensanum.domain.anatomy.AnatomicalLayer
import org.opensanum.domain.anatomy.ClinicalEpisode
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.anatomy.RegionVisualState
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.ThemeMode
import org.opensanum.domain.health.BiologicalSex
import org.opensanum.domain.health.ProposalKind
import org.opensanum.domain.inference.EngineState
import org.opensanum.app.OpenSanumContainer
import org.opensanum.app.R
import org.opensanum.app.infrastructure.documents.AndroidDocumentStorage
import org.opensanum.application.agent.AgentIngestionResult
import androidx.compose.foundation.background
import org.opensanum.designsystem.components.DashedUploadDropZone
import org.opensanum.designsystem.components.ErrorActionCard
import org.opensanum.designsystem.components.OpenSanumChoiceChip
import org.opensanum.designsystem.components.OpenSanumEditorialHeader
import org.opensanum.designsystem.components.SegmentedPillTabBar
import org.opensanum.designsystem.components.StatusPill
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.documents.DocumentOcrStatus
import org.opensanum.domain.documents.DocumentSearchMatch
import org.opensanum.domain.documents.HealthDocument

private enum class DocFilter { ALL, PDF, IMAGES, TEXT }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DocumentsScreen(
    container: OpenSanumContainer,
    initialViewerRequest: Pair<DocumentId, Int>?,
    onClearViewerRequest: () -> Unit,
    onAskAboutDocument: (String) -> Unit,
    initialFocusRegion: Pair<AnatomicalNodeId, Laterality>? = null,
    onClearFocusRegion: () -> Unit = {},
    isActive: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var documents by remember { mutableStateOf<List<HealthDocument>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var searchMatches by remember { mutableStateOf<List<DocumentSearchMatch>>(emptyList()) }
    var selectedFilter by remember { mutableStateOf(DocFilter.ALL) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<DocumentId>>(emptySet()) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var unpackProgress by remember { mutableStateOf<Int?>(null) }
    var ocrProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var zipBannerResult by remember { mutableStateOf<AndroidDocumentStorage.ZipImportResult?>(null) }

    var viewerDoc by remember { mutableStateOf<HealthDocument?>(null) }
    var viewerPage by remember { mutableIntStateOf(0) }
    var deleteTarget by remember { mutableStateOf<HealthDocument?>(null) }
    var renameTarget by remember { mutableStateOf<HealthDocument?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteFolderTarget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var agentResult by remember { mutableStateOf<AgentIngestionResult?>(null) }
    var agentStage by remember { mutableStateOf<String?>(null) }

    var atlasModeIndex by remember { mutableIntStateOf(if (container.preferences.preferFastAtlasMode) 1 else 0) }
    var activeLayer by remember { mutableStateOf(AnatomicalLayer.SUPERFICIAL) }
    var selectedRegion by remember { mutableStateOf<Pair<AnatomicalNodeId, Laterality>?>(null) }
    var showRegionSheet by remember { mutableStateOf(false) }
    var editClassTarget by remember { mutableStateOf<HealthDocument?>(null) }
    var visualStates by remember { mutableStateOf<Map<Pair<AnatomicalNodeId, Laterality>, RegionVisualState>>(emptyMap()) }
    var episodes by remember { mutableStateOf<List<ClinicalEpisode>>(emptyList()) }
    var userSex by remember { mutableStateOf(BiologicalSex.UNSPECIFIED) }
    var pendingReviewCount by remember { mutableIntStateOf(0) }

    val engineState by container.inferenceEngine.state.collectAsState()
    val queueState by container.classificationQueue.state.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = when (container.preferences.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    fun exitSelection() {
        selectionMode = false
        selectedIds = emptySet()
    }

    fun toggleSelection(id: DocumentId) {
        val next = if (id in selectedIds) selectedIds - id else selectedIds + id
        selectedIds = next
        if (next.isEmpty()) selectionMode = false
    }

    BackHandler(enabled = selectionMode) {
        exitSelection()
    }

    suspend fun reload() = coroutineScope {
        val docsDef = async { container.documentRepo.listDocuments() }
        val statesDef = async { container.anatomicalHistoryQueryService.getAllRegionVisualStates() }
        val epsDef = async { container.anatomyRepo.listEpisodes(includeArchived = false) }
        val profDef = async { container.healthRepo.getHealthProfile() }
        val propsDef = async { container.healthRepo.listPendingProposals(System.currentTimeMillis()) }

        documents = docsDef.await()
        visualStates = statesDef.await()
        episodes = epsDef.await()
        userSex = profDef.await().sex
        pendingReviewCount = propsDef.await().count { it.kind == ProposalKind.DOCUMENT_CLASSIFICATION }
        val existingIds = documents.map { it.id }.toSet()
        selectedIds = selectedIds.intersect(existingIds)
        if (selectedIds.isEmpty() && selectionMode && documents.isEmpty()) {
            selectionMode = false
        }
        if (selectedFolder != null && documents.none { selectedFolder in it.tags }) {
            selectedFolder = null
        }
    }

    LaunchedEffect(Unit) { reload() }

    LaunchedEffect(queueState.completedCount) {
        if (queueState.completedCount > 0) reload()
    }

    LaunchedEffect(initialFocusRegion) {
        if (initialFocusRegion != null) {
            selectedRegion = initialFocusRegion
            showRegionSheet = true
            atlasModeIndex = 0
            onClearFocusRegion()
        }
    }

    LaunchedEffect(searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed.isBlank()) {
            searchMatches = emptyList()
        } else {
            delay(250)
            searchMatches = container.documentRepo.searchLexical(trimmed, 20)
        }
    }

    LaunchedEffect(initialViewerRequest) {
        if (initialViewerRequest != null) {
            val doc = container.documentRepo.getDocument(initialViewerRequest.first)
            if (doc != null) {
                viewerDoc = doc
                viewerPage = initialViewerRequest.second
            }
            onClearViewerRequest()
        }
    }

    suspend fun runZipImport(uri: android.net.Uri) {
        val zipRes = container.documentStorage.importZipArchive(
            uri = uri,
            onProgress = { stage, done, total ->
                if (stage == "unpack") {
                    unpackProgress = done
                } else {
                    unpackProgress = null
                    ocrProgress = done to total
                }
            },
            onUnpacked = {
                scope.launch {
                    reload()
                }
            },
        )
        reload()
        zipBannerResult = zipRes
        if (zipRes.importedDocuments.isNotEmpty()) {
            val loc = container.preferences.uiLocale.let { if (it == AppLocale.SYSTEM) AppLocale.EN else it }
            container.classificationQueue.enqueue(
                documentIds = zipRes.importedDocuments.map { it.id },
                targetLocale = loc,
                backendPreference = container.preferences.backendPreference,
                useAiModel = container.modelRepository.isInstalled(),
            )
        }
        if (zipRes.importedDocuments.isNotEmpty() || zipRes.duplicateCount > 0) {
            selectedFolder = "zip:${zipRes.archiveName.take(40)}"
            selectedFilter = DocFilter.ALL
        } else {
            errorMsg = context.getString(R.string.zip_no_supported_files, zipRes.skippedCount)
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                busy = true
                errorMsg = null
                try {
                    for (uri in uris) {
                        if (container.documentStorage.isZipUri(uri)) {
                            runZipImport(uri)
                        } else {
                            val imported = container.documentStorage.importDocument(uri)
                            reload()
                            container.documentStorage.extractAndIndex(imported) { done, total ->
                                ocrProgress = done to total
                            }
                            val loc = container.preferences.uiLocale.let { if (it == AppLocale.SYSTEM) AppLocale.EN else it }
                            container.classificationQueue.enqueue(
                                documentIds = listOf(imported.id),
                                targetLocale = loc,
                                backendPreference = container.preferences.backendPreference,
                                useAiModel = container.modelRepository.isInstalled(),
                            )
                        }
                    }
                    reload()
                } catch (e: Exception) {
                    android.util.Log.e("OpenSanumDocs", "Document import failed: ${e::class.simpleName}")
                    errorMsg = e.localizedMessage?.take(140) ?: e::class.simpleName ?: "IMPORT_ERROR"
                } finally {
                    unpackProgress = null
                    ocrProgress = null
                    busy = false
                }
            }
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                errorMsg = null
                try {
                    runZipImport(uri)
                } catch (e: Exception) {
                    android.util.Log.e("OpenSanumDocs", "ZIP import failed: ${e::class.simpleName}")
                    errorMsg = e.localizedMessage?.take(140) ?: e::class.simpleName ?: "ZIP_ERROR"
                } finally {
                    unpackProgress = null
                    ocrProgress = null
                    busy = false
                }
            }
        }
    }

    fun shareDocuments(docsToShare: List<HealthDocument>) {
        if (docsToShare.isEmpty()) return
        scope.launch {
            runCatching {
                val uris = container.documentStorage.prepareShareUris(docsToShare)
                if (uris.isEmpty()) return@runCatching
                val intent = if (uris.size == 1) {
                    Intent(Intent.ACTION_SEND).apply {
                        type = docsToShare.first().mime
                        putExtra(Intent.EXTRA_STREAM, uris.first())
                        clipData = ClipData.newRawUri(docsToShare.first().displayName, uris.first())
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                } else {
                    val mimeSet = docsToShare.map { it.mime }.toSet()
                    val commonMime = if (mimeSet.size == 1) mimeSet.first() else "*/*"
                    Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = commonMime
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                        val clip = ClipData.newRawUri(docsToShare.first().displayName, uris.first())
                        for (u in uris.drop(1)) {
                            clip.addItem(ClipData.Item(u))
                        }
                        clipData = clip
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
                val chooser = Intent.createChooser(intent, context.getString(R.string.share_files)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(chooser)
            }.onFailure { err ->
                android.util.Log.e("OpenSanumDocs", "Share failed: ${err::class.simpleName}")
                errorMsg = err.localizedMessage?.take(140) ?: err::class.simpleName ?: "SHARE_ERROR"
            }
        }
    }

    fun analyzeWithAi(sourceLabel: String, docsToAnalyze: List<HealthDocument>) {
        if (docsToAnalyze.isEmpty() || busy) return
        scope.launch {
            busy = true
            agentStage = context.getString(R.string.agent_analyzing_status)
            runCatching {
                val loc = container.preferences.uiLocale.let { if (it == AppLocale.SYSTEM) AppLocale.EN else it }
                agentResult = container.agentIngestionUseCase.analyzeDocuments(
                    sourceLabel = sourceLabel,
                    documents = docsToAnalyze,
                    targetLocale = loc,
                    backendPreference = container.preferences.backendPreference,
                )
            }.onFailure { err ->
                android.util.Log.e("OpenSanumDocs", "Agent analysis failed: ${err::class.simpleName}")
                errorMsg = err.localizedMessage?.take(140) ?: err::class.simpleName ?: "AGENT_ERROR"
            }
            agentStage = null
            busy = false
        }
    }

    agentResult?.let { res ->
        ModalBottomSheet(
            onDismissRequest = { agentResult = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Biotech,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.agent_review_title),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, OpenSanumTheme.colors.subtleBorder),
                    ) {
                        Text(
                            text = res.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp),
                        )
                    }

                    if (res.createdProposals.isEmpty()) {
                        Text(
                            text = stringResource(R.string.agent_no_proposals),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        res.createdProposals.forEach { p ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = p.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f),
                                        )
                                        StatusPill(text = p.kind.name, icon = null)
                                    }
                                    Text(
                                        text = p.summary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (res.createdProposals.isNotEmpty()) {
                    Button(
                        onClick = {
                            val list = res.createdProposals
                            agentResult = null
                            scope.launch {
                                container.proposalConfirmationService.confirmAll(list)
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.autocomplete_all, res.createdProposals.size))
                    }
                } else {
                    Button(
                        onClick = { agentResult = null },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            }
        }
    }

    if (showRegionSheet && selectedRegion != null) {
        val reg = selectedRegion!!
        RegionDetailSheet(
            container = container,
            initialNodeId = reg.first,
            initialLaterality = reg.second,
            onDismiss = { showRegionSheet = false },
            onNavigateRegion = { nextNode, nextLat ->
                selectedRegion = nextNode to nextLat
            },
            onOpenDocument = { doc ->
                showRegionSheet = false
                viewerDoc = doc
                viewerPage = 0
            },
            onEditClassification = { doc ->
                editClassTarget = doc
            },
            onAskAssistant = { prompt ->
                showRegionSheet = false
                onAskAboutDocument(prompt)
            },
            onStateChanged = {
                scope.launch { reload() }
            },
        )
    }

    editClassTarget?.let { targetDoc ->
        ClassificationEditorSheet(
            container = container,
            document = targetDoc,
            onDismiss = { editClassTarget = null },
            onSaved = {
                editClassTarget = null
                scope.launch { reload() }
            },
        )
    }

    viewerDoc?.let { doc ->
        DocumentViewerDialog(
            container = container,
            document = doc,
            initialPage = viewerPage,
            onDismiss = { viewerDoc = null },
            onShare = { shareDocuments(listOf(doc)) },
            onAskAboutPage = { excerpt ->
                viewerDoc = null
                onAskAboutDocument("Document '${doc.displayName}':\n$excerpt")
            },
        )
    }

    if (showBulkDeleteConfirm) {
        val selectedDocs = documents.filter { it.id in selectedIds }
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            title = { Text(stringResource(R.string.delete)) },
            text = { Text(stringResource(R.string.delete_selected_confirm, selectedDocs.size)) },
            confirmButton = {
                TextButton(onClick = {
                    showBulkDeleteConfirm = false
                    scope.launch {
                        container.documentStorage.deleteDocumentsCompletely(selectedDocs)
                        exitSelection()
                        reload()
                    }
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirm = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }

    deleteTarget?.let { doc ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.delete)) },
            text = { Text(stringResource(R.string.delete_document_confirm, doc.displayName)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        container.documentStorage.deleteDocumentCompletely(doc)
                        deleteTarget = null
                        reload()
                    }
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }

    renameTarget?.let { doc ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.rename)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(120) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        scope.launch {
                            container.documentRepo.renameDocument(doc.id, renameText)
                            renameTarget = null
                            reload()
                        }
                    },
                ) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }

    deleteFolderTarget?.let { (folderTag, count) ->
        val folderName = folderTag.removePrefix("zip:")
        AlertDialog(
            onDismissRequest = { deleteFolderTarget = null },
            title = { Text(stringResource(R.string.delete_folder)) },
            text = { Text(stringResource(R.string.delete_folder_confirm, folderName, count)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        container.documentStorage.deleteFolder(folderTag)
                        deleteFolderTarget = null
                        if (selectedFolder == folderTag) selectedFolder = null
                        zipBannerResult = null
                        reload()
                    }
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteFolderTarget = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }

    val indexedCount = documents.count { it.ocrStatus == DocumentOcrStatus.INDEXED }
    val folders = remember(documents) {
        documents.mapNotNull { doc -> doc.tags.firstOrNull { it.startsWith("zip:") } }
            .distinct()
            .map { tag -> tag to documents.count { tag in it.tags } }
    }
    val folderDocs = remember(documents, selectedFolder) {
        val tag = selectedFolder
        if (tag == null) documents else documents.filter { tag in it.tags }
    }
    val displayedDocs = remember(folderDocs, selectedFilter) {
        when (selectedFilter) {
            DocFilter.ALL -> folderDocs
            DocFilter.PDF -> folderDocs.filter { it.mime == AndroidDocumentStorage.MIME_PDF }
            DocFilter.IMAGES -> folderDocs.filter { AndroidDocumentStorage.isImageMime(it.mime) }
            DocFilter.TEXT -> folderDocs.filter { AndroidDocumentStorage.isTextBasedMime(it.mime) }
        }
    }
    val allVisibleSelected = displayedDocs.isNotEmpty() && displayedDocs.all { it.id in selectedIds }
    val selectedDocs = remember(documents, selectedIds) { documents.filter { it.id in selectedIds } }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    ),
                    navigationIcon = {
                        IconButton(onClick = { exitSelection() }) {
                            Icon(Icons.Rounded.Close, contentDescription = null)
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.selected_count, selectedIds.size),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    },
                    actions = {
                        TextButton(
                            onClick = {
                                selectedIds = if (allVisibleSelected) {
                                    emptySet()
                                } else {
                                    displayedDocs.map { it.id }.toSet()
                                }
                            },
                        ) {
                            Text(
                                text = stringResource(if (allVisibleSelected) R.string.deselect_all else R.string.select_all),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    },
                )
            } else {
                OpenSanumEditorialHeader(
                    title = stringResource(R.string.nav_documents),
                    subtitle = if (documents.isNotEmpty()) {
                        stringResource(R.string.docs_summary_count, documents.size, indexedCount)
                    } else {
                        null
                    },
                    trailing = {
                        if (documents.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    selectionMode = true
                                    selectedIds = emptySet()
                                },
                            ) {
                                Icon(Icons.Rounded.Checklist, contentDescription = stringResource(R.string.select_files))
                            }
                        }
                        IconButton(
                            enabled = !busy,
                            onClick = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                        ) {
                            Icon(Icons.Rounded.FolderZip, contentDescription = stringResource(R.string.import_zip))
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            if (!selectionMode) {
                val fabExpanded = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 40
                ExtendedFloatingActionButton(
                    onClick = { if (!busy) picker.launch(arrayOf("*/*")) },
                    expanded = fabExpanded,
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Rounded.UploadFile, contentDescription = null) },
                    text = { Text(stringResource(R.string.import_document)) },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            AnimatedVisibility(
                visible = busy || agentStage != null || unpackProgress != null || ocrProgress != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = when {
                                    agentStage != null -> Icons.Rounded.Biotech
                                    unpackProgress != null -> Icons.Rounded.FolderZip
                                    else -> Icons.Rounded.DocumentScanner
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = agentStage
                                    ?: unpackProgress?.let { stringResource(R.string.unzipping_progress, it) }
                                    ?: ocrProgress?.let { (d, t) -> stringResource(R.string.ocr_progress, d, t) }
                                    ?: stringResource(R.string.model_loading),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = zipBannerResult != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                zipBannerResult?.let { res ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.zip_imported_summary, res.importedDocuments.size, res.archiveName),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                }
                                IconButton(onClick = { zipBannerResult = null }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (res.skippedCount > 0 || res.duplicateCount > 0) {
                                Text(
                                    text = stringResource(R.string.zip_skipped_summary, res.skippedCount, res.duplicateCount) +
                                        if (res.skippedNames.isNotEmpty()) " (${res.skippedNames.take(3).joinToString(", ")})" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (res.importedDocuments.isNotEmpty()) {
                                FilledTonalButton(
                                    enabled = !busy,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    onClick = { analyzeWithAi(res.archiveName, res.importedDocuments) },
                                ) {
                                    Icon(Icons.Rounded.Biotech, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.analyze_folder_ai), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }

            if (errorMsg != null) {
                val displayErr = if (errorMsg == "IMPORT_ERROR" || errorMsg == "AGENT_ERROR") {
                    stringResource(R.string.model_error)
                } else {
                    errorMsg!!
                }
                ErrorActionCard(
                    message = displayErr,
                    retryLabel = stringResource(android.R.string.ok),
                    onRetry = { errorMsg = null },
                )
            }

            if (documents.isNotEmpty() || atlasModeIndex == 0) {
                SegmentedPillTabBar(
                    labels = listOf(
                        stringResource(R.string.atlas_mode_3d),
                        stringResource(R.string.atlas_mode_index),
                    ),
                    selectedIndex = atlasModeIndex,
                    onSelect = { atlasModeIndex = it },
                )
            }

            if (pendingReviewCount > 0) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.atlas_pending_review, pendingReviewCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            if (atlasModeIndex == 0 && !selectionMode && searchQuery.isBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OpenSanumChoiceChip(
                        label = stringResource(R.string.atlas_layer_exterior),
                        selected = activeLayer == AnatomicalLayer.SUPERFICIAL,
                        onClick = { activeLayer = AnatomicalLayer.SUPERFICIAL },
                    )
                    OpenSanumChoiceChip(
                        label = stringResource(R.string.atlas_layer_organs),
                        selected = activeLayer == AnatomicalLayer.INTERNAL_ORGANS,
                        onClick = { activeLayer = AnatomicalLayer.INTERNAL_ORGANS },
                    )
                    OpenSanumChoiceChip(
                        label = stringResource(R.string.atlas_layer_systemic),
                        selected = false,
                        onClick = {
                            selectedRegion = AnatomicalNodeId("systemic") to Laterality.NOT_APPLICABLE
                            showRegionSheet = true
                        },
                    )
                }

                val aiGpuBusy = engineState is EngineState.Initializing ||
                    (engineState is EngineState.Ready && container.generationCoordinator.isBusy())
                val qualityTier = runCatching {
                    RenderQualityTier.valueOf(container.preferences.anatomyQualityTier)
                }.getOrDefault(RenderQualityTier.AUTO)

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    if (isActive) {
                        Anatomical3DViewport(
                        state = AnatomicalSceneState(
                            sex = userSex,
                            activeLayer = activeLayer,
                            selectedTarget = selectedRegion,
                            visualStates = visualStates,
                            isDarkTheme = isDarkTheme,
                            qualityTier = qualityTier,
                            reducedMotion = container.preferences.reducedMotionOverride,
                            aiGpuBusy = aiGpuBusy,
                        ),
                        anteriorLabel = stringResource(R.string.atlas_anterior),
                        posteriorLabel = stringResource(R.string.atlas_posterior),
                        rightShortLabel = stringResource(R.string.laterality_right_short),
                        leftShortLabel = stringResource(R.string.laterality_left_short),
                        resetCameraDescription = stringResource(R.string.atlas_full_body),
                        flipOrientationDescription = stringResource(R.string.atlas_posterior),
                        onSelectRegion = { nodeId, lat ->
                            selectedRegion = nodeId to lat
                            showRegionSheet = true
                        },
                            onResetSelection = {
                                selectedRegion = null
                                showRegionSheet = false
                            },
                        )
                    }
                }

                // Minimalist semantic legend strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val legendItems = listOf(
                        org.opensanum.domain.anatomy.AnatomicalVisualTone.ACTIVE_INJURY_SEVERE to R.string.atlas_legend_injury,
                        org.opensanum.domain.anatomy.AnatomicalVisualTone.ACTIVE_DISEASE to R.string.atlas_legend_disease,
                        org.opensanum.domain.anatomy.AnatomicalVisualTone.ACTIVE_DISCOMFORT to R.string.atlas_legend_discomfort,
                        org.opensanum.domain.anatomy.AnatomicalVisualTone.DOCUMENTED_HEALTHY to R.string.atlas_legend_documented,
                    )
                    legendItems.forEach { (tone, labelRes) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(visualToneColor(tone, isDarkTheme)),
                            )
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else if (atlasModeIndex == 1 && !selectionMode && searchQuery.isBlank()) {
                FastAtlasIndexView(
                    container = container,
                    documents = documents,
                    visualStates = visualStates,
                    episodes = episodes,
                    onSelectRegion = { nodeId, lat ->
                        selectedRegion = nodeId to lat
                        showRegionSheet = true
                    },
                    onOpenDocument = { doc ->
                        viewerDoc = doc
                        viewerPage = 0
                    },
                    onEditClassification = { doc ->
                        editClassTarget = doc
                    },
                    onStateChanged = {
                        scope.launch { reload() }
                    },
                )
            } else {
                if (documents.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = {
                        searchQuery = it.take(160)
                        if (searchQuery.isBlank()) searchMatches = emptyList()
                    },
                    placeholder = { Text(stringResource(R.string.search_documents)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = {
                                searchQuery = ""
                                searchMatches = emptyList()
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = OpenSanumTheme.colors.subtleBorder,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (!busy && searchQuery.isNotBlank()) {
                                scope.launch {
                                    searchMatches = container.documentRepo.searchLexical(searchQuery, 20)
                                }
                            }
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Internal Folder Strip (when ZIP archives have been unpacked)
                if (folders.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        item {
                            OpenSanumChoiceChip(
                                label = "${stringResource(R.string.folder_all_files)} (${documents.size})",
                                selected = selectedFolder == null,
                                onClick = { selectedFolder = null },
                                leadingIcon = Icons.Rounded.FolderOpen,
                            )
                        }
                        items(folders, key = { it.first }) { (tag, count) ->
                            val folderName = tag.removePrefix("zip:")
                            OpenSanumChoiceChip(
                                label = "$folderName ($count)",
                                selected = selectedFolder == tag,
                                onClick = { selectedFolder = if (selectedFolder == tag) null else tag },
                                leadingIcon = Icons.Rounded.Folder,
                            )
                        }
                    }
                }

                // Type filter chips
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    item {
                        OpenSanumChoiceChip(
                            label = stringResource(R.string.filter_all),
                            selected = selectedFilter == DocFilter.ALL,
                            onClick = { selectedFilter = DocFilter.ALL },
                        )
                    }
                    item {
                        OpenSanumChoiceChip(
                            label = stringResource(R.string.filter_pdf),
                            selected = selectedFilter == DocFilter.PDF,
                            onClick = { selectedFilter = DocFilter.PDF },
                        )
                    }
                    item {
                        OpenSanumChoiceChip(
                            label = stringResource(R.string.filter_images),
                            selected = selectedFilter == DocFilter.IMAGES,
                            onClick = { selectedFilter = DocFilter.IMAGES },
                        )
                    }
                    item {
                        OpenSanumChoiceChip(
                            label = stringResource(R.string.filter_docs),
                            selected = selectedFilter == DocFilter.TEXT,
                            onClick = { selectedFilter = DocFilter.TEXT },
                        )
                    }
                }
            }

            val folderDocs = remember(documents, selectedFolder) {
                val tag = selectedFolder
                if (tag == null) documents else documents.filter { tag in it.tags }
            }

            val displayedDocs = remember(folderDocs, selectedFilter) {
                when (selectedFilter) {
                    DocFilter.ALL -> folderDocs
                    DocFilter.PDF -> folderDocs.filter { it.mime == AndroidDocumentStorage.MIME_PDF }
                    DocFilter.IMAGES -> folderDocs.filter { AndroidDocumentStorage.isImageMime(it.mime) }
                    DocFilter.TEXT -> folderDocs.filter { AndroidDocumentStorage.isTextBasedMime(it.mime) }
                }
            }

            selectedFolder?.let { folderTag ->
                val folderName = folderTag.removePrefix("zip:")
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, OpenSanumTheme.colors.subtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "$folderName (${folderDocs.size})",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilledTonalButton(
                                enabled = !busy && folderDocs.isNotEmpty(),
                                onClick = { analyzeWithAi(folderName, folderDocs) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            ) {
                                Icon(Icons.Rounded.Biotech, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.analyze_folder_ai), style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(
                                onClick = { deleteFolderTarget = folderTag to folderDocs.size },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.delete_folder),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (searchMatches.isNotEmpty()) {
                    items(searchMatches) { match ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    val doc = documents.firstOrNull { it.id == match.documentId }
                                    if (doc != null) {
                                        viewerDoc = doc
                                        viewerPage = match.pageNumber
                                    }
                                },
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "${match.documentName} · ${stringResource(R.string.preview_page, match.pageNumber + 1)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = match.excerpt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                if (documents.isEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            DashedUploadDropZone(
                                title = stringResource(R.string.documents_empty_title),
                                subtitle = stringResource(R.string.documents_empty_subtitle),
                                formats = listOf("PDF", "PNG", "JPG", "DOCX", "TXT", "CSV", "ZIP"),
                                onClick = {
                                    if (!busy) picker.launch(arrayOf("*/*"))
                                },
                            )
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, OpenSanumTheme.colors.subtleBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable(enabled = !busy) {
                                        zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.FolderZip,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(stringResource(R.string.import_zip), style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = stringResource(R.string.import_zip_subtitle),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(displayedDocs, key = { it.id.value }) { doc ->
                        val isSelected = doc.id in selectedIds
                        DocumentVaultCard(
                            doc = doc,
                            busy = busy,
                            selectionMode = selectionMode,
                            selected = isSelected,
                            modifier = Modifier.animateItem(),
                            onOpen = {
                                if (selectionMode) {
                                    toggleSelection(doc.id)
                                } else {
                                    viewerDoc = doc
                                    viewerPage = 0
                                }
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                selectionMode = true
                                selectedIds = selectedIds + doc.id
                            },
                            onExtract = {
                                scope.launch {
                                    busy = true
                                    runCatching {
                                        container.documentStorage.extractAndIndex(doc) { d, t -> ocrProgress = d to t }
                                        reload()
                                    }
                                    ocrProgress = null
                                    busy = false
                                }
                            },
                            onAnalyze = { analyzeWithAi(doc.displayName, listOf(doc)) },
                            onShare = { shareDocuments(listOf(doc)) },
                            onRename = {
                                renameText = doc.displayName
                                renameTarget = doc
                            },
                            onDelete = { deleteTarget = doc },
                        )
                    }
                }
            }
            }
            }

            AnimatedVisibility(
                visible = selectionMode && selectedDocs.isNotEmpty(),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, OpenSanumTheme.colors.subtleBorder),
                    shadowElevation = 6.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = { shareDocuments(selectedDocs) },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.share_files), style = MaterialTheme.typography.labelMedium)
                        }
                        FilledTonalButton(
                            enabled = !busy,
                            onClick = {
                                val targetDocs = selectedDocs
                                exitSelection()
                                analyzeWithAi("${targetDocs.size} files", targetDocs)
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(Icons.Rounded.Biotech, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.analyze_folder_ai), style = MaterialTheme.typography.labelMedium)
                        }
                        IconButton(
                            onClick = { showBulkDeleteConfirm = true },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.delete),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentVaultCard(
    doc: HealthDocument,
    busy: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onLongClick: () -> Unit,
    onExtract: () -> Unit,
    onAnalyze: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val isPdf = doc.mime == AndroidDocumentStorage.MIME_PDF
    val isImg = AndroidDocumentStorage.isImageMime(doc.mime)
    val typeLabel = when (doc.mime) {
        AndroidDocumentStorage.MIME_PDF -> "PDF"
        AndroidDocumentStorage.MIME_DOCX -> "DOCX"
        AndroidDocumentStorage.MIME_CSV -> "CSV"
        AndroidDocumentStorage.MIME_JSON -> "JSON"
        AndroidDocumentStorage.MIME_XML -> "XML"
        AndroidDocumentStorage.MIME_HTML -> "HTML"
        else -> if (isImg) "IMG" else "TXT"
    }
    val typeColor = when {
        isPdf -> OpenSanumTheme.colors.pdfAccent
        isImg || doc.mime == AndroidDocumentStorage.MIME_DOCX -> OpenSanumTheme.colors.imageAccent
        else -> OpenSanumTheme.colors.textAccent
    }
    val typeContainer = when {
        isPdf -> OpenSanumTheme.colors.pdfContainer
        isImg || doc.mime == AndroidDocumentStorage.MIME_DOCX -> OpenSanumTheme.colors.imageContainer
        else -> OpenSanumTheme.colors.textContainer
    }
    val (statusLabel, statusColor) = when (doc.ocrStatus) {
        DocumentOcrStatus.INDEXED -> stringResource(R.string.ocr_status_indexed) to OpenSanumTheme.colors.success
        DocumentOcrStatus.INDEXING -> stringResource(R.string.ocr_status_indexing) to OpenSanumTheme.colors.warning
        DocumentOcrStatus.PENDING -> stringResource(R.string.ocr_status_pending) to MaterialTheme.colorScheme.onSurfaceVariant
        DocumentOcrStatus.FAILED -> stringResource(R.string.ocr_status_failed) to MaterialTheme.colorScheme.error
    }
    val subPath = doc.tags.firstOrNull { it.startsWith("path:") }?.removePrefix("path:")

    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 0.75.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else OpenSanumTheme.colors.subtleBorder,
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = onLongClick,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (selectionMode) {
                Icon(
                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = typeContainer,
                modifier = Modifier
                    .width(38.dp)
                    .height(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = typeLabel,
                        style = MaterialTheme.typography.labelSmall.mono(),
                        color = typeColor,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (!subPath.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SubdirectoryArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = subPath,
                            style = MaterialTheme.typography.labelSmall.mono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "${doc.pageCount} p. · ${formatFileSize(doc.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall.mono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(statusColor, CircleShape),
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall.mono(),
                        color = statusColor,
                    )
                }
            }

            if (!selectionMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (doc.ocrStatus != DocumentOcrStatus.INDEXED) {
                        FilledTonalIconButton(
                            enabled = !busy,
                            onClick = onExtract,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DocumentScanner,
                                contentDescription = stringResource(R.string.extract_text),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        FilledTonalIconButton(
                            enabled = !busy,
                            onClick = onAnalyze,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Biotech,
                                contentDescription = stringResource(R.string.analyze_with_agent),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.view_document)) },
                                leadingIcon = { Icon(Icons.Rounded.Visibility, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpen()
                                },
                            )
                            if (doc.ocrStatus != DocumentOcrStatus.INDEXED) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.extract_text)) },
                                    leadingIcon = { Icon(Icons.Rounded.DocumentScanner, contentDescription = null) },
                                    enabled = !busy,
                                    onClick = {
                                        menuExpanded = false
                                        onExtract()
                                    },
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.analyze_with_agent)) },
                                    leadingIcon = { Icon(Icons.Rounded.Biotech, contentDescription = null) },
                                    enabled = !busy,
                                    onClick = {
                                        menuExpanded = false
                                        onAnalyze()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share_files)) },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onShare()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.rename)) },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentViewerDialog(
    container: OpenSanumContainer,
    document: HealthDocument,
    initialPage: Int,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onAskAboutPage: (String) -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val totalPages = document.pageCount.coerceAtLeast(1)
    val isTextOnly = AndroidDocumentStorage.isTextBasedMime(document.mime)
    var page by remember { mutableIntStateOf(initialPage.coerceIn(0, totalPages - 1)) }
    var viewerTab by remember { mutableIntStateOf(if (isTextOnly) 1 else 0) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pageText by remember { mutableStateOf("") }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var copiedText by remember { mutableStateOf(false) }

    LaunchedEffect(copiedText) {
        if (copiedText) {
            delay(1500)
            copiedText = false
        }
    }

    LaunchedEffect(document.id, page) {
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        bitmap = if (isTextOnly) null else runCatching { container.documentStorage.renderPage(document, page) }.getOrNull()
        pageText = container.documentRepo.getPages(document.id).firstOrNull { it.pageNumber == page }?.extractedText.orEmpty()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(android.R.string.ok))
                    }
                    Text(
                        text = document.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        text = "${page + 1} / $totalPages",
                        icon = null,
                    )
                    IconButton(onClick = onShare) {
                        Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share_files))
                    }
                }

                if (!isTextOnly) {
                    SegmentedPillTabBar(
                        labels = listOf(
                            stringResource(R.string.viewer_tab_preview),
                            stringResource(R.string.viewer_tab_text),
                        ),
                        selectedIndex = viewerTab,
                        onSelect = { viewerTab = it },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    AnimatedContent(
                        targetState = viewerTab to page,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "viewer_stage",
                    ) { (activeTab, _) ->
                        if (activeTab == 0 && !isTextOnly) {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, OpenSanumTheme.colors.subtleBorder),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(page) {
                                            detectTapGestures(
                                                onDoubleTap = {
                                                    if (scale > 1.15f) {
                                                        scale = 1f
                                                        offsetX = 0f
                                                        offsetY = 0f
                                                    } else {
                                                        scale = 2.2f
                                                    }
                                                },
                                            )
                                        }
                                        .pointerInput(page) {
                                            detectTransformGestures { _, pan, zoom, _ ->
                                                val newScale = (scale * zoom).coerceIn(1f, 4f)
                                                scale = newScale
                                                if (newScale > 1f) {
                                                    offsetX += pan.x
                                                    offsetY += pan.y
                                                } else {
                                                    offsetX = 0f
                                                    offsetY = 0f
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val bmp = bitmap
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = stringResource(R.string.document_preview),
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(8.dp)
                                                .graphicsLayer(
                                                    scaleX = scale,
                                                    scaleY = scale,
                                                    translationX = offsetX,
                                                    translationY = offsetY,
                                                ),
                                        )
                                    } else {
                                        Text(
                                            text = pageText.ifBlank { stringResource(R.string.ocr_empty) },
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(16.dp),
                                        )
                                    }

                                    if (scale > 1.05f) {
                                        FilledTonalButton(
                                            onClick = {
                                                scale = 1f
                                                offsetX = 0f
                                                offsetY = 0f
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(10.dp),
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("${(scale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, OpenSanumTheme.colors.subtleBorder),
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(18.dp),
                                    ) {
                                        Text(
                                            text = pageText.ifBlank { stringResource(R.string.ocr_empty) },
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = if (pageText.isBlank()) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                    }
                                    if (pageText.isNotBlank()) {
                                        FilledTonalButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText(document.displayName, pageText))
                                                copiedText = true
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (copiedText) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = stringResource(if (copiedText) R.string.copied_feedback else R.string.copy),
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.5.dp, OpenSanumTheme.colors.subtleBorder),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (totalPages > 1) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OutlinedButton(
                                    enabled = page > 0,
                                    onClick = { page-- },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(Icons.Rounded.ChevronLeft, contentDescription = null)
                                }
                                Text(
                                    text = "${page + 1}/$totalPages",
                                    style = MaterialTheme.typography.labelLarge.mono(),
                                )
                                OutlinedButton(
                                    enabled = page < totalPages - 1,
                                    onClick = { page++ },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                                }
                            }
                        } else {
                            Spacer(Modifier)
                        }

                        if (pageText.isNotBlank()) {
                            Button(
                                onClick = { onAskAboutPage(pageText.take(800)) },
                                shape = CircleShape,
                            ) {
                                Icon(Icons.Rounded.Biotech, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.ask_about_page))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    }
}
