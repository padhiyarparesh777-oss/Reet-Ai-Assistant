// Adapted for REET AI & JARVIS AI from MuseDive for Android (Apache-2.0).
// Contains only pure-Kotlin Android automation & UI command primitives (no Muse cloud/BLE code).
package com.reet.reetu2.agent

import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

/** Monotonic clock abstraction so UI settle & typing retries work identically in JVM unit tests and Android. */
interface MuseClock {
    fun nowMs(): Long
    suspend fun sleep(ms: Long)
}

/** Readiness snapshot of Android accessibility automation capabilities. */
data class MuseReadiness(
    val accessibility: Boolean,
    val sdkInt: Int,
    val screenshotSupported: Boolean,
    val imeAccess: Boolean,
)

enum class MuseGlobalAction {
    BACK,
    HOME,
    RECENTS,
    NOTIFICATIONS,
    QUICK_SETTINGS,
    POWER_DIALOG,
    LOCK_SCREEN,
    TAKE_SCREENSHOT,
}

sealed class MuseTapKind {
    data object Single : MuseTapKind()
    data object Double : MuseTapKind()
    data class Long(val ms: Int) : MuseTapKind()
}

data class MuseLauncherApp(val label: String, val packageName: String)

sealed class MuseScreenshotResult {
    class Jpeg(val bytes: ByteArray, val width: Int, val height: Int, val dataUri: String = "") : MuseScreenshotResult()
    data class Unavailable(val reason: String) : MuseScreenshotResult()
}

data class TextFieldState(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int,
    val password: Boolean = false,
    val ref: Any? = null,
)

data class MusePoint(val x: Double, val y: Double)

data class MuseScreenItem(
    val text: String,
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
    val editable: Boolean = false,
    val focused: Boolean = false,
    val checked: Boolean = false,
    val selected: Boolean = false,
    val hint: Boolean = false,
    val password: Boolean = false,
    val clickable: Boolean = false,
    val scrollable: Boolean = false,
    val enabled: Boolean = true,
    val resourceId: String = "",
    val className: String = "",
    val ref: Any? = null,
    val app: String? = null,
) {
    val centerX: Double get() = (left + right) / 2.0
    val centerY: Double get() = (top + bottom) / 2.0
    val width: Double get() = right - left
    val height: Double get() = bottom - top
}

data class MuseScreenSnapshot(
    val widthDp: Double,
    val heightDp: Double,
    val items: List<MuseScreenItem>,
    val packageName: String? = null,
    val keyboardVisible: Boolean = false,
    val visiblePackages: Set<String> = setOfNotNull(packageName),
)

/** Host interface bridging Android Accessibility actions into pure-Kotlin UI planners and typers. */
interface MusePhoneActions {
    fun readiness(): MuseReadiness
    fun lastEventMs(): Long
    fun displaySizeDp(): MusePoint
    fun activePackage(): String?
    fun visiblePackages(): Set<String>
    suspend fun snapshot(): MuseScreenSnapshot?
    suspend fun tap(xDp: Double, yDp: Double, kind: MuseTapKind, target: MuseScreenItem?): String?
    suspend fun swipe(fromXDp: Double, fromYDp: Double, toXDp: Double, toYDp: Double, durationMs: Long): Boolean
    suspend fun global(action: MuseGlobalAction): Boolean
    suspend fun scroll(forward: Boolean): Boolean
    suspend fun launcherApps(): List<MuseLauncherApp>
    suspend fun launch(app: MuseLauncherApp): Boolean
    fun homePackages(): Set<String>
    suspend fun screenshot(maxSide: Int, quality: Double): MuseScreenshotResult
    suspend fun focusedField(): TextFieldState?
    suspend fun reread(field: TextFieldState): TextFieldState?
    suspend fun setText(field: TextFieldState, value: String, caret: Int): Boolean
    suspend fun paste(field: TextFieldState, text: String, replaceAll: Boolean): Boolean
    suspend fun imeCommit(field: TextFieldState, text: String, replaceAll: Boolean): Boolean
    suspend fun enter(field: TextFieldState): String?
    suspend fun key(action: MuseKeyAction, field: TextFieldState?): String?
}

/** NFKC width/case/whitespace folder and exact-first screen label matcher. */
object ScreenTextMatcher {
    private val spaces = Regex("\\s+")

