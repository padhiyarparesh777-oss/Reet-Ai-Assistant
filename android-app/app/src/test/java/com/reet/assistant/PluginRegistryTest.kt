package com.reet.assistant

import com.reet.assistant.plugins.PluginRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginRegistryTest {
    @Test
    fun filtersToolsByEnabledPlugins() {
        val phoneOnly = PluginRegistry.activeTools(enablePhone = true, enableInstagram = false)
        assertTrue(phoneOnly.all { it.category == "phone" })

        val igOnly = PluginRegistry.activeTools(enablePhone = false, enableInstagram = true)
        assertTrue(igOnly.all { it.category == "instagram" })

        val none = PluginRegistry.activeTools(enablePhone = false, enableInstagram = false)
        assertEquals(0, none.size)
    }

    @Test
    fun marksSensitiveWriteActionsForConfirmation() {
        assertTrue(PluginRegistry.findSpec("instagram_reply_comment")?.requiresConfirmation == true)
        assertTrue(PluginRegistry.findSpec("instagram_publish_image")?.requiresConfirmation == true)
        assertTrue(PluginRegistry.findSpec("open_dialer")?.requiresConfirmation == true)
        assertFalse(PluginRegistry.findSpec("toggle_flashlight")?.requiresConfirmation == true)
        assertFalse(PluginRegistry.findSpec("instagram_get_profile")?.requiresConfirmation == true)
    }
}
