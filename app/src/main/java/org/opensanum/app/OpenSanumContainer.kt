package org.opensanum.app

import android.app.Application
import android.content.ComponentCallbacks2
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.opensanum.app.infrastructure.backup.ZipBackupService
import org.opensanum.app.infrastructure.diagnostics.DiagnosticsCollector
import org.opensanum.app.infrastructure.documents.AndroidDocumentStorage
import org.opensanum.app.infrastructure.health.HealthConnectImporter
import org.opensanum.app.infrastructure.health.WearableDataImporter
import org.opensanum.app.infrastructure.inference.AndroidModelRepository
import org.opensanum.app.infrastructure.inference.LiteRtInferenceEngine
import org.opensanum.app.infrastructure.persistence.OpenSanumDatabase
import org.opensanum.app.infrastructure.persistence.SqlAnatomyRepository
import org.opensanum.app.infrastructure.persistence.SqlConversationRepository
import org.opensanum.app.infrastructure.persistence.SqlDocumentRepository
import org.opensanum.app.infrastructure.persistence.SqlHealthRepository
import org.opensanum.app.infrastructure.preferences.AppPreferences
import org.opensanum.application.agent.AgentIngestionUseCase
import org.opensanum.application.agent.ProposalConfirmationService
import org.opensanum.application.anatomy.AnatomicalHistoryQueryService
import org.opensanum.application.anatomy.ClassificationQueue
import org.opensanum.application.anatomy.DocumentClassificationUseCase
import org.opensanum.application.inference.GenerationCoordinator
import org.opensanum.application.interoperability.AuthorizationService
import org.opensanum.application.interoperability.McpRequestHandler
import org.opensanum.application.retrieval.HybridRetriever
import org.opensanum.application.tools.ToolInvoker
import org.opensanum.domain.common.SystemClock

