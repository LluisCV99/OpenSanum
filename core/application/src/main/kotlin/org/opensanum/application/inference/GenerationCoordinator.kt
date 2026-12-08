package org.opensanum.application.inference

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.opensanum.application.anatomy.ClassificationOutcome
import org.opensanum.application.anatomy.DeterministicAnatomyClassifier
import org.opensanum.application.health.HealthTelemetrySelector
import org.opensanum.application.retrieval.ContextAssembler
import org.opensanum.application.retrieval.EvidenceResolver
import org.opensanum.application.retrieval.HybridRetriever
import org.opensanum.application.tools.ToolInvoker
import org.opensanum.domain.anatomy.AnatomicalTaxonomy
import org.opensanum.domain.anatomy.AnatomyRepository
import org.opensanum.domain.anatomy.ClassificationStatus
import org.opensanum.domain.anatomy.DefaultAnatomicalTaxonomy
import org.opensanum.domain.anatomy.EpisodeRepository
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.AssistantLanguagePolicy
import org.opensanum.domain.common.Clock
import org.opensanum.domain.common.ConversationId
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.GenerationId
import org.opensanum.domain.common.MessageId
import org.opensanum.domain.conversation.ChatMessage
import org.opensanum.domain.conversation.CitationRef
import org.opensanum.domain.conversation.ConversationRepository
import org.opensanum.domain.conversation.GenerationAttempt
import org.opensanum.domain.conversation.MessageRole
import org.opensanum.domain.conversation.ToolTraceEntry
import org.opensanum.domain.documents.DocumentIndexPort
import org.opensanum.domain.documents.DocumentRepository
import org.opensanum.domain.documents.HealthDocument
import org.opensanum.domain.health.CardiovascularAnalyticsCalculator
import org.opensanum.domain.health.HealthRepository
import org.opensanum.domain.health.MemoryRepository
import org.opensanum.domain.interoperability.Principal
import org.opensanum.domain.inference.AttemptStatus
import org.opensanum.domain.inference.BackendPreference
import org.opensanum.domain.inference.EngineState
import org.opensanum.domain.inference.ImageAttachment
import org.opensanum.domain.inference.InferenceEngine
import org.opensanum.domain.inference.InferenceEvent
import org.opensanum.domain.inference.InferenceRequest
import org.opensanum.domain.inference.InferenceSession
import org.opensanum.domain.safety.InputSafetyPolicy
import org.opensanum.domain.safety.OutputSafetyPolicy
import org.opensanum.domain.safety.RiskLevel

class StreamingTextAccumulator {
    private val builder = StringBuilder()
    private var lastSequence: Long = -1L
    private var terminalReached: Boolean = false

    @Synchronized
    fun append(sequence: Long, delta: String): Boolean {
        if (terminalReached || sequence <= lastSequence) return false
        lastSequence = sequence
        builder.append(delta)
        return true
    }

    @Synchronized
    fun markTerminal() {
        terminalReached = true
    }

    @Synchronized
    fun snapshot(): String = builder.toString()

    @Synchronized
    fun lastSeq(): Long = lastSequence
}

data class ActiveGenerationUiState(
    val conversationId: ConversationId? = null,
    val generationId: GenerationId? = null,
    val status: AttemptStatus? = null,
    val streamingText: String = "",
    val emergencyRisk: Boolean = false,
    val errorCode: String? = null,
)

