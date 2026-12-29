// Adapted for REET AI & JARVIS AI from MuseDive for Android (Apache-2.0).
package com.reet.reetu2.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityWindowInfo
import com.reet.reetu2.agent.AutomationControlBus
import com.reet.reetu2.agent.MuseClock
import com.reet.reetu2.agent.MuseEditOp
import com.reet.reetu2.agent.MuseGlobalAction
import com.reet.reetu2.agent.MuseImeKey
import com.reet.reetu2.agent.MuseKeyAction
import com.reet.reetu2.agent.MuseLauncherApp
import com.reet.reetu2.agent.MusePhoneActions
import com.reet.reetu2.agent.MusePoint
import com.reet.reetu2.agent.MuseReadiness
import com.reet.reetu2.agent.MuseScreenArrange
import com.reet.reetu2.agent.MuseScreenItem
import com.reet.reetu2.agent.MuseScreenSnapshot
import com.reet.reetu2.agent.MuseScreenshotResult
import com.reet.reetu2.agent.MuseScrollPick
import com.reet.reetu2.agent.MuseTapKind
import com.reet.reetu2.agent.TextFieldState
import com.reet.reetu2.agent.TextInsertEngine
import com.reet.reetu2.vision.SensitiveScreenDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

object AndroidMuseClock : MuseClock {
    override fun nowMs(): Long = SystemClock.uptimeMillis()
    override suspend fun sleep(ms: Long) = delay(ms)
}

internal class DisplayMetricsHelper(private val context: Context) {
    fun density(): Float = metrics().density.coerceAtLeast(1f)

    fun sizeDp(): MusePoint {
        val m = metrics()
        val d = m.density.coerceAtLeast(1f).toDouble()
        return MusePoint(m.widthPixels / d, m.heightPixels / d)
    }

    fun toPx(dp: Double): Float = (dp * density()).toFloat()

    private fun metrics(): DisplayMetrics {
        val dm = context.getSystemService(DisplayManager::class.java)
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        return DisplayMetrics().also { out ->
            @Suppress("DEPRECATION")
            display?.getRealMetrics(out) ?: out.setTo(context.resources.displayMetrics)
        }
    }
}

/**
 * Z-order occlusion-aware screen reader built from MuseDive's `ScreenTreeReader`.
 * Walks windows topmost-first, excludes content occluded by dialogs/keyboard,
 * detects soft keyboard visibility, and masks password fields.
 */
