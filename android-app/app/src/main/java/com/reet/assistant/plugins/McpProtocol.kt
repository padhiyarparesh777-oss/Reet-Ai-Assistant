package com.reet.assistant.plugins

import com.reet.assistant.data.McpServerRecord

data class McpHttpResponse(
    val statusCode: Int,
    val jsonBody: String,
)

data class CachedMcpTool(
    val serverId: Long,
    val serverName: String,
    val originalName: String,
    val qualifiedName: String,
    val description: String,
    val params: List<ToolParamSpec>,
)

object McpAuthHelper {
    fun isAuthorized(authHeader: String?, expectedToken: String): Boolean {
        val expected = expectedToken.trim()
        if (expected.isEmpty()) return true
        val raw = authHeader?.trim().orEmpty()
        if (!raw.startsWith("Bearer ", ignoreCase = true)) return false
        val provided = raw.substring(7).trim()
        return constantTimeEquals(provided, expected)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }
}

object McpConfigBuilder {
    fun buildClientConfigJson(endpointUrl: String, bearerToken: String): String {
        val escUrl = McpJsonCodec.escape(endpointUrl)
        val escTok = McpJsonCodec.escape(bearerToken)
        return """
            {
              "mcpServers": {
                "reet-ai": {
                  "type": "http",
                  "url": "$escUrl",
                  "headers": {
                    "Authorization": "Bearer $escTok"
                  }
                }
              }
            }
        """.trimIndent()
    }
}

object McpSseHelper {
    fun extractJsonFromMcpResponse(rawBody: String): String? {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return trimmed

        var lastDataJson: String? = null
        val buffer = StringBuilder()
        for (line in trimmed.lineSequence()) {
            val clean = line.trimEnd('\r')
            when {
                clean.startsWith("data:") -> {
                    val piece = clean.removePrefix("data:").trim()
                    if (piece.isNotEmpty() && piece != "[DONE]") {
                        if (buffer.isNotEmpty()) buffer.append('\n')
                        buffer.append(piece)
                    }
                }
                clean.isEmpty() -> {
                    if (buffer.isNotEmpty()) {
                        lastDataJson = buffer.toString().trim()
                        buffer.clear()
                    }
                }
            }
        }
        if (buffer.isNotEmpty()) {
            lastDataJson = buffer.toString().trim()
        }
        return lastDataJson
    }
}

object McpRemoteToolMapper {
    fun qualifyName(serverId: Long, remoteToolName: String): String {
        val safeName = remoteToolName
            .replace(Regex("""[^a-zA-Z0-9_-]"""), "_")
            .trim('_')
            .ifBlank { "tool" }
        return "mcp_${serverId}_$safeName".take(64)
    }

    fun parseCachedTools(server: McpServerRecord): List<CachedMcpTool> {
        val parsed = McpJsonCodec.parse(server.toolsJson) as? List<*> ?: return emptyList()
        val out = mutableListOf<CachedMcpTool>()
        for (entry in parsed) {
            val map = entry as? Map<*, *> ?: continue
            val name = (map["name"] as? String)?.trim().orEmpty()
            if (name.isEmpty()) continue
            val desc = (map["description"] as? String).orEmpty().ifBlank { "Remote MCP tool from ${server.name}" }
            val schema = map["inputSchema"] as? Map<*, *>
            val props = schema?.get("properties") as? Map<*, *>
            val requiredList = (schema?.get("required") as? List<*>)?.mapNotNull { it as? String }?.toSet() ?: emptySet()

            val params = props?.entries?.mapNotNull { (k, v) ->
                val pName = (k as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val pObj = v as? Map<*, *>
                val pTypeRaw = (pObj?.get("type") as? String)?.uppercase() ?: "STRING"
                val pType = when (pTypeRaw) {
                    "INTEGER", "INT" -> "INTEGER"
                    "NUMBER", "FLOAT", "DOUBLE" -> "NUMBER"
                    "BOOLEAN", "BOOL" -> "BOOLEAN"
                    else -> "STRING"
                }
                val pDesc = (pObj?.get("description") as? String).orEmpty().ifBlank { pName }
                ToolParamSpec(
                    name = pName,
                    type = pType,
                    description = pDesc,
                    required = pName in requiredList,
                )
            } ?: emptyList()

            out.add(
                CachedMcpTool(
                    serverId = server.id,
                    serverName = server.name,
                    originalName = name,
                    qualifiedName = qualifyName(server.id, name),
                    description = "[MCP: ${server.name}] $desc",
                    params = params,
                )
            )
        }
        return out
    }
}

object McpJsonRpcEngine {
    const val PROTOCOL_VERSION = "2025-03-26"

