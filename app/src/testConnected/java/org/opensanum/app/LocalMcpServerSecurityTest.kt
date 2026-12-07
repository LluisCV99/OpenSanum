package org.opensanum.app

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opensanum.application.inference.GenerationCoordinator
import org.opensanum.application.interoperability.AuthorizationService
import org.opensanum.application.interoperability.McpRequestHandler
import org.opensanum.application.retrieval.HybridRetriever
import org.opensanum.application.tools.ToolInvoker
import org.opensanum.domain.common.Clock
import org.opensanum.domain.common.ConversationId
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.GenerationId
import org.opensanum.domain.common.GrantId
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
import org.opensanum.domain.conversation.ToolTraceEntry
import org.opensanum.domain.documents.DocumentIndexPort
import org.opensanum.domain.documents.DocumentOcrStatus
import org.opensanum.domain.documents.DocumentPage
import org.opensanum.domain.documents.DocumentRepository
import org.opensanum.domain.documents.DocumentSearchMatch
import org.opensanum.domain.documents.EvidenceSpan
import org.opensanum.domain.documents.HealthDocument
import org.opensanum.domain.health.ConsentRecord
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.HealthRepository
import org.opensanum.domain.health.MedicationRecord
import org.opensanum.domain.health.MemoryItem
import org.opensanum.domain.health.MemoryRepository
import org.opensanum.domain.health.PendingProposal
import org.opensanum.domain.health.ProposalRepository
import org.opensanum.domain.health.ProposalStatus
import org.opensanum.domain.inference.AttemptStatus
import org.opensanum.domain.inference.BackendPreference
import org.opensanum.domain.inference.EngineState
import org.opensanum.domain.inference.InferenceBackend
import org.opensanum.domain.inference.InferenceEngine
import org.opensanum.domain.inference.InferenceEvent
import org.opensanum.domain.inference.InferenceRequest
import org.opensanum.domain.inference.InferenceSession
import org.opensanum.domain.inference.ModelInstallState
import org.opensanum.domain.inference.ModelRepository
import org.opensanum.domain.interoperability.AccessAuditEntry
import org.opensanum.domain.interoperability.AccessScope
import org.opensanum.domain.interoperability.AuditRepository
import org.opensanum.domain.interoperability.IntegrationGrant
import org.opensanum.domain.safety.RiskLevel

class LocalMcpServerSecurityTest {

