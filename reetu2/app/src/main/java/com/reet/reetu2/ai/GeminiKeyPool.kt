package com.reet.reetu2.ai

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages a pool of 1..N Google Gemini API keys (e.g. 2-3 Gemini Pro accounts).
 *
 * - Keys are stored encrypted in [com.reet.reetu2.security.SecretsStore.KEY_GEMINI]
 *   separated by newlines/commas.
 * - Tracks per-key today's token usage & HTTP 429/quota cooldowns keyed only by a short
 *   SHA-256 fingerprint (never writes plaintext keys to non-Keystore storage).
 * - Rotates automatically to Key #2 -> Key #3 whenever the active key hits HTTP 429,
 *   RESOURCE_EXHAUSTED, or exceeds [dailyBudgetPerKey].
 */
object GeminiKeyPool {

    const val DEFAULT_DAILY_BUDGET_PER_KEY = 1_000_000L
    private const val PREFS_NAME = "reet_gemini_key_pool_usage"
    private const val QUOTA_COOLDOWN_MS = 15 * 60_000L

    data class KeySlotStatus(
        val key: String,
        val slotNumber: Int,
        val fingerprint: String,
        val tokensUsedToday: Long,
        val coolingRemainingMs: Long,
        val budgetExhausted: Boolean,
    ) {
        val healthy: Boolean get() = coolingRemainingMs <= 0L && !budgetExhausted
    }

    data class PoolSummary(
        val keyCount: Int = 0,
        val activeSlot: Int = 0,
        val totalTokensToday: Long = 0L,
        val dailyBudgetPerKey: Long = DEFAULT_DAILY_BUDGET_PER_KEY,
        val totalDailyBudget: Long = 0L,
        val remainingTokensToday: Long = 0L,
        val remainingPercent: Int = 100,
        val exhaustedCount: Int = 0,
        val hasBudgetLimit: Boolean = true,
    )

    private val cooldownUntilByFp = ConcurrentHashMap<String, Long>()
    private val usageTodayByFp = ConcurrentHashMap<String, Long>()

    @Volatile
    private var loadedDay: String = LocalDate.now().toString()

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    var configuredBudgetPerKey: Long = DEFAULT_DAILY_BUDGET_PER_KEY
        private set

