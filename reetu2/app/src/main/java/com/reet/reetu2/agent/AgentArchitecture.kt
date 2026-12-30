package com.reet.reetu2.agent

import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AgentMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class UIElementInfo(
    val index: Int,
    val roleTag: String,
    val label: String,
    val resourceId: String = "",
    val className: String = "",
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val checked: Boolean? = null,
    val enabled: Boolean = true,
    val password: Boolean = false,
    val centerX: Float = 0f,
    val centerY: Float = 0f,
    val width: Int = 0,
    val height: Int = 0,
) {
    val hasValidBounds: Boolean get() = width > 0 && height > 0
}

data class ScreenObservation(
    val packageName: String = "",
    val activityClass: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
    val uiEventSeq: Long = 0L,
    val elements: List<UIElementInfo> = emptyList(),
    val hasLoadingIndicator: Boolean = false,
    val hasErrorDialog: Boolean = false,
    val errorSnippet: String = "",
    val hasPasswordField: Boolean = false,
    val hasSecureWindow: Boolean = false,
) {
    fun toPromptSummary(maxElements: Int = 45): String = buildString {
        append("Active app: ").append(packageName.ifBlank { "unknown" })
        if (activityClass.isNotBlank()) {
            append(" (").append(activityClass.substringAfterLast('.')).append(')')
        }
        appendLine()
        if (hasLoadingIndicator) appendLine("Notice: Screen currently shows a loading indicator.")
        if (hasErrorDialog && errorSnippet.isNotBlank()) appendLine("Alert/Error visible: $errorSnippet")
        if (hasPasswordField) appendLine("Privacy: Password/PIN input visible (masked).")
        if (elements.isEmpty()) {
            append("(no visible UI elements detected)")
        } else {
            appendLine("Screen elements:")
            elements.take(maxElements).forEach { el ->
                val flags = buildList {
                    if (el.clickable) add("clickable")
                    if (el.editable) add("editable")
                    if (el.scrollable) add("scrollable")
                    if (el.checked == true) add("checked")
                    if (!el.enabled) add("disabled")
                }.joinToString(",")
                val idSuffix = if (el.resourceId.isNotBlank()) " #${el.resourceId}" else ""
                val flagSuffix = if (flags.isNotBlank()) " [$flags]" else ""
                appendLine(
                    "[${el.index}] (${el.roleTag}) \"${el.label}\"$idSuffix$flagSuffix @(${el.centerX.toInt()},${el.centerY.toInt()})",
                )
            }
        }
    }.trimEnd()
}

/**
 * Pure-Kotlin semantic & structural element resolver ranking visible accessibility
 * nodes across text, content description, resource ID, and interactive affordance.
 */
object UIElementResolver {

    fun resolveBest(
        elements: List<UIElementInfo>,
        query: String,
        requireEditable: Boolean = false,
        requireClickable: Boolean = false,
    ): UIElementInfo? {
        val clean = query.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return null
        val tokens = clean.split(Regex("""\s+""")).filter { it.length >= 2 }

        var bestScore = Int.MIN_VALUE
        var bestElement: UIElementInfo? = null

        for (el in elements) {
            if (el.password || !el.hasValidBounds || !el.enabled) continue
            if (requireEditable && !el.editable) continue
            if (requireClickable && !el.clickable && !el.editable) continue

            val label = el.label.trim().lowercase(Locale.ROOT)
            val resId = el.resourceId.trim().lowercase(Locale.ROOT)
            var score = 0

            when {
                label == clean -> score += 120
                resId == clean || resId.endsWith("_$clean") || resId.endsWith("/$clean") -> score += 105
                label.startsWith(clean) && label.isNotEmpty() -> score += 85
                label.contains(clean) && label.isNotEmpty() -> score += 65
                resId.contains(clean) && resId.isNotEmpty() -> score += 55
                tokens.isNotEmpty() -> {
                    val hits = tokens.count { tok -> label.contains(tok) || resId.contains(tok) }
                    if (hits == 0) continue
                    score += hits * 22
                }
                else -> continue
            }

            if (el.clickable) score += 18
            if (el.editable && requireEditable) score += 25
            if (el.roleTag == "button" || el.roleTag == "input") score += 8
            // Slightly prefer shorter exact-ish labels over massive paragraph containers.
            if (label.length > 60) score -= 12

            if (score > bestScore) {
                bestScore = score
                bestElement = el
            }
        }
        return bestElement
    }
}

