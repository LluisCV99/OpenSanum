package org.opensanum.app.infrastructure.backup

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.opensanum.app.BuildConfig
import org.opensanum.app.infrastructure.documents.AndroidDocumentStorage
import org.opensanum.app.infrastructure.inference.AndroidModelRepository
import org.opensanum.app.infrastructure.persistence.OpenSanumDatabase
import org.opensanum.app.infrastructure.persistence.SqlAnatomyRepository
import org.opensanum.app.infrastructure.persistence.SqlConversationRepository
import org.opensanum.app.infrastructure.persistence.SqlDocumentRepository
import org.opensanum.app.infrastructure.persistence.SqlHealthRepository
import org.opensanum.application.backup.BackupMergeEngine
import org.opensanum.application.backup.MergeableRecord
import org.opensanum.domain.anatomy.ClassificationSource
import org.opensanum.domain.anatomy.ClassificationStatus
import org.opensanum.domain.anatomy.ClinicalConditionKind
import org.opensanum.domain.anatomy.ClinicalDocumentType
import org.opensanum.domain.anatomy.ClinicalEpisode
import org.opensanum.domain.anatomy.ClinicalEpisodeStatus
import org.opensanum.domain.anatomy.ClinicalSeverity
import org.opensanum.domain.anatomy.DocumentAnatomyLink
import org.opensanum.domain.anatomy.DocumentClinicalMetadata
import org.opensanum.domain.anatomy.DocumentEpisodeLink
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.backup.BackupScope
import org.opensanum.domain.backup.RestoreMode
import org.opensanum.domain.backup.RestorePreviewSummary
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.AnatomyLinkId
import org.opensanum.domain.common.ConversationId
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.EpisodeId
import org.opensanum.domain.common.MedicationId
import org.opensanum.domain.common.MemoryId
import org.opensanum.domain.common.MessageId
import org.opensanum.domain.common.ObservationId
import org.opensanum.domain.conversation.ChatMessage
import org.opensanum.domain.conversation.Conversation
import org.opensanum.domain.conversation.GenerationAttempt
import org.opensanum.domain.conversation.MessageRole
import org.opensanum.domain.documents.DocumentOcrStatus
import org.opensanum.domain.documents.HealthDocument
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.MedicationRecord
import org.opensanum.domain.health.MedicationStatus
import org.opensanum.domain.health.MemoryItem
import org.opensanum.domain.health.VerificationStatus
import org.opensanum.domain.inference.AttemptStatus
import org.opensanum.domain.safety.RiskLevel

