package org.opensanum.application

import java.math.BigDecimal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opensanum.application.agent.AgentProposalParser
import org.opensanum.application.agent.ProposalConfirmationService
import org.opensanum.application.backup.BackupMergeEngine
import org.opensanum.application.backup.MergeableRecord
import org.opensanum.application.inference.GenerationCoordinator
import org.opensanum.application.inference.StreamingTextAccumulator
import org.opensanum.application.interoperability.AuthorizationService
import org.opensanum.application.interoperability.McpRequestHandler
import org.opensanum.application.retrieval.EvidenceResolver
import org.opensanum.application.retrieval.HybridRetriever
import org.opensanum.application.tools.ToolInvoker
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.AssistantLanguagePolicy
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
import org.opensanum.domain.conversation.MessageRole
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
import org.opensanum.domain.health.VerificationStatus
import org.opensanum.domain.inference.AttemptStatus
import org.opensanum.domain.inference.BackendPreference
import org.opensanum.domain.inference.EngineState
import org.opensanum.domain.inference.InferenceBackend
import org.opensanum.domain.inference.InferenceEngine
import org.opensanum.domain.inference.InferenceEvent
import org.opensanum.domain.inference.InferenceMetrics
import org.opensanum.domain.inference.InferenceRequest
import org.opensanum.domain.inference.InferenceSession
import org.opensanum.domain.inference.ModelInstallState
import org.opensanum.domain.inference.ModelRepository
import org.opensanum.domain.interoperability.AccessAuditEntry
import org.opensanum.domain.interoperability.AccessScope
import org.opensanum.domain.interoperability.AuditRepository
import org.opensanum.domain.interoperability.IntegrationGrant
import org.opensanum.domain.interoperability.Principal
import org.opensanum.domain.safety.RiskLevel

private class FakeClock(var now: Long = 1_000_000L) : Clock {
    override fun nowMillis(): Long = now
}

private class FakeConversationRepo : ConversationRepository {
    val conversations = linkedMapOf<ConversationId, Conversation>()
    val messages = linkedMapOf<MessageId, ChatMessage>()
    val attempts = linkedMapOf<GenerationId, GenerationAttempt>()

    override suspend fun listConversations(): List<Conversation> = conversations.values.toList()
    override suspend fun getConversation(id: ConversationId): Conversation? = conversations[id]
    override suspend fun createConversation(conversation: Conversation) { conversations[conversation.id] = conversation }
    override suspend fun renameConversation(id: ConversationId, title: String, updatedAt: Long) {
        conversations[id]?.let { conversations[id] = it.copy(title = title, updatedAt = updatedAt) }
    }
    override suspend fun setMemoryEnabled(id: ConversationId, enabled: Boolean, updatedAt: Long) {
        conversations[id]?.let { conversations[id] = it.copy(memoryEnabled = enabled, updatedAt = updatedAt) }
    }
    override suspend fun setActiveLeaf(id: ConversationId, leafMessageId: MessageId?, updatedAt: Long) {
        conversations[id]?.let { conversations[id] = it.copy(activeLeafMessageId = leafMessageId, updatedAt = updatedAt) }
    }
    override suspend fun deleteConversation(id: ConversationId) { conversations.remove(id) }
    override suspend fun getMessages(conversationId: ConversationId): List<ChatMessage> =
        messages.values.filter { it.conversationId == conversationId }.sortedBy { it.createdAt }
    override suspend fun getMessage(id: MessageId): ChatMessage? = messages[id]
    override suspend fun insertTurnMessages(
        conversationId: ConversationId,
        userMessage: ChatMessage?,
        assistantPlaceholder: ChatMessage,
        attempt: GenerationAttempt,
    ) {
        if (userMessage != null) messages[userMessage.id] = userMessage
        messages[assistantPlaceholder.id] = assistantPlaceholder
        attempts[attempt.id] = attempt
    }
    override suspend fun updateAssistantContent(
        messageId: MessageId,
        text: String,
        status: AttemptStatus,
        riskLevel: RiskLevel,
        citations: List<CitationRef>,
        toolTraces: List<ToolTraceEntry>,
        updatedAt: Long,
    ) {
        messages[messageId]?.let {
            messages[messageId] = it.copy(text = text, status = status, riskLevel = riskLevel, citations = citations, toolTraces = toolTraces)
        }
    }
    override suspend fun updateAttempt(attempt: GenerationAttempt) { attempts[attempt.id] = attempt }
    override suspend fun claimQueuedAttempt(attemptId: GenerationId, nowMillis: Long): Boolean {
        val a = attempts[attemptId] ?: return false
        if (a.status != AttemptStatus.QUEUED) return false
        attempts[attemptId] = a.copy(status = AttemptStatus.PREPARING, updatedAt = nowMillis)
        return true
    }
    override suspend fun listNonTerminalAttempts(): List<GenerationAttempt> =
        attempts.values.filter { !it.status.isTerminal }
    override suspend fun searchMessages(query: String, limit: Int): List<ChatMessage> =
        messages.values.filter { it.text.contains(query, ignoreCase = true) }.take(limit)
}

