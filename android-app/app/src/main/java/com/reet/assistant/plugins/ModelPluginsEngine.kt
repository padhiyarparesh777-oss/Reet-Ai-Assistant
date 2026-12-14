package com.reet.assistant.plugins

import android.content.Context
import com.reet.assistant.data.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class AiPluginRecord(
    val id: String,
    val name: String,
    val description: String,
    val triggerPrefix: String = "",
    val actionKind: String = "prompt",
    val actionTarget: String,
    val assignedAgents: Set<String> = DEFAULT_ALL_AGENTS,
    val enabled: Boolean = true,
    val preInstalled: Boolean = false,
    val category: String = "custom",
) {
    fun appliesToAgent(agentKey: String): Boolean {
        if (!enabled) return false
        if (assignedAgents.isEmpty()) return true
        return agentKey.uppercase(Locale.US) in assignedAgents
    }

    companion object {
        const val AGENT_REET = "REET"
        const val AGENT_FRIDAY = "FRIDAY"
        const val AGENT_JARVIS = "JARVIS"
        const val AGENT_CUSTOM = "CUSTOM"
        val DEFAULT_ALL_AGENTS = setOf(AGENT_REET, AGENT_FRIDAY, AGENT_JARVIS, AGENT_CUSTOM)
    }
}

data class PluginMatchOutcome(
    val plugin: AiPluginRecord,
    val extractedQuery: String,
)

data class ResolvedAgentPluginContext(
    val directOutput: String? = null,
    val systemAddendum: String = "",
    val webhookFacts: String = "",
    val usedPluginNames: List<String> = emptyList(),
)

object PreInstalledPluginsCatalog {
    val BUILT_INS: List<AiPluginRecord> = listOf(
        AiPluginRecord(
            id = "builtin_phone_ops",
            name = "Phone Control Pack",
            description = "Battery, flashlight, alarms, contacts, WhatsApp & screen control for Reet.",
            triggerPrefix = "",
            actionKind = "prompt",
            actionTarget = "You can use installed Android phone control, alarm, WhatsApp, and screen tools whenever Tittu asks to operate the phone.",
            assignedAgents = setOf(AiPluginRecord.AGENT_REET),
            enabled = true,
            preInstalled = true,
            category = "phone",
        ),
        AiPluginRecord(
            id = "builtin_live_weather",
            name = "Live Weather Forecast",
            description = "Zero-key Open-Meteo weather & temperature check (trigger: /weather or mausam).",
            triggerPrefix = "/weather, mausam",
            actionKind = "tool",
            actionTarget = "get_weather",
            assignedAgents = AiPluginRecord.DEFAULT_ALL_AGENTS,
            enabled = true,
            preInstalled = true,
            category = "daily",
        ),
        AiPluginRecord(
            id = "builtin_crypto_live",
            name = "Live Crypto Price (INR/USD)",
            description = "Fetches real-time CoinGecko prices (trigger: /crypto or /btc).",
            triggerPrefix = "/crypto, /btc",
            actionKind = "webhook",
            actionTarget = "https://api.coingecko.com/api/v3/simple/price?ids={query_or_bitcoin}&vs_currencies=usd,inr",
            assignedAgents = setOf(AiPluginRecord.AGENT_FRIDAY, AiPluginRecord.AGENT_JARVIS),
            enabled = true,
            preInstalled = true,
            category = "web",
        ),
        AiPluginRecord(
            id = "builtin_github_repo",
            name = "GitHub Repo Inspector",
            description = "Fetches live GitHub repository stars, issues & info (trigger: /gh owner/repo).",
            triggerPrefix = "/gh, /github",
            actionKind = "webhook",
            actionTarget = "https://api.github.com/repos/{query}",
            assignedAgents = setOf(AiPluginRecord.AGENT_FRIDAY),
            enabled = true,
            preInstalled = true,
            category = "coding",
        ),
        AiPluginRecord(
            id = "builtin_friday_coder",
            name = "Senior Code Architect",
            description = "Always equips Friday with sharp production-grade debugging & clean code style.",
            triggerPrefix = "",
            actionKind = "prompt",
            actionTarget = "Act as Tittu's 10x Senior Software Engineer. Prioritize bug-free code snippets, edge-case checks, and fast commands.",
            assignedAgents = setOf(AiPluginRecord.AGENT_FRIDAY),
            enabled = true,
            preInstalled = true,
            category = "coding",
        ),
        AiPluginRecord(
            id = "builtin_jarvis_researcher",
            name = "Deep First-Principles Analyst",
            description = "Equips Jarvis with structured step-by-step analysis & risk trade-offs.",
            triggerPrefix = "",
            actionKind = "prompt",
            actionTarget = "Think from first principles, lay out clear pros/cons, and give Tittu practical high-leverage recommendations.",
            assignedAgents = setOf(AiPluginRecord.AGENT_JARVIS),
            enabled = true,
            preInstalled = true,
            category = "coding",
        ),
        AiPluginRecord(
            id = "builtin_hinglish_translator",
            name = "Hinglish / English Translator",
            description = "Instant bilingual translation plugin (trigger: /tr or /translate <text>).",
            triggerPrefix = "/tr, /translate",
            actionKind = "prompt",
            actionTarget = "Translate Tittu's input cleanly into both natural conversational Hinglish and polished English with brief tone notes.",
            assignedAgents = AiPluginRecord.DEFAULT_ALL_AGENTS,
            enabled = true,
            preInstalled = true,
            category = "daily",
        ),
        AiPluginRecord(
            id = "builtin_wikipedia_summary",
            name = "Wikipedia Instant Wiki",
            description = "Pulls quick Wikipedia summary zero-key (trigger: /wiki <topic>).",
            triggerPrefix = "/wiki",
            actionKind = "tool",
            actionTarget = "wikipedia_search",
            assignedAgents = AiPluginRecord.DEFAULT_ALL_AGENTS,
            enabled = true,
            preInstalled = true,
            category = "web",
        ),
        AiPluginRecord(
            id = "builtin_currency_fx",
            name = "Live Currency Converter",
            description = "Live Frankfurter FX conversion (trigger: /fx 100 USD to INR).",
            triggerPrefix = "/fx",
            actionKind = "tool",
            actionTarget = "convert_currency",
            assignedAgents = AiPluginRecord.DEFAULT_ALL_AGENTS,
            enabled = true,
            preInstalled = true,
            category = "daily",
        ),
        AiPluginRecord(
            id = "builtin_daily_routine",
            name = "Smart Routine Launcher",
            description = "Runs morning/study/night checklists (trigger: /routine <name>).",
            triggerPrefix = "/routine",
            actionKind = "tool",
            actionTarget = "run_routine",
            assignedAgents = setOf(AiPluginRecord.AGENT_REET),
            enabled = true,
            preInstalled = true,
            category = "phone",
        ),
    )
}