internal class MuseScreenTreeReader(
    private val service: AccessibilityService,
    private val display: DisplayMetricsHelper,
) {
    fun read(): MuseScreenSnapshot {
        val sizeDp = display.sizeDp()
        val raw = mutableListOf<MuseScreenItem>()
        val coveringPx = mutableListOf<Rect>()
        val packages = mutableSetOf<String>()
        val ownPkg = service.packageName
        var keyboardVisible = false

        val windows = runCatching { service.windows }.getOrDefault(emptyList())
            .sortedByDescending { it.layer }

        for (window in windows) {
            when (window.type) {
                AccessibilityWindowInfo.TYPE_INPUT_METHOD -> {
                    keyboardVisible = true
                    val kbBounds = Rect().also(window::getBoundsInScreen)
                    if (!kbBounds.isEmpty) coveringPx += kbBounds
                    continue
                }
                AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> continue
            }
            val bounds = Rect().also(window::getBoundsInScreen)
            val root = window.root ?: continue
            val pkg = root.packageName?.toString()
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION && pkg == ownPkg) {
                continue
            }
            if (!pkg.isNullOrBlank()) packages += pkg
            val budget = intArrayOf(MAX_NODES)
            collect(root, WindowScope(bounds, coveringPx.toList(), pkg), raw, budget)
            if (!bounds.isEmpty) coveringPx += bounds
        }

        if (raw.isEmpty()) {
            val fallbackRoot = service.rootInActiveWindow
            if (fallbackRoot != null) {
                val bounds = Rect().also(fallbackRoot::getBoundsInScreen)
                val pkg = fallbackRoot.packageName?.toString()
                if (!pkg.isNullOrBlank()) packages += pkg
                collect(fallbackRoot, WindowScope(bounds, emptyList(), pkg), raw, intArrayOf(MAX_NODES))
            }
        }

        val active = service.rootInActiveWindow?.packageName?.toString()
            ?: packages.firstOrNull()
        return MuseScreenSnapshot(
            widthDp = sizeDp.x,
            heightDp = sizeDp.y,
            items = MuseScreenArrange.arrange(raw, sizeDp.x, sizeDp.y),
            packageName = active,
            keyboardVisible = keyboardVisible,
            visiblePackages = packages + setOfNotNull(active),
        )
    }

    private class WindowScope(val window: Rect, val above: List<Rect>, val app: String?)

    private fun collect(
        node: AccessibilityNodeInfo,
        scope: WindowScope,
        out: MutableList<MuseScreenItem>,
        budget: IntArray,
    ) {
        if (budget[0]-- <= 0) return
        if (node.isVisibleToUser) toItem(node, scope)?.let(out::add)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collect(child, scope, out, budget)
        }
    }

    private fun toItem(node: AccessibilityNodeInfo, scope: WindowScope): MuseScreenItem? {
        val isPassword = node.isPassword
        val showingHint = node.isShowingHintText
        val ownText = if (isPassword) "" else node.text?.toString()?.takeIf { !showingHint }.orEmpty()
        val hintText = node.hintText?.toString().orEmpty()
        val descText = if (isPassword) "" else node.contentDescription?.toString().orEmpty()
        val (text, hint) = when {
            isPassword -> MuseScreenArrange.PASSWORD_TEXT to false
            ownText.isNotBlank() -> ownText to false
            descText.isNotBlank() && (!node.isEditable || hintText.isBlank()) -> descText to false
            node.isEditable && (showingHint || hintText.isNotBlank()) ->
                hintText.ifBlank { node.text?.toString().orEmpty() }.ifBlank { "(empty input)" } to true
            else -> descText to false
        }
        val finalText = text.ifBlank {
            if (node.isEditable) "(empty input)" else return null
        }
        val box = Rect().also(node::getBoundsInScreen)
        if (!scope.window.isEmpty && !box.intersect(scope.window)) return null
        if (box.isEmpty) return null
        if (scope.above.any { it.contains(box.centerX(), box.centerY()) }) return null
        val d = display.density().toDouble()
        return MuseScreenItem(
            text = finalText,
            left = box.left / d,
            top = box.top / d,
            right = box.right / d,
            bottom = box.bottom / d,
            editable = node.isEditable,
            focused = node.isFocused,
            checked = isChecked(node),
            selected = node.isSelected,
            hint = hint,
            password = isPassword,
            clickable = node.isClickable || node.parent?.isClickable == true,
            scrollable = node.isScrollable,
            enabled = node.isEnabled,
            resourceId = node.viewIdResourceName?.substringAfterLast('/').orEmpty(),
            className = node.className?.toString().orEmpty(),
            ref = node,
            app = scope.app,
        )
    }

    private fun isChecked(node: AccessibilityNodeInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 36) node.checked == AccessibilityNodeInfo.CHECKED_STATE_TRUE
        else @Suppress("DEPRECATION") node.isChecked

    private companion object {
        const val MAX_NODES = 4_000
    }
}

/** Multi-strategy text input driver (`set_text` -> sensitive `paste` -> API 33 `InputMethod`). */
internal class MuseTextEntryDriver(private val service: AccessibilityService) {

    fun focused(): TextFieldState? {
        val focused = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable && focused.isVisibleToUser) {
            return toFieldState(focused)
        }
        val roots = runCatching {
            service.windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { it.isActive }
                .mapNotNull { it.root }
        }.getOrDefault(emptyList()) + listOfNotNull(service.rootInActiveWindow)

