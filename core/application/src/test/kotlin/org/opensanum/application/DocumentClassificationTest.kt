package org.opensanum.application

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opensanum.application.agent.ProposalConfirmationService
import org.opensanum.application.anatomy.AnatomicalHistoryQueryService
import org.opensanum.application.anatomy.DeterministicAnatomyClassifier
import org.opensanum.application.anatomy.DocumentClassificationUseCase
import org.opensanum.application.anatomy.RegionHistoryFilter
import org.opensanum.application.inference.GenerationCoordinator
import org.opensanum.application.interoperability.AuthorizationService
import org.opensanum.application.retrieval.HybridRetriever
import org.opensanum.application.tools.ToolInvoker
import org.opensanum.domain.anatomy.AnatomicalVisualTone
import org.opensanum.domain.anatomy.AnatomyRepository
import org.opensanum.domain.anatomy.ClassificationSource
import org.opensanum.domain.anatomy.ClassificationStatus
import org.opensanum.domain.anatomy.ClinicalConditionKind
import org.opensanum.domain.anatomy.ClinicalDocumentType
import org.opensanum.domain.anatomy.ClinicalEpisode
import org.opensanum.domain.anatomy.ClinicalEpisodeStatus
import org.opensanum.domain.anatomy.DocumentAnatomyLink
import org.opensanum.domain.anatomy.DocumentClinicalMetadata
import org.opensanum.domain.anatomy.DocumentEpisodeLink
import org.opensanum.domain.anatomy.EpisodeRepository
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.anatomy.RegionAiSummary
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.AnatomyLinkId
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.Clock
import org.opensanum.domain.common.ConversationId
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.EpisodeId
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
import org.opensanum.domain.health.ProposalKind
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
import org.opensanum.domain.interoperability.AccessAuditEntry
import org.opensanum.domain.interoperability.AccessScope
import org.opensanum.domain.interoperability.AuditRepository
import org.opensanum.domain.interoperability.IntegrationGrant
import org.opensanum.domain.interoperability.Principal
import org.opensanum.domain.safety.RiskLevel

private class TestClock(var now: Long = 1_750_000_000_000L) : Clock {
    override fun nowMillis(): Long = now
}

private class InMemoryDocRepo : DocumentRepository, DocumentIndexPort {
    val docs = linkedMapOf<DocumentId, HealthDocument>()
    val pages = mutableListOf<DocumentPage>()
    val spans = mutableListOf<EvidenceSpan>()

    override suspend fun listDocuments(): List<HealthDocument> = docs.values.toList()
    override suspend fun getDocument(id: DocumentId): HealthDocument? = docs[id]
    override suspend fun updateOcrStatus(id: DocumentId, status: DocumentOcrStatus, pageCount: Int?) {}
    override suspend fun addTag(id: DocumentId, tag: String) {}
    override suspend fun deleteDocument(id: DocumentId) { docs.remove(id) }
    override suspend fun getPages(documentId: DocumentId): List<DocumentPage> = pages.filter { it.documentId == documentId }
    override suspend fun getEvidenceSpans(documentId: DocumentId): List<EvidenceSpan> = spans.filter { it.documentId == documentId }
    override suspend fun listAllEvidenceSpans(limit: Int): List<EvidenceSpan> = spans.take(limit)
    override suspend fun searchLexical(query: String, limit: Int): List<DocumentSearchMatch> = emptyList()
}

private class InMemoryAnatomyRepo(private val docRepo: InMemoryDocRepo) : AnatomyRepository, EpisodeRepository {
    val metadata = linkedMapOf<DocumentId, DocumentClinicalMetadata>()
    val links = mutableListOf<DocumentAnatomyLink>()
    val episodes = linkedMapOf<EpisodeId, ClinicalEpisode>()
    val episodeLinks = mutableListOf<DocumentEpisodeLink>()
    val regionSummaries = linkedMapOf<Pair<AnatomicalNodeId, Laterality>, RegionAiSummary>()

