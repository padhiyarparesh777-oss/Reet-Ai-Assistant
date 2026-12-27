package com.reet.reetu2.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts small secrets (API keys, proxy tokens) with a hardware-backed
 * Android Keystore AES/GCM key before writing them to SharedPreferences.
 *
 * The Keystore key never leaves the device, so the encrypted blobs are useless
 * if copied off the phone.
 */
class SecretsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun put(name: String, value: String) {
        if (value.isBlank()) {
            remove(name)
            return
        }
        val encrypted = runCatching { encrypt(value) }.getOrNull() ?: return
        prefs.edit().putString(name, encrypted).apply()
    }

    fun get(name: String): String {
        val stored = prefs.getString(name, null) ?: return ""
        if (stored.isBlank()) return ""
        return runCatching { decrypt(stored) }.getOrDefault("")
    }

    fun has(name: String): Boolean = get(name).isNotBlank()

    fun remove(name: String) {
        prefs.edit().remove(name).apply()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipherText, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val parts = stored.split(":")
        if (parts.size != 2) return ""
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val cipherText = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherText), Charsets.UTF_8)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val PREFS_NAME = "reet_secure_keys"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "reet_ai_secret_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        const val KEY_OPENAI = "openai_api_key"
        const val KEY_GEMINI = "gemini_api_key"
        const val KEY_ANTHROPIC = "anthropic_api_key"
        const val KEY_GROQ = "groq_api_key"
        const val KEY_PRESET_GROQ_HASH = "preset_groq_key_hash"
        const val KEY_CUSTOM = "custom_api_key"
        const val KEY_SEARCH = "search_api_key"
        const val KEY_IMAGE = "image_api_key"
        const val KEY_TRANSCRIPTION = "transcription_api_key"
        const val KEY_ELEVENLABS = "elevenlabs_api_key"
        const val KEY_PRESET_ELEVENLABS_HASH = "preset_elevenlabs_key_hash"
        const val KEY_FISH_AUDIO = "fish_audio_api_key"
        const val KEY_PRESET_FISH_AUDIO_HASH = "preset_fish_audio_key_hash"
        const val KEY_PROXY = "proxy_token"
        const val KEY_FREELLMAPI = "provider_key_freellmapi"
        const val KEY_PRESET_FREELLMAPI_HASH = "preset_freellmapi_key_hash"
        const val KEY_FIREBASE_API_KEY = "firebase_api_key"
        const val KEY_FIREBASE_ID_TOKEN = "firebase_id_token"
        const val KEY_FIREBASE_REFRESH_TOKEN = "firebase_refresh_token"
        const val KEY_FIREBASE_DB_SECRET = "firebase_db_secret"
        const val KEY_GMAIL_ACCESS_TOKEN = "gmail_oauth_access_token"
    }
}
