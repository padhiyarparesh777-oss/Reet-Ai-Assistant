package com.reet.reetu2.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-local signal that chat rows in SQLite changed.
 *
 * The foreground Activity ViewModel and the background floating-orb service each
 * own a separate [com.reet.reetu2.vm.ChatViewModel] over the same database.
 * Emitting here lets an already-open Chat tab refresh from storage when a
 * background voice turn (or another screen) writes a conversation or message.
 */
object ChatSyncBus {
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    fun notifyChanged() {
        _version.update { it + 1L }
    }
}

/** Pure guards deciding whether a store refresh may touch live Chat UI state. */
object ChatSyncPolicy {
    /**
     * List refresh is safe only while this ViewModel is not running a turn.
     * [localRequestInFlight] also covers the synchronous request-guard window
     * before the coroutine body updates `requestInFlight` in UI state.
     */
    fun canAutoRefresh(
        isStreaming: Boolean,
        requestInFlight: Boolean,
        localRequestInFlight: Boolean = false,
    ): Boolean = !isStreaming && !requestInFlight && !localRequestInFlight

    /**
     * Messages loaded from storage are applied only if the same conversation is
     * still open and the user is not mid-stream (so a local placeholder/token
     * stream is never overwritten by stale database rows).
     */
    fun shouldApplyActiveConversation(
        targetConversationId: Long,
        currentConversationId: Long?,
        isStreaming: Boolean,
        requestInFlight: Boolean,
        localRequestInFlight: Boolean = false,
    ): Boolean = canAutoRefresh(isStreaming, requestInFlight, localRequestInFlight) &&
        currentConversationId == targetConversationId
}
