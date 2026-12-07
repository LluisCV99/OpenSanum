package org.opensanum.application.anatomy

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.opensanum.application.inference.GenerationCoordinator
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.documents.DocumentRepository
import org.opensanum.domain.inference.BackendPreference

data class ClassificationQueueState(
    val pendingCount: Int = 0,
    val activeDocumentId: DocumentId? = null,
    val completedCount: Int = 0,
)

/**
 * Serialized local classification queue that processes documents one-by-one
 * and yields whenever the user has an active assistant generation turn.
 */
class ClassificationQueue(
    private val scope: CoroutineScope,
    private val documentRepository: DocumentRepository,
    private val classificationUseCase: DocumentClassificationUseCase,
    private val generationCoordinator: GenerationCoordinator,
) {
    private val queueMutex = Mutex()
    private val pendingQueue = ArrayDeque<QueuedTask>()
    private var workerJob: Job? = null

    private val _state = MutableStateFlow(ClassificationQueueState())
    val state: StateFlow<ClassificationQueueState> = _state.asStateFlow()

    private data class QueuedTask(
        val documentId: DocumentId,
        val targetLocale: AppLocale,
        val backendPreference: BackendPreference,
        val useAiModel: Boolean,
    )

    fun enqueue(
        documentIds: List<DocumentId>,
        targetLocale: AppLocale,
        backendPreference: BackendPreference,
        useAiModel: Boolean = true,
    ) {
        if (documentIds.isEmpty()) return
        scope.launch {
            queueMutex.withLock {
                val existing = pendingQueue.map { it.documentId }.toSet()
                for (id in documentIds) {
                    if (id !in existing) {
                        pendingQueue.addLast(QueuedTask(id, targetLocale, backendPreference, useAiModel))
                    }
                }
                _state.value = _state.value.copy(pendingCount = pendingQueue.size)
            }
            ensureWorkerRunning()
        }
    }

    private fun ensureWorkerRunning() {
        if (workerJob?.isActive == true) return
        workerJob = scope.launch {
            while (true) {
                val next = queueMutex.withLock {
                    if (pendingQueue.isEmpty()) null else pendingQueue.removeFirst()
                } ?: break

                while (generationCoordinator.isBusy()) {
                    delay(400L)
                }

                _state.value = _state.value.copy(
                    activeDocumentId = next.documentId,
                    pendingCount = queueMutex.withLock { pendingQueue.size },
                )

                val doc = documentRepository.getDocument(next.documentId)
                if (doc != null) {
                    runCatching {
                        classificationUseCase.classifyDocument(
                            document = doc,
                            targetLocale = next.targetLocale,
                            backendPreference = next.backendPreference,
                            useAiModel = next.useAiModel,
                        )
                    }
                }

                _state.value = _state.value.copy(
                    activeDocumentId = null,
                    completedCount = _state.value.completedCount + 1,
                )
            }
        }
    }
}
