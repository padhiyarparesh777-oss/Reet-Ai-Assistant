package com.reet.reetu2.cloud

import com.reet.reetu2.core.AppSettings
import java.util.Base64

/** Real Google account details extracted from a Google ID token. */
data class GoogleProfile(
    val subject: String,
    val email: String,
    val name: String,
    val pictureUrl: String,
)

data class GoogleSignInConfig(
    val webClientId: String,
    val ready: Boolean,
)

data class FirebaseIdpSession(
    val idToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String,
)

/**
 * Pure profile/login helpers shared by the Account screen, CloudMemorySync and unit tests.
 * No secrets are logged; token parsing never verifies signatures locally because the
 * ID token comes straight from Credential Manager and is verified by Google/Firebase.
 */
object ProfileIdentity {

    fun googleSignInConfig(webClientId: String): GoogleSignInConfig {
        val clean = webClientId.trim()
        val ready = clean.isNotBlank() &&
            clean.endsWith(".apps.googleusercontent.com") &&
            !clean.contains(' ') &&
            !clean.contains('\n')
        return GoogleSignInConfig(webClientId = clean, ready = ready)
    }

    /** Reads the JWT payload (second segment) from a Google ID token. */
    fun parseGoogleIdToken(idToken: String): GoogleProfile? {
        val payload = decodeJwtPayload(idToken) ?: return null
        val subject = jsonString(payload, "sub").orEmpty().trim()
        val email = jsonString(payload, "email").orEmpty().trim()
        val name = jsonString(payload, "name").orEmpty().trim()
            .ifBlank { jsonString(payload, "given_name").orEmpty().trim() }
        val picture = jsonString(payload, "picture").orEmpty().trim()
        if (subject.isBlank() || email.isBlank()) return null
        return GoogleProfile(
            subject = subject,
            email = email,
            name = name,
            pictureUrl = picture,
        )
    }

    fun applyGoogleProfile(
        settings: AppSettings,
        profile: GoogleProfile,
        nowMs: Long = System.currentTimeMillis(),
    ): AppSettings = settings.copy(
        userName = profile.name.trim().ifBlank { settings.userName },
        userEmail = profile.email.trim(),
        userAvatarUri = profile.pictureUrl.trim().ifBlank { settings.userAvatarUri },
        googleAccountId = profile.subject.trim(),
        googleSignedInAt = nowMs,
    )

    /** Local-only profile fallback: never marks the user as Google-connected. */
    fun applyLocalProfile(settings: AppSettings, name: String, email: String): AppSettings =
        settings.copy(
            userName = name.trim(),
            userEmail = email.trim(),
        )

    /** Signs out of the Google account but keeps the saved local name/email profile. */
    fun signOutGoogle(settings: AppSettings): AppSettings {
        val avatar = settings.userAvatarUri
        val isRemotePhoto = avatar.startsWith("https://", ignoreCase = true) ||
            avatar.startsWith("http://", ignoreCase = true)
        return settings.copy(
            googleAccountId = "",
            googleSignedInAt = 0L,
            userAvatarUri = if (isRemotePhoto) "" else avatar,
        )
    }

    /** JSON body for Firebase Identity Toolkit `accounts:signInWithIdp`. */
    fun buildFirebaseIdpRequestJson(idToken: String): String {
        val escaped = idToken.trim()
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        return "{\"postBody\":\"id_token=$escaped&providerId=google.com\"," +
            "\"requestUri\":\"http://localhost\",\"returnIdToken\":true,\"returnSecureToken\":true}"
    }

    fun parseFirebaseIdpResponse(body: String): FirebaseIdpSession? {
        val idToken = jsonString(body, "idToken").orEmpty()
        val refresh = jsonString(body, "refreshToken").orEmpty()
        val userId = jsonString(body, "localId").orEmpty()
        val email = jsonString(body, "email").orEmpty()
        if (idToken.isBlank() || userId.isBlank()) return null
        return FirebaseIdpSession(
            idToken = idToken,
            refreshToken = refresh,
            userId = userId,
            email = email,
        )
    }

    fun parseFirebaseError(body: String): String =
        jsonString(body, "message").orEmpty().trim()

    internal fun jsonString(source: String, key: String): String? {
        val pattern = StringBuilder()
            .append('"')
            .append(Regex.escape(key))
            .append('"')
            .append("\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
            .toString()
        val raw = Regex(pattern).find(source)?.groupValues?.getOrNull(1) ?: return null
        return unescapeJson(raw)
    }

    private fun decodeJwtPayload(token: String): String? {
        val parts = token.trim().split('.')
        if (parts.size < 2) return null
        return runCatching {
            val decoded = Base64.getUrlDecoder().decode(parts[1].trim())
            decoded.toString(Charsets.UTF_8)
        }.getOrNull()
    }

    private fun unescapeJson(raw: String): String {
        if (!raw.contains('\\')) return raw
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                i++
                when (val esc = raw[i]) {
                    '"' -> out.append('"')
                    '\\' -> out.append('\\')
                    '/' -> out.append('/')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'b' -> out.append('\b')
                    'f' -> out.append('\u000C')
                    'u' -> {
                        val hex = raw.substring(i + 1, minOf(i + 5, raw.length))
                        if (hex.length == 4) {
                            hex.toIntOrNull(16)?.let { out.append(it.toChar()) }
                            i += 4
                        }
                    }
                    else -> out.append(esc)
                }
            } else {
                out.append(c)
            }
            i++
        }
        return out.toString()
    }
}
