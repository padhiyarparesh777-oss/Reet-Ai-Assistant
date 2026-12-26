package com.reet.reetu2.ui.settings

import androidx.compose.runtime.Composable
import com.reet.reetu2.vm.SettingsUiState
import com.reet.reetu2.vm.SettingsViewModel

/**
 * Legacy SpecialFeaturesPage replaced by dedicated PermissionsScreen, MemoryScreen,
 * and PersonaAgentScreen. Retained as a lightweight redirect shim for compile safety.
 */
@Composable
internal fun SpecialFeaturesPage(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onEditProvider: (String) -> Unit = {},
    onOpenProviders: () -> Unit = {},
    onOpenWebImage: () -> Unit = {},
    onOpenVoice: () -> Unit = {},
) {
    PersonaAgentScreen(
        state = state,
        onUpdate = viewModel::updateSettings,
        onOpenMemory = onBack,
        onOpenPermissions = onBack,
        onBack = onBack,
    )
}