    fun fold(text: String): String {
        val widened = buildString {
            for (c in text) {
                if (c.code in 0xFF00..0xFFEF || c == '　') {
                    append(Normalizer.normalize(c.toString(), Normalizer.Form.NFKC))
                } else {
                    append(c)
                }
            }
        }
        return widened.lowercase(Locale.ROOT).split(spaces).filter { it.isNotEmpty() }.joinToString(" ")
    }

    fun matches(items: List<MuseScreenItem>, label: String): List<MuseScreenItem> {
        val wanted = fold(label)
        if (wanted.isEmpty()) return emptyList()
        val exact = items.filter { !it.password && fold(it.text) == wanted }
        return exact.ifEmpty { items.filter { !it.password && fold(it.text).contains(wanted) } }
    }

    fun exactMatches(items: List<MuseScreenItem>, labels: List<String>): List<MuseScreenItem> {
        val wanted = labels.map(::fold).filter { it.isNotEmpty() }.toSet()
        return items.filter { !it.password && fold(it.text) in wanted }
    }
}

/** Deduplicates nested container text echoes and orders elements row-by-row top-to-bottom. */
object MuseScreenArrange {
    const val MAX_ITEMS = 300
    const val MAX_CHARS = 200
    const val PASSWORD_TEXT = "[password hidden]"
    const val ROW_SHARE = 0.015

    fun arrange(raw: List<MuseScreenItem>, widthDp: Double, heightDp: Double): List<MuseScreenItem> {
        val cleaned = raw.mapNotNull { clip(it, widthDp, heightDp) }
            .map { if (it.password) it.copy(text = PASSWORD_TEXT) else it }
            .map { it.copy(text = shortened(it.text.trim())) }
            .filter { it.text.isNotEmpty() }
        return ordered(withoutRepeats(cleaned), heightDp).take(MAX_ITEMS)
    }

    private fun shortened(text: String) =
        if (text.length > MAX_CHARS) text.take(MAX_CHARS - 1) + "…" else text

    private fun clip(item: MuseScreenItem, width: Double, height: Double): MuseScreenItem? {
        val l = item.left.coerceIn(0.0, width)
        val r = item.right.coerceIn(0.0, width)
        val t = item.top.coerceIn(0.0, height)
        val b = item.bottom.coerceIn(0.0, height)
        if (r - l < 1.0 || b - t < 1.0) return null
        return item.copy(left = l, top = t, right = r, bottom = b)
    }

    private fun withoutRepeats(items: List<MuseScreenItem>): List<MuseScreenItem> =
        items.filterIndexed { i, outer ->
            items.withIndex().none { (j, inner) ->
                j != i &&
                    inner.text == outer.text &&
                    outer.left <= inner.left &&
                    outer.top <= inner.top &&
                    outer.right >= inner.right &&
                    outer.bottom >= inner.bottom &&
                    (inner.width < outer.width || inner.height < outer.height || j < i)
            }
        }

    private fun ordered(items: List<MuseScreenItem>, height: Double): List<MuseScreenItem> {
        val band = height * ROW_SHARE
        val byY = items.sortedWith(compareBy<MuseScreenItem> { it.centerY }.thenBy { it.centerX })
        val rows = mutableListOf<MutableList<MuseScreenItem>>()
        for (item in byY) {
            val row = rows.lastOrNull()
            if (row != null && item.centerY - row.first().centerY <= band) {
                row += item
            } else {
                rows += mutableListOf(item)
            }
        }
        return rows.flatMap { row -> row.sortedBy { it.centerX } }
    }
}

object MuseTreeSignature {
    fun of(snapshot: MuseScreenSnapshot): Int = snapshot.items.map {
        listOf(
            it.text,
            it.left.roundToInt(),
            it.top.roundToInt(),
            it.right.roundToInt(),
            it.bottom.roundToInt(),
            it.checked,
            it.selected,
            it.focused,
        )
    }.hashCode() * 31 + (snapshot.packageName?.hashCode() ?: 0)
}

/** Adaptive post-action settle detector monitoring real accessibility event quiet windows. */
object SettleEngine {
    enum class Decision { WAITING, SETTLED, CAPPED }

