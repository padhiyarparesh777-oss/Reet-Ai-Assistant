package com.reet.reetu2.ui.hud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-local live caption state shared by the voice HUD, the floating overlay
 * service and [com.reet.reetu2.vm.ChatViewModel].
 *
 * The HUD renders it as a transient bottom caption card while visible, and the
 * overlay service renders the same state as a non-touchable caption card whenever
 * the HUD is not on screen (other apps or other Reetu screens).
 */
data class OrbCaptionState(
    val utterance: String = "",
    val reply: String = "",
    val status: String = "",
    val utteranceFinal: Boolean = false,
    val streaming: Boolean = false,
    val isCheckin: Boolean = false,
    val updatedAtMs: Long = 0L,
    val seq: Int = 0,
) {
    val isEmpty: Boolean
        get() = utterance.isBlank() && reply.isBlank() && status.isBlank()
}

object OrbCaptionBus {
    private const val MAX_UTTERANCE_CHARS = 360
    private const val MAX_REPLY_CHARS = 900
    private const val MAX_STATUS_CHARS = 140

    private val _state = MutableStateFlow(OrbCaptionState())
    val state: StateFlow<OrbCaptionState> = _state.asStateFlow()

    private fun clean(raw: String, maxChars: Int): String =
        raw.trim().replace(REGEX_WHITESPACE, " ").take(maxChars)

    /** Live speech-recognition text (partial or final). Starts a fresh caption turn when needed. */
    fun publishUtterance(
        text: String,
        final: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val cleanText = clean(text, MAX_UTTERANCE_CHARS)
        if (cleanText.isEmpty()) return
        _state.update { current ->
            val startsNewTurn = current.isCheckin ||
                current.utteranceFinal ||
                (current.reply.isNotBlank() && !current.streaming)
            val nextUtterance = cleanText
            if (!startsNewTurn && nextUtterance == current.utterance && final == current.utteranceFinal) {
                current
            } else {
                current.copy(
                    utterance = nextUtterance,
                    utteranceFinal = final,
                    reply = if (startsNewTurn) "" else current.reply,
                    status = if (startsNewTurn) "" else current.status,
                    streaming = if (startsNewTurn) false else current.streaming,
                    isCheckin = false,
                    updatedAtMs = nowMs,
                    seq = current.seq + 1,
                )
            }
        }
    }

    /** A finalized voice command was dispatched to the assistant. */
    fun beginTurn(
        utterance: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val cleanText = clean(utterance, MAX_UTTERANCE_CHARS)
        _state.update { current ->
            current.copy(
                utterance = cleanText.ifBlank { current.utterance },
                utteranceFinal = true,
                reply = "",
                status = "Soch rahi hoon…",
                streaming = false,
                isCheckin = false,
                updatedAtMs = nowMs,
                seq = current.seq + 1,
            )
        }
    }

    /**
     * Progress hint such as an active phone action or "Ruk gaya.".
     *
     * A status update interrupts any in-flight streaming/partial state: clearing
     * [OrbCaptionState.streaming] and finalizing the utterance stops an aborted turn
     * from pinning the caption forever through [OrbCaptionPolicy.keepsAlive].
     */
    fun publishStatus(
        status: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val cleanText = clean(status, MAX_STATUS_CHARS)
        _state.update { current ->
            val changed = cleanText.isNotEmpty() || current.status.isNotEmpty() || current.streaming
            if (!changed) {
                current
            } else {
                current.copy(
                    status = cleanText,
                    streaming = false,
                    utteranceFinal = true,
                    updatedAtMs = nowMs,
                    seq = current.seq + 1,
                )
            }
        }
    }

    /**
     * Marks an aborted/errored partial utterance as final so a stale listening
     * caption can expire normally instead of being kept alive by a re-armed mic.
     */
    fun finalizeUtterance(nowMs: Long = System.currentTimeMillis()) {
        _state.update { current ->
            if (current.utterance.isBlank() || current.utteranceFinal) {
                current
            } else {
                current.copy(
                    utteranceFinal = true,
                    updatedAtMs = nowMs,
                    seq = current.seq + 1,
                )
            }
        }
    }

    /** Streaming or final assistant reply. */
    fun publishReply(
        reply: String,
        streaming: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val cleanText = clean(reply, MAX_REPLY_CHARS)
        if (cleanText.isEmpty() && streaming) return
        if (cleanText.isEmpty()) return
        _state.update { current ->
            current.copy(
                reply = cleanText,
                status = "",
                streaming = streaming,
                isCheckin = false,
                updatedAtMs = nowMs,
                seq = current.seq + 1,
            )
        }
    }

    /** Proactive check-in bubble shown on the overlay. */
    fun publishCheckin(
        message: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val cleanText = clean(message, MAX_REPLY_CHARS)
        if (cleanText.isEmpty()) return
        _state.update { current ->
            current.copy(
                utterance = "",
                reply = cleanText,
                status = "",
                utteranceFinal = true,
                streaming = false,
                isCheckin = true,
                updatedAtMs = nowMs,
                seq = current.seq + 1,
            )
        }
    }

    fun clear() {
        _state.update { current ->
            if (current.isEmpty) current else OrbCaptionState(seq = current.seq + 1)
        }
    }

    private val REGEX_WHITESPACE = Regex("""\s+""")
}
