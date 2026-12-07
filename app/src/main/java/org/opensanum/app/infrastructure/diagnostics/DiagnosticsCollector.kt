package org.opensanum.app.infrastructure.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.opensanum.app.BuildConfig
import org.opensanum.app.infrastructure.persistence.OpenSanumDatabase
import org.opensanum.domain.diagnostics.DiagnosticEvent
import org.opensanum.domain.diagnostics.DiagnosticsSnapshot
import org.opensanum.domain.inference.EngineState
import org.opensanum.domain.inference.InferenceBackend
import org.opensanum.domain.inference.InferenceMetrics
import org.opensanum.domain.safety.SAFETY_POLICY_VERSION

internal class DiagnosticsCollector(private val context: Context) {
    private val ringBuffer = ArrayDeque<DiagnosticEvent>(MAX_EVENTS)
    private var lastMetrics: InferenceMetrics? = null
    private val _tick = MutableStateFlow(0L)
    val tick: StateFlow<Long> = _tick.asStateFlow()

    @Synchronized
    fun recordEvent(category: String, code: String, detail: String = "") {
        if (ringBuffer.size >= MAX_EVENTS) ringBuffer.removeFirst()
        ringBuffer.addLast(
            DiagnosticEvent(
                timestamp = System.currentTimeMillis(),
                category = category.take(32),
                code = code.take(48),
                detail = detail.take(120),
            ),
        )
        _tick.value++
    }

    @Synchronized
    fun recordInferenceMetrics(metrics: InferenceMetrics) {
        lastMetrics = metrics
        recordEvent(
            category = "inference",
            code = "COMPLETED_${metrics.backend.name}",
            detail = "ttft=${metrics.ttftMs}ms tps=${"%.1f".format(metrics.decodeTokensPerSec)}",
        )
    }

    @Synchronized
    fun snapshot(engineState: EngineState, modelInstalled: Boolean): DiagnosticsSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalMb = memInfo.totalMem / (1024 * 1024)
        val availMb = memInfo.availMem / (1024 * 1024)

        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            when (pm?.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "NONE"
                PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT"
                PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE"
                PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
                PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUTDOWN"
                else -> "UNKNOWN"
            }
        } else {
            "UNSUPPORTED"
        }

        val activeBackend: InferenceBackend? = (engineState as? EngineState.Ready)?.backend ?: lastMetrics?.backend

        return DiagnosticsSnapshot(
            engineState = engineState,
            activeBackend = activeBackend,
            modelInstalled = modelInstalled,
            lastInitMs = lastMetrics?.initTimeMs,
            lastTtftMs = lastMetrics?.ttftMs,
            lastDecodeTps = lastMetrics?.decodeTokensPerSec,
            totalRamMb = totalMb,
            availRamMb = availMb,
            thermalStatus = thermal,
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR})",
            dbSchemaVersion = OpenSanumDatabase.DB_VERSION,
            safetyPolicyVersion = SAFETY_POLICY_VERSION,
            events = ringBuffer.toList().asReversed(),
        )
    }

    fun exportRedactedReport(engineState: EngineState, modelInstalled: Boolean): String {
        val snap = snapshot(engineState, modelInstalled)
        return buildString {
            appendLine("OpenSanum Redacted Diagnostics")
            appendLine("App: ${snap.appVersion}")
            appendLine("DB Schema: ${snap.dbSchemaVersion}")
            appendLine("Safety Policy: ${snap.safetyPolicyVersion}")
            appendLine("Model Installed: ${snap.modelInstalled}")
            appendLine("Engine State: ${snap.engineState}")
            appendLine("Active Backend: ${snap.activeBackend ?: "NONE"}")
            appendLine("Memory: ${snap.availRamMb} MB free / ${snap.totalRamMb} MB total")
            appendLine("Thermal: ${snap.thermalStatus}")
            appendLine("Last Init: ${snap.lastInitMs ?: "-"} ms, TTFT: ${snap.lastTtftMs ?: "-"} ms, TPS: ${snap.lastDecodeTps ?: "-"}")
            appendLine("Recent Events:")
            snap.events.forEach { ev ->
                appendLine("  [${ev.category}] ${ev.code}: ${ev.detail}")
            }
        }
    }

    private companion object {
        const val MAX_EVENTS = 100
    }
}
