package com.reet.reetu2.vision

import java.util.Locale
import kotlin.math.abs

enum class ScreenVisionStatus {
    STOPPED,
    REQUESTING_PERMISSION,
    CAPTURING,
    PAUSED,
    PROTECTED_SCREEN,
    ERROR,
}

data class ScreenFrameSnapshot(
    val dataUri: String,
    val width: Int,
    val height: Int,
    val capturedAtMs: Long,
    val lumaSignature: LongArray,
    val activePackage: String = "",
    val activeScreenLabel: String = "",
    val frameNumber: Long = 0L,
    val changedFromPrevious: Boolean = true,
)

data class ScreenVisionState(
    val status: ScreenVisionStatus = ScreenVisionStatus.STOPPED,
    val latestFrame: ScreenFrameSnapshot? = null,
    val framesCaptured: Long = 0L,
    val framesSkippedDuplicate: Long = 0L,
    val paused: Boolean = false,
    val continuousObservation: Boolean = true,
    val protectedReason: String = "",
    val lastError: String = "",
    val lastUpdatedMs: Long = 0L,
    val adaptiveIntervalMs: Long = ScreenCapturePolicy.STEADY_INTERVAL_MS,
) {
    val isSharingActive: Boolean
        get() = status == ScreenVisionStatus.CAPTURING ||
            status == ScreenVisionStatus.PAUSED ||
            status == ScreenVisionStatus.PROTECTED_SCREEN

    val canCaptureFrames: Boolean
        get() = status == ScreenVisionStatus.CAPTURING
}

/**
 * Pure-Kotlin screen capture pacing, perceptual block-hash deduplication, and
 * adaptive frame-interval policy shared by [ScreenVisionService] and JVM tests.
 */
object ScreenCapturePolicy {
    const val ACTIVE_INTERVAL_MS = 950L
    const val STEADY_INTERVAL_MS = 1_800L
    const val IDLE_INTERVAL_MS = 2_600L
    const val FORCE_REFRESH_AGE_MS = 12_000L
    const val DEFAULT_FRESH_MAX_AGE_MS = 10_000L
    const val MAX_CAPTURE_EDGE_PX = 960
    const val JPEG_QUALITY = 76
    const val DEFAULT_DIFF_THRESHOLD = 0.035f

    /**
     * Computes an 8x8 (64-bucket) normalized average luminance signature (0..255)
     * from sampled pixel luma values so static screens can be deduplicated cheaply.
     */
    fun computeBlockSignature(
        lumaSamples: IntArray,
        width: Int,
        height: Int,
        grid: Int = 8,
    ): LongArray {
        val g = grid.coerceIn(2, 16)
        val totalBuckets = g * g
        if (width <= 0 || height <= 0 || lumaSamples.size < width * height) {
            return LongArray(totalBuckets)
        }
        val sums = LongArray(totalBuckets)
        val counts = IntArray(totalBuckets)
        for (y in 0 until height) {
            val by = (y * g / height).coerceIn(0, g - 1)
            val rowOffset = y * width
            for (x in 0 until width) {
                val bx = (x * g / width).coerceIn(0, g - 1)
                val idx = by * g + bx
                sums[idx] += lumaSamples[rowOffset + x].coerceIn(0, 255).toLong()
                counts[idx]++
            }
        }
        return LongArray(totalBuckets) { idx ->
            val count = counts[idx]
            if (count > 0) sums[idx] / count else 0L
        }
    }

    /** Returns normalized 0f..1f L1 difference between two block signatures. */
    fun normalizedDiffScore(prev: LongArray?, next: LongArray?): Float {
        if (prev == null || next == null || prev.isEmpty() || prev.size != next.size) return 1f
        var diffSum = 0L
        for (i in prev.indices) {
            diffSum += abs(prev[i] - next[i])
        }
        return (diffSum.toFloat() / (prev.size * 255f)).coerceIn(0f, 1f)
    }

