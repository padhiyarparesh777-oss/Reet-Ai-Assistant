package com.reet.assistant

import com.reet.assistant.data.CustomSkillItem
import com.reet.assistant.plugins.LocalSkillRouter
import com.reet.assistant.plugins.PluginRegistry
import com.reet.assistant.plugins.SafeMathEvaluator
import com.reet.assistant.plugins.ShizukuBridgePlugin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillPackTest {
    @Test
    fun evaluatesMathAndPercentSafely() {
        assertEquals("Result: 270", SafeMathEvaluator.formatResult("1500 ka 18%"))
        assertEquals("Result: 750", SafeMathEvaluator.formatResult("(2400 + 600) / 4"))
        assertEquals("Result: 27", SafeMathEvaluator.formatResult("sqrt(144) + 15"))
        assertNull(SafeMathEvaluator.formatResult("10 / 0"))
        assertNull(SafeMathEvaluator.formatResult("hello world"))
    }

    @Test
    fun validatesShizukuAllowlistedCommandsStrictly() {
        assertEquals("svc wifi disable", ShizukuBridgePlugin.buildAllowlistedShellCommand("wifi_off"))
        assertEquals("cmd uimode night yes", ShizukuBridgePlugin.buildAllowlistedShellCommand("dark_mode_on"))
        assertEquals(
            "am force-stop com.instagram.android",
            ShizukuBridgePlugin.buildAllowlistedShellCommand("force_stop", "com.instagram.android"),
        )
        assertNull(ShizukuBridgePlugin.buildAllowlistedShellCommand("force_stop", "com.bad; rm -rf /"))
        assertNull(ShizukuBridgePlugin.buildAllowlistedShellCommand("arbitrary_shell", "rm -rf /"))
    }

    @Test
    fun routesDailySkillsAndCustomTriggersCleanly() {
        val custom = listOf(
            CustomSkillItem(1L, "office jao", "open_app", "Maps", 0L),
            CustomSkillItem(2L, "motivation dose", "prompt", "Give me 2 lines of gym motivation", 0L),
        )
        val office = LocalSkillRouter.match("Office Jao", custom)
        assertEquals("open_app", office?.toolName)
        assertEquals("Maps", office?.args?.get("app_name"))

        val mot = LocalSkillRouter.match("motivation dose", custom)
        assertEquals("Give me 2 lines of gym motivation", mot?.customPromptOverride)

        assertEquals("open_app", LocalSkillRouter.match("Paytm kholo")?.toolName)
        assertEquals("Paytm", LocalSkillRouter.match("Paytm kholo")?.args?.get("app_name"))
        assertEquals("open_app", LocalSkillRouter.match("YouTube open karo")?.toolName)
        assertEquals("open_youtube_search", LocalSkillRouter.match("YouTube par Arijit Singh chalao")?.toolName)
        assertEquals("open_maps_navigation", LocalSkillRouter.match("maps me Surat station navigate karo")?.toolName)
        assertEquals("get_weather", LocalSkillRouter.match("Surat ka weather batao")?.toolName)
        assertEquals("Surat", LocalSkillRouter.match("Surat ka weather batao")?.args?.get("city"))
        assertEquals("convert_currency", LocalSkillRouter.match("100 USD to INR")?.toolName)
        assertEquals("define_word", LocalSkillRouter.match("define serendipity")?.toolName)
        assertEquals("wiki_summary", LocalSkillRouter.match("wiki Artificial Intelligence")?.toolName)
        assertEquals("control_media", LocalSkillRouter.match("gaana pause karo")?.toolName)
        assertEquals("70", LocalSkillRouter.match("volume 70% karo")?.args?.get("percent"))
        assertEquals("screen_scroll", LocalSkillRouter.match("scroll down")?.toolName)
        assertEquals("screen_read", LocalSkillRouter.match("screen padho")?.toolName)
        assertEquals("shizuku_system_action", LocalSkillRouter.match("wifi band karo")?.toolName)
        assertEquals("run_routine", LocalSkillRouter.match("study mode")?.toolName)
        assertEquals("complete_habit", LocalSkillRouter.match("workout habit done")?.toolName)

        assertNull(LocalSkillRouter.match("Python code likho weather check karne ka"))
        assertNull(LocalSkillRouter.match("How to build an Android Accessibility app in Kotlin?"))
    }

    @Test
    fun includesScreenAndUtilityToolsWhenEnabled() {
        val full = PluginRegistry.activeTools(
            enablePhone = true,
            enableInstagram = true,
            enableProductivity = true,
            enableScreenControl = true,
            enableUtilities = true,
        )
        assertNotNull(full.firstOrNull { it.name == "control_media" })
        assertNotNull(full.firstOrNull { it.name == "screen_read" })
        assertNotNull(full.firstOrNull { it.name == "shizuku_system_action" })
        assertNotNull(full.firstOrNull { it.name == "get_weather" })
        assertNotNull(full.firstOrNull { it.name == "run_routine" })
        assertTrue(full.size >= 30)
    }
}