    suspend fun handleRequest(
        rawJson: String,
        tools: List<PluginToolSpec>,
        executeTool: suspend (String, Map<String, String>) -> String,
    ): McpHttpResponse {
        val root = McpJsonCodec.parse(rawJson.trim()) as? Map<*, *>
            ?: return McpHttpResponse(400, jsonError("null", -32700, "Parse error: invalid JSON"))

        val method = root["method"] as? String
            ?: return McpHttpResponse(400, jsonError(formatId(root["id"]), -32600, "Invalid Request: missing method"))

        val idVal = root["id"]
        if (idVal == null || method.startsWith("notifications/")) {
            return McpHttpResponse(202, "")
        }
        val idJson = formatId(idVal)

        return when (method) {
            "initialize" -> {
                val body = """{"jsonrpc":"2.0","id":$idJson,"result":{"protocolVersion":"$PROTOCOL_VERSION","capabilities":{"tools":{"listChanged":false}},"serverInfo":{"name":"reet-ai-mcp","version":"1.3.0"}}}"""
                McpHttpResponse(200, body)
            }
            "ping" -> McpHttpResponse(200, """{"jsonrpc":"2.0","id":$idJson,"result":{}}""")
            "tools/list" -> {
                val toolsJson = tools.joinToString(",") { toolToMcpJson(it) }
                McpHttpResponse(200, """{"jsonrpc":"2.0","id":$idJson,"result":{"tools":[$toolsJson]}}""")
            }
            "tools/call" -> {
                val params = root["params"] as? Map<*, *>
                    ?: return McpHttpResponse(200, jsonError(idJson, -32602, "Invalid params: missing object"))
                val toolName = (params["name"] as? String)?.trim().orEmpty()
                if (toolName.isEmpty()) {
                    return McpHttpResponse(200, jsonError(idJson, -32602, "Invalid params: missing tool name"))
                }
                val toolSpec = tools.firstOrNull { it.name == toolName }
                    ?: return McpHttpResponse(200, jsonError(idJson, -32602, "Unknown or disabled tool '$toolName'"))
                if (toolSpec.requiresConfirmation) {
                    val escBlocked = McpJsonCodec.escape(
                        "Tool '$toolName' requires in-app user confirmation and cannot be executed over MCP. Open Reet in chat and confirm this action there."
                    )
                    return McpHttpResponse(
                        200,
                        """{"jsonrpc":"2.0","id":$idJson,"result":{"content":[{"type":"text","text":"$escBlocked"}],"isError":true}}""",
                    )
                }
                val rawArgs = params["arguments"] as? Map<*, *> ?: emptyMap<Any, Any>()
                val stringArgs = LinkedHashMap<String, String>()
                for ((k, v) in rawArgs) {
                    val key = (k as? String)?.trim().orEmpty()
                    if (key.isNotEmpty() && v != null) {
                        stringArgs[key] = v.toString()
                    }
                }
                return try {
                    val text = executeTool(toolName, stringArgs)
                    val escText = McpJsonCodec.escape(text)
                    McpHttpResponse(
                        200,
                        """{"jsonrpc":"2.0","id":$idJson,"result":{"content":[{"type":"text","text":"$escText"}],"isError":false}}""",
                    )
                } catch (e: Exception) {
                    val escErr = McpJsonCodec.escape(e.message ?: "Tool execution failed")
                    McpHttpResponse(
                        200,
                        """{"jsonrpc":"2.0","id":$idJson,"result":{"content":[{"type":"text","text":"$escErr"}],"isError":true}}""",
                    )
                }
            }
            else -> McpHttpResponse(200, jsonError(idJson, -32601, "Method not found: $method"))
        }
    }

    private fun toolToMcpJson(spec: PluginToolSpec): String {
        val propsJson = spec.params.joinToString(",") { p ->
            val jsonType = when (p.type.uppercase()) {
                "INTEGER" -> "integer"
                "NUMBER" -> "number"
                "BOOLEAN" -> "boolean"
                else -> "string"
            }
            """"${McpJsonCodec.escape(p.name)}":{"type":"$jsonType","description":"${McpJsonCodec.escape(p.description)}"}"""
        }
        val reqJson = spec.params
            .filter { it.required }
            .joinToString(",") { """"${McpJsonCodec.escape(it.name)}"""" }
        return """{"name":"${McpJsonCodec.escape(spec.name)}","description":"${McpJsonCodec.escape(spec.description)}","inputSchema":{"type":"object","properties":{$propsJson},"required":[$reqJson]}}"""
    }

    private fun formatId(idVal: Any?): String = when (idVal) {
        null -> "null"
        is Number -> idVal.toString()
        is Boolean -> idVal.toString()
        else -> """"${McpJsonCodec.escape(idVal.toString())}""""
    }

    private fun jsonError(idJson: String, code: Int, message: String): String {
        return """{"jsonrpc":"2.0","id":$idJson,"error":{"code":$code,"message":"${McpJsonCodec.escape(message)}"}}"""
    }
}

object McpJsonCodec {
    fun escape(raw: String): String {
        val sb = StringBuilder(raw.length + 12)
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u%04x".format(ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    fun parse(input: String): Any? {
        if (input.isBlank()) return null
        return try {
            val parser = JsonReader(input)
            parser.readValue()
        } catch (_: Exception) {
            null
        }
    }

    private class JsonReader(private val src: String) {
        private var pos = 0

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun readValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                else -> readNumber()
            }
        }

        private fun readObject(): Map<String, Any?> {
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWs()
                if (pos >= src.length || src[pos] != '"') break
                val key = readString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') break
                pos++
                map[key] = readValue()
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else {
                    if (pos < src.length && src[pos] == '}') pos++
                    break
                }
            }
            return map
        }

        private fun readArray(): List<Any?> {
            pos++
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                list.add(readValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else {
                    if (pos < src.length && src[pos] == ']') pos++
                    break
                }
            }
            return list
        }

        private fun readString(): String {
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) break
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 <= src.length) {
                                    val hex = src.substring(pos, pos + 4)
                                    pos += 4
                                    hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                                }
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return sb.toString()
        }

        private fun readLiteral(token: String, value: Any?): Any? {
            if (src.startsWith(token, pos)) {
                pos += token.length
                return value
            }
            return null
        }

        private fun readNumber(): Number? {
            val start = pos
            while (pos < src.length) {
                val c = src[pos]
                if (c.isDigit() || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') {
                    pos++
                } else {
                    break
                }
            }
            val raw = src.substring(start, pos)
            return raw.toLongOrNull() ?: raw.toDoubleOrNull()
        }
    }
}