internal class OpenSanumContainer(application: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val preferences = AppPreferences(application)
    val diagnostics = DiagnosticsCollector(application)
    val database = OpenSanumDatabase(application).also { db ->
        appScope.launch(Dispatchers.IO) {
            runCatching { db.migrateLegacyDataIfNeeded() }
        }
    }

    val conversationRepo = SqlConversationRepository(database)
    val documentRepo = SqlDocumentRepository(database)
    val healthRepo = SqlHealthRepository(database)
    val anatomyRepo = SqlAnatomyRepository(database)
    val documentStorage = AndroidDocumentStorage(application, documentRepo)
    val healthConnectImporter by lazy { HealthConnectImporter(application, healthRepo, preferences) }
    val wearableDataImporter by lazy { WearableDataImporter(application, healthRepo, preferences) }

    val modelRepository = AndroidModelRepository(application, diagnostics)
    val inferenceEngine = LiteRtInferenceEngine(application, modelRepository, diagnostics)
    val hybridRetriever = HybridRetriever(documentRepo)

    @Volatile
    var isAppLocked: Boolean = preferences.biometricLockEnabled

    private var mcpEndpointRef: McpEndpoint? = null

    val authorizationService = AuthorizationService(
        auditRepository = healthRepo,
        clock = SystemClock,
        isAppLocked = { isAppLocked },
        activeGrantProvider = { mcpEndpointRef?.activeGrant() },
    )

    val toolInvoker = ToolInvoker(
        authorizationService = authorizationService,
        documentRepository = documentRepo,
        documentIndex = documentRepo,
        hybridRetriever = hybridRetriever,
        healthRepository = healthRepo,
        proposalRepository = healthRepo,
        clock = SystemClock,
        anatomyRepository = anatomyRepo,
        episodeRepository = anatomyRepo,
    )

    val generationCoordinator = GenerationCoordinator(
        engine = inferenceEngine,
        conversationRepository = conversationRepo,
        documentRepository = documentRepo,
        healthRepository = healthRepo,
        memoryRepository = healthRepo,
        hybridRetriever = hybridRetriever,
        clock = SystemClock,
        toolInvoker = toolInvoker,
        imageLoader = { docId -> documentStorage.loadImageAttachment(docId) },
        anatomyRepository = anatomyRepo,
        episodeRepository = anatomyRepo,
        documentIndex = documentRepo,
    )

    val proposalConfirmationService = ProposalConfirmationService(
        healthRepository = healthRepo,
        memoryRepository = healthRepo,
        documentRepository = documentRepo,
        proposalRepository = healthRepo,
        clock = SystemClock,
        anatomyRepository = anatomyRepo,
        episodeRepository = anatomyRepo,
    )

    val documentClassificationUseCase = DocumentClassificationUseCase(
        generationCoordinator = generationCoordinator,
        documentIndex = documentRepo,
        anatomyRepository = anatomyRepo,
        episodeRepository = anatomyRepo,
        proposalRepository = healthRepo,
        clock = SystemClock,
        imageLoader = { docId -> documentStorage.loadImageAttachment(docId) },
    ).also { classifier ->
        generationCoordinator.attachDocumentClassifier { doc, prompt ->
            classifier.classifyFromChatHint(doc, prompt)
        }
    }

    val classificationQueue = ClassificationQueue(
        scope = appScope,
        documentRepository = documentRepo,
        classificationUseCase = documentClassificationUseCase,
        generationCoordinator = generationCoordinator,
    )

    val anatomicalHistoryQueryService = AnatomicalHistoryQueryService(
        documentRepository = documentRepo,
        documentIndex = documentRepo,
        anatomyRepository = anatomyRepo,
        episodeRepository = anatomyRepo,
        healthRepository = healthRepo,
        generationCoordinator = generationCoordinator,
        clock = SystemClock,
    )

    val agentIngestionUseCase = AgentIngestionUseCase(
        generationCoordinator = generationCoordinator,
        documentIndex = documentRepo,
        proposalRepository = healthRepo,
        conversationRepository = conversationRepo,
        clock = SystemClock,
        imageLoader = { docId -> documentStorage.loadImageAttachment(docId) },
    )

    val mcpRequestHandler = McpRequestHandler(
        modelRepository = modelRepository,
        toolInvoker = toolInvoker,
        authorizationService = authorizationService,
        generationCoordinator = generationCoordinator,
        clock = SystemClock,
        activeGrantProvider = { mcpEndpointRef?.activeGrant() },
    )

    val mcpEndpoint: McpEndpoint? = createMcpEndpoint(mcpRequestHandler).also {
        mcpEndpointRef = it
    }

    val backupService by lazy {
        ZipBackupService(
            context = application,
            dbHelper = database,
            convRepo = conversationRepo,
            docRepo = documentRepo,
            docStorage = documentStorage,
            healthRepo = healthRepo,
            anatomyRepo = anatomyRepo,
            onBeforeCommit = {
                mcpEndpoint?.stop()
            },
        )
    }

    suspend fun purgeAllUserData() {
        mcpEndpoint?.stop()
        generationCoordinator.cancelActive()
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val db = database.writableDatabase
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
                db.delete("health_profile", null, null)
                db.delete("body_symptoms", null, null)
                db.delete("medications", null, null)
                db.delete("memory_items", null, null)
                db.delete("pending_proposals", null, null)
                db.delete("access_audit", null, null)
                database.bumpLocalRevision(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            documentStorage.clearAllFiles()
        }
    }

    init {
        appScope.launch {
            generationCoordinator.reconcileAbandonedAttempts()
            backupService.recoverPendingJournal()
        }
    }
}

class OpenSanumApplication : Application() {
    internal lateinit var container: OpenSanumContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = OpenSanumContainer(this)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ->
                container.inferenceEngine.onLowMemoryTrim(isBackground = true)
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ->
                container.inferenceEngine.onLowMemoryTrim(isBackground = false)
        }
    }
}
