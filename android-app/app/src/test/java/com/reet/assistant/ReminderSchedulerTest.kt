package com.reet.assistant

import com.reet.assistant.plugins.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ReminderSchedulerTest {
    @Test
    fun computesRelativeMinutesCorrectly() {
        val now = 1_700_000_000_000L
        val due = ReminderScheduler.computeDueTimestamp(nowMillis = now, minutesFromNow = 15)
        assertEquals(now + 15 * 60_000L, due)
    }

    @Test
    fun rollsPassedTimeTodayToTomorrow() {
        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 10, 18, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val due = ReminderScheduler.computeDueTimestamp(
            nowMillis = baseCal.timeInMillis,
            hour = 9,
            minutes = 0,
            daysFromToday = null,
        )
        assertNotNull(due)
        assertTrue(due!! > baseCal.timeInMillis)
        val resultCal = Calendar.getInstance().apply { timeInMillis = due }
        assertEquals(11, resultCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, resultCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, resultCal.get(Calendar.MINUTE))
    }

    @Test
    fun returnsNullWithoutScheduleParameters() {
        assertNull(ReminderScheduler.computeDueTimestamp(nowMillis = 1_700_000_000_000L))
    }
}
