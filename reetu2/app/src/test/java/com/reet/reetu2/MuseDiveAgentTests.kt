package com.reet.reetu2

import com.reet.reetu2.agent.AutomationControlBus
import com.reet.reetu2.agent.AutomationPolicySnapshot
import com.reet.reetu2.agent.AutomationStatus
import com.reet.reetu2.agent.KeyMapEngine
import com.reet.reetu2.agent.MuseAppMatcher
import com.reet.reetu2.agent.MuseClock
import com.reet.reetu2.agent.MuseGlobalAction
import com.reet.reetu2.agent.MuseKeyAction
import com.reet.reetu2.agent.MuseLauncherApp
import com.reet.reetu2.agent.MusePhoneActions
import com.reet.reetu2.agent.MusePoint
import com.reet.reetu2.agent.MuseReadiness
import com.reet.reetu2.agent.MuseScreenArrange
import com.reet.reetu2.agent.MuseScreenItem
import com.reet.reetu2.agent.MuseScreenSnapshot
import com.reet.reetu2.agent.MuseScreenshotResult
import com.reet.reetu2.agent.MuseScrollPick
import com.reet.reetu2.agent.MuseSwipeGeometry
import com.reet.reetu2.agent.MuseTapKind
import com.reet.reetu2.agent.PilotPlanExecutor
import com.reet.reetu2.agent.PilotPlanParser
import com.reet.reetu2.agent.PlanRunReport
import com.reet.reetu2.agent.ScreenTextMatcher
import com.reet.reetu2.agent.SettleEngine
import com.reet.reetu2.agent.TextFieldState
import com.reet.reetu2.agent.TextInsertEngine
import com.reet.reetu2.agent.TextTypeMethod
import com.reet.reetu2.agent.TextTyperEngine
import com.reet.reetu2.ai.ActionGate
import com.reet.reetu2.ai.CallValidationResult
import com.reet.reetu2.ai.GateDecision
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.ai.ToolCatalog
import com.reet.reetu2.ai.ToolPermission
import com.reet.reetu2.phone.PhoneControlManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuseDiveAgentTests {

    private class FakeClock : MuseClock {
        var timeMs = 1_000L
        override fun nowMs(): Long = timeMs
        override suspend fun sleep(ms: Long) {
            timeMs += ms
        }
    }

    private class FakePhone(private val clock: FakeClock) : MusePhoneActions {
        var activePkg: String? = "com.reet.reetu2"
        var lastEvtMs: Long = 1_000L
        var snap: MuseScreenSnapshot = MuseScreenSnapshot(411.0, 914.0, emptyList(), packageName = "com.reet.reetu2")
        var focused: TextFieldState? = null
        val apps = mutableListOf(
            MuseLauncherApp("WhatsApp", "com.whatsapp"),
            MuseLauncherApp("YouTube", "com.google.android.youtube"),
            MuseLauncherApp("Settings", "com.android.settings"),
            MuseLauncherApp("Instagram", "com.instagram.android"),
        )
        val taps = mutableListOf<String>()
        var failSecondSetText = false

        override fun readiness() = MuseReadiness(
            accessibility = true,
            sdkInt = 35,
            screenshotSupported = true,
            imeAccess = true,
        )

        override fun lastEventMs(): Long = lastEvtMs
        override fun displaySizeDp(): MusePoint = MusePoint(411.0, 914.0)
        override fun activePackage(): String? = activePkg
        override fun visiblePackages(): Set<String> = setOfNotNull(activePkg)
        override suspend fun snapshot(): MuseScreenSnapshot = snap
        override suspend fun tap(xDp: Double, yDp: Double, kind: MuseTapKind, target: MuseScreenItem?): String {
            val label = target?.text ?: "${xDp.toInt()},${yDp.toInt()}"
            taps += label
            if (label == "Search") {
                snap = snap.copy(
                    items = listOf(
                        MuseScreenItem("Search box", 20.0, 80.0, 300.0, 120.0, editable = true, focused = true),
                        MuseScreenItem("Reet Result", 20.0, 160.0, 300.0, 210.0),
                    ),
                )
            }
            lastEvtMs = clock.nowMs()
            return "gesture"
        }

        override suspend fun swipe(fromXDp: Double, fromYDp: Double, toXDp: Double, toYDp: Double, durationMs: Long): Boolean {
            lastEvtMs = clock.nowMs()
            return true
        }

        override suspend fun global(action: MuseGlobalAction): Boolean {
            lastEvtMs = clock.nowMs()
            if (action == MuseGlobalAction.HOME) {
                activePkg = "com.google.android.apps.nexuslauncher"
                snap = snap.copy(packageName = activePkg)
            }
            return true
        }

        override suspend fun scroll(forward: Boolean): Boolean = false
        override suspend fun launcherApps(): List<MuseLauncherApp> = apps
        override suspend fun launch(app: MuseLauncherApp): Boolean {
            activePkg = app.packageName
            snap = snap.copy(packageName = app.packageName, items = listOf(MuseScreenItem("Search", 20.0, 80.0, 300.0, 120.0, editable = true)))
            lastEvtMs = clock.nowMs()
            return true
        }

        override fun homePackages(): Set<String> = setOf("com.google.android.apps.nexuslauncher")
        override suspend fun screenshot(maxSide: Int, quality: Double) = MuseScreenshotResult.Unavailable("test")
        override suspend fun focusedField(): TextFieldState? = focused
        override suspend fun reread(field: TextFieldState): TextFieldState? = focused
        override suspend fun setText(field: TextFieldState, value: String, caret: Int): Boolean {
            if (failSecondSetText) return false
            focused = field.copy(text = value, selectionStart = caret, selectionEnd = caret)
            return true
        }

        override suspend fun paste(field: TextFieldState, text: String, replaceAll: Boolean): Boolean {
            val base = if (replaceAll) "" else field.text
            focused = field.copy(text = base + text, selectionStart = (base + text).length, selectionEnd = (base + text).length)
            return true
        }

        override suspend fun imeCommit(field: TextFieldState, text: String, replaceAll: Boolean): Boolean {
            val base = if (replaceAll) "" else field.text
            focused = field.copy(text = base + text, selectionStart = (base + text).length, selectionEnd = (base + text).length)
            return true
        }

        override suspend fun enter(field: TextFieldState): String = "ime_enter_action"
        override suspend fun key(action: MuseKeyAction, field: TextFieldState?): String = "ime_key"
    }

    @Test
    fun museScreenArrangeOrdersRowsDeduplicatesAndMasksPasswords() {
        val raw = listOf(
            MuseScreenItem("Bottom", 10.0, 400.0, 100.0, 440.0),
            MuseScreenItem("OuterCopy", 5.0, 10.0, 200.0, 60.0),
            MuseScreenItem("OuterCopy", 20.0, 20.0, 150.0, 50.0),
            MuseScreenItem("Right", 210.0, 100.0, 310.0, 140.0),
            MuseScreenItem("Left", 10.0, 102.0, 90.0, 142.0),
            MuseScreenItem("secret123", 10.0, 200.0, 300.0, 240.0, password = true),
        )
        val arranged = MuseScreenArrange.arrange(raw, 411.0, 914.0)
        assertEquals(5, arranged.size)
        assertEquals("OuterCopy", arranged[0].text)
        assertTrue(arranged[0].width < 150.0)
        assertEquals("Left", arranged[1].text)
        assertEquals("Right", arranged[2].text)
        assertEquals(MuseScreenArrange.PASSWORD_TEXT, arranged[3].text)
        assertTrue(arranged[3].password)
        assertEquals("Bottom", arranged[4].text)

        assertEquals(listOf("Left"), ScreenTextMatcher.matches(arranged, "　ＬＥＦＴ ").map { it.text })
    }

    @Test
    fun settleEngineTextInsertKeyMapAndAppMatcherWorkAccurately() = runBlocking {
        val clock = FakeClock()
        val phone = FakePhone(clock)

        assertEquals(
            SettleEngine.Decision.SETTLED,
            SettleEngine.decision(actionMs = 100L, latestEventMs = 300L, nowMs = 560L),
        )
        assertEquals(
            SettleEngine.Decision.WAITING,
            SettleEngine.decision(actionMs = 100L, latestEventMs = 450L, nowMs = 560L),
        )

        // TextTyper verifies write + readback & protects filled passwords from set_text rewrite
        phone.focused = TextFieldState("abcd", 4, 4, password = true)
        val pwdRes = TextTyperEngine(phone, clock).type(
            start = phone.focused!!,
            text = "12",
            methods = listOf(TextTypeMethod.SET_TEXT),
            clear = false,
        )
        assertFalse(pwdRes.committed)
        assertTrue(pwdRes.maskedPassword)

        phone.focused = TextFieldState("hello", 5, 5, password = false)
        val typerRes = TextTyperEngine(phone, clock).type(
            start = phone.focused!!,
            text = " world",
            methods = listOf(TextTypeMethod.SET_TEXT),
            clear = false,
        )
        assertTrue(typerRes.committed)
        assertEquals("hello world", phone.focused!!.text)

        // KeyMap normalization
        assertEquals(MuseKeyAction.Enter, KeyMapEngine.resolve("RETURN"))
        assertTrue(KeyMapEngine.resolve("Ctrl + V") is MuseKeyAction.Edit)
        assertNull(KeyMapEngine.resolve("unknown_weird_key"))

        // AppMatcher + fuzzy top-5
        val found = MuseAppMatcher.match(phone.apps, "youtube")
        assertTrue(found is MuseAppMatcher.Result.Found && found.app.packageName == "com.google.android.youtube")
        val missing = MuseAppMatcher.match(phone.apps, "Youtubz")
        assertTrue(missing is MuseAppMatcher.Result.NotFound && "YouTube" in missing.closest)

        // ScrollPick skips horizontal-only carousels
        val idx = MuseScrollPick.vertical(
            listOf(
                MuseScrollPick.Candidate(area = 100_000, sideways = true, upDown = false),
                MuseScrollPick.Candidate(area = 60_000, sideways = false, upDown = true),
            ),
        )
        assertEquals(1, idx)

        // Swipe geometry sanity
        val swipeDir = MuseSwipeGeometry.direction("down", 400.0, 800.0)!!
        assertTrue(swipeDir.first.y > swipeDir.second.y)
    }

    @Test
    fun pilotPlanParserAndExecutorVerifyAndHonourPauseStop() = runBlocking {
        val clock = FakeClock()
        val phone = FakePhone(clock)
        val planText = """
            ADVPILOT 1
            OPEN WhatsApp|Instagram
            TAP Search
            SEE Reet Result
            END
        """.trimIndent()
        val plan = PilotPlanParser.parse(planText)
        assertEquals(3, plan.steps.size)

        val exec = PilotPlanExecutor(phone, clock)
        val report = exec.run(plan, deadlineMs = 50_000L)
        assertEquals(PlanRunReport.Outcome.VERIFIED, report.outcome)
        assertEquals(listOf("Search"), phone.taps)

        // Paused policy stops immediately before execution
        val pausedReport = PilotPlanExecutor(
            phone = phone,
            clock = clock,
            policy = { AutomationPolicySnapshot(paused = true) },
        ).run(plan, deadlineMs = 50_000L)
        assertEquals(PlanRunReport.Outcome.NOT_VERIFIED, pausedReport.outcome)
        assertEquals(PlanRunReport.Reason.POLICY, pausedReport.reason)
    }

    @Test
    fun unifiedAndroidControlSchemaAndSecurityGateMatchParity() {
        assertEquals(ToolCatalog.executableToolNames, PhoneControlManager.SUPPORTED_TOOLS)
        assertTrue("android_control" in ToolCatalog.executableToolNames)
        assertTrue("capture_screenshot" in ToolCatalog.executableToolNames)
        assertTrue("press_key" in ToolCatalog.executableToolNames)
        assertTrue("run_ui_plan" in ToolCatalog.executableToolNames)

        // Hidden without Accessibility
        val noA11y = ToolCatalog.llmAllowedTools(setOf(ToolPermission.NONE)).map { it.name }.toSet()
        assertFalse("android_control" in noA11y)
        assertFalse("capture_screenshot" in noA11y)

        // Parse MuseDive style schema: top-level action/target + parameters object
        val parsed = PhoneActionProtocol.extractActionTags(
            """Opening [[REET_ACTION: {"tool":"android_control","action":"tap","target":"Send","parameters":{"x":500,"y":800}}]]""",
        ).second.single()
        assertEquals("android_control", parsed.tool)
        assertEquals("tap", parsed.args["action"])
        assertEquals("Send", parsed.args["target"])
        assertEquals("500", parsed.args["x"])

        val valid = PhoneActionProtocol.validateAndSanitizeCall(parsed)
        assertTrue(valid is CallValidationResult.Valid)

        // Sensitive tap, blind xy tap, submit/enter typing, and enter key MUST ask confirmation
        assertTrue(ActionGate.evaluate(parsed) is GateDecision.RequireConfirmation)
        assertTrue(
            ActionGate.evaluate(
                PhoneActionCall("android_control", mapOf("action" to "tap", "x" to "200", "y" to "400")),
            ) is GateDecision.RequireConfirmation,
        )
        assertTrue(
            ActionGate.evaluate(
                PhoneActionCall("android_control", mapOf("action" to "type_text", "text" to "hi", "enter" to "true")),
            ) is GateDecision.RequireConfirmation,
        )
        assertTrue(
            ActionGate.evaluate(
                PhoneActionCall("press_key", mapOf("key" to "enter")),
            ) is GateDecision.RequireConfirmation,
        )

        // Normal type without enter & app launch are auto-allowed
        assertTrue(
            ActionGate.evaluate(
                PhoneActionCall("android_control", mapOf("action" to "type_text", "text" to "funny cats")),
            ) is GateDecision.Allow,
        )
        assertTrue(
            ActionGate.evaluate(
                PhoneActionCall("android_control", mapOf("action" to "launch_app", "target" to "YouTube")),
            ) is GateDecision.Allow,
        )

        // AutomationControlBus pause/resume/emergency stop transitions
        AutomationControlBus.resetForTests()
        assertEquals(AutomationStatus.READY, AutomationControlBus.state.value.status)
        AutomationControlBus.pause("testing")
        assertTrue(AutomationControlBus.isPaused())
        assertEquals(AutomationStatus.PAUSED, AutomationControlBus.state.value.status)
        AutomationControlBus.emergencyStop("test abort")
        assertEquals(1L, AutomationControlBus.state.value.emergencyStopCount)
        AutomationControlBus.resetForTests()
    }
}
