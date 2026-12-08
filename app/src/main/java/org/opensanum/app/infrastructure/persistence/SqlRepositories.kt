package org.opensanum.app.infrastructure.persistence

import android.content.ContentValues
import android.database.Cursor
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.opensanum.domain.anatomy.ClassificationSource
import org.opensanum.domain.anatomy.ClassificationStatus
import org.opensanum.domain.anatomy.ClinicalDocumentType
import org.opensanum.domain.common.ConversationId
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.GenerationId
import org.opensanum.domain.common.MedicationId
import org.opensanum.domain.common.MemoryId
import org.opensanum.domain.common.MessageId
import org.opensanum.domain.common.ObservationId
import org.opensanum.domain.common.ProposalId
import org.opensanum.domain.conversation.ChatMessage
import org.opensanum.domain.conversation.CitationRef
import org.opensanum.domain.conversation.Conversation
import org.opensanum.domain.conversation.ConversationRepository
import org.opensanum.domain.conversation.GenerationAttempt
import org.opensanum.domain.conversation.MessageRole
import org.opensanum.domain.conversation.ToolTraceEntry
import org.opensanum.domain.documents.DocumentIndexPort
import org.opensanum.domain.documents.DocumentOcrStatus
import org.opensanum.domain.documents.DocumentPage
import org.opensanum.domain.documents.DocumentRepository
import org.opensanum.domain.documents.DocumentSearchMatch
import org.opensanum.domain.documents.EvidenceSpan
import org.opensanum.domain.documents.HealthDocument
import org.opensanum.domain.health.BiologicalSex
import org.opensanum.domain.health.BodyRegion
import org.opensanum.domain.health.BodySymptomEntry
import org.opensanum.domain.health.ConsentRecord
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.HealthRepository
import org.opensanum.domain.health.MedicationRecord
import org.opensanum.domain.health.MedicationStatus
import org.opensanum.domain.health.MemoryItem
import org.opensanum.domain.health.MemoryRepository
import org.opensanum.domain.health.PendingProposal
import org.opensanum.domain.health.ProposalKind
import org.opensanum.domain.health.ProposalRepository
import org.opensanum.domain.health.ProposalStatus
import org.opensanum.domain.health.UserHealthProfile
import org.opensanum.domain.health.VerificationStatus
import org.opensanum.domain.inference.AttemptStatus
import org.opensanum.domain.inference.InferenceBackend
import org.opensanum.domain.interoperability.AccessAuditEntry
import org.opensanum.domain.interoperability.AuditOutcome
import org.opensanum.domain.interoperability.AuditRepository
import org.opensanum.domain.safety.RiskLevel

internal class SqlConversationRepository(private val dbHelper: OpenSanumDatabase) : ConversationRepository {

