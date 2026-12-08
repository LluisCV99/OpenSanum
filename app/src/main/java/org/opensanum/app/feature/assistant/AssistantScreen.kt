package org.opensanum.app.feature.assistant

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.opensanum.app.OpenSanumContainer
import org.opensanum.app.R
import org.opensanum.app.feature.health.formatProposalDetails
import org.opensanum.app.feature.health.proposalKindLabel
import org.opensanum.app.infrastructure.inference.LiteRtInferenceEngine
import org.opensanum.application.inference.GenerationCoordinator
import org.opensanum.designsystem.components.EmergencyGuidanceBanner
import org.opensanum.designsystem.components.MarkdownText
import org.opensanum.designsystem.components.OpenSanumBrandEmblem
import org.opensanum.designsystem.components.OpenSanumGroupedCard
import org.opensanum.designsystem.components.OpenSanumHairlineDivider
import org.opensanum.designsystem.components.ProposalConfirmCard
import org.opensanum.designsystem.components.StatusPill
import org.opensanum.designsystem.components.ThinkingShimmerPlaceholder
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.ConversationId
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.MessageId
import org.opensanum.domain.conversation.ChatMessage
import org.opensanum.domain.conversation.CitationRef
import org.opensanum.domain.conversation.Conversation
import org.opensanum.domain.conversation.MessageRole
import org.opensanum.domain.documents.HealthDocument
import org.opensanum.domain.health.PendingProposal
import org.opensanum.domain.inference.AttemptStatus
import org.opensanum.domain.inference.EngineState
import org.opensanum.domain.inference.ModelInstallState
import org.opensanum.domain.safety.RiskLevel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AssistantScreen(
    container: OpenSanumContainer,
    activeConversationId: ConversationId?,
    onSelectConversation: (ConversationId?) -> Unit,
    onOpenDocumentPage: (DocumentId, Int) -> Unit,
    onOpenModelSettings: () -> Unit,
    initialDraft: String = "",
    onDataChanged: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val listState = rememberLazyListState()
    var composerFocused by remember { mutableStateOf(false) }
    val copiedMsg = stringResource(R.string.copied_feedback)

    val installState by container.modelRepository.installState.collectAsState()
    val engineState by container.inferenceEngine.state.collectAsState()
    val genState by container.generationCoordinator.activeState.collectAsState()

    var conversations by remember { mutableStateOf<List<Conversation>>(emptyList()) }
    var allMessages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var documents by remember { mutableStateOf<List<HealthDocument>>(emptyList()) }
    var pendingProposals by remember { mutableStateOf<List<PendingProposal>>(emptyList()) }
    var zipBusy by remember { mutableStateOf(false) }
    var historyQuery by rememberSaveable { mutableStateOf("") }
    var draft by rememberSaveable { mutableStateOf(initialDraft) }
    var editingParentId by remember { mutableStateOf<MessageId?>(null) }
    var attachedDocIds by remember { mutableStateOf<List<DocumentId>>(emptyList()) }
    var showAttachPicker by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Conversation?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Conversation?>(null) }
    var showProposalsSheet by remember { mutableStateOf(false) }

    val activeConversation = conversations.firstOrNull { it.id == activeConversationId }
    val branchMessages = remember(allMessages, activeConversation) {
        GenerationCoordinator.buildLinearBranch(allMessages, activeConversation?.activeLeafMessageId)
    }

    val isGenerating = genState.status == AttemptStatus.QUEUED ||
        genState.status == AttemptStatus.PREPARING ||
        genState.status == AttemptStatus.GENERATING

    suspend fun reload() = coroutineScope {
        val convDef = async { container.conversationRepo.listConversations() }
        val docsDef = async { container.documentRepo.listDocuments() }
        val propsDef = async { container.healthRepo.listPendingProposals(System.currentTimeMillis()) }
        val msgsDef = async { activeConversationId?.let { container.conversationRepo.getMessages(it) } ?: emptyList() }

        conversations = convDef.await()
        documents = docsDef.await()
        pendingProposals = propsDef.await()
        allMessages = msgsDef.await()
    }

    val chatFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                zipBusy = true
                runCatching {
                    val imported = container.documentStorage.importDocument(uri)
                    reload()
                    attachedDocIds = (attachedDocIds + imported.id).distinct()
                }.onFailure { err ->
                    android.util.Log.e("OpenSanumDocs", "Chat file import failed: ${err::class.simpleName}")
                    snackbarHostState.showSnackbar(err.localizedMessage?.take(120) ?: err::class.simpleName ?: "Import error")
                }
                zipBusy = false
            }
        }
    }

    val chatZipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                zipBusy = true
                runCatching {
                    val zipRes = container.documentStorage.importZipArchive(
                        uri = uri,
                        onUnpacked = {
                            scope.launch { reload() }
                        },
                    )
                    reload()
                    if (zipRes.importedDocuments.isEmpty()) {
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.zip_no_supported_files, zipRes.skippedCount),
                        )
                    } else {
                        attachedDocIds = (attachedDocIds + zipRes.importedDocuments.take(5).map { it.id }).distinct()
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.zip_imported_summary, zipRes.importedDocuments.size, zipRes.archiveName),
                        )
                    }
                }.onFailure { err ->
                    android.util.Log.e("OpenSanumDocs", "Chat ZIP import failed: ${err::class.simpleName}")
                    snackbarHostState.showSnackbar(err.localizedMessage?.take(120) ?: err::class.simpleName ?: "ZIP error")
                }
                zipBusy = false
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(800L)
        (container.inferenceEngine as? LiteRtInferenceEngine)?.prewarmIfHeadroom(container.preferences.backendPreference)
    }

    LaunchedEffect(activeConversationId) {
        reload()
    }

    LaunchedEffect(genState.status) {
        if (genState.status == AttemptStatus.QUEUED ||
            genState.status == AttemptStatus.COMPLETED ||
            genState.status == AttemptStatus.FAILED ||
            genState.status == AttemptStatus.CANCELLED
        ) {
            reload()
        }
    }

    LaunchedEffect(initialDraft) {
        if (initialDraft.isNotBlank()) draft = initialDraft
    }

    val isAtBottom by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= (branchMessages.size - 1).coerceAtLeast(0)
        }
    }

    LaunchedEffect(branchMessages.size, genState.streamingText.length / 80) {
        if (isAtBottom && branchMessages.isNotEmpty()) {
            listState.scrollToItem(branchMessages.lastIndex)
        }
    }

    fun sendPrompt(text: String, parentId: MessageId? = branchMessages.lastOrNull()?.id, isEdit: Boolean = false) {
        val clean = text.trim()
        if (clean.isBlank() || isGenerating) return
        scope.launch {
            val convId = activeConversationId ?: run {
                val created = Conversation(
                    id = ConversationId.random(),
                    title = clean.take(42),
                    memoryEnabled = container.preferences.memoryOptIn,
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis(),
                )
                container.conversationRepo.createConversation(created)
                onSelectConversation(created.id)
                created.id
            }
            val attachments = attachedDocIds
            val effectiveParent = editingParentId ?: parentId
            val effectiveIsEdit = isEdit || editingParentId != null
            if (!isEdit) {
                draft = ""
                attachedDocIds = emptyList()
                editingParentId = null
            }
            val memoryEnabled = (activeConversation?.memoryEnabled ?: true) && container.preferences.memoryOptIn
            val uiLocale = container.preferences.uiLocale
            val languagePolicy = container.preferences.assistantLanguagePolicy
            val backendPreference = container.preferences.backendPreference
            container.appScope.launch {
                container.generationCoordinator.submitUserTurn(
                    conversationId = convId,
                    prompt = clean,
                    parentMessageId = effectiveParent,
                    attachmentDocIds = attachments,
                    uiLocale = uiLocale,
                    languagePolicy = languagePolicy,
                    backendPreference = backendPreference,
                    memoryEnabled = memoryEnabled,
                    idempotencyKey = UUID.randomUUID().toString(),
                    isEditOrRegenerate = effectiveIsEdit,
                )
            }
        }
    }

    if (showAttachPicker) {
        ModalBottomSheet(
            onDismissRequest = { showAttachPicker = false },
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
                Text(
                    text = stringResource(R.string.attach_document),
                    style = MaterialTheme.typography.titleLarge,
                )

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(enabled = !zipBusy) {
                            showAttachPicker = false
                            chatFilePicker.launch(arrayOf("application/pdf", "image/*", "text/plain"))
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.import_file_photo),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.import_file_photo_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(enabled = !zipBusy) {
                            showAttachPicker = false
                            chatZipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderZip,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.import_zip),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.import_zip_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (documents.isEmpty()) {
                    Text(
                        text = stringResource(R.string.documents_empty_title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(documents.take(20), key = { it.id.value }) { doc ->
                            val selected = doc.id in attachedDocIds
                            val isPdf = doc.mime.contains("pdf", ignoreCase = true)
                            val isImg = doc.mime.startsWith("image/", ignoreCase = true)
                            val badgeColor = when {
                                isPdf -> OpenSanumTheme.colors.pdfAccent
                                isImg -> OpenSanumTheme.colors.imageAccent
                                else -> OpenSanumTheme.colors.textAccent
                            }
                            val badgeBg = when {
                                isPdf -> OpenSanumTheme.colors.pdfContainer
                                isImg -> OpenSanumTheme.colors.imageContainer
                                else -> OpenSanumTheme.colors.textContainer
                            }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else OpenSanumTheme.colors.subtleBorder,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        attachedDocIds = if (selected) attachedDocIds - doc.id else attachedDocIds + doc.id
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = badgeBg,
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = if (isPdf) "PDF" else if (isImg) "IMG" else "TXT",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = badgeColor,
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = doc.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${doc.pageCount} p.",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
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

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.rename)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(80) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        container.conversationRepo.renameConversation(target.id, renameText.trim().ifBlank { target.title }, System.currentTimeMillis())
                        renameTarget = null
                        reload()
                    }
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.delete)) },
            text = { Text(stringResource(R.string.delete_conversation_confirm, target.title)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        container.conversationRepo.deleteConversation(target.id)
                        if (activeConversationId == target.id) onSelectConversation(null)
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

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OpenSanumBrandEmblem(size = 34.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = stringResource(R.string.history),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            onSelectConversation(null)
                            scope.launch { drawerState.close() }
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.new_chat))
                    }

                    OutlinedTextField(
                        value = historyQuery,
                        onValueChange = { historyQuery = it.take(100) },
                        placeholder = { Text(stringResource(R.string.history)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (historyQuery.isNotEmpty()) {
                                IconButton(onClick = { historyQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedBorderColor = Color.Transparent,
                            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        val filtered = conversations.filter {
                            historyQuery.isBlank() || it.title.contains(historyQuery.trim(), ignoreCase = true)
                        }
                        items(filtered, key = { it.id.value }) { conv ->
                            val selected = conv.id == activeConversationId
                            var menuExpanded by remember { mutableStateOf(false) }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        onSelectConversation(conv.id)
                                        scope.launch { drawerState.close() }
                                    },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = conv.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(conv.updatedAt)),
                                            style = MaterialTheme.typography.labelSmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Box {
                                        IconButton(onClick = { menuExpanded = true }) {
                                            Icon(
                                                imageVector = Icons.Rounded.MoreVert,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false },
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.rename)) },
                                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    renameText = conv.title
                                                    renameTarget = conv
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                                                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                                onClick = {
                                                    menuExpanded = false
                                                    deleteTarget = conv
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
        },
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Rounded.Menu, contentDescription = stringResource(R.string.history))
                        }
                    },
                    title = {
                        val (statusText, statusColor) = when (val st = engineState) {
                            is EngineState.Ready -> "MedGemma · ${st.backend.name}" to OpenSanumTheme.colors.success
                            EngineState.Initializing -> stringResource(R.string.model_loading) to OpenSanumTheme.colors.warning
                            is EngineState.Unavailable -> stringResource(R.string.model_absent) to MaterialTheme.colorScheme.error
                            else -> if (installState is ModelInstallState.Installed) {
                                "MedGemma" to MaterialTheme.colorScheme.primary
                            } else {
                                stringResource(R.string.model_absent) to MaterialTheme.colorScheme.error
                            }
                        }
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenModelSettings() }
                                .padding(vertical = 2.dp),
                        ) {
                            Text(
                                text = activeConversation?.title ?: stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .background(statusColor, CircleShape),
                                )
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall.mono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { onSelectConversation(null) }) {
                            Icon(Icons.Rounded.EditNote, contentDescription = stringResource(R.string.new_chat))
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding(),
            ) {
                if (installState !is ModelInstallState.Installed) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.model_install_cta),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(10.dp))
                            Button(
                                onClick = onOpenModelSettings,
                                shape = CircleShape,
                            ) {
                                Text(stringResource(R.string.open_model_manager))
                            }
                        }
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (branchMessages.isEmpty()) {
                        var heroVisible by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { heroVisible = true }
                        val heroAlpha by animateFloatAsState(
                            targetValue = if (heroVisible) 1f else 0f,
                            animationSpec = tween(360),
                            label = "hero_alpha",
                        )
                        val heroOffset by animateFloatAsState(
                            targetValue = if (heroVisible) 0f else 24f,
                            animationSpec = tween(360),
                            label = "hero_offset",
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 16.dp)
                                .graphicsLayer(alpha = heroAlpha, translationY = heroOffset),
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            Spacer(Modifier.height(16.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OpenSanumBrandEmblem(size = 32.dp)
                                Text(
                                    text = stringResource(R.string.privacy_offline_badge),
                                    style = MaterialTheme.typography.labelSmall.mono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.Start,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.home_empty_title),
                                    style = MaterialTheme.typography.displaySmall,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = stringResource(R.string.home_empty_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (documents.isNotEmpty()) {
                                val indexedDocs = documents.count { it.ocrStatus.name == "INDEXED" }
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Description,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.docs_summary_count, documents.size, indexedDocs),
                                            style = MaterialTheme.typography.labelSmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }

                            val onSuggestionTap: (String) -> Unit = { sample ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (installState is ModelInstallState.Installed && !isGenerating) {
                                    sendPrompt(sample)
                                } else {
                                    draft = sample
                                }
                            }
                            OpenSanumGroupedCard {
                                PromptSuggestionRow(
                                    icon = Icons.Rounded.Science,
                                    tint = MaterialTheme.colorScheme.primary,
                                    text = stringResource(R.string.quick_prompt_lab),
                                    onClick = onSuggestionTap,
                                )
                                OpenSanumHairlineDivider(insetStart = 44.dp)
                                PromptSuggestionRow(
                                    icon = Icons.Rounded.MedicalServices,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    text = stringResource(R.string.quick_prompt_visit),
                                    onClick = onSuggestionTap,
                                )
                                OpenSanumHairlineDivider(insetStart = 44.dp)
                                PromptSuggestionRow(
                                    icon = Icons.Rounded.Medication,
                                    tint = OpenSanumTheme.colors.imageAccent,
                                    text = stringResource(R.string.quick_prompt_meds),
                                    onClick = onSuggestionTap,
                                )
                            }

                            if (installState is ModelInstallState.Installed) {
                                TextButton(
                                    onClick = { chatZipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                                    enabled = !zipBusy,
                                    shape = CircleShape,
                                ) {
                                    Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.import_zip))
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(branchMessages, key = { it.id.value }) { msg ->
                                val isLiveStreamingMsg = isGenerating &&
                                    msg.role == MessageRole.ASSISTANT &&
                                    msg.id == branchMessages.lastOrNull()?.id
                                val displayText = if (isLiveStreamingMsg && genState.streamingText.isNotEmpty()) {
                                    genState.streamingText
                                } else {
                                    msg.text
                                }
                                MessageCard(
                                    message = msg,
                                    displayText = displayText,
                                    isStreaming = isLiveStreamingMsg,
                                    siblings = allMessages.filter { it.parentMessageId == msg.parentMessageId && it.role == msg.role },
                                    documents = documents,
                                    modifier = Modifier.animateItem(),
                                    onSelectSibling = { sibling ->
                                        scope.launch {
                                            activeConversationId?.let { cid ->
                                                val leaf = findDeepestLeaf(allMessages, sibling.id)
                                                container.conversationRepo.setActiveLeaf(cid, leaf, System.currentTimeMillis())
                                                reload()
                                            }
                                        }
                                    },
                                    onCopy = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("OpenSanum", displayText))
                                        scope.launch { snackbarHostState.showSnackbar(copiedMsg) }
                                    },
                                    onRegenerate = {
                                        val parentUser = allMessages.firstOrNull { it.id == msg.parentMessageId }
                                        if (parentUser != null && !isGenerating) {
                                            val memoryEnabled = (activeConversation?.memoryEnabled ?: true) && container.preferences.memoryOptIn
                                            val uiLocale = container.preferences.uiLocale
                                            val languagePolicy = container.preferences.assistantLanguagePolicy
                                            val backendPreference = container.preferences.backendPreference
                                            container.appScope.launch {
                                                container.generationCoordinator.submitUserTurn(
                                                    conversationId = msg.conversationId,
                                                    prompt = parentUser.text,
                                                    parentMessageId = parentUser.parentMessageId,
                                                    attachmentDocIds = parentUser.attachmentDocumentIds,
                                                    uiLocale = uiLocale,
                                                    languagePolicy = languagePolicy,
                                                    backendPreference = backendPreference,
                                                    memoryEnabled = memoryEnabled,
                                                    idempotencyKey = UUID.randomUUID().toString(),
                                                    isEditOrRegenerate = true,
                                                    existingUserMessageId = parentUser.id,
                                                )
                                            }
                                        }
                                    },
                                    onEditUserMessage = {
                                        editingParentId = msg.parentMessageId
                                        draft = msg.text
                                    },
                                    onCitationClick = { ref ->
                                        onOpenDocumentPage(ref.documentId, ref.pageNumber)
                                    },
                                )
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isAtBottom && branchMessages.isNotEmpty(),
                        enter = fadeIn() + scaleIn(),
                        exit = fadeOut() + scaleOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(14.dp),
                    ) {
                        SmallFloatingActionButton(
                            onClick = { scope.launch { listState.animateScrollToItem(branchMessages.lastIndex) } },
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.scroll_bottom))
                        }
                    }
                }

                if (zipBusy) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .padding(horizontal = 20.dp),
                    )
                }

                AnimatedVisibility(
                    visible = pendingProposals.isNotEmpty(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    val bannerCount = pendingProposals.size
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.pending_proposals_banner, bannerCount),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = { showProposalsSheet = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.proposal_show_details),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        container.proposalConfirmationService.confirmAll(pendingProposals)
                                        onDataChanged()
                                        reload()
                                    }
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.autocomplete_all, bannerCount),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }

                // Floating capsule composer
                val composerBorderColor by animateColorAsState(
                    targetValue = if (composerFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else OpenSanumTheme.colors.subtleBorder,
                    animationSpec = tween(180),
                    label = "composer_border",
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(if (composerFocused) 1.dp else 0.75.dp, composerBorderColor),
                        shadowElevation = 1.dp,
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AnimatedVisibility(
                                visible = editingParentId != null || attachedDocIds.isNotEmpty(),
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 12.dp, top = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (editingParentId != null) {
                                        RemovableComposerPill(
                                            icon = Icons.Rounded.Edit,
                                            label = stringResource(R.string.editing_branch),
                                            onRemove = { editingParentId = null },
                                        )
                                    }
                                    attachedDocIds.forEach { docId ->
                                        val name = documents.firstOrNull { it.id == docId }?.displayName ?: docId.value.take(8)
                                        RemovableComposerPill(
                                            icon = Icons.Rounded.Description,
                                            label = name,
                                            onRemove = { attachedDocIds = attachedDocIds - docId },
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                FilledTonalIconButton(
                                    onClick = { showAttachPicker = true },
                                    enabled = !isGenerating,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = stringResource(R.string.attach_document),
                                    )
                                }

                                TextField(
                                    value = draft,
                                    onValueChange = { draft = it.take(4000) },
                                    placeholder = {
                                        Text(
                                            text = stringResource(R.string.test_prompt),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                    maxLines = 5,
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        disabledContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                        disabledIndicatorColor = Color.Transparent,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .onFocusChanged { composerFocused = it.isFocused },
                                )

                                AnimatedContent(
                                    targetState = isGenerating,
                                    transitionSpec = {
                                        (scaleIn(tween(150)) + fadeIn(tween(150))) togetherWith
                                            (scaleOut(tween(120)) + fadeOut(tween(120)))
                                    },
                                    label = "send_stop_btn",
                                ) { generating ->
                                    if (generating) {
                                        FilledIconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                scope.launch { container.generationCoordinator.cancelActive() }
                                            },
                                            modifier = Modifier.padding(bottom = 4.dp),
                                            colors = IconButtonDefaults.filledIconButtonColors(
                                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                                contentColor = MaterialTheme.colorScheme.error,
                                            ),
                                        ) {
                                            Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.stop_generation))
                                        }
                                    } else {
                                        val canSend = draft.isNotBlank() && installState is ModelInstallState.Installed
                                        val sendScale by animateFloatAsState(if (canSend) 1f else 0.92f, label = "send_scale")
                                        FilledIconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                sendPrompt(draft)
                                            },
                                            enabled = canSend,
                                            modifier = Modifier
                                                .padding(bottom = 4.dp)
                                                .graphicsLayer(scaleX = sendScale, scaleY = sendScale),
                                        ) {
                                            Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.generate))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.safety_disclaimer_short),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    if (showProposalsSheet && pendingProposals.isNotEmpty()) {
        ModalBottomSheet(
            onDismissRequest = { showProposalsSheet = false },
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
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.proposal_review_title),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            scope.launch {
                                container.proposalConfirmationService.confirmAll(pendingProposals)
                                onDataChanged()
                                reload()
                                showProposalsSheet = false
                            }
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.autocomplete_all, pendingProposals.size),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(pendingProposals, key = { it.id.value }) { prop ->
                        ProposalConfirmCard(
                            title = prop.title,
                            summary = prop.summary,
                            sourceLabel = prop.principalLabel,
                            kindLabel = proposalKindLabel(prop.kind),
                            details = formatProposalDetails(prop),
                            showDetailsLabel = stringResource(R.string.proposal_show_details),
                            hideDetailsLabel = stringResource(R.string.proposal_hide_details),
                            confirmLabel = stringResource(R.string.confirm),
                            rejectLabel = stringResource(R.string.reject),
                            onConfirm = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    container.proposalConfirmationService.confirm(prop)
                                    onDataChanged()
                                    reload()
                                    if (pendingProposals.size <= 1) {
                                        showProposalsSheet = false
                                    }
                                }
                            },
                            onReject = {
                                scope.launch {
                                    container.proposalConfirmationService.reject(prop)
                                    reload()
                                    if (pendingProposals.size <= 1) {
                                        showProposalsSheet = false
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PromptSuggestionRow(
    icon: ImageVector,
    tint: Color,
    text: String,
    onClick: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick(text) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Rounded.NorthEast,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun RemovableComposerPill(
    icon: ImageVector,
    label: String,
    onRemove: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onRemove),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp),
            )
            Icon(Icons.Rounded.Close, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(14.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageCard(
    message: ChatMessage,
    displayText: String,
    isStreaming: Boolean,
    siblings: List<ChatMessage>,
    documents: List<HealthDocument>,
    modifier: Modifier = Modifier,
    onSelectSibling: (ChatMessage) -> Unit,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onEditUserMessage: () -> Unit,
    onCitationClick: (CitationRef) -> Unit,
) {
    val isUser = message.role == MessageRole.USER
    var copiedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1500)
            copiedFeedback = false
        }
    }

    if (isUser) {
        Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
                color = OpenSanumTheme.colors.userBubble,
                border = BorderStroke(0.75.dp, OpenSanumTheme.colors.userBubbleBorder),
                modifier = Modifier.widthIn(max = 310.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (message.attachmentDocumentIds.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            message.attachmentDocumentIds.forEach { docId ->
                                val docName = documents.firstOrNull { it.id == docId }?.displayName ?: docId.value.take(8)
                                Surface(
                                    shape = CircleShape,
                                    color = OpenSanumTheme.colors.onUserBubble.copy(alpha = 0.16f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Description,
                                            contentDescription = null,
                                            tint = OpenSanumTheme.colors.onUserBubble,
                                            modifier = Modifier.size(12.dp),
                                        )
                                        Text(
                                            text = docName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OpenSanumTheme.colors.onUserBubble,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        text = displayText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = OpenSanumTheme.colors.onUserBubble,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (siblings.size > 1) {
                    BranchNavigator(siblings = siblings, current = message, onSelectSibling = onSelectSibling)
                }
                if (displayText.isNotBlank()) {
                    IconButton(
                        onClick = {
                            onCopy()
                            copiedFeedback = true
                        },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.copy),
                            tint = if (copiedFeedback) OpenSanumTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                IconButton(onClick = onEditUserMessage, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (message.riskLevel == RiskLevel.EMERGENCY) {
                EmergencyGuidanceBanner(
                    title = stringResource(R.string.emergency_title),
                    body = stringResource(R.string.emergency_body),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OpenSanumBrandEmblem(size = 18.dp)
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (isStreaming) {
                    val pulse = rememberInfiniteTransition(label = "stream_dot")
                    val dotAlpha by pulse.animateFloat(
                        initialValue = 0.3f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
                        label = "dot_a",
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .alpha(dotAlpha)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                    )
                    Text(
                        text = stringResource(R.string.thinking_status),
                        style = MaterialTheme.typography.labelSmall.mono(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (displayText.isNotEmpty()) {
                MarkdownText(
                    markdown = displayText,
                    citations = message.citations,
                    onCitationClick = onCitationClick,
                    modifier = Modifier.padding(start = 2.dp),
                )
            } else if (isStreaming) {
                ThinkingShimmerPlaceholder(modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp))
            }

            if (message.status == AttemptStatus.INTERRUPTED) {
                StatusPill(
                    text = stringResource(R.string.generation_interrupted),
                    tint = OpenSanumTheme.colors.warning,
                    showDot = true,
                )
            }
            if (message.status == AttemptStatus.FAILED) {
                StatusPill(
                    text = stringResource(R.string.model_error),
                    tint = MaterialTheme.colorScheme.error,
                    showDot = true,
                )
            }

            if (message.toolTraces.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    message.toolTraces.forEach { trace ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.5.dp, OpenSanumTheme.colors.subtleBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Build,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = "${trace.toolName} · ${trace.durationMs}ms",
                                    style = MaterialTheme.typography.labelSmall.mono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (displayText.isNotBlank()) {
                        IconButton(
                            onClick = {
                                onCopy()
                                copiedFeedback = true
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.copy),
                                tint = if (copiedFeedback) OpenSanumTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    if (!isStreaming) {
                        IconButton(onClick = onRegenerate, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.regenerate),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                if (siblings.size > 1) {
                    BranchNavigator(siblings = siblings, current = message, onSelectSibling = onSelectSibling)
                }
            }
        }
    }
}

@Composable
private fun BranchNavigator(
    siblings: List<ChatMessage>,
    current: ChatMessage,
    onSelectSibling: (ChatMessage) -> Unit,
) {
    val idx = siblings.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(
            enabled = idx > 0,
            onClick = { onSelectSibling(siblings[idx - 1]) },
            modifier = Modifier.size(28.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = "${idx + 1}/${siblings.size}",
            style = MaterialTheme.typography.labelSmall.mono(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconButton(
            enabled = idx < siblings.lastIndex,
            onClick = { onSelectSibling(siblings[idx + 1]) },
            modifier = Modifier.size(28.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private fun findDeepestLeaf(all: List<ChatMessage>, startId: MessageId): MessageId {
    var cursor = startId
    while (true) {
        val child = all.filter { it.parentMessageId == cursor }.maxByOrNull { it.createdAt } ?: return cursor
        cursor = child.id
    }
}
