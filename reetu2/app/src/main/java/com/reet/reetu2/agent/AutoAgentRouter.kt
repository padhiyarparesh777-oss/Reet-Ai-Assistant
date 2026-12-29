package com.reet.reetu2.agent

import com.reet.reetu2.core.AgentId
import java.util.Locale

/**
 * Pure-Kotlin task-aware Auto-Agent router for REET AI <-> JARVIS AI.
 *
 * When Auto-Agent switching is enabled (and no explicit wake word pinned the turn),
 * technical/system/phone-control requests seamlessly activate [AgentId.JARVIS], while
 * warm personal/companion/emotional/casual conversations activate [AgentId.REET].
 * Ambiguous inputs preserve the currently active agent to prevent visual jitter.
 */
object AutoAgentRouter {

    private val TACTICAL_JARVIS_MARKERS = listOf(
        "open ", "kholo", "chalu karo", "band karo", "bandh karo",
        "wifi", "wi-fi", "bluetooth", "hotspot", "flashlight", "torch",
        "battery", "ram", "cpu", "storage", "network", "speed", "uptime", "system status",
        "call ", "phone lagao", "dial ", "whatsapp", "sms", "message ", "bhej", "send ",
        "maps", "navigate", "route", "location", "instagram", "youtube", "chrome", "camera",
        "volume", "brightness", "dnd", "silent", "alarm", "timer", "reminder", "calendar",
        "screenshot", "screen read", "screen dekho", "tap ", "scroll", "swipe", "click ",
        "settings", "terminal", "code", "debug", "analyze", "research", "status check",
        "gmail", "email", "notification", "type ", "likh",
    )

    private val COMPANION_REET_MARKERS = listOf(
        "kaise ho", "kaisi ho", "kya haal", "good morning", "good night", "good afternoon",
        "love you", "miss you", "i like you", "dil ", "mood", "bored", "akela", "akeli",
        "sad", "happy", "stress", "tired", "story", "kahani", "shayari", "joke", "hasao",
        "gaana", "song", "sing", "pyar", "pyaar", "bestie", "dost", "friend", "jaanu",
        "baby", "sweet", "cute", "apne baare", "kaun ho", "how are you", "who are you",
        "talk to me", "baat karo", "gup shup", "dinner", "khana", "neend", "miss",
        "yaad rakhna", "remember my", "birthday", "favorite",
    )

    fun decideAgent(
        userText: String,
        currentAgent: AgentId,
        explicitWakeAgent: AgentId? = null,
        autoSwitchEnabled: Boolean = true,
    ): AgentId {
        if (explicitWakeAgent != null) return explicitWakeAgent
        if (!autoSwitchEnabled) return currentAgent
        val norm = userText.trim().lowercase(Locale.ROOT)
        if (norm.isEmpty()) return currentAgent

        val jarvisScore = TACTICAL_JARVIS_MARKERS.count { norm.contains(it) }
        val reetScore = COMPANION_REET_MARKERS.count { norm.contains(it) }

        return when {
            jarvisScore > reetScore -> AgentId.JARVIS
            reetScore > jarvisScore -> AgentId.REET
            else -> currentAgent
        }
    }
}
