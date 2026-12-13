package com.reet.assistant.plugins

import com.reet.assistant.data.McpServerRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class McpSyncResult(
    val toolsJson: String,
    val toolCount: Int,
    val serverTitle: String,
)

object McpClientManager {
    suspend fun syncServerTools(server: McpServerRecord): McpSyncResult = withContext(Dispatchers.IO) {
        val (initRoot, sessionId) = sendRpc(
            serverUrl = server.serverUrl,
            authToken = server.authToken,
            sessionId = null,
            payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", 1)
                put("method", "initialize")
                put(
                    "params",
                    JSONObject().apply {
                        put("protocolVersion", McpJsonRpcEngine.PROTOCOL_VERSION)
                        put("capabilities", JSONObject())
                        put(
                            "clientInfo",
                            JSONObject().apply {
                                put("name", "reet-ai-android")
                                put("version", "1.3.0")
                            },
                        )
                    },
                )
            },
        )
        val serverTitle = initRoot
            ?.optJSONObject("result")
            ?.optJSONObject("serverInfo")
            ?.optString("name", server.name)
            ?.ifBlank { server.name }
            ?: server.name

        runCatching {
            sendRpc(
                serverUrl = server.serverUrl,
                authToken = server.authToken,
                sessionId = sessionId,
                payload = JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("method", "notifications/initialized")
                },
            )
        }

        val (toolsRoot, _) = sendRpc(
            serverUrl = server.serverUrl,
            authToken = server.authToken,
            sessionId = sessionId,
            payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", 2)
                put("method", "tools/list")
                put("params", JSONObject())
            },
        )
        val errObj = toolsRoot?.optJSONObject("error")
        if (errObj != null) {
            throw IllegalStateException("MCP tools/list error: ${errObj.optString("message", "Unknown")}")
        }
        val toolsArr = toolsRoot?.optJSONObject("result")?.optJSONArray("tools") ?: JSONArray()
        McpSyncResult(
            toolsJson = toolsArr.toString(),
            toolCount = toolsArr.length(),
            serverTitle = serverTitle,
        )
    }

    suspend fun callRemoteTool(
        server: McpServerRecord,
        remoteToolName: String,
        argsMap: Map<String, Any?>,
    ): String = withContext(Dispatchers.IO) {
        val (_, sessionId) = sendRpc(
            serverUrl = server.serverUrl,
            authToken = server.authToken,
            sessionId = null,
            payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", 1)
                put("method", "initialize")
                put(
                    "params",
                    JSONObject().apply {
                        put("protocolVersion", McpJsonRpcEngine.PROTOCOL_VERSION)
                        put("capabilities", JSONObject())
                        put(
                            "clientInfo",
                            JSONObject().apply {
                                put("name", "reet-ai-android")
                                put("version", "1.3.0")
                            },
                        )
                    },
                )
            },
        )

        runCatching {
            sendRpc(
                serverUrl = server.serverUrl,
                authToken = server.authToken,
                sessionId = sessionId,
                payload = JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("method", "notifications/initialized")
                },
            )
        }

        val argsJson = JSONObject()
        for ((k, v) in argsMap) {
            if (v != null) argsJson.put(k, v)
        }

        val (callRoot, _) = sendRpc(
            serverUrl = server.serverUrl,
            authToken = server.authToken,
            sessionId = sessionId,
            payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", 3)
                put("method", "tools/call")
                put(
                    "params",
                    JSONObject().apply {
                        put("name", remoteToolName)
                        put("arguments", argsJson)
                    },
                )
            },
        )
        val errObj = callRoot?.optJSONObject("error")
        if (errObj != null) {
            return@withContext "MCP error (${server.name}/$remoteToolName): ${errObj.optString("message", "Failed")}"
        }
        val resultObj = callRoot?.optJSONObject("result")
            ?: return@withContext "Empty MCP response from ${server.name}."
        val contentArr = resultObj.optJSONArray("content") ?: JSONArray()
        val parts = mutableListOf<String>()
        for (i in 0 until contentArr.length()) {
            val item = contentArr.optJSONObject(i) ?: continue
            val text = item.optString("text", "").trim()
            if (text.isNotEmpty()) {
                parts.add(text)
            } else if (item.has("mimeType")) {
                parts.add("[${item.optString("mimeType")} content returned]")
            }
        }
        val joined = parts.joinToString("\n").ifBlank { resultObj.toString() }
        if (resultObj.optBoolean("isError", false)) {
            "MCP tool error: $joined"
        } else {
            joined
        }
    }

    private fun sendRpc(
        serverUrl: String,
        authToken: String,
        sessionId: String?,
        payload: JSONObject,
    ): Pair<JSONObject?, String?> {
        val cleanUrl = serverUrl.trim()
        require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            "MCP Server URL must start with http:// or https://"
        }
        val conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json, text/event-stream")
            setRequestProperty("User-Agent", "Reet-AI-MCP-Client/1.3")
            if (authToken.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer ${authToken.trim()}")
            }
            if (!sessionId.isNullOrBlank()) {
                setRequestProperty("Mcp-Session-Id", sessionId)
            }
        }

        return try {
            conn.outputStream.use { out ->
                out.write(payload.toString().toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val nextSession = conn.getHeaderField("Mcp-Session-Id")
                ?: conn.getHeaderField("mcp-session-id")
                ?: sessionId
            if (code !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw IllegalStateException("HTTP $code from MCP server: ${errBody.take(180)}")
            }
            val rawBody = conn.inputStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val jsonStr = McpSseHelper.extractJsonFromMcpResponse(rawBody)
            val parsed = jsonStr?.let { runCatching { JSONObject(it) }.getOrNull() }
            parsed to nextSession
        } finally {
            conn.disconnect()
        }
    }
}