    const val FIRST_CHANGE_MS = 600L
    const val QUIET_MS = 250L
    const val CAP_MS = 2_500L
    const val POLL_MS = 50L

    fun decision(actionMs: Long, latestEventMs: Long, nowMs: Long, verified: Boolean = false): Decision {
        val ready = if (verified || latestEventMs > actionMs) {
            latestEventMs + QUIET_MS
        } else {
            actionMs + FIRST_CHANGE_MS
        }
        val deadline = actionMs + CAP_MS
        if (ready <= nowMs && ready < deadline) return Decision.SETTLED
        return if (nowMs >= deadline) Decision.CAPPED else Decision.WAITING
    }

    suspend fun waitForQuiet(
        lastEventMs: () -> Long,
        clock: MuseClock,
        actionMs: Long,
        verified: Boolean = false,
    ): Boolean {
        while (true) {
            when (decision(actionMs, lastEventMs(), clock.nowMs(), verified)) {
                Decision.SETTLED -> return true
                Decision.CAPPED -> return false
                Decision.WAITING -> clock.sleep(POLL_MS)
            }
        }
    }
}

enum class TextTypeMethod(val wire: String) {
    SET_TEXT("set_text"),
    PASTE("paste"),
    IME("ime"),
    ;

    companion object {
        fun chain(requested: String?, imeAccess: Boolean): List<TextTypeMethod>? {
            val auto = if (imeAccess) listOf(SET_TEXT, PASTE, IME) else listOf(SET_TEXT, PASTE)
            return when (requested?.trim()?.lowercase(Locale.ROOT)?.ifEmpty { null } ?: "auto") {
                "auto" -> auto
                "set_text", "keyboard_ext" -> listOf(SET_TEXT)
                "paste", "clipboard_hop" -> listOf(PASTE)
                "ime", "hid", "romaji" -> if (imeAccess) listOf(IME) else listOf(SET_TEXT)
                else -> null
            }
        }
    }
}

/** Pure-Kotlin cursor/selection-aware text mutation & verification engine. */
object TextInsertEngine {
    data class Edit(val value: String, val caret: Int)

    fun apply(field: TextFieldState, text: String, clear: Boolean): Edit {
        if (clear) return Edit(text, text.length)
        val current = field.text
        val end = if (field.selectionEnd in 0..current.length) field.selectionEnd else current.length
        val start = if (field.selectionStart in 0..end) field.selectionStart else end
        return Edit(current.substring(0, start) + text + current.substring(end), start + text.length)
    }

    fun backspace(field: TextFieldState): Edit? {
        val current = field.text
        val end = if (field.selectionEnd in 0..current.length) field.selectionEnd else current.length
        val start = if (field.selectionStart in 0..end) field.selectionStart else end
        if (start != end) return Edit(current.substring(0, start) + current.substring(end), start)
        if (end == 0) return null
        val before = Character.offsetByCodePoints(current, end, -1)
        return Edit(current.substring(0, before) + current.substring(end), before)
    }

    fun canRewrite(field: TextFieldState): Boolean = !field.password || field.text.isEmpty()

    fun committed(method: TextTypeMethod, expected: Edit, typed: String, after: TextFieldState): Boolean = when {
        after.password -> after.text.isEmpty() || after.text.length >= expected.value.length
        method == TextTypeMethod.SET_TEXT -> after.text == expected.value
        else -> after.text.contains(typed)
    }
}

/** Multi-strategy text typer (`set_text` -> sensitive `paste` -> API 33 `ime`) with read-back verification. */
class TextTyperEngine(private val phone: MusePhoneActions, private val clock: MuseClock) {
    data class Outcome(
        val method: TextTypeMethod?,
        val committed: Boolean,
        val stage: String? = null,
        val maskedPassword: Boolean = false,
    )

    suspend fun focused(waitMs: Long = FOCUS_WAIT_MS): TextFieldState? {
        val until = clock.nowMs() + waitMs
        while (true) {
            phone.focusedField()?.let { return it }
            if (clock.nowMs() >= until) return null
            clock.sleep(POLL_MS)
        }
    }