private class FakeDocRepo : DocumentRepository, DocumentIndexPort {
    val docs = linkedMapOf<DocumentId, HealthDocument>()
    val spans = mutableListOf<EvidenceSpan>()
    val pages = mutableListOf<DocumentPage>()

    override suspend fun listDocuments(): List<HealthDocument> = docs.values.toList()
    override suspend fun getDocument(id: DocumentId): HealthDocument? = docs[id]
    override suspend fun updateOcrStatus(id: DocumentId, status: DocumentOcrStatus, pageCount: Int?) {}
    override suspend fun addTag(id: DocumentId, tag: String) {}
    override suspend fun deleteDocument(id: DocumentId) { docs.remove(id) }
    override suspend fun getPages(documentId: DocumentId): List<DocumentPage> = pages.filter { it.documentId == documentId }
    override suspend fun getEvidenceSpans(documentId: DocumentId): List<EvidenceSpan> = spans.filter { it.documentId == documentId }
    override suspend fun listAllEvidenceSpans(limit: Int): List<EvidenceSpan> = spans.take(limit)
    override suspend fun searchLexical(query: String, limit: Int): List<DocumentSearchMatch> =
        spans.filter { it.excerpt.contains(query, ignoreCase = true) }.take(limit).map {
            DocumentSearchMatch(it.documentId, it.documentName, it.pageNumber, it.excerpt)
        }
}

private class FakeHealthRepo : HealthRepository, MemoryRepository, ProposalRepository {
    val obs = mutableListOf<HealthObservation>()
    val meds = mutableListOf<MedicationRecord>()
    val memory = mutableListOf<MemoryItem>()
    val proposals = mutableListOf<PendingProposal>()

    override suspend fun listObservations(labelFilter: String?, fromMillis: Long?, toMillis: Long?): List<HealthObservation> =
        obs.filter { labelFilter == null || it.label.equals(labelFilter, ignoreCase = true) }
    override suspend fun addManualObservation(label: String, rawValue: String, unit: String, referenceRange: String, observedAt: Long?): HealthObservation {
        val o = HealthObservation(ObservationId.random(), label.lowercase(), label, rawValue, rawValue.toBigDecimalOrNull(), unit, referenceRange, "manual", VerificationStatus.CONFIRMED, null, observedAt ?: 100L)
        obs.add(o)
        return o
    }
    override suspend fun upsertImportedObservations(entries: List<HealthObservation>) { obs.addAll(entries) }
    override suspend fun deleteObservation(id: ObservationId) { obs.removeAll { it.id == id } }
    override suspend fun deleteImportedBySourcePrefix(prefix: String): Int = 0
    override suspend fun listMedications(): List<MedicationRecord> = meds
    override suspend fun upsertMedication(record: MedicationRecord) { meds.add(record) }
    override suspend fun deleteMedication(id: MedicationId) { meds.removeAll { it.id == id } }
    override suspend fun listMemoryItems(onlyEnabled: Boolean): List<MemoryItem> = memory.filter { !onlyEnabled || it.enabled }
    override suspend fun upsertMemoryItem(item: MemoryItem) { memory.add(item) }
    override suspend fun deleteMemoryItem(id: MemoryId) { memory.removeAll { it.id == id } }
    override suspend fun purgeAllMemory() { memory.clear() }
    override suspend fun listConsents(): List<ConsentRecord> = emptyList()
    override suspend fun setConsent(purpose: String, granted: Boolean, updatedAt: Long) {}
    override suspend fun listPendingProposals(nowMillis: Long): List<PendingProposal> = proposals.filter { it.status == ProposalStatus.PENDING }
    override suspend fun createProposal(proposal: PendingProposal) { proposals.add(proposal) }
    override suspend fun updateProposalStatus(id: ProposalId, status: ProposalStatus) {}
}

