package org.opensanum.application.interoperability

import org.json.JSONArray
import org.json.JSONObject
import org.opensanum.application.inference.GenerationCoordinator
import org.opensanum.application.tools.ToolInvoker
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.Clock
import org.opensanum.domain.inference.ModelRepository
import org.opensanum.domain.interoperability.AccessScope
import org.opensanum.domain.interoperability.AuditOutcome
import org.opensanum.domain.interoperability.IntegrationGrant
import org.opensanum.domain.interoperability.Principal

class McpRequestHandler(
    private val modelRepository: ModelRepository,
    private val toolInvoker: ToolInvoker,
    private val authorizationService: AuthorizationService,
    private val generationCoordinator: GenerationCoordinator,
    private val clock: Clock,
    private val activeGrantProvider: () -> IntegrationGrant?,
) {
    private val windowTimestamps = ArrayDeque<Long>()

    suspend fun handle(requestJson: JSONObject): JSONObject? {
        val id = requestJson.opt("id")
        if (requestJson.optString("jsonrpc") != "2.0" ||
            (id != null && id !is String && id !is Number)
        ) {
            return rpcError(null, -32600, "Invalid Request")
        }
        val method = requestJson.optString("method")
        if (id == null) {
            // Notification (e.g. notifications/initialized)
            return null
        }

        val params = requestJson.optJSONObject("params")
        return when (method) {
            "initialize" -> {
                val requested = params?.optString("protocolVersion").orEmpty()
                val negotiated = if (requested in SUPPORTED_VERSIONS) requested else LATEST_VERSION
                rpcResult(
                    id,
                    JSONObject()
                        .put("protocolVersion", negotiated)
                        .put("capabilities", JSONObject().put("tools", JSONObject()))
                        .put("serverInfo", JSONObject().put("name", "OpenSanum").put("version", "1.0.0")),
                )
            }

            "ping" -> rpcResult(id, JSONObject())

            "tools/list" -> {
                val now = clock.nowMillis()
                val grant = activeGrantProvider()
                val activeScopes = if (grant != null && grant.isActive(now)) grant.scopes else emptySet()
                val tools = JSONArray()

                // Always expose non-PHI model status tool when STATUS_READ or any grant is active
                tools.put(
                    JSONObject()
                        .put("name", "get_model_status")
                        .put("description", "Read whether the local MedGemma weights are installed.")
                        .put(
                            "inputSchema",
                            JSONObject()
                                .put("type", "object")
                                .put("properties", JSONObject())
                                .put("additionalProperties", false),
                        ),
                )

                for (desc in toolInvoker.descriptors) {
                    if (desc.requiredScope in activeScopes) {
                        tools.put(
                            JSONObject()
                                .put("name", desc.name)
                                .put("description", desc.description)
                                .put("inputSchema", desc.inputSchema),
                        )
                    }
                }

                if (AccessScope.INFERENCE_INVOKE in activeScopes) {
                    tools.put(
                        JSONObject()
                            .put("name", "ask_medgemma")
                            .put("description", "Invoke local MedGemma model with a standalone informational prompt (no automatic health context).")
                            .put(
                                "inputSchema",
                                JSONObject()
                                    .put("type", "object")
                                    .put(
                                        "properties",
                                        JSONObject().put(
                                            "prompt",
                                            JSONObject().put("type", "string").put("description", "Prompt text"),
                                        ),
                                    )
                                    .put("required", JSONArray().put("prompt"))
                                    .put("additionalProperties", false),
                            ),
                    )
                }
                rpcResult(id, JSONObject().put("tools", tools))
            }

            "tools/call" -> handleToolCall(id, params)

            else -> rpcError(id, -32601, "Method not found")
        }
    }

    private suspend fun handleToolCall(id: Any, params: JSONObject?): JSONObject {
        val grant = activeGrantProvider()
        val principal = Principal.ExternalMcpClient(
            sessionId = grant?.id?.value ?: "ungranted",
            label = grant?.clientLabel ?: "unknown",
        )
        if (!checkRateLimit()) {
            authorizationService.recordOutcome(
                principal = principal,
                scope = AccessScope.STATUS_READ,
                action = "mcp:rate_limit",
                outcome = AuditOutcome.RATE_LIMITED,
            )
            return rpcError(id, -32029, "Rate limit exceeded")
        }

        val toolName = params?.optString("name").orEmpty()
        val arguments = params?.optJSONObject("arguments") ?: JSONObject()

        if (toolName == "get_model_status") {
            if (arguments.length() != 0) {
                return rpcError(id, -32602, "Invalid tool arguments")
            }
            if (!authorizationService.authorize(principal, AccessScope.STATUS_READ, "mcp:get_model_status")) {
                return rpcError(id, -32001, "Unauthorized")
            }
            val payload = JSONObject().put("modelInstalled", modelRepository.isInstalled())
            return toolOk(id, payload)
        }

        if (toolName == "ask_medgemma") {
            val prompt = arguments.optString("prompt", "").trim()
            if (prompt.isBlank() || arguments.length() != 1) {
                return rpcError(id, -32602, "Invalid tool arguments")
            }
            if (!authorizationService.authorize(principal, AccessScope.INFERENCE_INVOKE, "mcp:ask_medgemma")) {
                return rpcError(id, -32001, "Unauthorized")
            }
            val result = generationCoordinator.runSingleShotForMcp(prompt.take(2000), AppLocale.EN)
            return result.fold(
                onSuccess = { text ->
                    toolOk(id, JSONObject().put("response", text))
                },
                onFailure = { err ->
                    val code = if (err.message == "BUSY") -32002 else -32003
                    rpcError(id, code, err.message ?: "Inference unavailable")
                },
            )
        }

        val exec = toolInvoker.invoke(principal, toolName, arguments)
        return when (exec.errorCode) {
            null -> toolOk(id, exec.structuredJson)
            "UNKNOWN_TOOL", "INVALID_ARGUMENTS" -> rpcError(id, -32602, exec.structuredJson.optString("message"))
            "UNAUTHORIZED" -> rpcError(id, -32001, "Unauthorized")
            else -> rpcError(id, -32000, exec.structuredJson.optString("message"))
        }
    }

    @Synchronized
    private fun checkRateLimit(): Boolean {
        val now = clock.nowMillis()
        while (windowTimestamps.isNotEmpty() && now - windowTimestamps.first() > 60_000L) {
            windowTimestamps.removeFirst()
        }
        if (windowTimestamps.size >= MAX_REQUESTS_PER_MINUTE) return false
        windowTimestamps.addLast(now)
        return true
    }

    private fun toolOk(id: Any, structured: JSONObject): JSONObject = rpcResult(
        id,
        JSONObject()
            .put("structuredContent", structured)
            .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", structured.toString()))),
    )

    private fun rpcResult(id: Any?, result: JSONObject): JSONObject =
        JSONObject().put("jsonrpc", "2.0").put("id", id ?: JSONObject.NULL).put("result", result)

    private fun rpcError(id: Any?, code: Int, message: String): JSONObject =
        JSONObject().put("jsonrpc", "2.0").put("id", id ?: JSONObject.NULL)
            .put("error", JSONObject().put("code", code).put("message", message))

    companion object {
        const val LATEST_VERSION = "2025-11-25"
        val SUPPORTED_VERSIONS = setOf("2025-11-25", "2025-03-26")
        const val MAX_REQUESTS_PER_MINUTE = 30
    }
}