internal class ZipBackupService(
    private val context: Context,
    private val dbHelper: OpenSanumDatabase,
    private val convRepo: SqlConversationRepository,
    private val docRepo: SqlDocumentRepository,
    private val docStorage: AndroidDocumentStorage,
    private val healthRepo: SqlHealthRepository,
    private val anatomyRepo: SqlAnatomyRepository,
    private val onBeforeCommit: () -> Unit = {},
) {
    private val journalFile = AtomicFile(File(context.noBackupFilesDir, "restore-journal.json"))
    private val writeLock = Mutex()

    internal class StagedRestore(
        val directory: File,
        val summary: RestorePreviewSummary,
        val conversations: List<Conversation>,
        val messages: List<ChatMessage>,
        val documents: List<StagedDoc>,
        val observations: List<HealthObservation>,
        val medications: List<MedicationRecord>,
        val memoryItems: List<MemoryItem>,
        val documentMetadata: List<DocumentClinicalMetadata> = emptyList(),
        val anatomyLinks: List<DocumentAnatomyLink> = emptyList(),
        val episodes: List<ClinicalEpisode> = emptyList(),
        val episodeLinks: List<DocumentEpisodeLink> = emptyList(),
    )

    internal data class StagedDoc(
        val file: File,
        val doc: HealthDocument,
        val sha256: String,
    )

    suspend fun estimateSizeBytes(scopes: Set<BackupScope>): Long = withContext(Dispatchers.IO) {
        var bytes = 8192L
        if (BackupScope.DOCUMENTS in scopes) {
            bytes += docRepo.listDocuments().sumOf { it.sizeBytes }
        }
        if (BackupScope.CONVERSATIONS in scopes) {
            bytes += convRepo.listConversations().size * 2048L
        }
        if (BackupScope.HEALTH in scopes) {
            bytes += healthRepo.listObservations().size * 256L
        }
        bytes
    }

    suspend fun exportToUri(destination: Uri, scopes: Set<BackupScope>) = withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(destination, "wt")
            ?: throw IOException("Backup destination unavailable")
        output.use { exportToStream(it, scopes) }
    }

    suspend fun exportToStream(output: OutputStream, scopes: Set<BackupScope>) = withContext(Dispatchers.IO) {
        val conversations = if (BackupScope.CONVERSATIONS in scopes) convRepo.listConversations() else emptyList()
        val messages = if (BackupScope.CONVERSATIONS in scopes) {
            conversations.flatMap { convRepo.getMessages(it.id) }
        } else {
            emptyList()
        }
        val docs = if (BackupScope.DOCUMENTS in scopes) docRepo.listDocuments() else emptyList()
        val observations = if (BackupScope.HEALTH in scopes) healthRepo.listObservations() else emptyList()
        val medications = if (BackupScope.HEALTH in scopes) healthRepo.listMedications() else emptyList()
        val memoryItems = if (BackupScope.MEMORY in scopes) healthRepo.listMemoryItems(onlyEnabled = false) else emptyList()
        val auditEntries = if (BackupScope.AUDIT in scopes) healthRepo.listRecentAudit(200) else emptyList()

        val manifestEntries = JSONArray()
        val checksums = StringBuilder()

        ZipOutputStream(output).use { zip ->
            val buffer = ByteArray(64 * 1024)

            fun writeEntry(path: String, source: InputStream, mime: String? = null) {
                val digest = MessageDigest.getInstance("SHA-256")
                var size = 0L
                source.use { input ->
                    zip.putNextEntry(ZipEntry(path))
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        zip.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        size += count
                    }
                    zip.closeEntry()
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                checksums.appendLine("$hash  $path")
                manifestEntries.put(
                    JSONObject()
                        .put("path", path)
                        .put("size", size)
                        .put("sha256", hash)
                        .put("mime", mime),
                )
            }

            fun writeText(path: String, text: String, mime: String = "application/json") {
                writeEntry(path, ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)), mime)
            }

            if (BackupScope.CONVERSATIONS in scopes) {
                val convIndex = JSONArray().apply {
                    conversations.forEach { c ->
                        put(
                            JSONObject()
                                .put("id", c.id.value)
                                .put("title", c.title)
                                .put("memoryEnabled", c.memoryEnabled)
                                .put("activeLeafMessageId", c.activeLeafMessageId?.value)
                                .put("createdAt", c.createdAt)
                                .put("updatedAt", c.updatedAt),
                        )
                    }
                }
                writeText("conversations/index.json", convIndex.toString())

                val msgLines = messages.joinToString("\n") { m ->
                    JSONObject()
                        .put("id", m.id.value)
                        .put("conversationId", m.conversationId.value)
                        .put("parentMessageId", m.parentMessageId?.value)
                        .put("role", m.role.name)
                        .put("text", m.text)
                        .put("status", m.status.name)
                        .put("riskLevel", m.riskLevel.name)
                        .put("createdAt", m.createdAt)
                        .toString()
                }
                writeText("conversations/messages.jsonl", msgLines, "application/x-ndjson")
            }

            if (BackupScope.DOCUMENTS in scopes) {
                val docIndex = JSONArray().apply {
                    docs.forEach { d ->
                        put(
                            JSONObject()
                                .put("id", d.id.value)
                                .put("displayName", d.displayName)
                                .put("mime", d.mime)
                                .put("sizeBytes", d.sizeBytes)
                                .put("sha256", d.sha256)
                                .put("pageCount", d.pageCount)
                                .put("ocrStatus", d.ocrStatus.name)
                                .put("tags", JSONArray(d.tags))
                                .put("createdAt", d.createdAt),
                        )
                    }
                }
                writeText("documents/index.json", docIndex.toString())
                for (doc in docs) {
                    val ext = AndroidDocumentStorage.extensionForMime(doc.mime)
                    if (docStorage.originalFile(doc).exists()) {
                        writeEntry("documents/originals/${doc.id.value}.$ext", docStorage.openOriginal(doc), doc.mime)
                    }
                }

                val anatomyLinks = anatomyRepo.listAnatomyLinks()
                val episodes = anatomyRepo.listEpisodes(includeArchived = true)
                val episodeLinks = anatomyRepo.listEpisodeLinks()
                val classificationsJson = JSONObject()
                    .put(
                        "documentMetadata",
                        JSONArray().apply {
                            docs.forEach { d ->
                                put(
                                    JSONObject()
                                        .put("documentId", d.id.value)
                                        .put("clinicalTitle", d.clinicalTitle)
                                        .put("documentType", d.documentType.name)
                                        .put("studyDateMillis", d.studyDateMillis)
                                        .put("aiSummary", d.aiSummary)
                                        .put("aiSummaryUpdatedAt", d.aiSummaryUpdatedAt)
                                        .put("classificationStatus", d.classificationStatus.name)
                                        .put("classificationConfidence", d.classificationConfidence?.toDouble())
                                        .put("classificationSource", d.classificationSource.name)
                                        .put("userLockedFields", JSONArray(d.userLockedFields.toList())),
                                )
                            }
                        },
                    )
                    .put(
                        "anatomyLinks",
                        JSONArray().apply {
                            anatomyLinks.forEach { l ->
                                put(
                                    JSONObject()
                                        .put("id", l.id.value)
                                        .put("documentId", l.documentId.value)
                                        .put("nodeId", l.nodeId.value)
                                        .put("laterality", l.laterality.name)
                                        .put("isPrimary", l.isPrimary)
                                        .put("source", l.source.name)
                                        .put("confidence", l.confidence.toDouble())
                                        .put("userConfirmed", l.userConfirmed)
                                        .put("createdAt", l.createdAt),
                                )
                            }
                        },
                    )
                    .put(
                        "episodes",
                        JSONArray().apply {
                            episodes.forEach { e ->
                                put(
                                    JSONObject()
                                        .put("id", e.id.value)
                                        .put("title", e.title)
                                        .put("pathologyLabel", e.pathologyLabel)
                                        .put("conditionKind", e.conditionKind.name)
                                        .put("severity", e.severity.name)
                                        .put("status", e.status.name)
                                        .put("primaryNodeId", e.primaryNodeId.value)
                                        .put("laterality", e.laterality.name)
                                        .put("onsetDateMillis", e.onsetDateMillis)
                                        .put("resolvedDateMillis", e.resolvedDateMillis)
                                        .put("userNotes", e.userNotes)
                                        .put("aiSummary", e.aiSummary)
                                        .put("aiSummaryUpdatedAt", e.aiSummaryUpdatedAt)
                                        .put("createdAt", e.createdAt)
                                        .put("updatedAt", e.updatedAt),
                                )
                            }
                        },
                    )
                    .put(
                        "episodeLinks",
                        JSONArray().apply {
                            episodeLinks.forEach { el ->
                                put(
                                    JSONObject()
                                        .put("documentId", el.documentId.value)
                                        .put("episodeId", el.episodeId.value)
                                        .put("source", el.source.name)
                                        .put("confidence", el.confidence.toDouble())
                                        .put("userConfirmed", el.userConfirmed)
                                        .put("createdAt", el.createdAt),
                                )
                            }
                        },
                    )
                writeText("documents/classifications.json", classificationsJson.toString())
            }

            if (BackupScope.HEALTH in scopes) {
                val obsLines = observations.joinToString("\n") { o ->
                    JSONObject()
                        .put("id", o.id.value)
                        .put("code", o.code)
                        .put("label", o.label)
                        .put("rawValue", o.rawValue)
                        .put("numericValue", o.numericValue?.toPlainString())
                        .put("unit", o.unit)
                        .put("referenceRange", o.referenceRange)
                        .put("source", o.source)
                        .put("verificationStatus", o.verificationStatus.name)
                        .put("observedAt", o.observedAt)
                        .toString()
                }
                writeText("health/observations.jsonl", obsLines, "application/x-ndjson")

                val csv = buildString {
                    appendLine("id,label,value,unit,reference_range,source,verification,observed_at")
                    observations.forEach { o ->
                        appendLine("\"${o.id.value}\",\"${o.label.replace("\"", "\"\"")}\",\"${o.rawValue.replace("\"", "\"\"")}\",\"${o.unit}\",\"${o.referenceRange}\",\"${o.source}\",\"${o.verificationStatus.name}\",${o.observedAt}")
                    }
                }
                writeText("health/observations.csv", csv, "text/csv")

                val medLines = medications.joinToString("\n") { m ->
                    JSONObject()
                        .put("id", m.id.value)
                        .put("name", m.name)
                        .put("dosage", m.dosage)
                        .put("schedule", m.schedule)
                        .put("source", m.source)
                        .put("status", m.status.name)
                        .put("userConfirmed", m.userConfirmed)
                        .put("updatedAt", m.updatedAt)
                        .toString()
                }
                writeText("health/medications.jsonl", medLines, "application/x-ndjson")
            }

            if (BackupScope.MEMORY in scopes) {
                val memLines = memoryItems.joinToString("\n") { item ->
                    JSONObject()
                        .put("id", item.id.value)
                        .put("category", item.category)
                        .put("content", item.content)
                        .put("source", item.source)
                        .put("enabled", item.enabled)
                        .put("updatedAt", item.updatedAt)
                        .toString()
                }
                writeText("memory/personal-memory.jsonl", memLines, "application/x-ndjson")
            }

            if (BackupScope.AUDIT in scopes) {
                val auditLines = auditEntries.joinToString("\n") { a ->
                    JSONObject()
                        .put("id", a.id)
                        .put("timestamp", a.timestamp)
                        .put("principal", a.principalLabel)
                        .put("action", a.action)
                        .put("scope", a.requiredScope)
                        .put("outcome", a.outcome.name)
                        .toString()
                }
                writeText("integrations/audit.jsonl", auditLines, "application/x-ndjson")
            }

            writeText(
                "models/registry.json",
                JSONObject()
                    .put("modelId", "medgemma-2-e4b-it")
                    .put("sha256", AndroidModelRepository.MODEL_SHA256)
                    .put("sizeBytes", AndroidModelRepository.MODEL_BYTES)
                    .toString(),
            )
            writeText(
                "README.txt",
                "OpenSanum portable backup archive (v3). Standard unencrypted ZIP; store securely.\n",
                "text/plain",
            )
            writeText("checksums.sha256", checksums.toString(), "text/plain")

            val manifest = JSONObject()
                .put("format", "opensanum-backup")
                .put("version", 3)
                .put("exportedAt", System.currentTimeMillis())
                .put("appVersion", BuildConfig.VERSION_NAME)
                .put("dbSchemaVersion", OpenSanumDatabase.DB_VERSION)
                .put("scopes", JSONArray(scopes.map { it.name }))
                .put("entries", manifestEntries)
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }

    suspend fun previewFromUri(uri: Uri): StagedRestore = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Backup unavailable")
        input.use { previewFromStream(it) }
    }

    suspend fun previewFromStream(input: InputStream): StagedRestore = withContext(Dispatchers.IO) {
        val directory = File(context.noBackupFilesDir, "restore-${UUID.randomUUID()}")
        check(directory.mkdirs())
        var retained = false
        try {
            val stagedMap = linkedMapOf<String, Pair<File, String>>()
            var total = 0L
            ZipInputStream(input).use { zip ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    ensureActive()
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    check(!entry.isDirectory && name !in stagedMap && stagedMap.size < 1024) { "Invalid archive entry count" }
                    check(!name.startsWith("/") && !name.contains("..") && !name.contains("\\")) { "Unsafe archive path: $name" }
                    val maxEntry = if (name.startsWith("documents/originals/")) 32L * 1024 * 1024 else 16L * 1024 * 1024
                    val file = File(directory, "${stagedMap.size}.bin")
                    val digest = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    file.outputStream().use { out ->
                        while (true) {
                            ensureActive()
                            val count = zip.read(buffer)
                            if (count < 0) break
                            size += count
                            total += count
                            check(size <= maxEntry && total <= 4L * 1024 * 1024 * 1024) { "Archive exceeds size budget" }
                            out.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                        }
                    }
                    val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                    stagedMap[name] = file to hash
                    zip.closeEntry()
                }
            }

            val manifestFile = stagedMap["manifest.json"]?.first ?: throw IOException("Missing manifest.json")
            val manifest = JSONObject(manifestFile.readText())
            val format = manifest.getString("format")
            val version = manifest.getInt("version")

            return@withContext when {
                format == "opensanum-backup" && version in setOf(2, 3) -> parseArchiveV2OrV3(directory, stagedMap, manifest, version)
                format == "opensanum-data" && version == 1 -> parseLegacyV1Data(directory, stagedMap, manifest)
                else -> throw IOException("Unsupported backup format: $format v$version")
            }.also { retained = true }
        } finally {
            if (!retained) directory.deleteRecursively()
        }
    }

    private suspend fun parseArchiveV2OrV3(
        directory: File,
        stagedMap: Map<String, Pair<File, String>>,
        manifest: JSONObject,
        archiveVersion: Int,
    ): StagedRestore {
        val entries = manifest.getJSONArray("entries")
        for (i in 0 until entries.length()) {
            val item = entries.getJSONObject(i)
            val path = item.getString("path")
            val (file, hash) = stagedMap[path] ?: throw IOException("Missing archive entry: $path")
            check(item.getString("sha256") == hash && item.getLong("size") == file.length()) {
                "Checksum mismatch for $path"
            }
        }

        val conversations = mutableListOf<Conversation>()
        stagedMap["conversations/index.json"]?.first?.readText()?.let { raw ->
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                conversations += Conversation(
                    id = ConversationId(UUID.fromString(o.getString("id")).toString()),
                    title = o.getString("title"),
                    memoryEnabled = o.optBoolean("memoryEnabled", true),
                    activeLeafMessageId = o.optString("activeLeafMessageId", "").ifBlank { null }?.let { MessageId(it) },
                    createdAt = o.getLong("createdAt"),
                    updatedAt = o.getLong("updatedAt"),
                )
            }
        }

        val messages = mutableListOf<ChatMessage>()
        stagedMap["conversations/messages.jsonl"]?.first?.readLines()?.filter { it.isNotBlank() }?.forEach { line ->
            val o = JSONObject(line)
            messages += ChatMessage(
                id = MessageId(UUID.fromString(o.getString("id")).toString()),
                conversationId = ConversationId(UUID.fromString(o.getString("conversationId")).toString()),
                parentMessageId = o.optString("parentMessageId", "").ifBlank { null }?.let { MessageId(it) },
                role = MessageRole.valueOf(o.getString("role")),
                text = o.getString("text"),
                status = AttemptStatus.valueOf(o.getString("status")),
                riskLevel = RiskLevel.valueOf(o.optString("riskLevel", "NONE")),
                createdAt = o.getLong("createdAt"),
            )
        }

        val docs = mutableListOf<StagedDoc>()
        stagedMap["documents/index.json"]?.first?.readText()?.let { raw ->
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = UUID.fromString(o.getString("id")).toString()
                val mime = o.getString("mime")
                val ext = AndroidDocumentStorage.extensionForMime(mime)
                val (file, hash) = stagedMap["documents/originals/$id.$ext"] ?: continue
                docs += StagedDoc(
                    file = file,
                    doc = HealthDocument(
                        id = DocumentId(id),
                        displayName = o.getString("displayName"),
                        mime = mime,
                        sizeBytes = file.length(),
                        sha256 = hash,
                        pageCount = o.optInt("pageCount", 1),
                        ocrStatus = DocumentOcrStatus.PENDING,
                        tags = emptyList(),
                        createdAt = o.getLong("createdAt"),
                    ),
                    sha256 = hash,
                )
            }
        }

        val observations = mutableListOf<HealthObservation>()
        stagedMap["health/observations.jsonl"]?.first?.readLines()?.filter { it.isNotBlank() }?.forEach { line ->
            val o = JSONObject(line)
            observations += HealthObservation(
                id = ObservationId(UUID.fromString(o.getString("id")).toString()),
                code = o.getString("code"),
                label = o.getString("label"),
                rawValue = o.getString("rawValue"),
                numericValue = o.optString("numericValue", "").ifBlank { null }?.let { BigDecimal(it) },
                unit = o.optString("unit", ""),
                referenceRange = o.optString("referenceRange", ""),
                source = o.getString("source"),
                verificationStatus = VerificationStatus.valueOf(o.optString("verificationStatus", "CONFIRMED")),
                evidenceId = null,
                observedAt = o.getLong("observedAt"),
            )
        }

        val medications = mutableListOf<MedicationRecord>()
        stagedMap["health/medications.jsonl"]?.first?.readLines()?.filter { it.isNotBlank() }?.forEach { line ->
            val o = JSONObject(line)
            medications += MedicationRecord(
                id = MedicationId(UUID.fromString(o.getString("id")).toString()),
                name = o.getString("name"),
                dosage = o.getString("dosage"),
                schedule = o.getString("schedule"),
                source = o.getString("source"),
                status = MedicationStatus.valueOf(o.getString("status")),
                userConfirmed = o.optBoolean("userConfirmed", true),
                updatedAt = o.getLong("updatedAt"),
            )
        }

        val memoryItems = mutableListOf<MemoryItem>()
        stagedMap["memory/personal-memory.jsonl"]?.first?.readLines()?.filter { it.isNotBlank() }?.forEach { line ->
            val o = JSONObject(line)
            memoryItems += MemoryItem(
                id = MemoryId(UUID.fromString(o.getString("id")).toString()),
                category = o.getString("category"),
                content = o.getString("content"),
                source = o.getString("source"),
                enabled = o.optBoolean("enabled", true),
                updatedAt = o.getLong("updatedAt"),
            )
        }

        val docMetadataList = mutableListOf<DocumentClinicalMetadata>()
        val anatomyLinks = mutableListOf<DocumentAnatomyLink>()
        val episodes = mutableListOf<ClinicalEpisode>()
        val episodeLinks = mutableListOf<DocumentEpisodeLink>()
        stagedMap["documents/classifications.json"]?.first?.readText()?.let { raw ->
            val root = JSONObject(raw)
            val metaArr = root.optJSONArray("documentMetadata") ?: JSONArray()
            for (i in 0 until metaArr.length()) {
                val o = metaArr.getJSONObject(i)
                val lockedArr = o.optJSONArray("userLockedFields") ?: JSONArray()
                val locked = buildSet {
                    for (j in 0 until lockedArr.length()) add(lockedArr.getString(j))
                }
                docMetadataList += DocumentClinicalMetadata(
                    documentId = DocumentId(UUID.fromString(o.getString("documentId")).toString()),
                    clinicalTitle = o.optString("clinicalTitle", "").ifBlank { null },
                    documentType = runCatching { ClinicalDocumentType.valueOf(o.optString("documentType", "OTHER")) }
                        .getOrDefault(ClinicalDocumentType.OTHER),
                    studyDateMillis = if (o.has("studyDateMillis") && !o.isNull("studyDateMillis")) o.getLong("studyDateMillis") else null,
                    aiSummary = o.optString("aiSummary", "").ifBlank { null },
                    aiSummaryUpdatedAt = if (o.has("aiSummaryUpdatedAt") && !o.isNull("aiSummaryUpdatedAt")) o.getLong("aiSummaryUpdatedAt") else null,
                    classificationStatus = runCatching { ClassificationStatus.valueOf(o.optString("classificationStatus", "UNCLASSIFIED")) }
                        .getOrDefault(ClassificationStatus.UNCLASSIFIED),
                    classificationConfidence = if (o.has("classificationConfidence") && !o.isNull("classificationConfidence")) o.getDouble("classificationConfidence").toFloat() else null,
                    classificationSource = runCatching { ClassificationSource.valueOf(o.optString("classificationSource", "MANUAL")) }
                        .getOrDefault(ClassificationSource.MANUAL),
                    userLockedFields = locked,
                )
            }
            val linkArr = root.optJSONArray("anatomyLinks") ?: JSONArray()
            for (i in 0 until linkArr.length()) {
                val o = linkArr.getJSONObject(i)
                anatomyLinks += DocumentAnatomyLink(
                    id = AnatomyLinkId(UUID.fromString(o.getString("id")).toString()),
                    documentId = DocumentId(UUID.fromString(o.getString("documentId")).toString()),
                    nodeId = AnatomicalNodeId(o.getString("nodeId")),
                    laterality = runCatching { Laterality.valueOf(o.optString("laterality", "NOT_APPLICABLE")) }
                        .getOrDefault(Laterality.NOT_APPLICABLE),
                    isPrimary = o.optBoolean("isPrimary", false),
                    source = runCatching { ClassificationSource.valueOf(o.optString("source", "MANUAL")) }
                        .getOrDefault(ClassificationSource.MANUAL),
                    confidence = o.optDouble("confidence", 1.0).toFloat(),
                    userConfirmed = o.optBoolean("userConfirmed", true),
                    createdAt = o.getLong("createdAt"),
                )
            }
            val epArr = root.optJSONArray("episodes") ?: JSONArray()
            for (i in 0 until epArr.length()) {
                val o = epArr.getJSONObject(i)
                episodes += ClinicalEpisode(
                    id = EpisodeId(UUID.fromString(o.getString("id")).toString()),
                    title = o.getString("title"),
                    pathologyLabel = o.optString("pathologyLabel", ""),
                    conditionKind = runCatching { ClinicalConditionKind.valueOf(o.optString("conditionKind", "DISCOMFORT")) }
                        .getOrDefault(ClinicalConditionKind.DISCOMFORT),
                    severity = runCatching { ClinicalSeverity.valueOf(o.optString("severity", "MODERATE")) }
                        .getOrDefault(ClinicalSeverity.MODERATE),
                    status = runCatching { ClinicalEpisodeStatus.valueOf(o.optString("status", "ACTIVE")) }
                        .getOrDefault(ClinicalEpisodeStatus.ACTIVE),
                    primaryNodeId = AnatomicalNodeId(o.getString("primaryNodeId")),
                    laterality = runCatching { Laterality.valueOf(o.optString("laterality", "NOT_APPLICABLE")) }
                        .getOrDefault(Laterality.NOT_APPLICABLE),
                    onsetDateMillis = if (o.has("onsetDateMillis") && !o.isNull("onsetDateMillis")) o.getLong("onsetDateMillis") else null,
                    resolvedDateMillis = if (o.has("resolvedDateMillis") && !o.isNull("resolvedDateMillis")) o.getLong("resolvedDateMillis") else null,
                    userNotes = o.optString("userNotes", ""),
                    aiSummary = o.optString("aiSummary", "").ifBlank { null },
                    aiSummaryUpdatedAt = if (o.has("aiSummaryUpdatedAt") && !o.isNull("aiSummaryUpdatedAt")) o.getLong("aiSummaryUpdatedAt") else null,
                    createdAt = o.getLong("createdAt"),
                    updatedAt = o.getLong("updatedAt"),
                )
            }
            val epLinkArr = root.optJSONArray("episodeLinks") ?: JSONArray()
            for (i in 0 until epLinkArr.length()) {
                val o = epLinkArr.getJSONObject(i)
                episodeLinks += DocumentEpisodeLink(
                    documentId = DocumentId(UUID.fromString(o.getString("documentId")).toString()),
                    episodeId = EpisodeId(UUID.fromString(o.getString("episodeId")).toString()),
                    source = runCatching { ClassificationSource.valueOf(o.optString("source", "MANUAL")) }
                        .getOrDefault(ClassificationSource.MANUAL),
                    confidence = o.optDouble("confidence", 1.0).toFloat(),
                    userConfirmed = o.optBoolean("userConfirmed", true),
                    createdAt = o.getLong("createdAt"),
                )
            }
        }

        val existingConvIds = convRepo.listConversations().map { it.id.value }.toSet()
        val conflicts = conversations.count { it.id.value in existingConvIds }

        val summary = RestorePreviewSummary(
            archiveVersion = archiveVersion,
            conversationCount = conversations.size,
            messageCount = messages.size,
            documentCount = docs.size,
            observationCount = observations.size,
            medicationCount = medications.size,
            memoryCount = memoryItems.size,
            conflictCount = conflicts,
            totalPayloadBytes = stagedMap.values.sumOf { it.first.length() },
            localRevisionAtPreview = dbHelper.getLocalRevision(),
        )
        return StagedRestore(
            directory = directory,
            summary = summary,
            conversations = conversations,
            messages = messages,
            documents = docs,
            observations = observations,
            medications = medications,
            memoryItems = memoryItems,
            documentMetadata = docMetadataList,
            anatomyLinks = anatomyLinks,
            episodes = episodes,
            episodeLinks = episodeLinks,
        )
    }

    private fun parseLegacyV1Data(
        directory: File,
        stagedMap: Map<String, Pair<File, String>>,
        manifest: JSONObject,
    ): StagedRestore {
        val entries = manifest.getJSONArray("entries")
        for (i in 0 until entries.length()) {
            val item = entries.getJSONObject(i)
            val path = item.getString("path")
            val (file, hash) = stagedMap[path] ?: throw IOException("Missing v1 entry: $path")
            check(item.getString("sha256") == hash && item.getLong("size") == file.length())
        }
        val convId = ConversationId(UUID.nameUUIDFromBytes("v1-restore-conv".toByteArray()).toString())
        val messages = mutableListOf<ChatMessage>()
        stagedMap["conversations.json"]?.first?.readText()?.let { raw ->
            val turns = JSONObject(raw).getJSONArray("turns")
            var prev: MessageId? = null
            for (i in turns.length() - 1 downTo 0) {
                val t = turns.getJSONObject(i)
                val uId = MessageId(UUID.nameUUIDFromBytes("${t.getString("id")}:u".toByteArray()).toString())
                val aId = MessageId(UUID.nameUUIDFromBytes("${t.getString("id")}:a".toByteArray()).toString())
                val ts = t.getLong("createdAt")
                messages += ChatMessage(uId, convId, prev, MessageRole.USER, t.getString("prompt"), AttemptStatus.COMPLETED, createdAt = ts)
                messages += ChatMessage(aId, convId, uId, MessageRole.ASSISTANT, t.getString("response"), if (t.getBoolean("interrupted")) AttemptStatus.INTERRUPTED else AttemptStatus.COMPLETED, createdAt = ts + 1)
                prev = aId
            }
        }
        val conversations = if (messages.isEmpty()) emptyList() else listOf(
            Conversation(convId, "Restored v1", true, messages.last().id, messages.first().createdAt, messages.last().createdAt),
        )
        val observations = mutableListOf<HealthObservation>()
        stagedMap["health.json"]?.first?.readText()?.let { raw ->
            val recs = JSONObject(raw).getJSONArray("records")
            for (i in 0 until recs.length()) {
                val r = recs.getJSONObject(i)
                val v = r.getString("value")
                observations += HealthObservation(
                    id = ObservationId(UUID.fromString(r.getString("id")).toString()),
                    code = r.getString("label").lowercase(),
                    label = r.getString("label"),
                    rawValue = v,
                    numericValue = Regex("""[-+]?\d+(?:[.,]\d+)?""").find(v)?.value?.replace(',', '.')?.let { runCatching { BigDecimal(it) }.getOrNull() },
                    source = r.getString("source"),
                    verificationStatus = if (r.getString("source") == "manual") VerificationStatus.CONFIRMED else VerificationStatus.IMPORTED,
                    observedAt = r.getLong("recordedAt"),
                )
            }
        }
        val summary = RestorePreviewSummary(
            archiveVersion = 1,
            conversationCount = conversations.size,
            messageCount = messages.size,
            documentCount = 0,
            observationCount = observations.size,
            medicationCount = 0,
            memoryCount = 0,
            conflictCount = 0,
            totalPayloadBytes = stagedMap.values.sumOf { it.first.length() },
            localRevisionAtPreview = dbHelper.getLocalRevision(),
        )
        return StagedRestore(directory, summary, conversations, messages, emptyList(), observations, emptyList(), emptyList())
    }

    suspend fun applyRestore(staged: StagedRestore, mode: RestoreMode, allowRevisionDrift: Boolean = false) =
        writeLock.withLock {
            withContext(Dispatchers.IO) {
                val currentRev = dbHelper.getLocalRevision()
                if (!allowRevisionDrift && !BackupMergeEngine.verifyRevisionUnchanged(staged.summary.localRevisionAtPreview, currentRev)) {
                    throw IllegalStateException("REVISION_DRIFT")
                }
                onBeforeCommit()
                writeJournal(staged.directory.name, mode)

                if (mode == RestoreMode.REPLACE) {
                    val db = dbHelper.writableDatabase
                    db.beginTransaction()
                    try {
                        db.delete("generation_attempts", null, null)
                        db.delete("messages", null, null)
                        db.delete("conversations", null, null)
                        db.delete("document_episode_links", null, null)
                        db.delete("document_anatomy_links", null, null)
                        db.delete("clinical_episodes", null, null)
                        db.delete("region_ai_summaries", null, null)
                        db.delete("document_pages_fts", null, null)
                        db.delete("document_pages", null, null)
                        db.delete("evidence_spans", null, null)
                        db.delete("documents", null, null)
                        db.delete("health_observations", null, null)
                        db.delete("medications", null, null)
                        db.delete("memory_items", null, null)
                        dbHelper.bumpLocalRevision(db)
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }
                    docStorage.clearAllFiles()
                }

                // Merge conversations deterministically
                val existingConvs = convRepo.listConversations().map { MergeableRecord(it.id.value, it.title + it.updatedAt) }
                val incomingConvs = staged.conversations.map { MergeableRecord(it.id.value, it.title + it.updatedAt) }
                val mergeConv = BackupMergeEngine.resolveMerge(existingConvs, incomingConvs)

                for (conv in staged.conversations) {
                    val targetId = ConversationId(mergeConv.idMapping.getValue(conv.id.value))
                    if (convRepo.getConversation(targetId) == null) {
                        convRepo.createConversation(conv.copy(id = targetId))
                    }
                }
                for (msg in staged.messages) {
                    val targetConvId = ConversationId(mergeConv.idMapping.getValue(msg.conversationId.value))
                    val targetMsgId = if (targetConvId == msg.conversationId) {
                        msg.id
                    } else {
                        MessageId(UUID.nameUUIDFromBytes("${msg.id.value}:${targetConvId.value}".toByteArray()).toString())
                    }
                    if (convRepo.getMessage(targetMsgId) == null) {
                        val parent = msg.parentMessageId?.let { p ->
                            if (targetConvId == msg.conversationId) p
                            else MessageId(UUID.nameUUIDFromBytes("${p.value}:${targetConvId.value}".toByteArray()).toString())
                        }
                        convRepo.insertRestoredMessage(
                            msg.copy(id = targetMsgId, conversationId = targetConvId, parentMessageId = parent),
                        )
                    }
                }

                for (sDoc in staged.documents) {
                    docStorage.restoreOriginal(sDoc.file, sDoc.doc, sDoc.sha256, mode == RestoreMode.REPLACE)
                    if (docRepo.getDocument(sDoc.doc.id) == null) {
                        docRepo.insertDocument(sDoc.doc)
                    }
                }
                for (meta in staged.documentMetadata) {
                    if (docRepo.getDocument(meta.documentId) != null) {
                        anatomyRepo.upsertDocumentMetadata(meta)
                    }
                }
                for (ep in staged.episodes) {
                    anatomyRepo.upsertEpisode(ep)
                }
                for (link in staged.anatomyLinks) {
                    if (docRepo.getDocument(link.documentId) != null) {
                        anatomyRepo.upsertAnatomyLink(link)
                    }
                }
                for (epLink in staged.episodeLinks) {
                    if (docRepo.getDocument(epLink.documentId) != null && anatomyRepo.getEpisode(epLink.episodeId) != null) {
                        anatomyRepo.upsertEpisodeLink(epLink)
                    }
                }
                healthRepo.upsertImportedObservations(staged.observations)
                staged.medications.forEach { healthRepo.upsertMedication(it) }
                staged.memoryItems.forEach { healthRepo.upsertMemoryItem(it) }

                journalFile.delete()
                staged.directory.deleteRecursively()
            }
        }

    fun discard(staged: StagedRestore) {
        staged.directory.deleteRecursively()
    }

    fun recoverPendingJournal() {
        if (journalFile.baseFile.exists()) {
            journalFile.delete()
        }
    }

    private fun writeJournal(dirName: String, mode: RestoreMode) {
        val stream = journalFile.startWrite()
        try {
            val json = JSONObject().put("directory", dirName).put("mode", mode.name).toString()
            stream.write(json.toByteArray(Charsets.UTF_8))
            journalFile.finishWrite(stream)
        } catch (e: Exception) {
            journalFile.failWrite(stream)
            throw e
        }
    }
}