private class FakeAuditRepo : AuditRepository {
    val entries = mutableListOf<AccessAuditEntry>()
    override suspend fun recordAudit(entry: AccessAuditEntry) { entries.add(entry) }
    override suspend fun listRecentAudit(limit: Int): List<AccessAuditEntry> = entries.takeLast(limit)
    override suspend fun clearAudit() { entries.clear() }
}

private class FakeModelRepo(var installed: Boolean = true) : ModelRepository {
    override val installState: StateFlow<ModelInstallState> = MutableStateFlow(ModelInstallState.Installed)
    override fun isInstalled(): Boolean = installed
    override fun hasBundledModel(): Boolean = true
    override fun modelFilePath(): String = "/tmp/model.litertlm"
    override suspend fun installBundled() {}
    override suspend fun verifyIntegrity(): Boolean = installed
    override suspend fun deleteInstalledWeights() { installed = false }
}

private class FakeEngine(private val eventsToEmit: List<InferenceEvent>) : InferenceEngine {
    override val state: StateFlow<EngineState> = MutableStateFlow(EngineState.Ready(InferenceBackend.GPU, 8192))
    override suspend fun initialize(preference: BackendPreference): EngineState = state.value
    override suspend fun openSession(): InferenceSession = object : InferenceSession {
        override fun generate(request: InferenceRequest): Flow<InferenceEvent> = flow {
            eventsToEmit.forEach { emit(it) }
        }
        override suspend fun cancel() {}
        override suspend fun close() {}
    }
    override suspend fun release() {}
}

class ApplicationSuiteTest {

    @Test
    fun streamingAccumulatorEnforcesMonotonicityAndTerminalSeal() {
        val acc = StreamingTextAccumulator()
        assertTrue(acc.append(0, "Hello "))
        assertFalse(acc.append(0, "dup "))
        assertTrue(acc.append(1, "world"))
        acc.markTerminal()
        assertFalse(acc.append(2, " late"))
        assertEquals("Hello world", acc.snapshot())
    }

