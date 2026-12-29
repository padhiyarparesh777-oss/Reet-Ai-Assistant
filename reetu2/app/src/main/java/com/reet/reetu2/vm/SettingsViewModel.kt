package com.reet.reetu2.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.ReetApp
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.ai.ChatRequest
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.MemoryEngine
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.ProviderFactory
import com.reet.reetu2.ai.ProviderReply
import com.reet.reetu2.ai.ProxyConfig
import com.reet.reetu2.cloud.FirebaseConfigParser
import com.reet.reetu2.cloud.GoogleProfile
import com.reet.reetu2.cloud.ProfileIdentity
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AgentProfileConfig
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.HudDashboardMode
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.core.ReminderItem
import com.reet.reetu2.core.TranscriptionProviderType
import com.reet.reetu2.core.UsageSummary
import com.reet.reetu2.data.ReminderScheduler
import com.reet.reetu2.phone.PhoneControlManager
import com.reet.reetu2.util.ShareUtils
import com.reet.reetu2.voice.GeminiLiveSession
import com.reet.reetu2.voice.GeminiVoiceCatalog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ProviderUiState(
    val config: ProviderConfig,
    val hasKey: Boolean = false,
    val testing: Boolean = false,
    val testResult: String? = null,
    val testOk: Boolean = false,
) {
    /**
     * Mirrors ChatEngine.isUsable so pickers only offer providers that can
     * actually answer: Free AI when enabled with a base URL, key-requiring
     * providers only with a saved key (or a build-time preset Groq key), and
     * any enabled provider when the backend proxy is active.
     */
    fun isUsable(settings: AppSettings): Boolean {
        if (!config.enabled) return false
        if (settings.proxyEnabled && settings.proxyUrl.isNotBlank()) return true
        return if (config.type.requiresKey) {
            val hasPresetGroq = config.type == ProviderType.GROQ && BuildConfig.PRESET_GROQ_KEY.isNotBlank()
            val hasPresetGemini = config.type == ProviderType.GEMINI && BuildConfig.PRESET_GEMINI_KEY.isNotBlank()
            config.baseUrl.isNotBlank() && (hasKey || hasPresetGroq || hasPresetGemini)
        } else {
            config.baseUrl.isNotBlank()
        }
    }
}

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val providers: List<ProviderUiState> = emptyList(),
    val usage: UsageSummary = UsageSummary(),
    val memories: List<MemoryItem> = emptyList(),
    val syncingMemories: Boolean = false,
    val firebaseAuthBusy: Boolean = false,
    val loaded: Boolean = false,
    val message: String? = null,
    val voxcpmTesting: Boolean = false,
    val voxcpmTestResult: String? = null,
    val voxcpmTestOk: Boolean = false,
    val geminiLiveTesting: Boolean = false,
    val geminiLiveTestResult: String? = null,
    val geminiLiveTestOk: Boolean = false,
    /** Bumped whenever a Keystore secret may have changed so masked previews reload off the main thread. */
    val secretsVersion: Int = 0,
) {
    /** Models offered by pickers, from providers that are actually usable right now. */
    fun usableModels(): List<ModelSpec> =
        providers.filter { it.isUsable(settings) }.flatMap { ModelCatalog.modelsFor(it.config) }
}

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val app: ReetApp get() = getApplication()
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            app.settingsRepository.settings.collect { latest ->
                _state.update { it.copy(settings = latest) }
            }
        }
        load()
    }

    fun load() {
        viewModelScope.launch {
            reloadState()
        }
    }

    private suspend fun reloadState(message: String? = null) {
        app.ensureReetMemoriesSeeded()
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
        val memories = withContext(Dispatchers.IO) { app.memoryRepository.list() }
        _state.update {
            it.copy(
                settings = settings,
                providers = providers,
                usage = usage,
                memories = memories,
                loaded = true,
                message = message ?: it.message,
            )
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _state.update { it.copy(settings = transform(it.settings)) }
        viewModelScope.launch {
            app.settingsRepository.update(transform)
        }
    }

    fun updateAgentProfile(target: AgentId, transform: (AgentProfileConfig) -> AgentProfileConfig) {
        viewModelScope.launch {
            app.settingsRepository.updateAgentProfile(target, transform)
        }
    }

    /** Switches between JARVIS AI and REET AI atomically like the HUD/voice toggle. */
    fun setJarvisModeEnabled(enabled: Boolean) {
        val target = if (enabled) AgentId.JARVIS else AgentId.REET
        _state.update {
            val next = it.settings.copy(
                activeAgent = target,
                jarvisModeEnabled = enabled,
                hudDashboardMode = if (enabled) HudDashboardMode.JARVIS_DASHBOARD else it.settings.hudDashboardMode,
            )
            it.copy(settings = next)
        }
        viewModelScope.launch {
            app.settingsRepository.switchActiveAgent(target)
            if (enabled) app.settingsRepository.setHudDashboardMode(HudDashboardMode.JARVIS_DASHBOARD)
        }
    }

    /** Resets companion/app settings to defaults while leaving saved Keystore API keys intact. */
    fun resetAllSettings() {
        viewModelScope.launch {
            app.settingsRepository.resetCompanionSettings()
            reloadState(message = "Settings reset to default (saved API keys kept safe).")
        }
    }

    fun findGeminiProvider(): ProviderUiState? =
        _state.value.providers.firstOrNull { it.config.type == ProviderType.GEMINI }

    /** Alias for [saveAndTestGeminiKey] used by the Pink Settings Gemini card. */
    fun saveGeminiKeyAndTest(apiKey: String) {
        saveAndTestGeminiKey(apiKey)
    }

    /**
     * Saves the typed Gemini API key (if non-blank), enables Gemini, switches
     * active model to Gemini if it is not already Gemini, and runs [testProvider].
     */
    fun saveAndTestGeminiKey(apiKey: String) {
        val cleanKey = apiKey.trim()
        viewModelScope.launch {
            val baseConfig = findGeminiProvider()?.config
                ?: withContext(Dispatchers.IO) {
                    app.providerRepository.all().firstOrNull { it.type == ProviderType.GEMINI }
                }
                ?: ProviderConfig(
                    id = "gemini",
                    type = ProviderType.GEMINI,
                    label = "Google Gemini",
                    baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                    model = ModelCatalog.DEFAULT_GEMINI_MODEL_ID,
                )
            val resolvedModel = if (ModelCatalog.isRetiredGeminiModel(baseConfig.model) || baseConfig.model.isBlank()) {
                ModelCatalog.DEFAULT_GEMINI_MODEL_ID
            } else {
                baseConfig.model
            }
            val enabledConfig = baseConfig.copy(enabled = true, model = resolvedModel)
            val hasKey = withContext(Dispatchers.IO) {
                app.providerRepository.save(enabledConfig)
                if (cleanKey.isNotBlank()) {
                    app.providerRepository.setApiKey(enabledConfig, cleanKey)
                }
                app.providerRepository.apiKey(enabledConfig).isNotBlank()
            }
            val currentSettings = app.settingsRepository.current()
            val activeProviderId = ModelCatalog.splitKey(currentSettings.activeModelKey)?.first
            val updatedSettings = if (activeProviderId != enabledConfig.id) {
                val geminiModelKey = ModelCatalog.modelsFor(enabledConfig)
                    .firstOrNull { it.id == enabledConfig.model }?.key
                    ?: ModelCatalog.modelsFor(enabledConfig).firstOrNull()?.key
                    ?: "${enabledConfig.id}::${ModelCatalog.DEFAULT_GEMINI_MODEL_ID}"
                currentSettings.copy(activeModelKey = geminiModelKey).also {
                    app.settingsRepository.save(it)
                }
            } else {
                currentSettings
            }
            _state.update { current ->
                val updatedProviders = if (current.providers.any { it.config.id == enabledConfig.id }) {
                    current.providers.map { provider ->
                        if (provider.config.id == enabledConfig.id) {
                            provider.copy(
                                config = enabledConfig,
                                hasKey = hasKey,
                                testResult = null,
                                testOk = false,
                            )
                        } else {
                            provider
                        }
                    }
                } else {
                    current.providers + ProviderUiState(
                        config = enabledConfig,
                        hasKey = hasKey,
                    )
                }
                current.copy(
                    settings = updatedSettings,
                    providers = updatedProviders,
                    secretsVersion = current.secretsVersion + 1,
                )
            }
            testProvider(enabledConfig, cleanKey)
        }
    }

    /**
     * Persists the floating-orb toggle atomically before invoking [onPersisted], so the
     * service never starts/collects a stale "disabled" DataStore value and hides itself.
     */
    fun setFloatingPetEnabled(enabled: Boolean, onPersisted: (Boolean) -> Unit) {
        val previous = _state.value.settings.floatingPetEnabled
        _state.update { it.copy(settings = it.settings.copy(floatingPetEnabled = enabled)) }
        viewModelScope.launch {
            val saved = runCatching {
                app.settingsRepository.setFloatingPetEnabled(enabled)
            }.isSuccess
            if (saved) {
                onPersisted(enabled)
            } else {
                _state.update { current ->
                    if (current.settings.floatingPetEnabled == enabled) {
                        current.copy(
                            settings = current.settings.copy(floatingPetEnabled = previous),
                            message = "Floating orb setting save nahi ho payi.",
                        )
                    } else {
                        current
                    }
                }
            }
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
                                testOk = false,
                            )
                        } else {
                            provider
                        }
                    },
                    secretsVersion = current.secretsVersion + 1,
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
                    secretsVersion = current.secretsVersion + 1,
                    message = "${config.label} removed.",
                )
            }
        }
    }

    /**
     * Removes the user-saved API key for a provider from Android Keystore
     * without deleting its configuration. Built-in preset keys (such as a
     * build-time Groq key) may be restored by ProviderRepository.ensureDefaults().
     */
    fun clearProviderKey(config: ProviderConfig) {
        viewModelScope.launch {
            val hasKey = withContext(Dispatchers.IO) {
                app.providerRepository.setApiKey(config, "")
                // ensureDefaults() can re-apply a build-time preset (e.g. Groq).
                app.providerRepository.all()
                app.providerRepository.apiKey(config).isNotBlank()
            }
            val presetNote = when {
                config.type == ProviderType.GROQ && hasKey -> " Built-in preset Groq key may still be used."
                config.type == ProviderType.GEMINI && hasKey -> " Built-in preset Gemini key may still be used."
                else -> ""
            }
            _state.update { current ->
                current.copy(
                    providers = current.providers.map { provider ->
                        if (provider.config.id == config.id) {
                            provider.copy(hasKey = hasKey, testResult = null, testOk = false)
                        } else {
                            provider
                        }
                    },
                    secretsVersion = current.secretsVersion + 1,
                    message = "${config.label} saved key cleared.$presetNote",
                )
            }
        }
    }

    fun setSearchKey(key: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.setSearchKey(key.trim()) }
            _state.update { it.copy(secretsVersion = it.secretsVersion + 1) }
        }
    }

    fun clearSearchKey() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.setSearchKey("") }
            _state.update {
                it.copy(secretsVersion = it.secretsVersion + 1, message = "Saved search key cleared.")
            }
        }
    }

    fun setImageKey(key: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.setImageKey(key.trim()) }
            _state.update { it.copy(secretsVersion = it.secretsVersion + 1) }
        }
    }

    fun clearImageKey() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.setImageKey("") }
            _state.update {
                it.copy(secretsVersion = it.secretsVersion + 1, message = "Saved image key cleared.")
            }
        }
    }

    fun setTranscriptionKey(key: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.setTranscriptionKey(key.trim()) }
            _state.update { it.copy(secretsVersion = it.secretsVersion + 1) }
        }
    }

    fun clearTranscriptionKey() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.setTranscriptionKey("") }
            _state.update {
                it.copy(secretsVersion = it.secretsVersion + 1, message = "Saved transcription key cleared.")
            }
        }
    }

    fun setProxyToken(token: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.setProxyToken(token.trim()) }
            _state.update { it.copy(secretsVersion = it.secretsVersion + 1) }
        }
    }

    fun clearProxyToken() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.setProxyToken("") }
            _state.update {
                it.copy(secretsVersion = it.secretsVersion + 1, message = "Saved proxy token cleared.")
            }
        }
    }

    fun setVoxcpmToken(token: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.setVoxcpmToken(token.trim()) }
            _state.update { it.copy(secretsVersion = it.secretsVersion + 1) }
        }
    }

    fun clearVoxcpmToken() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.providerRepository.setVoxcpmToken("") }
            _state.update {
                it.copy(secretsVersion = it.secretsVersion + 1, message = "Saved VoxCPM access token cleared.")
            }
        }
    }

    suspend fun searchKeyMasked(): String = withContext(Dispatchers.IO) { mask(app.providerRepository.searchKey()) }
    suspend fun imageKeyMasked(): String = withContext(Dispatchers.IO) { mask(app.providerRepository.imageKey()) }
    suspend fun transcriptionKeyMasked(): String = withContext(Dispatchers.IO) { mask(app.providerRepository.transcriptionKey()) }
    suspend fun groqKeyMasked(): String = withContext(Dispatchers.IO) { mask(app.providerRepository.groqKey()) }
    suspend fun proxyTokenMasked(): String = withContext(Dispatchers.IO) { mask(app.providerRepository.proxyToken()) }
    suspend fun voxcpmTokenMasked(): String = withContext(Dispatchers.IO) { mask(app.providerRepository.voxcpmToken()) }
    suspend fun geminiKeyMasked(): String = withContext(Dispatchers.IO) {
        val raw = app.providerRepository.geminiKeysRaw()
        com.reet.reetu2.ai.GeminiKeyPool.maskPoolSummary(raw).ifBlank { mask(app.providerRepository.geminiKey()) }
    }

    suspend fun geminiRawPool(): String = withContext(Dispatchers.IO) {
        app.providerRepository.geminiKeysRaw()
    }

    fun updateGeminiDailyBudget(budgetPerKey: Long) {
        val safe = budgetPerKey.coerceAtLeast(0L)
        com.reet.reetu2.ai.GeminiKeyPool.setConfiguredBudgetPerKey(safe)
        updateSettings { it.copy(geminiDailyTokenBudgetPerKey = safe) }
    }

    fun setAutoAgentSwitch(enabled: Boolean) {
        updateSettings { it.copy(autoAgentSwitchEnabled = enabled) }
    }

    fun savePresetKeys(groqKey: String) {
        val cleanGroq = groqKey.trim()
        if (cleanGroq.isEmpty()) {
            notify("Paste a Groq key first.")
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                app.providerRepository.ensureDefaults()
                val groqConfig = app.providerRepository.all().firstOrNull { it.id == "groq" }
                if (groqConfig != null) {
                    app.providerRepository.setApiKey(groqConfig, cleanGroq)
                } else {
                    app.secretsStore.put(com.reet.reetu2.security.SecretsStore.KEY_GROQ, cleanGroq)
                }
            }
            updateSettings { current ->
                current.copy(
                    transcriptionProvider = if (current.transcriptionProvider == TranscriptionProviderType.NONE) {
                        TranscriptionProviderType.GROQ
                    } else {
                        current.transcriptionProvider
                    },
                    transcriptionModel = if (current.transcriptionProvider == TranscriptionProviderType.NONE) {
                        "whisper-large-v3-turbo"
                    } else {
                        current.transcriptionModel
                    },
                )
            }
            _state.update { it.copy(secretsVersion = it.secretsVersion + 1) }
            load()
            notify("Groq API key encrypted in Android Keystore.")
        }
    }

    fun testVoxcpmConnection() {
        val url = _state.value.settings.voxcpmServerUrl.trim()
        if (url.isEmpty()) {
            _state.update {
                it.copy(
                    voxcpmTesting = false,
                    voxcpmTestOk = false,
                    voxcpmTestResult = "Enter your VoxCPM2 server or Space URL first.",
                )
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(voxcpmTesting = true, voxcpmTestResult = null) }
            val health = withContext(Dispatchers.IO) {
                val token = app.providerRepository.voxcpmToken()
                com.reet.reetu2.voice.VoxCpmClient.checkHealth(url, token)
            }
            val summary = if (health.ok) {
                val parts = buildList {
                    add("${health.transportLabel} OK (${health.latencyMs} ms)")
                    if (health.modelId.isNotBlank()) add(health.modelId)
                    if (health.sampleRate > 0) add("${health.sampleRate / 1000} kHz")
                    if (health.streaming) add("PCM stream")
                }
                parts.joinToString(" · ")
            } else {
                health.error?.takeIf { it.isNotBlank() } ?: "Unable to reach VoxCPM server."
            }
            _state.update {
                it.copy(
                    voxcpmTesting = false,
                    voxcpmTestOk = health.ok,
                    voxcpmTestResult = summary,
                )
            }
        }
    }

    fun testVoice(tts: com.reet.reetu2.voice.TtsPlayer, sampleText: String, agentOverride: AgentId? = null) {
        viewModelScope.launch {
            val base = if (agentOverride != null) {
                _state.value.settings.copy(
                    activeAgent = agentOverride,
                    jarvisModeEnabled = agentOverride == AgentId.JARVIS,
                )
            } else {
                _state.value.settings
            }
            val effective = AgentConfigPolicy.effectiveSettings(base)
            val (token, geminiKey) = withContext(Dispatchers.IO) {
                app.providerRepository.voxcpmToken() to app.providerRepository.geminiKey()
            }
            tts.speak(
                text = sampleText,
                settings = effective,
                voxcpmToken = token,
                geminiApiKey = geminiKey,
            )
        }
    }

    /** Verifies live BidiGenerateContent WebSocket connectivity & model setup handshake. */
    fun testGeminiLiveConnection(agentOverride: AgentId? = null) {
        viewModelScope.launch {
            _state.update { it.copy(geminiLiveTesting = true, geminiLiveTestResult = null) }
            val currentSettings = _state.value.settings
            val targetAgent = agentOverride ?: AgentConfigPolicy.activeAgent(currentSettings)
            val effective = AgentConfigPolicy.effectiveSettings(
                currentSettings.copy(activeAgent = targetAgent, jarvisModeEnabled = targetAgent == AgentId.JARVIS),
            )
            val apiKey = withContext(Dispatchers.IO) { app.providerRepository.geminiKey() }
            if (apiKey.isBlank()) {
                _state.update {
                    it.copy(
                        geminiLiveTesting = false,
                        geminiLiveTestOk = false,
                        geminiLiveTestResult = "Gemini API key missing. Add it in Settings -> AI Models & Memory -> AI providers & models.",
                    )
                }
                return@launch
            }
            val modelSpec = GeminiVoiceCatalog.liveModelSpec(effective.geminiLiveModel)
            val voice = GeminiVoiceCatalog.enforceVoiceForAgent(targetAgent, effective.geminiVoiceName)
            val setupPayload = GeminiLiveSession.buildSetupJson(
                modelId = modelSpec.id,
                voiceName = voice.name,
                systemInstruction = "Health check.",
            )
            val startedMs = android.os.SystemClock.elapsedRealtime()
            val result = withContext(Dispatchers.IO) {
                val client = OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(10, TimeUnit.SECONDS)
                    .build()
                val deferred = CompletableDeferred<Pair<Boolean, String>>()
                val req = Request.Builder().url(GeminiLiveSession.buildWebSocketUrl(apiKey)).build()
                val ws = client.newWebSocket(
                    req,
                    object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            webSocket.send(setupPayload)
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            val parsed = runCatching { GeminiLiveSession.parseServerEvent(text) }.getOrNull()
                            if (parsed?.setupComplete == true) {
                                val elapsed = android.os.SystemClock.elapsedRealtime() - startedMs
                                deferred.complete(true to "Live WS OK (${elapsed} ms) · ${modelSpec.id} · ${voice.name}")
                                webSocket.close(1000, "Health check done")
                            }
                        }

                        override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                            onMessage(webSocket, bytes.utf8())
                        }

                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            if (!deferred.isCompleted) {
                                deferred.complete(false to "Live WS closed ($code): $reason")
                            }
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            if (!deferred.isCompleted) {
                                deferred.complete(false to (t.message ?: "WebSocket handshake failed"))
                            }
                        }
                    },
                )
                val awaited = withTimeoutOrNull(10_000L) { deferred.await() }
                    ?: (false to "Timed out waiting for Gemini Live setupComplete")
                runCatching { ws.close(1000, "Done") }
                runCatching { client.dispatcher.executorService.shutdown() }
                awaited
            }
            _state.update {
                it.copy(
                    geminiLiveTesting = false,
                    geminiLiveTestOk = result.first,
                    geminiLiveTestResult = result.second,
                )
            }
        }
    }
    suspend fun providerKeyMasked(config: ProviderConfig): String =
        withContext(Dispatchers.IO) { mask(app.providerRepository.apiKey(config)) }
    suspend fun firebaseApiKeyMasked(): String =
        withContext(Dispatchers.IO) { mask(app.cloudMemorySync.firebaseApiKey()) }
    suspend fun firebaseDbSecretMasked(): String =
        withContext(Dispatchers.IO) { mask(app.cloudMemorySync.firebaseDbSecret()) }

    // -- Special Features: Memories & Cloud Sync --------------------------

    fun addMemory(fact: String, category: String = "general") {
        val clean = fact.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val normalized = clean.take(400)
            val docId = MemoryEngine.stableDocId(normalized)
            val saved = withContext(Dispatchers.IO) {
                val existing = app.memoryRepository.list()
                if (existing.any { it.docId == docId }) {
                    false
                } else {
                    app.memoryRepository.saveFact(fact = normalized, category = category, source = "manual")
                    true
                }
            }
            val updated = withContext(Dispatchers.IO) { app.memoryRepository.list() }
            if (saved) {
                _state.update { it.copy(memories = updated, message = "Saved permanently: $normalized") }
                if (_state.value.settings.cloudSyncEnabled) syncMemoriesNow()
            } else {
                _state.update { it.copy(memories = updated, message = "That fact is already remembered.") }
            }
        }
    }

    /**
     * Updates an existing memory without silently deleting the source row or
     * overwriting a different fact that has the same dedupe key. Duplicate
     * edits are rejected with a clear message instead.
     */
    fun updateMemory(id: Long, newFact: String, newCategory: String) {
        val clean = newFact.trim()
        if (clean.isEmpty() || id <= 0L) return
        viewModelScope.launch {
            val (resultMessage, changed) = withContext(Dispatchers.IO) {
                val normalized = clean.take(400)
                val newDocId = MemoryEngine.stableDocId(normalized)
                val all = app.memoryRepository.list()
                val source = all.firstOrNull { it.id == id }
                if (source == null) {
                    return@withContext "Memory no longer exists." to false
                }
                if (all.any { it.docId == newDocId && it.id != id }) {
                    return@withContext "That fact already exists. Edit that memory instead." to false
                }
                val category = newCategory.ifBlank { source.category }
                if (newDocId == source.docId) {
                    // Same dedupe key: update the row in place.
                    app.memoryRepository.saveFact(
                        fact = normalized,
                        category = category,
                        source = source.source.ifBlank { "manual" },
                    )
                } else {
                    // Different dedupe key, confirmed absent above: create the new
                    // entry first, then remove the old row so a failure cannot lose it.
                    app.memoryRepository.saveFact(
                        fact = normalized,
                        category = category,
                        source = "manual",
                    )
                    app.memoryRepository.delete(id)
                }
                "Memory updated." to true
            }
            val updated = withContext(Dispatchers.IO) { app.memoryRepository.list() }
            _state.update { it.copy(memories = updated, message = resultMessage) }
            if (changed && _state.value.settings.cloudSyncEnabled) {
                syncMemoriesNow()
            }
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.memoryRepository.delete(id) }
            val updated = withContext(Dispatchers.IO) { app.memoryRepository.list() }
            _state.update { it.copy(memories = updated, message = "Memory removed.") }
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.memoryRepository.clearAll() }
            _state.update { it.copy(memories = emptyList(), message = "All memories cleared.") }
        }
    }

    fun setFirebaseSecrets(apiKey: String?, dbSecret: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            if (apiKey != null && apiKey.isNotBlank()) app.cloudMemorySync.setFirebaseApiKey(apiKey)
            if (dbSecret != null && dbSecret.isNotBlank()) app.cloudMemorySync.setFirebaseDbSecret(dbSecret)
        }
    }

    fun importFirebaseConfigJson(rawJson: String): Boolean {
        val parsed = FirebaseConfigParser.parseJson(rawJson)
        if (parsed == null) {
            notify("Could not parse Firebase config JSON. Provide project_id / apiKey or databaseURL.")
            return false
        }
        viewModelScope.launch {
            if (parsed.apiKey.isNotBlank()) {
                withContext(Dispatchers.IO) { app.cloudMemorySync.setFirebaseApiKey(parsed.apiKey) }
            }
            updateSettings {
                it.copy(
                    cloudSyncEnabled = true,
                    firebaseProjectId = parsed.projectId.ifBlank { it.firebaseProjectId },
                    firebaseAppId = parsed.appId.ifBlank { it.firebaseAppId },
                    firebaseDbUrl = parsed.databaseUrl.ifBlank { it.firebaseDbUrl },
                    customGoogleWebClientId = parsed.googleWebClientId.ifBlank { it.customGoogleWebClientId },
                )
            }
            val msg = if (parsed.googleWebClientId.isNotBlank()) {
                "Firebase Cloud Sync + Google Web Client ID imported and enabled."
            } else {
                "Firebase config imported and Cloud Sync enabled."
            }
            notify(msg)
        }
        return true
    }

    fun signInFirebase(email: String, password: String) = authenticateFirebase(email, password, isSignUp = false)

    fun signUpFirebase(email: String, password: String) = authenticateFirebase(email, password, isSignUp = true)

    private fun authenticateFirebase(email: String, password: String, isSignUp: Boolean) {
        if (email.isBlank() || password.length < 6) {
            notify("Enter a valid email and a password of at least 6 characters.")
            return
        }
        _state.update { it.copy(firebaseAuthBusy = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (isSignUp) {
                        app.cloudMemorySync.signUpFirebase(email, password)
                    } else {
                        app.cloudMemorySync.signInFirebase(email, password)
                    }
                }
            }
            result.fold(
                onSuccess = { session ->
                    updateSettings {
                        it.copy(
                            cloudSyncEnabled = true,
                            firebaseUserEmail = session.email,
                            firebaseUserId = session.userId,
                        )
                    }
                    _state.update {
                        it.copy(
                            firebaseAuthBusy = false,
                            message = "Signed in to Firebase as ${session.email}.",
                        )
                    }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            firebaseAuthBusy = false,
                            message = err.message ?: "Firebase sign-in failed.",
                        )
                    }
                },
            )
        }
    }

    fun signOutFirebase() {
        app.cloudMemorySync.signOut()
        updateSettings { it.copy(firebaseUserEmail = "", firebaseUserId = "") }
        notify("Signed out of Firebase Auth.")
    }

    /** Saves real Google account details and, if Firebase is configured, links cloud sync. */
    fun completeGoogleSignIn(profile: GoogleProfile, idToken: String) {
        updateSettings { ProfileIdentity.applyGoogleProfile(it, profile) }
        _state.update { it.copy(firebaseAuthBusy = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (app.cloudMemorySync.firebaseApiKey().isBlank()) {
                        null
                    } else {
                        app.cloudMemorySync.signInWithGoogle(idToken)
                    }
                }
            }
            result.fold(
                onSuccess = { session ->
                    if (session != null) {
                        updateSettings {
                            it.copy(
                                cloudSyncEnabled = true,
                                firebaseUserEmail = session.email,
                                firebaseUserId = session.userId,
                            )
                        }
                    }
                    val note = if (session != null) {
                        "Cloud sync linked."
                    } else {
                        "Cloud sync stays local until a Firebase Web API key is added."
                    }
                    _state.update {
                        it.copy(
                            firebaseAuthBusy = false,
                            message = "Google account connected: ${profile.email}. Profile saved. $note",
                        )
                    }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            firebaseAuthBusy = false,
                            message = "Google profile saved on this device. Cloud sync link failed: ${err.message ?: "unknown error"}",
                        )
                    }
                },
            )
        }
    }

    fun saveLocalProfile(name: String, email: String) {
        updateSettings { ProfileIdentity.applyLocalProfile(it, name, email) }
        notify("Profile saved on this device.")
    }

    fun signOutGoogleAccount() {
        app.cloudMemorySync.signOut()
        updateSettings {
            ProfileIdentity.signOutGoogle(it).copy(firebaseUserEmail = "", firebaseUserId = "")
        }
        notify("Signed out of Google. Your saved local profile is kept.")
    }

    fun syncMemoriesNow() {
        if (_state.value.syncingMemories) return
        _state.update { it.copy(syncingMemories = true) }
        viewModelScope.launch {
            val current = app.settingsRepository.current()
            val result = withContext(Dispatchers.IO) {
                runCatching { app.cloudMemorySync.syncMemories(current) }
            }
            val memories = withContext(Dispatchers.IO) { app.memoryRepository.list() }
            result.fold(
                onSuccess = { summary ->
                    updateSettings { it.copy(lastCloudSyncAt = System.currentTimeMillis()) }
                    _state.update {
                        it.copy(
                            syncingMemories = false,
                            memories = memories,
                            message = "Cloud sync (${summary.providerLabel}): ${summary.pushed} pushed, ${summary.pulled} pulled.",
                        )
                    }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            syncingMemories = false,
                            memories = memories,
                            message = err.message ?: "Cloud sync failed.",
                        )
                    }
                },
            )
        }
    }

    fun exportMemoriesJson() {
        viewModelScope.launch {
            val json = withContext(Dispatchers.IO) {
                val arr = JSONArray()
                app.memoryRepository.list().forEach { item ->
                    arr.put(
                        JSONObject()
                            .put("doc_id", item.docId)
                            .put("fact", item.fact)
                            .put("category", item.category)
                            .put("keywords", item.keywords)
                            .put("source", item.source)
                            .put("created_at", item.createdAt)
                            .put("updated_at", item.updatedAt),
                    )
                }
                JSONObject().put("memories", arr).toString(2)
            }
            val file = withContext(Dispatchers.IO) { ShareUtils.exportTxt(app, "Reet Memories Backup", json) }
            ShareUtils.shareFile(app, file, "application/json", "Reet Memories Backup")
        }
    }

    fun importMemoriesJson(rawJson: String) {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching {
                    val trimmed = rawJson.trim()
                    val arr = if (trimmed.startsWith("[")) {
                        JSONArray(trimmed)
                    } else {
                        JSONObject(trimmed).getJSONArray("memories")
                    }
                    var imported = 0
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val fact = obj.optString("fact").trim()
                        if (fact.isBlank()) continue
                        app.memoryRepository.saveFact(
                            fact = fact,
                            category = obj.optString("category", "general"),
                            source = "import",
                        )
                        imported++
                    }
                    imported
                }.getOrDefault(-1)
            }
            val memories = withContext(Dispatchers.IO) { app.memoryRepository.list() }
            if (count >= 0) {
                _state.update { it.copy(memories = memories, message = "Imported $count permanent memories.") }
            } else {
                notify("Invalid memories JSON format.")
            }
        }
    }

    fun runQuickPhoneTest(call: PhoneActionCall) {
        viewModelScope.launch {
            val current = app.settingsRepository.current()
            val result = PhoneControlManager.execute(app, call, current)
            notify(result.message)
        }
    }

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
            val (key, keySlotCount, proxy) = withContext(Dispatchers.IO) {
                val rawPool = pendingKey.ifBlank { app.providerRepository.apiKey(config) }
                val token = app.providerRepository.proxyToken()
                if (config.type == ProviderType.GEMINI) {
                    val keys = com.reet.reetu2.ai.GeminiKeyPool.parseKeys(rawPool)
                    val active = com.reet.reetu2.ai.GeminiKeyPool.selectActiveKey(
                        rawPool = rawPool,
                        presetKey = BuildConfig.PRESET_GEMINI_KEY,
                        dailyBudgetPerKey = settings.geminiDailyTokenBudgetPerKey,
                    )
                    Triple(active, keys.size, ProxyConfig(settings.proxyEnabled, settings.proxyUrl, token))
                } else {
                    Triple(rawPool.trim(), 1, ProxyConfig(settings.proxyEnabled, settings.proxyUrl, token))
                }
            }
            val provider = ProviderFactory.create(config, key, proxy)
            val reply = if (provider == null) {
                ProviderReply.Failure("Add a base URL before testing this provider.")
            } else {
                provider.stream(
                    ChatRequest(
                        model = config.model.ifBlank { "test" },
                        systemPrompt = "You are a health check.",
                        turns = listOf(ChatTurn("user", "Reply with the single word OK.")),
                        maxTokens = if (com.reet.reetu2.ai.OpenAiCompatibleProvider.isReasoningModel(config.model)) 160 else 16,
                    ),
                ) { }
            }
            val message = when (reply) {
                is ProviderReply.Success -> if (config.type == ProviderType.GEMINI && keySlotCount > 1) {
                    "Connected. ${config.label} answered ($keySlotCount keys pooled & auto-rotating)."
                } else {
                    "Connected. ${config.label} answered."
                }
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
                ShareUtils.exportTxt(app, "Reetu2.0 chats", text)
            }
            ShareUtils.shareFile(app, file, "text/plain", "Reetu2.0 chats")
        }
    }

    /**
     * Clears all local user data through one path used by the Settings and
     * About reset actions: conversations/messages, projects/files, library
     * items, saved memories, notes, reminders (and their alarms), and usage
     * counters. Provider/settings preferences and Keystore API keys are kept.
     */
    fun clearAllData() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val pendingReminders = runCatching { app.reminderRepository.list(includeFired = false) }
                    .getOrDefault(emptyList<ReminderItem>())
                pendingReminders.forEach { reminder ->
                    runCatching { ReminderScheduler.cancel(app, app.reminderRepository, reminder.id) }
                }
                app.database.clearAllData()
                app.memoryRepository.clearAll()
            }
            val usage = withContext(Dispatchers.IO) { app.usageRepository.summary() }
            val memories = withContext(Dispatchers.IO) { app.memoryRepository.list() }
            _state.update {
                it.copy(
                    usage = usage,
                    memories = memories,
                    message = "Chats, messages, projects, library items, memories, notes, reminders, and usage counters were cleared on this device.",
                )
            }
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
