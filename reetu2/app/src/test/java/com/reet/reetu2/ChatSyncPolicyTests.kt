package com.reet.reetu2

import com.reet.reetu2.data.ChatSyncBus
import com.reet.reetu2.data.ChatSyncPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSyncPolicyTests {

    @Test
    fun listRefreshAllowedOnlyWhenIdle() {
        assertTrue(ChatSyncPolicy.canAutoRefresh(isStreaming = false, requestInFlight = false))
        assertFalse(ChatSyncPolicy.canAutoRefresh(isStreaming = true, requestInFlight = false))
        assertFalse(ChatSyncPolicy.canAutoRefresh(isStreaming = false, requestInFlight = true))
        assertFalse(ChatSyncPolicy.canAutoRefresh(isStreaming = true, requestInFlight = true))
    }

    @Test
    fun synchronousRequestGuardBlocksStoreRefreshBeforeUiFlagsUpdate() {
        assertFalse(
            ChatSyncPolicy.canAutoRefresh(
                isStreaming = false,
                requestInFlight = false,
                localRequestInFlight = true,
            ),
        )
        assertFalse(
            ChatSyncPolicy.shouldApplyActiveConversation(
                targetConversationId = 7L,
                currentConversationId = 7L,
                isStreaming = false,
                requestInFlight = false,
                localRequestInFlight = true,
            ),
        )
        assertTrue(
            ChatSyncPolicy.shouldApplyActiveConversation(
                targetConversationId = 7L,
                currentConversationId = 7L,
                isStreaming = false,
                requestInFlight = false,
                localRequestInFlight = false,
            ),
        )
    }

    @Test
    fun activeMessagesApplyOnlyToSameOpenIdleConversation() {
        assertTrue(
            ChatSyncPolicy.shouldApplyActiveConversation(
                targetConversationId = 7L,
                currentConversationId = 7L,
                isStreaming = false,
                requestInFlight = false,
            ),
        )
        assertFalse(
            ChatSyncPolicy.shouldApplyActiveConversation(
                targetConversationId = 7L,
                currentConversationId = 8L,
                isStreaming = false,
                requestInFlight = false,
            ),
        )
        assertFalse(
            ChatSyncPolicy.shouldApplyActiveConversation(
                targetConversationId = 7L,
                currentConversationId = null,
                isStreaming = false,
                requestInFlight = false,
            ),
        )
        assertFalse(
            ChatSyncPolicy.shouldApplyActiveConversation(
                targetConversationId = 7L,
                currentConversationId = 7L,
                isStreaming = true,
                requestInFlight = false,
            ),
        )
        assertFalse(
            ChatSyncPolicy.shouldApplyActiveConversation(
                targetConversationId = 7L,
                currentConversationId = 7L,
                isStreaming = false,
                requestInFlight = true,
            ),
        )
    }

    @Test
    fun busAdvancesVersionForEveryStoreChange() {
        val before = ChatSyncBus.version.value
        ChatSyncBus.notifyChanged()
        ChatSyncBus.notifyChanged()
        assertEquals(before + 2L, ChatSyncBus.version.value)
    }
}