        for (root in roots) {
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable && it.isVisibleToUser }?.let {
                return toFieldState(it)
            }
        }
        for (root in roots) {
            findEditable(root, 0)?.let { return toFieldState(it) }
        }
        return null
    }

    fun reread(field: TextFieldState): TextFieldState? {
        val node = field.ref as? AccessibilityNodeInfo ?: return null
        if (!node.refresh()) return null
        return toFieldState(node)
    }

    fun setText(field: TextFieldState, value: String, caret: Int): Boolean {
        val node = field.ref as? AccessibilityNodeInfo ?: return false
        if (node.isPassword || field.password) return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        select(node, caret, caret)
        return true
    }

    suspend fun paste(field: TextFieldState, text: String, replaceAll: Boolean): Boolean {
        val node = field.ref as? AccessibilityNodeInfo ?: return false
        if (node.isPassword || field.password) return false
        val clip = ClipData.newPlainText("ReetAI", text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        val clipboard = service.getSystemService(ClipboardManager::class.java) ?: return false
        val setOk = withContext(Dispatchers.Main) { runCatching { clipboard.setPrimaryClip(clip) }.isSuccess }
        if (!setOk) return false
        if (replaceAll) select(node, 0, field.text.length)
        var pasted = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        if (!pasted) {
            node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
            delay(100L)
            pasted = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
        withContext(Dispatchers.Main) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard.clearPrimaryClip()
                else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        }
        return pasted
    }

    fun imeCommit(field: TextFieldState, text: String, replaceAll: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val node = field.ref as? AccessibilityNodeInfo
        if (field.password || node?.isPassword == true) return false
        val conn = service.inputMethod?.currentInputConnection ?: return false
        if (replaceAll) conn.setSelection(0, field.text.length)
        conn.commitText(text, 1, null)
        return true
    }

    fun enter(field: TextFieldState): String? {
        val node = field.ref as? AccessibilityNodeInfo
        if (node != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            node.refresh()
            val imeEnter = AccessibilityAction.ACTION_IME_ENTER
            if (node.actionList.any { it.id == imeEnter.id } && node.performAction(imeEnter.id)) {
                return "ime_enter_action"
            }
        }
        if (sendKey(KeyEvent.KEYCODE_ENTER)) return "ime_key"
        return null
    }

    fun sendKey(keyCode: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val conn = service.inputMethod?.currentInputConnection ?: return false
        conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return true
    }

    fun select(node: AccessibilityNodeInfo, start: Int, end: Int): Boolean {
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
    }

    private fun toFieldState(node: AccessibilityNodeInfo): TextFieldState {
        val text = if (node.isShowingHintText) "" else node.text?.toString().orEmpty()
        return TextFieldState(
            text = text,
            selectionStart = node.textSelectionStart,
            selectionEnd = node.textSelectionEnd,
            password = node.isPassword,
            ref = node,
        )
    }

    private fun findEditable(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 14 || node.isPassword) return null
        val rect = Rect().also(node::getBoundsInScreen)
        if (node.isEditable && node.isVisibleToUser && !rect.isEmpty) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditable(child, depth + 1)?.let { return it }
        }
        return null
    }
}

/** Dispatches MuseDive's `KeyMapEngine` keys via Global Actions, API 33 InputMethod, and node fallbacks. */
internal object MuseGlobalKeyDriver {
    fun globalId(action: MuseGlobalAction): Int? = when (action) {
        MuseGlobalAction.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
        MuseGlobalAction.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
        MuseGlobalAction.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
        MuseGlobalAction.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
        MuseGlobalAction.QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
        MuseGlobalAction.POWER_DIALOG -> AccessibilityService.GLOBAL_ACTION_POWER_DIALOG
        MuseGlobalAction.LOCK_SCREEN ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN else null
        MuseGlobalAction.TAKE_SCREENSHOT ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT else null
    }

    fun press(
        service: AccessibilityService,
        entry: MuseTextEntryDriver,
        action: MuseKeyAction,
        field: TextFieldState?,
    ): String? {
        val node = field?.ref as? AccessibilityNodeInfo
        return when (action) {
            is MuseKeyAction.Global ->
                globalId(action.action)?.takeIf(service::performGlobalAction)?.let { "global_action" }
            MuseKeyAction.Enter -> field?.let(entry::enter)
            MuseKeyAction.Backspace -> when {
                entry.sendKey(KeyEvent.KEYCODE_DEL) -> "ime_key"
                field != null && TextInsertEngine.canRewrite(field) ->
                    TextInsertEngine.backspace(field)
                        ?.takeIf { entry.setText(field, it.value, it.caret) }
                        ?.let { "set_text" }
                else -> null
            }
            is MuseKeyAction.Ime ->
                if (entry.sendKey(keyCode(action.key))) "ime_key" else fallback(entry, action.key, field, node)
            is MuseKeyAction.Edit -> node?.let { editOp(entry, it, action.op, field) }
        }
    }

