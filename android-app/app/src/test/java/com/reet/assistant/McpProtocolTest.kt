package com.reet.assistant

import com.reet.assistant.data.McpServerRecord
import com.reet.assistant.plugins.LocalSkillRouter
import com.reet.assistant.plugins.McpAuthHelper
import com.reet.assistant.plugins.McpConfigBuilder
import com.reet.assistant.plugins.McpJsonCodec
import com.reet.assistant.plugins.McpJsonRpcEngine
import com.reet.assistant.plugins.McpRemoteToolMapper
import com.reet.assistant.plugins.McpSseHelper
import com.reet.assistant.plugins.PluginToolSpec
import com.reet.assistant.plugins.ToolParamSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpProtocolTest {
    private val sampleTools = listOf(
        PluginToolSpec(
            name = "open_app",
            category = "phone",
            description = "Open an installed app.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("app_name", "STRING", "App name")),
        ),
        PluginToolSpec(
            name = "screen_tap_node",
            category = "screen_control",
            description = "Tap element by index.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("index", "INTEGER", "Node index")),
        ),
    )

    @Test
    fun validatesBearerAuthorizationTokensCorrectly() {
        assertTrue(McpAuthHelper.isAuthorized("Bearer reet_secret_123", "reet_secret_123"))
        assertTrue(McpAuthHelper.isAuthorized("bearer reet_secret_123", "reet_secret_123"))
        assertFalse(McpAuthHelper.isAuthorized("Bearer wrong", "reet_secret_123"))
        assertFalse(McpAuthHelper.isAuthorized(null, "reet_secret_123"))
        assertTrue(McpAuthHelper.isAuthorized(null, ""))
    }

    @Test
    fun handlesInitializePingListAndCallOverJsonRpc() = runBlocking {
        val initResp = McpJsonRpcEngine.handleRequest(
            rawJson = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""",
            tools = sampleTools,
        ) { _, _ -> "" }
        assertEquals(200, initResp.statusCode)
        assertTrue(initResp.jsonBody.contains(McpJsonRpcEngine.PROTOCOL_VERSION))
        assertTrue(initResp.jsonBody.contains("reet-ai-mcp"))

        val notifResp = McpJsonRpcEngine.handleRequest(
            rawJson = """{"jsonrpc":"2.0","method":"notifications/initialized"}""",
            tools = sampleTools,
        ) { _, _ -> "" }
        assertEquals(202, notifResp.statusCode)

        val listResp = McpJsonRpcEngine.handleRequest(
            rawJson = """{"jsonrpc":"2.0","id":2,"method":"tools/list"}""",
            tools = sampleTools,
        ) { _, _ -> "" }
        assertEquals(200, listResp.statusCode)
        assertTrue(listResp.jsonBody.contains("open_app"))
        assertTrue(listResp.jsonBody.contains("screen_tap_node"))

        val callResp = McpJsonRpcEngine.handleRequest(
            rawJson = """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"open_app","arguments":{"app_name":"Paytm"}}}""",
            tools = sampleTools,
        ) { name, args ->
            "Ran $name for ${args["app_name"]}"
        }
        assertEquals(200, callResp.statusCode)
        assertTrue(callResp.jsonBody.contains("Ran open_app for Paytm"))
        assertTrue(callResp.jsonBody.contains(""""isError":false"""))

        val badMethod = McpJsonRpcEngine.handleRequest(
            rawJson = """{"jsonrpc":"2.0","id":4,"method":"unknown/op"}""",
            tools = sampleTools,
        ) { _, _ -> "" }
        assertTrue(badMethod.jsonBody.contains("-32601"))
    }

    @Test
    fun extractsSseAndPlainJsonMcpPayloads() {
        val sse = """
            event: message
            data: {"jsonrpc":"2.0","id":2,"result":{"tools":[]}}

        """.trimIndent()
        val extracted = McpSseHelper.extractJsonFromMcpHttpResponse(sse)
        assertEquals("""{"jsonrpc":"2.0","id":2,"result":{"tools":[]}}""", extracted)

        val plain = """{"jsonrpc":"2.0","id":1,"result":{}}"""
        assertEquals(plain, McpSseHelper.extractJsonFromMcpHttpResponse(plain))
    }

    @Test
    fun parsesCachedRemoteMcpToolsAndBuildsValidConfigJson() {
        val cachedJson = """
            [
              {
                "name": "android_tap_node",
                "description": "Tap UI node",
                "inputSchema": {
                  "type": "object",
                  "properties": {
                    "index": { "type": "integer", "description": "Element index" }
                  },
                  "required": ["index"]
                }
              }
            ]
        """.trimIndent()
        val server = McpServerRecord(
            id = 5L,
            name = "ARC MCP",
            serverUrl = "http://127.0.0.1:8080/mcp",
            authToken = "tok123",
            enabled = true,
            toolsJson = cachedJson,
            lastSyncedAt = 100L,
            createdAt = 100L,
        )
        val parsed = McpRemoteToolMapper.parseCachedTools(server)
        assertEquals(1, parsed.size)
        assertEquals("mcp_5_android_tap_node", parsed[0].qualifiedName)
        assertEquals("android_tap_node", parsed[0].originalName)
        assertEquals("INTEGER", parsed[0].params[0].type)
        assertTrue(parsed[0].params[0].required)

        val configStr = McpConfigBuilder.buildClientConfigJson("http://127.0.0.1:8765/mcp", "reet_abc")
        val parsedConfig = McpJsonCodec.parse(configStr) as? Map<*, *>
        assertNotNull(parsedConfig?.get("mcpServers"))
    }

    @Test
    fun routesIndexedNodeTapsLocally() {
        val match = LocalSkillRouter.match("tap #2")
        assertEquals("screen_tap_node", match?.toolName)
        assertEquals("2", match?.args?.get("index"))
    }
}
