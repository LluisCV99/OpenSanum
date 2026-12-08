package org.opensanum.app.feature.health

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.Bloodtype
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.opensanum.app.OpenSanumContainer
import org.opensanum.app.R
import org.opensanum.app.infrastructure.health.HealthConnectImporter
import org.opensanum.designsystem.components.AnatomicalBodyMap
import org.opensanum.designsystem.components.EmptyStateCard
import org.opensanum.designsystem.components.HealthTrendChart
import org.opensanum.designsystem.components.MetricBentoCard
import org.opensanum.designsystem.components.OpenSanumChoiceChip
import org.opensanum.designsystem.components.OpenSanumEditorialHeader
import org.opensanum.designsystem.components.OpenSanumGroupedCard
import org.opensanum.designsystem.components.OpenSanumHairlineDivider
import org.opensanum.designsystem.components.OpenSanumSectionEyebrow
import org.opensanum.designsystem.components.ProposalConfirmCard
import org.opensanum.designsystem.components.SegmentedPillTabBar
import org.opensanum.designsystem.components.StatusPill
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.eyebrow
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.anatomy.DefaultAnatomicalTaxonomy
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.MedicationId
import org.opensanum.domain.common.MemoryId
import org.opensanum.domain.health.BiologicalSex
import org.opensanum.domain.health.BodyCompositionCalculator
import org.opensanum.domain.health.BodyCompositionSnapshot
import org.opensanum.domain.health.BodyFatMethodPreference
import org.opensanum.domain.health.BodyRegion
import org.opensanum.domain.health.BodySymptomEntry
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.MedicationRecord
import org.opensanum.domain.health.MedicationStatus
import org.opensanum.domain.health.MemoryItem
import org.opensanum.domain.health.PendingProposal
import org.opensanum.domain.health.UserHealthProfile
import org.opensanum.domain.health.VerificationStatus

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun HealthScreen(
    container: OpenSanumContainer,
    dataRevision: Int = 0,
    onOpenRegionInAtlas: (AnatomicalNodeId, Laterality) -> Unit = { _, _ -> },
    onAskAssistant: (String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    var tab by remember { mutableIntStateOf(0) }
    val savedMsg = stringResource(R.string.save_health_entry)
    val snapshotSavedMsg = stringResource(R.string.body_comp_snapshot_saved)
    val wearableEmptyMsg = stringResource(R.string.wearable_import_empty)
    val importErrorMsg = stringResource(R.string.import_error_generic)
    var observations by remember { mutableStateOf<List<HealthObservation>>(emptyList()) }
    var medications by remember { mutableStateOf<List<MedicationRecord>>(emptyList()) }
    var memoryItems by remember { mutableStateOf<List<MemoryItem>>(emptyList()) }
    var proposals by remember { mutableStateOf<List<PendingProposal>>(emptyList()) }
    var profile by remember { mutableStateOf(UserHealthProfile()) }
    var bodySymptoms by remember { mutableStateOf<List<BodySymptomEntry>>(emptyList()) }
    var bodyCompHistory by remember { mutableStateOf<List<BodyCompositionSnapshot>>(emptyList()) }
    var memoryOptIn by remember { mutableStateOf(container.preferences.memoryOptIn) }
    var selectedChartLabel by remember { mutableStateOf<String?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showEditProfileSheet by remember { mutableStateOf(false) }
    var openPrecisionOnProfileEdit by remember { mutableStateOf(false) }
    var helpHubInitialTab by remember { mutableStateOf<Int?>(null) }
    var helpHubStep by remember { mutableStateOf(MeasurementStep.WAIST) }
    var activeHelpTopic by remember { mutableStateOf<HealthMetricTopic?>(null) }
    var activeBodyRegion by remember { mutableStateOf<BodyRegion?>(null) }
    var wearableBusy by remember { mutableStateOf(false) }
    var linkedFolderLabel by remember { mutableStateOf(container.wearableDataImporter.linkedFolderLabel()) }
    var lastFolderSyncAt by remember { mutableStateOf(container.wearableDataImporter.lastSyncedAt()) }
    var hcGrantedCount by remember { mutableIntStateOf(0) }
    var hcBusy by remember { mutableStateOf(false) }
    var showWearableFormatSheet by remember { mutableStateOf(false) }
    var selectedTimeRangeDays by remember { mutableStateOf<Int?>(30) }
    var selectedSourceFilter by remember { mutableStateOf("all") }
    var selectedMetricFilter by remember { mutableStateOf<String?>(null) }
    var visibleRecordLimit by remember { mutableIntStateOf(30) }

    // Modal entry inputs
    var obsLabel by remember { mutableStateOf("") }
    var obsValue by remember { mutableStateOf("") }
    var obsUnit by remember { mutableStateOf("") }
    var medName by remember { mutableStateOf("") }
    var medDosage by remember { mutableStateOf("") }
    var memCategory by remember { mutableStateOf("context") }
    var memContent by remember { mutableStateOf("") }

    suspend fun reload() = coroutineScope {
        val obsDeferred = async { container.healthRepo.listObservations() }
        val medsDeferred = async { container.healthRepo.listMedications() }
        val memDeferred = async { container.healthRepo.listMemoryItems(onlyEnabled = false) }
        val propDeferred = async { container.healthRepo.listPendingProposals(System.currentTimeMillis()) }
        val profDeferred = async { container.healthRepo.getHealthProfile() }
        val sympDeferred = async { container.healthRepo.listBodySymptoms() }
        val histDeferred = async { container.healthRepo.listBodyCompositionHistory() }

        observations = obsDeferred.await()
        medications = medsDeferred.await()
        memoryItems = memDeferred.await()
        proposals = propDeferred.await()
        profile = profDeferred.await()
        bodySymptoms = sympDeferred.await()
        bodyCompHistory = histDeferred.await()
        if (selectedChartLabel == null) {
            selectedChartLabel = observations.firstOrNull { it.numericValue != null }?.label
        }
    }

    val healthAvailable = remember { container.healthConnectImporter.available() }

    LaunchedEffect(dataRevision) {
        reload()
    }

    LaunchedEffect(Unit) {
        reload()
        var imported = 0
        if (linkedFolderLabel != null) {
            val res = runCatching { container.wearableDataImporter.syncLinkedFolder(force = false) }.getOrNull()
            lastFolderSyncAt = container.wearableDataImporter.lastSyncedAt()
            if (res != null && res.importedCount > 0) imported += res.importedCount
        }
        if (healthAvailable) {
            hcGrantedCount = runCatching { container.healthConnectImporter.grantedMetricsCount() }.getOrDefault(0)
            if (hcGrantedCount > 0) {
                imported += runCatching { container.healthConnectImporter.syncAllGranted(force = false) }.getOrDefault(0)
            }
        }
        if (imported > 0) {
            reload()
        }
    }

    val healthPermissions = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { granted ->
        scope.launch {
            hcBusy = true
            hcGrantedCount = runCatching { container.healthConnectImporter.grantedMetricsCount() }.getOrDefault(0)
            if (granted.isNotEmpty() || hcGrantedCount > 0) {
                val synced = runCatching { container.healthConnectImporter.syncAllGranted(force = true) }.getOrDefault(0)
                reload()
                if (synced > 0) {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.health_connect_synced_summary, synced),
                    )
                }
            }
            hcBusy = false
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri != null) {
            scope.launch {
                wearableBusy = true
                runCatching {
                    val label = container.wearableDataImporter.linkBackupFolder(treeUri)
                    linkedFolderLabel = label
                    val res = container.wearableDataImporter.syncLinkedFolder(force = true)
                    lastFolderSyncAt = container.wearableDataImporter.lastSyncedAt()
                    reload()
                    if (res.importedCount > 0) {
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.wearable_imported_summary, res.importedCount, res.vendorName),
                        )
                    } else if (res.fileName == null) {
                        snackbarHostState.showSnackbar(context.getString(R.string.wearable_sync_empty))
                    } else {
                        snackbarHostState.showSnackbar(wearableEmptyMsg)
                    }
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(err.localizedMessage?.take(120) ?: importErrorMsg)
                }
                wearableBusy = false
            }
        }
    }

    val wearablePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                wearableBusy = true
                runCatching { container.wearableDataImporter.importUris(uris) }
                    .onSuccess { res ->
                        reload()
                        if (res.importedCount > 0) {
                            tab = 1
                            selectedSourceFilter = "all"
                            selectedMetricFilter = null
                            visibleRecordLimit = 30
                            val preferredObs = observations.firstOrNull {
                                it.numericValue != null && it.label.lowercase() in setOf("hrv", "recovery", "sleep", "resting heart rate")
                            } ?: observations.firstOrNull { it.numericValue != null }
                            if (preferredObs != null) {
                                selectedChartLabel = preferredObs.label
                                val series = observations.filter { it.label.equals(preferredObs.label, ignoreCase = true) && it.numericValue != null }
                                val latestTs = series.maxOfOrNull { it.observedAt } ?: 0L
                                val countIn30d = series.count { it.observedAt >= latestTs - 30L * 86_400_000L }
                                selectedTimeRangeDays = if (countIn30d >= 2) 30 else null
                            }
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.wearable_imported_summary, res.importedCount, res.vendorName),
                            )
                        } else {
                            snackbarHostState.showSnackbar(wearableEmptyMsg)
                        }
                    }
                    .onFailure { err ->
                        snackbarHostState.showSnackbar(err.localizedMessage?.take(120) ?: importErrorMsg)
                    }
                wearableBusy = false
            }
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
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
                when (tab) {
                    1 -> {
                        Text(stringResource(R.string.add_observation), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = stringResource(R.string.quick_presets_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                "Weight" to "kg",
                                "Waist" to "cm",
                                "Neck" to "cm",
                                "Hip" to "cm",
                                "Body Fat" to "%",
                                "Blood Pressure" to "mmHg",
                                "Resting Heart Rate" to "bpm",
                                "Heart Rate" to "bpm",
                                "Glucose" to "mg/dL",
                                "Temperature" to "°C",
                                "Sleep" to "h",
                            ).forEach { (lbl, unit) ->
                                OpenSanumChoiceChip(
                                    label = lbl,
                                    selected = obsLabel.equals(lbl, ignoreCase = true),
                                    onClick = {
                                        obsLabel = lbl
                                        obsUnit = unit
                                    },
                                )
                            }
                        }
                        OutlinedTextField(
                            value = obsLabel,
                            onValueChange = { obsLabel = it.take(120) },
                            label = { Text(stringResource(R.string.health_label)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = obsValue,
                                onValueChange = { obsValue = it.take(240) },
                                label = { Text(stringResource(R.string.health_value)) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = obsUnit,
                                onValueChange = { obsUnit = it.take(32) },
                                label = { Text(stringResource(R.string.unit_label)) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(0.65f),
                            )
                        }
                        Button(
                            enabled = obsLabel.isNotBlank() && obsValue.isNotBlank(),
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    val saved = container.healthRepo.addManualObservation(obsLabel, obsValue, obsUnit)
                                    val lower = saved.label.lowercase()
                                    val num = saved.numericValue?.toDouble()
                                    if (num != null) {
                                        when {
                                            "weight" in lower || "pes" in lower || "peso" in lower -> {
                                                val cur = container.healthRepo.getHealthProfile()
                                                container.healthRepo.upsertHealthProfile(
                                                    cur.copy(weightKg = num, updatedAt = System.currentTimeMillis()),
                                                )
                                            }
                                            "height" in lower || "altur" in lower || "talla" in lower -> {
                                                val cur = container.healthRepo.getHealthProfile()
                                                val cm = if (num < 3.0) num * 100.0 else num
                                                container.healthRepo.upsertHealthProfile(
                                                    cur.copy(heightCm = cm, updatedAt = System.currentTimeMillis()),
                                                )
                                            }
                                            ("waist" in lower || "cintura" in lower || "taille" in lower || "vita" in lower) &&
                                                num in 40.0..220.0 -> {
                                                val cur = container.healthRepo.getHealthProfile()
                                                container.healthRepo.upsertHealthProfile(
                                                    cur.copy(waistCm = num, updatedAt = System.currentTimeMillis()),
                                                )
                                            }
                                            ("neck" in lower || "coll" in lower || "cuello" in lower || "cou" in lower ||
                                                "hals" in lower || "collo" in lower || "pesco" in lower) &&
                                                num in 20.0..80.0 -> {
                                                val cur = container.healthRepo.getHealthProfile()
                                                container.healthRepo.upsertHealthProfile(
                                                    cur.copy(neckCm = num, updatedAt = System.currentTimeMillis()),
                                                )
                                            }
                                            ("hip" in lower || "maluc" in lower || "cadera" in lower || "hanche" in lower ||
                                                "hüft" in lower || "huft" in lower || "fianch" in lower || "quadril" in lower) &&
                                                num in 50.0..220.0 -> {
                                                val cur = container.healthRepo.getHealthProfile()
                                                container.healthRepo.upsertHealthProfile(
                                                    cur.copy(hipCm = num, updatedAt = System.currentTimeMillis()),
                                                )
                                            }
                                        }
                                    }
                                    selectedChartLabel = obsLabel.trim()
                                    obsLabel = ""
                                    obsValue = ""
                                    obsUnit = ""
                                    showAddSheet = false
                                    reload()
                                    snackbarHostState.showSnackbar(savedMsg)
                                }
                            },
                        ) { Text(stringResource(R.string.save_health_entry)) }
                    }

                    2 -> {
                        Text(stringResource(R.string.add_medication), style = MaterialTheme.typography.headlineSmall)
                        OutlinedTextField(
                            value = medName,
                            onValueChange = { medName = it.take(120) },
                            label = { Text(stringResource(R.string.medication_name)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = medDosage,
                            onValueChange = { medDosage = it.take(120) },
                            label = { Text(stringResource(R.string.medication_dosage)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = medName.isNotBlank(),
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    container.healthRepo.upsertMedication(
                                        MedicationRecord(
                                            id = MedicationId.random(),
                                            name = medName.trim(),
                                            dosage = medDosage.trim(),
                                            schedule = "",
                                            source = "manual",
                                            status = MedicationStatus.ACTIVE,
                                            userConfirmed = true,
                                            updatedAt = System.currentTimeMillis(),
                                        ),
                                    )
                                    medName = ""
                                    medDosage = ""
                                    showAddSheet = false
                                    reload()
                                    snackbarHostState.showSnackbar(savedMsg)
                                }
                            },
                        ) { Text(stringResource(R.string.save_health_entry)) }
                    }

                    else -> {
                        Text(stringResource(R.string.add_memory_note), style = MaterialTheme.typography.headlineSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("context", "allergy", "condition", "preference").forEach { cat ->
                                OpenSanumChoiceChip(
                                    label = cat.replaceFirstChar { it.uppercase() },
                                    selected = memCategory == cat,
                                    onClick = { memCategory = cat },
                                )
                            }
                        }
                        OutlinedTextField(
                            value = memContent,
                            onValueChange = { memContent = it.take(300) },
                            label = { Text(stringResource(R.string.memory_note_label)) },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = memContent.isNotBlank(),
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    container.healthRepo.upsertMemoryItem(
                                        MemoryItem(
                                            id = MemoryId.random(),
                                            category = memCategory,
                                            content = memContent.trim(),
                                            source = "manual",
                                            enabled = true,
                                            updatedAt = System.currentTimeMillis(),
                                        ),
                                    )
                                    memContent = ""
                                    showAddSheet = false
                                    reload()
                                    snackbarHostState.showSnackbar(savedMsg)
                                }
                            },
                        ) { Text(stringResource(R.string.save_health_entry)) }
                    }
                }
            }
        }
    }

    activeBodyRegion?.let { region ->
        val existing = bodySymptoms.firstOrNull { it.region == region }
        var severity by remember(region) { mutableIntStateOf(existing?.severity ?: 5) }
        var note by remember(region) { mutableStateOf(existing?.note.orEmpty()) }

        ModalBottomSheet(
            onDismissRequest = { activeBodyRegion = null },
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
                    text = bodyRegionLabel(region),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = stringResource(R.string.body_map_severity_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    (1..10).forEach { lvl ->
                        OpenSanumChoiceChip(
                            label = lvl.toString(),
                            selected = severity == lvl,
                            onClick = { severity = lvl },
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(300) },
                    label = { Text(stringResource(R.string.body_map_note_hint)) },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (existing != null) {
                        OutlinedButton(
                            shape = CircleShape,
                            onClick = {
                                scope.launch {
                                    container.healthRepo.deleteBodySymptom(region)
                                    activeBodyRegion = null
                                    reload()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.body_map_clear), color = MaterialTheme.colorScheme.error) }
                    }
                    Button(
                        shape = CircleShape,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            scope.launch {
                                container.healthRepo.upsertBodySymptom(
                                    BodySymptomEntry(
                                        region = region,
                                        severity = severity,
                                        note = note.trim(),
                                        updatedAt = System.currentTimeMillis(),
                                    ),
                                )
                                activeBodyRegion = null
                                reload()
                                snackbarHostState.showSnackbar(savedMsg)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.save_health_entry)) }
                }
                OutlinedButton(
                    shape = CircleShape,
                    onClick = {
                        val (nodeId, lat) = DefaultAnatomicalTaxonomy.fromLegacyBodyRegion(region)
                        activeBodyRegion = null
                        onOpenRegionInAtlas(nodeId, lat)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.atlas_open_in_3d))
                }
            }
        }
    }

    if (showEditProfileSheet) {
        var editSex by remember(profile) { mutableStateOf(profile.sex) }
        var editAge by remember(profile) { mutableStateOf(profile.ageYears?.toString().orEmpty()) }
        var editHeight by remember(profile) { mutableStateOf(profile.heightCm?.toInt()?.toString().orEmpty()) }
        var editWeight by remember(profile) { mutableStateOf(profile.weightKg?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editWaist by remember(profile) { mutableStateOf(profile.waistCm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editNeck by remember(profile) { mutableStateOf(profile.neckCm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editHip by remember(profile) { mutableStateOf(profile.hipCm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editWrist by remember(profile) { mutableStateOf(profile.wristCm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editForearm by remember(profile) { mutableStateOf(profile.forearmCm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editSfChest by remember(profile) { mutableStateOf(profile.skinfoldChestMm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editSfAbdomen by remember(profile) { mutableStateOf(profile.skinfoldAbdomenMm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editSfThigh by remember(profile) { mutableStateOf(profile.skinfoldThighMm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editSfTriceps by remember(profile) { mutableStateOf(profile.skinfoldTricepsMm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editSfSuprailiac by remember(profile) { mutableStateOf(profile.skinfoldSuprailiacMm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editSfMidaxillary by remember(profile) { mutableStateOf(profile.skinfoldMidaxillaryMm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editSfSubscapular by remember(profile) { mutableStateOf(profile.skinfoldSubscapularMm?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editRefBf by remember(profile) { mutableStateOf(profile.referenceBodyFatPercent?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()) }
        var editRefSource by remember(profile) { mutableStateOf(profile.referenceBodyFatSource.ifBlank { "DEXA" }) }
        var editRefBaseline by remember(profile) { mutableStateOf(profile.referenceBaselineEstimatePercent) }
        var showExtendedTape by remember(profile, openPrecisionOnProfileEdit) {
            mutableStateOf(openPrecisionOnProfileEdit || profile.wristCm != null || profile.forearmCm != null)
        }
        var showCalipers by remember(profile, openPrecisionOnProfileEdit) {
            mutableStateOf(
                openPrecisionOnProfileEdit ||
                    profile.skinfoldChestMm != null ||
                    profile.skinfoldAbdomenMm != null ||
                    profile.skinfoldThighMm != null ||
                    profile.skinfoldTricepsMm != null ||
                    profile.skinfoldSuprailiacMm != null,
            )
        }
        var showAll7Sites by remember(profile) {
            mutableStateOf(profile.skinfoldMidaxillaryMm != null || profile.skinfoldSubscapularMm != null)
        }
        var showCalibration by remember(profile, openPrecisionOnProfileEdit) {
            mutableStateOf(openPrecisionOnProfileEdit || profile.referenceBodyFatPercent != null)
        }
        var editBlood by remember(profile) { mutableStateOf(profile.bloodType) }
        var editAllergies by remember(profile) { mutableStateOf(profile.allergiesSummary) }
        var editConditions by remember(profile) { mutableStateOf(profile.conditionsSummary) }
        var editSurgeries by remember(profile) { mutableStateOf(profile.surgeriesHistory) }
        var editFamily by remember(profile) { mutableStateOf(profile.familyHistory) }

        ModalBottomSheet(
            onDismissRequest = {
                showEditProfileSheet = false
                openPrecisionOnProfileEdit = false
            },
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
                Text(stringResource(R.string.edit_health_profile), style = MaterialTheme.typography.headlineSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OpenSanumChoiceChip(
                        label = stringResource(R.string.sex_male),
                        selected = editSex == BiologicalSex.MALE,
                        onClick = { editSex = BiologicalSex.MALE },
                    )
                    OpenSanumChoiceChip(
                        label = stringResource(R.string.sex_female),
                        selected = editSex == BiologicalSex.FEMALE,
                        onClick = { editSex = BiologicalSex.FEMALE },
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editAge,
                        onValueChange = { editAge = it.filter { ch -> ch.isDigit() }.take(3) },
                        label = { Text(stringResource(R.string.profile_age)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = editBlood,
                        onValueChange = { editBlood = it.take(8) },
                        label = { Text(stringResource(R.string.profile_blood_type)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editHeight,
                        onValueChange = { editHeight = it.filter { ch -> ch.isDigit() || ch == '.' }.take(5) },
                        label = { Text("${stringResource(R.string.profile_height)} (cm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = editWeight,
                        onValueChange = { editWeight = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(6) },
                        label = { Text("${stringResource(R.string.profile_weight)} (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.profile_measurements_section).uppercase(),
                        style = MaterialTheme.typography.labelSmall.eyebrow(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = {
                            helpHubStep = MeasurementStep.WAIST
                            helpHubInitialTab = 0
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Straighten,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.health_help_how_to_measure_btn),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editWaist,
                        onValueChange = { editWaist = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(6) },
                        label = { Text("${stringResource(R.string.profile_waist)} (cm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = editNeck,
                        onValueChange = { editNeck = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(6) },
                        label = { Text("${stringResource(R.string.profile_neck)} (cm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = editHip,
                    onValueChange = { editHip = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(6) },
                    label = { Text("${stringResource(R.string.profile_hip)} (cm)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(0.5f),
                )
                val parseDouble: (String, ClosedFloatingPointRange<Double>) -> Double? = { raw, range ->
                    raw.replace(',', '.').toDoubleOrNull()?.takeIf { it in range }
                }
                val parsedWrist = parseDouble(editWrist, 10.0..30.0)
                val parsedForearm = parseDouble(editForearm, 15.0..55.0)
                val parsedSfChest = parseDouble(editSfChest, 2.0..100.0)
                val parsedSfAbdomen = parseDouble(editSfAbdomen, 2.0..100.0)
                val parsedSfThigh = parseDouble(editSfThigh, 2.0..100.0)
                val parsedSfTriceps = parseDouble(editSfTriceps, 2.0..100.0)
                val parsedSfSuprailiac = parseDouble(editSfSuprailiac, 2.0..100.0)
                val parsedSfMidaxillary = parseDouble(editSfMidaxillary, 2.0..100.0)
                val parsedSfSubscapular = parseDouble(editSfSubscapular, 2.0..100.0)
                val parsedRefBf = parseDouble(editRefBf, 2.0..70.0)

                val uncalibratedDraft = UserHealthProfile(
                    sex = editSex,
                    ageYears = editAge.toIntOrNull()?.takeIf { it in 1..120 },
                    heightCm = parseDouble(editHeight, 40.0..260.0),
                    weightKg = parseDouble(editWeight, 10.0..400.0),
                    waistCm = parseDouble(editWaist, 40.0..220.0),
                    neckCm = parseDouble(editNeck, 20.0..80.0),
                    hipCm = parseDouble(editHip, 50.0..220.0),
                    wristCm = parsedWrist,
                    forearmCm = parsedForearm,
                    skinfoldChestMm = parsedSfChest,
                    skinfoldAbdomenMm = parsedSfAbdomen,
                    skinfoldThighMm = parsedSfThigh,
                    skinfoldTricepsMm = parsedSfTriceps,
                    skinfoldSuprailiacMm = parsedSfSuprailiac,
                    skinfoldMidaxillaryMm = parsedSfMidaxillary,
                    skinfoldSubscapularMm = parsedSfSubscapular,
                    preferredBodyFatMethod = profile.preferredBodyFatMethod,
                )
                val liveUncalibratedSummary = remember(uncalibratedDraft, observations) {
                    BodyCompositionCalculator.calculate(uncalibratedDraft, observations)
                }

                // 1. Extended tape (Covert Bailey)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showExtendedTape = !showExtendedTape }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.profile_extended_tape_section).uppercase(),
                        style = MaterialTheme.typography.labelSmall.eyebrow(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = if (showExtendedTape) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                AnimatedVisibility(visible = showExtendedTape) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.profile_extended_tape_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = editWrist,
                                onValueChange = { editWrist = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                label = { Text("${stringResource(R.string.profile_wrist)} (cm)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = editForearm,
                                onValueChange = { editForearm = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                label = { Text("${stringResource(R.string.profile_forearm)} (cm)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // 2. Skinfold caliper (Jackson-Pollock 3 or 7 sites)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showCalipers = !showCalipers }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.profile_caliper_section).uppercase(),
                        style = MaterialTheme.typography.labelSmall.eyebrow(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                helpHubStep = MeasurementStep.CALIPER
                                helpHubInitialTab = 0
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.profile_caliper_how_to),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Icon(
                            imageVector = if (showCalipers) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                AnimatedVisibility(visible = showCalipers) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.profile_caliper_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (editSex == BiologicalSex.FEMALE) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = editSfTriceps,
                                    onValueChange = { editSfTriceps = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                    label = { Text("${stringResource(R.string.skinfold_triceps)} (mm)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = editSfSuprailiac,
                                    onValueChange = { editSfSuprailiac = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                    label = { Text("${stringResource(R.string.skinfold_suprailiac)} (mm)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            OutlinedTextField(
                                value = editSfThigh,
                                onValueChange = { editSfThigh = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                label = { Text("${stringResource(R.string.skinfold_thigh)} (mm)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(0.5f),
                            )
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = editSfChest,
                                    onValueChange = { editSfChest = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                    label = { Text("${stringResource(R.string.skinfold_chest)} (mm)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = editSfAbdomen,
                                    onValueChange = { editSfAbdomen = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                    label = { Text("${stringResource(R.string.skinfold_abdomen)} (mm)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            OutlinedTextField(
                                value = editSfThigh,
                                onValueChange = { editSfThigh = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                label = { Text("${stringResource(R.string.skinfold_thigh)} (mm)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(0.5f),
                            )
                        }
                        TextButton(
                            onClick = { showAll7Sites = !showAll7Sites },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (showAll7Sites) R.string.profile_caliper_hide_7 else R.string.profile_caliper_show_7,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        AnimatedVisibility(visible = showAll7Sites) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (editSex == BiologicalSex.FEMALE) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = editSfChest,
                                            onValueChange = { editSfChest = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                            label = { Text("${stringResource(R.string.skinfold_chest)} (mm)") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.weight(1f),
                                        )
                                        OutlinedTextField(
                                            value = editSfAbdomen,
                                            onValueChange = { editSfAbdomen = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                            label = { Text("${stringResource(R.string.skinfold_abdomen)} (mm)") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                } else {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = editSfTriceps,
                                            onValueChange = { editSfTriceps = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                            label = { Text("${stringResource(R.string.skinfold_triceps)} (mm)") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.weight(1f),
                                        )
                                        OutlinedTextField(
                                            value = editSfSuprailiac,
                                            onValueChange = { editSfSuprailiac = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                            label = { Text("${stringResource(R.string.skinfold_suprailiac)} (mm)") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = editSfMidaxillary,
                                        onValueChange = { editSfMidaxillary = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                        label = { Text("${stringResource(R.string.skinfold_midaxillary)} (mm)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = editSfSubscapular,
                                        onValueChange = { editSfSubscapular = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                                        label = { Text("${stringResource(R.string.skinfold_subscapular)} (mm)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Reference scan calibration (DEXA / InBody / BodPod)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showCalibration = !showCalibration }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.profile_calibration_section).uppercase(),
                        style = MaterialTheme.typography.labelSmall.eyebrow(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = if (showCalibration) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                AnimatedVisibility(visible = showCalibration) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.profile_calibration_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("DEXA", "InBody", "BodPod").forEach { src ->
                                OpenSanumChoiceChip(
                                    label = src,
                                    selected = editRefSource.equals(src, ignoreCase = true),
                                    onClick = { editRefSource = src },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = editRefBf,
                                onValueChange = {
                                    editRefBf = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5)
                                    val newRef = parseDouble(editRefBf, 2.0..70.0)
                                    editRefBaseline = if (newRef != null) liveUncalibratedSummary.bodyFatPercent else null
                                },
                                label = { Text("${stringResource(R.string.profile_calibration_value)} (%)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            )
                            if (editRefBf.isNotBlank()) {
                                TextButton(
                                    onClick = {
                                        editRefBf = ""
                                        editRefBaseline = null
                                    },
                                ) {
                                    Text(stringResource(R.string.profile_calibration_clear))
                                }
                            }
                        }
                        val base = editRefBaseline ?: liveUncalibratedSummary.bodyFatPercent
                        if (parsedRefBf != null && base != null) {
                            val offset = (parsedRefBf - base).coerceIn(-10.0, 10.0)
                            val sign = if (offset >= 0.0) "+" else ""
                            Text(
                                text = stringResource(
                                    R.string.profile_calibration_preview,
                                    "$sign${String.format(Locale.US, "%.1f", offset)}",
                                ),
                                style = MaterialTheme.typography.labelSmall.mono(),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                val draftProfile = uncalibratedDraft.copy(
                    referenceBodyFatPercent = parsedRefBf,
                    referenceBodyFatSource = if (parsedRefBf != null) editRefSource.trim().ifBlank { "DEXA" } else "",
                    referenceBaselineEstimatePercent = if (parsedRefBf != null) (editRefBaseline ?: liveUncalibratedSummary.bodyFatPercent) else null,
                )
                BodyCompositionLivePreview(draftProfile, observations)
                OutlinedTextField(
                    value = editAllergies,
                    onValueChange = { editAllergies = it.take(400) },
                    label = { Text(stringResource(R.string.medical_history_allergies)) },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = editConditions,
                    onValueChange = { editConditions = it.take(400) },
                    label = { Text(stringResource(R.string.medical_history_conditions)) },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = editSurgeries,
                    onValueChange = { editSurgeries = it.take(400) },
                    label = { Text(stringResource(R.string.medical_history_surgeries)) },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = editFamily,
                    onValueChange = { editFamily = it.take(400) },
                    label = { Text(stringResource(R.string.medical_history_family)) },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch {
                            val nowMs = System.currentTimeMillis()
                            val savedProfile = UserHealthProfile(
                                sex = editSex,
                                ageYears = editAge.toIntOrNull()?.takeIf { it in 1..120 },
                                heightCm = editHeight.replace(',', '.').toDoubleOrNull()?.takeIf { it in 40.0..260.0 },
                                weightKg = editWeight.replace(',', '.').toDoubleOrNull()?.takeIf { it in 10.0..400.0 },
                                waistCm = editWaist.replace(',', '.').toDoubleOrNull()?.takeIf { it in 40.0..220.0 },
                                neckCm = editNeck.replace(',', '.').toDoubleOrNull()?.takeIf { it in 20.0..80.0 },
                                hipCm = editHip.replace(',', '.').toDoubleOrNull()?.takeIf { it in 50.0..220.0 },
                                wristCm = parsedWrist,
                                forearmCm = parsedForearm,
                                skinfoldChestMm = parsedSfChest,
                                skinfoldAbdomenMm = parsedSfAbdomen,
                                skinfoldThighMm = parsedSfThigh,
                                skinfoldTricepsMm = parsedSfTriceps,
                                skinfoldSuprailiacMm = parsedSfSuprailiac,
                                skinfoldMidaxillaryMm = parsedSfMidaxillary,
                                skinfoldSubscapularMm = parsedSfSubscapular,
                                referenceBodyFatPercent = parsedRefBf,
                                referenceBodyFatSource = if (parsedRefBf != null) editRefSource.trim().ifBlank { "DEXA" } else "",
                                referenceBaselineEstimatePercent = if (parsedRefBf != null) (editRefBaseline ?: liveUncalibratedSummary.bodyFatPercent) else null,
                                preferredBodyFatMethod = profile.preferredBodyFatMethod,
                                bloodType = editBlood.trim(),
                                allergiesSummary = editAllergies.trim(),
                                conditionsSummary = editConditions.trim(),
                                surgeriesHistory = editSurgeries.trim(),
                                familyHistory = editFamily.trim(),
                                updatedAt = nowMs,
                            )
                            container.healthRepo.upsertHealthProfile(savedProfile)
                            val measuresChanged = savedProfile.weightKg != profile.weightKg ||
                                savedProfile.waistCm != profile.waistCm ||
                                savedProfile.neckCm != profile.neckCm ||
                                savedProfile.hipCm != profile.hipCm ||
                                savedProfile.wristCm != profile.wristCm ||
                                savedProfile.forearmCm != profile.forearmCm ||
                                savedProfile.skinfoldChestMm != profile.skinfoldChestMm ||
                                savedProfile.skinfoldAbdomenMm != profile.skinfoldAbdomenMm ||
                                savedProfile.skinfoldThighMm != profile.skinfoldThighMm ||
                                savedProfile.referenceBodyFatPercent != profile.referenceBodyFatPercent
                            val computedSummary = BodyCompositionCalculator.calculate(savedProfile, observations, nowMs)
                            if ((measuresChanged || bodyCompHistory.isEmpty()) &&
                                (computedSummary.hasAnyMetric || savedProfile.weightKg != null)
                            ) {
                                container.healthRepo.recordBodyCompositionSnapshot(
                                    BodyCompositionSnapshot(
                                        id = java.util.UUID.randomUUID().toString(),
                                        recordedAt = nowMs,
                                        weightKg = savedProfile.weightKg,
                                        waistCm = savedProfile.waistCm,
                                        neckCm = savedProfile.neckCm,
                                        hipCm = savedProfile.hipCm,
                                        wristCm = savedProfile.wristCm,
                                        forearmCm = savedProfile.forearmCm,
                                        bodyFatPercent = computedSummary.bodyFatPercent,
                                        bodyFatMethod = computedSummary.bodyFatMethod?.name.orEmpty(),
                                        leanBodyMassKg = computedSummary.leanBodyMassKg,
                                        fatMassKg = computedSummary.fatMassKg,
                                        ffmi = computedSummary.ffmi,
                                        source = "profile",
                                    ),
                                )
                            }
                            showEditProfileSheet = false
                            openPrecisionOnProfileEdit = false
                            reload()
                            snackbarHostState.showSnackbar(savedMsg)
                        }
                    },
                ) { Text(stringResource(R.string.save_health_entry)) }
            }
        }
    }

    helpHubInitialTab?.let { initialTab ->
        HealthGuideHubSheet(
            initialTab = initialTab,
            initialStep = helpHubStep,
            onDismiss = { helpHubInitialTab = null },
            onEditProfile = { showEditProfileSheet = true },
            onLogRestingHr = {
                obsLabel = "Resting Heart Rate"
                obsUnit = "bpm"
                obsValue = ""
                tab = 1
                showAddSheet = true
            },
            onSelectTopic = { topic ->
                helpHubInitialTab = null
                activeHelpTopic = topic
            },
        )
    }

    activeHelpTopic?.let { topic ->
        MetricHelpSheet(
            topic = topic,
            onDismiss = { activeHelpTopic = null },
            onOpenMeasureTutorial = { step ->
                helpHubStep = step
                helpHubInitialTab = 0
            },
            onAskAssistant = onAskAssistant,
        )
    }

    if (showWearableFormatSheet) {
        ModalBottomSheet(
            onDismissRequest = { showWearableFormatSheet = false },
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
                    text = stringResource(R.string.wearable_format_guide_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
                OpenSanumGroupedCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.wearable_format_guide_formats_title).uppercase(),
                            style = MaterialTheme.typography.labelSmall.eyebrow(),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.wearable_format_guide_formats_body),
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
                            text = stringResource(R.string.wearable_format_guide_metrics_title).uppercase(),
                            style = MaterialTheme.typography.labelSmall.eyebrow(),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.wearable_format_guide_metrics_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.wearable_format_guide_notes_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    onClick = {
                        showWearableFormatSheet = false
                        wearablePicker.launch(arrayOf("*/*"))
                    },
                ) {
                    Icon(Icons.Rounded.Watch, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.import_wearable_data))
                }
            }
        }
    }

    val fabLabel = when (tab) {
        0 -> stringResource(R.string.edit_health_profile)
        1 -> stringResource(R.string.add_observation)
        2 -> stringResource(R.string.add_medication)
        else -> stringResource(R.string.add_memory_note)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            val activeMedsCount = medications.count { it.status == MedicationStatus.ACTIVE }
            val subtitle = if (observations.isNotEmpty() || activeMedsCount > 0) {
                "${observations.size} ${stringResource(R.string.health_records).lowercase()} · $activeMedsCount ${stringResource(R.string.medications_tab).lowercase()}"
            } else {
                null
            }
            OpenSanumEditorialHeader(
                title = stringResource(R.string.nav_health),
                subtitle = subtitle,
                trailing = {
                    IconButton(onClick = { helpHubInitialTab = 1 }) {
                        Icon(
                            imageVector = Icons.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.health_help_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            val fabExpanded = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 40
            ExtendedFloatingActionButton(
                onClick = {
                    if (tab == 0) showEditProfileSheet = true else showAddSheet = true
                },
                expanded = fabExpanded,
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = {
                    Icon(
                        imageVector = if (tab == 0) Icons.Rounded.Edit else Icons.Rounded.Add,
                        contentDescription = null,
                    )
                },
                text = {
                    AnimatedContent(
                        targetState = fabLabel,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "health_fab_lbl",
                    ) { lbl ->
                        Text(lbl)
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            SegmentedPillTabBar(
                labels = listOf(
                    stringResource(R.string.health_tab_profile),
                    stringResource(R.string.health_records),
                    stringResource(R.string.medications_tab),
                    stringResource(R.string.memory_title),
                ),
                selectedIndex = tab,
                onSelect = { tab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (proposals.isNotEmpty()) {
                    item {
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
                                    imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.pending_proposals_banner, proposals.size),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            if (proposals.size > 1) {
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        scope.launch {
                                            container.proposalConfirmationService.confirmAll(proposals)
                                            reload()
                                            snackbarHostState.showSnackbar(savedMsg)
                                        }
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.autocomplete_all, proposals.size),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                    }
                    items(proposals, key = { it.id.value }) { prop ->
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
                            modifier = Modifier.animateItem(),
                            onConfirm = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    container.proposalConfirmationService.confirm(prop)
                                    reload()
                                    snackbarHostState.showSnackbar(savedMsg)
                                }
                            },
                            onReject = {
                                scope.launch {
                                    container.proposalConfirmationService.reject(prop)
                                    reload()
                                }
                            },
                        )
                    }
                }

                when (tab) {
                    0 -> {
                        item {
                            OpenSanumSectionEyebrow(
                                text = stringResource(R.string.my_health_title),
                                trailing = {
                                    TextButton(onClick = { showEditProfileSheet = true }) {
                                        Text(stringResource(R.string.edit_health_profile))
                                    }
                                },
                            )
                        }
                        item {
                            OpenSanumGroupedCard {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OpenSanumChoiceChip(
                                                label = stringResource(R.string.sex_male),
                                                selected = profile.sex == BiologicalSex.MALE,
                                                onClick = {
                                                    scope.launch {
                                                        container.healthRepo.upsertHealthProfile(
                                                            profile.copy(sex = BiologicalSex.MALE, updatedAt = System.currentTimeMillis()),
                                                        )
                                                        reload()
                                                    }
                                                },
                                            )
                                            OpenSanumChoiceChip(
                                                label = stringResource(R.string.sex_female),
                                                selected = profile.sex == BiologicalSex.FEMALE,
                                                onClick = {
                                                    scope.launch {
                                                        container.healthRepo.upsertHealthProfile(
                                                            profile.copy(sex = BiologicalSex.FEMALE, updatedAt = System.currentTimeMillis()),
                                                        )
                                                        reload()
                                                    }
                                                },
                                            )
                                        }
                                        if (profile.bloodType.isNotBlank()) {
                                            StatusPill(text = profile.bloodType, icon = null)
                                        }
                                    }

                                    OpenSanumHairlineDivider(insetStart = 0.dp)

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Min)
                                            .clickable { showEditProfileSheet = true },
                                    ) {
                                        ProfileStatCell(
                                            label = stringResource(R.string.profile_age),
                                            value = profile.ageYears?.toString() ?: "—",
                                            modifier = Modifier.weight(1f),
                                        )
                                        ProfileVerticalHairline()
                                        ProfileStatCell(
                                            label = stringResource(R.string.profile_height),
                                            value = profile.heightCm?.let { "${it.toInt()} cm" } ?: "—",
                                            modifier = Modifier.weight(1f),
                                        )
                                        ProfileVerticalHairline()
                                        ProfileStatCell(
                                            label = stringResource(R.string.profile_weight),
                                            value = profile.weightKg?.let { "${String.format(Locale.US, "%.1f", it)} kg" } ?: "—",
                                            modifier = Modifier.weight(1f),
                                        )
                                    }

                                    val wearableObs = observations.filter { it.source.startsWith("wearable:") }
                                    if (wearableObs.isNotEmpty()) {
                                        val vendorsLabel = wearableObs.map { sourceDisplayLabel(it.source) }.distinct().joinToString(" · ")
                                        val metricCount = wearableObs.map { it.label.lowercase() }.distinct().size
                                        val latestDate = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(wearableObs.maxOf { it.observedAt }))
                                        OpenSanumHairlineDivider(insetStart = 0.dp)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    selectedSourceFilter = "wearable"
                                                    selectedMetricFilter = null
                                                    visibleRecordLimit = 30
                                                    tab = 1
                                                }
                                                .padding(horizontal = 16.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Watch,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(17.dp),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(R.string.wearable_summary_banner, vendorsLabel, wearableObs.size, metricCount),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                                Text(
                                                    text = "${stringResource(R.string.wearable_view_data)} · $latestDate",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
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
                                }
                            }
                        }

                        item {
                            OpenSanumSectionEyebrow(
                                text = stringResource(R.string.body_comp_title),
                                modifier = Modifier.padding(top = 4.dp),
                                trailing = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                helpHubStep = MeasurementStep.WAIST
                                                helpHubInitialTab = 0
                                            },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.HelpOutline,
                                                contentDescription = stringResource(R.string.health_help_cd),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        TextButton(onClick = { showEditProfileSheet = true }) {
                                            Text(stringResource(R.string.body_comp_measure))
                                        }
                                    }
                                },
                            )
                        }
                        item {
                            BodyCompositionCard(
                                profile = profile,
                                observations = observations,
                                history = bodyCompHistory,
                                onEditMeasures = {
                                    openPrecisionOnProfileEdit = false
                                    showEditProfileSheet = true
                                },
                                onOpenPrecisionMeasures = {
                                    openPrecisionOnProfileEdit = true
                                    showEditProfileSheet = true
                                },
                                onSelectPreferredMethod = { pref ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch {
                                        container.healthRepo.upsertHealthProfile(
                                            profile.copy(
                                                preferredBodyFatMethod = pref,
                                                updatedAt = System.currentTimeMillis(),
                                            ),
                                        )
                                        reload()
                                    }
                                },
                                onDeleteSnapshot = { id ->
                                    scope.launch {
                                        container.healthRepo.deleteBodyCompositionSnapshot(id)
                                        reload()
                                    }
                                },
                                onLogSnapshot = { bf ->
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val nowMs = System.currentTimeMillis()
                                        container.healthRepo.addManualObservation(
                                            label = "Body Fat",
                                            rawValue = String.format(Locale.US, "%.1f", bf),
                                            unit = "%",
                                            observedAt = nowMs,
                                        )
                                        val computed = BodyCompositionCalculator.calculate(profile, observations, nowMs)
                                        container.healthRepo.recordBodyCompositionSnapshot(
                                            BodyCompositionSnapshot(
                                                id = java.util.UUID.randomUUID().toString(),
                                                recordedAt = nowMs,
                                                weightKg = profile.weightKg,
                                                waistCm = profile.waistCm,
                                                neckCm = profile.neckCm,
                                                hipCm = profile.hipCm,
                                                wristCm = profile.wristCm,
                                                forearmCm = profile.forearmCm,
                                                bodyFatPercent = computed.bodyFatPercent ?: bf,
                                                bodyFatMethod = computed.bodyFatMethod?.name.orEmpty(),
                                                leanBodyMassKg = computed.leanBodyMassKg,
                                                fatMassKg = computed.fatMassKg,
                                                ffmi = computed.ffmi,
                                                source = "snapshot",
                                            ),
                                        )
                                        reload()
                                        snackbarHostState.showSnackbar(snapshotSavedMsg)
                                    }
                                },
                                onExplainTopic = { activeHelpTopic = it },
                                onAskAssistant = onAskAssistant,
                            )
                        }

                        item {
                            OpenSanumSectionEyebrow(
                                text = stringResource(R.string.cardio_section_title),
                                modifier = Modifier.padding(top = 4.dp),
                                trailing = {
                                    IconButton(
                                        onClick = { helpHubInitialTab = 1 },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.HelpOutline,
                                            contentDescription = stringResource(R.string.health_help_cd),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                },
                            )
                        }
                        item {
                            CardiovascularDashboardCard(
                                profile = profile,
                                observations = observations,
                                onImportWearable = { wearablePicker.launch(arrayOf("*/*")) },
                                onEditProfile = { showEditProfileSheet = true },
                                onLogRestingHr = {
                                    obsLabel = "Resting Heart Rate"
                                    obsUnit = "bpm"
                                    obsValue = ""
                                    tab = 1
                                    showAddSheet = true
                                },
                                onOpenMetricChart = { targetLabel ->
                                    selectedSourceFilter = "all"
                                    selectedMetricFilter = null
                                    visibleRecordLimit = 30
                                    if (targetLabel != null) {
                                        val match = observations.firstOrNull {
                                            it.numericValue != null && it.label.equals(targetLabel, ignoreCase = true)
                                        }
                                        if (match != null) {
                                            selectedChartLabel = match.label
                                        }
                                    }
                                    tab = 1
                                },
                                onExplainTopic = { activeHelpTopic = it },
                                onAskAssistant = onAskAssistant,
                            )
                        }

                        item {
                            OpenSanumSectionEyebrow(
                                text = stringResource(R.string.body_map_title),
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        item {
                            val symptomsMap = remember(bodySymptoms) { bodySymptoms.associateBy { it.region } }
                            OpenSanumGroupedCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.body_map_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    AnatomicalBodyMap(
                                        sex = profile.sex,
                                        symptoms = symptomsMap,
                                        selectedRegion = activeBodyRegion,
                                        onSelectRegion = { activeBodyRegion = it },
                                    )
                                }
                                if (bodySymptoms.isNotEmpty()) {
                                    bodySymptoms.forEach { entry ->
                                        OpenSanumHairlineDivider(insetStart = 16.dp)
                                        val sevColor = when {
                                            entry.severity >= 7 -> MaterialTheme.colorScheme.error
                                            entry.severity >= 4 -> MaterialTheme.colorScheme.tertiary
                                            else -> OpenSanumTheme.colors.warning
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { activeBodyRegion = entry.region }
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    text = bodyRegionLabel(entry.region),
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                if (entry.note.isNotBlank()) {
                                                    Text(
                                                        text = entry.note,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                            StatusPill(
                                                text = "${entry.severity}/10",
                                                icon = null,
                                                tint = sevColor,
                                                showDot = true,
                                            )
                                            IconButton(
                                                onClick = {
                                                    scope.launch {
                                                        container.healthRepo.deleteBodySymptom(entry.region)
                                                        reload()
                                                    }
                                                },
                                                modifier = Modifier.size(28.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = stringResource(R.string.body_map_clear),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            OpenSanumSectionEyebrow(
                                text = stringResource(R.string.medical_history_title),
                                modifier = Modifier.padding(top = 4.dp),
                                trailing = {
                                    TextButton(onClick = { showEditProfileSheet = true }) {
                                        Text(stringResource(R.string.edit))
                                    }
                                },
                            )
                        }
                        item {
                            OpenSanumGroupedCard {
                                MedicalHistoryRow(
                                    label = stringResource(R.string.medical_history_allergies),
                                    value = profile.allergiesSummary,
                                    onClick = { showEditProfileSheet = true },
                                )
                                OpenSanumHairlineDivider(insetStart = 16.dp)
                                MedicalHistoryRow(
                                    label = stringResource(R.string.medical_history_conditions),
                                    value = profile.conditionsSummary,
                                    onClick = { showEditProfileSheet = true },
                                )
                                OpenSanumHairlineDivider(insetStart = 16.dp)
                                MedicalHistoryRow(
                                    label = stringResource(R.string.medical_history_surgeries),
                                    value = profile.surgeriesHistory,
                                    onClick = { showEditProfileSheet = true },
                                )
                                OpenSanumHairlineDivider(insetStart = 16.dp)
                                MedicalHistoryRow(
                                    label = stringResource(R.string.medical_history_family),
                                    value = profile.familyHistory,
                                    onClick = { showEditProfileSheet = true },
                                )
                            }
                        }
                    }

                    1 -> {
                        val sourceFilteredObservations = observations.filter { matchesSourceFilter(it.source, selectedSourceFilter) }

                        // Oura-style Hero Trend Spotlight first when a series has 2+ numeric readings
                        selectedChartLabel?.let { lbl ->
                            val fullSeries = sourceFilteredObservations
                                .filter { it.label.equals(lbl, ignoreCase = true) && it.numericValue != null }
                                .ifEmpty {
                                    observations.filter { it.label.equals(lbl, ignoreCase = true) && it.numericValue != null }
                                }
                            if (fullSeries.size >= 2) {
                                val latestTs = fullSeries.maxOf { it.observedAt }
                                val rangedSeries = selectedTimeRangeDays?.let { days ->
                                    val cutoff = latestTs - days.toLong() * 86_400_000L
                                    fullSeries.filter { it.observedAt >= cutoff }
                                } ?: fullSeries
                                val chartSeries = if (rangedSeries.size >= 2) rangedSeries else fullSeries

                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            listOf(
                                                7 to R.string.health_range_7d,
                                                30 to R.string.health_range_30d,
                                                90 to R.string.health_range_90d,
                                                null to R.string.health_range_all,
                                            ).forEach { (days, labelRes) ->
                                                OpenSanumChoiceChip(
                                                    label = stringResource(labelRes),
                                                    selected = selectedTimeRangeDays == days,
                                                    onClick = { selectedTimeRangeDays = days },
                                                )
                                            }
                                        }
                                        HealthTrendChart(label = lbl, observations = chartSeries)
                                    }
                                }
                            }
                        }

                        val latestByLabel = sourceFilteredObservations
                            .groupBy { it.label.lowercase() }
                            .values
                            .mapNotNull { group -> group.maxByOrNull { it.observedAt } }
                            .sortedByDescending { it.observedAt }

                        if (latestByLabel.isNotEmpty()) {
                            items(latestByLabel.chunked(2)) { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    pair.forEach { obs ->
                                        val (icon, accent) = metricVisuals(obs.label)
                                        val sparkline = sourceFilteredObservations
                                            .filter { it.label.equals(obs.label, ignoreCase = true) }
                                            .sortedBy { it.observedAt }
                                            .mapNotNull { it.numericValue?.toFloat() }
                                            .takeLast(12)
                                        MetricBentoCard(
                                            label = obs.label,
                                            value = obs.rawValue,
                                            unit = obs.unit,
                                            subtitle = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(obs.observedAt)),
                                            icon = icon,
                                            accentColor = accent,
                                            selected = selectedChartLabel.equals(obs.label, ignoreCase = true),
                                            onClick = {
                                                selectedChartLabel = obs.label
                                                selectedMetricFilter = if (selectedMetricFilter.equals(obs.label, ignoreCase = true)) null else obs.label
                                                visibleRecordLimit = 30
                                            },
                                            sparkline = sparkline,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        if (healthAvailable) {
                            item {
                                OpenSanumGroupedCard {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MonitorHeart,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(stringResource(R.string.health_connect_title), style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    text = stringResource(R.string.health_connect_subtitle),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        if (hcGrantedCount > 0) {
                                            Text(
                                                text = stringResource(
                                                    R.string.health_connect_granted_count,
                                                    hcGrantedCount,
                                                    HealthConnectImporter.Metric.entries.size,
                                                ),
                                                style = MaterialTheme.typography.labelSmall.mono(),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        if (hcBusy) {
                                            LinearProgressIndicator(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(CircleShape),
                                            )
                                        }
                                        FilledTonalButton(
                                            enabled = !hcBusy,
                                            shape = CircleShape,
                                            onClick = {
                                                if (hcGrantedCount == HealthConnectImporter.Metric.entries.size) {
                                                    scope.launch {
                                                        hcBusy = true
                                                        val synced = runCatching { container.healthConnectImporter.syncAllGranted(force = true) }.getOrDefault(0)
                                                        reload()
                                                        snackbarHostState.showSnackbar(
                                                            context.getString(R.string.health_connect_synced_summary, synced),
                                                        )
                                                        hcBusy = false
                                                    }
                                                } else {
                                                    healthPermissions.launch(container.healthConnectImporter.allPermissions)
                                                }
                                            },
                                        ) {
                                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(stringResource(R.string.health_connect_sync_all), style = MaterialTheme.typography.labelMedium)
                                        }
                                        if (observations.any { it.source.startsWith("health-connect:") }) {
                                            TextButton(
                                                onClick = {
                                                    scope.launch {
                                                        container.healthConnectImporter.removeImportedRecords()
                                                        reload()
                                                    }
                                                },
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.remove_health_connect_copies),
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            val wearableObs = observations.filter { it.source.startsWith("wearable:") }
                            val wearableAskPrompt = stringResource(R.string.wearable_ask_ai_prompt)
                            OpenSanumGroupedCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Watch,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(stringResource(R.string.wearables_import_title), style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = stringResource(R.string.wearables_import_subtitle),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        IconButton(
                                            onClick = { showWearableFormatSheet = true },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Info,
                                                contentDescription = stringResource(R.string.wearable_info_cd),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    if (wearableObs.isNotEmpty()) {
                                        val vendorsLabel = wearableObs.map { sourceDisplayLabel(it.source) }.distinct().joinToString(" · ")
                                        val metricCount = wearableObs.map { it.label.lowercase() }.distinct().size
                                        val minDate = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(wearableObs.minOf { it.observedAt }))
                                        val maxDate = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(wearableObs.maxOf { it.observedAt }))
                                        Text(
                                            text = "${stringResource(R.string.wearable_summary_banner, vendorsLabel, wearableObs.size, metricCount)} · $minDate – $maxDate",
                                            style = MaterialTheme.typography.labelSmall.mono(),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    if (wearableBusy) {
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(CircleShape),
                                        )
                                    }
                                    if (linkedFolderLabel != null) {
                                        val syncTimeStr = if (lastFolderSyncAt > 0L) {
                                            " · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(lastFolderSyncAt))}"
                                        } else {
                                            ""
                                        }
                                        Text(
                                            text = "${stringResource(R.string.wearable_folder_linked, linkedFolderLabel!!)}$syncTimeStr",
                                            style = MaterialTheme.typography.labelSmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        Text(
                                            text = stringResource(R.string.wearable_link_folder_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (linkedFolderLabel != null) {
                                            FilledTonalButton(
                                                enabled = !wearableBusy,
                                                shape = CircleShape,
                                                onClick = {
                                                    scope.launch {
                                                        wearableBusy = true
                                                        runCatching { container.wearableDataImporter.syncLinkedFolder(force = true) }
                                                            .onSuccess { res ->
                                                                lastFolderSyncAt = container.wearableDataImporter.lastSyncedAt()
                                                                reload()
                                                                val msg = when {
                                                                    res.importedCount > 0 -> context.getString(
                                                                        R.string.wearable_imported_summary,
                                                                        res.importedCount,
                                                                        res.vendorName,
                                                                    )
                                                                    res.fileName != null -> context.getString(
                                                                        R.string.wearable_sync_up_to_date,
                                                                        res.fileName,
                                                                    )
                                                                    else -> context.getString(R.string.wearable_sync_empty)
                                                                }
                                                                snackbarHostState.showSnackbar(msg)
                                                            }
                                                            .onFailure { err ->
                                                                snackbarHostState.showSnackbar(err.localizedMessage?.take(120) ?: importErrorMsg)
                                                            }
                                                        wearableBusy = false
                                                    }
                                                },
                                            ) {
                                                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(stringResource(R.string.wearable_sync_now), style = MaterialTheme.typography.labelMedium)
                                            }
                                            OutlinedButton(
                                                enabled = !wearableBusy,
                                                shape = CircleShape,
                                                onClick = {
                                                    container.wearableDataImporter.unlinkBackupFolder()
                                                    linkedFolderLabel = null
                                                    lastFolderSyncAt = 0L
                                                },
                                            ) {
                                                Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(stringResource(R.string.wearable_unlink_folder), style = MaterialTheme.typography.labelMedium)
                                            }
                                        } else {
                                            FilledTonalButton(
                                                enabled = !wearableBusy,
                                                shape = CircleShape,
                                                onClick = { folderPicker.launch(null) },
                                            ) {
                                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(stringResource(R.string.wearable_link_folder), style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        OutlinedButton(
                                            enabled = !wearableBusy,
                                            shape = CircleShape,
                                            onClick = { wearablePicker.launch(arrayOf("*/*")) },
                                        ) {
                                            Text(stringResource(R.string.import_wearable_data), style = MaterialTheme.typography.labelMedium)
                                        }
                                        if (wearableObs.isNotEmpty()) {
                                            OutlinedButton(
                                                shape = CircleShape,
                                                onClick = { onAskAssistant(wearableAskPrompt) },
                                            ) {
                                                Icon(Icons.Rounded.Biotech, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(stringResource(R.string.wearable_ask_ai), style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                    if (wearableObs.isNotEmpty()) {
                                        TextButton(
                                            enabled = !wearableBusy,
                                            onClick = {
                                                scope.launch {
                                                    container.wearableDataImporter.removeWearableImports()
                                                    reload()
                                                }
                                            },
                                        ) {
                                            Text(
                                                text = stringResource(R.string.remove_wearable_imports),
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (observations.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    title = stringResource(R.string.health_empty_title),
                                    subtitle = stringResource(R.string.health_empty_subtitle),
                                    icon = Icons.Rounded.FavoriteBorder,
                                    actionLabel = stringResource(R.string.add_observation),
                                    onAction = { showAddSheet = true },
                                )
                            }
                        } else {
                            val availableSources = buildList {
                                add("all" to context.getString(R.string.health_filter_all_sources))
                                if (observations.any { it.source.startsWith("wearable:") }) {
                                    add("wearable" to context.getString(R.string.health_filter_wearables))
                                }
                                if (observations.any { it.source.startsWith("health-connect:") }) {
                                    add("health_connect" to context.getString(R.string.source_health_connect))
                                }
                                if (observations.any { it.source.equals("manual", ignoreCase = true) }) {
                                    add("manual" to context.getString(R.string.source_manual))
                                }
                                if (observations.any { !it.source.startsWith("wearable:") && !it.source.startsWith("health-connect:") && !it.source.equals("manual", ignoreCase = true) }) {
                                    add("ocr" to context.getString(R.string.source_ocr))
                                }
                            }
                            val metricOptions = sourceFilteredObservations
                                .map { it.label }
                                .distinctBy { it.lowercase() }
                                .sorted()
                            val filteredObservations = sourceFilteredObservations.filter { obs ->
                                selectedMetricFilter == null || obs.label.equals(selectedMetricFilter, ignoreCase = true)
                            }
                            val displayedObservations = filteredObservations.take(visibleRecordLimit)

                            item {
                                OpenSanumSectionEyebrow(
                                    text = "${stringResource(R.string.health_records)} (${filteredObservations.size})",
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            if (availableSources.size > 2 || metricOptions.size > 1) {
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (availableSources.size > 2) {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                items(availableSources) { (key, label) ->
                                                    OpenSanumChoiceChip(
                                                        label = label,
                                                        selected = selectedSourceFilter == key,
                                                        onClick = {
                                                            selectedSourceFilter = key
                                                            visibleRecordLimit = 30
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                        if (metricOptions.size > 1) {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                item {
                                                    OpenSanumChoiceChip(
                                                        label = stringResource(R.string.health_filter_all_metrics),
                                                        selected = selectedMetricFilter == null,
                                                        onClick = {
                                                            selectedMetricFilter = null
                                                            visibleRecordLimit = 30
                                                        },
                                                    )
                                                }
                                                items(metricOptions) { metricLbl ->
                                                    OpenSanumChoiceChip(
                                                        label = metricLbl,
                                                        selected = selectedMetricFilter.equals(metricLbl, ignoreCase = true),
                                                        onClick = {
                                                            selectedMetricFilter = if (selectedMetricFilter.equals(metricLbl, ignoreCase = true)) null else metricLbl
                                                            selectedChartLabel = metricLbl
                                                            visibleRecordLimit = 30
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            itemsIndexed(displayedObservations, key = { _, obs -> obs.id.value }) { _, obs ->
                                val (icon, accent) = metricVisuals(obs.label)
                                val sourceText = when {
                                    obs.source.startsWith("wearable:") -> sourceDisplayLabel(obs.source)
                                    obs.source.startsWith("health-connect:") -> stringResource(R.string.source_health_connect)
                                    obs.source.equals("manual", ignoreCase = true) -> stringResource(R.string.source_manual)
                                    else -> stringResource(R.string.source_ocr)
                                }
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (obs.numericValue != null) {
                                                selectedChartLabel = obs.label
                                            }
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Text(
                                                    text = obs.label,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (obs.verificationStatus == VerificationStatus.CONFIRMED) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Verified,
                                                        contentDescription = null,
                                                        tint = OpenSanumTheme.colors.success,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "$sourceText · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(obs.observedAt))}",
                                                style = MaterialTheme.typography.labelSmall.mono(),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = obs.rawValue,
                                                style = MaterialTheme.typography.titleMedium.mono(),
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            if (obs.unit.isNotBlank()) {
                                                Text(
                                                    text = obs.unit,
                                                    style = MaterialTheme.typography.labelSmall.mono(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    container.healthRepo.deleteObservation(obs.id)
                                                    reload()
                                                }
                                            },
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.delete),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(17.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            if (filteredObservations.size > visibleRecordLimit) {
                                item {
                                    OutlinedButton(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = CircleShape,
                                        onClick = { visibleRecordLimit += 50 },
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.health_show_more_records,
                                                filteredObservations.size - visibleRecordLimit,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        if (medications.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    title = stringResource(R.string.medications_empty_title),
                                    subtitle = stringResource(R.string.medications_empty_subtitle),
                                    icon = Icons.Rounded.Medication,
                                    actionLabel = stringResource(R.string.add_medication),
                                    onAction = { showAddSheet = true },
                                )
                            }
                        } else {
                            item {
                                OpenSanumGroupedCard {
                                    medications.forEachIndexed { idx, med ->
                                        val (statusText, statusColor) = when (med.status) {
                                            MedicationStatus.ACTIVE -> stringResource(R.string.status_active) to OpenSanumTheme.colors.success
                                            MedicationStatus.PAUSED -> stringResource(R.string.status_paused) to OpenSanumTheme.colors.warning
                                            MedicationStatus.STOPPED -> stringResource(R.string.status_stopped) to MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 13.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Medication,
                                                contentDescription = null,
                                                tint = OpenSanumTheme.colors.imageAccent,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    text = med.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                )
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    StatusPill(
                                                        text = statusText,
                                                        icon = null,
                                                        tint = statusColor,
                                                        showDot = true,
                                                    )
                                                    if (med.dosage.isNotBlank()) {
                                                        Text(
                                                            text = med.dosage,
                                                            style = MaterialTheme.typography.labelSmall.mono(),
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                            IconButton(
                                                onClick = {
                                                    scope.launch {
                                                        container.healthRepo.deleteMedication(med.id)
                                                        reload()
                                                    }
                                                },
                                                modifier = Modifier.size(32.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = stringResource(R.string.delete),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                        if (idx < medications.lastIndex) {
                                            OpenSanumHairlineDivider(insetStart = 48.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        item {
                            OpenSanumGroupedCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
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
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Psychology,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Column {
                                                Text(stringResource(R.string.memory_title), style = MaterialTheme.typography.titleMedium)
                                                Text(
                                                    text = stringResource(R.string.memory_subtitle),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Switch(
                                            checked = memoryOptIn,
                                            onCheckedChange = {
                                                memoryOptIn = it
                                                container.preferences.memoryOptIn = it
                                            },
                                        )
                                    }
                                    if (memoryItems.isNotEmpty()) {
                                        TextButton(onClick = {
                                            scope.launch {
                                                container.healthRepo.purgeAllMemory()
                                                reload()
                                            }
                                        }) {
                                            Text(stringResource(R.string.purge_memory), color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }

                        if (memoryItems.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    title = stringResource(R.string.memory_empty_title),
                                    subtitle = stringResource(R.string.memory_empty_subtitle),
                                    icon = Icons.Rounded.Psychology,
                                    actionLabel = stringResource(R.string.add_memory_note),
                                    onAction = { showAddSheet = true },
                                )
                            }
                        } else {
                            item {
                                OpenSanumGroupedCard {
                                    memoryItems.forEachIndexed { idx, item ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 13.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    text = item.category.uppercase(),
                                                    style = MaterialTheme.typography.labelSmall.eyebrow(),
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                                Text(
                                                    text = item.content,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    scope.launch {
                                                        container.healthRepo.deleteMemoryItem(item.id)
                                                        reload()
                                                    }
                                                },
                                                modifier = Modifier.size(32.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = stringResource(R.string.delete),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                        if (idx < memoryItems.lastIndex) {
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
    }
}

@Composable
private fun ProfileStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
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
private fun ProfileVerticalHairline() {
    Box(
        modifier = Modifier
            .width(0.5.dp)
            .fillMaxHeight()
            .background(OpenSanumTheme.colors.subtleBorder),
    )
}

@Composable
private fun MedicalHistoryRow(
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.eyebrow(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value.ifBlank { stringResource(R.string.not_recorded) },
            style = MaterialTheme.typography.bodyMedium,
            color = if (value.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun bodyRegionLabel(region: BodyRegion): String = when (region) {
    BodyRegion.HEAD -> stringResource(R.string.body_region_head)
    BodyRegion.NECK -> stringResource(R.string.body_region_neck)
    BodyRegion.CHEST -> stringResource(R.string.body_region_chest)
    BodyRegion.LEFT_SHOULDER -> stringResource(R.string.body_region_left_shoulder)
    BodyRegion.RIGHT_SHOULDER -> stringResource(R.string.body_region_right_shoulder)
    BodyRegion.LEFT_ARM -> stringResource(R.string.body_region_left_arm)
    BodyRegion.RIGHT_ARM -> stringResource(R.string.body_region_right_arm)
    BodyRegion.ABDOMEN -> stringResource(R.string.body_region_abdomen)
    BodyRegion.LOWER_BACK -> stringResource(R.string.body_region_lower_back)
    BodyRegion.PELVIS -> stringResource(R.string.body_region_pelvis)
    BodyRegion.LEFT_KNEE -> stringResource(R.string.body_region_left_knee)
    BodyRegion.RIGHT_KNEE -> stringResource(R.string.body_region_right_knee)
    BodyRegion.LEFT_FOOT -> stringResource(R.string.body_region_left_foot)
    BodyRegion.RIGHT_FOOT -> stringResource(R.string.body_region_right_foot)
}

@Composable
private fun metricVisuals(label: String): Pair<ImageVector, Color> {
    val lower = label.lowercase()
    return when {
        "hrv" in lower || "rmssd" in lower ->
            Icons.Rounded.MonitorHeart to MaterialTheme.colorScheme.primary
        "recovery" in lower ->
            Icons.Rounded.Bolt to OpenSanumTheme.colors.success
        "strain" in lower || "energy" in lower || "calor" in lower ->
            Icons.Rounded.LocalFireDepartment to MaterialTheme.colorScheme.tertiary
        "spo2" in lower || "oxygen" in lower || "respirat" in lower ->
            Icons.Rounded.Air to OpenSanumTheme.colors.imageAccent
        "heart" in lower || "pulse" in lower || "bpm" in lower ->
            Icons.Rounded.Favorite to MaterialTheme.colorScheme.tertiary
        "weight" in lower || "pes" in lower || "peso" in lower ->
            Icons.Rounded.MonitorWeight to MaterialTheme.colorScheme.primary
        "fat" in lower || "greix" in lower || "grasa" in lower || "waist" in lower ||
            "cintura" in lower || "neck" in lower || "coll" in lower || "hip" in lower || "maluc" in lower ->
            Icons.Rounded.Straighten to MaterialTheme.colorScheme.primary
        "step" in lower || "pass" in lower || "paso" in lower ->
            Icons.AutoMirrored.Rounded.DirectionsWalk to OpenSanumTheme.colors.success
        "sleep" in lower || "son" in lower || "sueñ" in lower ->
            Icons.Rounded.Bedtime to OpenSanumTheme.colors.imageAccent
        "temp" in lower ->
            Icons.Rounded.Thermostat to OpenSanumTheme.colors.warning
        "pressure" in lower || "pressi" in lower || "presi" in lower || "glucose" in lower || "gluc" in lower || "hemoglobin" in lower ->
            Icons.Rounded.Bloodtype to OpenSanumTheme.colors.pdfAccent
        else ->
            Icons.Rounded.Analytics to MaterialTheme.colorScheme.primary
    }
}

private fun sourceDisplayLabel(source: String): String = when {
    source == "wearable:whoop" -> "Whoop"
    source == "wearable:openstrap" -> "OpenStrap"
    source == "wearable:noop" -> "Noop"
    source.startsWith("wearable:") -> "Wearable"
    else -> source
}

private fun matchesSourceFilter(source: String, filter: String): Boolean = when (filter) {
    "wearable" -> source.startsWith("wearable:")
    "health_connect" -> source.startsWith("health-connect:")
    "manual" -> source.equals("manual", ignoreCase = true)
    "ocr" -> !source.startsWith("wearable:") && !source.startsWith("health-connect:") && !source.equals("manual", ignoreCase = true)
    else -> true
}