    suspend fun type(start: TextFieldState, text: String, methods: List<TextTypeMethod>, clear: Boolean): Outcome {
        var field = start
        var applied: TextTypeMethod? = null
        var masked = false
        for (method in methods) {
            if (method == TextTypeMethod.SET_TEXT && !clear && !TextInsertEngine.canRewrite(field)) {
                masked = true
                continue
            }
            val edit = TextInsertEngine.apply(field, text, clear)
            val ok = when (method) {
                TextTypeMethod.SET_TEXT -> phone.setText(field, edit.value, edit.caret)
                TextTypeMethod.PASTE -> phone.paste(field, text, clear)
                TextTypeMethod.IME -> phone.imeCommit(field, text, clear)
            }
            if (!ok) continue
            applied = method
            val after = readBack(field, method, edit, text)
            if (after != null && TextInsertEngine.committed(method, edit, text, after)) {
                return Outcome(method, committed = true)
            }
            if (method != TextTypeMethod.SET_TEXT || field.password) {
                return Outcome(method, committed = false, stage = "verify")
            }
            phone.setText(field, field.text, field.selectionEnd.coerceIn(0, field.text.length))
            field = phone.reread(field) ?: return Outcome(method, committed = false, stage = "verify")
        }
        return Outcome(
            method = applied,
            committed = false,
            stage = if (applied == null) "insert" else "verify",
            maskedPassword = masked && applied == null,
        )
    }

    private suspend fun readBack(
        field: TextFieldState,
        method: TextTypeMethod,
        edit: TextInsertEngine.Edit,
        text: String,
    ): TextFieldState? {
        var last: TextFieldState? = null
        repeat(VERIFY_READS + 1) { attempt ->
            if (attempt > 0) clock.sleep(VERIFY_GAP_MS)
            last = phone.reread(field) ?: return last
            if (TextInsertEngine.committed(method, edit, text, last)) return last
        }
        return last
    }

    companion object {
        const val FOCUS_WAIT_MS = 1_000L
        const val POLL_MS = 100L
        const val VERIFY_READS = 3
        const val VERIFY_GAP_MS = 120L
    }
}

sealed class MuseKeyAction {
    data class Global(val action: MuseGlobalAction) : MuseKeyAction()
    data object Enter : MuseKeyAction()
    data object Backspace : MuseKeyAction()
    data class Ime(val key: MuseImeKey) : MuseKeyAction()
    data class Edit(val op: MuseEditOp) : MuseKeyAction()
}

enum class MuseImeKey { TAB, SPACE, UP, DOWN, LEFT, RIGHT }

enum class MuseEditOp { SELECT_ALL, COPY, CUT, PASTE }

object KeyMapEngine {
    private val names: Map<String, MuseKeyAction> = buildMap {
        listOf("enter", "return").forEach { put(it, MuseKeyAction.Enter) }
        listOf("backspace", "delete").forEach { put(it, MuseKeyAction.Backspace) }
        put("tab", MuseKeyAction.Ime(MuseImeKey.TAB))
        put("space", MuseKeyAction.Ime(MuseImeKey.SPACE))
        put("up", MuseKeyAction.Ime(MuseImeKey.UP))
        put("down", MuseKeyAction.Ime(MuseImeKey.DOWN))
        put("left", MuseKeyAction.Ime(MuseImeKey.LEFT))
        put("right", MuseKeyAction.Ime(MuseImeKey.RIGHT))
        listOf("cmd", "ctrl").forEach { mod ->
            put("$mod+a", MuseKeyAction.Edit(MuseEditOp.SELECT_ALL))
            put("$mod+c", MuseKeyAction.Edit(MuseEditOp.COPY))
            put("$mod+x", MuseKeyAction.Edit(MuseEditOp.CUT))
            put("$mod+v", MuseKeyAction.Edit(MuseEditOp.PASTE))
        }
        listOf("esc", "escape", "back").forEach { put(it, MuseKeyAction.Global(MuseGlobalAction.BACK)) }
        listOf("home", "cmd+h").forEach { put(it, MuseKeyAction.Global(MuseGlobalAction.HOME)) }
        listOf("recents", "app_switcher").forEach { put(it, MuseKeyAction.Global(MuseGlobalAction.RECENTS)) }
        put("notifications", MuseKeyAction.Global(MuseGlobalAction.NOTIFICATIONS))
        put("quick_settings", MuseKeyAction.Global(MuseGlobalAction.QUICK_SETTINGS))
        put("power", MuseKeyAction.Global(MuseGlobalAction.POWER_DIALOG))
        put("lock", MuseKeyAction.Global(MuseGlobalAction.LOCK_SCREEN))
        put("screenshot", MuseKeyAction.Global(MuseGlobalAction.TAKE_SCREENSHOT))
    }