data class VerificationResult(
    val verified: Boolean,
    val stateChanged: Boolean,
    val loadingDetected: Boolean = false,
    val errorDetected: String? = null,
    val summary: String,
)

/**
 * Pure-Kotlin post-action state verification engine comparing pre-action and
 * post-action [ScreenObservation] snapshots so the agent never blindly claims success.
 */
object StateVerificationEngine {

    fun verify(
        tool: String,
        args: Map<String, String>,
        before: ScreenObservation?,
        after: ScreenObservation?,
    ): VerificationResult {
        if (after == null) {
            return VerificationResult(
                verified = false,
                stateChanged = false,
                summary = "Screen observation unavailable to verify '$tool'.",
            )
        }
        if (after.hasErrorDialog && after.errorSnippet.isNotBlank()) {
            val stateChanged = before != null &&
                (before.uiEventSeq != after.uiEventSeq || before.packageName != after.packageName)
            return VerificationResult(
                verified = false,
                stateChanged = stateChanged,
                loadingDetected = after.hasLoadingIndicator,
                errorDetected = after.errorSnippet,
                summary = "Error dialog detected after '$tool': ${after.errorSnippet}",
            )
        }

        val eventAdvanced = before != null && after.uiEventSeq > before.uiEventSeq
        val packageChanged = before != null &&
            before.packageName.isNotBlank() &&
            after.packageName.isNotBlank() &&
            before.packageName != after.packageName
        val activityChanged = before != null &&
            before.activityClass.isNotBlank() &&
            after.activityClass.isNotBlank() &&
            before.activityClass != after.activityClass
        val elementsChanged = before != null &&
            before.elements.map { "${it.label}:${it.checked}" } !=
            after.elements.map { "${it.label}:${it.checked}" }
        val anyChange = eventAdvanced || packageChanged || activityChanged || elementsChanged

        return when (tool.lowercase(Locale.ROOT)) {
            "open_app" -> {
                val targetApp = (args["app"] ?: args["name"]).orEmpty().trim().lowercase(Locale.ROOT)
                val pkgMatch = targetApp.isNotBlank() && (
                    after.packageName.lowercase(Locale.ROOT).contains(targetApp.replace(" ", "")) ||
                        after.elements.any { it.label.lowercase(Locale.ROOT).contains(targetApp) }
                    )
                when {
                    pkgMatch || packageChanged -> VerificationResult(
                        verified = true,
                        stateChanged = true,
                        loadingDetected = after.hasLoadingIndicator,
                        summary = "Verified foreground screen: ${after.packageName}.",
                    )
                    after.hasLoadingIndicator -> VerificationResult(
                        verified = false,
                        stateChanged = anyChange,
                        loadingDetected = true,
                        summary = "App is still loading (${after.packageName}).",
                    )
                    else -> VerificationResult(
                        verified = false,
                        stateChanged = false,
                        summary = "Foreground app stayed on '${after.packageName}' after open_app('$targetApp').",
                    )
                }
            }
            "type_text" -> {
                val typed = args["text"].orEmpty().trim()
                val prefix = typed.take(24).lowercase(Locale.ROOT)
                val visibleInInput = prefix.isNotBlank() && after.elements.any {
                    it.editable && !it.password && it.label.lowercase(Locale.ROOT).contains(prefix)
                }
                val submitted = args["submit"]?.equals("true", ignoreCase = true) == true
                val ok = visibleInInput || (submitted && anyChange)
                VerificationResult(
                    verified = ok,
                    stateChanged = anyChange || visibleInInput,
                    loadingDetected = after.hasLoadingIndicator,
                    summary = if (ok) {
                        "Verified text entry in active field."
                    } else {
                        "Could not confirm typed text on screen."
                    },
                )
            }
            "tap_text", "tap_node", "tap_xy", "tap_region", "long_press", "scroll", "swipe", "global_action",
            "android_control", "press_key", "run_ui_plan",
            -> {
                VerificationResult(
                    verified = anyChange || after.hasLoadingIndicator,
                    stateChanged = anyChange,
                    loadingDetected = after.hasLoadingIndicator,
                    summary = when {
                        packageChanged -> "Screen transitioned to ${after.packageName}."
                        anyChange -> "Verified UI state update after $tool."
                        after.hasLoadingIndicator -> "Action triggered loading state."
                        else -> "No visible UI change detected after $tool."
                    },
                )
            }
            "capture_screenshot" -> VerificationResult(
                verified = true,
                stateChanged = anyChange,
                loadingDetected = after.hasLoadingIndicator,
                summary = "Captured safe screen frame on ${after.packageName}.",
            )
            else -> VerificationResult(
                verified = true,
                stateChanged = anyChange,
                loadingDetected = after.hasLoadingIndicator,
                summary = "Screen observed on ${after.packageName}.",
            )
        }
    }
}

