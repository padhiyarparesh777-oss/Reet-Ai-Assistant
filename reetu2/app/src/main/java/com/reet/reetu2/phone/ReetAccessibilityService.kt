package com.reet.reetu2.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.reet.reetu2.agent.AutomationControlBus
import com.reet.reetu2.agent.KeyMapEngine
import com.reet.reetu2.agent.MuseScreenshotResult
import com.reet.reetu2.agent.MuseScreenSnapshot
import com.reet.reetu2.agent.ScreenObservation
import com.reet.reetu2.agent.SettleEngine
import com.reet.reetu2.agent.TextTyperEngine
import com.reet.reetu2.agent.TextTypeMethod
import com.reet.reetu2.agent.UIElementInfo
import com.reet.reetu2.agent.UIElementResolver
import com.reet.reetu2.vision.SensitiveScreenDetector
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.math.abs

class ReetAccessibilityService : AccessibilityService() {

    @Volatile
    internal var lastEventUptimeMs: Long = 0L
        private set

    internal var cursorOverlay: AgentCursorOverlay? = null
        private set

    internal var screenshotter: ReetAccessibilityScreenshotter? = null
        private set

    @Volatile
    internal var phoneAdapter: ReetMusePhoneAdapter? = null
        private set

    private var emergencyUnsubscribe: (() -> Unit)? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        lastEventUptimeMs = android.os.SystemClock.uptimeMillis()
        cursorOverlay?.clear()
        cursorOverlay = AgentCursorOverlay(this).apply {
            jarvisTheme = desiredJarvisCursorTheme
            enabled = AutomationControlBus.state.value.cursorEnabled
        }
        screenshotter?.shutdown()
        screenshotter = ReetAccessibilityScreenshotter(this)
        phoneAdapter = ReetMusePhoneAdapter(this)
        emergencyUnsubscribe?.invoke()
        emergencyUnsubscribe = AutomationControlBus.registerEmergencyHook {
            cursorOverlay?.clear()
        }
        AutomationControlBus.reportAccessibilityState(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        lastEventUptimeMs = android.os.SystemClock.uptimeMillis()
        val pkg = event.packageName?.toString()?.trim().orEmpty()
        val cls = event.className?.toString()?.trim().orEmpty()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg.isNotEmpty() && pkg != packageName) {
                    lastObservedPackage = pkg
                    if (cls.isNotEmpty() && !cls.startsWith("android.widget.") && !cls.startsWith("android.view.")) {
                        lastObservedActivity = cls
                    }
                    val sens = SensitiveScreenDetector.assess(
                        packageName = pkg,
                        activityClass = cls,
                    )
                    if (sens.isSensitive &&
                        AutomationControlBus.state.value.status == com.reet.reetu2.agent.AutomationStatus.ACTING
                    ) {
                        cursorOverlay?.clear()
                        AutomationControlBus.pause("Sensitive screen ($pkg) detected — automation paused.")
                    }
                }
                bumpUiEvent()
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            -> {
                if (pkg.isNotEmpty() && pkg != packageName && lastObservedPackage.isBlank()) {
                    lastObservedPackage = pkg
                }
                bumpUiEvent()
            }
        }
    }

    override fun onInterrupt() {
        cursorOverlay?.clear()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardownServiceComponents()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardownServiceComponents()
        super.onDestroy()
    }

    private fun teardownServiceComponents() {
        emergencyUnsubscribe?.invoke()
        emergencyUnsubscribe = null
        cursorOverlay?.clear()
        cursorOverlay = null
        screenshotter?.shutdown()
        screenshotter = null
        phoneAdapter = null
        if (instance === this) {
            instance = null
        }
        AutomationControlBus.reportAccessibilityState(false)
    }

    companion object {
        @Volatile
        private var instance: ReetAccessibilityService? = null

        @Volatile
        private var desiredJarvisCursorTheme: Boolean = false

        @Volatile
        private var lastIndexedCoords: List<Pair<Float, Float>> = emptyList()

        fun isEnabled(): Boolean = instance != null

        fun setAgentCursorTheme(jarvis: Boolean, enabled: Boolean = AutomationControlBus.state.value.cursorEnabled) {
            desiredJarvisCursorTheme = jarvis
            AutomationControlBus.setCursorEnabled(enabled)
            instance?.cursorOverlay?.let {
                it.jarvisTheme = jarvis
                it.enabled = enabled
            }
        }

        fun phoneAdapter(): ReetMusePhoneAdapter? = instance?.phoneAdapter

        fun hasImeInputAccess(): Boolean {
            val svc = instance ?: return false
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && svc.inputMethod != null
        }

        suspend fun awaitSettled(sinceUptimeMs: Long): Boolean {
            val svc = instance ?: return false
            return SettleEngine.waitForQuiet(
                lastEventMs = { svc.lastEventUptimeMs },
                clock = AndroidMuseClock,
                actionMs = sinceUptimeMs,
            )
        }

        suspend fun readMuseSnapshot(): MuseScreenSnapshot? {
            val adapter = phoneAdapter() ?: return null
            return adapter.snapshot()
        }

        suspend fun captureSafeScreenshot(
            quality: Double = 0.65,
            maxSide: Int = 768,
        ): MuseScreenshotResult {
            val adapter = phoneAdapter() ?: return MuseScreenshotResult.Unavailable("accessibility_off")
            if (AutomationControlBus.isPaused()) return MuseScreenshotResult.Unavailable("paused")
            return adapter.screenshot(maxSide = maxSide, quality = quality)
        }

        suspend fun performKeyAction(keyName: String): String {
            val svc = instance ?: return notEnabledMessage()
            if (AutomationControlBus.isPaused()) return "Automation paused hai."
            val action = KeyMapEngine.resolve(keyName) ?: return KeyMapEngine.unsupportedMessage(keyName)
            val entry = MuseTextEntryDriver(svc)
            val focused = entry.focused()
            val via = MuseGlobalKeyDriver.press(svc, entry, action, focused)
                ?: return "Key '$keyName' is not available on this screen (focus a text field if needed)."
            return "Pressed key '$keyName' (via $via)."
        }

        @Volatile
        private var lastIndexedNodes: List<IndexedNode> = emptyList()

        @Volatile
        private var lastObservedPackage: String = ""

        @Volatile
        private var lastObservedActivity: String = ""

        private val uiEventCounter = AtomicLong(0L)
        private val uiEventSeqFlow = MutableStateFlow(0L)

        private fun bumpUiEvent() {
            uiEventSeqFlow.value = uiEventCounter.incrementAndGet()
        }

        fun currentUiEventSeq(): Long = uiEventCounter.get()

        suspend fun awaitUiTransition(sinceSeq: Long, timeoutMs: Long = 1_300L): Boolean {
            if (uiEventCounter.get() > sinceSeq) return true
            val matched = withTimeoutOrNull(timeoutMs.coerceIn(150L, 4_000L)) {
                uiEventSeqFlow.first { it > sinceSeq }
                true
            }
            return matched == true
        }

        data class SensitivityContext(
            val packageName: String,
            val activityClass: String,
            val hasPasswordField: Boolean,
            val hasSecureWindow: Boolean,
            val visibleLabels: List<String>,
        )

        fun inspectSensitivityContext(): SensitivityContext? {
            val svc = instance ?: return null
            val roots = allWindowRoots(svc, includeIme = true)
            if (roots.isEmpty()) return null
            val pkg = roots.firstOrNull()?.packageName?.toString().orEmpty().ifBlank { lastObservedPackage }
            val labels = mutableListOf<String>()
            var hasPassword = false
            for (root in roots) {
                if (scanSensitivity(root, labels, depth = 0)) {
                    hasPassword = true
                }
            }
            return SensitivityContext(
                packageName = pkg,
                activityClass = lastObservedActivity,
                hasPasswordField = hasPassword,
                hasSecureWindow = false,
                visibleLabels = labels,
            )
        }

        private fun scanSensitivity(
            node: AccessibilityNodeInfo,
            labels: MutableList<String>,
            depth: Int,
        ): Boolean {
            if (depth > 14) return false
            var foundPass = node.isPassword
            if (node.isVisibleToUser && labels.size < 40) {
                node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { labels.add(it.take(80)) }
                node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { labels.add(it.take(80)) }
                node.hintText?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { labels.add(it.take(80)) }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                if (scanSensitivity(child, labels, depth + 1)) foundPass = true
            }
            return foundPass
        }

        fun launchActivity(intent: Intent): Boolean {
            val svc = instance ?: return false
            val launchIntent = Intent(intent).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val piStarted = runCatching {
                    val creatorBundle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                        android.app.ActivityOptions.makeBasic()
                            .setPendingIntentCreatorBackgroundActivityStartMode(
                                android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                            )
                            .toBundle()
                    } else {
                        null
                    }
                    val pi = android.app.PendingIntent.getActivity(
                        svc,
                        (android.os.SystemClock.elapsedRealtime() and 0x7FFF).toInt(),
                        launchIntent,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
                        creatorBundle,
                    )
                    val senderBundle = android.app.ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                        )
                        .toBundle()
                    pi.send(svc, 0, null, null, null, null, senderBundle)
                    true
                }.getOrDefault(false)
                if (piStarted) return true
            }
            return runCatching {
                svc.startActivity(launchIntent)
                true
            }.getOrDefault(false)
        }

        fun labelForNodeIndex(index: Int): String? =
            lastIndexedNodes.getOrNull(index)?.label

        fun openAccessibilitySettings(context: Context): String {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return "Opened Accessibility Settings. Turn ON 'Reetu2.0 Phone Assistant' to enable screen touch, typing & UI control."
        }

        fun performGlobal(action: String): String {
            val svc = instance ?: return notEnabledMessage()
            val code = when (action.trim().lowercase(Locale.ROOT)) {
                "back" -> GLOBAL_ACTION_BACK
                "home" -> GLOBAL_ACTION_HOME
                "recents", "recent" -> GLOBAL_ACTION_RECENTS
                "notifications", "notification" -> GLOBAL_ACTION_NOTIFICATIONS
                "quick_settings", "quicksettings" -> GLOBAL_ACTION_QUICK_SETTINGS
                "screenshot" -> GLOBAL_ACTION_TAKE_SCREENSHOT
                "lock", "lock_screen" -> GLOBAL_ACTION_LOCK_SCREEN
                "power_dialog", "power" -> GLOBAL_ACTION_POWER_DIALOG
                else -> return "Unsupported global action '$action'."
            }
            val ok = svc.performGlobalAction(code)
            return if (ok) "Performed system action: $action." else "System declined action: $action."
        }

        fun observeScreen(maxItems: Int = 55): ScreenObservation? {
            val svc = instance ?: return null
            val displayHelper = DisplayMetricsHelper(svc.applicationContext)
            val density = displayHelper.density()
            val museSnap = runCatching { MuseScreenTreeReader(svc, displayHelper).read() }.getOrNull()
            if (museSnap != null && museSnap.items.isNotEmpty()) {
                val capped = museSnap.items.take(maxItems)
                val indexed = capped.map { item ->
                    val role = when {
                        item.password -> "password"
                        item.className.contains("ProgressBar", ignoreCase = true) -> "loading"
                        item.editable -> "input"
                        item.clickable -> "button"
                        item.scrollable -> "list"
                        else -> "text"
                    }
                    IndexedNode(
                        roleTag = role,
                        label = item.text.replace("\"", "'").take(120),
                        centerX = (item.centerX * density).toFloat(),
                        centerY = (item.centerY * density).toFloat(),
                        resourceId = item.resourceId,
                        className = item.className,
                        clickable = item.clickable,
                        editable = item.editable,
                        scrollable = item.scrollable,
                        checked = item.checked,
                        enabled = item.enabled,
                        password = item.password,
                        width = (item.width * density).toInt(),
                        height = (item.height * density).toInt(),
                    )
                }
                lastIndexedNodes = indexed
                lastIndexedCoords = indexed.map { it.centerX to it.centerY }
                val pkg = museSnap.packageName.orEmpty().ifBlank { lastObservedPackage }
                val elements = indexed.mapIndexed { idx, item ->
                    UIElementInfo(
                        index = idx,
                        roleTag = item.roleTag,
                        label = item.label,
                        resourceId = item.resourceId,
                        className = item.className,
                        clickable = item.clickable,
                        editable = item.editable,
                        scrollable = item.scrollable,
                        checked = item.checked,
                        enabled = item.enabled,
                        password = item.password,
                        centerX = item.centerX,
                        centerY = item.centerY,
                        width = item.width,
                        height = item.height,
                    )
                }
                val hasLoading = indexed.any {
                    it.className.contains("ProgressBar", ignoreCase = true) ||
                        it.label.contains("loading", ignoreCase = true) ||
                        it.label.contains("buffering", ignoreCase = true)
                }
                val errorNode = indexed.firstOrNull {
                    !it.password && Regex(
                        """\b(?:something went wrong|not responding|couldn't connect|no internet|try again|network error|failed to load)\b""",
                        RegexOption.IGNORE_CASE,
                    ).containsMatchIn(it.label)
                }
                return ScreenObservation(
                    packageName = pkg,
                    activityClass = if (pkg == lastObservedPackage) lastObservedActivity else "",
                    timestampMs = System.currentTimeMillis(),
                    uiEventSeq = uiEventCounter.get(),
                    elements = elements,
                    hasLoadingIndicator = hasLoading,
                    hasErrorDialog = errorNode != null,
                    errorSnippet = errorNode?.label.orEmpty(),
                    hasPasswordField = indexed.any { it.password },
                    hasSecureWindow = false,
                )
            }
            val roots = allWindowRoots(svc, includeIme = false)
            if (roots.isEmpty()) return null
            val pkg = roots.firstOrNull()?.packageName?.toString().orEmpty().ifBlank { lastObservedPackage }
            val items = collectAllIndexedNodes(roots, maxItems)
            lastIndexedNodes = items
            lastIndexedCoords = items.map { it.centerX to it.centerY }
            val elements = items.mapIndexed { idx, item ->
                UIElementInfo(
                    index = idx,
                    roleTag = item.roleTag,
                    label = item.label,
                    resourceId = item.resourceId,
                    className = item.className,
                    clickable = item.clickable,
                    editable = item.editable,
                    scrollable = item.scrollable,
                    checked = item.checked,
                    enabled = item.enabled,
                    password = item.password,
                    centerX = item.centerX,
                    centerY = item.centerY,
                    width = item.width,
                    height = item.height,
                )
            }
            val hasLoading = items.any {
                it.className.contains("ProgressBar", ignoreCase = true) ||
                    it.label.contains("loading", ignoreCase = true) ||
                    it.label.contains("buffering", ignoreCase = true)
            }
            val errorNode = items.firstOrNull {
                !it.password && Regex(
                    """\b(?:something went wrong|not responding|couldn't connect|no internet|try again|network error|failed to load)\b""",
                    RegexOption.IGNORE_CASE,
                ).containsMatchIn(it.label)
            }
            return ScreenObservation(
                packageName = pkg,
                activityClass = if (pkg == lastObservedPackage) lastObservedActivity else "",
                timestampMs = System.currentTimeMillis(),
                uiEventSeq = uiEventCounter.get(),
                elements = elements,
                hasLoadingIndicator = hasLoading,
                hasErrorDialog = errorNode != null,
                errorSnippet = errorNode?.label.orEmpty(),
                hasPasswordField = items.any { it.password },
                hasSecureWindow = false,
            )
        }

        fun readCurrentScreen(maxItems: Int = 55): String {
            if (instance == null) return notEnabledMessage()
            val observation = observeScreen(maxItems) ?: return "No readable active window right now."
            return observation.toPromptSummary(maxItems)
        }

        suspend fun tapNodeByIndex(index: Int, longPress: Boolean = false): String {
            val svc = instance ?: return notEnabledMessage()
            val previousNodes = lastIndexedNodes
            val prev = previousNodes.getOrNull(index)
                ?: return "No UI element at index [$index]. Read the screen first."

            val roots = allWindowRoots(svc, includeIme = false)
            val refreshed = if (roots.isNotEmpty()) collectAllIndexedNodes(roots, maxItems = 50) else emptyList()
            if (refreshed.isNotEmpty()) {
                lastIndexedNodes = refreshed
                lastIndexedCoords = refreshed.map { it.centerX to it.centerY }
                val sameIndex = refreshed.getOrNull(index)
                val target = when {
                    sameIndex != null && sameIndex.label == prev.label -> sameIndex
                    prev.label.isNotBlank() && prev.label != "(empty input)" ->
                        refreshed
                            .filter { it.label == prev.label && it.roleTag == prev.roleTag }
                            .minByOrNull { abs(it.centerX - prev.centerX) + abs(it.centerY - prev.centerY) }
                            ?: refreshed
                                .filter { it.label == prev.label }
                                .minByOrNull { abs(it.centerX - prev.centerX) + abs(it.centerY - prev.centerY) }
                    else -> sameIndex
                }
                if (target == null) {
                    return "UI element [$index] ('${prev.label}') screen par ab nahi dikh raha — read_screen dobara chalao."
                }
                return tapCoordinates(target.centerX, target.centerY, longPress = longPress)
            }
            return tapCoordinates(prev.centerX, prev.centerY, longPress = longPress)
        }

        suspend fun tapRegion(region: String): String {
            val svc = instance ?: return notEnabledMessage()
            val bounds = screenBounds(svc)
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            val (rx, ry) = when (region.trim().lowercase(Locale.ROOT)) {
                "top" -> 0.5f to 0.18f
                "bottom" -> 0.5f to 0.82f
                "left" -> 0.16f to 0.5f
                "right" -> 0.84f to 0.5f
                "top_right" -> 0.86f to 0.12f
                "top_left" -> 0.14f to 0.12f
                "bottom_right" -> 0.86f to 0.88f
                "bottom_left" -> 0.14f to 0.88f
                else -> 0.5f to 0.5f
            }
            return tapCoordinates(w * rx, h * ry)
        }

        suspend fun tapCoordinates(
            x: Float,
            y: Float,
            longPress: Boolean = false,
            doubleTap: Boolean = false,
            longPressDurationMs: Long = 650L,
        ): String {
            val svc = instance ?: return notEnabledMessage()
            val safeX = x.coerceAtLeast(1f)
            val safeY = y.coerceAtLeast(1f)
            val builder = GestureDescription.Builder()
            val holdMs = when {
                longPress -> longPressDurationMs.coerceIn(100L, 2_000L)
                else -> 55L
            }
            builder.addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(safeX, safeY) }, 0L, holdMs))
            var secondOffset = 0L
            if (doubleTap && !longPress) {
                secondOffset = holdMs + 100L
                builder.addStroke(
                    GestureDescription.StrokeDescription(Path().apply { moveTo(safeX, safeY) }, secondOffset, holdMs),
                )
            }
            val ok = dispatchGestureAwaiting(svc, builder.build())
            if (ok) {
                svc.cursorOverlay?.tap(
                    xPx = safeX,
                    yPx = safeY,
                    holdMs = if (doubleTap) secondOffset + holdMs else holdMs,
                    secondTapOffsetMs = secondOffset,
                )
            }
            return if (ok) {
                when {
                    longPress -> "Long-pressed screen at (${safeX.toInt()}, ${safeY.toInt()})."
                    doubleTap -> "Double-tapped screen at (${safeX.toInt()}, ${safeY.toInt()})."
                    else -> "Touched screen at (${safeX.toInt()}, ${safeY.toInt()})."
                }
            } else {
                "Screen touch gesture failed."
            }
        }

        suspend fun swipeDirection(direction: String): String {
            val svc = instance ?: return notEnabledMessage()
            val bounds = screenBounds(svc)
            val cx = bounds.width() * 0.5f
            val cy = bounds.height() * 0.5f
            return when (direction.trim().lowercase(Locale.ROOT)) {
                "up" -> swipeGesture(cx, bounds.height() * 0.72f, cx, bounds.height() * 0.22f)
                "down" -> swipeGesture(cx, bounds.height() * 0.28f, cx, bounds.height() * 0.78f)
                "left" -> swipeGesture(bounds.width() * 0.82f, cy, bounds.width() * 0.18f, cy)
                "right" -> swipeGesture(bounds.width() * 0.18f, cy, bounds.width() * 0.82f, cy)
                else -> swipeGesture(cx, bounds.height() * 0.72f, cx, bounds.height() * 0.25f)
            }
        }

        suspend fun swipeGesture(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            durationMs: Long = 280L,
        ): String {
            val svc = instance ?: return notEnabledMessage()
            val ok = dispatchSwipe(
                svc = svc,
                x1 = x1.coerceAtLeast(1f),
                y1 = y1.coerceAtLeast(1f),
                x2 = x2.coerceAtLeast(1f),
                y2 = y2.coerceAtLeast(1f),
                durationMs = durationMs.coerceIn(60L, 2000L),
            )
            return if (ok) {
                svc.cursorOverlay?.swipe(
                    fromXPx = x1.coerceAtLeast(1f),
                    fromYPx = y1.coerceAtLeast(1f),
                    toXPx = x2.coerceAtLeast(1f),
                    toYPx = y2.coerceAtLeast(1f),
                    durationMs = durationMs.coerceIn(90L, 2000L),
                )
                "Swiped (${x1.toInt()},${y1.toInt()}) -> (${x2.toInt()},${y2.toInt()})."
            } else {
                "Swipe gesture failed."
            }
        }

        suspend fun clickByText(labelQuery: String, longPress: Boolean = false): String {
            val svc = instance ?: return notEnabledMessage()
            val query = labelQuery.trim()
            if (query.isEmpty()) return "Specify button or text to touch."
            val roots = allWindowRoots(svc, includeIme = false)
            if (roots.isEmpty()) return "No active screen available to touch."
            val matchNode = roots.firstNotNullOfOrNull { findMatchingNode(it, query, depth = 0) }
                ?: run {
                    // Fallback to semantic UIElementResolver across indexed elements (handles resourceId & multi-word tokens).
                    val obs = observeScreen(60)
                    val best = obs?.elements?.let { UIElementResolver.resolveBest(it, query) }
                    if (best != null && best.hasValidBounds) {
                        val tapRes = tapCoordinates(best.centerX, best.centerY, longPress = longPress)
                        return if (tapRes.startsWith("Touched") || tapRes.startsWith("Long-pressed")) {
                            if (longPress) "Touched '${best.label}' (long-press) on screen."
                            else "Touched '${best.label}' on screen."
                        } else {
                            tapRes
                        }
                    }
                    return "No visible item found matching '$query' on current screen."
                }
            val clickable = findClickableAncestor(matchNode)
            val targetLabel = matchNode.text?.toString()
                ?: matchNode.contentDescription?.toString()
                ?: query
            val targetRect = Rect().also(matchNode::getBoundsInScreen)

            if (longPress) {
                val longClicked = clickable?.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) ?: false
                if (longClicked) {
                    if (!targetRect.isEmpty) svc.cursorOverlay?.tap(targetRect.exactCenterX(), targetRect.exactCenterY(), 650L)
                    return "Touched '$targetLabel' (long-press) on screen."
                }
                return if (!targetRect.isEmpty) {
                    tapCoordinates(targetRect.exactCenterX(), targetRect.exactCenterY(), longPress = true)
                } else {
                    "Found '$targetLabel' but it could not be long-pressed."
                }
            }

            val clicked = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
            if (clicked) {
                if (!targetRect.isEmpty) svc.cursorOverlay?.tap(targetRect.exactCenterX(), targetRect.exactCenterY(), 55L)
                return "Touched '$targetLabel' on screen."
            }

            if (!targetRect.isEmpty) {
                return tapCoordinates(targetRect.exactCenterX(), targetRect.exactCenterY())
            }
            val longClickFallback = clickable?.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) ?: false
            return if (longClickFallback) {
                "Touched '$targetLabel' on screen."
            } else {
                "Found '$targetLabel' but it could not be clicked."
            }
        }

        suspend fun scrollScreen(direction: String): String {
            val svc = instance ?: return notEnabledMessage()
            val down = !direction.trim().equals("up", ignoreCase = true)
            val roots = allWindowRoots(svc, includeIme = false)
            val scrollable = roots.firstNotNullOfOrNull { findBestVerticalScrollable(it) }
            if (scrollable != null) {
                val action = if (down) {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
                if (scrollable.performAction(action)) {
                    return "Scrolled ${if (down) "down" else "up"}."
                }
            }
            return swipeDirection(if (down) "up" else "down")
        }

        /**
         * Injects text into the active input field using MuseDive's 3-tier verified strategy
         * (`set_text` -> sensitive `paste` -> API 33 `InputMethod.CurrentInputConnection`)
         * with read-back verification and password-field protection.
         */
        suspend fun typeIntoActiveField(
            text: String,
            submitAfter: Boolean = false,
            append: Boolean = false,
            targetQuery: String = "",
            targetIndex: Int? = null,
            method: String = "auto",
            clear: Boolean = false,
        ): String {
            val svc = instance ?: return notEnabledMessage()
            val roots = allWindowRoots(svc, includeIme = false)
            if (roots.isEmpty()) return "No active screen available."

            if (targetIndex != null) {
                tapNodeByIndex(targetIndex)
                delay(180L)
            } else if (targetQuery.isNotBlank()) {
                val obs = observeScreen(60)
                val matched = obs?.elements?.let {
                    UIElementResolver.resolveBest(it, targetQuery, requireEditable = true)
                        ?: UIElementResolver.resolveBest(it, targetQuery)
                }
                if (matched != null && matched.hasValidBounds) {
                    tapCoordinates(matched.centerX, matched.centerY)
                    delay(180L)
                }
            }

            val entry = MuseTextEntryDriver(svc)
            val adapter = svc.phoneAdapter ?: ReetMusePhoneAdapter(svc)
            val typer = TextTyperEngine(adapter, AndroidMuseClock)
            val focusedField = typer.focused()
                ?: return "No active text box / keyboard target found on screen."

            if (focusedField.password) {
                return "Blocked: cannot type into password fields for security."
            }

            val replaceAll = clear || !append
            val chain = TextTypeMethod.chain(method, adapter.readiness().imeAccess)
                ?: listOf(TextTypeMethod.SET_TEXT, TextTypeMethod.PASTE)
            val outcome = typer.type(
                start = focusedField,
                text = text,
                methods = chain,
                clear = replaceAll,
            )

            if (!outcome.committed) {
                val stageHint = outcome.stage ?: "insert"
                return if (outcome.maskedPassword) {
                    "Blocked: this password field already has text; manual entry required."
                } else {
                    "Active input box did not confirm automated text ($stageHint)."
                }
            }
            if (!submitAfter) {
                return "Typed text into active input box (verified via ${outcome.method?.wire ?: "set_text"})."
            }

            val refreshed = entry.reread(focusedField) ?: focusedField
            val imeVia = entry.enter(refreshed)
            if (imeVia != null) {
                return "Typed text into active box and submitted ($imeVia)."
            }
            val focusedNode = refreshed.ref as? AccessibilityNodeInfo
            val submitted = triggerSubmit(svc, focusedNode)
            return if (submitted) {
                "Typed text into active box and submitted."
            } else {
                "Typed text into active box (tap Send if needed)."
            }
        }

        fun pressSendOrEnter(): String {
            val svc = instance ?: return notEnabledMessage()
            val roots = allWindowRoots(svc, includeIme = false)
            if (roots.isEmpty()) return "No active screen available."
            val focused = roots.firstNotNullOfOrNull { it.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }
                ?: roots.firstNotNullOfOrNull { findEditableNode(it, depth = 0) }
            return if (triggerSubmit(svc, focused)) {
                "Submitted active input / clicked Send."
            } else {
                "No Send button or IME action found on current screen."
            }
        }

        data class QuickTileAttempt(
            val serviceEnabled: Boolean,
            val tileFound: Boolean,
            val tapped: Boolean,
            val preStateOn: Boolean?,
            val postStateOn: Boolean?,
            val tileLabel: String = "",
            val message: String = "",
        )

        /**
         * Guided Quick Settings tile toggle across multi-window SystemUI / ColorOS panels:
         * checks page 1, swipes horizontally to page 2 if missing, reads non-checkable/SSID states,
         * taps and verifies state, and ALWAYS closes the Quick Settings shade afterwards.
         */
        suspend fun toggleQuickSettingsTile(
            candidateLabels: List<String>,
            desiredOn: Boolean? = null,
        ): QuickTileAttempt {
            val svc = instance ?: return QuickTileAttempt(
                serviceEnabled = false,
                tileFound = false,
                tapped = false,
                preStateOn = null,
                postStateOn = null,
                message = notEnabledMessage(),
            )
            val opened = svc.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            if (!opened) {
                return QuickTileAttempt(
                    serviceEnabled = true,
                    tileFound = false,
                    tapped = false,
                    preStateOn = null,
                    postStateOn = null,
                    message = "Could not open Quick Settings shade.",
                )
            }
            delay(650L)

            var tile = systemAndActiveRoots(svc).firstNotNullOfOrNull { findQuickTileNode(it, candidateLabels) }
            if (tile == null) {
                delay(450L)
                tile = systemAndActiveRoots(svc).firstNotNullOfOrNull { findQuickTileNode(it, candidateLabels) }
            }

            // ColorOS Control Center places tiles like Hotspot/Location on page 2.
            if (tile == null) {
                val bounds = screenBounds(svc)
                val tileStripY = bounds.height() * 0.35f
                dispatchSwipe(
                    svc = svc,
                    x1 = bounds.width() * 0.85f,
                    y1 = tileStripY,
                    x2 = bounds.width() * 0.15f,
                    y2 = tileStripY,
                    durationMs = 260L,
                )
                delay(500L)
                tile = systemAndActiveRoots(svc).firstNotNullOfOrNull { findQuickTileNode(it, candidateLabels) }
            }

            if (tile == null) {
                svc.performGlobalAction(GLOBAL_ACTION_BACK)
                return QuickTileAttempt(
                    serviceEnabled = true,
                    tileFound = false,
                    tapped = false,
                    preStateOn = null,
                    postStateOn = null,
                    message = "Tile not found in Quick Settings.",
                )
            }

            val label = sequenceOf(
                tile.text?.toString(),
                tile.contentDescription?.toString(),
            ).mapNotNull { it?.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
            val preState = readQuickTileStateOn(tile)
            if (desiredOn != null && preState == desiredOn) {
                svc.performGlobalAction(GLOBAL_ACTION_BACK)
                return QuickTileAttempt(
                    serviceEnabled = true,
                    tileFound = true,
                    tapped = false,
                    preStateOn = preState,
                    postStateOn = preState,
                    tileLabel = label,
                    message = "Already in requested state.",
                )
            }

            val clickable = findClickableAncestor(tile)
            var clicked = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            if (!clicked) {
                val rect = Rect()
                tile.getBoundsInScreen(rect)
                if (!rect.isEmpty) {
                    val path = Path().apply {
                        moveTo(rect.exactCenterX().coerceAtLeast(1f), rect.exactCenterY().coerceAtLeast(1f))
                    }
                    val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
                    clicked = dispatchGestureAwaiting(svc, GestureDescription.Builder().addStroke(stroke).build())
                }
            }

            if (!clicked) {
                svc.performGlobalAction(GLOBAL_ACTION_BACK)
                return QuickTileAttempt(
                    serviceEnabled = true,
                    tileFound = true,
                    tapped = false,
                    preStateOn = preState,
                    postStateOn = preState,
                    tileLabel = label,
                    message = "Found tile '$label' but could not tap it.",
                )
            }

            delay(650L)
            val afterTile = systemAndActiveRoots(svc).firstNotNullOfOrNull { findQuickTileNode(it, candidateLabels) }
            val postState = afterTile?.let(::readQuickTileStateOn)
            val verifiedChanged = when {
                desiredOn != null && postState != null -> postState == desiredOn
                desiredOn == null && postState != null && preState != null -> postState != preState
                else -> false
            }
            // Always close Quick Settings shade (even on unverified failure so fallback Settings panel isn't covered).
            svc.performGlobalAction(GLOBAL_ACTION_BACK)

            return QuickTileAttempt(
                serviceEnabled = true,
                tileFound = true,
                tapped = true,
                preStateOn = preState,
                postStateOn = postState,
                tileLabel = label,
                message = if (verifiedChanged) "Toggled '$label'." else "Tapped '$label', state unverified.",
            )
        }

        private fun findQuickTileNode(
            node: AccessibilityNodeInfo,
            candidateLabels: List<String>,
            depth: Int = 0,
        ): AccessibilityNodeInfo? {
            if (depth > 16 || node.isPassword) return null
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (node.isVisibleToUser && !rect.isEmpty) {
                val text = node.text?.toString().orEmpty()
                val desc = node.contentDescription?.toString().orEmpty()
                val stateDesc = node.stateDescription?.toString().orEmpty()
                val resId = node.viewIdResourceName?.substringAfterLast('/').orEmpty()
                val labelMatch = candidateLabels.any { query ->
                    text.contains(query, ignoreCase = true) ||
                        desc.contains(query, ignoreCase = true) ||
                        stateDesc.contains(query, ignoreCase = true)
                }
                val viewIdMatch = (node.isClickable || node.parent?.isClickable == true) &&
                    resId.isNotEmpty() &&
                    candidateLabels.any { query ->
                        val token = query.lowercase(Locale.ROOT).replace("-", "").replace(" ", "_")
                        token.length >= 3 && resId.lowercase(Locale.ROOT).contains(token)
                    }
                if (labelMatch || viewIdMatch) return node
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = findQuickTileNode(child, candidateLabels, depth + 1)
                if (found != null) return found
            }
            return null
        }

        private fun readQuickTileStateOn(node: AccessibilityNodeInfo): Boolean? {
            val clickable = findClickableAncestor(node)
            val candidates = listOfNotNull(
                node.stateDescription?.toString(),
                node.contentDescription?.toString(),
                node.text?.toString(),
                node.parent?.stateDescription?.toString(),
                node.parent?.contentDescription?.toString(),
                clickable?.stateDescription?.toString(),
                clickable?.contentDescription?.toString(),
            )
            for (raw in candidates) {
                val lower = raw.lowercase(Locale.ROOT)
                when {
                    Regex("""\b(?:on|connected|enabled|active|unlocked|चालू)\b""").containsMatchIn(lower) -> return true
                    Regex("""\b(?:off|disconnected|disabled|inactive|बंद)\b""").containsMatchIn(lower) -> return false
                }
            }
            if (node.isCheckable) return node.isChecked
            val parent = node.parent
            if (parent != null && parent.isCheckable) return parent.isChecked
            if (clickable != null && clickable.isCheckable) return clickable.isChecked
            if (node.isSelected || parent?.isSelected == true || clickable?.isSelected == true) return true
            return null
        }

        suspend fun dismissRecentsCard(): String {
            val svc = instance ?: return notEnabledMessage()
            val bounds = screenBounds(svc)
            val cx = bounds.width() * 0.5f
            val ok = dispatchSwipe(
                svc = svc,
                x1 = cx,
                y1 = bounds.height() * 0.58f,
                x2 = cx,
                y2 = bounds.height() * 0.10f,
                durationMs = 220L,
            )
            return if (ok) "Dismissed active card from Recents." else "Could not dismiss card in Recents."
        }

        /** Attempts to tap the first video card inside YouTube search results when autoplay fallback is used. */
        suspend fun clickFirstYouTubeResult(): String {
            val svc = instance ?: return notEnabledMessage()
            val roots = allWindowRoots(svc, includeIme = false)
            val root = roots.firstOrNull() ?: return "No active screen."
            val pkg = root.packageName?.toString().orEmpty()
            if (!pkg.contains("youtube", ignoreCase = true)) {
                return "YouTube is not currently in foreground ($pkg)."
            }
            val bounds = screenBounds(svc)
            val minTop = (bounds.height() * 0.16f).toInt()
            val candidate = findFirstPlayableYouTubeNode(root, minTop, depth = 0)
                ?: return "No playable video item detected yet on YouTube."
            val clickable = findClickableAncestor(candidate)
            val clicked = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            if (clicked) return "Started top YouTube video result."

            val rect = Rect()
            candidate.getBoundsInScreen(rect)
            return if (!rect.isEmpty) {
                tapCoordinates(rect.exactCenterX(), rect.exactCenterY())
            } else {
                "Could not tap YouTube video item."
            }
        }

        private fun allWindowRoots(
            svc: ReetAccessibilityService,
            includeIme: Boolean,
        ): List<AccessibilityNodeInfo> {
            val seenIds = mutableSetOf<Int>()
            val out = mutableListOf<AccessibilityNodeInfo>()
            val ownPkg = svc.packageName
            val windows = runCatching { svc.windows }.getOrNull().orEmpty()
            val selfOverlayWindowIds = windows
                .filter { win ->
                    win.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY ||
                        (win.root?.packageName?.toString() == ownPkg &&
                            (win.type != AccessibilityWindowInfo.TYPE_APPLICATION || (!win.isActive && !win.isFocused)))
                }
                .map { it.id }
                .toSet()

            svc.rootInActiveWindow?.let { root ->
                if (root.windowId !in selfOverlayWindowIds && seenIds.add(root.windowId)) {
                    out.add(root)
                }
            }
            val candidateWindows = windows
                .filter { win ->
                    win.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY &&
                        win.id !in selfOverlayWindowIds &&
                        (includeIme || win.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD)
                }
                .sortedByDescending { it.layer }
            for (win in candidateWindows) {
                val root = win.root ?: continue
                if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION &&
                    root.packageName?.toString() == ownPkg
                ) {
                    continue
                }
                if (seenIds.add(root.windowId)) {
                    out.add(root)
                }
            }
            if (out.isEmpty()) {
                svc.rootInActiveWindow?.let { root ->
                    if (seenIds.add(root.windowId)) out.add(root)
                }
            }
            return out
        }

        private fun systemAndActiveRoots(svc: ReetAccessibilityService): List<AccessibilityNodeInfo> {
            val seenIds = mutableSetOf<Int>()
            val out = mutableListOf<AccessibilityNodeInfo>()
            val windows = runCatching { svc.windows }.getOrNull().orEmpty()
                .filter { it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                .sortedWith(
                    compareByDescending<AccessibilityWindowInfo> {
                        it.type == AccessibilityWindowInfo.TYPE_SYSTEM
                    }.thenByDescending { it.isActive },
                )
            for (win in windows) {
                val root = win.root ?: continue
                if (seenIds.add(root.windowId)) out.add(root)
            }
            svc.rootInActiveWindow?.let { root ->
                if (seenIds.add(root.windowId)) out.add(root)
            }
            return out
        }

        private fun collectAllIndexedNodes(
            roots: List<AccessibilityNodeInfo>,
            maxItems: Int,
        ): List<IndexedNode> {
            val items = mutableListOf<IndexedNode>()
            for (root in roots) {
                if (items.size >= maxItems) break
                collectIndexedNodes(root, items, maxItems, depth = 0)
            }
            return items
        }

        private fun triggerSubmit(svc: ReetAccessibilityService, focused: AccessibilityNodeInfo?): Boolean {
            if (focused != null) {
                val imeEnter = AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id
                if (focused.performAction(imeEnter)) return true
            }
            val labels = listOf("Send", "Search", "Go", "Done", "Submit")
            val roots = allWindowRoots(svc, includeIme = false)
            for (root in roots) {
                for (label in labels) {
                    val match = findMatchingNode(root, label, depth = 0)
                    if (match != null) {
                        val clickable = findClickableAncestor(match)
                        if (clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
                            return true
                        }
                    }
                }
            }
            return false
        }

        private fun findFirstPlayableYouTubeNode(
            node: AccessibilityNodeInfo,
            minTop: Int,
            depth: Int,
        ): AccessibilityNodeInfo? {
            if (depth > 18) return null
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val desc = node.contentDescription?.toString().orEmpty()
            val text = node.text?.toString().orEmpty()
            val combined = "$text $desc".trim()
            if (
                node.isClickable &&
                node.isVisibleToUser &&
                !rect.isEmpty &&
                rect.top >= minTop &&
                rect.height() >= 110 &&
                combined.length >= 12 &&
                !combined.startsWith("Ad ", ignoreCase = true) &&
                !combined.contains("Sponsored", ignoreCase = true) &&
                !combined.equals("Search YouTube", ignoreCase = true)
            ) {
                return node
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = findFirstPlayableYouTubeNode(child, minTop, depth + 1)
                if (found != null) return found
            }
            return null
        }

        private fun screenBounds(svc: ReetAccessibilityService): Rect {
            val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val rect = wm.currentWindowMetrics.bounds
            return if (rect.width() > 0 && rect.height() > 0) rect else Rect(0, 0, 1080, 2400)
        }

        private suspend fun dispatchSwipe(
            svc: ReetAccessibilityService,
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            durationMs: Long = 280L,
        ): Boolean {
            val path = Path().apply {
                moveTo(x1, y1)
                lineTo(x2, y2)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            return dispatchGestureAwaiting(svc, gesture)
        }

        private suspend fun dispatchGestureAwaiting(
            svc: ReetAccessibilityService,
            gesture: GestureDescription,
            timeoutMs: Long = 2_500L,
        ): Boolean = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val callback = object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                }
                val handler = Handler(Looper.getMainLooper())
                val dispatched = runCatching {
                    svc.dispatchGesture(gesture, callback, handler)
                }.getOrDefault(false)
                if (!dispatched && cont.isActive) {
                    cont.resume(false)
                }
            }
        } ?: false

        private data class IndexedNode(
            val roleTag: String,
            val label: String,
            val centerX: Float,
            val centerY: Float,
            val resourceId: String = "",
            val className: String = "",
            val clickable: Boolean = false,
            val editable: Boolean = false,
            val scrollable: Boolean = false,
            val checked: Boolean? = null,
            val enabled: Boolean = true,
            val password: Boolean = false,
            val width: Int = 0,
            val height: Int = 0,
        )

        private fun collectIndexedNodes(
            node: AccessibilityNodeInfo,
            out: MutableList<IndexedNode>,
            maxItems: Int,
            depth: Int,
        ) {
            if (depth > 16 || out.size >= maxItems) return
            if (node.isPassword) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (node.isVisibleToUser && !rect.isEmpty) {
                    out.add(
                        IndexedNode(
                            roleTag = "password",
                            label = "[password hidden]",
                            centerX = rect.exactCenterX(),
                            centerY = rect.exactCenterY(),
                            resourceId = node.viewIdResourceName?.substringAfterLast('/').orEmpty(),
                            className = node.className?.toString().orEmpty(),
                            editable = node.isEditable,
                            enabled = node.isEnabled,
                            password = true,
                            width = rect.width(),
                            height = rect.height(),
                        ),
                    )
                }
                return
            }
            val label = sequenceOf(
                node.text?.toString(),
                node.contentDescription?.toString(),
                node.hintText?.toString(),
            )
                .mapNotNull { it?.trim() }
                .firstOrNull { it.isNotEmpty() }
            val clsName = node.className?.toString().orEmpty()
            val isProgress = clsName.contains("ProgressBar", ignoreCase = true)
            if (node.isVisibleToUser && (label != null || node.isEditable || node.isClickable || isProgress)) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (!rect.isEmpty && (label != null || node.isEditable || isProgress)) {
                    val role = when {
                        isProgress -> "loading"
                        node.isEditable -> "input"
                        node.isClickable -> "button"
                        node.isScrollable -> "list"
                        else -> "text"
                    }
                    out.add(
                        IndexedNode(
                            roleTag = role,
                            label = (label ?: if (isProgress) "Loading" else "(empty input)").replace("\"", "'").take(80),
                            centerX = rect.exactCenterX(),
                            centerY = rect.exactCenterY(),
                            resourceId = node.viewIdResourceName?.substringAfterLast('/').orEmpty(),
                            className = clsName,
                            clickable = node.isClickable || node.parent?.isClickable == true,
                            editable = node.isEditable,
                            scrollable = node.isScrollable,
                            checked = if (node.isCheckable) node.isChecked else null,
                            enabled = node.isEnabled,
                            password = false,
                            width = rect.width(),
                            height = rect.height(),
                        ),
                    )
                }
            }
            for (i in 0 until node.childCount) {
                if (out.size >= maxItems) break
                val child = node.getChild(i) ?: continue
                collectIndexedNodes(child, out, maxItems, depth + 1)
            }
        }

        private fun findMatchingNode(
            node: AccessibilityNodeInfo,
            query: String,
            depth: Int,
        ): AccessibilityNodeInfo? {
            if (depth > 16 || node.isPassword) return null
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (node.isVisibleToUser && !rect.isEmpty) {
                val text = node.text?.toString().orEmpty()
                val desc = node.contentDescription?.toString().orEmpty()
                if (text.contains(query, ignoreCase = true) || desc.contains(query, ignoreCase = true)) {
                    return node
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = findMatchingNode(child, query, depth + 1)
                if (found != null) return found
            }
            return null
        }

        private fun findClickableAncestor(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            var cur = node
            var steps = 0
            while (cur != null && steps < 6) {
                if (cur.isClickable) return cur
                cur = cur.parent
                steps++
            }
            return node
        }

        private fun findBestVerticalScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Int>>()
            collectScrollables(root, depth = 0, out = candidates)
            return candidates.maxByOrNull { it.second }?.first
        }

        private fun collectScrollables(
            node: AccessibilityNodeInfo,
            depth: Int,
            out: MutableList<Pair<AccessibilityNodeInfo, Int>>,
        ) {
            if (depth > 16) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (node.isScrollable && node.isVisibleToUser && !rect.isEmpty) {
                val actions = node.actionList.orEmpty().map { it.id }.toSet()
                val supportsVertical = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id in actions ||
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id in actions
                val supportsHorizontalOnly = !supportsVertical && (
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.id in actions ||
                        AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.id in actions
                    )
                val cls = node.className?.toString().orEmpty()
                val isHorizontalClass = cls.contains("HorizontalScrollView", ignoreCase = true) ||
                    cls.contains("ViewPager", ignoreCase = true) ||
                    cls.contains("TabLayout", ignoreCase = true)
                if (!supportsHorizontalOnly && !isHorizontalClass) {
                    var score = rect.height()
                    if (supportsVertical) score += 2_000
                    if (rect.height() >= rect.width()) score += 1_000
                    out.add(node to score)
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                collectScrollables(child, depth + 1, out)
            }
        }

        private fun findEditableNode(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
            if (depth > 14 || node.isPassword) return null
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (node.isEditable && node.isVisibleToUser && !rect.isEmpty) return node
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = findEditableNode(child, depth + 1)
                if (found != null) return found
            }
            return null
        }

        private fun notEnabledMessage(): String =
            "Accessibility Service is OFF. Enable 'Reetu2.0 Phone Assistant' in Settings → Permissions, System & Data → Permissions & System Access."
    }
}
