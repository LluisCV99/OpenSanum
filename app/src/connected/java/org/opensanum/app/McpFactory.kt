package org.opensanum.app

import android.os.SystemClock
import android.util.Base64
import fi.iki.elonen.NanoHTTPD
import java.io.DataInputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.opensanum.application.interoperability.McpRequestHandler
import org.opensanum.domain.common.GrantId
import org.opensanum.domain.interoperability.AccessScope
import org.opensanum.domain.interoperability.IntegrationGrant

internal fun createMcpEndpoint(handler: McpRequestHandler): McpEndpoint = LocalMcpEndpoint(handler)

private class LocalMcpEndpoint(
    private val handler: McpRequestHandler,
) : McpEndpoint {
    private var server: LocalMcpServer? = null
    private var expiry: ScheduledExecutorService? = null
    @Volatile
    private var currentGrant: IntegrationGrant? = null

    @Synchronized
    override fun start(clientLabel: String, scopes: Set<AccessScope>): McpAccess {
        stop()
        val tokenBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val token = Base64.encodeToString(tokenBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val now = System.currentTimeMillis()
        val expiresAt = now + TimeUnit.MINUTES.toMillis(15)
        val grant = IntegrationGrant(
            id = GrantId.random(),
            clientLabel = clientLabel.trim().ifBlank { "LocalClient" }.take(32),
            scopes = scopes + AccessScope.STATUS_READ,
            createdAt = now,
            expiresAt = expiresAt,
        )
        currentGrant = grant

        val listener = LocalMcpServer(handler, token)
        try {
            listener.start(5000, true)
            server = listener
            expiry = Executors.newSingleThreadScheduledExecutor().also { scheduler ->
                scheduler.schedule({
                    synchronized(this) {
                        if (server === listener) stop()
                    }
                }, 15, TimeUnit.MINUTES)
            }
            return McpAccess(
                url = "http://127.0.0.1:${listener.listeningPort}/mcp",
                token = token,
                expiresAtMillis = expiresAt,
                grant = grant,
            )
        } catch (failure: Exception) {
            listener.stop()
            stop()
            throw failure
        }
    }

    @Synchronized
    override fun updateScopes(scopes: Set<AccessScope>) {
        currentGrant = currentGrant?.copy(scopes = scopes + AccessScope.STATUS_READ)
    }

    override fun activeGrant(): IntegrationGrant? = currentGrant

    @Synchronized
    override fun stop() {
        currentGrant = currentGrant?.copy(revokedAt = System.currentTimeMillis())
        currentGrant = null
        expiry?.shutdownNow()
        expiry = null
        server?.stop()
        server = null
    }
}

internal class LocalMcpServer(
    private val handler: McpRequestHandler,
    token: String,
) : NanoHTTPD("127.0.0.1", 0) {

    private val secret = "Bearer $token".toByteArray(Charsets.UTF_8)
    private val expiresElapsed = SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(15)

    override fun serve(session: IHTTPSession): Response {
        val headers = session.headers
        val expectedHost = "127.0.0.1:$listeningPort"
        if (headers["origin"] != null || headers["host"] != expectedHost) {
            return reply(Response.Status.FORBIDDEN)
        }
        val provided = headers["authorization"].orEmpty().toByteArray(Charsets.UTF_8)
        if (SystemClock.elapsedRealtime() >= expiresElapsed || !MessageDigest.isEqual(secret, provided)) {
            return reply(Response.Status.UNAUTHORIZED)
        }
        if (session.uri != "/mcp") return reply(Response.Status.NOT_FOUND)
        if (session.method != Method.POST) return reply(Response.Status.METHOD_NOT_ALLOWED)
        val protoHeader = headers["mcp-protocol-version"]
        if (protoHeader != null && protoHeader !in McpRequestHandler.SUPPORTED_VERSIONS) {
            return reply(Response.Status.BAD_REQUEST)
        }
        if (headers["content-type"]?.substringBefore(';')?.trim() != "application/json" ||
            headers.containsKey("transfer-encoding")
        ) {
            return reply(Response.Status.BAD_REQUEST)
        }
        val length = headers["content-length"]?.toIntOrNull() ?: return reply(Response.Status.BAD_REQUEST)
        if (length !in 1..16384) return reply(Response.Status.BAD_REQUEST)

        val requestJson = try {
            val body = ByteArray(length)
            DataInputStream(session.inputStream).readFully(body)
            JSONObject(body.toString(Charsets.UTF_8))
        } catch (_: Exception) {
            val err = JSONObject().put("jsonrpc", "2.0").put("id", JSONObject.NULL)
                .put("error", JSONObject().put("code", -32700).put("message", "Parse error"))
            return reply(Response.Status.OK, err.toString())
        }

        val responseJson = runBlocking { handler.handle(requestJson) }
        return if (responseJson == null) {
            reply(Response.Status.ACCEPTED)
        } else {
            reply(Response.Status.OK, responseJson.toString())
        }
    }

    private fun reply(status: Response.Status, body: String = ""): Response =
        newFixedLengthResponse(status, "application/json", body).apply {
            addHeader("Cache-Control", "no-store")
            addHeader("Connection", "close")
        }
}