    @Test
    fun generationCoordinatorCompletesAndResolvesCitationsAndReconcilesAbandoned() = runTest {
        val clock = FakeClock()
        val convRepo = FakeConversationRepo()
        val docRepo = FakeDocRepo()
        val docId = DocumentId.random()
        docRepo.docs[docId] = HealthDocument(docId, "labs.pdf", "application/pdf", 1024, "abc", 1, DocumentOcrStatus.INDEXED, emptyList(), 100L)
        docRepo.spans += EvidenceSpan("ev1", docId, "labs.pdf", 0, 0, 20, "Ferritin 45 ng/mL", "abc", "1.0")
        val healthRepo = FakeHealthRepo()

        val convId = ConversationId.random()
        convRepo.createConversation(Conversation(convId, "Labs", true, null, 100L, 100L))

        val engine = FakeEngine(
            listOf(
                InferenceEvent.Started,
                InferenceEvent.TextDelta(0, "Your ferritin is 45 ng/mL [E1]."),
                InferenceEvent.TextDelta(1, " Also see [E99]."),
                InferenceEvent.Completed(InferenceMetrics(InferenceBackend.GPU, 100, 50, 20, 10, 25.0)),
            ),
        )
        val coordinator = GenerationCoordinator(
            engine = engine,
            conversationRepository = convRepo,
            documentRepository = docRepo,
            healthRepository = healthRepo,
            memoryRepository = healthRepo,
            hybridRetriever = HybridRetriever(docRepo),
            clock = clock,
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined,
        )

        val genId = coordinator.submitUserTurn(
            conversationId = convId,
            prompt = "ferritin",
            parentMessageId = null,
            attachmentDocIds = emptyList(),
            uiLocale = AppLocale.EN,
            languagePolicy = AssistantLanguagePolicy.FollowUi,
            backendPreference = BackendPreference.AUTO_GPU_FALLBACK_CPU,
            memoryEnabled = true,
            idempotencyKey = "key-1",
        )
        assertNotNull(genId)
        val attempt = convRepo.attempts[genId]!!
        assertEquals(AttemptStatus.COMPLETED, attempt.status)

        val msgs = convRepo.getMessages(convId)
        val assistantMsg = msgs.last()
        assertEquals(AttemptStatus.COMPLETED, assistantMsg.status)
        assertEquals(1, assistantMsg.citations.size)
        assertEquals("E1", assistantMsg.citations.first().evidenceId)
        assertEquals(RiskLevel.CAUTION, assistantMsg.riskLevel) // [E99] was unverified

        // Reconcile abandoned attempt
        val abandonedGen = GenerationId.random()
        val abandonedMsg = MessageId.random()
        convRepo.insertTurnMessages(
            convId,
            null,
            ChatMessage(abandonedMsg, convId, null, MessageRole.ASSISTANT, "partial", AttemptStatus.GENERATING, createdAt = 200L),
            GenerationAttempt(abandonedGen, convId, abandonedMsg, abandonedMsg, AttemptStatus.GENERATING, 0L, createdAt = 200L, updatedAt = 200L),
        )
        coordinator.reconcileAbandonedAttempts()
        assertEquals(AttemptStatus.INTERRUPTED, convRepo.attempts[abandonedGen]!!.status)
    }

    @Test
    fun hybridRetrieverRespectsAllowedDocumentsAndEvidenceResolverRejectsUnknown() = runTest {
        val docRepo = FakeDocRepo()
        val d1 = DocumentId.random()
        val d2 = DocumentId.random()
        docRepo.spans += EvidenceSpan("s1", d1, "doc1.pdf", 0, 0, 30, "Hemoglobin 14.1 g/dL", "h1", "1.0")
        docRepo.spans += EvidenceSpan("s2", d2, "doc2.pdf", 0, 0, 30, "Hemoglobin 11.2 g/dL", "h2", "1.0")

        val retriever = HybridRetriever(docRepo)
        val filtered = retriever.retrieve("hemoglobin", allowedDocumentIds = setOf(d1), maxSpans = 5)
        assertEquals(1, filtered.size)
        assertEquals(d1, filtered.first().documentId)

        val resolved = EvidenceResolver.resolve("Value [E1] and [E2]", mapOf("E1" to filtered.first()))
        assertEquals(1, resolved.verifiedCitations.size)
        assertEquals(listOf("E2"), resolved.unverifiedIds)
    }