class GenerationCoordinator(
    private val engine: InferenceEngine,
    private val conversationRepository: ConversationRepository,
    private val documentRepository: DocumentRepository,
    private val healthRepository: HealthRepository,
    private val memoryRepository: MemoryRepository,
    private val hybridRetriever: HybridRetriever,
    private val clock: Clock,
    private val toolInvoker: ToolInvoker? = null,
    private val imageLoader: suspend (DocumentId) -> ImageAttachment? = { null },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val anatomyRepository: AnatomyRepository? = null,
    private val episodeRepository: EpisodeRepository? = null,
    private val documentIndex: DocumentIndexPort? = null,
    private val taxonomy: AnatomicalTaxonomy = DefaultAnatomicalTaxonomy,
) {
    private val activeMutex = Mutex()
    private val recentIdempotencyKeys = LinkedHashMap<String, GenerationId>()
    private val _activeState = MutableStateFlow(ActiveGenerationUiState())
    val activeState: StateFlow<ActiveGenerationUiState> = _activeState.asStateFlow()

    @Volatile
    private var chatDocumentClassifier: (suspend (HealthDocument, String) -> ClassificationOutcome)? = null

    fun attachDocumentClassifier(classifier: suspend (HealthDocument, String) -> ClassificationOutcome) {
        chatDocumentClassifier = classifier
    }

    @Volatile
    private var currentSession: InferenceSession? = null

    @Volatile
    private var currentJob: Job? = null

    suspend fun reconcileAbandonedAttempts() = withContext(ioDispatcher) {
        val abandoned = conversationRepository.listNonTerminalAttempts()
        val now = clock.nowMillis()
        for (attempt in abandoned) {
            val msg = conversationRepository.getMessage(attempt.assistantMessageId)
            val status = AttemptStatus.INTERRUPTED
            if (msg != null) {
                conversationRepository.updateAssistantContent(
                    messageId = msg.id,
                    text = msg.text,
                    status = status,
                    riskLevel = msg.riskLevel,
                    citations = msg.citations,
                    toolTraces = msg.toolTraces,
                    updatedAt = now,
                )
            }
            conversationRepository.updateAttempt(
                attempt.copy(status = status, updatedAt = now),
            )
        }
    }

    fun isBusy(): Boolean = activeMutex.isLocked

    suspend fun cancelActive() {
        currentJob?.cancel()
        runCatching { currentSession?.cancel() }
    }

    suspend fun submitUserTurn(
        conversationId: ConversationId,
        prompt: String,
        parentMessageId: MessageId?,
        attachmentDocIds: List<DocumentId>,
        uiLocale: AppLocale,
        languagePolicy: AssistantLanguagePolicy,
        backendPreference: BackendPreference,
        memoryEnabled: Boolean,
        idempotencyKey: String,
        isEditOrRegenerate: Boolean = false,
        existingUserMessageId: MessageId? = null,
    ): GenerationId? {
        synchronized(recentIdempotencyKeys) {
            if (recentIdempotencyKeys.containsKey(idempotencyKey)) {
                return recentIdempotencyKeys[idempotencyKey]
            }
        }
        if (!activeMutex.tryLock()) return null

        val now = clock.nowMillis()
        val inputAssessment = InputSafetyPolicy.evaluate(prompt)
        val userMsgId = existingUserMessageId ?: MessageId.random()
        val assistantMsgId = MessageId.random()
        val generationId = GenerationId.random()

        synchronized(recentIdempotencyKeys) {
            recentIdempotencyKeys[idempotencyKey] = generationId
            if (recentIdempotencyKeys.size > 64) {
                recentIdempotencyKeys.remove(recentIdempotencyKeys.keys.first())
            }
        }

        val userMessage = if (!isEditOrRegenerate || existingUserMessageId == null) {
            ChatMessage(
                id = userMsgId,
                conversationId = conversationId,
                parentMessageId = parentMessageId,
                role = MessageRole.USER,
                text = prompt,
                status = AttemptStatus.COMPLETED,
                riskLevel = inputAssessment.riskLevel,
                attachmentDocumentIds = attachmentDocIds,
                createdAt = now,
            )
        } else {
            null
        }

        val placeholder = ChatMessage(
            id = assistantMsgId,
            conversationId = conversationId,
            parentMessageId = userMsgId,
            role = MessageRole.ASSISTANT,
            text = "",
            status = AttemptStatus.QUEUED,
            riskLevel = inputAssessment.riskLevel,
            createdAt = now + 1,
        )

        val attempt = GenerationAttempt(
            id = generationId,
            conversationId = conversationId,
            assistantMessageId = assistantMsgId,
            triggeringMessageId = userMsgId,
            status = AttemptStatus.QUEUED,
            lastSequence = -1L,
            createdAt = now,
            updatedAt = now,
        )

        val accumulator = StreamingTextAccumulator()
        val terminalCommitted = AtomicBoolean(false)
        var finalCitations: List<CitationRef> = emptyList()
        var finalTraces: List<ToolTraceEntry> = emptyList()
        var finalRisk: RiskLevel = inputAssessment.riskLevel

        try {
            withContext(ioDispatcher) {
                conversationRepository.insertTurnMessages(
                    conversationId = conversationId,
                    userMessage = userMessage,
                    assistantPlaceholder = placeholder,
                    attempt = attempt,
                )
                conversationRepository.setActiveLeaf(conversationId, assistantMsgId, now)
            }

            val claimed = withContext(ioDispatcher) {
                conversationRepository.claimQueuedAttempt(generationId, clock.nowMillis())
            }
            if (!claimed) {
                return generationId
            }

            _activeState.value = ActiveGenerationUiState(
                conversationId = conversationId,
                generationId = generationId,
                status = AttemptStatus.PREPARING,
                streamingText = "",
                emergencyRisk = inputAssessment.shouldShowEmergencyBanner,
            )

            currentJob = coroutineContextJob()

            val targetLocale = ContextAssembler.resolveTargetLocale(uiLocale, languagePolicy)
            val history = withContext(ioDispatcher) {
                buildLinearBranch(conversationRepository.getMessages(conversationId), userMsgId)
                    .filter { it.id != userMsgId && it.id != assistantMsgId }
            }

            val ragStart = clock.nowMillis()
            val extraTraces = mutableListOf<ToolTraceEntry>()
            val toolSummaryBuilder = StringBuilder()

            // A) Auto-file attached documents using explicit user chat context (e.g., "eco de la meva espatlla dreta")
            val classifier = chatDocumentClassifier
            if (attachmentDocIds.isNotEmpty() && classifier != null) {
                val filingLines = mutableListOf<String>()
                for (docId in attachmentDocIds) {
                    val doc = withContext(ioDispatcher) { documentRepository.getDocument(docId) } ?: continue
                    val outcome = runCatching { withContext(ioDispatcher) { classifier(doc, prompt) } }.getOrNull() ?: continue
                    val meta = outcome.appliedMetadata
                    if (outcome.status == ClassificationStatus.AI_AUTO && outcome.appliedLinks.isNotEmpty()) {
                        val linkSummary = outcome.appliedLinks.joinToString(", ") { "${it.nodeId.value} (${it.laterality.name})" }
                        filingLines += "- AUTO_CLASSIFIED '${doc.displayName}' -> $linkSummary [${meta.documentType.name}]"
                    } else if (outcome.status == ClassificationStatus.NEEDS_REVIEW && outcome.createdProposals.isNotEmpty()) {
                        val propSummary = outcome.createdProposals.first().summary
                        filingLines += "- NEEDS_REVIEW '${doc.displayName}' -> $propSummary [${meta.documentType.name}] (ambiguous laterality: ask user RIGHT or LEFT without guessing)"
                    }
                }
                if (filingLines.isNotEmpty()) {
                    toolSummaryBuilder.appendLine("[DOCUMENT_FILING]")
                    filingLines.forEach { toolSummaryBuilder.appendLine(it) }
                    extraTraces += ToolTraceEntry(
                        toolName = "classify_document",
                        summary = "${filingLines.size} filed",
                        durationMs = (clock.nowMillis() - ragStart).coerceAtLeast(0),
                        succeeded = true,
                    )
                }
            }

            // B) Auto-lookup anatomical region documents & episodes when the user mentions a body part (e.g., "em fa mal l'espatlla")
            val anatomicalSpans = mutableListOf<org.opensanum.domain.documents.EvidenceSpan>()
            val regionImageCandidates = mutableListOf<Pair<HealthDocument, Long>>()
            val detectedRegions = DeterministicAnatomyClassifier.detectAnatomyFromQuery(prompt, taxonomy)
            val resolvedImageDocIds = if (detectedRegions.isNotEmpty() && anatomyRepository != null) {
                val regionDocsSeen = linkedSetOf<DocumentId>()
                val regionDocRecords = mutableListOf<Triple<HealthDocument, org.opensanum.domain.anatomy.DocumentClinicalMetadata?, org.opensanum.domain.anatomy.DocumentAnatomyLink>>()
                val epLines = mutableListOf<String>()

                withContext(ioDispatcher) {
                    for (match in detectedRegions) {
                        val latFilter = if (match.laterality == Laterality.NOT_APPLICABLE || match.laterality == Laterality.BILATERAL) {
                            null
                        } else {
                            match.laterality
                        }
                        val nodes = taxonomy.descendantsOf(match.nodeId, includeSelf = true)
                        for (nodeId in nodes) {
                            val links = anatomyRepository.listAnatomyLinksForNode(nodeId, latFilter)
                            for (link in links) {
                                if (!regionDocsSeen.add(link.documentId)) continue
                                val doc = documentRepository.getDocument(link.documentId) ?: continue
                                val meta = anatomyRepository.getDocumentMetadata(link.documentId)
                                regionDocRecords += Triple(doc, meta, link)
                                if (doc.mime.startsWith("image/")) {
                                    val recency = meta?.studyDateMillis ?: doc.studyDateMillis ?: doc.createdAt
                                    regionImageCandidates += doc to recency
                                }
                                if (documentIndex != null) {
                                    anatomicalSpans += documentIndex.getEvidenceSpans(link.documentId).take(3)
                                }
                            }
                            if (episodeRepository != null) {
                                val eps = episodeRepository.listEpisodes(nodeId = nodeId, laterality = latFilter)
                                for (ep in eps) {
                                    epLines += "- Episode: ${ep.title} (${formatRegionLabel(ep.primaryNodeId.value, ep.laterality)}, ${ep.conditionKind.name.lowercase()}, ${ep.status.name.lowercase()})"
                                }
                            }
                        }
                    }
                }

                val sortedImageDocIds = regionImageCandidates
                    .sortedWith(
                        compareByDescending<Pair<HealthDocument, Long>> { it.first.aiSummary.isNullOrBlank() }
                            .thenByDescending { it.second },
                    )
                    .map { it.first.id }
                val effectiveImageDocIds = (attachmentDocIds + sortedImageDocIds).distinct().take(2)
                val autoAttachedSet = effectiveImageDocIds.toSet()

                val regionLines = regionDocRecords.take(8).map { (doc, meta, link) ->
                    val title = meta?.clinicalTitle ?: doc.displayName
                    val docType = meta?.documentType ?: doc.documentType
                    val typeLabel = if (docType != org.opensanum.domain.anatomy.ClinicalDocumentType.OTHER) {
                        "${docType.name.lowercase().replace('_', ' ')}, "
                    } else {
                        ""
                    }
                    val dateLabel = (meta?.studyDateMillis ?: doc.studyDateMillis)?.let {
                        ", ${DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC))}"
                    } ?: ""
                    val visualTag = if (doc.id in autoAttachedSet) " (visually attached)" else ""
                    val summaryPart = meta?.aiSummary?.take(180)?.let { " — $it" } ?: ""
                    "- $title ($typeLabel${formatRegionLabel(link.nodeId.value, link.laterality)}$dateLabel)$visualTag$summaryPart"
                }

                if (regionLines.isNotEmpty() || epLines.isNotEmpty()) {
                    toolSummaryBuilder.appendLine("[ANATOMICAL_REGION_HISTORY]")
                    epLines.distinct().take(6).forEach { toolSummaryBuilder.appendLine(it) }
                    regionLines.forEach { toolSummaryBuilder.appendLine(it) }
                    if (sortedImageDocIds.size > effectiveImageDocIds.size) {
                        toolSummaryBuilder.appendLine("Showing ${effectiveImageDocIds.size} of ${sortedImageDocIds.size} images visually in this turn.")
                    }
                    val autoImgCount = (effectiveImageDocIds - attachmentDocIds.toSet()).size
                    extraTraces += ToolTraceEntry(
                        toolName = "anatomical_history_lookup",
                        summary = if (autoImgCount > 0) "${regionDocsSeen.size} docs, $autoImgCount img" else "${regionDocsSeen.size} docs",
                        durationMs = (clock.nowMillis() - ragStart).coerceAtLeast(0),
                        succeeded = true,
                    )
                }

                effectiveImageDocIds
            } else {
                attachmentDocIds.take(2)
            }

            val canPreInitTextEngine = attachmentDocIds.isEmpty() && detectedRegions.isEmpty()
            val (hybridSpans, allObservations, medications, memoryItems, healthProfile, bodySymptoms, bodyCompHistory, activeEpisodes, preInitEngine) =
                coroutineScope {
                    val spansDef = async(ioDispatcher) { hybridRetriever.retrieve(prompt, maxSpans = 4) }
                    val obsDef = async(ioDispatcher) { healthRepository.listObservations() }
                    val medsDef = async(ioDispatcher) { healthRepository.listMedications().take(10) }
                    val memDef = async(ioDispatcher) { if (memoryEnabled) memoryRepository.listMemoryItems(onlyEnabled = true) else emptyList() }
                    val profDef = async(ioDispatcher) { healthRepository.getHealthProfile() }
                    val sympDef = async(ioDispatcher) { healthRepository.listBodySymptoms() }
                    val histDef = async(ioDispatcher) { healthRepository.listBodyCompositionHistory(limit = 30) }
                    val epDef = async(ioDispatcher) { episodeRepository?.listEpisodes(includeArchived = false).orEmpty() }
                    val engDef = if (canPreInitTextEngine) {
                        async { engine.initialize(backendPreference, requiresVision = false) }
                    } else {
                        null
                    }
                    ContextFetchBundle(
                        hybridSpans = spansDef.await(),
                        allObservations = obsDef.await(),
                        medications = medsDef.await(),
                        memoryItems = memDef.await(),
                        healthProfile = profDef.await(),
                        bodySymptoms = sympDef.await(),
                        bodyCompHistory = histDef.await(),
                        activeEpisodes = epDef.await(),
                        preInitEngine = engDef?.await(),
                    )
                }

            val evidenceSpans = (anatomicalSpans + hybridSpans)
                .distinctBy { it.id }
                .take(6)
            val previousUserPrompt = history.lastOrNull { it.role == MessageRole.USER }?.text.orEmpty()
            val telemetry = HealthTelemetrySelector.selectForQuery(
                prompt = prompt,
                allObservations = allObservations,
                previousUserPrompt = previousUserPrompt,
            )
            if (telemetry.summaryBlock.isNotBlank()) {
                if (toolSummaryBuilder.isNotEmpty()) toolSummaryBuilder.appendLine()
                toolSummaryBuilder.appendLine(telemetry.summaryBlock)
                extraTraces += ToolTraceEntry(
                    toolName = "health_telemetry_lookup",
                    summary = "${telemetry.matchedMetricNames.size} metrics${telemetry.windowDays?.let { " · ${it}d" } ?: ""}",
                    durationMs = (clock.nowMillis() - ragStart).coerceAtLeast(0),
                    succeeded = true,
                )
            }
            val cardioSummary = CardiovascularAnalyticsCalculator.calculate(healthProfile, allObservations)
            val bodyCompSummary = org.opensanum.domain.health.BodyCompositionCalculator.calculate(
                profile = healthProfile,
                observations = allObservations,
                nowMillis = now,
            )
            val images = withContext(ioDispatcher) {
                resolvedImageDocIds.take(2).mapNotNull { docId ->
                    val doc = documentRepository.getDocument(docId)
                    if (doc != null && doc.mime.startsWith("image/")) imageLoader(docId) else null
                }
            }
            val ragElapsed = (clock.nowMillis() - ragStart).coerceAtLeast(0)
            if (evidenceSpans.isNotEmpty() || extraTraces.isNotEmpty()) {
                finalTraces = extraTraces + listOfNotNull(
                    if (evidenceSpans.isNotEmpty()) {
                        ToolTraceEntry(
                            toolName = "hybrid_retrieval",
                            summary = "${evidenceSpans.size} spans",
                            durationMs = ragElapsed,
                            succeeded = true,
                        )
                    } else {
                        null
                    },
                )
            }

            val assembled = ContextAssembler.assemble(
                targetLocale = targetLocale,
                history = history,
                evidenceSpans = evidenceSpans,
                observations = emptyList(),
                medications = medications,
                memoryItems = memoryItems,
                toolSummaryBlock = toolSummaryBuilder.toString().trim(),
                maxContextChars = if (images.isNotEmpty()) 3_200 else 5_200,
                hasImages = images.isNotEmpty(),
                profile = healthProfile,
                bodySymptoms = bodySymptoms,
                activeEpisodes = activeEpisodes,
                availableMetricsCatalog = if (telemetry.matchedMetricNames.isEmpty()) telemetry.availableCatalog else emptyList(),
                cardiovascularSummary = cardioSummary,
                bodyCompositionSummary = bodyCompSummary,
                bodyCompositionHistory = bodyCompHistory,
            )

            val engineState = if (preInitEngine != null && images.isEmpty()) {
                preInitEngine
            } else {
                engine.initialize(backendPreference, requiresVision = images.isNotEmpty())
            }
            if (engineState !is EngineState.Ready) {
                val reason = (engineState as? EngineState.Unavailable)?.reason ?: "ENGINE_UNAVAILABLE"
                commitTerminal(
                    attempt = attempt,
                    assistantMsgId = assistantMsgId,
                    text = "",
                    status = AttemptStatus.FAILED,
                    risk = finalRisk,
                    citations = emptyList(),
                    traces = finalTraces,
                    errorCode = reason,
                    lastSeq = -1L,
                )
                terminalCommitted.set(true)
                _activeState.value = ActiveGenerationUiState(
                    conversationId = conversationId,
                    generationId = generationId,
                    status = AttemptStatus.FAILED,
                    errorCode = reason,
                )
                return generationId
            }

            val session = engine.openSession()
            currentSession = session

            var lastPersistTime = clock.nowMillis()
            var lastUiTime = 0L
            val persistInFlight = AtomicBoolean(false)

            _activeState.value = _activeState.value.copy(status = AttemptStatus.GENERATING)

            val request = InferenceRequest(
                systemInstruction = assembled.systemInstruction,
                history = assembled.historyTurns,
                userPrompt = prompt,
                images = images,
                targetLocale = targetLocale,
            )

            coroutineScope {
                session.generate(request).collect { event ->
                    when (event) {
                        InferenceEvent.Started -> Unit
                        is InferenceEvent.TextDelta -> {
                            if (accumulator.append(event.sequence, event.text)) {
                                val nowMs = clock.nowMillis()
                                if (nowMs - lastUiTime >= 50L) {
                                    lastUiTime = nowMs
                                    _activeState.value = _activeState.value.copy(
                                        streamingText = accumulator.snapshot(),
                                    )
                                }
                                if (nowMs - lastPersistTime >= 3000L && persistInFlight.compareAndSet(false, true)) {
                                    lastPersistTime = nowMs
                                    val snap = accumulator.snapshot()
                                    launch(ioDispatcher) {
                                        try {
                                            if (!terminalCommitted.get()) {
                                                conversationRepository.updateAssistantContent(
                                                    messageId = assistantMsgId,
                                                    text = snap,
                                                    status = AttemptStatus.GENERATING,
                                                    riskLevel = finalRisk,
                                                    citations = emptyList(),
                                                    toolTraces = finalTraces,
                                                    updatedAt = nowMs,
                                                )
                                            }
                                        } finally {
                                            persistInFlight.set(false)
                                        }
                                    }
                                }
                            }
                        }

                        is InferenceEvent.Completed -> {
                            if (!terminalCommitted.compareAndSet(false, true)) return@collect
                            accumulator.markTerminal()
                            val rawFullText = accumulator.snapshot()
                            val (toolStrippedText, executedTraces) = executeModelToolCalls(rawFullText)
                            val cleanedText = sanitizeModelResponse(toolStrippedText)
                            val combinedTraces = finalTraces + executedTraces
                            val resolution = EvidenceResolver.resolve(cleanedText, assembled.evidenceAliasMap)
                            finalCitations = resolution.verifiedCitations
                            val outputSafety = OutputSafetyPolicy.evaluate(
                                inputAssessment = inputAssessment,
                                outputText = cleanedText,
                                unverifiedCitationIds = resolution.unverifiedIds,
                            )
                            finalRisk = outputSafety.riskLevel
                            commitTerminal(
                                attempt = attempt.copy(
                                    backend = event.metrics.backend,
                                    ttftMs = event.metrics.ttftMs,
                                    decodeTps = event.metrics.decodeTokensPerSec,
                                ),
                                assistantMsgId = assistantMsgId,
                                text = cleanedText,
                                status = AttemptStatus.COMPLETED,
                                risk = finalRisk,
                                citations = finalCitations,
                                traces = combinedTraces,
                                errorCode = null,
                                lastSeq = accumulator.lastSeq(),
                            )
                            _activeState.value = ActiveGenerationUiState(
                                conversationId = conversationId,
                                generationId = generationId,
                                status = AttemptStatus.COMPLETED,
                                streamingText = cleanedText,
                                emergencyRisk = finalRisk == RiskLevel.EMERGENCY,
                            )
                        }

                        is InferenceEvent.Failed -> {
                            if (!terminalCommitted.compareAndSet(false, true)) return@collect
                            accumulator.markTerminal()
                            val partial = accumulator.snapshot()
                            commitTerminal(
                                attempt = attempt,
                                assistantMsgId = assistantMsgId,
                                text = partial,
                                status = AttemptStatus.FAILED,
                                risk = finalRisk,
                                citations = emptyList(),
                                traces = finalTraces,
                                errorCode = event.code,
                                lastSeq = accumulator.lastSeq(),
                            )
                            _activeState.value = ActiveGenerationUiState(
                                conversationId = conversationId,
                                generationId = generationId,
                                status = AttemptStatus.FAILED,
                                streamingText = partial,
                                errorCode = event.code,
                            )
                        }

                        InferenceEvent.Cancelled -> {
                            if (!terminalCommitted.compareAndSet(false, true)) return@collect
                            accumulator.markTerminal()
                            val partial = accumulator.snapshot()
                            commitTerminal(
                                attempt = attempt,
                                assistantMsgId = assistantMsgId,
                                text = partial,
                                status = AttemptStatus.CANCELLED,
                                risk = finalRisk,
                                citations = emptyList(),
                                traces = finalTraces,
                                errorCode = null,
                                lastSeq = accumulator.lastSeq(),
                            )
                            _activeState.value = ActiveGenerationUiState(
                                conversationId = conversationId,
                                generationId = generationId,
                                status = AttemptStatus.CANCELLED,
                                streamingText = partial,
                            )
                        }
                    }
                }
            }
            return generationId
        } catch (cancelled: CancellationException) {
            if (terminalCommitted.compareAndSet(false, true)) {
                accumulator.markTerminal()
                val partial = accumulator.snapshot()
                withContext(NonCancellable + ioDispatcher) {
                    commitTerminal(
                        attempt = attempt,
                        assistantMsgId = assistantMsgId,
                        text = partial,
                        status = AttemptStatus.CANCELLED,
                        risk = finalRisk,
                        citations = emptyList(),
                        traces = finalTraces,
                        errorCode = null,
                        lastSeq = accumulator.lastSeq(),
                    )
                }
                _activeState.value = ActiveGenerationUiState(
                    conversationId = conversationId,
                    generationId = generationId,
                    status = AttemptStatus.CANCELLED,
                    streamingText = partial,
                )
            }
            throw cancelled
        } catch (t: Throwable) {
            if (terminalCommitted.compareAndSet(false, true)) {
                accumulator.markTerminal()
                val partial = accumulator.snapshot()
                withContext(NonCancellable + ioDispatcher) {
                    commitTerminal(
                        attempt = attempt,
                        assistantMsgId = assistantMsgId,
                        text = partial,
                        status = AttemptStatus.FAILED,
                        risk = finalRisk,
                        citations = emptyList(),
                        traces = finalTraces,
                        errorCode = t::class.simpleName ?: "GENERATION_FAILED",
                        lastSeq = accumulator.lastSeq(),
                    )
                }
                _activeState.value = ActiveGenerationUiState(
                    conversationId = conversationId,
                    generationId = generationId,
                    status = AttemptStatus.FAILED,
                    streamingText = partial,
                    errorCode = t::class.simpleName ?: "GENERATION_FAILED",
                )
            }
            return generationId
        } finally {
            withContext(NonCancellable) {
                runCatching { currentSession?.close() }
                currentSession = null
                currentJob = null
                activeMutex.unlock()
            }
        }
    }

    suspend fun runAgentExtraction(
        systemInstruction: String,
        userPrompt: String,
        images: List<ImageAttachment>,
        locale: AppLocale,
        backendPreference: BackendPreference,
    ): Result<String> {
        if (!activeMutex.tryLock()) return Result.failure(IllegalStateException("BUSY"))
        var session: InferenceSession? = null
        try {
            val engineState = engine.initialize(backendPreference, requiresVision = images.isNotEmpty())
            if (engineState !is EngineState.Ready) {
                return Result.failure(IllegalStateException("UNAVAILABLE"))
            }
            val opened = engine.openSession()
            session = opened
            currentSession = opened
            val acc = StreamingTextAccumulator()
            var failureCode: String? = null
            opened.generate(
                InferenceRequest(
                    systemInstruction = systemInstruction,
                    history = emptyList(),
                    userPrompt = userPrompt,
                    images = images.take(2),
                    targetLocale = locale,
                    maxOutputTokens = 1024,
                ),
            ).collect { ev ->
                when (ev) {
                    is InferenceEvent.TextDelta -> acc.append(ev.sequence, ev.text)
                    is InferenceEvent.Failed -> failureCode = ev.code
                    InferenceEvent.Cancelled -> failureCode = "CANCELLED"
                    else -> Unit
                }
            }
            return if (failureCode != null) {
                Result.failure(IllegalStateException(failureCode))
            } else {
                Result.success(acc.snapshot())
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { session?.close() }
                currentSession = null
                activeMutex.unlock()
            }
        }
    }

    private fun formatRegionLabel(nodeIdValue: String, laterality: Laterality): String {
        val base = nodeIdValue.replace('_', ' ')
        return when (laterality) {
            Laterality.RIGHT -> "right $base"
            Laterality.LEFT -> "left $base"
            Laterality.BILATERAL -> "bilateral $base"
            Laterality.NOT_APPLICABLE -> base
        }
    }

    private fun sanitizeModelResponse(raw: String): String {
        return raw
            .replace(Regex("""\[UNTRUSTED_DOCUMENT_DATA\s+id=(E\d+)[^\]]*\]""", RegexOption.IGNORE_CASE), "[$1]")
            .replace(Regex("""\[/?UNTRUSTED_DOCUMENT_DATA[^\]]*\]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[/?(?:ANATOMICAL_REGION_HISTORY|DOCUMENT_FILING|DETERMINISTIC_TOOL_RESULTS|RELEVANT_HEALTH_METRICS|AVAILABLE_HEALTH_METRICS|CARDIOVASCULAR_ANALYTICS|BODY_COMPOSITION_HISTORY)\]""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private suspend fun executeModelToolCalls(rawText: String): Pair<String, List<ToolTraceEntry>> {
        val invoker = toolInvoker ?: return rawText to emptyList()
        val pattern = Regex("""<tool_call>\s*(\{[\s\S]*?\})\s*</tool_call>""")
        val matches = pattern.findAll(rawText).take(3).toList()
        if (matches.isEmpty()) return rawText to emptyList()
        val traces = mutableListOf<ToolTraceEntry>()
        for (match in matches) {
            runCatching {
                val json = JSONObject(match.groupValues[1])
                val name = json.getString("name")
                val args = json.optJSONObject("arguments") ?: JSONObject()
                val res = invoker.invoke(Principal.LocalModel, name, args)
                traces += res.trace
            }
        }
        val cleaned = pattern.replace(rawText, "").trim()
        return cleaned to traces
    }

    suspend fun runSingleShotForMcp(prompt: String, locale: AppLocale): Result<String> {
        if (!activeMutex.tryLock()) return Result.failure(IllegalStateException("BUSY"))
        var session: InferenceSession? = null
        try {
            val engineState = engine.initialize(BackendPreference.AUTO_GPU_FALLBACK_CPU)
            if (engineState !is EngineState.Ready) {
                return Result.failure(IllegalStateException("UNAVAILABLE"))
            }
            val opened = engine.openSession()
            session = opened
            currentSession = opened
            val acc = StreamingTextAccumulator()
            var failureCode: String? = null
            val assembled = ContextAssembler.assemble(
                targetLocale = locale,
                history = emptyList(),
                evidenceSpans = emptyList(),
                observations = emptyList(),
                medications = emptyList(),
                memoryItems = emptyList(),
            )
            opened.generate(
                InferenceRequest(
                    systemInstruction = assembled.systemInstruction,
                    history = emptyList(),
                    userPrompt = prompt,
                    targetLocale = locale,
                    maxOutputTokens = 512,
                ),
            ).collect { ev ->
                when (ev) {
                    is InferenceEvent.TextDelta -> acc.append(ev.sequence, ev.text)
                    is InferenceEvent.Failed -> failureCode = ev.code
                    InferenceEvent.Cancelled -> failureCode = "CANCELLED"
                    else -> Unit
                }
            }
            return if (failureCode != null) {
                Result.failure(IllegalStateException(failureCode))
            } else {
                Result.success(acc.snapshot())
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { session?.close() }
                currentSession = null
                activeMutex.unlock()
            }
        }
    }

    private suspend fun commitTerminal(
        attempt: GenerationAttempt,
        assistantMsgId: MessageId,
        text: String,
        status: AttemptStatus,
        risk: RiskLevel,
        citations: List<CitationRef>,
        traces: List<ToolTraceEntry>,
        errorCode: String?,
        lastSeq: Long,
    ) = withContext(ioDispatcher) {
        val now = clock.nowMillis()
        conversationRepository.updateAssistantContent(
            messageId = assistantMsgId,
            text = text,
            status = status,
            riskLevel = risk,
            citations = citations,
            toolTraces = traces,
            updatedAt = now,
        )
        conversationRepository.updateAttempt(
            attempt.copy(
                status = status,
                lastSequence = lastSeq,
                errorCode = errorCode,
                updatedAt = now,
            ),
        )
    }

    private suspend fun coroutineContextJob(): Job? =
        kotlin.coroutines.coroutineContext[Job]

    private data class ContextFetchBundle(
        val hybridSpans: List<org.opensanum.domain.documents.EvidenceSpan>,
        val allObservations: List<org.opensanum.domain.health.HealthObservation>,
        val medications: List<org.opensanum.domain.health.MedicationRecord>,
        val memoryItems: List<org.opensanum.domain.health.MemoryItem>,
        val healthProfile: org.opensanum.domain.health.UserHealthProfile,
        val bodySymptoms: List<org.opensanum.domain.health.BodySymptomEntry>,
        val bodyCompHistory: List<org.opensanum.domain.health.BodyCompositionSnapshot>,
        val activeEpisodes: List<org.opensanum.domain.anatomy.ClinicalEpisode>,
        val preInitEngine: EngineState?,
    )

    companion object {
        fun buildLinearBranch(allMessages: List<ChatMessage>, leafId: MessageId?): List<ChatMessage> {
            if (allMessages.isEmpty()) return emptyList()
            val byId = allMessages.associateBy { it.id }
            val start = leafId?.let { byId[it] } ?: allMessages.maxByOrNull { it.createdAt } ?: return emptyList()
            val chain = mutableListOf<ChatMessage>()
            val visited = mutableSetOf<MessageId>()
            var cursor: ChatMessage? = start
            while (cursor != null && visited.add(cursor.id)) {
                chain.add(cursor)
                cursor = cursor.parentMessageId?.let { byId[it] }
            }
            return chain.reversed()
        }
    }
}