    private fun keyCode(key: MuseImeKey): Int = when (key) {
        MuseImeKey.TAB -> KeyEvent.KEYCODE_TAB
        MuseImeKey.SPACE -> KeyEvent.KEYCODE_SPACE
        MuseImeKey.UP -> KeyEvent.KEYCODE_DPAD_UP
        MuseImeKey.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
        MuseImeKey.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
        MuseImeKey.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
    }

    private fun fallback(
        entry: MuseTextEntryDriver,
        key: MuseImeKey,
        field: TextFieldState?,
        node: AccessibilityNodeInfo?,
    ): String? = when (key) {
        MuseImeKey.SPACE -> field?.takeIf(TextInsertEngine::canRewrite)?.let { f ->
            TextInsertEngine.apply(f, " ", clear = false)
                .takeIf { entry.setText(f, it.value, it.caret) }
                ?.let { "set_text" }
        }
        MuseImeKey.TAB -> node?.focusSearch(View.FOCUS_FORWARD)
            ?.takeIf { it.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
            ?.let { "focus_next" }
        MuseImeKey.LEFT, MuseImeKey.RIGHT -> node?.let {
            val args = Bundle().apply {
                putInt(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_MOVEMENT_GRANULARITY_INT,
                    AccessibilityNodeInfo.MOVEMENT_GRANULARITY_CHARACTER,
                )
                putBoolean(AccessibilityNodeInfo.ACTION_ARGUMENT_EXTEND_SELECTION_BOOLEAN, false)
            }
            val act = if (key == MuseImeKey.LEFT) {
                AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY
            } else {
                AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY
            }
            if (it.performAction(act, args)) "caret_move" else null
        }
        MuseImeKey.UP, MuseImeKey.DOWN -> null
    }

    private fun editOp(
        entry: MuseTextEntryDriver,
        node: AccessibilityNodeInfo,
        op: MuseEditOp,
        field: TextFieldState?,
    ): String? {
        val ok = when (op) {
            MuseEditOp.SELECT_ALL -> entry.select(node, 0, field?.text?.length ?: 0)
            MuseEditOp.COPY -> if (!node.isPassword) node.performAction(AccessibilityNodeInfo.ACTION_COPY) else false
            MuseEditOp.CUT -> if (!node.isPassword) node.performAction(AccessibilityNodeInfo.ACTION_CUT) else false
            MuseEditOp.PASTE -> node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
        return if (ok) "node_action" else null
    }
}

/**
 * Shared Android [MusePhoneActions] implementation backed by [ReetAccessibilityService],
 * shared identically by REET AI and JARVIS AI.
 */
class ReetMusePhoneAdapter(
    private val service: ReetAccessibilityService,
) : MusePhoneActions {
    private val appCtx = service.applicationContext
    private val display = DisplayMetricsHelper(appCtx)
    private val reader = MuseScreenTreeReader(service, display)
    private val entry = MuseTextEntryDriver(service)

    override fun readiness(): MuseReadiness = MuseReadiness(
        accessibility = ReetAccessibilityService.isEnabled() && !AutomationControlBus.isPaused(),
        sdkInt = Build.VERSION.SDK_INT,
        screenshotSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
        imeAccess = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && service.inputMethod != null,
    )

    override fun lastEventMs(): Long = service.lastEventUptimeMs

    override fun displaySizeDp(): MusePoint = display.sizeDp()

    override fun activePackage(): String? = service.rootInActiveWindow?.packageName?.toString()

    override fun visiblePackages(): Set<String> {
        val windows = runCatching { service.windows }.getOrDefault(emptyList())
            .filter {
                it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY &&
                    it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD
            }
            .mapNotNull { it.root?.packageName?.toString() }
        return windows.toSet() + setOfNotNull(activePackage())
    }

    override suspend fun snapshot(): MuseScreenSnapshot? = withContext(Dispatchers.Default) {
        if (!ReetAccessibilityService.isEnabled()) return@withContext null
        runCatching { reader.read() }.getOrNull()
    }

    override suspend fun tap(
        xDp: Double,
        yDp: Double,
        kind: MuseTapKind,
        target: MuseScreenItem?,
    ): String? {
        val xPx = display.toPx(xDp).coerceAtLeast(1f)
        val yPx = display.toPx(yDp).coerceAtLeast(1f)
        val node = target?.ref as? AccessibilityNodeInfo
        val cursor = service.cursorOverlay
        fun showCursor() {
            val second = if (kind is MuseTapKind.Double) TAP_MS + DOUBLE_GAP_MS else 0L
            val hold = (kind as? MuseTapKind.Long)?.ms?.toLong() ?: (second + TAP_MS)
            cursor?.tap(xPx, yPx, hold, second)
        }
        if (node != null && kind !is MuseTapKind.Double) {
            val act = if (kind is MuseTapKind.Long) {
                AccessibilityNodeInfo.ACTION_LONG_CLICK
            } else {
                AccessibilityNodeInfo.ACTION_CLICK
            }
            clickableAncestorContaining(node, xPx.toInt(), yPx.toInt(), act)?.let { clickable ->
                if (clickable.performAction(act)) {
                    showCursor()
                    return "click_action"
                }
            }
        }
        val gesture = GestureDescription.Builder()
        when (kind) {
            MuseTapKind.Single -> gesture.addStroke(stroke(xPx, yPx, xPx, yPx, 0L, TAP_MS))
            MuseTapKind.Double -> {
                gesture.addStroke(stroke(xPx, yPx, xPx, yPx, 0L, TAP_MS))
                gesture.addStroke(stroke(xPx, yPx, xPx, yPx, TAP_MS + DOUBLE_GAP_MS, TAP_MS))
            }
            is MuseTapKind.Long -> gesture.addStroke(stroke(xPx, yPx, xPx, yPx, 0L, kind.ms.toLong()))
        }
        val ok = dispatchGesture(gesture.build())
        if (ok) showCursor()
        return if (ok) "gesture" else null
    }

    override suspend fun swipe(
        fromXDp: Double,
        fromYDp: Double,
        toXDp: Double,
        toYDp: Double,
        durationMs: Long,
    ): Boolean {
        val fx = display.toPx(fromXDp).coerceAtLeast(1f)
        val fy = display.toPx(fromYDp).coerceAtLeast(1f)
        val tx = display.toPx(toXDp).coerceAtLeast(1f)
        val ty = display.toPx(toYDp).coerceAtLeast(1f)
        val gesture = GestureDescription.Builder()
            .addStroke(stroke(fx, fy, tx, ty, 0L, durationMs.coerceIn(90L, 2000L)))
            .build()
        val ok = dispatchGesture(gesture)
        if (ok) service.cursorOverlay?.swipe(fx, fy, tx, ty, durationMs)
        return ok
    }

    override suspend fun global(action: MuseGlobalAction): Boolean {
        val id = MuseGlobalKeyDriver.globalId(action) ?: return false
        return service.performGlobalAction(id)
    }

    override suspend fun scroll(forward: Boolean): Boolean = withContext(Dispatchers.Default) {
        val node = pickVerticalScrollable() ?: return@withContext false
        val direct = if (forward) AccessibilityAction.ACTION_SCROLL_DOWN else AccessibilityAction.ACTION_SCROLL_UP
        if (node.actionList.any { it.id == direct.id }) return@withContext node.performAction(direct.id)
        node.performAction(
            if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
        )
    }

    override suspend fun launcherApps(): List<MuseLauncherApp> = withContext(Dispatchers.IO) {
        val pm = appCtx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, 0)
            .map { MuseLauncherApp(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName to it.label }
    }

    override suspend fun launch(app: MuseLauncherApp): Boolean {
        val intent = appCtx.packageManager.getLaunchIntentForPackage(app.packageName) ?: return false
        return ReetAccessibilityService.launchActivity(intent)
    }

    override fun homePackages(): Set<String> {
        val pm = appCtx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val def = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val all = pm.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.toSet()
        return if (def == null || def == "android") all else setOf(def)
    }

    override suspend fun screenshot(maxSide: Int, quality: Double): MuseScreenshotResult {
        val keyguard = appCtx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val deviceLocked = runCatching { keyguard?.isDeviceLocked == true }.getOrDefault(false)
        val sensCtx = ReetAccessibilityService.inspectSensitivityContext()
        val assessment = SensitiveScreenDetector.assess(
            packageName = sensCtx?.packageName.orEmpty(),
            activityClass = sensCtx?.activityClass.orEmpty(),
            hasPasswordField = sensCtx?.hasPasswordField == true,
            visibleLabels = sensCtx?.visibleLabels.orEmpty(),
            secureWindowDetected = sensCtx?.hasSecureWindow == true,
            deviceLocked = deviceLocked,
        )
        if (assessment.isSensitive) {
            return MuseScreenshotResult.Unavailable("sensitive_screen")
        }
        val shooter = service.screenshotter ?: return MuseScreenshotResult.Unavailable("service_off")
        return shooter.captureJpeg(maxSide = maxSide, quality = quality)
    }

    override suspend fun focusedField(): TextFieldState? = entry.focused()
    override suspend fun reread(field: TextFieldState): TextFieldState? = entry.reread(field)
    override suspend fun setText(field: TextFieldState, value: String, caret: Int): Boolean =
        entry.setText(field, value, caret)
    override suspend fun paste(field: TextFieldState, text: String, replaceAll: Boolean): Boolean =
        entry.paste(field, text, replaceAll)
    override suspend fun imeCommit(field: TextFieldState, text: String, replaceAll: Boolean): Boolean =
        entry.imeCommit(field, text, replaceAll)
    override suspend fun enter(field: TextFieldState): String? = entry.enter(field)
    override suspend fun key(action: MuseKeyAction, field: TextFieldState?): String? =
        MuseGlobalKeyDriver.press(service, entry, action, field)

    private fun pickVerticalScrollable(): AccessibilityNodeInfo? {
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val candidates = mutableListOf<MuseScrollPick.Candidate>()
        fun walk(node: AccessibilityNodeInfo, budget: IntArray) {
            if (budget[0]-- <= 0) return
            if (node.isScrollable && node.isVisibleToUser) {
                val r = Rect().also(node::getBoundsInScreen)
                nodes += node
                candidates += MuseScrollPick.Candidate(r.width() * r.height(), sideways(node), upDown(node))
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, budget) }
        }
        service.rootInActiveWindow?.let { walk(it, intArrayOf(4_000)) }
        return MuseScrollPick.vertical(candidates)?.let(nodes::get)
    }

    private fun upDown(node: AccessibilityNodeInfo): Boolean {
        val ids = node.actionList.map { it.id }
        val paging = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            listOf(AccessibilityAction.ACTION_PAGE_UP.id, AccessibilityAction.ACTION_PAGE_DOWN.id)
        } else {
            emptyList()
        }
        return (listOf(AccessibilityAction.ACTION_SCROLL_UP.id, AccessibilityAction.ACTION_SCROLL_DOWN.id) + paging)
            .any { it in ids }
    }

