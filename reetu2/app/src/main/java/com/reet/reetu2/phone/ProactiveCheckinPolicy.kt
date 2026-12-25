package com.reet.reetu2.phone

/**
 * Pure scheduling and phrasing rules for occasional proactive check-ins while
 * Reetu's floating overlay service is alive in the background.
 */
object ProactiveCheckinPolicy {
    /** First check-in waits this long after the overlay service starts. */
    const val FIRST_CHECKIN_DELAY_MS = 5 * 60 * 1000L

    /** Minimum gap between two proactive check-ins once the first one ran. */
    const val CHECKIN_INTERVAL_MS = 45 * 60 * 1000L

    /** Quiet hours are [QUIET_START_HOUR] (inclusive) through [QUIET_END_HOUR] (exclusive). */
    const val QUIET_START_HOUR = 22
    const val QUIET_END_HOUR = 8

    private const val FALLBACK_NAME = "Tittu"

    fun isQuietHour(hourOfDay: Int): Boolean {
        val hour = normalizeHour(hourOfDay)
        return hour >= QUIET_START_HOUR || hour < QUIET_END_HOUR
    }

    /**
     * True only when check-ins are enabled, Reetu is in the background on an
     * interactive unlocked screen, the user is idle, we are outside quiet hours,
     * at least [FIRST_CHECKIN_DELAY_MS] passed since [firstEligibleAtMs] - delay
     * baseline (service start), and either no check-in ran yet or
     * [CHECKIN_INTERVAL_MS] elapsed since [lastCheckinAtMs].
     */
    fun shouldCheckIn(
        nowMs: Long,
        lastCheckinAtMs: Long,
        enabled: Boolean,
        appInForeground: Boolean,
        screenInteractive: Boolean,
        userBusy: Boolean,
        hourOfDay: Int,
        firstEligibleAtMs: Long = 0L,
    ): Boolean {
        if (!enabled || appInForeground || !screenInteractive || userBusy) return false
        if (isQuietHour(hourOfDay)) return false
        if (nowMs < firstEligibleAtMs) return false
        return lastCheckinAtMs <= 0L || nowMs - lastCheckinAtMs >= CHECKIN_INTERVAL_MS
    }

    fun buildMessage(
        hourOfDay: Int,
        userName: String,
        variant: Int = 0,
    ): String {
        val name = userName.trim().ifBlank { FALLBACK_NAME }
        val hour = normalizeHour(hourOfDay)
        val safeVariant = ((variant % 4) + 4) % 4
        return when (hour) {
            in 5..11 -> when (safeVariant) {
                0 -> "Good morning $name! Kaise ho, kahan ho?"
                1 -> "Good morning $name! Uth gaye? Kaise ho, kahan ho?"
                2 -> "$name, good morning! Kaise ho? Kahan ho abhi?"
                else -> "Hey $name, good morning! Kaise ho, kahan ho?"
            }
            in 12..16 -> when (safeVariant) {
                0 -> "$name, kaise ho? Kahan ho abhi?"
                1 -> "Hey $name, din kaisa ja raha hai? Kahan ho?"
                2 -> "$name, lunch ho gaya? Kaise ho, kahan ho?"
                else -> "Kaise ho $name? Kahan ho? Sab theek?"
            }
            in 17..21 -> when (safeVariant) {
                0 -> "Shaam ho gayi, $name. Kaise ho, kahan ho?"
                1 -> "Hey $name, shaam kaisi ja rahi hai? Kaise ho, kahan ho?"
                2 -> "$name, kaise ho? Kahan ho? Ghar pahunche?"
                else -> "Good evening $name! Kaise ho, kahan ho?"
            }
            else -> when (safeVariant) {
                0 -> "$name, kaise ho? Kahan ho?"
                1 -> "Hey $name, kahan ho? Sab theek?"
                2 -> "$name, kaise ho? Kya chal raha hai?"
                else -> "$name, yaad aa rahi thi — kaise ho, kahan ho?"
            }
        }
    }

    private fun normalizeHour(hourOfDay: Int): Int = ((hourOfDay % 24) + 24) % 24
}