    override suspend fun getDocumentMetadata(documentId: DocumentId): DocumentClinicalMetadata? = metadata[documentId]
    override suspend fun listAllDocumentMetadata(): List<DocumentClinicalMetadata> = metadata.values.toList()
    override suspend fun upsertDocumentMetadata(metadata: DocumentClinicalMetadata) {
        this.metadata[metadata.documentId] = metadata
        docRepo.docs[metadata.documentId]?.let { doc ->
            docRepo.docs[metadata.documentId] = doc.copy(
                clinicalTitle = metadata.clinicalTitle,
                documentType = metadata.documentType,
                studyDateMillis = metadata.studyDateMillis,
                aiSummary = metadata.aiSummary,
                aiSummaryUpdatedAt = metadata.aiSummaryUpdatedAt,
                classificationStatus = metadata.classificationStatus,
                classificationConfidence = metadata.classificationConfidence,
                classificationSource = metadata.classificationSource,
                userLockedFields = metadata.userLockedFields,
            )
        }
    }

    override suspend fun listAnatomyLinks(documentId: DocumentId?): List<DocumentAnatomyLink> =
        if (documentId == null) links.toList() else links.filter { it.documentId == documentId }

    override suspend fun listAnatomyLinksForNode(nodeId: AnatomicalNodeId, laterality: Laterality?): List<DocumentAnatomyLink> =
        links.filter { it.nodeId == nodeId && (laterality == null || it.laterality == laterality || it.laterality == Laterality.BILATERAL) }

    override suspend fun replaceAnatomyLinks(documentId: DocumentId, links: List<DocumentAnatomyLink>) {
        this.links.removeAll { it.documentId == documentId }
        this.links.addAll(links)
    }

    override suspend fun upsertAnatomyLink(link: DocumentAnatomyLink) {
        links.removeAll { it.id == link.id }
        links.add(link)
    }

    override suspend fun deleteAnatomyLink(id: AnatomyLinkId) { links.removeAll { it.id == id } }
    override suspend fun getRegionAiSummary(nodeId: AnatomicalNodeId, laterality: Laterality): RegionAiSummary? = regionSummaries[nodeId to laterality]
    override suspend fun upsertRegionAiSummary(summary: RegionAiSummary) { regionSummaries[summary.nodeId to summary.laterality] = summary }
    override suspend fun deleteRegionAiSummary(nodeId: AnatomicalNodeId, laterality: Laterality) { regionSummaries.remove(nodeId to laterality) }

    override suspend fun listEpisodes(nodeId: AnatomicalNodeId?, laterality: Laterality?, includeArchived: Boolean): List<ClinicalEpisode> =
        episodes.values.filter {
            (includeArchived || it.status != ClinicalEpisodeStatus.ARCHIVED) &&
                (nodeId == null || it.primaryNodeId == nodeId) &&
                (laterality == null || it.laterality == laterality)
        }

    override suspend fun getEpisode(id: EpisodeId): ClinicalEpisode? = episodes[id]
    override suspend fun upsertEpisode(episode: ClinicalEpisode) { episodes[episode.id] = episode }
    override suspend fun deleteEpisode(id: EpisodeId) { episodes.remove(id) }
    override suspend fun listEpisodeLinks(documentId: DocumentId?, episodeId: EpisodeId?): List<DocumentEpisodeLink> =
        episodeLinks.filter { (documentId == null || it.documentId == documentId) && (episodeId == null || it.episodeId == episodeId) }

    override suspend fun upsertEpisodeLink(link: DocumentEpisodeLink) {
        episodeLinks.removeAll { it.documentId == link.documentId && it.episodeId == link.episodeId }
        episodeLinks.add(link)
    }

    override suspend fun deleteEpisodeLink(documentId: DocumentId, episodeId: EpisodeId) {
        episodeLinks.removeAll { it.documentId == documentId && it.episodeId == episodeId }
    }
}

