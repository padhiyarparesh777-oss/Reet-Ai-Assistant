package com.reet.reetu2

import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.DashboardOrientation
import com.reet.reetu2.core.HudDashboardMode
import com.reet.reetu2.email.EmailItemSource
import com.reet.reetu2.email.GmailApiParser
import com.reet.reetu2.email.GmailImapClient
import com.reet.reetu2.email.GmailRepository
import com.reet.reetu2.notifications.LiveNotificationItem
import com.reet.reetu2.notifications.NotificationCategory
import com.reet.reetu2.notifications.NotificationFeedMapper
import com.reet.reetu2.notifications.NotificationFeedState
import com.reet.reetu2.telemetry.TelemetryFormatters
import com.reet.reetu2.ui.hud.CoreReactionModel
import com.reet.reetu2.ui.hud.JarvisCoreGeometryFactory
import com.reet.reetu2.ui.hud.OrbState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class JarvisDashboardAndTelemetryTests {

    @Test
    fun dashboardSettingsDefaultToJarvisDashboardAndPreserveCompanionFields() {
        val defaults = AppSettings()
        assertEquals(HudDashboardMode.JARVIS_DASHBOARD, defaults.hudDashboardMode)
        assertEquals(DashboardOrientation.AUTO, defaults.dashboardOrientation)
        assertTrue(defaults.notificationFeedEnabled)
        assertTrue(defaults.notificationPreviewVisible)
        assertFalse(defaults.ecoTelemetryMode)
        assertEquals("", defaults.gmailConnectedEmail)
    }

    @Test
    fun telemetryFormattersProduceHonestValuesAndHandleMissingInputs() {
        assertEquals("Samsung Galaxy S24", TelemetryFormatters.formatDeviceModel("samsung", "Galaxy S24"))
        assertEquals("Realme RMX5120", TelemetryFormatters.formatDeviceModel("realme", "RMX5120"))
        assertEquals("Pixel 9", TelemetryFormatters.formatDeviceModel("Google", "Pixel 9").removePrefix("Google "))

        assertEquals("N/A", TelemetryFormatters.formatBytesGb(null))
        assertEquals("N/A", TelemetryFormatters.formatBytesGb(-1L))
        assertEquals("1.00 GB", TelemetryFormatters.formatBytesGb(1024L * 1024L * 1024L))
        assertEquals("256 GB", TelemetryFormatters.formatBytesGb(256L * 1024L * 1024L * 1024L))

        assertEquals("Unsupported", TelemetryFormatters.formatSpeed(null, supported = true))
        assertEquals("Unsupported", TelemetryFormatters.formatSpeed(1000L, supported = false))
        assertEquals("0.0 Mbps", TelemetryFormatters.formatSpeed(0L, supported = true))
        assertEquals("8.0 Mbps", TelemetryFormatters.formatSpeed(1_000_000L, supported = true))
        assertEquals("800 Kbps", TelemetryFormatters.formatSpeed(100_000L, supported = true))

        assertEquals("3d 07h 42m 18s", TelemetryFormatters.formatUptime(((3L * 24 + 7) * 3600 + 42 * 60 + 18) * 1000L))
        assertEquals("~24 min", TelemetryFormatters.formatChargeEta(24 * 60_000L))
        assertNull(TelemetryFormatters.formatChargeEta(-1L))

        assertEquals("Excellent", TelemetryFormatters.signalQualityLabel(-58))
        assertEquals("Good", TelemetryFormatters.signalQualityLabel(-67))
        assertEquals("Fair", TelemetryFormatters.signalQualityLabel(-80))
        assertEquals("Weak", TelemetryFormatters.signalQualityLabel(-96))
        assertEquals("N/A", TelemetryFormatters.signalQualityLabel(null))
        assertEquals(4, TelemetryFormatters.signalBarsFromDbm(-67))
        assertNull(TelemetryFormatters.signalBarsFromDbm(null))
    }

    @Test
    fun telemetryParsersComputeRealMemInfoProcStatAndCpuFreqLoad() {
        val memSample = """
            MemTotal:        8000000 kB
            MemFree:          500000 kB
            MemAvailable:    2000000 kB
            Cached:          1500000 kB
        """.trimIndent()
        val parsedMem = TelemetryFormatters.parseProcMemInfo(memSample)
        assertNotNull(parsedMem)
        assertEquals(8000000L * 1024L, parsedMem!!.totalBytes)
        assertEquals(2000000L * 1024L, parsedMem.availBytes)
        assertEquals(500000L * 1024L, parsedMem.freeBytes)
        assertEquals(1500000L * 1024L, parsedMem.cachedBytes)
        assertNull(TelemetryFormatters.parseProcMemInfo(""))

        val prevCpu = "cpu  100 10 40 850 0 0 0 0 0 0"
        val curCpu = "cpu  140 10 60 890 0 0 0 0 0 0"
        // Delta total = 100, busy = 40+20 = 60 -> 60%
        assertEquals(60, TelemetryFormatters.parseProcStatCpu(prevCpu, curCpu))
        assertNull(TelemetryFormatters.parseProcStatCpu(prevCpu, prevCpu))
        assertNull(TelemetryFormatters.parseProcStatCpu(null, curCpu))

        val (avgLoad, perCore) = TelemetryFormatters.computeClockLoad(
            listOf(
                1_000_000L to 2_000_000L, // 50%
                2_500_000L to 2_500_000L, // 100%
            ),
        )
        assertEquals(75, avgLoad)
        assertEquals(listOf(50, 100), perCore)
    }

    @Test
    fun notificationFeedMapperCategorizesAppsFiltersNoiseAndRedactsSensitiveTitles() {
        assertEquals(NotificationCategory.GMAIL, NotificationFeedMapper.categorize("com.google.android.gm"))
        assertEquals(NotificationCategory.WHATSAPP, NotificationFeedMapper.categorize("com.whatsapp"))
        assertEquals(NotificationCategory.WHATSAPP, NotificationFeedMapper.categorize("com.whatsapp.w4b"))
        assertEquals(NotificationCategory.INSTAGRAM, NotificationFeedMapper.categorize("com.instagram.android"))
        assertEquals(NotificationCategory.TELEGRAM, NotificationFeedMapper.categorize("org.telegram.messenger"))
        assertEquals(NotificationCategory.OTHER, NotificationFeedMapper.categorize("com.example.bank"))

        assertTrue(
            NotificationFeedMapper.shouldIgnore(
                packageName = "com.reet.reetu2",
                selfPackageName = "com.reet.reetu2",
                isOngoing = false,
                isGroupSummary = false,
                title = "Reetu listening",
                hasContentIntent = true,
            ),
        )
        assertTrue(
            NotificationFeedMapper.shouldIgnore(
                packageName = "com.whatsapp",
                selfPackageName = "com.reet.reetu2",
                isOngoing = false,
                isGroupSummary = true,
                title = "WhatsApp",
                hasContentIntent = true,
            ),
        )
        assertTrue(
            NotificationFeedMapper.shouldIgnore(
                packageName = "com.spotify.music",
                selfPackageName = "com.reet.reetu2",
                isOngoing = true,
                isGroupSummary = false,
                title = "Now playing",
                hasContentIntent = true,
            ),
        )
        assertTrue(
            NotificationFeedMapper.shouldIgnore(
                packageName = "com.whatsapp",
                selfPackageName = "com.reet.reetu2",
                isOngoing = false,
                isGroupSummary = false,
                title = "Aarav",
                hasContentIntent = false,
            ),
        )
        assertFalse(
            NotificationFeedMapper.shouldIgnore(
                packageName = "com.whatsapp",
                selfPackageName = "com.reet.reetu2",
                isOngoing = false,
                isGroupSummary = false,
                title = "Aarav",
                hasContentIntent = true,
            ),
        )

        // Sensitive OTP/password headings are redacted before display or storage.
        assertEquals("Sensitive alert", NotificationFeedMapper.sanitizeTitle("Your OTP is 123456"))
        assertEquals("Sensitive alert", NotificationFeedMapper.sanitizeTitle("Password reset requested"))
        assertEquals("Sensitive alert", NotificationFeedMapper.sanitizeTitle("Bank verification code"))
        assertEquals("Aarav", NotificationFeedMapper.sanitizeTitle("  Aarav \n "))
        assertEquals("", NotificationFeedMapper.sanitizeTitle(null))
        assertEquals(
            NotificationFeedMapper.MAX_TITLE_LENGTH,
            NotificationFeedMapper.sanitizeTitle("A".repeat(150)).length,
        )
    }

    @Test
    fun gmailApiParserReadsMetadataWithoutExposingBodiesAndMergesLiveNotifications() {
        assertEquals(
            "reet@example.com",
            GmailApiParser.parseUserInfoEmail("""{"sub":"123","email":"reet@example.com","verified_email":true}"""),
        )
        assertEquals(12, GmailApiParser.parseLabelUnreadCount("""{"id":"INBOX","messagesUnread":12}"""))
        assertEquals(listOf("m1", "m2"), GmailApiParser.parseMessageIds("""{"messages":[{"id":"m1"},{"id":"m2"}]}"""))

        val msgJson = """
            {
              "id": "msg_101",
              "threadId": "thr_202",
              "internalDate": "1798389000000",
              "labelIds": ["INBOX", "UNREAD"],
              "payload": {
                "headers": [
                  {"name": "From", "value": "\"Aarav Patel\" <aarav@example.com>"},
                  {"name": "Subject", "value": "Project Review Tonight"},
                  {"name": "Date", "value": "Sun, 27 Dec 2026 16:00:00 +0530"}
                ]
              }
            }
        """.trimIndent()
        val parsed = GmailApiParser.parseMessageMetadata(msgJson)
        assertNotNull(parsed)
        assertEquals("Aarav Patel", parsed!!.sender)
        assertEquals("Project Review Tonight", parsed.subject)
        assertEquals("thr_202", parsed.threadId)
        assertTrue(parsed.isUnread)
        assertEquals(EmailItemSource.OAUTH_API, parsed.source)

        // Notification-sourced rows only carry sender/title; body/subject are never read.
        val notifFeed = NotificationFeedState(
            listenerConnected = true,
            items = listOf(
                LiveNotificationItem(
                    key = "k1",
                    packageName = "com.google.android.gm",
                    category = NotificationCategory.GMAIL,
                    appName = "Gmail",
                    title = "Google Security",
                    postTimeMs = 1798389900000L,
                ),
            ),
        )
        val mergedVisible = GmailApiParser.mergeEmails(listOf(parsed), notifFeed, showPreviews = true)
        assertEquals(2, mergedVisible.size)
        assertEquals("New Gmail notification", mergedVisible.first().subject)
        assertEquals("Google Security", mergedVisible.first().sender)

        val mergedHidden = GmailApiParser.mergeEmails(emptyList(), notifFeed, showPreviews = false)
        assertEquals("New Gmail notification (hidden)", mergedHidden.first().subject)

        // Web Client ID validation & in-app override resolution.
        assertFalse(GmailRepository.isOAuthConfigured(""))
        assertFalse(GmailRepository.isOAuthConfigured("not-a-client-id"))
        assertTrue(GmailRepository.isOAuthConfigured("1234567890-abc.apps.googleusercontent.com"))
        assertEquals(
            "123-custom.apps.googleusercontent.com",
            GmailRepository.effectiveGoogleWebClientId("", " 123-custom.apps.googleusercontent.com "),
        )
        assertEquals(
            "456-build.apps.googleusercontent.com",
            GmailRepository.effectiveGoogleWebClientId("456-build.apps.googleusercontent.com", "invalid"),
        )
        assertEquals("", GmailRepository.effectiveGoogleWebClientId("", ""))
        assertEquals(
            "DA:39:A3:EE:5E:6B:4B:0D:32:55:BF:EF:95:60:18:90:AF:D8:07:09",
            GmailRepository.formatCertSha1(ByteArray(0)),
        )
        assertTrue(GmailRepository.state.value.statusError == null)
    }

    @Test
    fun gmailImapMetadataPathParsesHeadersUnreadAndAppPasswordValidation() {
        // App Password input accepts spaces as shown by Google, then requires exactly 16 alphanumerics.
        assertEquals("abcd efgh ijkl mnop".filterNot { it.isWhitespace() }, GmailImapClient.normalizeAppPassword("abcd efgh ijkl mnop"))
        assertEquals("abcdefghijklmnop", GmailImapClient.normalizeAppPassword("abcd efgh ijkl mnop"))
        assertNull(GmailImapClient.validateCredentials("reet@gmail.com", "abcdefghijklmnop"))
        assertNotNull(GmailImapClient.validateCredentials("not-an-email", "abcdefghijklmnop"))
        assertNotNull(GmailImapClient.validateCredentials("reet@gmail.com", "short"))
        assertNotNull(GmailImapClient.validateCredentials("reet@gmail.com", "abcdefghijklmno!"))
        assertTrue(
            GmailImapClient.fetchInboxMetadata("bad-email", "short") is GmailImapClient.ImapFetchResult.Failure,
        )

        // Only metadata/status responses are parsed; no body-related commands are used anywhere.
        assertEquals(123, GmailImapClient.parseExists("* 123 EXISTS"))
        assertEquals(7, GmailImapClient.parseStatusUnseen("* STATUS INBOX (UNSEEN 7)"))
        assertEquals(14, GmailImapClient.parseStatusUnseen("* STATUS \"INBOX\" (UNSEEN 14)"))
        assertTrue(GmailApiParser.parseRfc2822Millis("Sun, 27 Dec 2026 11:45:00 +0000 (UTC)") > 0L)
        assertTrue(GmailApiParser.parseRfc2822Millis("27 Dec 2026 09:05:12 GMT") > 0L)

        val seenEnvelope = GmailImapClient.parseFetchEnvelope(
            "* 12 FETCH (UID 9001 X-GM-THRID 777888 FLAGS (\\Seen) BODY[HEADER.FIELDS (FROM SUBJECT DATE MESSAGE-ID)] {245}",
        )
        assertNotNull(seenEnvelope)
        assertEquals(12, seenEnvelope!!.sequence)
        assertEquals("9001", seenEnvelope.uid)
        assertEquals("777888", seenEnvelope.threadId)
        assertTrue(seenEnvelope.seen)
        val unreadEnvelope = GmailImapClient.parseFetchEnvelope("* 1 FETCH (UID 42 FLAGS ())")!!
        assertFalse(unreadEnvelope.seen)

        // RFC 2047 encoded sender/subject and folded headers are decoded from metadata headers only.
        assertEquals("Project Review", GmailImapClient.decodeEncodedWords("=?UTF-8?B?UHJvamVjdCBSZXZpZXc=?="))
        assertEquals("HelloWorld", GmailImapClient.decodeEncodedWords("=?UTF-8?B?SGVsbG8=?= =?UTF-8?B?V29ybGQ=?="))
        assertEquals("Café meeting", GmailImapClient.decodeEncodedWords("=?UTF-8?Q?Caf=C3=A9_meeting?="))
        val rawHeaders = "From: =?UTF-8?B?QWFyYXYgUGF0ZWw=?= <aarav@example.com>\r\n" +
            "Subject: =?UTF-8?B?UHJvamVjdCBSZXZpZXc=?=\r\n" +
            "Date: Sun, 27 Dec 2026 16:00:00 +0530\r\n" +
            "Message-ID: <abc123@mail.gmail.com>\r\n\r\n"
        val item = GmailImapClient.buildEmailItem(
            GmailImapClient.FetchEnvelope(sequence = 12, uid = "9001", threadId = "777888", seen = false),
            rawHeaders,
        )
        assertNotNull(item)
        assertEquals("Aarav Patel", item!!.sender)
        assertEquals("Project Review", item.subject)
        assertEquals("777888", item.threadId)
        assertEquals("abc123@mail.gmail.com", item.messageId)
        assertEquals(EmailItemSource.IMAP_API, item.source)
        assertTrue(item.isUnread)
        assertTrue(item.receivedAtMs > 0L)

        // End-to-end stream trace: quoted STATUS "INBOX", FLAGS after {N} UTF-8 literal, and auth failure safety.
        val hdrSeen = "From: =?UTF-8?B?QWFyYXY=?= <a@example.com>\r\n" +
            "Subject: Café\r\n" +
            "Date: Sun, 27 Dec 2026 11:45:00 +0000 (UTC)\r\n" +
            "Message-ID: <id1@mail.gmail.com>\r\n\r\n"
        val hdrSeenBytes = hdrSeen.toByteArray(Charsets.UTF_8).size
        val hdrUnread = "From: Alerts <no-reply@example.com>\r\n" +
            "Subject: Build OK\r\n" +
            "Date: Sun, 27 Dec 2026 12:00:00 +0000\r\n\r\n"
        val hdrUnreadBytes = hdrUnread.toByteArray(Charsets.UTF_8).size
        val wireTrace = buildString {
            append("* OK Gimap ready\r\n")
            append("R1 OK authenticated\r\n")
            append("* STATUS \"INBOX\" (UNSEEN 2)\r\n")
            append("R2 OK Success\r\n")
            append("* 5000 EXISTS\r\n")
            append("R3 OK [READ-ONLY] EXAMINE completed\r\n")
            append("* 4999 FETCH (UID 101 BODY[HEADER.FIELDS (FROM SUBJECT DATE MESSAGE-ID)] {$hdrSeenBytes}\r\n")
            append(hdrSeen)
            append(" X-GM-THRID 1812345678901234567 FLAGS (\\Seen))\r\n")
            append("* 5000 FETCH (UID 102 X-GM-THRID 1812345678901234568 FLAGS () BODY[HEADER.FIELDS (FROM SUBJECT DATE MESSAGE-ID)] {$hdrUnreadBytes}\r\n")
            append(hdrUnread)
            append(")\r\n")
            append("R4 OK Success\r\n")
            append("* BYE LOGOUT received\r\n")
            append("R5 OK 73 good day\r\n")
        }
        val outBuf = ByteArrayOutputStream()
        val streamResult = GmailImapClient.fetchInboxMetadataFromStreams(
            input = ByteArrayInputStream(wireTrace.toByteArray(Charsets.UTF_8)),
            output = outBuf,
            email = "reet@gmail.com",
            appPassword = "abcd efgh ijkl mnop",
        )
        assertTrue(streamResult is GmailImapClient.ImapFetchResult.Success)
        val okRes = streamResult as GmailImapClient.ImapFetchResult.Success
        assertEquals(2, okRes.unreadCount)
        assertEquals(2, okRes.items.size)
        assertEquals("Alerts", okRes.items[0].sender)
        assertTrue(okRes.items[0].isUnread)
        assertEquals("Café", okRes.items[1].subject)
        assertFalse(okRes.items[1].isUnread)

        val sentCmds = outBuf.toString(Charsets.UTF_8)
        assertTrue(sentCmds.contains("R3 EXAMINE INBOX"))
        assertTrue(sentCmds.contains("R4 FETCH 4995:5000"))

        val secretPw = "secretapppass123"
        val badWire = "* OK Gimap ready\r\nR1 NO [AUTHENTICATIONFAILED] Invalid credentials\r\n"
        val failResult = GmailImapClient.fetchInboxMetadataFromStreams(
            input = ByteArrayInputStream(badWire.toByteArray(Charsets.UTF_8)),
            output = ByteArrayOutputStream(),
            email = "reet@gmail.com",
            appPassword = secretPw,
        )
        assertTrue(failResult is GmailImapClient.ImapFetchResult.AuthFailure)
        val failMsg = (failResult as GmailImapClient.ImapFetchResult.AuthFailure).message
        assertFalse(failMsg.contains(secretPw))
    }

    @Test
    fun jarvisCoreGeometryAndReactionModelGenerateValidRfParticlesAndStateDynamics() {
        val geom = JarvisCoreGeometryFactory.shared
        assertEquals(JarvisCoreGeometryFactory.FULL_PARTICLE_COUNT, geom.particleCount)
        assertTrue(geom.particleCount >= 4000)
        assertTrue(geom.linkEdgeCount > 100)
        assertTrue(geom.orbitVertexCount > 100)
        assertTrue(geom.shardVertexCount > 0)
        assertTrue(geom.particleVertices.all { it.isFinite() })
        assertTrue(geom.orbitVertices.all { it.isFinite() })

        val model = CoreReactionModel()
        val idle = model.step(0.016f, OrbState.IDLE, timeSec = 1f)
        var thinking = idle
        repeat(20) {
            thinking = model.step(0.03f, OrbState.THINKING, timeSec = 1f + it * 0.03f)
        }
        assertTrue(thinking.patternFactor > 0.5f)
        assertTrue(thinking.rotationSpeed > idle.rotationSpeed)

        var listening = thinking
        repeat(15) {
            listening = model.step(0.03f, OrbState.LISTENING, micRms = 0.85f, timeSec = 2f + it * 0.03f)
        }
        assertTrue(listening.amplitude > 0.4f)
        assertTrue(listening.glow > idle.glow)
    }
}
