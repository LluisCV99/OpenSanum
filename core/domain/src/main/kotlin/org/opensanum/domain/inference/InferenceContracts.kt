package org.opensanum.domain.inference

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import org.opensanum.domain.common.AppLocale

sealed interface ModelInstallState {
    data object Absent : ModelInstallState
    data class Installing(val bytesCopied: Long, val totalBytes: Long) : ModelInstallState
    data object Verifying : ModelInstallState
    data object Installed : ModelInstallState
    data class Failed(val errorCode: String) : ModelInstallState
}

enum class InferenceBackend {
    GPU,
    CPU,
}

enum class BackendPreference {
    AUTO_GPU_FALLBACK_CPU,
    CPU_ONLY,
}

sealed interface EngineState {
    data object Unloaded : EngineState
    data object Initializing : EngineState
    data class Ready(val backend: InferenceBackend, val maxNumTokens: Int) : EngineState
    data object Recovering : EngineState
    data class Unavailable(val reason: String) : EngineState
    data object Releasing : EngineState
}

enum class AttemptStatus {
    QUEUED,
    PREPARING,
    GENERATING,
    VALIDATING,
    COMPLETED,
    CANCELLED,
    FAILED,
    INTERRUPTED;

    val isTerminal: Boolean
        get() = this == COMPLETED || this == CANCELLED || this == FAILED || this == INTERRUPTED
}

data class ImageAttachment(
    val documentId: String,
    val jpegBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ImageAttachment) return false
        return documentId == other.documentId && jpegBytes.contentEquals(other.jpegBytes)
    }

    override fun hashCode(): Int = 31 * documentId.hashCode() + jpegBytes.contentHashCode()
}

data class HistoryMessageTurn(
    val isUser: Boolean,
    val text: String,
)

data class InferenceRequest(
    val systemInstruction: String,
    val history: List<HistoryMessageTurn>,
    val userPrompt: String,
    val images: List<ImageAttachment> = emptyList(),
    val targetLocale: AppLocale = AppLocale.EN,
    val maxOutputTokens: Int = 1024,
)

data class InferenceMetrics(
    val backend: InferenceBackend,
    val initTimeMs: Long,
    val ttftMs: Long,
    val prefillTokens: Int,
    val decodeTokens: Int,
    val decodeTokensPerSec: Double,
)

sealed interface InferenceEvent {
    data object Started : InferenceEvent
    data class TextDelta(val sequence: Long, val text: String) : InferenceEvent
    data class Completed(val metrics: InferenceMetrics) : InferenceEvent
    data class Failed(val code: String, val retryable: Boolean) : InferenceEvent
    data object Cancelled : InferenceEvent
}

interface InferenceSession {
    fun generate(request: InferenceRequest): Flow<InferenceEvent>
    suspend fun cancel()
    suspend fun close()
}

interface InferenceEngine {
    val state: StateFlow<EngineState>
    suspend fun initialize(preference: BackendPreference): EngineState
    suspend fun initialize(preference: BackendPreference, requiresVision: Boolean): EngineState =
        initialize(preference)
    suspend fun openSession(): InferenceSession
    suspend fun release()
}

interface ModelRepository {
    val installState: StateFlow<ModelInstallState>
    fun isInstalled(): Boolean
    fun hasBundledModel(): Boolean
    fun modelFilePath(): String
    suspend fun installBundled()
    suspend fun verifyIntegrity(): Boolean
    suspend fun deleteInstalledWeights()
}
