package org.opensanum.domain.backup

enum class BackupScope {
    CONVERSATIONS,
    DOCUMENTS,
    HEALTH,
    MEMORY,
    PREFERENCES,
    AUDIT,
}

enum class RestoreMode {
    MERGE,
    REPLACE,
}

data class BackupManifestEntry(
    val path: String,
    val sizeBytes: Long,
    val sha256: String,
    val mime: String? = null,
)

data class RestorePreviewSummary(
    val archiveVersion: Int,
    val conversationCount: Int,
    val messageCount: Int,
    val documentCount: Int,
    val observationCount: Int,
    val medicationCount: Int,
    val memoryCount: Int,
    val conflictCount: Int,
    val totalPayloadBytes: Long,
    val localRevisionAtPreview: Long,
)