private class InMemoryHealthAndProposalRepo : HealthRepository, MemoryRepository, ProposalRepository, AuditRepository {
    val proposals = mutableListOf<PendingProposal>()
    val audits = mutableListOf<AccessAuditEntry>()
    override suspend fun listObservations(labelFilter: String?, fromMillis: Long?, toMillis: Long?): List<HealthObservation> = emptyList()
    override suspend fun addManualObservation(label: String, rawValue: String, unit: String, referenceRange: String, observedAt: Long?): HealthObservation =
        HealthObservation(ObservationId.random(), label, label, rawValue, null, unit, referenceRange, "manual", VerificationStatus.CONFIRMED, null, observedAt ?: 0L)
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
    override suspend fun listPendingProposals(nowMillis: Long): List<PendingProposal> = proposals.filter { it.status == ProposalStatus.PENDING }
    override suspend fun createProposal(proposal: PendingProposal) { proposals.add(proposal) }
    override suspend fun updateProposalStatus(id: ProposalId, status: ProposalStatus) {
        val idx = proposals.indexOfFirst { it.id == id }
        if (idx >= 0) proposals[idx] = proposals[idx].copy(status = status)
    }
    override suspend fun recordAudit(entry: AccessAuditEntry) { audits.add(entry) }
    override suspend fun listRecentAudit(limit: Int): List<AccessAuditEntry> = audits.takeLast(limit)
    override suspend fun clearAudit() { audits.clear() }
}

private class StubConvRepo : ConversationRepository {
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
    override suspend fun claimQueuedAttempt(attemptId: GenerationId, nowMillis: Long): Boolean = true
    override suspend fun listNonTerminalAttempts(): List<GenerationAttempt> = emptyList()
    override suspend fun searchMessages(query: String, limit: Int): List<ChatMessage> = emptyList()
}

private class StubInferenceEngine(var nextResponse: String) : InferenceEngine {
    override val state: StateFlow<EngineState> = MutableStateFlow(EngineState.Ready(InferenceBackend.CPU, 2048))
    override suspend fun initialize(preference: BackendPreference): EngineState = state.value
    override suspend fun openSession(): InferenceSession = object : InferenceSession {
        override fun generate(request: InferenceRequest): Flow<InferenceEvent> = flow {
            emit(InferenceEvent.Started)
            emit(InferenceEvent.TextDelta(0L, nextResponse))
            emit(InferenceEvent.Completed(InferenceMetrics(InferenceBackend.CPU, 5, 10, 20, 30, 20.0)))
        }
        override suspend fun cancel() {}
        override suspend fun close() {}
    }
    override suspend fun release() {}
}

class DocumentClassificationTest {

    @Test
    fun `deterministic classifier detects multilingual anatomy, modality, date and ambiguous laterality`() {
        val doc1 = HealthDocument(
            id = DocumentId.random(),
            displayName = "eco_espatlla_dreta_2025-03-14.pdf",
            mime = "application/pdf",
            sizeBytes = 1000L,
            sha256 = "h1",
            pageCount = 1,
            ocrStatus = DocumentOcrStatus.INDEXED,
            createdAt = 100L,
        )
        val res1 = DeterministicAnatomyClassifier.classify(doc1, "Ecografia d'espatlla dreta: tendinopatia del supraespinós.")
        assertEquals(ClinicalDocumentType.ULTRASOUND, res1.documentType)
        assertNotNull(res1.studyDateMillis)
        val match1 = res1.anatomyMatches.firstOrNull()
        assertNotNull(match1)
        assertEquals(AnatomicalNodeId("shoulder"), match1?.nodeId)
        assertEquals(Laterality.RIGHT, match1?.laterality)
        assertFalse(match1!!.lateralityAmbiguous)

        // Paired knee without side -> flags lateralityAmbiguous = true
        val doc2 = doc1.copy(id = DocumentId.random(), displayName = "rm_genoll.pdf")
        val res2 = DeterministicAnatomyClassifier.classify(doc2, "Ressonància magnètica de genoll: lesió meniscal.")
        assertEquals(ClinicalDocumentType.MRI, res2.documentType)
        val match2 = res2.anatomyMatches.firstOrNull()
        assertEquals(AnatomicalNodeId("knee"), match2?.nodeId)
        assertTrue(match2!!.lateralityAmbiguous)
    }