object ModelPluginsRouter {
    private val QUERY_OR_DEFAULT_REGEX = Regex("""\{query_or_([^}]+)\}""")

    fun matchTrigger(
        plugin: AiPluginRecord,
        rawInput: String,
    ): PluginMatchOutcome? {
        if (!plugin.enabled) return null
        val triggerList = plugin.triggerPrefix
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (triggerList.isEmpty()) return null

        val trimmed = rawInput.trim()
        val lower = trimmed.lowercase(Locale.US)
        for (trig in triggerList) {
            val trigLower = trig.lowercase(Locale.US)
            if (lower == trigLower) {
                return PluginMatchOutcome(plugin, "")
            }
            if (lower.startsWith("$trigLower ") || lower.startsWith("$trigLower:")) {
                val remainder = trimmed.removeRange(0, trig.length).trimStart(':', ' ', '-')
                return PluginMatchOutcome(plugin, remainder)
            }
        }
        return null
    }

    fun selectApplicablePlugins(
        plugins: List<AiPluginRecord>,
        agentKey: String,
        userText: String,
    ): Pair<List<AiPluginRecord>, List<PluginMatchOutcome>> {
        val alwaysOnPrompts = mutableListOf<AiPluginRecord>()
        val triggered = mutableListOf<PluginMatchOutcome>()
        for (plugin in plugins) {
            if (!plugin.appliesToAgent(agentKey)) continue
            if (plugin.triggerPrefix.isBlank()) {
                if (plugin.actionKind == "prompt" && plugin.actionTarget.isNotBlank()) {
                    alwaysOnPrompts.add(plugin)
                }
            } else {
                val hit = matchTrigger(plugin, userText)
                if (hit != null) triggered.add(hit)
            }
        }
        return alwaysOnPrompts to triggered
    }

    fun formatWebhookUrl(templateUrl: String, query: String): String {
        val cleanQuery = query.trim().lowercase(Locale.US)
        var url = templateUrl.trim()
        val match = QUERY_OR_DEFAULT_REGEX.find(url)
        if (match != null) {
            val fallback = match.groupValues[1]
            val value = if (cleanQuery.isNotEmpty()) urlEncode(cleanQuery) else urlEncode(fallback)
            url = url.replace(match.value, value)
        }
        if (url.contains("{query}")) {
            url = url.replace("{query}", urlEncode(query.trim()))
        }
        return url
    }

