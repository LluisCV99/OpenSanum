package org.opensanum.app.infrastructure.inference

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opensanum.app.infrastructure.diagnostics.DiagnosticsCollector
import org.opensanum.domain.inference.BackendPreference
import org.opensanum.domain.inference.EngineState
import org.opensanum.domain.inference.InferenceBackend
import org.opensanum.domain.inference.InferenceEngine
import org.opensanum.domain.inference.InferenceEvent
import org.opensanum.domain.inference.InferenceMetrics
import org.opensanum.domain.inference.InferenceRequest
import org.opensanum.domain.inference.InferenceSession
import org.opensanum.domain.inference.ModelRepository

internal class LiteRtInferenceEngine(
    private val context: Context,
    private val modelRepository: ModelRepository,
    private val diagnostics: DiagnosticsCollector,
) : InferenceEngine {

    private val engineDispatcher: CoroutineDispatcher =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(
                {
                    runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT) }
                    runnable.run()
                },
                "litert-engine",
            ).apply { isDaemon = true }
        }.asCoroutineDispatcher()

    private val scope = CoroutineScope(SupervisorJob() + engineDispatcher)
    private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private var nativeEngine: Engine? = null
    private var activeBackend: InferenceBackend? = null
    private var activeMaxTokens: Int = 2048
    private var activeVisionEnabled: Boolean = false
    private var gpuConversationsSinceInit: Int = 0
    private var idleUnloadJob: Job? = null

    @Volatile
    private var activeSessions: Int = 0

    @Volatile
    private var isInitializing: Boolean = false

    @Volatile
    private var pendingReleaseAfterSession: Boolean = false

    override suspend fun initialize(preference: BackendPreference): EngineState =
        initialize(preference, requiresVision = false)

    override suspend fun initialize(
        preference: BackendPreference,
        requiresVision: Boolean,
    ): EngineState = withContext(engineDispatcher) {
        idleUnloadJob?.cancel()
        if (!modelRepository.isInstalled()) {
            _state.value = EngineState.Unavailable("MODEL_NOT_INSTALLED")
            return@withContext _state.value
        }

        val availGb = availableRamGb()
        val current = nativeEngine
        if (current != null && current.isInitialized()) {
            val backendMatches = when (preference) {
                BackendPreference.CPU_ONLY -> activeBackend == InferenceBackend.CPU
                BackendPreference.AUTO_GPU_FALLBACK_CPU ->
                    activeBackend == InferenceBackend.GPU ||
                        (activeBackend == InferenceBackend.CPU && availGb < GPU_HEADROOM_GB)
            }
            val visionMatches = !requiresVision || activeVisionEnabled
            if (backendMatches && visionMatches) {
                val ready = EngineState.Ready(activeBackend!!, activeMaxTokens)
                _state.value = ready
                return@withContext ready
            }
            releaseInternal()
        }

        isInitializing = true
        try {
            _state.value = EngineState.Initializing
            val visionTokens = if (availGb >= 4.5) 3584 else 3072
            val cpuTokens = if (requiresVision) visionTokens else if (availGb >= 5.0) 2048 else 1536
            val gpuTokens = if (requiresVision) visionTokens else if (availGb >= 5.5) 2048 else 1536

            val candidates: List<Pair<InferenceBackend, Int>> = when (preference) {
                BackendPreference.CPU_ONLY -> listOf(InferenceBackend.CPU to cpuTokens)
                BackendPreference.AUTO_GPU_FALLBACK_CPU -> if (availGb < GPU_HEADROOM_GB) {
                    listOf(
                        InferenceBackend.CPU to cpuTokens,
                        InferenceBackend.GPU to gpuTokens,
                    )
                } else {
                    listOf(
                        InferenceBackend.GPU to gpuTokens,
                        InferenceBackend.CPU to cpuTokens,
                    )
                }
            }

            for ((backend, tokens) in candidates) {
                val engine = tryInit(backend, tokens, requiresVision)
                if (engine != null) {
                    nativeEngine = engine
                    activeBackend = backend
                    activeMaxTokens = tokens
                    activeVisionEnabled = requiresVision
                    gpuConversationsSinceInit = 0
                    pendingReleaseAfterSession = false
                    val ready = EngineState.Ready(backend, tokens)
                    _state.value = ready
                    diagnostics.recordEvent(
                        "engine",
                        "INIT_${backend.name}",
                        "maxTokens=$tokens vision=$requiresVision availGb=${"%.1f".format(availGb)}",
                    )
                    return@withContext ready
                }
                if (backend == InferenceBackend.GPU && preference == BackendPreference.AUTO_GPU_FALLBACK_CPU) {
                    diagnostics.recordEvent("engine", "GPU_FALLBACK_CPU")
                }
            }

            val unavailable = EngineState.Unavailable("ENGINE_INIT_FAILED")
            _state.value = unavailable
            diagnostics.recordEvent("engine", "INIT_FAILED")
            unavailable
        } finally {
            isInitializing = false
        }
    }

    private fun cpuBackend(): Backend.CPU {
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        return Backend.CPU(threadCount = threads)
    }

    @OptIn(ExperimentalApi::class)
    private fun tryInit(
        backend: InferenceBackend,
        maxTokens: Int,
        requiresVision: Boolean,
    ): Engine? {
        if (requiresVision) {
            ExperimentalFlags.visualTokenBudget = 560
        }
        val litertBackend: Backend = if (backend == InferenceBackend.GPU) Backend.GPU() else cpuBackend()
        val visionBackend: Backend? = if (requiresVision) {
            if (backend == InferenceBackend.GPU) Backend.GPU() else cpuBackend()
        } else {
            null
        }
        val config = EngineConfig(
            modelPath = modelRepository.modelFilePath(),
            backend = litertBackend,
            visionBackend = visionBackend,
            maxNumTokens = maxTokens,
            maxNumImages = if (requiresVision) 2 else null,
            cacheDir = context.cacheDir.absolutePath,
            activationDataType = null,
        )
        val candidate = Engine(config)
        return try {
            candidate.initialize()
            candidate
        } catch (_: Throwable) {
            runCatching { candidate.close() }
            null
        }
    }

    override suspend fun openSession(): InferenceSession = withContext(engineDispatcher) {
        idleUnloadJob?.cancel()
        val engine = nativeEngine ?: throw IllegalStateException("Engine not initialized")
        val backend = activeBackend ?: InferenceBackend.CPU

        object : InferenceSession {
            @Volatile
            private var conversation: Conversation? = null

            @Volatile
            private var closed = false

            @OptIn(com.google.ai.edge.litertlm.ExperimentalApi::class)
            override fun generate(request: InferenceRequest): Flow<InferenceEvent> = flow {
                activeSessions++
                emit(InferenceEvent.Started)
                val historyMessages = request.history.map { turn ->
                    if (turn.isUser) Message.user(turn.text) else Message.model(turn.text)
                }
                val maxOut = request.maxOutputTokens.coerceIn(
                    64,
                    if (activeVisionEnabled) 1024 else (activeMaxTokens / 2).coerceAtLeast(128),
                )
                val convConfig = ConversationConfig(
                    systemInstruction = Contents.of(request.systemInstruction),
                    initialMessages = historyMessages,
                    samplerConfig = SamplerConfig(
                        topK = 40,
                        topP = 0.95,
                        temperature = 0.2,
                        seed = 0,
                    ),
                    maxOutputToken = maxOut,
                )
                var conv: Conversation? = null
                val startMs = System.currentTimeMillis()
                try {
                    val created = engine.createConversation(convConfig)
                    conv = created
                    conversation = created

                    val parts = mutableListOf<Content>()
                    for (img in request.images) {
                        parts += Content.ImageBytes(img.jpegBytes)
                    }
                    parts += Content.Text(request.userPrompt)

                    var sequence = 0L
                    created.sendMessageAsync(Contents.of(parts)).collect { chunk ->
                        if (closed) return@collect
                        val text = chunk.toString()
                        if (text.isNotEmpty()) {
                            emit(InferenceEvent.TextDelta(sequence++, text))
                        }
                    }
                    val bench = runCatching { created.getBenchmarkInfo() }.getOrNull()
                    val metrics = InferenceMetrics(
                        backend = backend,
                        initTimeMs = ((bench?.initTimeInSecond ?: 0.0) * 1000).toLong(),
                        ttftMs = ((bench?.timeToFirstTokenInSecond ?: 0.0) * 1000).toLong()
                            .takeIf { it > 0L } ?: (System.currentTimeMillis() - startMs),
                        prefillTokens = bench?.lastPrefillTokenCount ?: 0,
                        decodeTokens = bench?.lastDecodeTokenCount ?: 0,
                        decodeTokensPerSec = bench?.lastDecodeTokensPerSecond ?: 0.0,
                    )
                    diagnostics.recordInferenceMetrics(metrics)
                    emit(InferenceEvent.Completed(metrics))
                } catch (cancelled: CancellationException) {
                    runCatching { conv?.cancelProcess() }
                    emit(InferenceEvent.Cancelled)
                    throw cancelled
                } catch (t: Throwable) {
                    diagnostics.recordEvent("inference", "ERROR", t::class.simpleName ?: "Unknown")
                    emit(InferenceEvent.Failed(t::class.simpleName ?: "INFERENCE_ERROR", retryable = true))
                } finally {
                    runCatching { conv?.close() }
                    conversation = null
                    activeSessions = (activeSessions - 1).coerceAtLeast(0)
                    if (backend == InferenceBackend.GPU) {
                        gpuConversationsSinceInit++
                    }
                    if (activeSessions == 0) {
                        val availAfter = availableRamGb()
                        val maxGpuTurns = if (availAfter >= 4.0) 10 else 3
                        val shouldReleaseNow = pendingReleaseAfterSession ||
                            (backend == InferenceBackend.GPU && (gpuConversationsSinceInit >= maxGpuTurns || availAfter < 2.5)) ||
                            (activeVisionEnabled && availAfter < 3.5)
                        if (shouldReleaseNow) {
                            diagnostics.recordEvent(
                                "engine",
                                "POST_SESSION_RELEASE",
                                "gpuTurns=$gpuConversationsSinceInit availGb=${"%.1f".format(availAfter)}",
                            )
                            releaseInternal()
                        } else {
                            val idleDelay = when {
                                activeVisionEnabled -> 45_000L
                                availAfter >= 4.0 -> 180_000L
                                else -> 60_000L
                            }
                            scheduleIdleUnload(idleDelay)
                        }
                    }
                }
            }.flowOn(engineDispatcher)

            override suspend fun cancel() {
                runCatching { conversation?.cancelProcess() }
            }

            override suspend fun close() {
                closed = true
                withContext(engineDispatcher) {
                    runCatching { conversation?.close() }
                    conversation = null
                }
            }
        }
    }

    suspend fun prewarmIfHeadroom(preference: BackendPreference) {
        if (nativeEngine != null || isInitializing || !modelRepository.isInstalled()) return
        if (availableRamGb() < 4.5) return
        runCatching { initialize(preference, requiresVision = false) }
    }

    override suspend fun release() = withContext(engineDispatcher) {
        releaseInternal()
    }

    fun onLowMemoryTrim(isBackground: Boolean = false) {
        scope.launch {
            if (isInitializing || activeSessions > 0) {
                pendingReleaseAfterSession = true
                return@launch
            }
            diagnostics.recordEvent("engine", if (isBackground) "BG_TRIM_RELEASE" else "TRIM_MEMORY_RELEASE")
            releaseInternal()
        }
    }

    private fun scheduleIdleUnload(delayMs: Long = 60_000L) {
        idleUnloadJob?.cancel()
        idleUnloadJob = scope.launch {
            delay(delayMs)
            if (activeSessions == 0 && !isInitializing) {
                diagnostics.recordEvent("engine", "IDLE_UNLOAD")
                releaseInternal()
            }
        }
    }

    private fun releaseInternal() {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
        if (nativeEngine != null) {
            _state.value = EngineState.Releasing
            runCatching { nativeEngine?.close() }
            nativeEngine = null
            activeBackend = null
        }
        activeVisionEnabled = false
        gpuConversationsSinceInit = 0
        pendingReleaseAfterSession = false
        _state.value = EngineState.Unloaded
    }

    private fun availableRamGb(): Double {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        return info.availMem / (1024.0 * 1024.0 * 1024.0)
    }

    private companion object {
        const val GPU_HEADROOM_GB = 6.5
    }
}
