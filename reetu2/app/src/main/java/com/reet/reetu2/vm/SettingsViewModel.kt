package com.reet.reetu2.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.reetu2.ReetApp
import com.reet.reetu2.ai.ChatRequest
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.ProviderFactory
import com.reet.reetu2.ai.ProviderReply
import com.reet.reetu2.ai.ProxyConfig
import com.reet.reetu2.cloud.FirebaseConfigParser
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.core.TranscriptionProviderType
import com.reet.reetu2.core.TtsProviderType
import com.reet.reetu2.core.UsageSummary
import com.reet.reetu2.phone.PhoneControlManager
import com.reet.reetu2.util.ShareUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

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
    val memories: List<MemoryItem> = emptyList(),
    val syncingMemories: Boolean = false,
    val firebaseAuthBusy: Boolean = false,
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

    fun setElevenLabsKey(key: String) {
        viewModelScope.launch(Dispatchers.IO) { app.providerRepository.setElevenLabsKey(key.trim()) }
    }

    fun setProxyToken(token: String) {
        viewModelScope.launch(Dispatchers.IO) { app.providerRepository.setProxyToken(token.trim()) }
    }

    fun searchKeyMasked(): String = app.providerRepository.searchKey().let(::mask)
    fun imageKeyMasked(): String = app.providerRepository.imageKey().let(::mask)
    fun transcriptionKeyMasked(): String = app.providerRepository.transcriptionKey().let(::mask)
    fun groqKeyMasked(): String = app.providerRepository.groqKey().let(::mask)
    fun elevenLabsKeyMasked(): String = app.providerRepository.elevenLabsKey().let(::mask)
    fun proxyTokenMasked(): String = app.providerRepository.proxyToken().let(::mask)

    fun savePresetKeys(
        groqKey: String,
        elevenLabsKey: String,
        activateElevenLabsVoice: Boolean = true,
    ) {
        val cleanGroq = groqKey.trim()
        val cleanEleven = elevenLabsKey.trim()
        if (cleanGroq.isEmpty() && cleanEleven.isEmpty()) {
            notify("Paste a Groq key and/or ElevenLabs key first.")
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                app.providerRepository.ensureDefaults()
                if (cleanGroq.isNotEmpty()) {
                    val groqConfig = app.providerRepository.all().firstOrNull { it.id == "groq" }
                    if (groqConfig != null) {
                        app.providerRepository.setApiKey(groqConfig, cleanGroq)
                    } else {
                        app.secretsStore.put(com.reet.reetu2.security.SecretsStore.KEY_GROQ, cleanGroq)
                    }
                }
                if (cleanEleven.isNotEmpty()) {
                    app.providerRepository.setElevenLabsKey(cleanEleven)
                }
            }
            if (cleanGroq.isNotEmpty() || (cleanEleven.isNotEmpty() && activateElevenLabsVoice)) {
                updateSettings { current ->
                    current.copy(
                        transcriptionProvider = if (cleanGroq.isNotEmpty() && current.transcriptionProvider == TranscriptionProviderType.NONE) {
                            TranscriptionProviderType.GROQ
                        } else {
                            current.transcriptionProvider
                        },
                        transcriptionModel = if (cleanGroq.isNotEmpty() && current.transcriptionProvider == TranscriptionProviderType.NONE) {
                            "whisper-large-v3-turbo"
                        } else {
                            current.transcriptionModel
                        },
                        ttsProvider = if (cleanEleven.isNotEmpty() && activateElevenLabsVoice) {
                            TtsProviderType.ELEVENLABS
                        } else {
                            current.ttsProvider
                        },
                    )
                }
            }
            load()
            notify("Preset API keys encrypted in Android Keystore.")
        }
    }

    fun testVoice(tts: com.reet.reetu2.voice.TtsPlayer, sampleText: String) {
        tts.speak(sampleText, _state.value.settings, app.providerRepository.elevenLabsKey())
    }
    fun providerKeyMasked(config: ProviderConfig): String = mask(app.providerRepository.apiKey(config))
    fun firebaseApiKeyMasked(): String = app.cloudMemorySync.firebaseApiKey().let(::mask)
    fun firebaseDbSecretMasked(): String = app.cloudMemorySync.firebaseDbSecret().let(::mask)

    // -- Special Features: Memories & Cloud Sync --------------------------

    fun addMemory(fact: String, category: String = "reet") {
        val clean = fact.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                app.memoryRepository.saveFact(fact = clean, category = category, source = "manual")
            }
            val updated = withContext(Dispatchers.IO) { app.memoryRepository.list() }
            _state.update { it.copy(memories = updated, message = "Saved permanently: $clean") }
            if (_state.value.settings.cloudSyncEnabled) syncMemoriesNow()
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.memoryRepository.delete(id) }
            val updated = withContext(Dispatchers.IO) { app.memoryRepository.list() }
            _state.update { it.copy(memories = updated, message = "Memory removed.") }
        }
    }

    fun resetDefaultReetMemories() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.memoryRepository.seedDefaultReetFacts() }
            val updated = withContext(Dispatchers.IO) { app.memoryRepository.list() }
            updateSettings { it.copy(reetBackstorySeeded = true, reetPersonaEnabled = true) }
            _state.update { it.copy(memories = updated, message = "Default Reet profile & memories restored.") }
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
                )
            }
            notify("Firebase config imported and Cloud Sync enabled.")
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
                ShareUtils.exportTxt(app, "Reetu2.0 chats", text)
            }
            ShareUtils.shareFile(app, file, "text/plain", "Reetu2.0 chats")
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
