package org.opensanum.application.interoperability

import java.util.UUID
import org.opensanum.domain.common.Clock
import org.opensanum.domain.interoperability.AccessAuditEntry
import org.opensanum.domain.interoperability.AccessScope
import org.opensanum.domain.interoperability.AuditOutcome
import org.opensanum.domain.interoperability.AuditRepository
import org.opensanum.domain.interoperability.IntegrationGrant
import org.opensanum.domain.interoperability.Principal

class AuthorizationService(
    private val auditRepository: AuditRepository,
    private val clock: Clock,
    private val isAppLocked: () -> Boolean,
    private val activeGrantProvider: () -> IntegrationGrant?,
) {
    suspend fun authorize(
        principal: Principal,
        scope: AccessScope,
        action: String,
    ): Boolean {
        val now = clock.nowMillis()
        val label = principalLabel(principal)
        val allowed = when (principal) {
            Principal.LocalUser -> !isAppLocked()
            Principal.LocalModel -> !isAppLocked()
            is Principal.ExternalMcpClient -> {
                if (isAppLocked()) {
                    false
                } else {
                    val grant = activeGrantProvider()
                    grant != null &&
                        grant.isActive(now) &&
                        scope in grant.scopes
                }
            }
        }
        auditRepository.recordAudit(
            AccessAuditEntry(
                id = UUID.randomUUID().toString(),
                timestamp = now,
                principalLabel = label,
                action = action,
                requiredScope = scope.wireName,
                outcome = if (allowed) AuditOutcome.ALLOWED else AuditOutcome.DENIED,
            ),
        )
        return allowed
    }

    suspend fun recordOutcome(
        principal: Principal,
        scope: AccessScope,
        action: String,
        outcome: AuditOutcome,
        resourceCount: Int = 0,
    ) {
        auditRepository.recordAudit(
            AccessAuditEntry(
                id = UUID.randomUUID().toString(),
                timestamp = clock.nowMillis(),
                principalLabel = principalLabel(principal),
                action = action,
                requiredScope = scope.wireName,
                outcome = outcome,
                resourceCount = resourceCount,
            ),
        )
    }

    private fun principalLabel(principal: Principal): String = when (principal) {
        Principal.LocalUser -> "local_user"
        Principal.LocalModel -> "local_model"
        is Principal.ExternalMcpClient -> "mcp:${principal.label.take(32)}"
    }
}