    @Test
    fun `AI classification auto-links multi-region and existing episode, rejects hallucinated nodes, and never overrides manual edits`() = runTest {
        val clock = TestClock()
        val docRepo = InMemoryDocRepo()
        val anatomyRepo = InMemoryAnatomyRepo(docRepo)
        val healthRepo = InMemoryHealthAndProposalRepo()

        val epId = EpisodeId.random()
        anatomyRepo.upsertEpisode(
            ClinicalEpisode(
                id = epId,
                title = "Tendinopatia espatlla dreta",
                conditionKind = ClinicalConditionKind.INJURY,
                status = ClinicalEpisodeStatus.ACTIVE,
                primaryNodeId = AnatomicalNodeId("shoulder"),
                laterality = Laterality.RIGHT,
                createdAt = clock.now,
                updatedAt = clock.now,
            ),
        )

        val docId = DocumentId.random()
        val doc = HealthDocument(
            id = docId,
            displayName = "informe_trauma.pdf",
            mime = "application/pdf",
            sizeBytes = 2048L,
            sha256 = "sha-1",
            pageCount = 1,
            ocrStatus = DocumentOcrStatus.INDEXED,
            createdAt = clock.now,
        )
        docRepo.docs[docId] = doc
        docRepo.pages += DocumentPage(docId, 0, "RM espatlla dreta i columna cervical 2025-10-02", "ocr-1")

        val engine = StubInferenceEngine(
            """
            ```json
            {
              "clinical_title": "RM d'espatlla dreta i columna cervical",
              "document_type": "MRI",
              "study_date": "2025-10-02",
              "anatomical_links": [
                {"node_id": "shoulder", "laterality": "RIGHT", "laterality_ambiguous": false, "confidence": 0.94},
                {"node_id": "cervical_spine", "laterality": "NOT_APPLICABLE", "laterality_ambiguous": false, "confidence": 0.88},
                {"node_id": "invented_organ_xyz", "laterality": "LEFT", "confidence": 0.99}
              ],
              "episode_match": {"existing_episode_id": "${epId.value}", "confidence": 0.91},
              "document_summary": "Estudi de RM amb focus a espatlla dreta i raquis cervical.",
              "confidence": 0.92
            }
            ```
            """.trimIndent(),
        )

        val coordinator = GenerationCoordinator(
            engine = engine,
            conversationRepository = StubConvRepo(),
            documentRepository = docRepo,
            healthRepository = healthRepo,
            memoryRepository = healthRepo,
            hybridRetriever = HybridRetriever(docRepo),
            clock = clock,
        )

        val useCase = DocumentClassificationUseCase(
            generationCoordinator = coordinator,
            documentIndex = docRepo,
            anatomyRepository = anatomyRepo,
            episodeRepository = anatomyRepo,
            proposalRepository = healthRepo,
            clock = clock,
        )

        val outcome = useCase.classifyDocument(doc, targetLocale = AppLocale.CA)
        assertEquals(ClassificationStatus.AI_AUTO, outcome.status)
        assertEquals(2, outcome.appliedLinks.size) // hallucinated node filtered out
        assertTrue(outcome.appliedLinks.any { it.nodeId == AnatomicalNodeId("shoulder") && it.laterality == Laterality.RIGHT })
        assertTrue(outcome.appliedLinks.any { it.nodeId == AnatomicalNodeId("cervical_spine") })
        assertEquals(1, anatomyRepo.listEpisodeLinks(documentId = docId).size)

        // Manual override: user moves it to LEFT knee & locks fields
        useCase.applyManualClassification(
            documentId = docId,
            clinicalTitle = "RM genoll esquerre (corregit)",
            documentType = ClinicalDocumentType.MRI,
            studyDateMillis = 1_700_000_000_000L,
            anatomyLinks = listOf(AnatomicalNodeId("knee") to Laterality.LEFT),
            episodeIds = emptySet(),
        )

        // Re-run AI classification -> MUST preserve manual edits!
        val afterManual = useCase.classifyDocument(docRepo.getDocument(docId)!!, targetLocale = AppLocale.CA)
        assertEquals(ClassificationStatus.USER_VERIFIED, afterManual.status)
        assertEquals("RM genoll esquerre (corregit)", afterManual.appliedMetadata.clinicalTitle)
        assertEquals(1, afterManual.appliedLinks.size)
        assertEquals(AnatomicalNodeId("knee"), afterManual.appliedLinks.first().nodeId)
        assertEquals(Laterality.LEFT, afterManual.appliedLinks.first().laterality)
    }

