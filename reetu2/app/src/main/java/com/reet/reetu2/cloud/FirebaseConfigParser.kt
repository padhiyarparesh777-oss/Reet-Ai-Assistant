package com.reet.reetu2.cloud

import org.json.JSONObject

data class ParsedFirebaseConfig(
    val projectId: String = "",
    val appId: String = "",
    val apiKey: String = "",
    val databaseUrl: String = "",
    val googleWebClientId: String = "",
) {
    val hasFirestore: Boolean get() = projectId.isNotBlank() && apiKey.isNotBlank()
    val hasRtdb: Boolean get() = databaseUrl.isNotBlank()
    val isUsable: Boolean get() = hasFirestore || hasRtdb
}

/** Parses `google-services.json` or Firebase Web config snippets without requiring Play Services plugins. */
object FirebaseConfigParser {

    fun parseJson(raw: String): ParsedFirebaseConfig? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        // First try structured google-services.json extraction so we also capture Web Client ID (client_type == 3).
        val fromStructured = runCatching {
            val root = JSONObject(text)
            val info = root.optJSONObject("project_info")
            val projectId = info?.optString("project_id").orEmpty().ifBlank { root.optString("projectId") }
            val dbUrl = info?.optString("firebase_url").orEmpty().ifBlank { root.optString("databaseURL") }
                .trim().trimEnd('/')

            val clients = root.optJSONArray("client")
            val firstClient = if (clients != null && clients.length() > 0) clients.optJSONObject(0) else null
            val appId = firstClient?.optJSONObject("client_info")?.optString("mobilesdk_app_id").orEmpty()
                .ifBlank { root.optString("appId") }
            val apiKeys = firstClient?.optJSONArray("api_key")
            val apiKey = (if (apiKeys != null && apiKeys.length() > 0) {
                apiKeys.optJSONObject(0)?.optString("current_key").orEmpty()
            } else {
                ""
            }).ifBlank { root.optString("apiKey") }

            var webClientId = ""
            if (clients != null) {
                for (c in 0 until clients.length()) {
                    val clientObj = clients.optJSONObject(c) ?: continue
                    val oauthArr = clientObj.optJSONArray("oauth_client")
                    if (oauthArr != null) {
                        for (i in 0 until oauthArr.length()) {
                            val entry = oauthArr.optJSONObject(i) ?: continue
                            if (entry.optInt("client_type") == 3) {
                                val id = entry.optString("client_id").trim()
                                if (id.endsWith(".apps.googleusercontent.com")) {
                                    webClientId = id
                                    break
                                }
                            }
                        }
                    }
                    if (webClientId.isBlank()) {
                        val otherArr = clientObj.optJSONObject("services")
                            ?.optJSONObject("appinvite_service")
                            ?.optJSONArray("other_platform_oauth_client")
                        if (otherArr != null) {
                            for (i in 0 until otherArr.length()) {
                                val entry = otherArr.optJSONObject(i) ?: continue
                                if (entry.optInt("client_type") == 3) {
                                    val id = entry.optString("client_id").trim()
                                    if (id.endsWith(".apps.googleusercontent.com")) {
                                        webClientId = id
                                        break
                                    }
                                }
                            }
                        }
                    }
                    if (webClientId.isNotBlank()) break
                }
            }

            ParsedFirebaseConfig(
                projectId = projectId.trim(),
                appId = appId.trim(),
                apiKey = apiKey.trim(),
                databaseUrl = dbUrl,
                googleWebClientId = webClientId.trim(),
            )
        }.getOrNull()

        if (fromStructured != null && fromStructured.isUsable) {
            return fromStructured
        }

        val projectId = extractField(text, "project_id") ?: extractField(text, "projectId") ?: ""
        val appId = extractField(text, "mobilesdk_app_id") ?: extractField(text, "appId") ?: ""
        val apiKey = extractField(text, "current_key") ?: extractField(text, "apiKey") ?: ""
        val dbUrl = (extractField(text, "firebase_url") ?: extractField(text, "databaseURL") ?: "")
            .trim()
            .trimEnd('/')

        val parsed = ParsedFirebaseConfig(
            projectId = projectId.trim(),
            appId = appId.trim(),
            apiKey = apiKey.trim(),
            databaseUrl = dbUrl,
        )
        return if (parsed.isUsable) parsed else null
    }

    private fun extractField(source: String, key: String): String? {
        val escaped = Regex.escape(key)
        val quoted = Regex("""["']?$escaped["']?\s*:\s*["']([^"']+)["']""")
        return quoted.find(source)?.groupValues?.getOrNull(1)
    }
}
