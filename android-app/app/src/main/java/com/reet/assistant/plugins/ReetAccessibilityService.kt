package com.reet.assistant.plugins

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class ReetAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // On-demand reads happen cleanly via rootInActiveWindow when requested.
    }

    override fun onInterrupt() {
        // No continuous loops to interrupt.
    }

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
            return "Opened Accessibility Settings. Turn ON 'Reet AI' to allow screen control, scroll, tap & screen summary."
        }

        fun performGlobal(action: String): String {
            val svc = instance ?: return "Accessibility Assistant is OFF. Enable 'Reet AI' in Accessibility Settings (Plugins tab)."
            val code = when (action.trim().lowercase()) {
                "back" -> GLOBAL_ACTION_BACK
                "home" -> GLOBAL_ACTION_HOME
                "recents", "recent" -> GLOBAL_ACTION_RECENTS
                "notifications", "notification" -> GLOBAL_ACTION_NOTIFICATIONS
                "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
                "screenshot" -> GLOBAL_ACTION_TAKE_SCREENSHOT
                "lock", "lock_screen" -> GLOBAL_ACTION_LOCK_SCREEN
                else -> return "Unsupported global action '$action'. Supported: back, home, recents, notifications, quick_settings, screenshot, lock_screen."
            }
            val ok = svc.performGlobalAction(code)
            return if (ok) "Performed device action: $action." else "System declined action: $action."
        }

        fun readCurrentScreen(maxItems: Int = 45): String {
            val svc = instance ?: return "Accessibility Assistant is OFF. Enable 'Reet AI' in Plugins -> Screen Control first."
            val root = svc.rootInActiveWindow ?: return "No readable active window found right now."
            return try {
                val pkg = root.packageName?.toString().orEmpty()
                val items = mutableListOf<IndexedNode>()
                collectIndexedNodes(root, items, maxItems, depth = 0)
                lastIndexedCoords = items.map { it.centerX to it.centerY }
                if (items.isEmpty()) {
                    "Active app: $pkg (no visible UI elements detected)."
                } else {
                    val lines = items.mapIndexed { idx, item ->
                        "[$idx] (${item.roleTag}) \"${item.label}\" @(${item.centerX.toInt()},${item.centerY.toInt()})"
                    }
                    "Active app: $pkg\nScreen elements:\n" + lines.joinToString("\n")
                }
            } finally {
                @Suppress("DEPRECATION")
                root.recycle()
            }
        }

        fun tapNodeByIndex(index: Int): String {
            val svc = instance ?: return "Accessibility Assistant is OFF. Enable 'Reet AI' in Plugins -> Screen Control first."
            val coords = lastIndexedCoords.getOrNull(index)
                ?: return "No UI element found at index [$index]. Run screen_read first."
            return tapCoordinates(coords.first, coords.second)
        }

        fun swipeGesture(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            durationMs: Long = 280L,
        ): String {
            val svc = instance ?: return "Accessibility Assistant is OFF. Enable 'Reet AI' in Plugins -> Screen Control first."
            val ok = dispatchSwipe(
                svc = svc,
                x1 = x1.coerceAtLeast(1f),
                y1 = y1.coerceAtLeast(1f),
                x2 = x2.coerceAtLeast(1f),
                y2 = y2.coerceAtLeast(1f),
                durationMs = durationMs.coerceIn(60L, 2000L),
            )
            return if (ok) "Swiped (${x1.toInt()},${y1.toInt()}) -> (${x2.toInt()},${y2.toInt()})." else "Swipe gesture failed."
        }

        fun clickByText(labelQuery: String): String {
            val svc = instance ?: return "Accessibility Assistant is OFF. Enable 'Reet AI' in Plugins -> Screen Control first."
            val query = labelQuery.trim()
            if (query.isEmpty()) return "Specify button or item text to tap."
            val root = svc.rootInActiveWindow ?: return "No active screen available to tap."
            return try {
                val matchNode = findMatchingNode(root, query, depth = 0)
                    ?: return "No visible item found matching '$query' on current screen."
                val clickable = findClickableAncestor(matchNode)
                val targetLabel = matchNode.text?.toString()
                    ?: matchNode.contentDescription?.toString()
                    ?: query
                val ok = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
                if (ok) "Tapped '$targetLabel' on screen." else "Found '$targetLabel' but it could not be clicked."
            } finally {
                @Suppress("DEPRECATION")
                root.recycle()
            }
        }

        fun scrollScreen(direction: String): String {
            val svc = instance ?: return "Accessibility Assistant is OFF. Enable 'Reet AI' in Plugins -> Screen Control first."
            val down = !direction.trim().equals("up", ignoreCase = true)
            val root = svc.rootInActiveWindow
            if (root != null) {
                try {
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
                } finally {
                    @Suppress("DEPRECATION")
                    root.recycle()
                }
            }
            val startY = if (down) 1500f else 550f
            val endY = if (down) 550f else 1500f
            return if (dispatchSwipe(svc, 540f, startY, 540f, endY)) {
                "Swiped screen ${if (down) "down" else "up"}."
            } else {
                "Could not scroll right now."
            }
        }

        fun typeIntoActiveField(text: String): String {
            val svc = instance ?: return "Accessibility Assistant is OFF. Enable 'Reet AI' in Plugins -> Screen Control first."
            val root = svc.rootInActiveWindow ?: return "No active screen available."
            return try {
                val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    ?: findEditableNode(root, depth = 0)
                    ?: return "No active text box found on screen."
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                }
                val ok = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                if (ok) "Typed text into active box." else "Active box did not accept automated text."
            } finally {
                @Suppress("DEPRECATION")
                root.recycle()
            }
        }

        fun tapCoordinates(x: Float, y: Float): String {
            val svc = instance ?: return "Accessibility Assistant is OFF. Enable 'Reet AI' in Plugins -> Screen Control first."
            val path = Path().apply { moveTo(x.coerceAtLeast(1f), y.coerceAtLeast(1f)) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val dispatched = svc.dispatchGesture(gesture, null, null)
            return if (dispatched) "Tapped at (${x.toInt()}, ${y.toInt()})." else "Tap gesture failed."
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
                        )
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
            if (depth > 16) return null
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
    }
}
