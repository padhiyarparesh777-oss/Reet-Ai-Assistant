package com.reet.reetu2

import com.reet.reetu2.phone.ProactiveCheckinPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProactiveCheckinPolicyTests {

    @Test
    fun quietHoursCoverNightAndAllowDaytime() {
        for (hour in listOf(22, 23, 0, 1, 2, 3, 4, 5, 6, 7)) {
            assertTrue("hour $hour should be quiet", ProactiveCheckinPolicy.isQuietHour(hour))
        }
        for (hour in listOf(8, 9, 12, 16, 21)) {
            assertFalse("hour $hour should be active", ProactiveCheckinPolicy.isQuietHour(hour))
        }
        assertTrue(ProactiveCheckinPolicy.isQuietHour(24 + 23))
        assertFalse(ProactiveCheckinPolicy.isQuietHour(-4))
    }

    @Test
    fun shouldCheckInRequiresEveryGuard() {
        val now = 10_000_000_000L
        val firstEligible = now - ProactiveCheckinPolicy.FIRST_CHECKIN_DELAY_MS - 1L
        fun allowed(
            enabled: Boolean = true,
            appInForeground: Boolean = false,
            screenInteractive: Boolean = true,
            userBusy: Boolean = false,
            hourOfDay: Int = 10,
            lastCheckinAtMs: Long = 0L,
            firstEligibleAtMs: Long = firstEligible,
        ) = ProactiveCheckinPolicy.shouldCheckIn(
            nowMs = now,
            lastCheckinAtMs = lastCheckinAtMs,
            enabled = enabled,
            appInForeground = appInForeground,
            screenInteractive = screenInteractive,
            userBusy = userBusy,
            hourOfDay = hourOfDay,
            firstEligibleAtMs = firstEligibleAtMs,
        )

        assertTrue(allowed())
        assertFalse(allowed(enabled = false))
        assertFalse(allowed(appInForeground = true))
        assertFalse(allowed(screenInteractive = false))
        assertFalse(allowed(userBusy = true))
        assertFalse(allowed(hourOfDay = 23))
        assertFalse(allowed(hourOfDay = 6))
    }

    @Test
    fun firstCheckInWaitsGraceAndLaterChecksWaitInterval() {
        val start = 5_000_000L
        val firstEligible = start + ProactiveCheckinPolicy.FIRST_CHECKIN_DELAY_MS
        fun should(now: Long, last: Long) = ProactiveCheckinPolicy.shouldCheckIn(
            nowMs = now,
            lastCheckinAtMs = last,
            enabled = true,
            appInForeground = false,
            screenInteractive = true,
            userBusy = false,
            hourOfDay = 12,
            firstEligibleAtMs = firstEligible,
        )

        assertFalse(should(firstEligible - 1L, 0L))
        assertTrue(should(firstEligible, 0L))

        val previous = firstEligible + 100_000L
        assertFalse(should(firstEligible + 1L, previous)) // before first grace
        assertFalse(should(previous + ProactiveCheckinPolicy.CHECKIN_INTERVAL_MS - 1L, previous))
        assertTrue(should(previous + ProactiveCheckinPolicy.CHECKIN_INTERVAL_MS, previous))
    }

    @Test
    fun messagesFollowTimeOfDayUseNameAndFallbackToTittu() {
        assertTrue(
            ProactiveCheckinPolicy.buildMessage(hourOfDay = 8, userName = "Aarav", variant = 0)
                .contains("Good morning Aarav"),
        )
        assertTrue(
            ProactiveCheckinPolicy.buildMessage(hourOfDay = 13, userName = "Aarav", variant = 2)
                .contains("Aarav"),
        )
        assertTrue(
            ProactiveCheckinPolicy.buildMessage(hourOfDay = 19, userName = "Aarav", variant = 0)
                .contains("Shaam"),
        )
        assertTrue(
            ProactiveCheckinPolicy.buildMessage(hourOfDay = 23, userName = "Aarav", variant = 3)
                .contains("Aarav"),
        )

        val fallback = ProactiveCheckinPolicy.buildMessage(hourOfDay = 9, userName = "   ", variant = 0)
        assertTrue(fallback.contains("Tittu"))
        assertFalse(fallback.contains("Good morning !"))

        assertEquals(
            ProactiveCheckinPolicy.buildMessage(hourOfDay = 10, userName = "Tittu", variant = 3),
            ProactiveCheckinPolicy.buildMessage(hourOfDay = 10, userName = "Tittu", variant = -1),
        )
        assertEquals(
            ProactiveCheckinPolicy.buildMessage(hourOfDay = 0, userName = "Tittu", variant = 1),
            ProactiveCheckinPolicy.buildMessage(hourOfDay = 24, userName = "Tittu", variant = 1),
        )
    }
}
