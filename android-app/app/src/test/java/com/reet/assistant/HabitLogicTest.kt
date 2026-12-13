package com.reet.assistant

import com.reet.assistant.data.HabitStreakLogic
import org.junit.Assert.assertEquals
import org.junit.Test

class HabitLogicTest {
    @Test
    fun incrementsAndTracksStreakAcrossDays() {
        val today = "2026-12-13"
        val yesterday = "2026-12-12"

        // Completed yesterday with streak 4 -> today starts at 0 done, streak preserved at 4
        val (doneStart, streakStart) = HabitStreakLogic.effectiveTodayState(
            targetCount = 2,
            storedDoneCount = 2,
            storedStreak = 4,
            lastDate = yesterday,
            todayKey = today,
            yesterdayKey = yesterday,
        )
        assertEquals(0, doneStart)
        assertEquals(4, streakStart)

        // Step 1 of 2 today -> done=1, streak still 4
        val step1 = HabitStreakLogic.applyStep(2, 2, 4, yesterday, today, yesterday)
        assertEquals(Triple(1, 4, today), step1)

        // Step 2 of 2 today -> done=2, streak increments to 5
        val step2 = HabitStreakLogic.applyStep(2, step1.first, step1.second, step1.third, today, yesterday)
        assertEquals(Triple(2, 5, today), step2)

        // Undo tap when already at target -> done=0, streak=4
        val undo = HabitStreakLogic.applyStep(2, step2.first, step2.second, step2.third, today, yesterday)
        assertEquals(Triple(0, 4, today), undo)
    }

    @Test
    fun resetsStreakWhenDayWasMissed() {
        val (done, streak) = HabitStreakLogic.effectiveTodayState(
            targetCount = 1,
            storedDoneCount = 1,
            storedStreak = 6,
            lastDate = "2026-12-10",
            todayKey = "2026-12-13",
            yesterdayKey = "2026-12-12",
        )
        assertEquals(0, done)
        assertEquals(0, streak)
    }
}