enum class AgentPhase(val label: String) {
    UNDERSTANDING("Understanding request"),
    OBSERVING("Inspecting screen"),
    PLANNING("Planning steps"),
    SAFETY_CHECK("Safety & privacy check"),
    EXECUTING("Executing action"),
    VERIFYING("Verifying result"),
    RESPONDING("Responding"),
    STOPPED("Stopped"),
    ERROR("Error"),
}

data class AgentActivityEntry(
    val id: Long,
    val timestampMs: Long,
    val phase: AgentPhase,
    val title: String,
    val detail: String,
    val ok: Boolean = true,
    val agentId: AgentId = AgentId.REET,
    val agentMode: AgentMode = AgentMode.PERSONAL_COMPANION,
)

/**
 * Process-local bounded ring buffer capturing Reet's & Jarvis's real-time reasoning,
 * screen-vision privacy checks, tool executions, and state verifications.
 */
object AgentActivityLog {
    private const val MAX_ENTRIES = 120
    private val _entries = MutableStateFlow<List<AgentActivityEntry>>(emptyList())
    val entries: StateFlow<List<AgentActivityEntry>> = _entries.asStateFlow()

    @Volatile
    var currentAgent: AgentId = AgentId.REET

    @Volatile
    var currentMode: AgentMode = AgentMode.PERSONAL_COMPANION

    private val nextId = AtomicLong(1L)

    fun setActiveAgentContext(agentId: AgentId, mode: AgentMode) {
        currentAgent = agentId
        currentMode = mode
    }

    fun record(
        phase: AgentPhase,
        title: String,
        detail: String = "",
        ok: Boolean = true,
        nowMs: Long = System.currentTimeMillis(),
        agentId: AgentId = currentAgent,
        agentMode: AgentMode = currentMode,
    ) {
        val entry = AgentActivityEntry(
            id = nextId.getAndIncrement(),
            timestampMs = nowMs,
            phase = phase,
            title = title.take(100),
            detail = detail.take(280),
            ok = ok,
            agentId = agentId,
            agentMode = agentMode,
        )
        _entries.update { current ->
            val appended = current + entry
            if (appended.size <= MAX_ENTRIES) appended else appended.takeLast(MAX_ENTRIES)
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }
}

/**
 * Single serialized UI action queue with priority command cancellation tokens.
 * Guarantees two competing tasks never execute conflicting UI gestures/launches
 * simultaneously while letting a newer user command supersede an older one immediately.
 */
object AgentActionCoordinator {
    private val uiMutex = Mutex()
    private val latestToken = AtomicLong(0L)

    fun nextCommandToken(): Long = latestToken.incrementAndGet()

    fun currentToken(): Long = latestToken.get()

    fun isCurrent(token: Long): Boolean = token == latestToken.get()

    suspend fun <T> runExclusiveUi(
        token: Long,
        block: suspend () -> T,
    ): T {
        if (!isCurrent(token)) {
            throw CancellationException("Superseded by newer command.")
        }
        return uiMutex.withLock {
            currentCoroutineContext().ensureActive()
            if (!isCurrent(token)) {
                throw CancellationException("Superseded before UI execution.")
            }
            block()
        }
    }
}