    @Test
    fun `ambiguous laterality creates NEEDS_REVIEW proposal and confirmation locks classification`() = runTest {
        val clock = TestClock()
        val docRepo = InMemoryDocRepo()
        val anatomyRepo = InMemoryAnatomyRepo(docRepo)
        val healthRepo = InMemoryHealthAndProposalRepo()

        val docId = DocumentId.random()
        val doc = HealthDocument(
            id = docId,
            displayName = "eco_genoll.png",
            mime = "image/png",
            sizeBytes = 500L,
            sha256 = "sha-2",
            pageCount = 1,
            ocrStatus = DocumentOcrStatus.INDEXED,
            createdAt = clock.now,
        )
        docRepo.docs[docId] = doc

        val engine = StubInferenceEngine(
            """
            {
              "clinical_title": "Ecografia de genoll",
              "document_type": "ULTRASOUND",
              "study_date": null,
              "anatomical_links": [
                {"node_id": "knee", "laterality": "NOT_APPLICABLE", "laterality_ambiguous": true, "confidence": 0.72}
              ],
              "confidence": 0.72
            }
            """.trimIndent(),
        )
        val coordinator = GenerationCoordinator(
            engine = engine,
            conversationRepository = StubConvRepo(),
            documentRepository = docRepo,
            healthRepository = healthRepo,
            memoryRepository = healthRepo,
            hybridRetriever = HybridRetriever(docRepo),
            clock = clock,
        )
        val useCase = DocumentClassificationUseCase(
            generationCoordinator = coordinator,
            documentIndex = docRepo,
            anatomyRepository = anatomyRepo,
            episodeRepository = anatomyRepo,
            proposalRepository = healthRepo,
            clock = clock,
        )

        val outcome = useCase.classifyDocument(doc)
        assertEquals(ClassificationStatus.NEEDS_REVIEW, outcome.status)
        assertEquals(1, outcome.createdProposals.size)
        val proposal = outcome.createdProposals.first()
        assertEquals(ProposalKind.DOCUMENT_CLASSIFICATION, proposal.kind)

        val confirmService = ProposalConfirmationService(
            healthRepository = healthRepo,
            memoryRepository = healthRepo,
            documentRepository = docRepo,
            proposalRepository = healthRepo,
            clock = clock,
            anatomyRepository = anatomyRepo,
            episodeRepository = anatomyRepo,
        )
        confirmService.confirm(proposal)
        assertEquals(ClassificationStatus.USER_VERIFIED, anatomyRepo.getDocumentMetadata(docId)?.classificationStatus)
    }