    @Test
    fun toolInvokerConvertsUnitsComputesExactStatsAndCreatesProposalsWithoutWritingObs() = runTest {
        val clock = FakeClock()
        val audit = FakeAuditRepo()
        val docRepo = FakeDocRepo()
        val healthRepo = FakeHealthRepo()
        healthRepo.obs += HealthObservation(ObservationId.random(), "weight", "Weight", "70.0", BigDecimal("70.0"), "kg", "", "manual", VerificationStatus.CONFIRMED, null, 100L)
        healthRepo.obs += HealthObservation(ObservationId.random(), "weight", "Weight", "72.0", BigDecimal("72.0"), "kg", "", "manual", VerificationStatus.CONFIRMED, null, 200L)

        val auth = AuthorizationService(audit, clock, isAppLocked = { false }, activeGrantProvider = { null })
        val invoker = ToolInvoker(auth, docRepo, docRepo, HybridRetriever(docRepo), healthRepo, healthRepo, clock)

        val conv = invoker.invoke(Principal.LocalModel, "convert_units", JSONObject().put("value", 100).put("fromUnit", "kg").put("toUnit", "lb"))
        assertTrue(conv.ok)
        assertTrue(conv.structuredJson.getString("convertedValue").startsWith("220.46"))

        val badConv = invoker.invoke(Principal.LocalModel, "convert_units", JSONObject().put("value", 10).put("fromUnit", "kg").put("toUnit", "c"))
        assertFalse(badConv.ok)

        val stats = invoker.invoke(Principal.LocalModel, "calculate_statistics", JSONObject().put("label", "Weight"))
        assertTrue(stats.ok)
        assertEquals(2, stats.structuredJson.getInt("count"))
        assertEquals("71", stats.structuredJson.getString("mean"))
        assertEquals("2", stats.structuredJson.getString("latestDelta"))

        val proposal = invoker.invoke(Principal.LocalModel, "propose_health_record", JSONObject().put("label", "Glucose").put("value", "95").put("unit", "mg/dL"))
        assertTrue(proposal.ok)
        assertEquals(1, healthRepo.proposals.size)
        assertEquals(2, healthRepo.obs.size) // Not written directly!
    }

