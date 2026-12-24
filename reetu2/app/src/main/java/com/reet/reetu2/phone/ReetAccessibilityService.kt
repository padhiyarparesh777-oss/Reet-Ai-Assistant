package com.reet.reetu2.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import java.util.Locale

class ReetAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Screen reads are performed on demand via rootInActiveWindow.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: ReetAccessibilityService? = null

        @Volatile
        private var lastIndexedCoords: List<Pair<Float, Float>> = emptyList()

        fun isEnabled(): Boolean = instance != null

        fun openAccessibilitySettings(context: Context): String {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return "Opened Accessibility Settings. Turn ON 'Reetu2.0 Phone Assistant' to enable screen touch, typing & UI control."
        }

        fun performGlobal(action: String): String {
            val svc = instance ?: return notEnabledMessage()
            val code = when (action.trim().lowercase()) {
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

        fun readCurrentScreen(maxItems: Int = 50): String {
            val svc = instance ?: return notEnabledMessage()
            val root = svc.rootInActiveWindow ?: return "No readable active window right now."
            val pkg = root.packageName?.toString().orEmpty()
            val items = mutableListOf<IndexedNode>()
            collectIndexedNodes(root, items, maxItems, depth = 0)
            lastIndexedCoords = items.map { it.centerX to it.centerY }
            return if (items.isEmpty()) {
                "Active app: $pkg (no visible UI elements detected)."
            } else {
                val lines = items.mapIndexed { idx, item ->
                    "[$idx] (${item.roleTag}) \"${item.label}\" @(${item.centerX.toInt()},${item.centerY.toInt()})"
                }
                "Active app: $pkg\nScreen elements:\n" + lines.joinToString("\n")
            }
        }

        fun tapNodeByIndex(index: Int): String {
            instance ?: return notEnabledMessage()
            val coords = lastIndexedCoords.getOrNull(index)
                ?: return "No UI element at index [$index]. Read the screen first."
            return tapCoordinates(coords.first, coords.second)
        }

        fun tapRegion(region: String): String {
            val svc = instance ?: return notEnabledMessage()
            val bounds = screenBounds(svc)
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            val (rx, ry) = when (region.trim().lowercase()) {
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

        fun tapCoordinates(x: Float, y: Float): String {
            val svc = instance ?: return notEnabledMessage()
            val path = Path().apply { moveTo(x.coerceAtLeast(1f), y.coerceAtLeast(1f)) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val ok = svc.dispatchGesture(gesture, null, null)
            return if (ok) "Touched screen at (${x.toInt()}, ${y.toInt()})." else "Screen touch gesture failed."
        }

        fun swipeDirection(direction: String): String {
            val svc = instance ?: return notEnabledMessage()
            val bounds = screenBounds(svc)
            val cx = bounds.width() * 0.5f
            val cy = bounds.height() * 0.5f
            return when (direction.trim().lowercase()) {
                "up" -> swipeGesture(cx, bounds.height() * 0.72f, cx, bounds.height() * 0.22f)
                "down" -> swipeGesture(cx, bounds.height() * 0.28f, cx, bounds.height() * 0.78f)
                "left" -> swipeGesture(bounds.width() * 0.82f, cy, bounds.width() * 0.18f, cy)
                "right" -> swipeGesture(bounds.width() * 0.18f, cy, bounds.width() * 0.82f, cy)
                else -> swipeGesture(cx, bounds.height() * 0.72f, cx, bounds.height() * 0.25f)
            }
        }

        fun swipeGesture(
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
                "Swiped (${x1.toInt()},${y1.toInt()}) -> (${x2.toInt()},${y2.toInt()})."
            } else {
                "Swipe gesture failed."
            }
        }

        fun clickByText(labelQuery: String): String {
            val svc = instance ?: return notEnabledMessage()
            val query = labelQuery.trim()
            if (query.isEmpty()) return "Specify button or text to touch."
            val root = svc.rootInActiveWindow ?: return "No active screen available to touch."
            val matchNode = findMatchingNode(root, query, depth = 0)
                ?: return "No visible item found matching '$query' on current screen."
            val clickable = findClickableAncestor(matchNode)
            val targetLabel = matchNode.text?.toString()
                ?: matchNode.contentDescription?.toString()
                ?: query
            val clicked = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
            if (clicked) return "Touched '$targetLabel' on screen."

            val rect = Rect()
            matchNode.getBoundsInScreen(rect)
            return if (!rect.isEmpty) {
                tapCoordinates(rect.exactCenterX(), rect.exactCenterY())
            } else {
                "Found '$targetLabel' but it could not be clicked."
            }
        }

        fun scrollScreen(direction: String): String {
            val svc = instance ?: return notEnabledMessage()
            val down = !direction.trim().equals("up", ignoreCase = true)
            val root = svc.rootInActiveWindow
            if (root != null) {
                val scrollable = findScrollableNode(root, depth = 0)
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
            }
            return swipeDirection(if (down) "up" else "down")
        }

        /**
         * Injects text into the active input field (including fields typed with Gboard)
         * and optionally triggers IME Enter / clicks a visible Send button.
         */
        fun typeIntoActiveField(text: String, submitAfter: Boolean = false): String {
            val svc = instance ?: return notEnabledMessage()
            val root = svc.rootInActiveWindow ?: return "No active screen available."
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?: findEditableNode(root, depth = 0)
                ?: return "No active text box / keyboard target found on screen."
            if (focused.isPassword) {
                return "Blocked: cannot type into password fields for security."
            }
            focused.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            val ok = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (!ok) return "Active input box did not accept automated text."
            if (!submitAfter) return "Typed text into active input box."

            val submitted = triggerSubmit(svc, focused)
            return if (submitted) {
                "Typed text into active box and submitted."
            } else {
                "Typed text into active box (tap Send if needed)."
            }
        }

        fun pressSendOrEnter(): String {
            val svc = instance ?: return notEnabledMessage()
            val root = svc.rootInActiveWindow ?: return "No active screen available."
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditableNode(root, depth = 0)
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
         * Guided Quick Settings tile toggle: opens Quick Settings, finds tile by label,
         * checks state, taps if needed, and reads back verified post-tap state.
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

            var root = svc.rootInActiveWindow
            var tile = root?.let { findQuickTileNode(it, candidateLabels) }
            if (tile == null) {
                delay(450L)
                root = svc.rootInActiveWindow
                tile = root?.let { findQuickTileNode(it, candidateLabels) }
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

            val label = (tile.text ?: tile.contentDescription)?.toString()?.trim().orEmpty()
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
                    val path = Path().apply { moveTo(rect.exactCenterX().coerceAtLeast(1f), rect.exactCenterY().coerceAtLeast(1f)) }
                    val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
                    clicked = svc.dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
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
            val afterRoot = svc.rootInActiveWindow
            val afterTile = afterRoot?.let { findQuickTileNode(it, candidateLabels) }
            val postState = afterTile?.let(::readQuickTileStateOn)
            val verifiedChanged = when {
                desiredOn != null && postState != null -> postState == desiredOn
                desiredOn == null && postState != null && preState != null -> postState != preState
                else -> false
            }
            if (verifiedChanged) {
                svc.performGlobalAction(GLOBAL_ACTION_BACK)
            }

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
            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            val matched = candidateLabels.any { query ->
                text.contains(query, ignoreCase = true) || desc.contains(query, ignoreCase = true)
            }
            if (matched) return node
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = findQuickTileNode(child, candidateLabels, depth + 1)
                if (found != null) return found
            }
            return null
        }

        private fun readQuickTileStateOn(node: AccessibilityNodeInfo): Boolean? {
            val candidates = listOfNotNull(
                node.stateDescription?.toString(),
                node.contentDescription?.toString(),
                node.text?.toString(),
                node.parent?.stateDescription?.toString(),
                node.parent?.contentDescription?.toString(),
            )
            for (raw in candidates) {
                val lower = raw.lowercase(Locale.ROOT)
                when {
                    Regex("""\b(?:on|connected|enabled|active)\b""").containsMatchIn(lower) -> return true
                    Regex("""\b(?:off|disconnected|disabled|inactive)\b""").containsMatchIn(lower) -> return false
                }
            }
            if (node.isCheckable) return node.isChecked
            val parent = node.parent
            if (parent != null && parent.isCheckable) return parent.isChecked
            return null
        }

        fun dismissRecentsCard(): String {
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
        fun clickFirstYouTubeResult(): String {
            val svc = instance ?: return notEnabledMessage()
            val root = svc.rootInActiveWindow ?: return "No active screen."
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

        private fun triggerSubmit(svc: ReetAccessibilityService, focused: AccessibilityNodeInfo?): Boolean {
            if (focused != null) {
                val imeEnter = AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id
                if (focused.performAction(imeEnter)) return true
            }
            val labels = listOf("Send", "Search", "Go", "Done", "Submit")
            val root = svc.rootInActiveWindow ?: return false
            for (label in labels) {
                val match = findMatchingNode(root, label, depth = 0)
                if (match != null) {
                    val clickable = findClickableAncestor(match)
                    if (clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
                        return true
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

        private fun dispatchSwipe(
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
            return svc.dispatchGesture(gesture, null, null)
        }

        private data class IndexedNode(
            val roleTag: String,
            val label: String,
            val centerX: Float,
            val centerY: Float,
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
                if (!rect.isEmpty) {
                    out.add(
                        IndexedNode(
                            roleTag = "password",
                            label = "[password hidden]",
                            centerX = rect.exactCenterX(),
                            centerY = rect.exactCenterY(),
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
            if (label != null || node.isEditable || node.isClickable) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (!rect.isEmpty && (label != null || node.isEditable)) {
                    val role = when {
                        node.isEditable -> "input"
                        node.isClickable -> "button"
                        node.isScrollable -> "list"
                        else -> "text"
                    }
                    out.add(
                        IndexedNode(
                            roleTag = role,
                            label = (label ?: "(empty input)").replace("\"", "'").take(80),
                            centerX = rect.exactCenterX(),
                            centerY = rect.exactCenterY(),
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
            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            if (text.contains(query, ignoreCase = true) || desc.contains(query, ignoreCase = true)) {
                return node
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

        private fun findScrollableNode(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
            if (depth > 14) return null
            if (node.isScrollable) return node
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = findScrollableNode(child, depth + 1)
                if (found != null) return found
            }
            return null
        }

        private fun findEditableNode(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
            if (depth > 14) return null
            if (node.isEditable) return node
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = findEditableNode(child, depth + 1)
                if (found != null) return found
            }
            return null
        }

        private fun notEnabledMessage(): String =
            "Accessibility Service is OFF. Enable 'Reetu2.0 Phone Assistant' in Settings → Special Features → Permissions."
    }
}
