package com.reet.reetu2.ui.permissions

import android.content.Context

/**
 * Small persisted store for permission-request history so the HUD and Permissions Center
 * remember permanent microphone denial across process death / screen recreation instead of
 * burning a dead request tap every session.
 */
object PermissionPrefs {
    private const val PREFS_NAME = "reetu_permission_prefs"
    private const val KEY_ASKED_MIC = "asked_mic_once"
    private const val KEY_MIC_PERMANENTLY_DENIED = "mic_permanently_denied"
    private const val KEY_ASKED_OPTIONAL_RUNTIME = "asked_optional_runtime"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun wasMicAsked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ASKED_MIC, false)

    fun markMicAsked(context: Context) {
        prefs(context).edit().putBoolean(KEY_ASKED_MIC, true).apply()
    }

    fun isMicPermanentlyDenied(context: Context): Boolean =
        prefs(context).getBoolean(KEY_MIC_PERMANENTLY_DENIED, false)

    fun setMicPermanentlyDenied(context: Context, permanentlyDenied: Boolean) {
        prefs(context).edit().putBoolean(KEY_MIC_PERMANENTLY_DENIED, permanentlyDenied).apply()
    }

    fun markMicDenied(context: Context, canAskAgain: Boolean) {
        prefs(context).edit()
            .putBoolean(KEY_ASKED_MIC, true)
            .putBoolean(KEY_MIC_PERMANENTLY_DENIED, !canAskAgain)
            .apply()
    }

    fun clearMicDenial(context: Context) {
        prefs(context).edit().putBoolean(KEY_MIC_PERMANENTLY_DENIED, false).apply()
    }

    fun wasOptionalRuntimeAsked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ASKED_OPTIONAL_RUNTIME, false)

    fun markOptionalRuntimeAsked(context: Context) {
        prefs(context).edit().putBoolean(KEY_ASKED_OPTIONAL_RUNTIME, true).apply()
    }
}