    @Test
    fun mcpHandlerDeniesByDefaultAndAllowsGrantedToolsWithZeroPhiInAudit() = runTest {
        val clock = FakeClock()
        val audit = FakeAuditRepo()
        val docRepo = FakeDocRepo()
        val healthRepo = FakeHealthRepo()
        healthRepo.obs += HealthObservation(ObservationId.random(), "glucose", "Glucose", "98", BigDecimal("98"), "mg/dL", "70-99", "manual", VerificationStatus.CONFIRMED, null, 100L)

        var grant: IntegrationGrant? = IntegrationGrant(
            id = GrantId.random(),
            clientLabel = "TestInspector",
            scopes = setOf(AccessScope.STATUS_READ),
            createdAt = clock.now,
            expiresAt = clock.now + 600_000L,
        )
        val auth = AuthorizationService(audit, clock, isAppLocked = { false }, activeGrantProvider = { grant })
        val invoker = ToolInvoker(auth, docRepo, docRepo, HybridRetriever(docRepo), healthRepo, healthRepo, clock)
        val convRepo = FakeConversationRepo()
        val coordinator = GenerationCoordinator(FakeEngine(emptyList()), convRepo, docRepo, healthRepo, healthRepo, HybridRetriever(docRepo), clock)
        val handler = McpRequestHandler(FakeModelRepo(true), invoker, auth, coordinator, clock) { grant }

        val list1 = handler.handle(JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", "tools/list"))!!
        val tools1 = list1.getJSONObject("result").getJSONArray("tools")
        assertEquals(1, tools1.length())
        assertEquals("get_model_status", tools1.getJSONObject(0).getString("name"))

        // Health read denied without scope
        val denied = handler.handle(
            JSONObject().put("jsonrpc", "2.0").put("id", 2).put("method", "tools/call")
                .put("params", JSONObject().put("name", "get_health_observations").put("arguments", JSONObject())),
        )!!
        assertEquals(-32001, denied.getJSONObject("error").getInt("code"))

        // Grant HEALTH_READ -> allowed
        grant = grant!!.copy(scopes = setOf(AccessScope.STATUS_READ, AccessScope.HEALTH_READ))
        val allowed = handler.handle(
            JSONObject().put("jsonrpc", "2.0").put("id", 3).put("method", "tools/call")
                .put("params", JSONObject().put("name", "get_health_observations").put("arguments", JSONObject())),
        )!!
        val text = allowed.getJSONObject("result").getJSONObject("structuredContent").toString()
        assertTrue(text.contains("Glucose"))

        // Audit contains NO PHI
        assertTrue(audit.entries.none { it.action.contains("98") || it.principalLabel.contains("Glucose") })
    }

    @Test
    fun backupMergeEngineDeduplicatesRemapsConflictsAndDetectsRevisionDrift() {
        assertFalse(BackupMergeEngine.verifyRevisionUnchanged(4L, 5L))
        assertTrue(BackupMergeEngine.verifyRevisionUnchanged(5L, 5L))

        val existing = listOf(
            MergeableRecord("id-1", "hash-a"),
            MergeableRecord("id-2", "hash-b"),
        )
        val incoming = listOf(
            MergeableRecord("id-1", "hash-a"), // identical -> dedup
            MergeableRecord("id-2", "hash-DIFFERENT"), // conflict -> remap
            MergeableRecord("id-3", "hash-c"), // new -> insert
        )
        val firstRun = BackupMergeEngine.resolveMerge(existing, incoming)
        assertEquals(1, firstRun.deduplicatedCount)
        assertEquals(1, firstRun.conflictCount)
        assertEquals(2, firstRun.insertedIds.size)
        val remappedId = firstRun.idMapping.getValue("id-2")
        assertTrue(remappedId != "id-2")

        // Simulate crash after inserting remappedId, then resume with priorMapping
        val afterPartial = existing + MergeableRecord(remappedId, "hash-DIFFERENT")
        val resumed = BackupMergeEngine.resolveMerge(afterPartial, incoming, firstRun.idMapping)
        assertEquals(listOf("id-3"), resumed.insertedIds)
    }

    @Test
    fun agentProposalParserExtractsFencedJsonAndDeterministicFallback() {
        val fenced = """
            Here is the summary:
            ```json
            {
              "summary": "Lab results normal.",
              "observations": [{"label": "Glucose", "value": "94", "unit": "mg/dL", "referenceRange": "70-99"}],
              "medications": [{"name": "Vitamin D3", "dosage": "1000 IU", "schedule": "daily"}],
              "memory_facts": [{"category": "allergy", "content": "Penicillin"}]
            }
            ```
        """.trimIndent()
        val parsed = AgentProposalParser.parse(fenced, "")
        assertEquals("Lab results normal.", parsed.summary)
        assertEquals(1, parsed.observations.size)
        assertEquals("Glucose", parsed.observations.first().label)
        assertEquals(1, parsed.medications.size)
        assertEquals(1, parsed.memoryFacts.size)

        val fallback = AgentProposalParser.parse(
            "not valid json",
            "Hemoglobin: 13.9 g/dL (12-16)\nMedication: Ibuprofen 400mg\nAllergy: Peanuts",
        )
        assertEquals(1, fallback.observations.size)
        assertEquals("Hemoglobin", fallback.observations.first().label)
        assertEquals(1, fallback.medications.size)
        assertEquals(1, fallback.memoryFacts.size)
    }

    @Test
    fun proposalConfirmationServiceAutocompletesHealthAndMemory() = runTest {
        val clock = FakeClock()
        val audit = FakeAuditRepo()
        val docRepo = FakeDocRepo()
        val healthRepo = FakeHealthRepo()
        val auth = AuthorizationService(audit, clock, { false }, { null })
        val invoker = ToolInvoker(auth, docRepo, docRepo, HybridRetriever(docRepo), healthRepo, healthRepo, clock)

        invoker.invoke(Principal.LocalModel, "propose_health_record", JSONObject().put("label", "Weight").put("value", "71.5").put("unit", "kg"))
        invoker.invoke(Principal.LocalModel, "propose_medication", JSONObject().put("name", "Metformin").put("dosage", "500 mg").put("schedule", "morning"))
        invoker.invoke(Principal.LocalModel, "propose_memory_fact", JSONObject().put("category", "allergy").put("content", "Latex"))

        assertEquals(3, healthRepo.proposals.size)
        assertEquals(0, healthRepo.obs.size)
        assertEquals(0, healthRepo.meds.size)
        assertEquals(0, healthRepo.memory.size)

        val confirmService = ProposalConfirmationService(healthRepo, healthRepo, docRepo, healthRepo, clock)
        confirmService.confirmAll(healthRepo.proposals)

        assertEquals(1, healthRepo.obs.size)
        assertEquals(1, healthRepo.meds.size)
        assertEquals(1, healthRepo.memory.size)
    }
}
