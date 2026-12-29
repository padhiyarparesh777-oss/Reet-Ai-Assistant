package com.reet.reetu2.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.ai.HostedFreeLlmApi
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.core.AccentColor
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.CompanionVisualMode
import com.reet.reetu2.core.DashboardOrientation
import com.reet.reetu2.core.GirlfriendPersonality
import com.reet.reetu2.core.HudDashboardMode
import com.reet.reetu2.core.ImageProviderType
import com.reet.reetu2.core.ReetAnimSpeed
import com.reet.reetu2.core.ReetIdleAnim
import com.reet.reetu2.core.ReetuStyle
import com.reet.reetu2.core.ResponseStyle
import com.reet.reetu2.core.SearchProviderType
import com.reet.reetu2.core.ThemeMode
import com.reet.reetu2.core.TranscriptionProviderType
import com.reet.reetu2.core.VoiceEngineMode
import com.reet.reetu2.voice.GeminiVoiceCatalog
import com.reet.reetu2.voice.VoxCpmVoiceCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.reetSettingsDataStore by preferencesDataStore(name = "reet_ai_settings")

private val LEGACY_ACTIVE_MODEL_DEFAULT_KEYS = setOf(
    ModelCatalog.DEFAULT_FREE_MODEL_KEY,
    ModelCatalog.DEFAULT_GROQ_MODEL_KEY,
    "groq::openai/gpt-oss-120b",
)

/** Persistent app settings backed by Jetpack DataStore. */
class SettingsRepository(context: Context) {

    private val dataStore = context.applicationContext.reetSettingsDataStore