    val supported: List<String> get() = names.keys.sorted()

    fun resolve(name: String): MuseKeyAction? = names[normalized(name)]

    fun unsupportedMessage(name: String): String =
        "Unsupported key on Android: $name (supported: ${supported.joinToString(", ")})"

    private fun normalized(name: String): String {
        val parts = name.lowercase(Locale.ROOT).split('+').map { it.trim() }.filter { it.isNotEmpty() }
        return parts.joinToString("+") { part ->
            when (part) {
                "command", "meta", "⌘" -> "cmd"
                "control", "ctl" -> "ctrl"
                else -> part
            }
        }
    }
}

object MuseSwipeGeometry {
    const val EDGE = 2.0

    fun direction(name: String, width: Double, height: Double): Pair<MusePoint, MusePoint>? =
        when (name.trim().lowercase(Locale.ROOT)) {
            "down" -> MusePoint(width * 0.5, height * 0.68) to MusePoint(width * 0.5, height * 0.32)
            "up" -> MusePoint(width * 0.5, height * 0.32) to MusePoint(width * 0.5, height * 0.68)
            "left" -> MusePoint(width * 0.8, height * 0.5) to MusePoint(width * 0.2, height * 0.5)
            "right" -> MusePoint(width * 0.2, height * 0.5) to MusePoint(width * 0.8, height * 0.5)
            else -> null
        }

    fun clamp(p: MusePoint, width: Double, height: Double) = MusePoint(
        x = p.x.coerceIn(EDGE, maxOf(EDGE, width - EDGE)),
        y = p.y.coerceIn(EDGE, maxOf(EDGE, height - EDGE)),
    )

    fun durationMs(speed: Int?): Long =
        (3600.0 / (speed ?: 12).coerceIn(1, 40)).toLong().coerceIn(90L, 1500L)
}

object MuseAppMatcher {
    sealed class Result {
        data class Found(val app: MuseLauncherApp) : Result()
        data class NotFound(val closest: List<String>) : Result()
    }

    const val MAX_SUGGESTIONS = 5

    fun match(apps: List<MuseLauncherApp>, name: String): Result {
        val wanted = ScreenTextMatcher.fold(name)
        if (wanted.isEmpty()) return Result.NotFound(emptyList())
        val sorted = apps.sortedWith(compareBy({ it.label }, { it.packageName }))
        sorted.firstOrNull { ScreenTextMatcher.fold(it.label) == wanted }?.let { return Result.Found(it) }
        sorted.firstOrNull { it.packageName.equals(name.trim(), ignoreCase = true) }?.let { return Result.Found(it) }
        val containing = sorted.filter { ScreenTextMatcher.fold(it.label).contains(wanted) }
        if (containing.size == 1) return Result.Found(containing.single())
        if (containing.size > 1) {
            return Result.NotFound(containing.map { it.label }.distinct().take(MAX_SUGGESTIONS))
        }
        return Result.NotFound(closest(sorted, wanted))
    }

    private fun closest(apps: List<MuseLauncherApp>, wanted: String): List<String> =
        apps.map { it.label }.distinct()
            .map { it to distance(ScreenTextMatcher.fold(it), wanted) }
            .filter { it.second <= maxOf(2, wanted.length / 2) }
            .sortedWith(compareBy({ it.second }, { it.first }))
            .take(MAX_SUGGESTIONS)
            .map { it.first }

    private fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(
                    prev[j] + 1,
                    cur[j - 1] + 1,
                    prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1,
                )
            }
            prev = cur
        }
        return prev[b.length]
    }
}

object MuseScrollPick {
    data class Candidate(val area: Int, val sideways: Boolean, val upDown: Boolean)

    fun vertical(candidates: List<Candidate>): Int? =
        candidates.indices
            .filter { !candidates[it].sideways || candidates[it].upDown }
            .maxByOrNull { (if (candidates[it].upDown) 1L shl 40 else 0L) + candidates[it].area }
}
