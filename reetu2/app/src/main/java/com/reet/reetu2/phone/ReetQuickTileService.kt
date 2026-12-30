package com.reet.reetu2.phone

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.reet.reetu2.MainActivity
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ReetuOrbStateBus

/**
 * Android Quick Settings tile letting the user open Reetu's Voice HUD
 * from the notification shade over any app.
 */
class ReetQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val micGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        val currentOrb = ReetuOrbStateBus.state.value
        qsTile?.apply {
            state = if (currentOrb != OrbState.IDLE) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "Reetu"
            subtitle = when {
                !micGranted -> "Mic needed"
                currentOrb == OrbState.LISTENING -> "Listening"
                currentOrb == OrbState.THINKING -> "Thinking"
                currentOrb == OrbState.ANALYZING_SCREEN -> "Reading screen"
                currentOrb == OrbState.ACTING -> "Acting"
                currentOrb == OrbState.SPEAKING -> "Speaking"
                currentOrb == OrbState.SUCCESS -> "Done"
                currentOrb == OrbState.ERROR -> "Attention needed"
                else -> "Tap to talk"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val launch: () -> Unit = {
            val intent = Intent(this, MainActivity::class.java).apply {
                putExtra(EXTRA_OPEN_VOICE, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val pi = PendingIntent.getActivity(
                        this,
                        401,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    startActivityAndCollapse(pi)
                } else {
                    launchLegacy(intent)
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Android 14+ blocks background activity launches unless the tile unlocks the device first.
            unlockAndRun(launch)
        } else {
            launch()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun launchLegacy(intent: Intent) {
        // PendingIntent overload requires API 34; minSdk is 33 so this fallback is required here.
        startActivityAndCollapse(intent)
    }

    companion object {
        const val EXTRA_OPEN_VOICE = "com.reet.reetu2.EXTRA_OPEN_VOICE"
    }
}
