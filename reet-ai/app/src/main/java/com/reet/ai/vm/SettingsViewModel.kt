package com.reet.ai.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.ai.ReetApp
import com.reet.ai.ai.ChatRequest
import com.reet.ai.ai.ChatTurn
import com.reet.ai.ai.ProviderFactory
import com.reet.ai.ai.ProviderReply
import com.reet.ai.ai.ProxyConfig
import com.reet.ai.core.AppSettings
import com.reet.ai.core.ProviderConfig
import com.reet.ai.core.ProviderType
import com.reet.ai.core.UsageSummary
import com.reet.ai.util.ShareUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProviderUiState(
    val config: ProviderConfig,
    val hasKey: Boolean = false,
    val testing: Boolean = false,
    val testResult: String? = null,
    val testOk: Boolean = false,
)

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val providers: List<ProviderUiState> = emptyList(),
    val usage: UsageSummary = UsageSummary(),
    val loaded: Boolean = false,
    val message: String? = null,
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val app: ReetApp get() = getApplication()
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            val settings = app.settingsRepository.current()
            val providers = withContext(Dispatchers.IO) {
                app.providerRepository.all().map { config ->
                    ProviderUiState(
                        config = config,
                        hasKey = app.providerRepository.apiKey(config).isNotBlank(),
                    )
                }
            }
            val usage = withContext(Dispatchers.IO) { app.usageRepository.summary() }
            _state.update {
                it.copy(
                    settings = settings,
                    providers = providers,
                    usage = usage,
                    loaded = true,
                )
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value.settings)
        _state.update { it.copy(settings = next) }
        viewModelScope.launch {
            app.settingsRepository.save(next)
        }
    }

    fun saveProvider(config: ProviderConfig, apiKey: String?) {
        viewModelScope.launch {
            val hasKey = withContext(Dispatchers.IO) {
                app.providerRepository.save(config)
                if (!apiKey.isNullOrBlank()) {
                    app.providerRepository.setApiKey(config, apiKey.trim())
                } else if (apiKey != null && apiKey.isBlank()) {
                    app.providerRepository.setApiKey(config, "")
                }
                app.providerRepository.apiKey(config).isNotBlank()
            }
            _state.update { current ->
                current.copy(
                    providers = current.providers.map { provider ->
                        if (provider.config.id == config.id) {
                            provider.copy(
                                config = config,
                                hasKey = hasKey,
                                testResult = null,
                            )
                        } else {
                            provider
                        }
                    },
                    message = "${config.label} saved.",
                )
            }
        }
    }

    fun setProviderEnabled(config: ProviderConfig, enabled: Boolean) {
        saveProvider(config.copy(enabled = enabled), null)
    }

    fun addCustomProvider() {
        val existing = _state.value.providers.count { it.config.type == ProviderType.CUSTOM }
        val config = ProviderConfig(
            id = "custom-${System.currentTimeMillis()}",
            type = ProviderType.CUSTOM,
            label = "Custom endpoint ${existing + 1}",
            baseUrl = "",
            model = "",
        )
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.save(config) }
            _state.update {
                it.copy(
                    providers = it.providers + ProviderUiState(config = config),
                    message = "Custom endpoint added. Fill the base URL and model id.",
                )
            }
        }
    }

    fun deleteProvider(config: ProviderConfig) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.delete(config.id) }
            _state.update { current ->
                current.copy(
                    providers = current.providers.filterNot { it.config.id == config.id },
                    message = "${config.label} removed.",
                )
            }
        }
    }

    fun setSearchKey(key: String) {
        viewModelScope.launch(Dispatchers.IO) { app.providerRepository.setSearchKey(key.trim()) }
    }

    fun setImageKey(key: String) {
        viewModelScope.launch(Dispatchers.IO) { app.providerRepository.setImageKey(key.trim()) }
    }

    fun setTranscriptionKey(key: String) {
        viewModelScope.launch(Dispatchers.IO) { app.providerRepository.setTranscriptionKey(key.trim()) }
    }

    fun setProxyToken(token: String) {
        viewModelScope.launch(Dispatchers.IO) { app.providerRepository.setProxyToken(token.trim()) }
    }

    fun searchKeyMasked(): String = app.providerRepository.searchKey().let(::mask)
    fun imageKeyMasked(): String = app.providerRepository.imageKey().let(::mask)
    fun transcriptionKeyMasked(): String = app.providerRepository.transcriptionKey().let(::mask)
    fun proxyTokenMasked(): String = app.providerRepository.proxyToken().let(::mask)
    fun providerKeyMasked(config: ProviderConfig): String = mask(app.providerRepository.apiKey(config))

    /** Sends a one-line prompt to prove the saved credentials really work. */
    fun testProvider(config: ProviderConfig, pendingKey: String) {
        _state.update { current ->
            current.copy(
                providers = current.providers.map {
                    if (it.config.id == config.id) it.copy(testing = true, testResult = null) else it
                },
            )
        }
        viewModelScope.launch {
            val settings = app.settingsRepository.current()
            val key = pendingKey.ifBlank { app.providerRepository.apiKey(config) }
            val proxy = ProxyConfig(settings.proxyEnabled, settings.proxyUrl, app.providerRepository.proxyToken())
            val provider = ProviderFactory.create(config, key, proxy)
            val reply = if (provider == null) {
                ProviderReply.Failure("Add a base URL before testing this provider.")
            } else {
                provider.stream(
                    ChatRequest(
                        model = config.model.ifBlank { "test" },
                        systemPrompt = "You are a health check.",
                        turns = listOf(ChatTurn("user", "Reply with the single word OK.")),
                        maxTokens = 16,
                    ),
                ) { }
            }
            val message = when (reply) {
                is ProviderReply.Success -> "Connected. ${config.label} answered."
                is ProviderReply.Failure -> reply.message
            }
            _state.update { current ->
                current.copy(
                    providers = current.providers.map {
                        if (it.config.id == config.id) {
                            it.copy(
                                testing = false,
                                testResult = message,
                                testOk = reply is ProviderReply.Success,
                            )
                        } else {
                            it
                        }
                    },
                )
            }
        }
    }

    fun exportAllChats() {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                app.chatRepository.conversations().joinToString("\n\n========\n\n") { conversation ->
                    app.chatRepository.exportAsText(conversation.id)
                }
            }
            if (text.isBlank()) {
                notify("There are no chats to export yet.")
                return@launch
            }
            val file = withContext(Dispatchers.IO) {
                ShareUtils.exportTxt(app, "Reet AI chats", text)
            }
            ShareUtils.shareFile(app, file, "text/plain", "Reet AI chats")
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.database.clearAllData() }
            _state.update { it.copy(usage = UsageSummary()) }
            notify("Chats, library items and usage counters were cleared on this device.")
        }
    }

    fun notify(message: String) = _state.update { it.copy(message = message) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun mask(value: String): String = when {
        value.isBlank() -> ""
        value.length <= 4 -> "••••"
        else -> value.take(3) + "…" + value.takeLast(4)
    }
}
