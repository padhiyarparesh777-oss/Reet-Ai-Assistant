package com.reet.assistant

import com.reet.assistant.plugins.PluginRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginRegistryTest {
    @Test
    fun filtersToolsByEnabledPlugins() {
        val phoneOnly = PluginRegistry.activeTools(
            enablePhone = true,
            enableInstagram = false,
            enableWorkspace = false,
            includeAgentCollab = false,
        )
        assertTrue(phoneOnly.all { it.category == "phone" })
        assertNotNull(phoneOnly.firstOrNull { it.name == "find_contact" })
        assertNotNull(phoneOnly.firstOrNull { it.name == "get_device_status" })

        val igOnly = PluginRegistry.activeTools(
            enablePhone = false,
            enableInstagram = true,
            enableWorkspace = false,
            includeAgentCollab = false,
        )
        assertTrue(igOnly.all { it.category == "instagram" })

        val none = PluginRegistry.activeTools(
            enablePhone = false,
            enableInstagram = false,
            enableWorkspace = false,
            includeAgentCollab = false,
        )
        assertEquals(0, none.size)

        val productivityOnly = PluginRegistry.activeTools(
            enablePhone = false,
            enableInstagram = false,
            enableProductivity = true,
            enableWorkspace = false,
            includeAgentCollab = false,
        )
        assertTrue(productivityOnly.all { it.category == "productivity" })
        assertNotNull(productivityOnly.firstOrNull { it.name == "add_task_reminder" })
        assertNotNull(productivityOnly.firstOrNull { it.name == "log_expense" })
        assertNotNull(productivityOnly.firstOrNull { it.name == "get_expense_summary" })

        val withWorkspace = PluginRegistry.activeTools(enablePhone = false, enableInstagram = false)
        assertTrue(withWorkspace.any { it.category == "workspace" })
    }

    @Test
    fun marksSensitiveWriteActionsForConfirmation() {
        assertTrue(PluginRegistry.findSpec("instagram_reply_comment")?.requiresConfirmation == true)
        assertTrue(PluginRegistry.findSpec("instagram_publish_image")?.requiresConfirmation == true)
        assertTrue(PluginRegistry.findSpec("open_dialer")?.requiresConfirmation == true)
        assertTrue(PluginRegistry.findSpec("open_whatsapp_chat")?.requiresConfirmation == true)
        assertFalse(PluginRegistry.findSpec("toggle_flashlight")?.requiresConfirmation == true)
        assertFalse(PluginRegistry.findSpec("get_device_status")?.requiresConfirmation == true)
        assertFalse(PluginRegistry.findSpec("instagram_get_profile")?.requiresConfirmation == true)
    }
}
