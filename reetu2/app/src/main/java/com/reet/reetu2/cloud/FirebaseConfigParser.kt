package com.reet.reetu2.cloud

data class ParsedFirebaseConfig(
    val projectId: String = "",
    val appId: String = "",
    val apiKey: String = "",
    val databaseUrl: String = "",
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