    val settings: Flow<AppSettings> = dataStore.data.map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    suspend fun save(settings: AppSettings) {
        val previous = dataStore.data.first().toSettings()
        val reconciled = reconcileProfileFromFlat(previous, settings)
        dataStore.edit { prefs -> prefs.write(reconciled) }
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            val previous = prefs.toSettings()
            val next = reconcileProfileFromFlat(previous, transform(previous))
            prefs.write(next)
        }
    }

    /**
     * Keeps classic Settings-screen edits (voice, model, response style, tool toggles,
     * custom instructions) in sync with the active agent's independent profile once
     * multi-agent profiles are configured.
     */
    private fun reconcileProfileFromFlat(previous: AppSettings, next: AppSettings): AppSettings {
        if (!next.agentProfilesConfigured) return next
        val prev = AgentConfigPolicy.effectiveSettings(previous)
        val flatChanged =
            next.customInstructions != prev.customInstructions ||
                next.responseStyle != prev.responseStyle ||
                next.language != prev.language ||
                next.geminiVoiceName != prev.geminiVoiceName ||
                next.voxcpmVoiceId != prev.voxcpmVoiceId ||
                next.voxcpmControlInstruction != prev.voxcpmControlInstruction ||
                next.voxcpmCfgValue != prev.voxcpmCfgValue ||
                next.voxcpmInferenceSteps != prev.voxcpmInferenceSteps ||
                next.voiceSpeed != prev.voiceSpeed ||
                next.voicePitch != prev.voicePitch ||
                next.speechLanguage != prev.speechLanguage ||
                next.activeModelKey != prev.activeModelKey ||
                next.fallbackModelKey != prev.fallbackModelKey ||
                next.webSearchEnabled != prev.webSearchEnabled ||
                next.phoneControlEnabled != prev.phoneControlEnabled ||
                next.allowAiPhoneActions != prev.allowAiPhoneActions ||
                next.multiStepAgent != prev.multiStepAgent ||
                next.screenVisionContextEnabled != prev.screenVisionContextEnabled ||
                next.autoSaveMemories != prev.autoSaveMemories ||
                next.notificationFeedEnabled != prev.notificationFeedEnabled
        if (!flatChanged) return next
        val agent = AgentConfigPolicy.activeAgent(next)
        return AgentConfigPolicy.updateProfile(next, agent) { profile ->
            profile.copy(
                customInstructions = next.customInstructions,
                responseStyle = next.responseStyle,
                language = next.language,
                geminiVoiceName = GeminiVoiceCatalog.enforceVoiceForAgent(agent, next.geminiVoiceName).name,
                voxcpmVoiceId = VoxCpmVoiceCatalog.enforceVoiceForAgent(agent, next.voxcpmVoiceId).id,
                voxcpmControlInstruction = next.voxcpmControlInstruction,
                voxcpmCfgValue = next.voxcpmCfgValue.coerceIn(1.0f, 5.0f),
                voxcpmInferenceSteps = next.voxcpmInferenceSteps.coerceIn(4, 30),
                voiceSpeed = next.voiceSpeed,
                voicePitch = next.voicePitch,
                speechLanguage = next.speechLanguage,
                modelKey = next.activeModelKey,
                fallbackModelKey = next.fallbackModelKey,
                permissions = profile.permissions.copy(
                    phoneControlEnabled = next.phoneControlEnabled,
                    aiPhoneActionsEnabled = next.allowAiPhoneActions,
                    multiStepAutomationEnabled = next.multiStepAgent,
                    screenVisionEnabled = next.screenVisionContextEnabled,
                    webSearchEnabled = next.webSearchEnabled,
                    memoryEnabled = next.autoSaveMemories,
                    notificationsAndEmailEnabled = next.notificationFeedEnabled,
                ),
            )
        }
    }

    /**
     * Resets all companion/app settings to defaults while leaving Keystore API keys
     * untouched. Onboarding completion is preserved by default.
     */
    suspend fun resetCompanionSettings(preserveOnboarding: Boolean = true) {
        dataStore.edit { prefs ->
            val onboardingDone = if (preserveOnboarding) prefs.toSettings().onboardingDone else false
            val fresh = AppSettings(
                onboardingDone = onboardingDone,
                activeModelKey = if (HostedFreeLlmApi.current() != null) {
                    ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY
                } else {
                    AppSettings().activeModelKey
                },
            )
            prefs.write(fresh)
        }
    }

    /** Atomically persists Jarvis Mode (JARVIS AI agent) so the HUD and background service pick it up immediately. */
    suspend fun setJarvisModeEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs.toSettings()
            prefs.write(AgentConfigPolicy.switchAgent(current, if (enabled) AgentId.JARVIS else AgentId.REET))
        }
    }

    /** Atomically switches between REET AI and JARVIS AI while keeping independent profiles intact. */
    suspend fun setActiveAgent(agentId: AgentId) {
        dataStore.edit { prefs ->
            val current = prefs.toSettings()
            prefs.write(AgentConfigPolicy.switchAgent(current, agentId))
        }
    }

    /** Atomically updates one agent's independent configuration (mode, voice, model, permissions, instructions). */
    suspend fun updateAgentProfile(
        agentId: AgentId,
        transform: (com.reet.reetu2.core.AgentProfileConfig) -> com.reet.reetu2.core.AgentProfileConfig,
    ) {
        dataStore.edit { prefs ->
            val current = prefs.toSettings()
            prefs.write(AgentConfigPolicy.updateProfile(current, agentId, transform))
        }
    }

    /** Atomically updates the currently active agent's independent profile. */
    suspend fun updateActiveAgentProfile(
        transform: (com.reet.reetu2.core.AgentProfileConfig) -> com.reet.reetu2.core.AgentProfileConfig,
    ) {
        dataStore.edit { prefs ->
            val current = prefs.toSettings()
            prefs.write(AgentConfigPolicy.updateActiveProfile(current, transform))
        }
    }

    /** Atomically updates the Home HUD layout mode (REET AI Jarvis Dashboard vs Classic Companion). */
    suspend fun setHudDashboardMode(mode: HudDashboardMode) {
        dataStore.edit { prefs -> prefs[Keys.HUD_DASHBOARD_MODE] = mode.name }
    }

    /** Atomically updates dashboard orientation lock preference. */
    suspend fun setDashboardOrientation(orientation: DashboardOrientation) {
        dataStore.edit { prefs -> prefs[Keys.DASHBOARD_ORIENTATION] = orientation.name }
    }

    /** Atomically switches between REET AI and JARVIS AI while preserving each agent's own profile. */
    suspend fun switchActiveAgent(target: AgentId) = setActiveAgent(target)

    /** Updates the operating mode for a specific agent profile without overwriting the other agent. */
    suspend fun setAgentMode(agentId: AgentId, mode: com.reet.reetu2.core.AgentMode) {
        updateAgentProfile(agentId) { profile -> profile.copy(mode = mode) }
    }

    /** Persists the active conversation id scoped to [agentId]. */
    suspend fun setAgentActiveConversation(agentId: AgentId, conversationId: Long?) {
        dataStore.edit { prefs ->
            val key = if (agentId == AgentId.JARVIS) {
                Keys.JARVIS_ACTIVE_CONVERSATION_ID
            } else {
                Keys.REET_ACTIVE_CONVERSATION_ID
            }
            if (conversationId != null && conversationId > 0L) {
                prefs[key] = conversationId
            } else {
                prefs.remove(key)
            }
        }
    }

    /** Atomically persists the floating-orb toggle without rewriting unrelated settings. */
    suspend fun setFloatingPetEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.FLOATING_PET] = enabled
            prefs[Keys.FLOATING_PET_DEFAULT_ON_MIGRATED] = true
        }
    }

    /**
     * Atomically disables the floating orb only when it is currently enabled, so a
     * concurrent re-enable is never overwritten by a stale snapshot saved from hideAndStop.
     */
    suspend fun disableFloatingPetIfEnabled() {
        dataStore.edit { prefs ->
            val enabled = SettingsMigrationPolicy.floatingPetEnabled(
                stored = prefs[Keys.FLOATING_PET],
                migrated = prefs[Keys.FLOATING_PET_DEFAULT_ON_MIGRATED],
            )
            if (enabled) {
                prefs[Keys.FLOATING_PET] = false
                prefs[Keys.FLOATING_PET_DEFAULT_ON_MIGRATED] = true
            }
        }
    }

    suspend fun lastCheckinAt(): Long =
        SettingsMigrationPolicy.lastCheckinAt(dataStore.data.first()[Keys.LAST_CHECKIN_AT])

    suspend fun markCheckinAt(timestampMs: Long) {
        dataStore.edit { prefs -> prefs[Keys.LAST_CHECKIN_AT] = timestampMs }
    }

    private fun Preferences.toSettings(): AppSettings = AppSettings(
        userName = this[Keys.USER_NAME].orEmpty(),
        userEmail = this[Keys.USER_EMAIL].orEmpty(),
        userAvatarUri = this[Keys.USER_AVATAR].orEmpty(),
        googleAccountId = this[Keys.GOOGLE_ACCOUNT_ID].orEmpty(),
        googleSignedInAt = this[Keys.GOOGLE_SIGNED_IN_AT] ?: 0L,
        customInstructions = this[Keys.CUSTOM_INSTRUCTIONS].orEmpty(),
        responseStyle = this[Keys.RESPONSE_STYLE].toEnum(ResponseStyle.BALANCED),
        language = this[Keys.LANGUAGE] ?: "auto",
        themeMode = SettingsMigrationPolicy.themeMode(
            stored = this[Keys.THEME_MODE],
            migrated = this[Keys.BLACK_DEFAULT_MIGRATED],
        ),
        accent = this[Keys.ACCENT].toEnum(AccentColor.BLUE),
        fontScale = (this[Keys.FONT_SCALE] ?: 1.0f).coerceIn(0.85f, 1.3f),
        animations = this[Keys.ANIMATIONS] ?: true,
        voiceSpeed = (this[Keys.VOICE_SPEED] ?: 1.0f).coerceIn(0.6f, 1.6f),
        speechLanguage = this[Keys.SPEECH_LANGUAGE] ?: "en-IN",
        autoPlayResponses = this[Keys.AUTO_PLAY] ?: false,
        notificationsEnabled = this[Keys.NOTIFICATIONS] ?: false,
        biometricLock = this[Keys.BIOMETRIC_LOCK] ?: false,
        webSearchEnabled = this[Keys.WEB_SEARCH] ?: false,
        searchProvider = this[Keys.SEARCH_PROVIDER].toEnum(SearchProviderType.NONE),
        searchEndpoint = this[Keys.SEARCH_ENDPOINT].orEmpty(),
        imageProvider = this[Keys.IMAGE_PROVIDER].toEnum(ImageProviderType.NONE),
        imageEndpoint = this[Keys.IMAGE_ENDPOINT].orEmpty(),
        transcriptionProvider = this[Keys.TRANSCRIPTION_PROVIDER].toEnum(TranscriptionProviderType.NONE),
        transcriptionEndpoint = this[Keys.TRANSCRIPTION_ENDPOINT].orEmpty(),
        transcriptionModel = this[Keys.TRANSCRIPTION_MODEL] ?: "whisper-1",
        voiceEngine = this[Keys.VOICE_ENGINE].toEnum(VoiceEngineMode.GEMINI_LIVE),
        geminiLiveDuplexEnabled = this[Keys.GEMINI_LIVE_DUPLEX] ?: true,
        geminiLiveModel = GeminiVoiceCatalog.liveModelSpec(this[Keys.GEMINI_LIVE_MODEL]).id,
        geminiTtsModel = GeminiVoiceCatalog.ttsModelSpec(this[Keys.GEMINI_TTS_MODEL]).id,
        geminiVoiceName = GeminiVoiceCatalog.enforceVoiceForAgent(
            if (this[Keys.ACTIVE_AGENT] == AgentId.JARVIS.name || (this[Keys.JARVIS_MODE_ENABLED] == true && this[Keys.ACTIVE_AGENT] == null)) {
                AgentId.JARVIS
            } else {
                AgentId.REET
            },
            this[Keys.GEMINI_VOICE_NAME],
        ).name,
        voxcpmVoiceId = VoxCpmVoiceCatalog.enforceVoiceForAgent(
            if (this[Keys.ACTIVE_AGENT] == AgentId.JARVIS.name || (this[Keys.JARVIS_MODE_ENABLED] == true && this[Keys.ACTIVE_AGENT] == null)) {
                AgentId.JARVIS
            } else {
                AgentId.REET
            },
            this[Keys.VOXCPM_VOICE_ID],
        ).id,
        voxcpmControlInstruction = this[Keys.VOXCPM_CONTROL_INSTRUCTION].orEmpty(),
        voxcpmCfgValue = (this[Keys.VOXCPM_CFG_VALUE] ?: VoxCpmVoiceCatalog.DEFAULT_CFG_VALUE).coerceIn(1.0f, 5.0f),
        voxcpmInferenceSteps = (this[Keys.VOXCPM_INFERENCE_STEPS] ?: VoxCpmVoiceCatalog.DEFAULT_INFERENCE_STEPS).coerceIn(4, 30),
        voxcpmServerUrl = this[Keys.VOXCPM_SERVER_URL].orEmpty(),
        voxcpmNormalizeText = this[Keys.VOXCPM_NORMALIZE_TEXT] ?: false,
        voxcpmUseDenoiser = this[Keys.VOXCPM_USE_DENOISER] ?: false,
        speakInlineVoiceReplies = this[Keys.SPEAK_INLINE_VOICE] ?: true,
        proxyEnabled = this[Keys.PROXY_ENABLED] ?: false,
        proxyUrl = this[Keys.PROXY_URL].orEmpty(),
        activeModelKey = run {
            val hosted = HostedFreeLlmApi.current()
            if (hosted != null) {
                ModelCatalog.migrateModelKeyIfRetired(
                    SettingsMigrationPolicy.activeModelKeyWithHostedDefault(
                        stored = this[Keys.ACTIVE_MODEL],
                        migrated = this[Keys.HOSTED_FREELLMAPI_DEFAULT_MIGRATED],
                        legacyDefaultKeys = LEGACY_ACTIVE_MODEL_DEFAULT_KEYS,
                        hostedDefaultKey = ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY,
                        keylessDefaultKey = ModelCatalog.DEFAULT_FREE_MODEL_KEY,
                    ),
                )
            } else {
                ModelCatalog.migrateModelKeyIfRetired(
                    SettingsMigrationPolicy.activeModelKeyWithFreeDefault(
                        stored = this[Keys.ACTIVE_MODEL],
                        migrated = this[Keys.FREE_DEFAULT_MIGRATED],
                        legacyDefaultKey = ModelCatalog.DEFAULT_GROQ_MODEL_KEY,
                        defaultKey = ModelCatalog.DEFAULT_FREE_MODEL_KEY,
                    ),
                )
            }
        },
        fallbackModelKey = ModelCatalog.migrateModelKeyIfRetired(this[Keys.FALLBACK_MODEL].orEmpty()),
        onboardingDone = this[Keys.ONBOARDING_DONE] ?: false,
        phoneControlEnabled = this[Keys.PHONE_CONTROL] ?: true,
        autoExecuteActions = this[Keys.AUTO_EXECUTE] ?: true,
        youtubeAutoPlay = this[Keys.YOUTUBE_AUTO_PLAY] ?: true,
        voiceAutoExecute = this[Keys.VOICE_AUTO_EXECUTE] ?: true,
        directVoiceCallEnabled = this[Keys.DIRECT_VOICE_CALL_ENABLED] ?: true,
        allowAiPhoneActions = this[Keys.ALLOW_AI_ACTIONS] ?: true,
        multiStepAgent = this[Keys.MULTI_STEP_AGENT] ?: true,
        phoneAgentMaxSteps = (this[Keys.PHONE_AGENT_STEPS] ?: 6).coerceIn(1, 12),
        floatingPetEnabled = SettingsMigrationPolicy.floatingPetEnabled(
            stored = this[Keys.FLOATING_PET],
            migrated = this[Keys.FLOATING_PET_DEFAULT_ON_MIGRATED],
        ),
        backgroundListeningEnabled = this[Keys.BACKGROUND_LISTENING] ?: true,
        proactiveCheckinsEnabled = this[Keys.PROACTIVE_CHECKINS] ?: true,
        screenVisionContextEnabled = this[Keys.SCREEN_VISION_CONTEXT] ?: true,
        voiceBargeInEnabled = this[Keys.VOICE_BARGE_IN] ?: true,
        reetPersonaEnabled = false,
        reetuStyle = this[Keys.REETU_STYLE].toEnum(ReetuStyle.GIRLFRIEND),
        autoSaveMemories = this[Keys.AUTO_SAVE_MEMORIES] ?: true,
        reetBackstorySeeded = this[Keys.REET_BACKSTORY_SEEDED] ?: false,
        romanceMemoriesCleaned = this[Keys.ROMANCE_MEMORIES_CLEANED] ?: false,
        providerOrder = this[Keys.PROVIDER_ORDER]
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList(),
        cloudSyncEnabled = this[Keys.CLOUD_SYNC] ?: false,
        firebaseProjectId = this[Keys.FIREBASE_PROJECT_ID].orEmpty(),
        firebaseAppId = this[Keys.FIREBASE_APP_ID].orEmpty(),
        firebaseDbUrl = this[Keys.FIREBASE_DB_URL].orEmpty(),
        firebaseUserEmail = this[Keys.FIREBASE_USER_EMAIL].orEmpty(),
        firebaseUserId = this[Keys.FIREBASE_USER_ID].orEmpty(),
        lastCloudSyncAt = this[Keys.LAST_CLOUD_SYNC_AT] ?: 0L,
        cutePinkThemeEnabled = this[Keys.CUTE_PINK_THEME] ?: true,
        companionVisualMode = this[Keys.COMPANION_VISUAL_MODE].toEnum(CompanionVisualMode.KITTEN_STICKER),
        characterSizeDp = (this[Keys.CHARACTER_SIZE_DP] ?: 96f).coerceIn(50f, 250f),
        characterOpacity = (this[Keys.CHARACTER_OPACITY] ?: 1.0f).coerceIn(0.30f, 1.0f),
        thoughtBubbleEnabled = this[Keys.THOUGHT_BUBBLE_ENABLED] ?: true,
        thoughtBubbleSize = (this[Keys.THOUGHT_BUBBLE_SIZE] ?: 1.0f).coerceIn(0.75f, 1.5f),
        bubbleCycleSeconds = (this[Keys.BUBBLE_CYCLE_SECONDS] ?: 6).coerceIn(3, 30),
        animationSpeed = this[Keys.ANIMATION_SPEED].toEnum(ReetAnimSpeed.NORMAL),
        idleAnimationEnabled = this[Keys.IDLE_ANIMATION_ENABLED] ?: true,
        enabledIdleAnimations = when (val stored = this[Keys.ENABLED_IDLE_ANIMATIONS]) {
            null -> ReetIdleAnim.entries.map { it.name }.toSet()
            else -> if (stored.isBlank()) {
                emptySet()
            } else {
                stored.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            }
        },
        autoHideOnEdge = this[Keys.AUTO_HIDE_ON_EDGE] ?: true,
        edgeHidePercent = (this[Keys.EDGE_HIDE_PERCENT] ?: 45).coerceIn(15, 65),
        snapToEdge = this[Keys.SNAP_TO_EDGE] ?: true,
        voiceEnabled = this[Keys.VOICE_ENABLED] ?: true,
        voicePitch = SettingsMigrationPolicy.voicePitch(
            stored = this[Keys.VOICE_PITCH],
            migrated = this[Keys.VOICE_PITCH_DEFAULT_MIGRATED],
        ),
        wakeWordEnabled = this[Keys.WAKE_WORD_ENABLED] ?: true,
        customWakeWord = this[Keys.CUSTOM_WAKE_WORD] ?: "Reet",
        girlfriendPersonality = this[Keys.GIRLFRIEND_PERSONALITY].toEnum(GirlfriendPersonality.SWEET),
        petNameForUser = this[Keys.PET_NAME_FOR_USER] ?: "Babyyy",
        startOnBoot = this[Keys.START_ON_BOOT] ?: false,
        showOnLockScreen = this[Keys.SHOW_ON_LOCK_SCREEN] ?: false,
        vibrateOnTap = this[Keys.VIBRATE_ON_TAP] ?: true,
        soundEffectsEnabled = this[Keys.SOUND_EFFECTS_ENABLED] ?: false,
        jarvisModeEnabled = this[Keys.JARVIS_MODE_ENABLED] ?: false,
        hudDashboardMode = this[Keys.HUD_DASHBOARD_MODE].toEnum(HudDashboardMode.JARVIS_DASHBOARD),
        dashboardOrientation = this[Keys.DASHBOARD_ORIENTATION].toEnum(DashboardOrientation.AUTO),
        notificationFeedEnabled = this[Keys.NOTIFICATION_FEED_ENABLED] ?: true,
        notificationPreviewVisible = this[Keys.NOTIFICATION_PREVIEW_VISIBLE] ?: true,
        ecoTelemetryMode = this[Keys.ECO_TELEMETRY_MODE] ?: false,
        gmailConnectedEmail = this[Keys.GMAIL_CONNECTED_EMAIL].orEmpty(),
        customGoogleWebClientId = this[Keys.CUSTOM_GOOGLE_WEB_CLIENT_ID].orEmpty(),
        geminiDailyTokenBudgetPerKey = (this[Keys.GEMINI_DAILY_TOKEN_BUDGET]
            ?: com.reet.reetu2.ai.GeminiKeyPool.DEFAULT_DAILY_BUDGET_PER_KEY).coerceAtLeast(0L),
        autoAgentSwitchEnabled = this[Keys.AUTO_AGENT_SWITCH] ?: true,
        activeAgent = if (this[Keys.ACTIVE_AGENT] == null && (this[Keys.JARVIS_MODE_ENABLED] == true)) {
            AgentId.JARVIS
        } else {
            AgentId.fromStored(this[Keys.ACTIVE_AGENT])
        },
        agentProfilesConfigured = this[Keys.AGENT_PROFILES_CONFIGURED] ?: false,
        reetProfile = AgentConfigPolicy.decodeProfileJson(
            this[Keys.REET_PROFILE_JSON].orEmpty(),
            AgentConfigPolicy.defaultReetProfile(defaultProfileModelKey()),
        ),
        jarvisProfile = AgentConfigPolicy.decodeProfileJson(
            this[Keys.JARVIS_PROFILE_JSON].orEmpty(),
            AgentConfigPolicy.defaultJarvisProfile(defaultProfileModelKey()),
        ),
        reetActiveConversationId = this[Keys.REET_ACTIVE_CONVERSATION_ID],
        jarvisActiveConversationId = this[Keys.JARVIS_ACTIVE_CONVERSATION_ID],
    ).let { raw ->
        if (raw.agentProfilesConfigured) AgentConfigPolicy.effectiveSettings(raw) else raw
    }

    private fun defaultProfileModelKey(): String = when {
        HostedFreeLlmApi.current() != null -> ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY
        com.reet.reetu2.BuildConfig.PRESET_GROQ_KEY.isNotBlank() -> ModelCatalog.DEFAULT_GROQ_MODEL_KEY
        else -> ModelCatalog.DEFAULT_FREE_MODEL_KEY
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.write(settings: AppSettings) {
        this[Keys.USER_NAME] = settings.userName
        this[Keys.USER_EMAIL] = settings.userEmail
        this[Keys.USER_AVATAR] = settings.userAvatarUri
        this[Keys.GOOGLE_ACCOUNT_ID] = settings.googleAccountId
        this[Keys.GOOGLE_SIGNED_IN_AT] = settings.googleSignedInAt
        this[Keys.CUSTOM_INSTRUCTIONS] = settings.customInstructions
        this[Keys.RESPONSE_STYLE] = settings.responseStyle.name
        this[Keys.LANGUAGE] = settings.language
        this[Keys.THEME_MODE] = settings.themeMode.name
        this[Keys.BLACK_DEFAULT_MIGRATED] = true
        this[Keys.ACCENT] = settings.accent.name
        this[Keys.FONT_SCALE] = settings.fontScale
        this[Keys.ANIMATIONS] = settings.animations
        this[Keys.VOICE_SPEED] = settings.voiceSpeed
        this[Keys.SPEECH_LANGUAGE] = settings.speechLanguage
        this[Keys.AUTO_PLAY] = settings.autoPlayResponses
        this[Keys.NOTIFICATIONS] = settings.notificationsEnabled
        this[Keys.BIOMETRIC_LOCK] = settings.biometricLock
        this[Keys.WEB_SEARCH] = settings.webSearchEnabled
        this[Keys.SEARCH_PROVIDER] = settings.searchProvider.name
        this[Keys.SEARCH_ENDPOINT] = settings.searchEndpoint
        this[Keys.IMAGE_PROVIDER] = settings.imageProvider.name
        this[Keys.IMAGE_ENDPOINT] = settings.imageEndpoint
        this[Keys.TRANSCRIPTION_PROVIDER] = settings.transcriptionProvider.name
        this[Keys.TRANSCRIPTION_ENDPOINT] = settings.transcriptionEndpoint
        this[Keys.TRANSCRIPTION_MODEL] = settings.transcriptionModel
        this[Keys.VOICE_ENGINE] = settings.voiceEngine.name
        this[Keys.GEMINI_LIVE_DUPLEX] = settings.geminiLiveDuplexEnabled
        this[Keys.GEMINI_LIVE_MODEL] = settings.geminiLiveModel
        this[Keys.GEMINI_TTS_MODEL] = settings.geminiTtsModel
        this[Keys.GEMINI_VOICE_NAME] = settings.geminiVoiceName
        this[Keys.VOXCPM_VOICE_ID] = settings.voxcpmVoiceId
        this[Keys.VOXCPM_CONTROL_INSTRUCTION] = settings.voxcpmControlInstruction
        this[Keys.VOXCPM_CFG_VALUE] = settings.voxcpmCfgValue.coerceIn(1.0f, 5.0f)
        this[Keys.VOXCPM_INFERENCE_STEPS] = settings.voxcpmInferenceSteps.coerceIn(4, 30)
        this[Keys.VOXCPM_SERVER_URL] = settings.voxcpmServerUrl.trim()
        this[Keys.VOXCPM_NORMALIZE_TEXT] = settings.voxcpmNormalizeText
        this[Keys.VOXCPM_USE_DENOISER] = settings.voxcpmUseDenoiser
        this[Keys.SPEAK_INLINE_VOICE] = settings.speakInlineVoiceReplies
        this[Keys.PROXY_ENABLED] = settings.proxyEnabled
        this[Keys.PROXY_URL] = settings.proxyUrl
        this[Keys.ACTIVE_MODEL] = settings.activeModelKey
        this[Keys.GROQ_OSS_20B_DEFAULT_MIGRATED] = true
        this[Keys.FREE_DEFAULT_MIGRATED] = true
        if (HostedFreeLlmApi.current() != null) {
            this[Keys.HOSTED_FREELLMAPI_DEFAULT_MIGRATED] = true
        }
        this[Keys.FALLBACK_MODEL] = settings.fallbackModelKey
        this[Keys.ONBOARDING_DONE] = settings.onboardingDone
        this[Keys.PHONE_CONTROL] = settings.phoneControlEnabled
        this[Keys.AUTO_EXECUTE] = settings.autoExecuteActions
        this[Keys.YOUTUBE_AUTO_PLAY] = settings.youtubeAutoPlay
        this[Keys.VOICE_AUTO_EXECUTE] = settings.voiceAutoExecute
        this[Keys.ALLOW_AI_ACTIONS] = settings.allowAiPhoneActions
        this[Keys.MULTI_STEP_AGENT] = settings.multiStepAgent
        this[Keys.PHONE_AGENT_STEPS] = settings.phoneAgentMaxSteps.coerceIn(1, 12)
        this[Keys.FLOATING_PET] = settings.floatingPetEnabled
        this[Keys.FLOATING_PET_DEFAULT_ON_MIGRATED] = true
        this[Keys.BACKGROUND_LISTENING] = settings.backgroundListeningEnabled
        this[Keys.PROACTIVE_CHECKINS] = settings.proactiveCheckinsEnabled
        this[Keys.SCREEN_VISION_CONTEXT] = settings.screenVisionContextEnabled
        this[Keys.VOICE_BARGE_IN] = settings.voiceBargeInEnabled
        this[Keys.REET_PERSONA] = false
        this[Keys.REETU_STYLE] = settings.reetuStyle.name
        this[Keys.AUTO_SAVE_MEMORIES] = settings.autoSaveMemories
        this[Keys.REET_BACKSTORY_SEEDED] = settings.reetBackstorySeeded
        this[Keys.ROMANCE_MEMORIES_CLEANED] = settings.romanceMemoriesCleaned
        this[Keys.PROVIDER_ORDER] = settings.providerOrder.joinToString(",")
        this[Keys.CLOUD_SYNC] = settings.cloudSyncEnabled
        this[Keys.FIREBASE_PROJECT_ID] = settings.firebaseProjectId
        this[Keys.FIREBASE_APP_ID] = settings.firebaseAppId
        this[Keys.FIREBASE_DB_URL] = settings.firebaseDbUrl
        this[Keys.FIREBASE_USER_EMAIL] = settings.firebaseUserEmail
        this[Keys.FIREBASE_USER_ID] = settings.firebaseUserId
        this[Keys.LAST_CLOUD_SYNC_AT] = settings.lastCloudSyncAt
        this[Keys.CUTE_PINK_THEME] = settings.cutePinkThemeEnabled
        this[Keys.COMPANION_VISUAL_MODE] = settings.companionVisualMode.name
        this[Keys.CHARACTER_SIZE_DP] = settings.characterSizeDp.coerceIn(50f, 250f)
        this[Keys.CHARACTER_OPACITY] = settings.characterOpacity.coerceIn(0.30f, 1.0f)
        this[Keys.THOUGHT_BUBBLE_ENABLED] = settings.thoughtBubbleEnabled
        this[Keys.THOUGHT_BUBBLE_SIZE] = settings.thoughtBubbleSize.coerceIn(0.75f, 1.5f)
        this[Keys.BUBBLE_CYCLE_SECONDS] = settings.bubbleCycleSeconds.coerceIn(3, 30)
        this[Keys.ANIMATION_SPEED] = settings.animationSpeed.name
        this[Keys.IDLE_ANIMATION_ENABLED] = settings.idleAnimationEnabled
        this[Keys.ENABLED_IDLE_ANIMATIONS] = settings.enabledIdleAnimations.joinToString(",")
        this[Keys.AUTO_HIDE_ON_EDGE] = settings.autoHideOnEdge
        this[Keys.EDGE_HIDE_PERCENT] = settings.edgeHidePercent.coerceIn(15, 65)
        this[Keys.SNAP_TO_EDGE] = settings.snapToEdge
        this[Keys.VOICE_ENABLED] = settings.voiceEnabled
        this[Keys.VOICE_PITCH] = settings.voicePitch.coerceIn(0.6f, 1.6f)
        this[Keys.WAKE_WORD_ENABLED] = settings.wakeWordEnabled
        this[Keys.CUSTOM_WAKE_WORD] = settings.customWakeWord
        this[Keys.DIRECT_VOICE_CALL_ENABLED] = settings.directVoiceCallEnabled
        this[Keys.VOICE_PITCH_DEFAULT_MIGRATED] = true
        this[Keys.GIRLFRIEND_PERSONALITY] = settings.girlfriendPersonality.name
        this[Keys.PET_NAME_FOR_USER] = settings.petNameForUser
        this[Keys.START_ON_BOOT] = settings.startOnBoot
        this[Keys.SHOW_ON_LOCK_SCREEN] = settings.showOnLockScreen
        this[Keys.VIBRATE_ON_TAP] = settings.vibrateOnTap
        this[Keys.SOUND_EFFECTS_ENABLED] = settings.soundEffectsEnabled
        this[Keys.JARVIS_MODE_ENABLED] = settings.jarvisModeEnabled
        this[Keys.HUD_DASHBOARD_MODE] = settings.hudDashboardMode.name
        this[Keys.DASHBOARD_ORIENTATION] = settings.dashboardOrientation.name
        this[Keys.NOTIFICATION_FEED_ENABLED] = settings.notificationFeedEnabled
        this[Keys.NOTIFICATION_PREVIEW_VISIBLE] = settings.notificationPreviewVisible
        this[Keys.ECO_TELEMETRY_MODE] = settings.ecoTelemetryMode
        this[Keys.GMAIL_CONNECTED_EMAIL] = settings.gmailConnectedEmail
        this[Keys.CUSTOM_GOOGLE_WEB_CLIENT_ID] = settings.customGoogleWebClientId
        this[Keys.GEMINI_DAILY_TOKEN_BUDGET] = settings.geminiDailyTokenBudgetPerKey.coerceAtLeast(0L)
        this[Keys.AUTO_AGENT_SWITCH] = settings.autoAgentSwitchEnabled
        com.reet.reetu2.ai.GeminiKeyPool.setConfiguredBudgetPerKey(settings.geminiDailyTokenBudgetPerKey)
        this[Keys.ACTIVE_AGENT] = settings.activeAgent.name
        this[Keys.AGENT_PROFILES_CONFIGURED] = settings.agentProfilesConfigured
        this[Keys.REET_PROFILE_JSON] = AgentConfigPolicy.encodeProfileJson(settings.reetProfile)
        this[Keys.JARVIS_PROFILE_JSON] = AgentConfigPolicy.encodeProfileJson(settings.jarvisProfile)
        val reetConvId = settings.reetActiveConversationId
        if (reetConvId != null && reetConvId > 0L) {
            this[Keys.REET_ACTIVE_CONVERSATION_ID] = reetConvId
        } else {
            this.remove(Keys.REET_ACTIVE_CONVERSATION_ID)
        }
        val jarvisConvId = settings.jarvisActiveConversationId
        if (jarvisConvId != null && jarvisConvId > 0L) {
            this[Keys.JARVIS_ACTIVE_CONVERSATION_ID] = jarvisConvId
        } else {
            this.remove(Keys.JARVIS_ACTIVE_CONVERSATION_ID)
        }
    }

    private inline fun <reified T : Enum<T>> String?.toEnum(fallback: T): T =
        this?.let { raw -> enumValues<T>().firstOrNull { it.name == raw } } ?: fallback

    private object Keys {
        val USER_NAME = stringPreferencesKey("user_name")
        val USER_EMAIL = stringPreferencesKey("user_email")
        val USER_AVATAR = stringPreferencesKey("user_avatar")
        val GOOGLE_ACCOUNT_ID = stringPreferencesKey("google_account_id")
        val GOOGLE_SIGNED_IN_AT = longPreferencesKey("google_signed_in_at")
        val CUSTOM_INSTRUCTIONS = stringPreferencesKey("custom_instructions")
        val RESPONSE_STYLE = stringPreferencesKey("response_style")
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BLACK_DEFAULT_MIGRATED = booleanPreferencesKey("black_default_migrated")
        val ACCENT = stringPreferencesKey("accent")
        val FONT_SCALE = floatPreferencesKey("font_scale")
        val ANIMATIONS = booleanPreferencesKey("animations")
        val VOICE_SPEED = floatPreferencesKey("voice_speed")
        val SPEECH_LANGUAGE = stringPreferencesKey("speech_language")
        val AUTO_PLAY = booleanPreferencesKey("auto_play")
        val NOTIFICATIONS = booleanPreferencesKey("notifications")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val WEB_SEARCH = booleanPreferencesKey("web_search")
        val SEARCH_PROVIDER = stringPreferencesKey("search_provider")
        val SEARCH_ENDPOINT = stringPreferencesKey("search_endpoint")
        val IMAGE_PROVIDER = stringPreferencesKey("image_provider")
        val IMAGE_ENDPOINT = stringPreferencesKey("image_endpoint")
        val TRANSCRIPTION_PROVIDER = stringPreferencesKey("transcription_provider")
        val TRANSCRIPTION_ENDPOINT = stringPreferencesKey("transcription_endpoint")
        val TRANSCRIPTION_MODEL = stringPreferencesKey("transcription_model")
        val VOICE_ENGINE = stringPreferencesKey("voice_engine")
        val GEMINI_LIVE_DUPLEX = booleanPreferencesKey("gemini_live_duplex_enabled")
        val GEMINI_LIVE_MODEL = stringPreferencesKey("gemini_live_model")
        val GEMINI_TTS_MODEL = stringPreferencesKey("gemini_tts_model")
        val GEMINI_VOICE_NAME = stringPreferencesKey("gemini_voice_name")
        val VOXCPM_VOICE_ID = stringPreferencesKey("voxcpm_voice_id")
        val VOXCPM_CONTROL_INSTRUCTION = stringPreferencesKey("voxcpm_control_instruction")
        val VOXCPM_CFG_VALUE = floatPreferencesKey("voxcpm_cfg_value")
        val VOXCPM_INFERENCE_STEPS = intPreferencesKey("voxcpm_inference_steps")
        val VOXCPM_SERVER_URL = stringPreferencesKey("voxcpm_server_url")
        val VOXCPM_NORMALIZE_TEXT = booleanPreferencesKey("voxcpm_normalize_text")
        val VOXCPM_USE_DENOISER = booleanPreferencesKey("voxcpm_use_denoiser")
        val SPEAK_INLINE_VOICE = booleanPreferencesKey("speak_inline_voice")
        val PROXY_ENABLED = booleanPreferencesKey("proxy_enabled")
        val PROXY_URL = stringPreferencesKey("proxy_url")
        val ACTIVE_MODEL = stringPreferencesKey("active_model")
        val GROQ_OSS_20B_DEFAULT_MIGRATED = booleanPreferencesKey("groq_oss_20b_default_migrated")
        val FREE_DEFAULT_MIGRATED = booleanPreferencesKey("free_default_migrated")
        val HOSTED_FREELLMAPI_DEFAULT_MIGRATED = booleanPreferencesKey("hosted_freellmapi_default_migrated")
        val FALLBACK_MODEL = stringPreferencesKey("fallback_model")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val PHONE_CONTROL = booleanPreferencesKey("phone_control_enabled")
        val AUTO_EXECUTE = booleanPreferencesKey("auto_execute_actions")
        val YOUTUBE_AUTO_PLAY = booleanPreferencesKey("youtube_auto_play")
        val VOICE_AUTO_EXECUTE = booleanPreferencesKey("voice_auto_execute")
        val ALLOW_AI_ACTIONS = booleanPreferencesKey("allow_ai_phone_actions")
        val MULTI_STEP_AGENT = booleanPreferencesKey("multi_step_agent")
        val PHONE_AGENT_STEPS = intPreferencesKey("phone_agent_max_steps")
        val FLOATING_PET = booleanPreferencesKey("floating_pet_enabled")
        val FLOATING_PET_DEFAULT_ON_MIGRATED = booleanPreferencesKey("floating_pet_default_on_migrated")
        val BACKGROUND_LISTENING = booleanPreferencesKey("background_listening_enabled")
        val PROACTIVE_CHECKINS = booleanPreferencesKey("proactive_checkins_enabled")
        val SCREEN_VISION_CONTEXT = booleanPreferencesKey("screen_vision_context_enabled")
        val VOICE_BARGE_IN = booleanPreferencesKey("voice_barge_in_enabled")
        val LAST_CHECKIN_AT = longPreferencesKey("last_checkin_at")
        val REET_PERSONA = booleanPreferencesKey("reet_persona_enabled")
        val REETU_STYLE = stringPreferencesKey("reetu_style")
        val AUTO_SAVE_MEMORIES = booleanPreferencesKey("auto_save_memories")
        val REET_BACKSTORY_SEEDED = booleanPreferencesKey("reet_backstory_seeded")
        val ROMANCE_MEMORIES_CLEANED = booleanPreferencesKey("romance_memories_cleaned")
        val PROVIDER_ORDER = stringPreferencesKey("provider_order")
        val CLOUD_SYNC = booleanPreferencesKey("cloud_sync_enabled")
        val FIREBASE_PROJECT_ID = stringPreferencesKey("firebase_project_id")
        val FIREBASE_APP_ID = stringPreferencesKey("firebase_app_id")
        val FIREBASE_DB_URL = stringPreferencesKey("firebase_db_url")
        val FIREBASE_USER_EMAIL = stringPreferencesKey("firebase_user_email")
        val FIREBASE_USER_ID = stringPreferencesKey("firebase_user_id")
        val LAST_CLOUD_SYNC_AT = longPreferencesKey("last_cloud_sync_at")
        val CUTE_PINK_THEME = booleanPreferencesKey("cute_pink_theme_enabled")
        val COMPANION_VISUAL_MODE = stringPreferencesKey("companion_visual_mode")
        val CHARACTER_SIZE_DP = floatPreferencesKey("character_size_dp")
        val CHARACTER_OPACITY = floatPreferencesKey("character_opacity")
        val THOUGHT_BUBBLE_ENABLED = booleanPreferencesKey("thought_bubble_enabled")
        val THOUGHT_BUBBLE_SIZE = floatPreferencesKey("thought_bubble_size")
        val BUBBLE_CYCLE_SECONDS = intPreferencesKey("bubble_cycle_seconds")
        val ANIMATION_SPEED = stringPreferencesKey("animation_speed")
        val IDLE_ANIMATION_ENABLED = booleanPreferencesKey("idle_animation_enabled")
        val ENABLED_IDLE_ANIMATIONS = stringPreferencesKey("enabled_idle_animations")
        val AUTO_HIDE_ON_EDGE = booleanPreferencesKey("auto_hide_on_edge")
        val EDGE_HIDE_PERCENT = intPreferencesKey("edge_hide_percent")
        val SNAP_TO_EDGE = booleanPreferencesKey("snap_to_edge")
        val VOICE_ENABLED = booleanPreferencesKey("voice_enabled")
        val VOICE_PITCH = floatPreferencesKey("voice_pitch")
        val VOICE_PITCH_DEFAULT_MIGRATED = booleanPreferencesKey("voice_pitch_default_migrated")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val CUSTOM_WAKE_WORD = stringPreferencesKey("custom_wake_word")
        val DIRECT_VOICE_CALL_ENABLED = booleanPreferencesKey("direct_voice_call_enabled")
        val GIRLFRIEND_PERSONALITY = stringPreferencesKey("girlfriend_personality")
        val PET_NAME_FOR_USER = stringPreferencesKey("pet_name_for_user")
        val START_ON_BOOT = booleanPreferencesKey("start_on_boot")
        val SHOW_ON_LOCK_SCREEN = booleanPreferencesKey("show_on_lock_screen")
        val VIBRATE_ON_TAP = booleanPreferencesKey("vibrate_on_tap")
        val SOUND_EFFECTS_ENABLED = booleanPreferencesKey("sound_effects_enabled")
        val JARVIS_MODE_ENABLED = booleanPreferencesKey("jarvis_mode_enabled")
        val HUD_DASHBOARD_MODE = stringPreferencesKey("hud_dashboard_mode")
        val DASHBOARD_ORIENTATION = stringPreferencesKey("dashboard_orientation")
        val NOTIFICATION_FEED_ENABLED = booleanPreferencesKey("notification_feed_enabled")
        val NOTIFICATION_PREVIEW_VISIBLE = booleanPreferencesKey("notification_preview_visible")
        val ECO_TELEMETRY_MODE = booleanPreferencesKey("eco_telemetry_mode")
        val GMAIL_CONNECTED_EMAIL = stringPreferencesKey("gmail_connected_email")
        val CUSTOM_GOOGLE_WEB_CLIENT_ID = stringPreferencesKey("custom_google_web_client_id")
        val GEMINI_DAILY_TOKEN_BUDGET = longPreferencesKey("gemini_daily_token_budget")
        val AUTO_AGENT_SWITCH = booleanPreferencesKey("auto_agent_switch_enabled")
        val ACTIVE_AGENT = stringPreferencesKey("active_agent")
        val AGENT_PROFILES_CONFIGURED = booleanPreferencesKey("agent_profiles_configured")
        val REET_PROFILE_JSON = stringPreferencesKey("reet_profile_json")
        val JARVIS_PROFILE_JSON = stringPreferencesKey("jarvis_profile_json")
        val REET_ACTIVE_CONVERSATION_ID = longPreferencesKey("reet_active_conversation_id")
        val JARVIS_ACTIVE_CONVERSATION_ID = longPreferencesKey("jarvis_active_conversation_id")
    }
}