    @Test
    fun `history query service rolls up descendants and ToolInvoker enforces scopes`() = runTest {
        val clock = TestClock()
        val docRepo = InMemoryDocRepo()
        val anatomyRepo = InMemoryAnatomyRepo(docRepo)
        val healthRepo = InMemoryHealthAndProposalRepo()

        val docId = DocumentId.random()
        docRepo.docs[docId] = HealthDocument(
            id = docId,
            displayName = "eco_fetge.pdf",
            mime = "application/pdf",
            sizeBytes = 100L,
            sha256 = "s1",
            pageCount = 1,
            ocrStatus = DocumentOcrStatus.INDEXED,
            createdAt = clock.now,
            clinicalTitle = "Ecografia hepàtica",
            documentType = ClinicalDocumentType.ULTRASOUND,
            studyDateMillis = clock.now - 10_000L,
        )
        anatomyRepo.upsertAnatomyLink(
            DocumentAnatomyLink(
                id = AnatomyLinkId.random(),
                documentId = docId,
                nodeId = AnatomicalNodeId("liver"),
                laterality = Laterality.NOT_APPLICABLE,
                createdAt = clock.now,
            ),
        )

        val engine = StubInferenceEngine("Resum hepàtic informatiu.")
        val coordinator = GenerationCoordinator(
            engine = engine,
            conversationRepository = StubConvRepo(),
            documentRepository = docRepo,
            healthRepository = healthRepo,
            memoryRepository = healthRepo,
            hybridRetriever = HybridRetriever(docRepo),
            clock = clock,
        )
        val queryService = AnatomicalHistoryQueryService(
            documentRepository = docRepo,
            documentIndex = docRepo,
            anatomyRepository = anatomyRepo,
            episodeRepository = anatomyRepo,
            healthRepository = healthRepo,
            generationCoordinator = coordinator,
            clock = clock,
        )

        val digestiveHistory = queryService.getRegionHistory(
            nodeId = AnatomicalNodeId("digestive_system"),
            filter = RegionHistoryFilter(includeDescendants = true),
        )
        assertEquals(1, digestiveHistory.documents.size)
        assertEquals("Ecografia hepàtica", digestiveHistory.documents.first().effectiveTitle)

        val visualStates = queryService.getAllRegionVisualStates()
        assertEquals(AnatomicalVisualTone.DOCUMENTED_HEALTHY, visualStates[AnatomicalNodeId("liver") to Laterality.NOT_APPLICABLE]?.tone)

        // ToolInvoker test with granted vs missing scope
        var activeGrant: IntegrationGrant? = IntegrationGrant(
            id = GrantId.random(),
            clientLabel = "test-client",
            scopes = setOf(AccessScope.DOCUMENTS_SEARCH),
            createdAt = clock.now,
            expiresAt = clock.now + 60_000L,
        )
        val auth = AuthorizationService(
            auditRepository = healthRepo,
            clock = clock,
            isAppLocked = { false },
            activeGrantProvider = { activeGrant },
        )
        val invoker = ToolInvoker(
            authorizationService = auth,
            documentRepository = docRepo,
            documentIndex = docRepo,
            hybridRetriever = HybridRetriever(docRepo),
            healthRepository = healthRepo,
            proposalRepository = healthRepo,
            clock = clock,
            anatomyRepository = anatomyRepo,
            episodeRepository = anatomyRepo,
        )

        val okRes = invoker.invoke(
            Principal.ExternalMcpClient("sess-1", "test-client"),
            "get_anatomical_history",
            JSONObject().put("regionId", "digestive_system"),
        )
        assertTrue(okRes.ok)
        assertEquals(1, okRes.structuredJson.getJSONArray("documents").length())

        val deniedRes = invoker.invoke(
            Principal.ExternalMcpClient("sess-1", "test-client"),
            "list_clinical_episodes",
            JSONObject(),
        )
        assertFalse(deniedRes.ok)
        assertEquals("UNAUTHORIZED", deniedRes.errorCode)
    }