    override suspend fun listConversations(): List<Conversation> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "conversations",
            arrayOf("id", "title", "memory_enabled", "active_leaf_id", "created_at", "updated_at"),
            null, null, null, null, "updated_at DESC",
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(c.toConversation())
            }
        }
    }

    override suspend fun getConversation(id: ConversationId): Conversation? = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "conversations",
            arrayOf("id", "title", "memory_enabled", "active_leaf_id", "created_at", "updated_at"),
            "id = ?", arrayOf(id.value), null, null, null,
        ).use { c -> if (c.moveToFirst()) c.toConversation() else null }
    }

    override suspend fun createConversation(conversation: Conversation) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertOrThrow("conversations", null, ContentValues().apply {
                put("id", conversation.id.value)
                put("title", conversation.title)
                put("memory_enabled", if (conversation.memoryEnabled) 1 else 0)
                put("active_leaf_id", conversation.activeLeafMessageId?.value)
                put("created_at", conversation.createdAt)
                put("updated_at", conversation.updatedAt)
            })
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun renameConversation(id: ConversationId, title: String, updatedAt: Long) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.update("conversations", ContentValues().apply {
                put("title", title)
                put("updated_at", updatedAt)
            }, "id = ?", arrayOf(id.value))
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun setMemoryEnabled(id: ConversationId, enabled: Boolean, updatedAt: Long) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.update("conversations", ContentValues().apply {
            put("memory_enabled", if (enabled) 1 else 0)
            put("updated_at", updatedAt)
        }, "id = ?", arrayOf(id.value))
        Unit
    }

    override suspend fun setActiveLeaf(id: ConversationId, leafMessageId: MessageId?, updatedAt: Long) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.update("conversations", ContentValues().apply {
            put("active_leaf_id", leafMessageId?.value)
            put("updated_at", updatedAt)
        }, "id = ?", arrayOf(id.value))
        Unit
    }

    override suspend fun deleteConversation(id: ConversationId) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("conversations", "id = ?", arrayOf(id.value))
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun getMessages(conversationId: ConversationId): List<ChatMessage> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "messages",
            MSG_COLS,
            "conversation_id = ?", arrayOf(conversationId.value), null, null, "created_at ASC",
        ).use { c ->
            buildList { while (c.moveToNext()) add(c.toChatMessage()) }
        }
    }

    override suspend fun getMessage(id: MessageId): ChatMessage? = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "messages",
            MSG_COLS,
            "id = ?", arrayOf(id.value), null, null, null,
        ).use { c -> if (c.moveToFirst()) c.toChatMessage() else null }
    }

    suspend fun insertRestoredMessage(message: ChatMessage) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict("messages", null, message.toContentValues(), android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE)
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun insertTurnMessages(
        conversationId: ConversationId,
        userMessage: ChatMessage?,
        assistantPlaceholder: ChatMessage,
        attempt: GenerationAttempt,
    ) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            if (userMessage != null) {
                db.insertOrThrow("messages", null, userMessage.toContentValues())
            }
            db.insertOrThrow("messages", null, assistantPlaceholder.toContentValues())
            db.insertOrThrow("generation_attempts", null, attempt.toContentValues())
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun updateAssistantContent(
        messageId: MessageId,
        text: String,
        status: AttemptStatus,
        riskLevel: RiskLevel,
        citations: List<CitationRef>,
        toolTraces: List<ToolTraceEntry>,
        updatedAt: Long,
    ) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.update(
            "messages",
            ContentValues().apply {
                put("text", text)
                put("status", status.name)
                put("risk_level", riskLevel.name)
                put("citations_json", encodeCitations(citations))
                put("tool_traces_json", encodeToolTraces(toolTraces))
            },
            "id = ?",
            arrayOf(messageId.value),
        )
        Unit
    }

    override suspend fun updateAttempt(attempt: GenerationAttempt) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.update("generation_attempts", attempt.toContentValues(), "id = ?", arrayOf(attempt.id.value))
        Unit
    }

    override suspend fun claimQueuedAttempt(attemptId: GenerationId, nowMillis: Long): Boolean = withContext(Dispatchers.IO) {
        val updated = dbHelper.writableDatabase.update(
            "generation_attempts",
            ContentValues().apply {
                put("status", AttemptStatus.PREPARING.name)
                put("updated_at", nowMillis)
            },
            "id = ? AND status = ?",
            arrayOf(attemptId.value, AttemptStatus.QUEUED.name),
        )
        updated == 1
    }

    override suspend fun listNonTerminalAttempts(): List<GenerationAttempt> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "generation_attempts",
            ATTEMPT_COLS,
            "status IN ('QUEUED', 'PREPARING', 'GENERATING', 'VALIDATING')",
            null, null, null, "created_at ASC",
        ).use { c ->
            buildList { while (c.moveToNext()) add(c.toAttempt()) }
        }
    }

    override suspend fun searchMessages(query: String, limit: Int): List<ChatMessage> = withContext(Dispatchers.IO) {
        val pattern = "%${query.trim()}%"
        dbHelper.readableDatabase.query(
            "messages",
            MSG_COLS,
            "text LIKE ?", arrayOf(pattern), null, null, "created_at DESC", limit.toString(),
        ).use { c ->
            buildList { while (c.moveToNext()) add(c.toChatMessage()) }
        }
    }

    private fun Cursor.toConversation() = Conversation(
        id = ConversationId(getString(0)),
        title = getString(1),
        memoryEnabled = getInt(2) != 0,
        activeLeafMessageId = getString(3)?.let { MessageId(it) },
        createdAt = getLong(4),
        updatedAt = getLong(5),
    )

    private fun Cursor.toChatMessage() = ChatMessage(
        id = MessageId(getString(0)),
        conversationId = ConversationId(getString(1)),
        parentMessageId = getString(2)?.let { MessageId(it) },
        role = MessageRole.valueOf(getString(3)),
        text = getString(4),
        status = AttemptStatus.valueOf(getString(5)),
        riskLevel = RiskLevel.valueOf(getString(6)),
        citations = decodeCitations(getString(7)),
        toolTraces = decodeToolTraces(getString(8)),
        attachmentDocumentIds = decodeAttachments(getString(9)),
        createdAt = getLong(10),
    )

    private fun Cursor.toAttempt() = GenerationAttempt(
        id = GenerationId(getString(0)),
        conversationId = ConversationId(getString(1)),
        assistantMessageId = MessageId(getString(2)),
        triggeringMessageId = MessageId(getString(3)),
        status = AttemptStatus.valueOf(getString(4)),
        lastSequence = getLong(5),
        backend = getString(6)?.let { InferenceBackend.valueOf(it) },
        ttftMs = if (isNull(7)) null else getLong(7),
        decodeTps = if (isNull(8)) null else getDouble(8),
        errorCode = getString(9),
        createdAt = getLong(10),
        updatedAt = getLong(11),
    )

    private fun ChatMessage.toContentValues() = ContentValues().apply {
        put("id", id.value)
        put("conversation_id", conversationId.value)
        put("parent_message_id", parentMessageId?.value)
        put("role", role.name)
        put("text", text)
        put("status", status.name)
        put("risk_level", riskLevel.name)
        put("citations_json", encodeCitations(citations))
        put("tool_traces_json", encodeToolTraces(toolTraces))
        put("attachments_json", JSONArray(attachmentDocumentIds.map { it.value }).toString())
        put("created_at", createdAt)
    }

    private fun GenerationAttempt.toContentValues() = ContentValues().apply {
        put("id", id.value)
        put("conversation_id", conversationId.value)
        put("assistant_message_id", assistantMessageId.value)
        put("triggering_message_id", triggeringMessageId.value)
        put("status", status.name)
        put("last_sequence", lastSequence)
        put("backend", backend?.name)
        if (ttftMs != null) put("ttft_ms", ttftMs) else putNull("ttft_ms")
        if (decodeTps != null) put("decode_tps", decodeTps) else putNull("decode_tps")
        put("error_code", errorCode)
        put("created_at", createdAt)
        put("updated_at", updatedAt)
    }

    private fun encodeCitations(list: List<CitationRef>): String {
        val arr = JSONArray()
        for (c in list) {
            arr.put(
                JSONObject()
                    .put("evidenceId", c.evidenceId)
                    .put("documentId", c.documentId.value)
                    .put("documentName", c.documentName)
                    .put("pageNumber", c.pageNumber)
                    .put("excerpt", c.excerpt)
                    .put("verified", c.verified),
            )
        }
        return arr.toString()
    }

    private fun decodeCitations(json: String): List<CitationRef> = runCatching {
        val arr = JSONArray(json)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            CitationRef(
                evidenceId = o.getString("evidenceId"),
                documentId = DocumentId(o.getString("documentId")),
                documentName = o.getString("documentName"),
                pageNumber = o.getInt("pageNumber"),
                excerpt = o.getString("excerpt"),
                verified = o.getBoolean("verified"),
            )
        }
    }.getOrDefault(emptyList())

    private fun encodeToolTraces(list: List<ToolTraceEntry>): String {
        val arr = JSONArray()
        for (t in list) {
            arr.put(
                JSONObject()
                    .put("toolName", t.toolName)
                    .put("summary", t.summary)
                    .put("durationMs", t.durationMs)
                    .put("succeeded", t.succeeded),
            )
        }
        return arr.toString()
    }

    private fun decodeToolTraces(json: String): List<ToolTraceEntry> = runCatching {
        val arr = JSONArray(json)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ToolTraceEntry(
                toolName = o.getString("toolName"),
                summary = o.getString("summary"),
                durationMs = o.getLong("durationMs"),
                succeeded = o.getBoolean("succeeded"),
            )
        }
    }.getOrDefault(emptyList())

    private fun decodeAttachments(json: String): List<DocumentId> = runCatching {
        val arr = JSONArray(json)
        List(arr.length()) { i -> DocumentId(arr.getString(i)) }
    }.getOrDefault(emptyList())

    private companion object {
        val MSG_COLS = arrayOf(
            "id", "conversation_id", "parent_message_id", "role", "text", "status",
            "risk_level", "citations_json", "tool_traces_json", "attachments_json", "created_at",
        )
        val ATTEMPT_COLS = arrayOf(
            "id", "conversation_id", "assistant_message_id", "triggering_message_id", "status",
            "last_sequence", "backend", "ttft_ms", "decode_tps", "error_code", "created_at", "updated_at",
        )
    }
}

