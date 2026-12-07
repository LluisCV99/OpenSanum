package org.opensanum.domain.interoperability

import org.opensanum.domain.common.GrantId

sealed interface Principal {
    data object LocalUser : Principal
    data object LocalModel : Principal
    data class ExternalMcpClient(val sessionId: String, val label: String) : Principal
}

enum class AccessScope(val wireName: String) {
    STATUS_READ("status:read"),
    DOCUMENTS_SEARCH("documents:search"),
    DOCUMENTS_READ("documents:read"),
    LABS_READ("labs:read"),
    HEALTH_READ("health:read"),
    MEDICATIONS_READ("medications:read"),
    CONVERSATIONS_READ("conversations:read"),
    HEALTH_PROPOSE("health:propose"),
    INFERENCE_INVOKE("inference:invoke"),
}

data class IntegrationGrant(
    val id: GrantId,
    val clientLabel: String,
    val scopes: Set<AccessScope>,
    val createdAt: Long,
    val expiresAt: Long,
    val revokedAt: Long? = null,
) {
    fun isActive(nowMillis: Long): Boolean = revokedAt == null && nowMillis < expiresAt
}

enum class AuditOutcome {
    ALLOWED,
    DENIED,
    RATE_LIMITED,
    BUSY,
    ERROR,
}

data class AccessAuditEntry(
    val id: String,
    val timestamp: Long,
    val principalLabel: String,
    val action: String,
    val requiredScope: String,
    val outcome: AuditOutcome,
    val resourceCount: Int = 0,
)

interface AuditRepository {
    suspend fun recordAudit(entry: AccessAuditEntry)
    suspend fun listRecentAudit(limit: Int = 100): List<AccessAuditEntry>
    suspend fun clearAudit()
}