    @Test
    fun `chat hint files right shoulder ultrasound automatically and asks side when laterality is omitted`() = runTest {
        val clock = TestClock()
        val docRepo = InMemoryDocRepo()
        val anatomyRepo = InMemoryAnatomyRepo(docRepo)
        val healthRepo = InMemoryHealthAndProposalRepo()
        val engine = StubInferenceEngine("{}")
        val coordinator = GenerationCoordinator(
            engine = engine,
            conversationRepository = StubConvRepo(),
            documentRepository = docRepo,
            healthRepository = healthRepo,
            memoryRepository = healthRepo,
            hybridRetriever = HybridRetriever(docRepo),
            clock = clock,
            anatomyRepository = anatomyRepo,
            episodeRepository = anatomyRepo,
            documentIndex = docRepo,
        )
        val classifier = DocumentClassificationUseCase(
            generationCoordinator = coordinator,
            documentIndex = docRepo,
            anatomyRepository = anatomyRepo,
            episodeRepository = anatomyRepo,
            proposalRepository = healthRepo,
            clock = clock,
        )

        // 1. Explicit side: "això és una eco de la meva espatlla dreta"
        val docRight = HealthDocument(
            id = DocumentId.random(),
            displayName = "IMG_4821.jpg",
            mime = "image/jpeg",
            sizeBytes = 5000L,
            sha256 = "img1",
            pageCount = 1,
            ocrStatus = DocumentOcrStatus.INDEXED,
            createdAt = clock.now,
        )
        docRepo.docs[docRight.id] = docRight
        val outcomeRight = classifier.classifyFromChatHint(docRight, "això és una eco de la meva espatlla dreta")
        assertEquals(ClassificationStatus.AI_AUTO, outcomeRight.status)
        assertEquals(ClinicalDocumentType.ULTRASOUND, outcomeRight.appliedMetadata.documentType)
        assertEquals(1, outcomeRight.appliedLinks.size)
        assertEquals(AnatomicalNodeId("shoulder"), outcomeRight.appliedLinks.first().nodeId)
        assertEquals(Laterality.RIGHT, outcomeRight.appliedLinks.first().laterality)

        // 2. Omitted laterality: "això és una eco de la meva espatlla" -> NEEDS_REVIEW + proposal, no guessed side
        val docNoSide = docRight.copy(id = DocumentId.random(), displayName = "IMG_4822.jpg")
        docRepo.docs[docNoSide.id] = docNoSide
        val outcomeNoSide = classifier.classifyFromChatHint(docNoSide, "això és una eco de la meva espatlla")
        assertEquals(ClassificationStatus.NEEDS_REVIEW, outcomeNoSide.status)
        assertEquals(ClinicalDocumentType.ULTRASOUND, outcomeNoSide.appliedMetadata.documentType)
        assertTrue(outcomeNoSide.appliedLinks.isEmpty())
        assertEquals(1, outcomeNoSide.createdProposals.size)
        assertEquals(ProposalKind.DOCUMENT_CLASSIFICATION, outcomeNoSide.createdProposals.first().kind)
    }

