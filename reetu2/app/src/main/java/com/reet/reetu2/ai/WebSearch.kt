package com.reet.reetu2.ai

import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.SearchProviderType
import com.reet.reetu2.core.SearchResult
import com.reet.reetu2.data.ProviderRepository
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

sealed class SearchOutcome {
    data class Success(val results: List<SearchResult>) : SearchOutcome()
    data class NotConfigured(val message: String) : SearchOutcome()
    data class Failure(val message: String) : SearchOutcome()
}

/**
 * Web search through a user-selected provider (Tavily, Brave or a custom
 * endpoint). Nothing is simulated: with no provider configured the app shows a
 * setup message instead of pretending to search.
 */
class WebSearchClient(private val providers: ProviderRepository) {

    suspend fun search(settings: AppSettings, query: String): SearchOutcome {
        val clean = query.trim()
        if (clean.isEmpty()) return SearchOutcome.Failure("Nothing to search for.")
        return when (settings.searchProvider) {
            SearchProviderType.NONE -> SearchOutcome.NotConfigured(
                "Web search is off. Add a Tavily or Brave key in Settings → Hidden Advanced (long-press) → Web search & proxy.",
            )
            SearchProviderType.TAVILY -> tavily(clean)
            SearchProviderType.BRAVE -> brave(clean)
            SearchProviderType.CUSTOM -> custom(settings, clean)
        }
    }

    private suspend fun tavily(query: String): SearchOutcome {
        val key = providers.searchKey()
        if (key.isBlank()) {
            return SearchOutcome.NotConfigured("Tavily key missing. Add it in Settings → Hidden Advanced (long-press) → Web search & proxy.")
        }
        val body = JSONObject()
            .put("api_key", key)
            .put("query", query)
            .put("max_results", 5)
            .put("include_answer", false)
        val response = runCatching {
            JsonHttp.post("https://api.tavily.com/search", emptyMap(), body.toString())
        }.getOrElse { return SearchOutcome.Failure("Search failed: ${it.message ?: "network error"}") }
        if (!response.ok) {
            return SearchOutcome.Failure(HttpSse.friendlyHttpError(response.code, response.body))
        }
        return runCatching {
            val results = JSONObject(response.body).optJSONArray("results") ?: JSONArray()
            SearchOutcome.Success(parseGeneric(results))
        }.getOrElse { SearchOutcome.Failure("Could not read search results.") }
    }

    private suspend fun brave(query: String): SearchOutcome {
        val key = providers.searchKey()
        if (key.isBlank()) {
            return SearchOutcome.NotConfigured("Brave Search key missing. Add it in Settings → Hidden Advanced (long-press) → Web search & proxy.")
        }
        val url = "https://api.search.brave.com/res/v1/web/search?q=" +
            URLEncoder.encode(query, "UTF-8") + "&count=5"
        val response = runCatching {
            JsonHttp.get(url, mapOf("X-Subscription-Token" to key))
        }.getOrElse { return SearchOutcome.Failure("Search failed: ${it.message ?: "network error"}") }
        if (!response.ok) {
            return SearchOutcome.Failure(HttpSse.friendlyHttpError(response.code, response.body))
        }
        return runCatching {
            val results = JSONObject(response.body)
                .optJSONObject("web")
                ?.optJSONArray("results")
                ?: JSONArray()
            SearchOutcome.Success(parseGeneric(results))
        }.getOrElse { SearchOutcome.Failure("Could not read search results.") }
    }

    private suspend fun custom(settings: AppSettings, query: String): SearchOutcome {
        val endpoint = settings.searchEndpoint.trim()
        if (endpoint.isBlank()) {
            return SearchOutcome.NotConfigured("Custom search endpoint missing. Set it in Settings → Hidden Advanced (long-press) → Web search & proxy.")
        }
        val key = providers.searchKey()
        val body = JSONObject()
            .put("query", query)
            .put("max_results", 5)
        if (key.isNotBlank()) body.put("api_key", key)
        val response = runCatching {
            JsonHttp.post(endpoint, emptyMap(), body.toString())
        }.getOrElse { return SearchOutcome.Failure("Search failed: ${it.message ?: "network error"}") }
        if (!response.ok) {
            return SearchOutcome.Failure(HttpSse.friendlyHttpError(response.code, response.body))
        }
        return runCatching {
            val root = JSONObject(response.body)
            val array = root.optJSONArray("results") ?: root.optJSONArray("items") ?: JSONArray()
            SearchOutcome.Success(parseGeneric(array))
        }.getOrElse { SearchOutcome.Failure("Could not read search results.") }
    }

    private fun parseGeneric(array: JSONArray): List<SearchResult> {
        val results = mutableListOf<SearchResult>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val title = item.nonNullString("title").ifBlank { item.nonNullString("name") }
            val url = item.nonNullString("url").ifBlank { item.nonNullString("link") }
            val snippet = item.nonNullString("content")
                .ifBlank { item.nonNullString("snippet") }
                .ifBlank { item.nonNullString("description") }
            if (url.isBlank()) continue
            results.add(SearchResult(title = title.ifBlank { url }, url = url, snippet = snippet))
            if (results.size >= 5) break
        }
        return results
    }
}