    private fun urlEncode(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8").replace("+", "%20") }
            .getOrDefault(value.replace(" ", "%20"))
}

object ModelPluginsExecutor {
    suspend fun resolveForAgent(
        context: Context,
        prefs: AppPreferences,
        plugins: List<AiPluginRecord>,
        agentKey: String,
        userText: String,
    ): ResolvedAgentPluginContext {
        val (alwaysOnPrompts, triggered) = ModelPluginsRouter.selectApplicablePlugins(plugins, agentKey, userText)
        val systemNotes = mutableListOf<String>()
        val webhookBlocks = mutableListOf<String>()
        val used = mutableListOf<String>()

        for (p in alwaysOnPrompts) {
            systemNotes.add("[Plugin: ${p.name}] ${p.actionTarget}")
            used.add(p.name)
        }

        for (hit in triggered) {
            val p = hit.plugin
            used.add(p.name)
            when (p.actionKind) {
                "prompt" -> {
                    systemNotes.add("[Active Trigger Plugin: ${p.name}] ${p.actionTarget}")
                }
                "webhook" -> {
                    val fetched = fetchWebhookSnippet(p.actionTarget, hit.extractedQuery)
                    webhookBlocks.add("[Live Plugin Data (${p.name})]:\n$fetched")
                }
                "tool" -> {
                    val toolArgs = buildBuiltinToolArgs(p.actionTarget, hit.extractedQuery.ifBlank { userText }, prefs)
                    val out = PluginRegistry.executeTool(context, prefs, p.actionTarget, toolArgs)
                    return ResolvedAgentPluginContext(
                        directOutput = out,
                        usedPluginNames = used.distinct(),
                    )
                }
                "open_app" -> {
                    val target = p.actionTarget.ifBlank { hit.extractedQuery }
                    val out = PluginRegistry.executeTool(context, prefs, "open_app", mapOf("app_name" to target))
                    return ResolvedAgentPluginContext(directOutput = out, usedPluginNames = used.distinct())
                }
                "open_url" -> {
                    val url = ModelPluginsRouter.formatWebhookUrl(p.actionTarget, hit.extractedQuery)
                    val out = PluginRegistry.executeTool(context, prefs, "open_url_or_search", mapOf("query_or_url" to url))
                    return ResolvedAgentPluginContext(directOutput = out, usedPluginNames = used.distinct())
                }
            }
        }

        return ResolvedAgentPluginContext(
            directOutput = null,
            systemAddendum = systemNotes.joinToString("\n"),
            webhookFacts = webhookBlocks.joinToString("\n\n"),
            usedPluginNames = used.distinct(),
        )
    }

    private fun buildBuiltinToolArgs(
        toolName: String,
        query: String,
        prefs: AppPreferences,
    ): Map<String, String> = when (toolName) {
        "get_weather" -> mapOf("city" to query.ifBlank { prefs.defaultCity })
        "wikipedia_search" -> mapOf("topic" to query)
        "calculate_math" -> mapOf("expression" to query)
        "run_routine" -> mapOf("routine_name" to query.ifBlank { "morning" })
        "convert_currency" -> {
            val parts = query.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (parts.size >= 4) {
                mapOf(
                    "amount" to parts[0],
                    "from_currency" to parts[1].uppercase(Locale.US),
                    "to_currency" to parts.last().uppercase(Locale.US),
                )
            } else {
                mapOf("amount" to "1", "from_currency" to "USD", "to_currency" to "INR")
            }
        }
        else -> mapOf("query" to query)
    }

    private suspend fun fetchWebhookSnippet(
        templateUrl: String,
        query: String,
    ): String = withContext(Dispatchers.IO) {
        val targetUrl = ModelPluginsRouter.formatWebhookUrl(templateUrl, query)
        if (targetUrl.isBlank()) return@withContext "Empty plugin URL."
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Reet-AI-Android/1.0")
            setRequestProperty("Accept", "application/json, text/plain, */*")
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty().trim()
            if (code !in 200..299) {
                "HTTP $code from plugin URL: ${body.take(300)}"
            } else {
                body.take(2_500).ifBlank { "(Empty response from $targetUrl)" }
            }
        } catch (e: Exception) {
            "Webhook fetch failed (${e.message ?: "Error"})"
        } finally {
            conn.disconnect()
        }
    }
}
