package com.reet.reetu2

import com.reet.reetu2.monitor.GuardianAiFinding
import com.reet.reetu2.monitor.GuardianAnalysisParser
import com.reet.reetu2.monitor.GuardianBug
import com.reet.reetu2.monitor.GuardianBugStatus
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianConfig
import com.reet.reetu2.monitor.GuardianEvent
import com.reet.reetu2.monitor.GuardianFilter
import com.reet.reetu2.monitor.GuardianPolicy
import com.reet.reetu2.monitor.GuardianReportFormatter
import com.reet.reetu2.monitor.GuardianSanitizer
import com.reet.reetu2.monitor.GuardianSeverity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianTests {

    private fun sampleEvent(
        id: Long = 1L,
        errorId: String = "ERR-20261229-120000-ABCD",
        timestamp: Long = 1_797_000_000_000L,
        severity: GuardianSeverity = GuardianSeverity.ERROR,
        component: GuardianComponent = GuardianComponent.PROVIDER,
        message: String = "AI reply failed: HTTP 429 quota exceeded",
        detail: String = "Tried free -> groq",
        exceptionType: String = "java.net.SocketTimeoutException",
        stackTrace: String = "at com.reet.reetu2.ai.ProviderChain.execute(ProviderChain.kt:42)",
        agent: String = "JARVIS AI",
        provider: String = "Groq",
        model: String = "llama-3.3-70b-versatile",
        voiceEngine: String = "Gemini Live",
        httpCode: Int? = 429,
        fingerprint: String = "abcd1234",
    ) = GuardianEvent(
        id = id,
        errorId = errorId,
        timestamp = timestamp,
        lastSeen = timestamp + 5_000L,
        severity = severity,
        component = component,
        message = message,
        detail = detail,
        exceptionType = exceptionType,
        stackTrace = stackTrace,
        appVersion = "2.0.90",
        androidVersion = "Android 14 (API 34)",
        deviceModel = "Test Phone",
        agent = agent,
        provider = provider,
        model = model,
        voiceEngine = voiceEngine,
        httpCode = httpCode,
        fingerprint = fingerprint,
        recentEvents = "Earlier warning",
        occurrences = 2,
    )

    private fun sampleBug(
        id: Long = 10L,
        errorId: String = "ERR-20261229-120000-ABCD",
        status: GuardianBugStatus = GuardianBugStatus.UNRESOLVED,
        fingerprint: String = "abcd1234",
    ) = GuardianBug(
        id = id,
        errorId = errorId,
        fingerprint = fingerprint,
        title = "Provider quota 429",
        timestamp = 1_797_000_000_000L,
        lastSeen = 1_797_000_005_000L,
        occurrences = 2,
        severity = GuardianSeverity.ERROR,
        component = GuardianComponent.PROVIDER,
        description = "AI reply failed: HTTP 429 quota exceeded",
        probableRootCause = "Daily provider quota exhausted",
        technicalExplanation = "The provider returned HTTP 429 so the chain failed over.",
        suggestedFix = "Wait for quota reset or add another free provider key.",
        fileOrClass = GuardianAnalysisParser.NOT_IDENTIFIABLE,
        confidence = 72,
        reproductionSteps = "1. Send a message\n2. Observe 429",
        status = status,
        modelLabel = "gemini-3.5-flash-lite",
        agent = "JARVIS AI",
        provider = "Groq",
        voiceEngine = "Gemini Live",
        exceptionType = "java.net.SocketTimeoutException",
        stackTrace = "at com.reet.reetu2.ai.ProviderChain.execute(ProviderChain.kt:42)",
        recentEvents = "Earlier warning",
    )

    @Test
    fun sanitizerRedactsSecretsAndPersonalData() {
        val raw = "Bearer abc.def.ghi failed for user@example.com with key AIzaSyVerySecretKey1234567890 " +
            "password=hunter2 api_key=sk-1234567890abcdefghijklmnop OTP: 123456 " +
            "\"token\":\"ghp_12345678901234567890\""
        val clean = GuardianSanitizer.sanitizeText(raw)
        assertFalse(clean.contains("abc.def.ghi"))
        assertFalse(clean.contains("user@example.com"))
        assertFalse(clean.contains("AIzaSyVerySecretKey1234567890"))
        assertFalse(clean.contains("hunter2"))
        assertFalse(clean.contains("sk-1234567890abcdefghijklmnop"))
        assertFalse(clean.contains("123456"))
        assertFalse(clean.contains("ghp_12345678901234567890"))
        assertTrue(clean.contains("[redacted]"))
    }

    @Test
    fun sanitizerTruncatesLongTextAndBuildsStableFingerprint() {
        val long = "error line sample ".repeat(60)
        val cut = GuardianSanitizer.sanitizeText(long, 200)
        assertTrue(cut.endsWith("[truncated]"))
        assertTrue(cut.length < 260)

        val fp1 = GuardianSanitizer.fingerprint(
            GuardianComponent.PROVIDER,
            "HTTP 500 request id 12345 at 2026-12-29",
            "java.io.IOException",
        )
        val fp2 = GuardianSanitizer.fingerprint(
            GuardianComponent.PROVIDER,
            "HTTP 500 request id 98765 at 2026-12-29",
            "java.io.IOException",
        )
        assertEquals(fp1, fp2)
        val fp3 = GuardianSanitizer.fingerprint(
            GuardianComponent.DATABASE,
            "HTTP 500 request id 12345 at 2026-12-29",
            "java.io.IOException",
        )
        assertNotEquals(fp1, fp3)
    }

    @Test
    fun sanitizerExtractsHttpCodesAndMapsVoiceComponent() {
        assertEquals(429, GuardianSanitizer.extractHttpCode("HTTP 429: Too Many Requests"))
        assertEquals(401, GuardianSanitizer.extractHttpCode("status=401 unauthorized"))
        assertEquals(503, GuardianSanitizer.extractHttpCode("server returned (503)"))
        assertNull(GuardianSanitizer.extractHttpCode("no status here"))
        assertNull(GuardianSanitizer.extractHttpCode("HTTP 200 ok"))
        assertEquals(
            GuardianComponent.JARVIS_VOICE,
            GuardianSanitizer.shortComponentLabel(GuardianComponent.VOICE_ENGINE, "JARVIS AI"),
        )
        assertEquals(
            GuardianComponent.REET_VOICE,
            GuardianSanitizer.shortComponentLabel(GuardianComponent.VOICE_ENGINE, "REET AI"),
        )
        assertTrue(GuardianSanitizer.isTimeoutMessage("Read timed out after 30s"))
        assertFalse(GuardianSanitizer.isTimeoutMessage("invalid api key"))
    }

    @Test
    fun dedupeTrackerSuppressesRepeatsInsideWindowOnly() {
        val tracker = GuardianPolicy.DedupeTracker(windowMs = 60_000L)
        val first = tracker.check("fp-a", 1_000L)
        assertTrue(first.emit)
        val second = tracker.check("fp-a", 11_000L)
        assertFalse(second.emit)
        assertEquals(1, second.suppressedBefore)
        val third = tracker.check("fp-b", 12_000L)
        assertTrue(third.emit)
        val afterWindow = tracker.check("fp-a", 62_000L)
        assertTrue(afterWindow.emit)
    }

    @Test
    fun policyClampsConfigAndBackoff() {
        val clamped = GuardianPolicy.clampConfig(
            GuardianConfig(
                monitorIntervalMs = 1L,
                analysisIntervalMs = 999_999_999L,
                maxStoredEvents = 1,
                retentionDays = 999,
            ),
        )
        assertEquals(GuardianPolicy.MIN_MONITOR_INTERVAL_MS, clamped.monitorIntervalMs)
        assertEquals(GuardianPolicy.MAX_ANALYSIS_INTERVAL_MS, clamped.analysisIntervalMs)
        assertEquals(100, clamped.maxStoredEvents)
        assertEquals(30, clamped.retentionDays)

        assertNull(GuardianPolicy.nextAnalysisAttemptAt(1_000L, GuardianPolicy.MAX_ANALYSIS_ATTEMPTS))
        val retry1 = GuardianPolicy.nextAnalysisAttemptAt(1_000L, 1)!!
        val retry2 = GuardianPolicy.nextAnalysisAttemptAt(1_000L, 2)!!
        assertEquals(1_000L + GuardianPolicy.ANALYSIS_RETRY_BASE_MS, retry1)
        assertEquals(1_000L + GuardianPolicy.ANALYSIS_RETRY_BASE_MS * 2, retry2)

        assertEquals("45s", GuardianPolicy.formatDuration(45_000L))
        assertEquals("2m 5s", GuardianPolicy.formatDuration(125_000L))
        assertEquals("1h 1m", GuardianPolicy.formatDuration(3_660_000L))
        assertEquals("512 KB", GuardianPolicy.formatBytes(512 * 1024L))
        assertEquals("1.5 MB", GuardianPolicy.formatBytes(1_572_864L))
        assertEquals("High", GuardianPolicy.confidenceLabel(80))
        assertEquals("Medium", GuardianPolicy.confidenceLabel(50))
        assertEquals("Low", GuardianPolicy.confidenceLabel(10))
        assertEquals("Unknown", GuardianPolicy.confidenceLabel(0))
    }

    @Test
    fun filtersWorkForEventsAndBugs() {
        val events = listOf(
            sampleEvent(id = 1, errorId = "E1", message = "Quota error"),
            sampleEvent(
                id = 2,
                errorId = "E2",
                severity = GuardianSeverity.INFO,
                component = GuardianComponent.NAVIGATION,
                message = "Screen: SETTINGS",
                agent = "REET AI",
                provider = "",
                model = "",
                httpCode = null,
                timestamp = 1_797_100_000_000L,
            ),
        )
        assertEquals(1, GuardianPolicy.filterEvents(events, GuardianFilter(query = "quota")).size)
        assertEquals(1, GuardianPolicy.filterEvents(events, GuardianFilter(severity = GuardianSeverity.INFO)).size)
        assertEquals(1, GuardianPolicy.filterEvents(events, GuardianFilter(component = GuardianComponent.PROVIDER)).size)
        assertEquals(1, GuardianPolicy.filterEvents(events, GuardianFilter(agent = "REET")).size)
        assertEquals(1, GuardianPolicy.filterEvents(events, GuardianFilter(provider = "groq")).size)
        assertEquals(
            1,
            GuardianPolicy.filterEvents(events, GuardianFilter(fromMs = 1_797_050_000_000L)).size,
        )

        val bugs = listOf(
            sampleBug(id = 1, errorId = "E1", status = GuardianBugStatus.UNRESOLVED),
            sampleBug(id = 2, errorId = "E2", status = GuardianBugStatus.FIXED, fingerprint = "ffff0000"),
        )
        assertEquals(1, GuardianPolicy.filterBugs(bugs, GuardianFilter(unresolvedOnly = true)).size)
        assertEquals(1, GuardianPolicy.filterBugs(bugs, GuardianFilter(status = GuardianBugStatus.FIXED)).size)
        assertEquals(2, GuardianPolicy.filterBugs(bugs, GuardianFilter(query = "quota")).size)
        assertEquals(1, GuardianPolicy.filterBugs(bugs, GuardianFilter(query = "E2")).size)
    }

    @Test
    fun parserAcceptsValidJsonAndNeverInventsSourceLocation() {
        val event = sampleEvent(
            stackTrace = "java.net.SocketTimeoutException: timed out\n" +
                "    at com.reet.reetu2.ai.ProviderChain.execute(ProviderChain.kt:42)",
        )
        val raw = """
            ```json
            {"bugs":[{
              "error_id":"${event.errorId}",
              "title":"Provider timed out",
              "probable_root_cause":"Network read timed out",
              "technical_explanation":"SocketTimeoutException propagated from ProviderChain.",
              "suggested_fix":"Increase timeout or retry on another free provider.",
              "file_or_class":"com.reet.reetu2.ai.ProviderChain",
              "confidence":87,
              "reproduction_steps":["Send a request","Wait for timeout"]
            }]}
            ```
        """.trimIndent()
        val parsed = GuardianAnalysisParser.parseResponse(raw, listOf(event))
        assertNull(parsed.parseError)
        val finding = parsed.findings[event.errorId]!!
        assertEquals("Provider timed out", finding.title)
        assertEquals(87, finding.confidence)
        assertTrue(finding.fileOrClass.contains("ProviderChain"))
        assertTrue(finding.reproductionSteps.startsWith("1. Send a request"))
        val bug = GuardianAnalysisParser.toBug(event, finding, "gemini-3.5-flash-lite", 1_797_000_100_000L)
        assertEquals(GuardianBugStatus.UNRESOLVED, bug.status)
        assertEquals(event.errorId, bug.errorId)

        val invented = GuardianAnalysisParser.validateFileOrClass(
            "com.reet.reetu2.fake.InventedClass.kt:123",
            event,
        )
        assertEquals(GuardianAnalysisParser.NOT_IDENTIFIABLE, invented)
        assertEquals(
            GuardianAnalysisParser.NOT_IDENTIFIABLE,
            GuardianAnalysisParser.validateFileOrClass("Unknown", event),
        )
    }

    @Test
    fun parserRejectsInvalidJsonAndClampsConfidence() {
        val event = sampleEvent()
        val bad = GuardianAnalysisParser.parseResponse("not json at all", listOf(event))
        assertTrue(bad.findings.isEmpty())
        assertTrue(!bad.parseError.isNullOrBlank())

        val partial = GuardianAnalysisParser.parseResponse(
            """{"bugs":[{"error_id":"${event.errorId}","title":"T","confidence":999}]}""",
            listOf(event),
        )
        assertEquals(100, partial.findings[event.errorId]!!.confidence)
        assertEquals(GuardianAnalysisParser.NOT_IDENTIFIABLE, partial.findings[event.errorId]!!.fileOrClass)
        assertEquals(GuardianBugStatus.UNRESOLVED, GuardianAnalysisParser.toBug(
            event,
            GuardianAiFinding(
                errorId = event.errorId,
                title = "T",
                probableRootCause = "R",
                technicalExplanation = "E",
                suggestedFix = "F",
                fileOrClass = GuardianAnalysisParser.NOT_IDENTIFIABLE,
                confidence = 100,
                reproductionSteps = "",
            ),
            "m",
            1L,
        ).status)
        assertTrue(GuardianAnalysisParser.buildUserPrompt(listOf(event)).contains("error_id: ${event.errorId}"))
        assertTrue(GuardianAnalysisParser.buildSystemPrompt().contains("Never invent source code locations"))
    }

    @Test
    fun mainThreadWatchdogIgnoresBackgroundFreezesAndUsesProbeLag() {
        // Only a visible, interactive, unlocked, non-idle foreground app can report an ANR.
        assertTrue(
            GuardianPolicy.shouldReportMainThreadStall(
                activityForeground = true,
                screenInteractive = true,
                deviceIdle = false,
                keyguardLocked = false,
            ),
        )
        assertFalse(
            GuardianPolicy.shouldReportMainThreadStall(
                activityForeground = false,
                screenInteractive = true,
                deviceIdle = false,
                keyguardLocked = false,
            ),
        )
        assertFalse(
            GuardianPolicy.shouldReportMainThreadStall(
                activityForeground = true,
                screenInteractive = false,
                deviceIdle = false,
                keyguardLocked = false,
            ),
        )
        assertFalse(
            GuardianPolicy.shouldReportMainThreadStall(
                activityForeground = true,
                screenInteractive = true,
                deviceIdle = true,
                keyguardLocked = false,
            ),
        )
        assertFalse(
            GuardianPolicy.shouldReportMainThreadStall(
                activityForeground = true,
                screenInteractive = true,
                deviceIdle = false,
                keyguardLocked = true,
            ),
        )

        assertEquals(0L, GuardianPolicy.mainThreadStallLagMs(1_000L, 2_000L))
        assertEquals(4_000L, GuardianPolicy.mainThreadStallLagMs(10_000L, 6_000L))
        assertFalse(GuardianPolicy.isMainThreadStall(GuardianPolicy.MAIN_THREAD_FREEZE_THRESHOLD_MS - 1L))
        assertTrue(GuardianPolicy.isMainThreadStall(GuardianPolicy.MAIN_THREAD_FREEZE_THRESHOLD_MS))
        assertFalse(GuardianPolicy.isSchedulerSuspendedGap(2_200L))
        assertTrue(GuardianPolicy.isSchedulerSuspendedGap(39_683L))
    }

    @Test
    fun reportFormatterIncludesRequiredSectionsAndValidJson() {
        val events = listOf(
            sampleEvent(),
            sampleEvent(
                id = 2,
                errorId = "ERR-INFO-0001",
                severity = GuardianSeverity.INFO,
                component = GuardianComponent.NAVIGATION,
                message = "Info noise line",
                detail = "",
                exceptionType = "",
                stackTrace = "",
                httpCode = null,
                fingerprint = "eeee9999",
            ),
        )
        val bugs = listOf(sampleBug())
        val all = GuardianReportFormatter.formatAllLogs(events, bugs, "2.0.90", "Android 14")
        assertTrue(all.startsWith("REET AI SYSTEM DIAGNOSTIC REPORT"))
        listOf(
            "ERROR ID:", "Timestamp:", "Component:", "Severity:", "Exception:", "Error Message:",
            "Stack Trace:", "Recent Events:", "Root Cause Analysis:", "Suggested Fix:",
            "Confidence:", "Status:", "Fix Verification Status: UNRESOLVED",
        ).forEach { field -> assertTrue("Missing $field", all.contains(field)) }
        assertTrue(all.contains("Info noise line"))

        val errorsOnly = GuardianReportFormatter.formatErrorsOnly(events, bugs, "2.0.90", "Android 14")
        assertTrue(errorsOnly.startsWith("REET AI SYSTEM DIAGNOSTIC REPORT"))
        assertTrue(errorsOnly.contains("AI reply failed: HTTP 429 quota exceeded"))
        assertFalse(errorsOnly.contains("Info noise line"))

        val unresolved = GuardianReportFormatter.formatUnresolvedBugs(bugs, "2.0.90", "Android 14")
        assertTrue(unresolved.contains("Provider quota 429"))
        val noUnresolved = GuardianReportFormatter.formatUnresolvedBugs(
            listOf(sampleBug(status = GuardianBugStatus.FIXED)),
            "2.0.90",
            "Android 14",
        )
        assertFalse(noUnresolved.contains("Provider quota 429"))

        val ai = GuardianReportFormatter.formatAiAnalysis(bugs, "2.0.90", "Android 14")
        assertTrue(ai.startsWith("REET AI SYSTEM DIAGNOSTIC REPORT"))
        assertTrue(ai.contains("Provider quota 429"))
        assertTrue(ai.contains("Root Cause Analysis: Daily provider quota exhausted"))

        val json = GuardianReportFormatter.formatJson(events, bugs, "2.0.90", "Android 14", 1_797_000_100_000L)
        val root = JSONObject(json)
        assertEquals("Reetu2.0", root.getString("app"))
        assertEquals(2, root.getJSONArray("events").length())
        assertEquals(1, root.getJSONArray("bugs").length())
        assertEquals(1, root.getJSONObject("summary").getInt("unresolved_bugs"))
        assertEquals(GuardianBugStatus.UNRESOLVED.name, root.getJSONArray("bugs").getJSONObject(0).getString("status"))
    }
}
