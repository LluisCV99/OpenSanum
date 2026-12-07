package org.opensanum.app

import org.opensanum.domain.interoperability.AccessScope
import org.opensanum.domain.interoperability.IntegrationGrant

internal data class McpAccess(
    val url: String,
    val token: String,
    val expiresAtMillis: Long,
    val grant: IntegrationGrant,
)

internal interface McpEndpoint {
    fun start(clientLabel: String, scopes: Set<AccessScope>): McpAccess
    fun updateScopes(scopes: Set<AccessScope>)
    fun activeGrant(): IntegrationGrant?
    fun stop()
}
