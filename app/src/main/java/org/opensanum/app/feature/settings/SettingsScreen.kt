package org.opensanum.app.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.opensanum.app.McpAccess
import org.opensanum.app.OpenSanumContainer
import org.opensanum.app.R
import org.opensanum.app.infrastructure.backup.ZipBackupService
import org.opensanum.designsystem.components.OpenSanumChoiceChip
import org.opensanum.designsystem.components.OpenSanumEditorialHeader
import org.opensanum.designsystem.components.OpenSanumGroupedCard
import org.opensanum.designsystem.components.OpenSanumHairlineDivider
import org.opensanum.designsystem.components.OpenSanumSectionEyebrow
import org.opensanum.designsystem.components.SettingsToggleRow
import org.opensanum.designsystem.components.StatusPill
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.eyebrow
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.backup.BackupScope
import org.opensanum.domain.backup.RestoreMode
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.AssistantLanguagePolicy
import org.opensanum.domain.common.ThemeMode
import org.opensanum.domain.inference.BackendPreference
import org.opensanum.domain.inference.EngineState
import org.opensanum.domain.inference.ModelInstallState
import org.opensanum.domain.interoperability.AccessAuditEntry
import org.opensanum.domain.interoperability.AccessScope
import org.opensanum.domain.interoperability.AuditOutcome

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SettingsScreen(
    container: OpenSanumContainer,
    uiLocale: AppLocale,
    themeMode: ThemeMode,
    lockEnabled: Boolean,
    screenPrivacyEnabled: Boolean,
    onLocaleChange: (AppLocale) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onToggleBiometricLock: () -> Unit,
    onToggleScreenPrivacy: (Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var tokenCopied by remember { mutableStateOf(false) }
    var diagCopied by remember { mutableStateOf(false) }

    LaunchedEffect(tokenCopied) {
        if (tokenCopied) {
            delay(1500)
            tokenCopied = false
        }
    }
    LaunchedEffect(diagCopied) {
        if (diagCopied) {
            delay(1500)
            diagCopied = false
        }
    }

    val installState by container.modelRepository.installState.collectAsState()
    val engineState by container.inferenceEngine.state.collectAsState()
    val diagTick by container.diagnostics.tick.collectAsState()
    val hasBundled = remember { container.modelRepository.hasBundledModel() }
    var backendPref by remember { mutableStateOf(container.preferences.backendPreference) }
    var assistantLangPolicy by remember { mutableStateOf(container.preferences.assistantLanguagePolicy) }

    // Backup state
    var selectedScopes by remember { mutableStateOf(BackupScope.entries.toSet()) }
    var estimatedBytes by remember { mutableStateOf(0L) }
    var stagedRestore by remember { mutableStateOf<ZipBackupService.StagedRestore?>(null) }
    var restoreMode by remember { mutableStateOf(RestoreMode.MERGE) }
    var backupBusy by remember { mutableStateOf(false) }
    var backupError by remember { mutableStateOf<String?>(null) }

    // MCP state
    var mcpAccess by remember { mutableStateOf<McpAccess?>(null) }
    var mcpScopes by remember { mutableStateOf(setOf(AccessScope.STATUS_READ)) }
    var auditEntries by remember { mutableStateOf<List<AccessAuditEntry>>(emptyList()) }
    var showPurgeConfirm by remember { mutableStateOf(false) }

    val diagnostics = remember(engineState, installState, diagTick) {
        container.diagnostics.snapshot(engineState, container.modelRepository.isInstalled())
    }

    LaunchedEffect(selectedScopes) {
        estimatedBytes = container.backupService.estimateSizeBytes(selectedScopes)
    }

    LaunchedEffect(mcpAccess) {
        auditEntries = container.healthRepo.listRecentAudit(20)
    }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch { runCatching { container.modelRepository.installFromUri(uri) } }
        }
    }

    val fullExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                backupBusy = true
                backupError = null
                runCatching { container.backupService.exportToUri(uri, selectedScopes) }
                    .onFailure { backupError = it.message ?: "EXPORT_ERROR" }
                backupBusy = false
            }
        }
    }

    val fullImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                backupBusy = true
                backupError = null
                runCatching { container.backupService.previewFromUri(uri) }
                    .onSuccess { stagedRestore = it }
                    .onFailure { backupError = it.message ?: "RESTORE_ERROR" }
                backupBusy = false
            }
        }
    }

    if (showPurgeConfirm) {
        AlertDialog(
            onDismissRequest = { showPurgeConfirm = false },
            title = { Text(stringResource(R.string.purge_all_data)) },
            text = { Text(stringResource(R.string.purge_all_data_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    showPurgeConfirm = false
                    scope.launch {
                        container.purgeAllUserData()
                        mcpAccess = null
                        auditEntries = emptyList()
                    }
                }) { Text(stringResource(R.string.purge_all_data), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeConfirm = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }

    stagedRestore?.let { staged ->
        AlertDialog(
            onDismissRequest = {
                container.backupService.discard(staged)
                stagedRestore = null
            },
            title = { Text(stringResource(R.string.restore_all)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            R.string.restore_all_counts,
                            staged.summary.messageCount,
                            staged.summary.documentCount,
                            staged.summary.observationCount,
                        ),
                    )
                    Text(
                        text = "Archive v${staged.summary.archiveVersion} · Conflicts: ${staged.summary.conflictCount}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RestoreMode.entries.forEach { mode ->
                            val lbl = if (mode == RestoreMode.MERGE) {
                                stringResource(R.string.restore_mode_merge)
                            } else {
                                stringResource(R.string.restore_mode_replace)
                            }
                            OpenSanumChoiceChip(
                                label = lbl,
                                selected = restoreMode == mode,
                                onClick = { restoreMode = mode },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val current = staged
                    stagedRestore = null
                    scope.launch {
                        backupBusy = true
                        runCatching { container.backupService.applyRestore(current, restoreMode) }
                            .onFailure {
                                backupError = it.message
                                container.backupService.discard(current)
                            }
                        backupBusy = false
                    }
                }) { Text(stringResource(R.string.restore_all)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    container.backupService.discard(staged)
                    stagedRestore = null
                }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OpenSanumEditorialHeader(
                title = stringResource(R.string.nav_settings),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Model Manager Hero Card
            val friendlyEngine = when (val st = engineState) {
                is EngineState.Ready -> stringResource(R.string.engine_ready, st.backend.name)
                EngineState.Initializing, EngineState.Recovering -> stringResource(R.string.engine_initializing)
                is EngineState.Unavailable -> stringResource(R.string.engine_unavailable)
                EngineState.Unloaded, EngineState.Releasing -> stringResource(R.string.engine_unloaded)
            }
            val engineColor = when (engineState) {
                is EngineState.Ready -> OpenSanumTheme.colors.success
                EngineState.Initializing, EngineState.Recovering -> OpenSanumTheme.colors.warning
                is EngineState.Unavailable -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }

            OpenSanumSectionEyebrow(text = stringResource(R.string.model_manager_title))
            OpenSanumGroupedCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when (val st = installState) {
                            ModelInstallState.Installed -> StatusPill(
                                text = stringResource(R.string.model_ready),
                                icon = Icons.Rounded.CheckCircle,
                                tint = OpenSanumTheme.colors.success,
                            )
                            is ModelInstallState.Failed -> StatusPill(
                                text = stringResource(R.string.model_error),
                                tint = MaterialTheme.colorScheme.error,
                                showDot = true,
                            )
                            ModelInstallState.Absent -> StatusPill(
                                text = stringResource(R.string.model_absent),
                                tint = MaterialTheme.colorScheme.error,
                                showDot = true,
                            )
                            else -> Spacer(Modifier)
                        }
                        StatusPill(
                            text = friendlyEngine,
                            icon = null,
                            tint = engineColor,
                            showDot = true,
                        )
                    }

                    when (val st = installState) {
                        is ModelInstallState.Installing -> {
                            val pct = if (st.totalBytes > 0) st.bytesCopied.toFloat() / st.totalBytes else 0f
                            LinearProgressIndicator(
                                progress = { pct },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape),
                            )
                            Text(
                                text = stringResource(R.string.model_installing_pct, (pct * 100).toInt()),
                                style = MaterialTheme.typography.labelMedium.mono(),
                            )
                        }
                        ModelInstallState.Verifying -> {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape),
                            )
                            Text(stringResource(R.string.model_verifying), style = MaterialTheme.typography.labelMedium)
                        }
                        else -> Unit
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BackendPreference.entries.forEach { pref ->
                            OpenSanumChoiceChip(
                                label = if (pref == BackendPreference.AUTO_GPU_FALLBACK_CPU) "GPU + CPU" else "CPU",
                                selected = backendPref == pref,
                                onClick = {
                                    backendPref = pref
                                    container.preferences.backendPreference = pref
                                },
                            )
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (installState !is ModelInstallState.Installed && hasBundled) {
                            Button(
                                onClick = { scope.launch { runCatching { container.modelRepository.installBundled() } } },
                                shape = CircleShape,
                            ) { Text(stringResource(R.string.install_bundled_model)) }
                        }
                        OutlinedButton(
                            onClick = { modelPicker.launch(arrayOf("*/*")) },
                            shape = CircleShape,
                        ) { Text(stringResource(R.string.import_model)) }
                        if (installState is ModelInstallState.Installed) {
                            FilledTonalButton(
                                onClick = { scope.launch { container.modelRepository.verifyIntegrity() } },
                                shape = CircleShape,
                            ) { Text(stringResource(R.string.verify_model)) }
                            if (engineState is EngineState.Ready) {
                                OutlinedButton(
                                    onClick = { scope.launch { container.inferenceEngine.release() } },
                                    shape = CircleShape,
                                ) { Text(stringResource(R.string.unload_model)) }
                            }
                        }
                    }
                }
            }

            // 2. Language & Appearance
            OpenSanumSectionEyebrow(text = stringResource(R.string.language_setting))
            OpenSanumGroupedCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppLocale.entries.forEach { loc ->
                            OpenSanumChoiceChip(
                                label = nativeLocaleLabel(loc),
                                selected = uiLocale == loc,
                                onClick = { onLocaleChange(loc) },
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.assistant_language_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OpenSanumChoiceChip(
                            label = stringResource(R.string.lang_policy_follow_ui),
                            selected = assistantLangPolicy is AssistantLanguagePolicy.FollowUi,
                            onClick = {
                                assistantLangPolicy = AssistantLanguagePolicy.FollowUi
                                container.preferences.assistantLanguagePolicy = AssistantLanguagePolicy.FollowUi
                            },
                        )
                        OpenSanumChoiceChip(
                            label = stringResource(R.string.lang_policy_auto),
                            selected = assistantLangPolicy is AssistantLanguagePolicy.Auto,
                            onClick = {
                                assistantLangPolicy = AssistantLanguagePolicy.Auto
                                container.preferences.assistantLanguagePolicy = AssistantLanguagePolicy.Auto
                            },
                        )
                    }
                    Text(
                        text = stringResource(R.string.theme_setting),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            val lbl = when (mode) {
                                ThemeMode.DARK -> stringResource(R.string.theme_dark)
                                ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                                ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                            }
                            OpenSanumChoiceChip(
                                label = lbl,
                                selected = themeMode == mode,
                                onClick = { onThemeChange(mode) },
                            )
                        }
                    }
                }
            }

            // 3. Privacy & Security
            OpenSanumSectionEyebrow(text = stringResource(R.string.privacy_title))
            OpenSanumGroupedCard {
                SettingsToggleRow(
                    icon = Icons.Rounded.Fingerprint,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.biometric_lock),
                    checked = lockEnabled,
                    onCheckedChange = { onToggleBiometricLock() },
                )
                OpenSanumHairlineDivider(insetStart = 50.dp)
                SettingsToggleRow(
                    icon = Icons.Rounded.VisibilityOff,
                    iconTint = OpenSanumTheme.colors.imageAccent,
                    title = stringResource(R.string.screen_privacy),
                    checked = screenPrivacyEnabled,
                    onCheckedChange = onToggleScreenPrivacy,
                )
                OpenSanumHairlineDivider(insetStart = 16.dp)
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    OutlinedButton(
                        onClick = { showPurgeConfirm = true },
                        shape = CircleShape,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.purge_all_data))
                    }
                }
            }

            // 4. Backup & Restore
            OpenSanumSectionEyebrow(text = stringResource(R.string.backup_title))
            OpenSanumGroupedCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (backupBusy) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape),
                        )
                    }
                    if (backupError != null) {
                        Text(backupError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        BackupScope.entries.forEach { bScope ->
                            val selected = bScope in selectedScopes
                            val lbl = when (bScope) {
                                BackupScope.CONVERSATIONS -> stringResource(R.string.backup_scope_conversations)
                                BackupScope.DOCUMENTS -> stringResource(R.string.backup_scope_documents)
                                BackupScope.HEALTH -> stringResource(R.string.backup_scope_health)
                                BackupScope.MEMORY -> stringResource(R.string.backup_scope_memory)
                                BackupScope.PREFERENCES -> stringResource(R.string.backup_scope_preferences)
                                BackupScope.AUDIT -> stringResource(R.string.backup_scope_audit)
                            }
                            OpenSanumChoiceChip(
                                label = lbl,
                                selected = selected,
                                onClick = {
                                    selectedScopes = if (selected && selectedScopes.size > 1) selectedScopes - bScope else selectedScopes + bScope
                                },
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.estimated_size_kb, estimatedBytes / 1024),
                        style = MaterialTheme.typography.labelMedium.mono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !backupBusy,
                            shape = CircleShape,
                            onClick = { fullExporter.launch("OpenSanum-backup.zip") },
                        ) { Text(stringResource(R.string.export_all)) }
                        OutlinedButton(
                            enabled = !backupBusy,
                            shape = CircleShape,
                            onClick = { fullImporter.launch(arrayOf("application/zip")) },
                        ) { Text(stringResource(R.string.restore_all)) }
                    }
                }
            }

            // 5. MCP Integrations (connected flavor only)
            OpenSanumSectionEyebrow(text = stringResource(R.string.mcp_title))
            OpenSanumGroupedCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (container.mcpEndpoint == null) {
                        Text(
                            text = stringResource(R.string.mcp_offline_disabled),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(
                                text = if (mcpAccess != null) stringResource(R.string.status_active) else stringResource(R.string.status_stopped),
                                icon = null,
                                tint = if (mcpAccess != null) OpenSanumTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                showDot = true,
                            )
                            if (mcpAccess == null) {
                                Button(
                                    onClick = { mcpAccess = container.mcpEndpoint.start("LocalClient", mcpScopes) },
                                    shape = CircleShape,
                                ) { Text(stringResource(R.string.mcp_start)) }
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        container.mcpEndpoint.stop()
                                        mcpAccess = null
                                    },
                                    shape = CircleShape,
                                ) { Text(stringResource(R.string.mcp_stop)) }
                            }
                        }

                        Text(
                            text = stringResource(R.string.mcp_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                AccessScope.DOCUMENTS_SEARCH,
                                AccessScope.DOCUMENTS_READ,
                                AccessScope.HEALTH_READ,
                                AccessScope.LABS_READ,
                                AccessScope.MEDICATIONS_READ,
                                AccessScope.HEALTH_PROPOSE,
                                AccessScope.INFERENCE_INVOKE,
                            ).forEach { s ->
                                val enabled = s in mcpScopes
                                OpenSanumChoiceChip(
                                    label = s.wireName,
                                    selected = enabled,
                                    onClick = {
                                        mcpScopes = if (enabled) mcpScopes - s else mcpScopes + s
                                        container.mcpEndpoint.updateScopes(mcpScopes)
                                    },
                                )
                            }
                        }

                        mcpAccess?.let { access ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = access.url,
                                        style = MaterialTheme.typography.labelMedium.mono(),
                                    )
                                    Text(
                                        text = "Bearer ${access.token.take(10)}…",
                                        style = MaterialTheme.typography.labelMedium.mono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("MCP Token", access.token))
                                            tokenCopied = true
                                        },
                                        shape = CircleShape,
                                    ) {
                                        Icon(
                                            imageVector = if (tokenCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(if (tokenCopied) R.string.copied_feedback else R.string.copy_token))
                                    }
                                }
                            }
                        }

                        if (auditEntries.isNotEmpty()) {
                            Text(stringResource(R.string.mcp_audit_title), style = MaterialTheme.typography.titleSmall)
                            auditEntries.take(6).forEach { entry ->
                                val outcomeColor = when (entry.outcome) {
                                    AuditOutcome.ALLOWED -> OpenSanumTheme.colors.success
                                    AuditOutcome.DENIED, AuditOutcome.ERROR -> MaterialTheme.colorScheme.error
                                    else -> OpenSanumTheme.colors.warning
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${entry.principalLabel} · ${entry.action}",
                                        style = MaterialTheme.typography.labelMedium.mono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    StatusPill(
                                        text = entry.outcome.name,
                                        icon = null,
                                        tint = outcomeColor,
                                        showDot = true,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Diagnostics & About
            OpenSanumSectionEyebrow(text = stringResource(R.string.diagnostics_title))
            OpenSanumGroupedCard {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                    ) {
                        DiagnosticMetricTile(
                            label = "Version",
                            value = diagnostics.appVersion,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .fillMaxHeight()
                                .background(OpenSanumTheme.colors.subtleBorder),
                        )
                        DiagnosticMetricTile(
                            label = "Thermal",
                            value = diagnostics.thermalStatus,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OpenSanumHairlineDivider(insetStart = 0.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                    ) {
                        DiagnosticMetricTile(
                            label = "RAM",
                            value = "${diagnostics.availRamMb} / ${diagnostics.totalRamMb} MB",
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .fillMaxHeight()
                                .background(OpenSanumTheme.colors.subtleBorder),
                        )
                        DiagnosticMetricTile(
                            label = "TTFT / TPS",
                            value = "${diagnostics.lastTtftMs ?: "-"} ms · ${diagnostics.lastDecodeTps ?: "-"}",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OpenSanumHairlineDivider(insetStart = 0.dp)
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (diagnostics.totalRamMb > 0) {
                            val usedRatio = ((diagnostics.totalRamMb - diagnostics.availRamMb).toFloat() / diagnostics.totalRamMb.toFloat())
                                .coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { usedRatio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape),
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val report = container.diagnostics.exportRedactedReport(engineState, container.modelRepository.isInstalled())
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("OpenSanum Diagnostics", report))
                                diagCopied = true
                            },
                            shape = CircleShape,
                        ) {
                            Icon(
                                imageVector = if (diagCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(if (diagCopied) R.string.copied_feedback else R.string.copy_diagnostics))
                        }
                        Text(
                            text = stringResource(R.string.haidef_notice),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 6b. 3D Anatomical Atlas Preferences
            var fastAtlasMode by remember { mutableStateOf(container.preferences.preferFastAtlasMode) }
            var qualityTier by remember { mutableStateOf(container.preferences.anatomyQualityTier) }
            var reducedMotion by remember { mutableStateOf(container.preferences.reducedMotionOverride) }

            OpenSanumSectionEyebrow(text = stringResource(R.string.atlas_settings_title))
            OpenSanumGroupedCard {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsToggleRow(
                        icon = Icons.Rounded.VisibilityOff,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = stringResource(R.string.atlas_settings_fast_mode),
                        checked = fastAtlasMode,
                        onCheckedChange = {
                            fastAtlasMode = it
                            container.preferences.preferFastAtlasMode = it
                        },
                    )
                    OpenSanumHairlineDivider(insetStart = 16.dp)
                    SettingsToggleRow(
                        icon = Icons.Rounded.Check,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = stringResource(R.string.atlas_settings_reduced_motion),
                        checked = reducedMotion,
                        onCheckedChange = {
                            reducedMotion = it
                            container.preferences.reducedMotionOverride = it
                        },
                    )
                    OpenSanumHairlineDivider(insetStart = 16.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.atlas_settings_quality),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("AUTO", "HIGH", "MEDIUM", "LOW").forEach { tier ->
                                OpenSanumChoiceChip(
                                    label = tier,
                                    selected = qualityTier == tier,
                                    onClick = {
                                        qualityTier = tier
                                        container.preferences.anatomyQualityTier = tier
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // 7. Support OpenSanum
            OpenSanumSectionEyebrow(text = stringResource(R.string.support_project_title))
            OpenSanumGroupedCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(20.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.support_project_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "paypal.me/yuisuschrist",
                                style = MaterialTheme.typography.labelSmall.mono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val url = "https://paypal.me/yuisuschrist"
                            val launched = runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }.isSuccess
                            if (!launched) {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("OpenSanum PayPal", url))
                            }
                        },
                        shape = CircleShape,
                        border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
                    ) {
                        Text(stringResource(R.string.support_project_cta))
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.eyebrow(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.mono(),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun nativeLocaleLabel(locale: AppLocale): String = when (locale) {
    AppLocale.SYSTEM -> "Auto"
    AppLocale.CA -> "Català"
    AppLocale.ES -> "Español"
    AppLocale.EN -> "English"
    AppLocale.FR -> "Français"
    AppLocale.DE -> "Deutsch"
    AppLocale.IT -> "Italiano"
    AppLocale.PT -> "Português"
}
