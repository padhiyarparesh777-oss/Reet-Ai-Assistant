package com.reet.assistant.cloud

import java.security.MessageDigest
import java.util.Locale

data class ParsedFirebaseConfig(
    val projectId: String,
    val appId: String,
    val apiKey: String,
) {
    val isComplete: Boolean
        get() = projectId.isNotBlank() && appId.isNotBlank() && apiKey.isNotBlank()
}

object FirebaseConfigParser {
    fun parseJson(raw: String): ParsedFirebaseConfig? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        val projectId = extractJsonString(text, "project_id")
            ?: extractJsonString(text, "projectId")
            ?: ""
        val appId = extractJsonString(text, "mobilesdk_app_id")
            ?: extractJsonString(text, "appId")
            ?: ""
        val apiKey = extractJsonString(text, "current_key")
            ?: extractJsonString(text, "apiKey")
            ?: ""

        val parsed = ParsedFirebaseConfig(
            projectId = projectId.trim(),
            appId = appId.trim(),
            apiKey = apiKey.trim(),
        )
        return if (parsed.isComplete) parsed else null
    }

    fun stableDocId(prefix: String, keyMaterial: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(keyMaterial.trim().lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        return "${prefix}_$hex"
    }

    private fun extractJsonString(json: String, fieldName: String): String? {
        val regex = Regex(""""${Regex.escape(fieldName)}"\s*:\s*"([^"]+)"""")
        return regex.find(json)?.groupValues?.getOrNull(1)
    }
}