    @Volatile
    var activeKeyPoolCount: Int = 0
        private set

    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    fun attach(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            loadDayFromPrefsIfNeeded()
        }
    }

    fun setConfiguredBudgetPerKey(budget: Long) {
        val safe = budget.coerceAtLeast(0L)
        if (configuredBudgetPerKey != safe) {
            configuredBudgetPerKey = safe
            _revision.value = _revision.value + 1L
        }
    }

    fun parseKeys(raw: String): List<String> =
        raw.split('\r', '\n', ',', ';')
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()

    fun joinKeys(keys: List<String>): String =
        keys.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString("\n")

    fun maskPoolSummary(raw: String): String {
        val keys = parseKeys(raw)
        if (keys.isEmpty()) return ""
        val first = keys.first()
        val maskedFirst = if (first.length <= 10) "••••" else "${first.take(6)}…${first.takeLast(4)}"
        return if (keys.size == 1) {
            maskedFirst
        } else {
            "${keys.size} keys (${maskedFirst} + ${keys.size - 1} more)"
        }
    }

    fun keyFingerprint(apiKey: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(apiKey.trim().toByteArray(Charsets.UTF_8))
        return bytes.take(6).joinToString("") { "%02x".format(it) }
    }

    fun isQuotaFailure(errorMessage: String): Boolean {
        val msg = errorMessage.lowercase()
        val markers = listOf(
            "(429)",
            "(402)",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "limit reached",
            "usage limit",
            "credits exhausted",
            "exceeded",
        )
        return markers.any { msg.contains(it) }
    }

    fun recordUsage(apiKey: String, tokens: Long, nowMs: Long = System.currentTimeMillis()) {
        val clean = apiKey.trim()
        if (clean.isEmpty() || tokens <= 0L) return
        rollDayIfNeeded()
        val fp = keyFingerprint(clean)
        val updated = usageTodayByFp.merge(fp, tokens) { a, b -> a + b } ?: tokens
        persistFpUsage(fp, updated)
        cooldownUntilByFp.remove(fp)
        _revision.value = _revision.value + 1L
    }

    fun tokensUsedToday(apiKey: String): Long {
        val clean = apiKey.trim()
        if (clean.isEmpty()) return 0L
        rollDayIfNeeded()
        val fp = keyFingerprint(clean)
        return usageTodayByFp[fp] ?: readFpUsage(fp)
    }

    fun markQuotaExhausted(
        apiKey: String,
        reason: String = "",
        cooldownMs: Long = QUOTA_COOLDOWN_MS,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val clean = apiKey.trim()
        if (clean.isEmpty()) return
        val until = nowMs + cooldownMs.coerceAtLeast(10_000L)
        cooldownUntilByFp[keyFingerprint(clean)] = until
        _revision.value = _revision.value + 1L
    }

    fun clearCooldowns() {
        cooldownUntilByFp.clear()
        _revision.value = _revision.value + 1L
    }

    fun clearAllForTesting() {
        cooldownUntilByFp.clear()
        usageTodayByFp.clear()
        activeKeyPoolCount = 0
        configuredBudgetPerKey = DEFAULT_DAILY_BUDGET_PER_KEY
        _revision.value = _revision.value + 1L
    }

    fun orderedKeySlots(
        rawPool: String,
        presetKey: String = "",
        dailyBudgetPerKey: Long = configuredBudgetPerKey,
        nowMs: Long = System.currentTimeMillis(),
    ): List<KeySlotStatus> {
        rollDayIfNeeded()
        val keys = parseKeys(rawPool).ifEmpty {
            presetKey.trim().takeIf { it.isNotEmpty() }?.let { listOf(it) }.orEmpty()
        }
        activeKeyPoolCount = keys.size
        if (keys.isEmpty()) return emptyList()

        val slots = keys.mapIndexed { index, key ->
            val fp = keyFingerprint(key)
            val used = usageTodayByFp[fp] ?: readFpUsage(fp)
            val until = cooldownUntilByFp[fp] ?: 0L
            val coolRem = (until - nowMs).coerceAtLeast(0L)
            if (coolRem == 0L && until > 0L) cooldownUntilByFp.remove(fp)
            val budgetHit = dailyBudgetPerKey > 0L && used >= dailyBudgetPerKey
            KeySlotStatus(
                key = key,
                slotNumber = index + 1,
                fingerprint = fp,
                tokensUsedToday = used,
                coolingRemainingMs = coolRem,
                budgetExhausted = budgetHit,
            )
        }
        val healthy = slots.filter { it.healthy }
        val deferred = slots.filterNot { it.healthy }
        return healthy + deferred
    }

    fun selectActiveKey(
        rawPool: String,
        presetKey: String = "",
        dailyBudgetPerKey: Long = configuredBudgetPerKey,
        nowMs: Long = System.currentTimeMillis(),
    ): String = orderedKeySlots(rawPool, presetKey, dailyBudgetPerKey, nowMs)
        .firstOrNull()
        ?.key
        .orEmpty()

    fun summarizePool(
        rawPool: String,
        presetKey: String = "",
        dailyBudgetPerKey: Long = configuredBudgetPerKey,
        fallbackUsedTokensToday: Long = 0L,
        nowMs: Long = System.currentTimeMillis(),
    ): PoolSummary {
        val slots = orderedKeySlots(rawPool, presetKey, dailyBudgetPerKey, nowMs)
        val count = slots.size
        val poolTokens = slots.sumOf { it.tokensUsedToday }
        val effectiveUsed = maxOf(poolTokens, fallbackUsedTokensToday.coerceAtLeast(0L))
        val hasBudget = dailyBudgetPerKey > 0L
        val totalBudget = if (hasBudget) {
            maxOf(1, count) * dailyBudgetPerKey
        } else {
            0L
        }
        val remaining = if (hasBudget) (totalBudget - effectiveUsed).coerceAtLeast(0L) else 0L
        val remainingPct = if (hasBudget && totalBudget > 0L) {
            ((remaining * 100.0) / totalBudget).toInt().coerceIn(0, 100)
        } else {
            100
        }
        return PoolSummary(
            keyCount = count,
            activeSlot = slots.firstOrNull()?.slotNumber ?: 0,
            totalTokensToday = effectiveUsed,
            dailyBudgetPerKey = dailyBudgetPerKey,
            totalDailyBudget = totalBudget,
            remainingTokensToday = remaining,
            remainingPercent = remainingPct,
            exhaustedCount = slots.count { !it.healthy },
            hasBudgetLimit = hasBudget,
        )
    }

    private fun currentDayString(): String = LocalDate.now().toString()

    private fun rollDayIfNeeded() {
        val today = currentDayString()
        if (today == loadedDay) return
        synchronized(this) {
            if (today == loadedDay) return
            loadedDay = today
            usageTodayByFp.clear()
            cooldownUntilByFp.clear()
            prefs?.edit()?.clear()?.putString(KEY_PREFS_DAY, today)?.apply()
        }
    }

    private fun loadDayFromPrefsIfNeeded() {
        val p = prefs ?: return
        val today = currentDayString()
        val storedDay = p.getString(KEY_PREFS_DAY, null)
        if (storedDay != today) {
            p.edit().clear().putString(KEY_PREFS_DAY, today).apply()
            loadedDay = today
            usageTodayByFp.clear()
        } else {
            loadedDay = today
            p.all.forEach { (k, v) ->
                if (k.startsWith(PREFIX_FP) && v is Long) {
                    usageTodayByFp[k.removePrefix(PREFIX_FP)] = v
                }
            }
        }
    }

    private fun readFpUsage(fp: String): Long {
        val value = prefs?.getLong("$PREFIX_FP$fp", 0L) ?: 0L
        if (value > 0L) usageTodayByFp[fp] = value
        return value
    }

    private fun persistFpUsage(fp: String, tokens: Long) {
        prefs?.edit()
            ?.putString(KEY_PREFS_DAY, loadedDay)
            ?.putLong("$PREFIX_FP$fp", tokens)
            ?.apply()
    }

    private const val KEY_PREFS_DAY = "pool_day"
    private const val PREFIX_FP = "fp_"
}
