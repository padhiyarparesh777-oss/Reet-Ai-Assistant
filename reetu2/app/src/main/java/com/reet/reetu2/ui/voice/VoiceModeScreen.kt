package com.reet.reetu2.ui.voice

import androidx.compose.runtime.Composable
import com.reet.reetu2.ui.hud.VoiceHudScreen
import com.reet.reetu2.vm.ChatViewModel

/** Compatibility delegate forwarding legacy VoiceModeScreen calls to the new Home/Voice HUD. */
@Composable
fun VoiceModeScreen(
    chatViewModel: ChatViewModel,
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    VoiceHudScreen(
        chatViewModel = chatViewModel,
        onOpenChat = onBack,
        onOpenPermissions = onOpenPermissions,
        onOpenSettings = onOpenSettings,
    )
}
