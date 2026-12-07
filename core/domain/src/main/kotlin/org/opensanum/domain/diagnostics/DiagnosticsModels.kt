package org.opensanum.domain.diagnostics

import org.opensanum.domain.inference.EngineState
import org.opensanum.domain.inference.InferenceBackend

data class DiagnosticEvent(
    val timestamp: Long,
    val category: String,
    val code: String,
    val detail: String,
)

data class DiagnosticsSnapshot(
    val engineState: EngineState,
    val activeBackend: InferenceBackend?,
    val modelInstalled: Boolean,
    val lastInitMs: Long?,
    val lastTtftMs: Long?,
    val lastDecodeTps: Double?,
    val totalRamMb: Long,
    val availRamMb: Long,
    val thermalStatus: String,
    val appVersion: String,
    val dbSchemaVersion: Int,
    val safetyPolicyVersion: String,
    val events: List<DiagnosticEvent>,
)