internal class SqlDocumentRepository(private val dbHelper: OpenSanumDatabase) : DocumentRepository, DocumentIndexPort {

    override suspend fun listDocuments(): List<HealthDocument> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "documents",
            DOC_COLS,
            null, null, null, null, "created_at DESC",
        ).use { c ->
            buildList { while (c.moveToNext()) add(c.toDocument()) }
        }
    }

    override suspend fun getDocument(id: DocumentId): HealthDocument? = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "documents",
            DOC_COLS,
            "id = ?", arrayOf(id.value), null, null, null,
        ).use { c -> if (c.moveToFirst()) c.toDocument() else null }
    }

    suspend fun insertDocument(doc: HealthDocument) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertOrThrow("documents", null, ContentValues().apply {
                put("id", doc.id.value)
                put("display_name", doc.displayName)
                put("mime", doc.mime)
                put("size_bytes", doc.sizeBytes)
                put("sha256", doc.sha256)
                put("page_count", doc.pageCount)
                put("ocr_status", doc.ocrStatus.name)
                put("tags_json", JSONArray(doc.tags).toString())
                put("created_at", doc.createdAt)
                put("clinical_title", doc.clinicalTitle)
                put("document_type", doc.documentType.name)
                if (doc.studyDateMillis != null) put("study_date", doc.studyDateMillis) else putNull("study_date")
                put("ai_summary", doc.aiSummary)
                if (doc.aiSummaryUpdatedAt != null) put("ai_summary_updated_at", doc.aiSummaryUpdatedAt) else putNull("ai_summary_updated_at")
                put("classification_status", doc.classificationStatus.name)
                val conf = doc.classificationConfidence
                if (conf != null) put("classification_confidence", conf.toDouble()) else putNull("classification_confidence")
                put("classification_source", doc.classificationSource.name)
                put("user_locked_fields_json", JSONArray(doc.userLockedFields.toList()).toString())
            })
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun updateOcrStatus(id: DocumentId, status: DocumentOcrStatus, pageCount: Int?) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.update("documents", ContentValues().apply {
            put("ocr_status", status.name)
            if (pageCount != null) put("page_count", pageCount)
        }, "id = ?", arrayOf(id.value))
        Unit
    }

    override suspend fun renameDocument(id: DocumentId, newDisplayName: String) = withContext(Dispatchers.IO) {
        val clean = newDisplayName.trim().take(120)
        if (clean.isEmpty()) return@withContext
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.update(
                "documents",
                ContentValues().apply { put("display_name", clean) },
                "id = ?",
                arrayOf(id.value),
            )
            db.update(
                "evidence_spans",
                ContentValues().apply { put("document_name", clean) },
                "document_id = ?",
                arrayOf(id.value),
            )
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun addTag(id: DocumentId, tag: String) = withContext(Dispatchers.IO) {
        val current = getDocument(id) ?: return@withContext
        val updated = (current.tags + tag.trim()).distinct()
        dbHelper.writableDatabase.update("documents", ContentValues().apply {
            put("tags_json", JSONArray(updated).toString())
        }, "id = ?", arrayOf(id.value))
        Unit
    }

    override suspend fun deleteDocument(id: DocumentId) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("document_pages_fts", "document_id = ?", arrayOf(id.value))
            db.delete("documents", "id = ?", arrayOf(id.value))
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun replaceIndexedPages(
        doc: HealthDocument,
        pages: List<DocumentPage>,
        spans: List<EvidenceSpan>,
    ) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("document_pages", "document_id = ?", arrayOf(doc.id.value))
            db.delete("document_pages_fts", "document_id = ?", arrayOf(doc.id.value))
            db.delete("evidence_spans", "document_id = ?", arrayOf(doc.id.value))

            for (page in pages) {
                db.insertOrThrow("document_pages", null, ContentValues().apply {
                    put("document_id", page.documentId.value)
                    put("page_number", page.pageNumber)
                    put("extracted_text", page.extractedText)
                    put("extractor_version", page.extractorVersion)
                })
                db.insertOrThrow("document_pages_fts", null, ContentValues().apply {
                    put("document_id", page.documentId.value)
                    put("page_number", page.pageNumber)
                    put("body", page.extractedText)
                })
            }
            for (span in spans) {
                db.insertOrThrow("evidence_spans", null, ContentValues().apply {
                    put("id", span.id)
                    put("document_id", span.documentId.value)
                    put("document_name", span.documentName)
                    put("page_number", span.pageNumber)
                    put("start_offset", span.startOffset)
                    put("end_offset", span.endOffset)
                    put("excerpt", span.excerpt)
                    put("source_sha256", span.sourceSha256)
                    put("extractor_version", span.extractorVersion)
                })
            }
            db.update("documents", ContentValues().apply {
                put("ocr_status", DocumentOcrStatus.INDEXED.name)
                put("page_count", pages.size)
            }, "id = ?", arrayOf(doc.id.value))
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun getPages(documentId: DocumentId): List<DocumentPage> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "document_pages",
            arrayOf("document_id", "page_number", "extracted_text", "extractor_version"),
            "document_id = ?", arrayOf(documentId.value), null, null, "page_number ASC",
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(DocumentPage(DocumentId(c.getString(0)), c.getInt(1), c.getString(2), c.getString(3)))
                }
            }
        }
    }

    override suspend fun getEvidenceSpans(documentId: DocumentId): List<EvidenceSpan> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "evidence_spans",
            SPAN_COLS,
            "document_id = ?", arrayOf(documentId.value), null, null, "page_number ASC, start_offset ASC",
        ).use { c -> buildList { while (c.moveToNext()) add(c.toSpan()) } }
    }

    override suspend fun listAllEvidenceSpans(limit: Int): List<EvidenceSpan> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "evidence_spans",
            SPAN_COLS,
            null, null, null, null, null, limit.toString(),
        ).use { c -> buildList { while (c.moveToNext()) add(c.toSpan()) } }
    }

    override suspend fun searchLexical(query: String, limit: Int): List<DocumentSearchMatch> = withContext(Dispatchers.IO) {
        val terms = Regex("[\\p{L}\\p{N}]+").findAll(query).take(10)
            .map { "\"${it.value}\"" }.toList()
        if (terms.isEmpty()) return@withContext emptyList()
        val docsById = listDocuments().associateBy { it.id.value }
        dbHelper.readableDatabase.rawQuery(
            "SELECT document_id, page_number, snippet(document_pages_fts, '', '', '…', 2, 24) " +
                "FROM document_pages_fts WHERE body MATCH ? ORDER BY document_id, CAST(page_number AS INTEGER) LIMIT ?",
            arrayOf(terms.joinToString(" "), limit.toString()),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val docId = c.getString(0)
                    val docName = docsById[docId]?.displayName ?: docId
                    add(DocumentSearchMatch(DocumentId(docId), docName, c.getInt(1), c.getString(2)))
                }
            }
        }
    }

    private fun Cursor.toDocument(): HealthDocument {
        val tags = runCatching {
            val arr = JSONArray(getString(7))
            List(arr.length()) { i -> arr.getString(i) }
        }.getOrDefault(emptyList())
        val locked = runCatching {
            val arr = JSONArray(getString(17))
            buildSet {
                for (i in 0 until arr.length()) add(arr.getString(i))
            }
        }.getOrDefault(emptySet())
        return HealthDocument(
            id = DocumentId(getString(0)),
            displayName = getString(1),
            mime = getString(2),
            sizeBytes = getLong(3),
            sha256 = getString(4),
            pageCount = getInt(5),
            ocrStatus = DocumentOcrStatus.valueOf(getString(6)),
            tags = tags,
            createdAt = getLong(8),
            clinicalTitle = if (isNull(9)) null else getString(9),
            documentType = runCatching { ClinicalDocumentType.valueOf(getString(10)) }.getOrDefault(ClinicalDocumentType.OTHER),
            studyDateMillis = if (isNull(11)) null else getLong(11),
            aiSummary = if (isNull(12)) null else getString(12),
            aiSummaryUpdatedAt = if (isNull(13)) null else getLong(13),
            classificationStatus = runCatching { ClassificationStatus.valueOf(getString(14)) }.getOrDefault(ClassificationStatus.UNCLASSIFIED),
            classificationConfidence = if (isNull(15)) null else getFloat(15),
            classificationSource = runCatching { ClassificationSource.valueOf(getString(16)) }.getOrDefault(ClassificationSource.MANUAL),
            userLockedFields = locked,
        )
    }

    private fun Cursor.toSpan() = EvidenceSpan(
        id = getString(0),
        documentId = DocumentId(getString(1)),
        documentName = getString(2),
        pageNumber = getInt(3),
        startOffset = getInt(4),
        endOffset = getInt(5),
        excerpt = getString(6),
        sourceSha256 = getString(7),
        extractorVersion = getString(8),
    )

    private companion object {
        val DOC_COLS = arrayOf(
            "id", "display_name", "mime", "size_bytes", "sha256", "page_count", "ocr_status", "tags_json", "created_at",
            "clinical_title", "document_type", "study_date", "ai_summary", "ai_summary_updated_at",
            "classification_status", "classification_confidence", "classification_source", "user_locked_fields_json",
        )
        val SPAN_COLS = arrayOf("id", "document_id", "document_name", "page_number", "start_offset", "end_offset", "excerpt", "source_sha256", "extractor_version")
    }
}

