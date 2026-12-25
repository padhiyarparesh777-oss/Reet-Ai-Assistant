package com.reet.reetu2

import com.reet.reetu2.ai.ActionGate
import com.reet.reetu2.ai.ChatEngine
import com.reet.reetu2.ai.ConfirmIntent
import com.reet.reetu2.ai.GateDecision
import com.reet.reetu2.ai.PendingConfirmation
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.RiskTier
import com.reet.reetu2.ai.ToolCatalog
import com.reet.reetu2.ai.ToolPermission
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.ReetuStyle
import com.reet.reetu2.phone.PhoneControlManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCatalogAndActionGateTests {

    @Test
    fun toolCatalogHasFullParityWithPhoneControlManager() {
        assertEquals(
            "ToolCatalog and PhoneControlManager.SUPPORTED_TOOLS must match exactly",
            ToolCatalog.executableToolNames,
            PhoneControlManager.SUPPORTED_TOOLS,
        )

        ToolCatalog.executableTools.forEach { spec ->
            assertTrue("Tool ${spec.name} missing title", spec.title.isNotBlank())
            assertTrue("Tool ${spec.name} missing description", spec.description.isNotBlank())
        }

        val allLlmTools = ToolCatalog.llmAllowedTools(grantedPermissions = null)
        assertTrue(allLlmTools.none { it.riskTier == RiskTier.T3_REFUSE })
        assertTrue(allLlmTools.none { it.name in setOf("read_password", "run_root", "adb_command", "bypass_security", "send_sms_silent") })

        val noA11yTools = ToolCatalog.llmAllowedTools(grantedPermissions = setOf(ToolPermission.NONE))
            .map { it.name }
            .toSet()
        assertFalse("tap_text must be hidden without Accessibility", "tap_text" in noA11yTools)
        assertFalse("read_screen must be hidden without Accessibility", "read_screen" in noA11yTools)
        assertTrue("device_status must remain available", "device_status" in noA11yTools)
        assertTrue("get_battery must remain available", "get_battery" in noA11yTools)
        assertTrue("open_settings must remain available", "open_settings" in noA11yTools)
    }

    @Test
    fun actionGateEnforcesRiskTiersSensitiveTapsUnknownToolsAndStrictConfirmations() {
        val now = 1_000_000L

        // T0 / T1 auto-allowed
        val t0 = ActionGate.evaluate(PhoneActionCall("device_status"), nowMs = now)
        assertTrue(t0 is GateDecision.Allow && t0.tier == RiskTier.T0_AUTO)

        val t1 = ActionGate.evaluate(PhoneActionCall("set_brightness", mapOf("percent" to "40")), nowMs = now)
        assertTrue(t1 is GateDecision.Allow && t1.tier == RiskTier.T1_AUTO_SAFE)

        val composeSms = ActionGate.evaluate(PhoneActionCall("compose_sms", mapOf("phone" to "9876543210", "message" to "hi")), nowMs = now)
        assertTrue(composeSms is GateDecision.Allow)

        val normalTap = ActionGate.evaluate(PhoneActionCall("tap_text", mapOf("text" to "Settings")), nowMs = now)
        assertTrue(normalTap is GateDecision.Allow)

        // T2 require confirmation (direct + sensitive UI targets)
        val callDecision = ActionGate.evaluate(PhoneActionCall("call_number", mapOf("name" to "Rahul")), nowMs = now)
        assertTrue(callDecision is GateDecision.RequireConfirmation)
        assertTrue((callDecision as GateDecision.RequireConfirmation).promptHinglish.contains("Rahul"))

        assertTrue(ActionGate.evaluate(PhoneActionCall("press_send"), nowMs = now) is GateDecision.RequireConfirmation)
        assertTrue(ActionGate.evaluate(PhoneActionCall("type_text", mapOf("text" to "hi", "submit" to "true")), nowMs = now) is GateDecision.RequireConfirmation)
        assertTrue(ActionGate.evaluate(PhoneActionCall("forget_fact", mapOf("all" to "true")), nowMs = now) is GateDecision.RequireConfirmation)

        val sensitiveTargets = listOf("Send", "submit", "Pay ₹500", "Transfer", "Delete chat", "Uninstall", "Force stop", "Confirm")
        sensitiveTargets.forEach { target ->
            assertTrue(
                "tap_text('$target') must require T2 confirmation",
                ActionGate.evaluate(PhoneActionCall("tap_text", mapOf("text" to target)), nowMs = now) is GateDecision.RequireConfirmation,
            )
            assertTrue(
                "tap_node('$target') must require T2 confirmation",
                ActionGate.evaluate(PhoneActionCall("tap_node", mapOf("index" to "3", "label" to target)), nowMs = now) is GateDecision.RequireConfirmation,
            )
        }

        // Unknown tools & T3 refused
        assertTrue(ActionGate.evaluate(PhoneActionCall("unknown_evil_tool"), nowMs = now) is GateDecision.Refuse)
        assertTrue(ActionGate.evaluate(PhoneActionCall("read_password"), nowMs = now) is GateDecision.Refuse)
        assertTrue(ActionGate.evaluate(PhoneActionCall("run_root"), nowMs = now) is GateDecision.Refuse)
        assertTrue(ActionGate.evaluate(PhoneActionCall("type_text", mapOf("text" to "1234", "is_password" to "true")), nowMs = now) is GateDecision.Refuse)
        assertTrue(ActionGate.evaluate(PhoneActionCall("remember_fact", mapOf("fact" to "My ATM pin is 4321")), nowMs = now) is GateDecision.Refuse)
        assertTrue(ActionGate.evaluate(PhoneActionCall("save_note", mapOf("title" to "Bank", "content" to "UPI pin 1234")), nowMs = now) is GateDecision.Refuse)
        assertTrue(ActionGate.evaluate(PhoneActionCall("save_note", mapOf("content" to "password for gmail is abc")), nowMs = now) is GateDecision.Refuse)

        // open_url allowlist vs unsafe schemes
        listOf(
            "javascript:alert(1)",
            "file:///etc/passwd",
            "content://media/external/images/media/1",
            "intent://scan/#Intent;end",
            "//evil.com/phish",
            "/data/local/tmp/x",
            "C:\\Windows\\System32",
        ).forEach { unsafe ->
            assertTrue(
                "open_url('$unsafe') must be refused",
                ActionGate.evaluate(PhoneActionCall("open_url", mapOf("url" to unsafe)), nowMs = now) is GateDecision.Refuse,
            )
        }
        assertTrue(ActionGate.evaluate(PhoneActionCall("open_url", mapOf("url" to "https://example.com")), nowMs = now) is GateDecision.Allow)
        assertTrue(ActionGate.evaluate(PhoneActionCall("open_url", mapOf("query" to "weather in Delhi")), nowMs = now) is GateDecision.Allow)

        // Strict confirmation intent classification
        assertEquals(ConfirmIntent.APPROVE, ActionGate.classifyConfirmation("haan kar do"))
        assertEquals(ConfirmIntent.APPROVE, ActionGate.classifyConfirmation("Yes"))
        assertEquals(ConfirmIntent.APPROVE, ActionGate.classifyConfirmation("yes please do it"))
        assertEquals(ConfirmIntent.APPROVE, ActionGate.classifyConfirmation("हाँ"))
        assertEquals(ConfirmIntent.REJECT, ActionGate.classifyConfirmation("nahi"))
        assertEquals(ConfirmIntent.REJECT, ActionGate.classifyConfirmation("cancel"))
        assertEquals(ConfirmIntent.REJECT, ActionGate.classifyConfirmation("ruko"))
        assertEquals(ConfirmIntent.REJECT, ActionGate.classifyConfirmation("नहीं"))
        assertEquals(ConfirmIntent.REJECT, ActionGate.classifyConfirmation("yes, don't"))
        assertEquals(ConfirmIntent.REJECT, ActionGate.classifyConfirmation("yes, don’t"))
        assertEquals(ConfirmIntent.REJECT, ActionGate.classifyConfirmation("ok rehne do"))
        assertEquals(ConfirmIntent.UNRELATED, ActionGate.classifyConfirmation("brightness 50 karo"))
        assertEquals(ConfirmIntent.UNRELATED, ActionGate.classifyConfirmation("haan ab battery batao"))
        assertEquals(ConfirmIntent.UNRELATED, ActionGate.classifyConfirmation("ok brightness 40% karo"))
        assertEquals(ConfirmIntent.UNRELATED, ActionGate.classifyConfirmation("no battery batao"))

        // Expiry check
        val pending = PendingConfirmation(
            call = PhoneActionCall("call_number", mapOf("name" to "Rahul")),
            promptHinglish = "Rahul ko call karun?",
            detail = "Direct phone call: Rahul",
            createdAtMs = now,
            expiresAtMs = now + 8_000L,
        )
        assertFalse(ActionGate.isExpired(pending, now + 5_000L))
        assertTrue(ActionGate.isExpired(pending, now + 8_001L))
    }

    @Test
    fun systemPromptUsesReetuPersonaWithZeroRomanceAndDynamicCatalog() {
        val memories = (1..30).map { i ->
            MemoryItem(id = i.toLong(), docId = "doc_$i", fact = "User routine item $i", category = "routine", keywords = "routine $i")
        }
        val warmPrompt = ChatEngine.buildSystemPrompt(
            settings = AppSettings(reetuStyle = ReetuStyle.WARM, phoneControlEnabled = true, allowAiPhoneActions = true),
            memories = memories,
            query = "routine",
            phonePermissionsSummary = "Accessibility=OFF, WriteSettings=ON",
        )
        assertFalse("Prompt must never mention girlfriend", warmPrompt.contains("girlfriend", ignoreCase = true))
        assertFalse("Prompt must never mention Bhartiben", warmPrompt.contains("Bhartiben", ignoreCase = true))
        assertFalse("Prompt must never mention Reetly", warmPrompt.contains("Reetly", ignoreCase = true))
        assertTrue(warmPrompt.contains("Hinglish-first"))
        assertTrue(warmPrompt.contains("25 words"))
        assertTrue(warmPrompt.contains("set_auto_rotate"))
        assertTrue(warmPrompt.contains("quick_toggle"))
        assertFalse("Accessibility OFF should filter tap_text from prompt", warmPrompt.contains("- tap_text "))
        assertFalse("T3 tools must never appear in prompt", warmPrompt.contains("read_password"))

        val memoryLines = warmPrompt.lines().count { it.startsWith("- [routine] User routine item") }
        assertEquals(24, memoryLines)

        val jarvisPrompt = ChatEngine.buildSystemPrompt(
            settings = AppSettings(reetuStyle = ReetuStyle.JARVIS, phoneControlEnabled = false),
        )
        assertTrue(jarvisPrompt.contains("Jarvis mode"))
        assertFalse(jarvisPrompt.contains("Phone Control Tool Bridge"))
    }
}