    @Test
    fun `pain query automatically looks up anatomical region documents even without OCR text`() = runTest {
        val clock = TestClock()
        val docRepo = InMemoryDocRepo()
        val anatomyRepo = InMemoryAnatomyRepo(docRepo)
        val healthRepo = InMemoryHealthAndProposalRepo()

        val docId = DocumentId.random()
        val ultrasoundDoc = HealthDocument(
            id = docId,
            displayName = "eco_espatlla_dreta_2026.jpg",
            mime = "image/jpeg",
            sizeBytes = 4096L,
            sha256 = "eco-sha",
            pageCount = 1,
            ocrStatus = DocumentOcrStatus.INDEXED,
            createdAt = clock.now,
        )
        docRepo.docs[docId] = ultrasoundDoc
        anatomyRepo.upsertDocumentMetadata(
            DocumentClinicalMetadata(
                documentId = docId,
                clinicalTitle = "Ecografia espatlla dreta",
                documentType = ClinicalDocumentType.ULTRASOUND,
                classificationStatus = ClassificationStatus.AI_AUTO,
            ),
        )
        anatomyRepo.replaceAnatomyLinks(
            docId,
            listOf(
                DocumentAnatomyLink(
                    id = AnatomyLinkId.random(),
                    documentId = docId,
                    nodeId = AnatomicalNodeId("shoulder"),
                    laterality = Laterality.RIGHT,
                    isPrimary = true,
                    source = ClassificationSource.DETERMINISTIC_RULE,
                    confidence = 0.92f,
                    userConfirmed = false,
                    createdAt = clock.now,
                ),
            ),
        )

        var capturedSystem = ""
        var capturedImageCount = 0
        var capturedAssistantText = ""
        val capturedTraces = mutableListOf<ToolTraceEntry>()
        val capturingEngine = object : InferenceEngine {
            override val state: StateFlow<EngineState> = MutableStateFlow(EngineState.Ready(InferenceBackend.CPU, 2048))
            override suspend fun initialize(preference: BackendPreference): EngineState = state.value
            override suspend fun openSession(): InferenceSession = object : InferenceSession {
                override fun generate(request: InferenceRequest): Flow<InferenceEvent> = flow {
                    capturedSystem = request.systemInstruction
                    capturedImageCount = request.images.size
                    emit(InferenceEvent.Started)
                    emit(InferenceEvent.TextDelta(0L, "Segons [UNTRUSTED_DOCUMENT_DATA id=E1], he revisat la teva ecografia d'espatlla dreta."))
                    emit(InferenceEvent.Completed(InferenceMetrics(InferenceBackend.CPU, 5, 10, 20, 30, 20.0)))
                }
                override suspend fun cancel() {}
                override suspend fun close() {}
            }
            override suspend fun release() {}
        }
        val convRepo = object : ConversationRepository by StubConvRepo() {
            override suspend fun updateAssistantContent(
                messageId: MessageId,
                text: String,
                status: AttemptStatus,
                riskLevel: RiskLevel,
                citations: List<CitationRef>,
                toolTraces: List<ToolTraceEntry>,
                updatedAt: Long,
            ) {
                if (status == AttemptStatus.COMPLETED) {
                    capturedAssistantText = text
                    capturedTraces += toolTraces
                }
            }
        }

        val coordinator = GenerationCoordinator(
            engine = capturingEngine,
            conversationRepository = convRepo,
            documentRepository = docRepo,
            healthRepository = healthRepo,
            memoryRepository = healthRepo,
            hybridRetriever = HybridRetriever(docRepo),
            clock = clock,
            imageLoader = { id ->
                org.opensanum.domain.inference.ImageAttachment(
                    documentId = id.value,
                    jpegBytes = byteArrayOf(1, 2, 3),
                )
            },
            anatomyRepository = anatomyRepo,
            episodeRepository = anatomyRepo,
            documentIndex = docRepo,
        )

        coordinator.submitUserTurn(
            conversationId = ConversationId.random(),
            prompt = "em fa mal l'espatlla",
            parentMessageId = null,
            attachmentDocIds = emptyList(),
            uiLocale = AppLocale.CA,
            languagePolicy = org.opensanum.domain.common.AssistantLanguagePolicy.FollowUi,
            backendPreference = BackendPreference.AUTO_GPU_FALLBACK_CPU,
            memoryEnabled = false,
            idempotencyKey = "k-pain-1",
        )

        assertTrue(capturedSystem.contains("[ANATOMICAL_REGION_HISTORY]"))
        assertTrue(capturedSystem.contains("Ecografia espatlla dreta"))
        assertFalse(capturedSystem.contains("[OTHER,"))
        assertFalse(capturedSystem.contains("undated"))
        assertEquals(1, capturedImageCount)
        assertTrue(capturedAssistantText.contains("[E1]"))
        assertFalse(capturedAssistantText.contains("UNTRUSTED_DOCUMENT_DATA"))
        assertTrue(capturedTraces.any { it.toolName == "anatomical_history_lookup" })
    }
}