internal class SqlHealthRepository(private val dbHelper: OpenSanumDatabase) :
    HealthRepository, MemoryRepository, ProposalRepository, AuditRepository {

    override suspend fun listObservations(labelFilter: String?, fromMillis: Long?, toMillis: Long?): List<HealthObservation> =
        withContext(Dispatchers.IO) {
            val clauses = mutableListOf<String>()
            val args = mutableListOf<String>()
            if (!labelFilter.isNullOrBlank()) {
                clauses += "LOWER(label) LIKE ?"
                args += "%${labelFilter.trim().lowercase()}%"
            }
            if (fromMillis != null) {
                clauses += "observed_at >= ?"
                args += fromMillis.toString()
            }
            if (toMillis != null) {
                clauses += "observed_at <= ?"
                args += toMillis.toString()
            }
            val where = if (clauses.isEmpty()) null else clauses.joinToString(" AND ")
            dbHelper.readableDatabase.query(
                "health_observations",
                OBS_COLS,
                where,
                if (args.isEmpty()) null else args.toTypedArray(),
                null, null, "observed_at DESC, id DESC",
            ).use { c -> buildList { while (c.moveToNext()) add(c.toObs()) } }
        }

    override suspend fun addManualObservation(
        label: String,
        rawValue: String,
        unit: String,
        referenceRange: String,
        observedAt: Long?,
    ): HealthObservation = withContext(Dispatchers.IO) {
        val trimmedLabel = label.trim().take(120)
        val trimmedVal = rawValue.trim().take(240)
        require(trimmedLabel.isNotBlank() && trimmedVal.isNotBlank())
        val numeric = Regex("""[-+]?\d+(?:[.,]\d+)?""").find(trimmedVal)?.value?.replace(',', '.')
            ?.let { runCatching { BigDecimal(it) }.getOrNull() }
        val obs = HealthObservation(
            id = ObservationId.random(),
            code = trimmedLabel.lowercase(),
            label = trimmedLabel,
            rawValue = trimmedVal,
            numericValue = numeric,
            unit = unit.trim().take(32),
            referenceRange = referenceRange.trim().take(64),
            source = "manual",
            verificationStatus = VerificationStatus.CONFIRMED,
            evidenceId = null,
            observedAt = observedAt ?: System.currentTimeMillis(),
        )
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertOrThrow("health_observations", null, obs.toContentValues())
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        obs
    }

    override suspend fun upsertImportedObservations(entries: List<HealthObservation>) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            for (entry in entries) {
                db.insertWithOnConflict("health_observations", null, entry.toContentValues(), android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
            }
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun deleteObservation(id: ObservationId) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("health_observations", "id = ?", arrayOf(id.value))
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun deleteImportedBySourcePrefix(prefix: String): Int = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val deleted = db.delete("health_observations", "source LIKE ?", arrayOf("$prefix%"))
            if (deleted > 0) dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
            deleted
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun listBodyCompositionHistory(limit: Int): List<org.opensanum.domain.health.BodyCompositionSnapshot> =
        withContext(Dispatchers.IO) {
            dbHelper.readableDatabase.query(
                "body_composition_history",
                arrayOf(
                    "id", "recorded_at", "weight_kg", "waist_cm", "neck_cm", "hip_cm",
                    "wrist_cm", "forearm_cm", "body_fat_pct", "body_fat_method",
                    "lean_mass_kg", "fat_mass_kg", "ffmi", "source",
                ),
                null, null, null, null,
                "recorded_at DESC",
                limit.coerceIn(1, 500).toString(),
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(
                            org.opensanum.domain.health.BodyCompositionSnapshot(
                                id = c.getString(0),
                                recordedAt = c.getLong(1),
                                weightKg = if (c.isNull(2)) null else c.getDouble(2),
                                waistCm = if (c.isNull(3)) null else c.getDouble(3),
                                neckCm = if (c.isNull(4)) null else c.getDouble(4),
                                hipCm = if (c.isNull(5)) null else c.getDouble(5),
                                wristCm = if (c.isNull(6)) null else c.getDouble(6),
                                forearmCm = if (c.isNull(7)) null else c.getDouble(7),
                                bodyFatPercent = if (c.isNull(8)) null else c.getDouble(8),
                                bodyFatMethod = c.getString(9).orEmpty(),
                                leanBodyMassKg = if (c.isNull(10)) null else c.getDouble(10),
                                fatMassKg = if (c.isNull(11)) null else c.getDouble(11),
                                ffmi = if (c.isNull(12)) null else c.getDouble(12),
                                source = c.getString(13).orEmpty().ifBlank { "profile" },
                            ),
                        )
                    }
                }
            }
        }

    override suspend fun recordBodyCompositionSnapshot(snapshot: org.opensanum.domain.health.BodyCompositionSnapshot) =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                db.insertWithOnConflict(
                    "body_composition_history",
                    null,
                    ContentValues().apply {
                        put("id", snapshot.id)
                        put("recorded_at", snapshot.recordedAt)
                        if (snapshot.weightKg != null) put("weight_kg", snapshot.weightKg) else putNull("weight_kg")
                        if (snapshot.waistCm != null) put("waist_cm", snapshot.waistCm) else putNull("waist_cm")
                        if (snapshot.neckCm != null) put("neck_cm", snapshot.neckCm) else putNull("neck_cm")
                        if (snapshot.hipCm != null) put("hip_cm", snapshot.hipCm) else putNull("hip_cm")
                        if (snapshot.wristCm != null) put("wrist_cm", snapshot.wristCm) else putNull("wrist_cm")
                        if (snapshot.forearmCm != null) put("forearm_cm", snapshot.forearmCm) else putNull("forearm_cm")
                        if (snapshot.bodyFatPercent != null) put("body_fat_pct", snapshot.bodyFatPercent) else putNull("body_fat_pct")
                        put("body_fat_method", snapshot.bodyFatMethod.take(40))
                        if (snapshot.leanBodyMassKg != null) put("lean_mass_kg", snapshot.leanBodyMassKg) else putNull("lean_mass_kg")
                        if (snapshot.fatMassKg != null) put("fat_mass_kg", snapshot.fatMassKg) else putNull("fat_mass_kg")
                        if (snapshot.ffmi != null) put("ffmi", snapshot.ffmi) else putNull("ffmi")
                        put("source", snapshot.source.take(40))
                    },
                    android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                )
                dbHelper.bumpLocalRevision(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

    override suspend fun deleteBodyCompositionSnapshot(id: String) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("body_composition_history", "id = ?", arrayOf(id))
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun listMedications(): List<MedicationRecord> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "medications",
            arrayOf("id", "name", "dosage", "schedule", "source", "status", "user_confirmed", "updated_at"),
            null, null, null, null, "updated_at DESC",
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        MedicationRecord(
                            id = MedicationId(c.getString(0)),
                            name = c.getString(1),
                            dosage = c.getString(2),
                            schedule = c.getString(3),
                            source = c.getString(4),
                            status = MedicationStatus.valueOf(c.getString(5)),
                            userConfirmed = c.getInt(6) != 0,
                            updatedAt = c.getLong(7),
                        ),
                    )
                }
            }
        }
    }

    override suspend fun upsertMedication(record: MedicationRecord) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict("medications", null, ContentValues().apply {
                put("id", record.id.value)
                put("name", record.name)
                put("dosage", record.dosage)
                put("schedule", record.schedule)
                put("source", record.source)
                put("status", record.status.name)
                put("user_confirmed", if (record.userConfirmed) 1 else 0)
                put("updated_at", record.updatedAt)
            }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun deleteMedication(id: MedicationId) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("medications", "id = ?", arrayOf(id.value))
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun getHealthProfile(): UserHealthProfile = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "health_profile",
            arrayOf(
                "sex", "age_years", "height_cm", "weight_kg", "waist_cm", "neck_cm", "hip_cm",
                "wrist_cm", "forearm_cm",
                "skinfold_chest_mm", "skinfold_abdomen_mm", "skinfold_thigh_mm",
                "skinfold_triceps_mm", "skinfold_suprailiac_mm", "skinfold_midaxillary_mm",
                "skinfold_subscapular_mm",
                "ref_body_fat_pct", "ref_body_fat_source", "ref_baseline_est_pct", "preferred_bf_method",
                "blood_type", "allergies_summary", "conditions_summary", "surgeries_history",
                "family_history", "updated_at",
            ),
            "id = ?",
            arrayOf("default"),
            null, null, null,
        ).use { c ->
            if (!c.moveToFirst()) return@withContext UserHealthProfile()
            UserHealthProfile(
                sex = runCatching { BiologicalSex.valueOf(c.getString(0)) }.getOrDefault(BiologicalSex.UNSPECIFIED),
                ageYears = if (c.isNull(1)) null else c.getInt(1),
                heightCm = if (c.isNull(2)) null else c.getDouble(2),
                weightKg = if (c.isNull(3)) null else c.getDouble(3),
                waistCm = if (c.isNull(4)) null else c.getDouble(4),
                neckCm = if (c.isNull(5)) null else c.getDouble(5),
                hipCm = if (c.isNull(6)) null else c.getDouble(6),
                wristCm = if (c.isNull(7)) null else c.getDouble(7),
                forearmCm = if (c.isNull(8)) null else c.getDouble(8),
                skinfoldChestMm = if (c.isNull(9)) null else c.getDouble(9),
                skinfoldAbdomenMm = if (c.isNull(10)) null else c.getDouble(10),
                skinfoldThighMm = if (c.isNull(11)) null else c.getDouble(11),
                skinfoldTricepsMm = if (c.isNull(12)) null else c.getDouble(12),
                skinfoldSuprailiacMm = if (c.isNull(13)) null else c.getDouble(13),
                skinfoldMidaxillaryMm = if (c.isNull(14)) null else c.getDouble(14),
                skinfoldSubscapularMm = if (c.isNull(15)) null else c.getDouble(15),
                referenceBodyFatPercent = if (c.isNull(16)) null else c.getDouble(16),
                referenceBodyFatSource = c.getString(17).orEmpty(),
                referenceBaselineEstimatePercent = if (c.isNull(18)) null else c.getDouble(18),
                preferredBodyFatMethod = runCatching {
                    org.opensanum.domain.health.BodyFatMethodPreference.valueOf(c.getString(19))
                }.getOrDefault(org.opensanum.domain.health.BodyFatMethodPreference.AUTO),
                bloodType = c.getString(20).orEmpty(),
                allergiesSummary = c.getString(21).orEmpty(),
                conditionsSummary = c.getString(22).orEmpty(),
                surgeriesHistory = c.getString(23).orEmpty(),
                familyHistory = c.getString(24).orEmpty(),
                updatedAt = c.getLong(25),
            )
        }
    }

    override suspend fun upsertHealthProfile(profile: UserHealthProfile) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict(
                "health_profile",
                null,
                ContentValues().apply {
                    put("id", "default")
                    put("sex", profile.sex.name)
                    if (profile.ageYears != null) put("age_years", profile.ageYears) else putNull("age_years")
                    if (profile.heightCm != null) put("height_cm", profile.heightCm) else putNull("height_cm")
                    if (profile.weightKg != null) put("weight_kg", profile.weightKg) else putNull("weight_kg")
                    if (profile.waistCm != null) put("waist_cm", profile.waistCm) else putNull("waist_cm")
                    if (profile.neckCm != null) put("neck_cm", profile.neckCm) else putNull("neck_cm")
                    if (profile.hipCm != null) put("hip_cm", profile.hipCm) else putNull("hip_cm")
                    if (profile.wristCm != null) put("wrist_cm", profile.wristCm) else putNull("wrist_cm")
                    if (profile.forearmCm != null) put("forearm_cm", profile.forearmCm) else putNull("forearm_cm")
                    if (profile.skinfoldChestMm != null) put("skinfold_chest_mm", profile.skinfoldChestMm) else putNull("skinfold_chest_mm")
                    if (profile.skinfoldAbdomenMm != null) put("skinfold_abdomen_mm", profile.skinfoldAbdomenMm) else putNull("skinfold_abdomen_mm")
                    if (profile.skinfoldThighMm != null) put("skinfold_thigh_mm", profile.skinfoldThighMm) else putNull("skinfold_thigh_mm")
                    if (profile.skinfoldTricepsMm != null) put("skinfold_triceps_mm", profile.skinfoldTricepsMm) else putNull("skinfold_triceps_mm")
                    if (profile.skinfoldSuprailiacMm != null) put("skinfold_suprailiac_mm", profile.skinfoldSuprailiacMm) else putNull("skinfold_suprailiac_mm")
                    if (profile.skinfoldMidaxillaryMm != null) put("skinfold_midaxillary_mm", profile.skinfoldMidaxillaryMm) else putNull("skinfold_midaxillary_mm")
                    if (profile.skinfoldSubscapularMm != null) put("skinfold_subscapular_mm", profile.skinfoldSubscapularMm) else putNull("skinfold_subscapular_mm")
                    if (profile.referenceBodyFatPercent != null) put("ref_body_fat_pct", profile.referenceBodyFatPercent) else putNull("ref_body_fat_pct")
                    put("ref_body_fat_source", profile.referenceBodyFatSource.trim().take(32))
                    if (profile.referenceBaselineEstimatePercent != null) put("ref_baseline_est_pct", profile.referenceBaselineEstimatePercent) else putNull("ref_baseline_est_pct")
                    put("preferred_bf_method", profile.preferredBodyFatMethod.name)
                    put("blood_type", profile.bloodType.trim().take(16))
                    put("allergies_summary", profile.allergiesSummary.trim().take(500))
                    put("conditions_summary", profile.conditionsSummary.trim().take(500))
                    put("surgeries_history", profile.surgeriesHistory.trim().take(500))
                    put("family_history", profile.familyHistory.trim().take(500))
                    put("updated_at", profile.updatedAt)
                },
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
            )
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun listBodySymptoms(): List<BodySymptomEntry> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "body_symptoms",
            arrayOf("region", "severity", "note", "updated_at"),
            null, null, null, null, "updated_at DESC",
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val region = runCatching { BodyRegion.valueOf(c.getString(0)) }.getOrNull() ?: continue
                    add(
                        BodySymptomEntry(
                            region = region,
                            severity = c.getInt(1).coerceIn(1, 10),
                            note = c.getString(2).orEmpty(),
                            updatedAt = c.getLong(3),
                        ),
                    )
                }
            }
        }
    }

    override suspend fun upsertBodySymptom(entry: BodySymptomEntry) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict(
                "body_symptoms",
                null,
                ContentValues().apply {
                    put("region", entry.region.name)
                    put("severity", entry.severity.coerceIn(1, 10))
                    put("note", entry.note.trim().take(300))
                    put("updated_at", entry.updatedAt)
                },
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
            )
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun deleteBodySymptom(region: BodyRegion) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("body_symptoms", "region = ?", arrayOf(region.name))
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun listMemoryItems(onlyEnabled: Boolean): List<MemoryItem> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "memory_items",
            arrayOf("id", "category", "content", "source", "enabled", "updated_at"),
            if (onlyEnabled) "enabled = 1" else null, null, null, null, "updated_at DESC",
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(MemoryItem(MemoryId(c.getString(0)), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) != 0, c.getLong(5)))
                }
            }
        }
    }

    override suspend fun upsertMemoryItem(item: MemoryItem) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict("memory_items", null, ContentValues().apply {
                put("id", item.id.value)
                put("category", item.category)
                put("content", item.content)
                put("source", item.source)
                put("enabled", if (item.enabled) 1 else 0)
                put("updated_at", item.updatedAt)
            }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun deleteMemoryItem(id: MemoryId) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.delete("memory_items", "id = ?", arrayOf(id.value))
        Unit
    }

    override suspend fun purgeAllMemory() = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.delete("memory_items", null, null)
        Unit
    }

    override suspend fun listConsents(): List<ConsentRecord> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "consent_records",
            arrayOf("purpose", "granted", "updated_at"),
            null, null, null, null, "purpose ASC",
        ).use { c ->
            buildList { while (c.moveToNext()) add(ConsentRecord(c.getString(0), c.getInt(1) != 0, c.getLong(2))) }
        }
    }

    override suspend fun setConsent(purpose: String, granted: Boolean, updatedAt: Long) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.insertWithOnConflict("consent_records", null, ContentValues().apply {
            put("purpose", purpose)
            put("granted", if (granted) 1 else 0)
            put("updated_at", updatedAt)
        }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        Unit
    }

    override suspend fun listPendingProposals(nowMillis: Long): List<PendingProposal> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "pending_proposals",
            arrayOf("id", "principal_label", "kind", "title", "summary", "payload_json", "payload_hash", "created_at", "expires_at", "status"),
            "status = 'PENDING' AND expires_at > ?", arrayOf(nowMillis.toString()), null, null, "created_at DESC",
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        PendingProposal(
                            id = ProposalId(c.getString(0)),
                            principalLabel = c.getString(1),
                            kind = ProposalKind.valueOf(c.getString(2)),
                            title = c.getString(3),
                            summary = c.getString(4),
                            payloadJson = c.getString(5),
                            payloadHash = c.getString(6),
                            createdAt = c.getLong(7),
                            expiresAt = c.getLong(8),
                            status = ProposalStatus.valueOf(c.getString(9)),
                        ),
                    )
                }
            }
        }
    }

    override suspend fun createProposal(proposal: PendingProposal) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.insertOrThrow("pending_proposals", null, ContentValues().apply {
            put("id", proposal.id.value)
            put("principal_label", proposal.principalLabel)
            put("kind", proposal.kind.name)
            put("title", proposal.title)
            put("summary", proposal.summary)
            put("payload_json", proposal.payloadJson)
            put("payload_hash", proposal.payloadHash)
            put("created_at", proposal.createdAt)
            put("expires_at", proposal.expiresAt)
            put("status", proposal.status.name)
        })
        Unit
    }

    override suspend fun updateProposalStatus(id: ProposalId, status: ProposalStatus) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.update("pending_proposals", ContentValues().apply {
            put("status", status.name)
        }, "id = ?", arrayOf(id.value))
        Unit
    }

    override suspend fun recordAudit(entry: AccessAuditEntry) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.insert("access_audit", null, ContentValues().apply {
            put("id", entry.id.ifBlank { UUID.randomUUID().toString() })
            put("timestamp", entry.timestamp)
            put("principal_label", entry.principalLabel)
            put("action", entry.action)
            put("required_scope", entry.requiredScope)
            put("outcome", entry.outcome.name)
            put("resource_count", entry.resourceCount)
        })
        // Bound audit log to last 500 rows
        dbHelper.writableDatabase.execSQL(
            "DELETE FROM access_audit WHERE id NOT IN (SELECT id FROM access_audit ORDER BY timestamp DESC LIMIT 500)",
        )
    }

    override suspend fun listRecentAudit(limit: Int): List<AccessAuditEntry> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "access_audit",
            arrayOf("id", "timestamp", "principal_label", "action", "required_scope", "outcome", "resource_count"),
            null, null, null, null, "timestamp DESC", limit.toString(),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        AccessAuditEntry(
                            id = c.getString(0),
                            timestamp = c.getLong(1),
                            principalLabel = c.getString(2),
                            action = c.getString(3),
                            requiredScope = c.getString(4),
                            outcome = AuditOutcome.valueOf(c.getString(5)),
                            resourceCount = c.getInt(6),
                        ),
                    )
                }
            }
        }
    }

    override suspend fun clearAudit() = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.delete("access_audit", null, null)
        Unit
    }

    private fun Cursor.toObs() = HealthObservation(
        id = ObservationId(getString(0)),
        code = getString(1),
        label = getString(2),
        rawValue = getString(3),
        numericValue = getString(4)?.let { runCatching { BigDecimal(it) }.getOrNull() },
        unit = getString(5),
        referenceRange = getString(6),
        source = getString(7),
        verificationStatus = VerificationStatus.valueOf(getString(8)),
        evidenceId = getString(9),
        observedAt = getLong(10),
    )

    private fun HealthObservation.toContentValues() = ContentValues().apply {
        put("id", id.value)
        put("code", code)
        put("label", label)
        put("raw_value", rawValue)
        put("numeric_value", numericValue?.toPlainString())
        put("unit", unit)
        put("reference_range", referenceRange)
        put("source", source)
        put("verification_status", verificationStatus.name)
        put("evidence_id", evidenceId)
        put("observed_at", observedAt)
    }

    private companion object {
        val OBS_COLS = arrayOf(
            "id", "code", "label", "raw_value", "numeric_value", "unit",
            "reference_range", "source", "verification_status", "evidence_id", "observed_at",
        )
    }
}
