package com.reet.reetu2.core

/** Roles that can appear in a conversation. */
enum class Role { USER, ASSISTANT, SYSTEM }

enum class AttachmentKind { IMAGE, PDF, TEXT, DOCUMENT, SPREADSHEET, AUDIO, VIDEO, OTHER }

enum class LibraryKind { FILE, IMAGE, DOCUMENT, AUDIO, CONVERSATION, GENERATED_IMAGE }

data class Attachment(
    val id: Long = 0L,
    val messageId: Long = 0L,
    val kind: AttachmentKind,
    val uri: String,
    val name: String,
    val mime: String,
    val sizeBytes: Long = 0L,
    val extractedText: String = "",
)

enum class ActionStepStatus { RUNNING, SUCCESS, WARNING, FAILED }

data class ActionStep(
    val id: String = "",
    val tool: String,
    val title: String,
    val ok: Boolean,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val status: ActionStepStatus = if (ok) ActionStepStatus.SUCCESS else ActionStepStatus.FAILED,
    val durationMs: Long = 0L,
    val valuePreview: String = "",
    val argsSummary: String = "",
)

data class NoteItem(
    val id: Long = 0L,
    val title: String = "",
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

data class ReminderItem(
    val id: Long = 0L,
    val title: String,
    val triggerAt: Long,
    val exact: Boolean = false,
    val fired: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

data class Message(
    val id: Long = 0L,
    val conversationId: Long,
    val role: Role,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val modelLabel: String = "",
    val attachments: List<Attachment> = emptyList(),
    /** 0 = no feedback, 1 = liked, -1 = disliked. */
    val feedback: Int = 0,
    val isError: Boolean = false,
    val actionSteps: List<ActionStep> = emptyList(),
    /** Hidden reasoning/thought trace returned by reasoning-capable providers. */
    val reasoningText: String = "",
    val tokensIn: Long = 0L,
    val tokensOut: Long = 0L,
    val tokensReasoning: Long = 0L,
)

data class Conversation(
    val id: Long = 0L,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val assistantId: Long? = null,
    val projectId: Long? = null,
    val modelKey: String = "",
    val agentId: AgentId = AgentId.REET,
)

data class Project(
    val id: Long = 0L,
    val name: String,
    val instructions: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

data class ProjectFile(
    val id: Long = 0L,
    val projectId: Long,
    val name: String,
    val mime: String,
    val sizeBytes: Long = 0L,
    val uri: String,
    val extractedText: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

data class LibraryItem(
    val id: Long = 0L,
    val kind: LibraryKind,
    val title: String,
    val uri: String,
    val mime: String,
    val sizeBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val conversationId: Long? = null,
    val textPreview: String = "",
)

data class Assistant(
    val id: Long = 0L,
    val name: String,
    val description: String,
    val instructions: String,
    val category: String,
    val emoji: String = "🤖",
    val custom: Boolean = false,
    val knowledge: String = "",
)

// ---------------------------------------------------------------------------
// Models & providers
// ---------------------------------------------------------------------------

enum class ProviderType(val label: String) {
    OPENAI("OpenAI"),
    GEMINI("Google Gemini"),
    ANTHROPIC("Anthropic"),
    GROQ("Groq"),
    OPENROUTER("OpenRouter"),
    FREE("Free (No Key)"),
    FREELLMAPI("FreeLLMAPI"),
    OPENAI_COMPATIBLE("OpenAI-compatible"),
    CUSTOM("Custom endpoint"),
    ;

    val requiresKey: Boolean
        get() = this != CUSTOM && this != FREE
}

data class ProviderConfig(
    val id: String,
    val type: ProviderType,
    val label: String,
    val baseUrl: String,
    val model: String,
    val enabled: Boolean = true,
)

data class ModelSpec(
    val id: String,
    val label: String,
    val description: String,
    val providerId: String,
    val providerLabel: String,
    val supportsImages: Boolean = false,
    val supportsFiles: Boolean = true,
    val supportsWebSearch: Boolean = true,
    val supportsStreaming: Boolean = true,
    val supportsToolCalling: Boolean = false,
    val supportsAudioInput: Boolean = false,
    val supportsThinking: Boolean = false,
    val kind: ModelKind = ModelKind.CHAT,
) {
    val key: String get() = "$providerId::$id"
}

/** Reasoning effort preference, modeled after desktop coding-agent pickers. */
enum class ThinkingLevel(
    val label: String,
    val description: String,
    val tokens: Int,
) {
    OFF("Off", "0 tokens · direct response, no extra reasoning", 0),
    LOW("Low", "~1K tokens · quick reasoning for everyday questions", 1024),
    MEDIUM("Medium", "~4K tokens · balanced depth for multi-step tasks", 4096),
    HIGH("High", "~8K tokens · deep reasoning for complex problems", 8192),
    CUSTOM("Custom", "Choose your own reasoning token budget (1–32768)", 0),
}

data class ThinkingPreference(
    val level: ThinkingLevel = ThinkingLevel.OFF,
    val customTokens: Int = 4096,
) {
    val activeTokens: Int
        get() = if (level == ThinkingLevel.CUSTOM) customTokens.coerceIn(1, 32768) else level.tokens

    val isEnabled: Boolean
        get() = level != ThinkingLevel.OFF && activeTokens > 0

    /** OpenAI-compatible `reasoning_effort` string for this preference. */
    val reasoningEffort: String?
        get() = if (!isEnabled) {
            null
        } else when (level) {
            ThinkingLevel.OFF -> null
            ThinkingLevel.LOW -> "low"
            ThinkingLevel.MEDIUM -> "medium"
            ThinkingLevel.HIGH -> "high"
            ThinkingLevel.CUSTOM -> when {
                customTokens <= 2048 -> "low"
                customTokens <= 8192 -> "medium"
                else -> "high"
            }
        }

    val displaySummary: String
        get() = when (level) {
            ThinkingLevel.OFF -> "Off"
            ThinkingLevel.LOW -> "Low · 1K"
            ThinkingLevel.MEDIUM -> "Medium · 4K"
            ThinkingLevel.HIGH -> "High · 8K"
            ThinkingLevel.CUSTOM -> "Custom · ${activeTokens} tokens"
        }
}

enum class ModelKind { CHAT, IMAGE }

// ---------------------------------------------------------------------------
// Image generation
// ---------------------------------------------------------------------------

enum class ImageProviderType(val label: String) {
    NONE("Not configured"),
    OPENAI("OpenAI Images"),
    CUSTOM("Custom endpoint"),
}

enum class ImageStyle(val label: String, val suffix: String) {
    NONE("None", ""),
    PHOTO("Photo", "photorealistic photograph, natural lighting, high detail"),
    DIGITAL_ART("Digital art", "digital painting, vibrant colors, clean composition"),
    ILLUSTRATION("Illustration", "flat vector illustration, bold shapes, minimal palette"),
    CINEMATIC("Cinematic", "cinematic lighting, dramatic composition, film still"),
    THREE_D("3D render", "3D render, soft studio lighting, glossy materials"),
}

enum class AspectRatio(val label: String, val size: String) {
    SQUARE("1:1", "1024x1024"),
    LANDSCAPE("3:2", "1536x1024"),
    PORTRAIT("2:3", "1024x1536"),
}

enum class ImageQuality(val label: String, val value: String) {
    STANDARD("Standard", "standard"),
    HD("HD", "hd"),
}

// ---------------------------------------------------------------------------
// Search
// ---------------------------------------------------------------------------

enum class SearchProviderType(val label: String) {
    NONE("Not configured"),
    TAVILY("Tavily"),
    BRAVE("Brave Search"),
    CUSTOM("Custom endpoint"),
}

data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String,
)

enum class TranscriptionProviderType(val label: String) {
    NONE("Not configured"),
    OPENAI("OpenAI Whisper"),
    GROQ("Groq Whisper"),
    CUSTOM("Custom endpoint"),
}

// Voice conversations run exclusively through Gemini Live AI Agents (`GeminiLiveSession`).

// ---------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

enum class AccentColor(val label: String) {
    BLUE("Blue"),
    INDIGO("Indigo"),
    TEAL("Teal"),
    VIOLET("Violet"),
    ROSE("Rose"),
    AMBER("Amber"),
}

enum class ResponseStyle(val label: String, val instruction: String) {
    CONCISE("Concise", "Answer in as few words as possible while staying complete."),
    BALANCED("Balanced", "Give a clear, well-structured answer of moderate length."),
    DETAILED("Detailed", "Give a thorough answer with examples and step-by-step reasoning."),
}

enum class ReetuStyle(val label: String, val instruction: String) {
    WARM("Warm Reetu", "Calm, warm, quietly confident everyday phone assistant."),
    JARVIS("Crisp Jarvis", "Crisp, ultra-concise, precision-first Jarvis-style phone assistant."),
    GIRLFRIEND("Cute Girlfriend", "Sweet, caring girlfriend companion calling user affectionately."),
}

enum class CompanionVisualMode(val label: String) {
    KITTEN_STICKER("Kitten Reet Sticker"),
    OBSIDIAN_ORB("Obsidian Gold 3D Orb"),
}

enum class HudDashboardMode(val label: String) {
    JARVIS_DASHBOARD("REET AI Jarvis Dashboard"),
    CLASSIC_COMPANION("Kitten / Obsidian Minimal HUD"),
}

enum class AgentId(
    val id: String,
    val displayName: String,
    val shortName: String,
    val tagline: String,
) {
    REET("REET", "REET AI", "REET", "PERSONAL NEURAL COMPANION"),
    JARVIS("JARVIS", "JARVIS AI", "JARVIS", "TACTICAL OS INTELLIGENCE"),
    ;

    companion object {
        fun fromStored(raw: String?): AgentId =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: REET
    }
}

enum class AgentMode(
    val label: String,
    val shortLabel: String,
    val description: String,
    val directive: String,
) {
    PERSONAL_COMPANION(
        label = "Personal Companion",
        shortLabel = "Companion",
        description = "Warm, empathetic conversational companion using saved personal memories.",
        directive = "Prioritize natural rapport, emotional warmth, personal continuity from saved memories, and gentle everyday assistance.",
    ),
    INTELLIGENT_ASSISTANT(
        label = "Intelligent Assistant",
        shortLabel = "Assistant",
        description = "Balanced reasoning, problem-solving, explanations, and multi-topic clarity.",
        directive = "Prioritize clear structured explanations, balanced depth, accurate reasoning, and helpful follow-through.",
    ),
    SYSTEM_CONTROL(
        label = "System Control Agent",
        shortLabel = "System",
        description = "Tactical device control, hardware telemetry, app management, and system diagnostics.",
        directive = "Prioritize Android system telemetry awareness, hardware/connectivity diagnostics, and verified device control actions.",
    ),
    RESEARCH_AGENT(
        label = "Research Agent",
        shortLabel = "Research",
        description = "Deep synthesis, source-backed investigation, and factual verification.",
        directive = "Prioritize rigorous analysis, explicit verification, and web source citations when live search is enabled. Never invent sources if search is unconfigured.",
    ),
    AUTOMATION_AGENT(
        label = "Automation Agent",
        shortLabel = "Automation",
        description = "Multi-step screen navigation, reminders, notes, and cross-app workflow execution.",
        directive = "Plan and verify multi-step screen workflows step-by-step using enabled Android tools cleanly.",
    ),
    ;

    companion object {
        fun fromStored(raw: String?): AgentMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: INTELLIGENT_ASSISTANT
    }
}

data class AgentToolPermissions(
    val phoneControlEnabled: Boolean = true,
    val aiPhoneActionsEnabled: Boolean = true,
    val multiStepAutomationEnabled: Boolean = true,
    val screenVisionEnabled: Boolean = true,
    val webSearchEnabled: Boolean = false,
    val memoryEnabled: Boolean = true,
    val notificationsAndEmailEnabled: Boolean = true,
)

data class AgentProfileConfig(
    val agentId: AgentId = AgentId.REET,
    val mode: AgentMode = AgentMode.PERSONAL_COMPANION,
    val customInstructions: String = "",
    val responseStyle: ResponseStyle = ResponseStyle.BALANCED,
    val thinkingLevel: ThinkingLevel = ThinkingLevel.OFF,
    val thinkingBudget: Int = 4096,
    val language: String = "auto",
    val geminiVoiceName: String = "Aoede",
    val voiceSpeed: Float = 1.0f,
    val voicePitch: Float = 1.03f,
    val speechLanguage: String = "en-IN",
    val modelKey: String = "free::openai-fast",
    val fallbackModelKey: String = "",
    val permissions: AgentToolPermissions = AgentToolPermissions(),
)

enum class DashboardOrientation(val label: String) {
    AUTO("Adaptive (Auto)"),
    LANDSCAPE("Landscape Cockpit"),
    PORTRAIT("Portrait"),
}

enum class ReetAnimSpeed(val label: String, val durationMultiplier: Float) {
    SLOW("Slow", 1.45f),
    NORMAL("Normal", 1.0f),
    FAST("Fast", 0.65f),
}

enum class GirlfriendPersonality(val label: String, val promptHint: String) {
    SWEET("Sweet", "Warm, soft, caring and nurturing — gentle Hinglish/English affection, always respectful."),
    ROMANTIC("Romantic", "Tender and affectionate — sweet compliments and little romantic lines in Hinglish/English, keeping it respectful and tasteful."),
    FUNNY("Funny", "Playful and teasing — light jokes and cute banter in Hinglish/English while staying caring and respectful."),
    JEALOUS_CUTE("Jealous Cute", "Cute, pouty and mildly possessive in a playful way — tease lightly if the user mentions someone else, never toxic or controlling."),
    SHY("Shy", "Bashful and soft-spoken — sweet, hesitant compliments and gentle Hinglish/English replies with blushing warmth, always respectful."),
}

enum class ReetIdleAnim(val label: String) {
    BREATHING("Breathing"),
    BLINK("Blink"),
    TAIL_WAG("Tail Wag"),
    SWAY("Sway"),
    LOOK_AROUND("Look Around"),
    WINK("Wink"),
    PAW_WAVE("Paw Wave"),
    HAPPY_JUMP("Happy Jump"),
    SHY("Shy"),
    SLEEP("Sleep"),
    LOVE("Love"),
}

data class AppSettings(
    val userName: String = "",
    val userEmail: String = "",
    val userAvatarUri: String = "",
    val googleAccountId: String = "",
    val googleSignedInAt: Long = 0L,
    val customInstructions: String = "",
    val responseStyle: ResponseStyle = ResponseStyle.BALANCED,
    val thinkingLevel: ThinkingLevel = ThinkingLevel.OFF,
    val thinkingBudget: Int = 4096,
    val language: String = "auto",
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accent: AccentColor = AccentColor.BLUE,
    val fontScale: Float = 1.0f,
    val animations: Boolean = true,
    val voiceSpeed: Float = 1.0f,
    val speechLanguage: String = "en-IN",
    val autoPlayResponses: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val biometricLock: Boolean = false,
    val webSearchEnabled: Boolean = false,
    val searchProvider: SearchProviderType = SearchProviderType.NONE,
    val searchEndpoint: String = "",
    val imageProvider: ImageProviderType = ImageProviderType.NONE,
    val imageEndpoint: String = "",
    val transcriptionProvider: TranscriptionProviderType = TranscriptionProviderType.NONE,
    val transcriptionEndpoint: String = "",
    val transcriptionModel: String = "whisper-1",
    val geminiLiveDuplexEnabled: Boolean = true,
    val geminiLiveModel: String = "gemini-3.8-live",
    val geminiVoiceName: String = "Aoede",
    val speakInlineVoiceReplies: Boolean = true,
    val proxyEnabled: Boolean = false,
    val proxyUrl: String = "",
    val termuxApiUrl: String = "http://127.0.0.1:8787",
    val termuxRunMode: String = "auto",
    val activeModelKey: String = "free::openai-fast",
    val fallbackModelKey: String = "",
    val onboardingDone: Boolean = false,
    // Special Features: Phone Control & Automation
    val phoneControlEnabled: Boolean = true,
    val autoExecuteActions: Boolean = true,
    val youtubeAutoPlay: Boolean = true,
    val voiceAutoExecute: Boolean = true,
    val directVoiceCallEnabled: Boolean = true,
    val allowAiPhoneActions: Boolean = true,
    val multiStepAgent: Boolean = true,
    val phoneAgentMaxSteps: Int = 6,
    val floatingPetEnabled: Boolean = true,
    val backgroundListeningEnabled: Boolean = true,
    val proactiveCheckinsEnabled: Boolean = true,
    val screenVisionContextEnabled: Boolean = true,
    val voiceBargeInEnabled: Boolean = true,
    // Legacy fields kept only for unowned Settings UI compilation; neutralized in SettingsRepository.
    @Deprecated("Removed in Reetu2.0; always false.")
    val reetPersonaEnabled: Boolean = false,
    val reetuStyle: ReetuStyle = ReetuStyle.GIRLFRIEND,
    val autoSaveMemories: Boolean = true,
    @Deprecated("Removed in Reetu2.0; legacy romance backfill disabled.")
    val reetBackstorySeeded: Boolean = false,
    val romanceMemoriesCleaned: Boolean = false,
    val providerOrder: List<String> = emptyList(),
    val cloudSyncEnabled: Boolean = false,
    val firebaseProjectId: String = "",
    val firebaseAppId: String = "",
    val firebaseDbUrl: String = "",
    val firebaseUserEmail: String = "",
    val firebaseUserId: String = "",
    val lastCloudSyncAt: Long = 0L,
    // Companion, Cute Pink theme & voice features
    val cutePinkThemeEnabled: Boolean = true,
    val companionVisualMode: CompanionVisualMode = CompanionVisualMode.KITTEN_STICKER,
    val characterSizeDp: Float = 96f,
    val characterOpacity: Float = 1.0f,
    val thoughtBubbleEnabled: Boolean = true,
    val thoughtBubbleSize: Float = 1.0f,
    val bubbleCycleSeconds: Int = 6,
    val animationSpeed: ReetAnimSpeed = ReetAnimSpeed.NORMAL,
    val idleAnimationEnabled: Boolean = true,
    val enabledIdleAnimations: Set<String> = ReetIdleAnim.entries.map { it.name }.toSet(),
    val autoHideOnEdge: Boolean = true,
    val edgeHidePercent: Int = 45,
    val snapToEdge: Boolean = true,
    val voiceEnabled: Boolean = true,
    val voicePitch: Float = 1.0f,
    val wakeWordEnabled: Boolean = true,
    val customWakeWord: String = "Reet",
    val girlfriendPersonality: GirlfriendPersonality = GirlfriendPersonality.SWEET,
    val petNameForUser: String = "Babyyy",
    val startOnBoot: Boolean = false,
    val showOnLockScreen: Boolean = false,
    val vibrateOnTap: Boolean = true,
    val soundEffectsEnabled: Boolean = false,
    // Jarvis Mode: cinematic sci-fi HUD, yellow orb, Jarvis wake/identity, auto-agent routing
    val jarvisModeEnabled: Boolean = false,
    // REET AI Futuristic Jarvis Dashboard (default Home HUD) & Notification/Gmail preferences
    val hudDashboardMode: HudDashboardMode = HudDashboardMode.JARVIS_DASHBOARD,
    val dashboardOrientation: DashboardOrientation = DashboardOrientation.AUTO,
    val notificationFeedEnabled: Boolean = true,
    val notificationPreviewVisible: Boolean = true,
    val ecoTelemetryMode: Boolean = false,
    val gmailConnectedEmail: String = "",
    val customGoogleWebClientId: String = "",
    val geminiDailyTokenBudgetPerKey: Long = 1_000_000L,
    val autoAgentSwitchEnabled: Boolean = true,
    // Multi-agent identity & independent configurations (REET AI & JARVIS AI)
    val activeAgent: AgentId = AgentId.REET,
    val agentProfilesConfigured: Boolean = false,
    val reetProfile: AgentProfileConfig = AgentProfileConfig(
        agentId = AgentId.REET,
        mode = AgentMode.PERSONAL_COMPANION,
    ),
    val jarvisProfile: AgentProfileConfig = AgentProfileConfig(
        agentId = AgentId.JARVIS,
        mode = AgentMode.SYSTEM_CONTROL,
        responseStyle = ResponseStyle.CONCISE,
        geminiVoiceName = "Charon",
        voiceSpeed = 1.04f,
        voicePitch = 0.97f,
    ),
    val reetActiveConversationId: Long? = null,
    val jarvisActiveConversationId: Long? = null,
)

// ---------------------------------------------------------------------------
// Long-term memory & cloud sync
// ---------------------------------------------------------------------------

data class MemoryItem(
    val id: Long = 0L,
    val docId: String,
    val fact: String,
    val category: String = "general",
    val keywords: String = "",
    val source: String = "auto",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false,
)

data class MemorySyncSummary(
    val pushed: Int = 0,
    val pulled: Int = 0,
    val providerLabel: String = "",
)

// ---------------------------------------------------------------------------
// Usage
// ---------------------------------------------------------------------------

data class AgentUsage(
    val requestsToday: Int = 0,
    val tokensInToday: Long = 0L,
    val tokensOutToday: Long = 0L,
) {
    val tokensToday: Long get() = tokensInToday + tokensOutToday
}

data class UsageSummary(
    val requestsToday: Int = 0,
    val tokensInToday: Long = 0L,
    val tokensOutToday: Long = 0L,
    val requestsTotal: Int = 0,
    val tokensInTotal: Long = 0L,
    val tokensOutTotal: Long = 0L,
    val byAgentToday: Map<AgentId, AgentUsage> = emptyMap(),
) {
    fun agentToday(agentId: AgentId): AgentUsage = byAgentToday[agentId] ?: AgentUsage()
}

/** Search grouping used by the sidebar. */
enum class DateBucket(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    PREVIOUS_7_DAYS("Previous 7 days"),
    PREVIOUS_30_DAYS("Previous 30 days"),
    OLDER("Older"),
}