    @Test
    fun enforcesHostOriginTokenAndScopeIsolationOverRealLoopbackHttp() {
        val now = System.currentTimeMillis()
        val grant = IntegrationGrant(
            id = GrantId.random(),
            clientLabel = "Test",
            scopes = setOf(AccessScope.STATUS_READ),
            createdAt = now,
            expiresAt = now + TimeUnit.MINUTES.toMillis(5),
        )
        val clock = object : Clock { override fun nowMillis(): Long = System.currentTimeMillis() }
        val auditRepo = object : AuditRepository {
            override suspend fun recordAudit(entry: AccessAuditEntry) {}
            override suspend fun listRecentAudit(limit: Int): List<AccessAuditEntry> = emptyList()
            override suspend fun clearAudit() {}
        }
        val docRepo = object : DocumentRepository, DocumentIndexPort {
            override suspend fun listDocuments(): List<HealthDocument> = emptyList()
            override suspend fun getDocument(id: DocumentId): HealthDocument? = null
            override suspend fun updateOcrStatus(id: DocumentId, status: DocumentOcrStatus, pageCount: Int?) {}
            override suspend fun addTag(id: DocumentId, tag: String) {}
            override suspend fun deleteDocument(id: DocumentId) {}
            override suspend fun getPages(documentId: DocumentId): List<DocumentPage> = emptyList()
            override suspend fun getEvidenceSpans(documentId: DocumentId): List<EvidenceSpan> = emptyList()
            override suspend fun listAllEvidenceSpans(limit: Int): List<EvidenceSpan> = emptyList()
            override suspend fun searchLexical(query: String, limit: Int): List<DocumentSearchMatch> = emptyList()
        }
        val healthRepo = object : HealthRepository, MemoryRepository, ProposalRepository {
            override suspend fun listObservations(labelFilter: String?, fromMillis: Long?, toMillis: Long?): List<HealthObservation> = emptyList()
            override suspend fun addManualObservation(label: String, rawValue: String, unit: String, referenceRange: String, observedAt: Long?): HealthObservation = error("unused")
            override suspend fun upsertImportedObservations(entries: List<HealthObservation>) {}
            override suspend fun deleteObservation(id: ObservationId) {}
            override suspend fun deleteImportedBySourcePrefix(prefix: String): Int = 0
            override suspend fun listMedications(): List<MedicationRecord> = emptyList()
            override suspend fun upsertMedication(record: MedicationRecord) {}
            override suspend fun deleteMedication(id: MedicationId) {}
            override suspend fun listMemoryItems(onlyEnabled: Boolean): List<MemoryItem> = emptyList()
            override suspend fun upsertMemoryItem(item: MemoryItem) {}
            override suspend fun deleteMemoryItem(id: MemoryId) {}
            override suspend fun purgeAllMemory() {}
            override suspend fun listConsents(): List<ConsentRecord> = emptyList()
            override suspend fun setConsent(purpose: String, granted: Boolean, updatedAt: Long) {}
            override suspend fun listPendingProposals(nowMillis: Long): List<PendingProposal> = emptyList()
            override suspend fun createProposal(proposal: PendingProposal) {}
            override suspend fun updateProposalStatus(id: ProposalId, status: ProposalStatus) {}
        }
        val convRepo = object : ConversationRepository {
            override suspend fun listConversations(): List<Conversation> = emptyList()
            override suspend fun getConversation(id: ConversationId): Conversation? = null
            override suspend fun createConversation(conversation: Conversation) {}
            override suspend fun renameConversation(id: ConversationId, title: String, updatedAt: Long) {}
            override suspend fun setMemoryEnabled(id: ConversationId, enabled: Boolean, updatedAt: Long) {}
            override suspend fun setActiveLeaf(id: ConversationId, leafMessageId: MessageId?, updatedAt: Long) {}
            override suspend fun deleteConversation(id: ConversationId) {}
            override suspend fun getMessages(conversationId: ConversationId): List<ChatMessage> = emptyList()
            override suspend fun getMessage(id: MessageId): ChatMessage? = null
            override suspend fun insertTurnMessages(conversationId: ConversationId, userMessage: ChatMessage?, assistantPlaceholder: ChatMessage, attempt: GenerationAttempt) {}
            override suspend fun updateAssistantContent(messageId: MessageId, text: String, status: AttemptStatus, riskLevel: RiskLevel, citations: List<CitationRef>, toolTraces: List<ToolTraceEntry>, updatedAt: Long) {}
            override suspend fun updateAttempt(attempt: GenerationAttempt) {}
            override suspend fun claimQueuedAttempt(attemptId: GenerationId, nowMillis: Long): Boolean = false
            override suspend fun listNonTerminalAttempts(): List<GenerationAttempt> = emptyList()
            override suspend fun searchMessages(query: String, limit: Int): List<ChatMessage> = emptyList()
        }
        val modelRepo = object : ModelRepository {
            override val installState: StateFlow<ModelInstallState> = MutableStateFlow(ModelInstallState.Installed)
            override fun isInstalled(): Boolean = true
            override fun hasBundledModel(): Boolean = false
            override fun modelFilePath(): String = ""
            override suspend fun installBundled() {}
            override suspend fun verifyIntegrity(): Boolean = true
            override suspend fun deleteInstalledWeights() {}
        }
        val engine = object : InferenceEngine {
            override val state: StateFlow<EngineState> = MutableStateFlow(EngineState.Ready(InferenceBackend.CPU, 2048))
            override suspend fun initialize(preference: BackendPreference): EngineState = state.value
            override suspend fun openSession(): InferenceSession = object : InferenceSession {
                override fun generate(request: InferenceRequest): Flow<InferenceEvent> = emptyFlow()
                override suspend fun cancel() {}
                override suspend fun close() {}
            }
            override suspend fun release() {}
        }

        val auth = AuthorizationService(auditRepo, clock, { false }, { grant })
        val invoker = ToolInvoker(auth, docRepo, docRepo, HybridRetriever(docRepo), healthRepo, healthRepo, clock)
        val coord = GenerationCoordinator(engine, convRepo, docRepo, healthRepo, healthRepo, HybridRetriever(docRepo), clock)
        val handler = McpRequestHandler(modelRepo, invoker, auth, coord, clock) { grant }

        val token = "test-secret-token-123456"
        val server = LocalMcpServer(handler, token)
        server.start(5000, true)
        try {
            val baseUrl = "http://127.0.0.1:${server.listeningPort}/mcp"

            // 1. Missing token -> 401
            val unauth = post(baseUrl, """{"jsonrpc":"2.0","id":1,"method":"ping"}""", token = null)
            assertEquals(401, unauth.first)

            // 2. Origin header present -> 403 (using raw Socket because HttpURLConnection strips Origin)
            val evilOrigin = rawPost(
                port = server.listeningPort,
                hostHeader = "127.0.0.1:${server.listeningPort}",
                body = """{"jsonrpc":"2.0","id":1,"method":"ping"}""",
                token = token,
                origin = "https://evil.example",
            )
            assertEquals(403, evilOrigin)

            // 2b. DNS-rebinding Host header -> 403
            val evilHost = rawPost(
                port = server.listeningPort,
                hostHeader = "evil.example:1234",
                body = """{"jsonrpc":"2.0","id":1,"method":"ping"}""",
                token = token,
            )
            assertEquals(403, evilHost)

            // 3. Valid initialize -> 200
            val init = post(baseUrl, """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25"}}""", token = token)
            assertEquals(200, init.first)
            assertTrue(init.second.contains("OpenSanum"))

            // 4. tools/list -> only get_model_status
            val list = post(baseUrl, """{"jsonrpc":"2.0","id":2,"method":"tools/list"}""", token = token)
            assertEquals(200, list.first)
            val tools = JSONObject(list.second).getJSONObject("result").getJSONArray("tools")
            assertEquals(1, tools.length())
            assertEquals("get_model_status", tools.getJSONObject(0).getString("name"))
        } finally {
            server.stop()
        }
    }

    private fun rawPost(
        port: Int,
        hostHeader: String,
        body: String,
        token: String,
        origin: String? = null,
    ): Int {
        val bytes = body.toByteArray(Charsets.UTF_8)
        return java.net.Socket("127.0.0.1", port).use { socket ->
            val out = socket.getOutputStream().bufferedWriter(Charsets.UTF_8)
            out.write("POST /mcp HTTP/1.1\r\n")
            out.write("Host: $hostHeader\r\n")
            out.write("Content-Type: application/json\r\n")
            out.write("Content-Length: ${bytes.size}\r\n")
            out.write("Authorization: Bearer $token\r\n")
            if (origin != null) out.write("Origin: $origin\r\n")
            out.write("Connection: close\r\n\r\n")
            out.write(body)
            out.flush()
            val statusLine = socket.getInputStream().bufferedReader(Charsets.UTF_8).readLine().orEmpty()
            statusLine.split(" ").getOrNull(1)?.toIntOrNull() ?: 0
        }
    }

    private fun post(
        url: String,
        body: String,
        token: String?,
        origin: String? = null,
    ): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
            if (origin != null) setRequestProperty("Origin", origin)
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        return code to text
    }
}