    fun isMeaningfulChange(
        prev: LongArray?,
        next: LongArray?,
        threshold: Float = DEFAULT_DIFF_THRESHOLD,
    ): Boolean = normalizedDiffScore(prev, next) >= threshold

    fun adaptiveIntervalMs(
        sessionActive: Boolean,
        agentActing: Boolean,
        lastChangeAgeMs: Long,
    ): Long = when {
        agentActing -> ACTIVE_INTERVAL_MS
        sessionActive && lastChangeAgeMs <= 4_500L -> ACTIVE_INTERVAL_MS
        sessionActive -> STEADY_INTERVAL_MS
        else -> IDLE_INTERVAL_MS
    }

    fun shouldProcessFrame(
        status: ScreenVisionStatus,
        screenInteractive: Boolean,
        deviceLocked: Boolean,
    ): Boolean = screenInteractive &&
        !deviceLocked &&
        (status == ScreenVisionStatus.CAPTURING || status == ScreenVisionStatus.PROTECTED_SCREEN)
}

data class SensitiveAssessment(
    val isSensitive: Boolean,
    val reason: String = "",
)

/**
 * Pure-Kotlin privacy guard detecting password inputs, OTP/UPI/banking screens,
 * lockscreens, and FLAG_SECURE windows so Reetu pauses raw screen pixel capture
 * and refuses autonomous credential entry.
 */
object SensitiveScreenDetector {

    private val SENSITIVE_PACKAGES = setOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "com.phonepe.app",
        "net.one97.paytm",
        "in.org.npci.upiapp",
        "com.whatsapp.payments",
        "com.bitwarden.authenticator",
        "com.x8bit.bitwarden",
        "com.agilebits.onepassword",
        "keepass2android.keepass2android",
        "com.google.android.apps.authenticator2",
        "com.authy.authy",
    )

    private val SENSITIVE_PACKAGE_TOKENS = listOf(
        "bank", "upi", "wallet", "keyguard", "biometric", "password", "authenticator", "keepass",
    )

    private val SENSITIVE_LABEL_REGEX = Regex(
        """\b(?:enter\s+otp|one[- ]time\s+password|upi\s*pin|enter\s*(?:m?pin|tpin|pin)|cvv|cvc|card\s+number|debit\s+card|credit\s+card|net\s*banking|enter\s+password|confirm\s+password|biometric\s+prompt|fingerprint\s+sensor)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun assess(
        packageName: String,
        activityClass: String = "",
        hasPasswordField: Boolean = false,
        visibleLabels: List<String> = emptyList(),
        secureWindowDetected: Boolean = false,
        deviceLocked: Boolean = false,
    ): SensitiveAssessment {
        if (deviceLocked) {
            return SensitiveAssessment(true, "Device lock screen active — screen sharing paused for privacy.")
        }
        if (secureWindowDetected) {
            return SensitiveAssessment(true, "Protected / FLAG_SECURE window active — Android blocks screen capture here.")
        }
        if (hasPasswordField) {
            return SensitiveAssessment(true, "Password field visible — screen sharing paused for privacy.")
        }
        val pkg = packageName.trim().lowercase(Locale.ROOT)
        val act = activityClass.trim().lowercase(Locale.ROOT)
        if (pkg in SENSITIVE_PACKAGES || SENSITIVE_PACKAGE_TOKENS.any { pkg.contains(it) }) {
            return SensitiveAssessment(true, "Sensitive payment/banking/credential app ($packageName) — screen sharing paused.")
        }
        if (act.contains("biometric") || act.contains("keyguard") || act.contains("confirmdevicecredential")) {
            return SensitiveAssessment(true, "System security prompt active — screen sharing paused.")
        }
        val matchedLabel = visibleLabels.firstOrNull { label ->
            SENSITIVE_LABEL_REGEX.containsMatchIn(label)
        }
        if (matchedLabel != null) {
            return SensitiveAssessment(true, "Sensitive OTP/PIN/payment screen detected — screen sharing paused.")
        }
        return SensitiveAssessment(false)
    }
}