    private fun sideways(node: AccessibilityNodeInfo): Boolean {
        val ids = node.actionList.map { it.id }
        val paging = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            listOf(AccessibilityAction.ACTION_PAGE_LEFT.id, AccessibilityAction.ACTION_PAGE_RIGHT.id)
        } else {
            emptyList()
        }
        val oneRow = node.collectionInfo?.let { it.rowCount == 1 && it.columnCount > 1 } == true
        return oneRow || (listOf(AccessibilityAction.ACTION_SCROLL_LEFT.id, AccessibilityAction.ACTION_SCROLL_RIGHT.id) + paging)
            .any { it in ids }
    }

    private fun clickableAncestorContaining(
        node: AccessibilityNodeInfo,
        xPx: Int,
        yPx: Int,
        actionId: Int,
    ): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth++ < 12) {
            if (cur.actionList.any { it.id == actionId }) {
                val box = Rect().also(cur::getBoundsInScreen)
                return if (box.contains(xPx, yPx)) cur else null
            }
            cur = cur.parent
        }
        return null
    }

    private fun stroke(x1: Float, y1: Float, x2: Float, y2: Float, startMs: Long, durMs: Long): GestureDescription.StrokeDescription {
        val p = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        return GestureDescription.StrokeDescription(p, startMs, durMs.coerceAtLeast(1L))
    }

    private suspend fun dispatchGesture(gesture: GestureDescription): Boolean =
        withTimeoutOrNull(2_500L) {
            suspendCancellableCoroutine { cont ->
                val cb = object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                }
                val handler = Handler(Looper.getMainLooper())
                val dispatched = runCatching { service.dispatchGesture(gesture, cb, handler) }.getOrDefault(false)
                if (!dispatched && cont.isActive) cont.resume(false)
            }
        } ?: false

    private companion object {
        const val TAP_MS = 50L
        const val DOUBLE_GAP_MS = 100L
    }
}
