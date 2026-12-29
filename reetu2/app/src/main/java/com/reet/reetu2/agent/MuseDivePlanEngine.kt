// Adapted for REET AI & JARVIS AI from MuseDive for Android (Apache-2.0).
// Pure-Kotlin ADVPILOT 1 deterministic multi-step UI plan parser & verified executor.
package com.reet.reetu2.agent

import com.reet.reetu2.agent.PilotPlan.Direction
import com.reet.reetu2.agent.PilotPlan.Step
import java.text.BreakIterator

data class PilotPlan(val steps: List<Step>) {
    enum class Direction { DOWN, UP }

    sealed class Step {
        data object Home : Step()
        data class Open(val names: List<String>) : Step()
        data class Tap(val labels: List<String>) : Step()
        data class See(val labels: List<String>) : Step()
        data object Back : Step()
        data class Scroll(val direction: Direction) : Step()
        data class Wait(val seconds: Double) : Step()
        data class Type(val text: String) : Step()
        data object Enter : Step()
    }

    companion object {
        const val MAX_STEPS = 16
    }
}

internal object PlanChars {
    fun isWhitespace(c: Char): Boolean = when (c.code) {
        in 0x09..0x0D, 0x20, 0x85, 0xA0, 0x1680, in 0x2000..0x200A, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000 -> true
        else -> false
    }

    fun graphemes(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val it = BreakIterator.getCharacterInstance()
        it.setText(text)
        val out = mutableListOf<String>()
        var start = it.first()
        var end = it.next()
        while (end != BreakIterator.DONE) {
            out += text.substring(start, end)
            start = end
            end = it.next()
        }
        return out
    }

    fun length(text: String): Int = graphemes(text).size

    fun trimmed(text: String): String {
        val first = text.indexOfFirst { !isWhitespace(it) }
        if (first < 0) return ""
        val last = text.indexOfLast { !isWhitespace(it) }
        return text.substring(first, last + 1)
    }

    fun isAsciiDigit(c: Char) = c in '0'..'9'

    fun isAsciiLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'
}

object PilotPlanParser {
    class ParseError(message: String) : Exception(message)

    private const val HEADER = "ADVPILOT 1"
    private const val MAX_WAIT = 10.0
    private const val MAX_LINES = 64

    fun parse(text: String): PilotPlan {
        val lines = splitLines(text)
        if (lines.size > MAX_LINES) throw ParseError("more than $MAX_LINES lines")
        val header = lines.firstOrNull()?.let { PlanChars.trimmed(it) }
        if (header != HEADER) throw ParseError("first line must be $HEADER")
        val steps = mutableListOf<Step>()
        for (index in 1 until lines.size) {
            val line = PlanChars.trimmed(lines[index])
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line == "END") {
                val tail = lines.drop(index + 1).dropWhile {
                    val t = PlanChars.trimmed(it)
                    t.isEmpty() || t.startsWith("#")
                }
                if (tail.isNotEmpty()) throw ParseError("lines after END")
                if (steps.isEmpty()) throw ParseError("no steps before END")
                if (steps.size > PilotPlan.MAX_STEPS) throw ParseError("more than ${PilotPlan.MAX_STEPS} steps")
                return PilotPlan(steps)
            }
            steps += parseStep(line)
        }
        throw ParseError("missing END")
    }

    private fun parseStep(line: String): Step {
        val (verb, rest) = splitVerb(line)
        return when (verb) {
            "HOME" -> noArg(verb, rest) { Step.Home }
            "OPEN" -> Step.Open(namesArg(verb, rest))
            "TAP" -> Step.Tap(namesArg(verb, rest))
            "SEE" -> Step.See(namesArg(verb, rest))
            "BACK" -> noArg(verb, rest) { Step.Back }
            "SCROLL" -> when (rest) {
                "UP" -> Step.Scroll(Direction.UP)
                "DOWN" -> Step.Scroll(Direction.DOWN)
                else -> throw ParseError("SCROLL needs UP or DOWN")
            }
            "WAIT" -> Step.Wait(waitSeconds(rest))
            "TYPE" -> Step.Type(typeText(rest))
            "ENTER" -> noArg(verb, rest) { Step.Enter }
            else -> throw ParseError("unknown step: $verb")
        }
    }

    private fun splitVerb(line: String): Pair<String, String> {
        val space = line.indexOfFirst(PlanChars::isWhitespace)
        if (space < 0) return line to ""
        return line.substring(0, space) to PlanChars.trimmed(line.substring(space + 1))
    }

    private fun noArg(verb: String, rest: String, build: () -> Step): Step {
        if (rest.isNotEmpty()) throw ParseError("$verb takes no arguments")
        return build()
    }

    private fun namesArg(verb: String, rest: String): List<String> {
        if (rest.isEmpty()) throw ParseError("$verb needs a name")
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < rest.length) {
            val c = rest[i]
            if (c == '\\') {
                i++
                if (i >= rest.length) throw ParseError("dangling backslash in $verb")
                val next = rest[i]
                if (next != '\\' && next != '|') throw ParseError("unknown escape \\$next in $verb")
                current.append(next)
            } else if (c == '|') {
                parts += finishName(verb, current)
                current.clear()
            } else {
                current.append(c)
            }
            i++
        }
        parts += finishName(verb, current)
        return parts
    }

    private fun finishName(verb: String, raw: CharSequence): String {
        val trimmed = PlanChars.trimmed(raw.toString())
        if (trimmed.isEmpty()) throw ParseError("empty choice in $verb")
        return trimmed
    }

    private fun waitSeconds(rest: String): Double {
        if (rest.isEmpty()) throw ParseError("WAIT needs seconds")
        val dot = rest.indexOf('.')
        if (dot >= 0) {
            if (dot == 0 || dot == rest.lastIndex || rest.indexOf('.', dot + 1) >= 0) {
                throw ParseError("invalid WAIT seconds: $rest")
            }
            if (!rest.all { it == '.' || PlanChars.isAsciiDigit(it) }) throw ParseError("invalid WAIT seconds: $rest")
        } else if (!rest.all(PlanChars::isAsciiDigit)) {
            throw ParseError("invalid WAIT seconds: $rest")
        }
        val v = rest.toDoubleOrNull() ?: throw ParseError("invalid WAIT seconds: $rest")
        if (v < 0 || v > MAX_WAIT) throw ParseError("WAIT out of range (0..10): $rest")
        return v
    }

    private fun typeText(rest: String): String {
        if (rest.isEmpty()) throw ParseError("TYPE needs text")
        val out = StringBuilder()
        var i = 0
        while (i < rest.length) {
            val c = rest[i]
            if (c == '\\') {
                i++
                if (i >= rest.length) throw ParseError("dangling backslash in TYPE")
                val next = rest[i]
                out.append(
                    when (next) {
                        '\\' -> '\\'
                        'n' -> '\n'
                        't' -> '\t'
                        else -> throw ParseError("unknown escape \\$next in TYPE")
                    },
                )
            } else {
                out.append(c)
            }
            i++
        }
        return out.toString()
    }

    private fun splitLines(text: String): List<String> {
        val out = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < text.length) {
            when (text[i]) {
                '\n' -> {
                    out += text.substring(start, i)
                    start = i + 1
                }
                '\r' -> {
                    out += text.substring(start, i)
                    if (i + 1 < text.length && text[i + 1] == '\n') i++
                    start = i + 1
                }
            }
            i++
        }
        out += text.substring(start)
        return out
    }
}

data class PlanRunReport(
    val outcome: Outcome,
    val reason: Reason,
    val failedStep: Int? = null,
    val stepResults: List<StepResult> = emptyList(),
) {
    enum class Outcome(val wire: String) { VERIFIED("verified"), NOT_VERIFIED("not_verified") }

    enum class Reason(val wire: String) {
        OK("ok"),
        LABEL_NOT_FOUND("labelNotFound"),
        LABEL_AMBIGUOUS("labelAmbiguous"),
        APP_NOT_FOUND("appNotFound"),
        APP_NOT_OPENED("appNotOpened"),
        HOME_NOT_REACHED("homeNotReached"),
        NOT_SEEN("notSeen"),
        NOTHING_CHECKED("nothingChecked"),
        INPUT_FAILED("inputFailed"),
        NO_EFFECT("noEffect"),
        DEADLINE("deadline"),
        CANCELLED("cancelled"),
        POLICY("policy"),
    }

    data class StepResult(val index: Int, val reason: Reason, val ms: Long)

    fun failureText(stepCount: Int): String? {
        if (outcome == Outcome.VERIFIED) return null
        val step = failedStep?.plus(1)
        val suffix = step?.let { " at step $it of $stepCount" }.orEmpty()
        return when (reason) {
            Reason.OK -> null
            Reason.LABEL_NOT_FOUND -> "Plan stopped$suffix: button or label not found on screen."
            Reason.LABEL_AMBIGUOUS -> "Plan stopped$suffix: ambiguous duplicate label on screen."
            Reason.APP_NOT_FOUND -> "Plan stopped$suffix: app not found."
            Reason.APP_NOT_OPENED -> "Plan stopped$suffix: app did not open."
            Reason.HOME_NOT_REACHED -> "Plan stopped$suffix: did not return to Home."
            Reason.NOT_SEEN -> "Plan stopped$suffix: expected screen result did not appear."
            Reason.NOTHING_CHECKED -> "Plan finished without verifying final screen state."
            Reason.INPUT_FAILED -> "Plan stopped$suffix: Android could not perform input or gesture."
            Reason.NO_EFFECT -> "Plan stopped$suffix: screen did not change."
            Reason.DEADLINE -> "Plan stopped$suffix: time budget expired."
            Reason.CANCELLED -> "Plan stopped$suffix: cancelled by user."
            Reason.POLICY -> "Plan stopped$suffix: paused or protected/blocked screen active."
        }
    }
}

data class AutomationPolicySnapshot(
    val paused: Boolean = false,
    val blockedPackages: Set<String> = emptySet(),
) {
    fun blocksAny(packages: Collection<String?>): Boolean =
        packages.any { it != null && it in blockedPackages }
}

/** Executes a parsed [PilotPlan] deterministically with per-step verification and safety gating. */
class PilotPlanExecutor(
    private val phone: MusePhoneActions,
    private val clock: MuseClock,
    private val policy: () -> AutomationPolicySnapshot = { AutomationPolicySnapshot() },
    private val typer: TextTyperEngine = TextTyperEngine(phone, clock),
    private val tuning: Tuning = Tuning(),
) {
    data class Tuning(
        val loadMs: Long = 3_000L,
        val seeMs: Long = 6_000L,
        val openMs: Long = 8_000L,
        val pollMs: Long = 150L,
    )

    private class Stop(val reason: PlanRunReport.Reason) : Exception(reason.wire)

    @Volatile
    private var cancelled = false
    private var deadlineMs = Long.MAX_VALUE
    private var baseline: Int? = null
    private var unchecked = false

    fun cancel() {
        cancelled = true
    }

    suspend fun run(plan: PilotPlan, deadlineMs: Long): PlanRunReport {
        this.deadlineMs = deadlineMs
        val done = mutableListOf<PlanRunReport.StepResult>()
        plan.steps.forEachIndexed { index, step ->
            val started = clock.nowMs()
            val reason = try {
                check()
                perform(step)
                PlanRunReport.Reason.OK
            } catch (stop: Stop) {
                stop.reason
            }
            done += PlanRunReport.StepResult(index, reason, clock.nowMs() - started)
            if (reason != PlanRunReport.Reason.OK) {
                return PlanRunReport(PlanRunReport.Outcome.NOT_VERIFIED, reason, index, done)
            }
        }
        if (unchecked) {
            return PlanRunReport(PlanRunReport.Outcome.NOT_VERIFIED, PlanRunReport.Reason.NOTHING_CHECKED, null, done)
        }
        return PlanRunReport(PlanRunReport.Outcome.VERIFIED, PlanRunReport.Reason.OK, null, done)
    }

    private suspend fun perform(step: Step) {
        when (step) {
            Step.Home -> home()
            is Step.Open -> open(step.names)
            is Step.Tap -> tap(step.labels)
            is Step.See -> see(step.labels)
            Step.Back -> stroke { phone.global(MuseGlobalAction.BACK) }
            is Step.Scroll -> stroke { scroll(step.direction) }
            is Step.Wait -> clock.sleep(minOf((step.seconds * 1000).toLong(), remaining()))
            is Step.Type -> act(verified = true) {
                val field = typer.focused() ?: throw Stop(PlanRunReport.Reason.INPUT_FAILED)
                val methods = TextTypeMethod.chain(null, phone.readiness().imeAccess)
                    ?: throw Stop(PlanRunReport.Reason.INPUT_FAILED)
                typer.type(field, step.text, methods, clear = false).committed
            }
            Step.Enter -> act {
                val field = typer.focused() ?: throw Stop(PlanRunReport.Reason.INPUT_FAILED)
                phone.enter(field) != null
            }
        }
    }

    private suspend fun home() {
        val start = clock.nowMs()
        if (!phone.global(MuseGlobalAction.HOME)) throw Stop(PlanRunReport.Reason.INPUT_FAILED)
        verifyWindow(start, tuning.loadMs, PlanRunReport.Reason.HOME_NOT_REACHED) {
            it in phone.homePackages()
        }
        confirmed()
    }

    private suspend fun open(names: List<String>) {
        val apps = phone.launcherApps()
        val app = names.firstNotNullOfOrNull { (MuseAppMatcher.match(apps, it) as? MuseAppMatcher.Result.Found)?.app }
            ?: throw Stop(PlanRunReport.Reason.APP_NOT_FOUND)
        if (app.packageName in policy().blockedPackages) throw Stop(PlanRunReport.Reason.POLICY)
        val start = clock.nowMs()
        if (!phone.launch(app)) throw Stop(PlanRunReport.Reason.APP_NOT_OPENED)
        verifyWindow(start, tuning.openMs, PlanRunReport.Reason.APP_NOT_OPENED) { it == app.packageName }
        confirmed()
    }

    private suspend fun tap(labels: List<String>) {
        var found = emptyList<MuseScreenItem>()
        val shown = waitFor(tuning.loadMs) { snap ->
            ScreenTextMatcher.exactMatches(snap.items, labels).also { found = it }.isNotEmpty()
        } ?: throw Stop(PlanRunReport.Reason.LABEL_NOT_FOUND)
        val spots = found.map { it.centerX.toInt() to it.centerY.toInt() }.distinct()
        if (spots.size > 1) throw Stop(PlanRunReport.Reason.LABEL_AMBIGUOUS)
        val target = found.first()
        baseline = MuseTreeSignature.of(shown)
        val start = clock.nowMs()
        phone.tap(target.centerX, target.centerY, MuseTapKind.Single, target)
            ?: throw Stop(PlanRunReport.Reason.INPUT_FAILED)
        SettleEngine.waitForQuiet({ phone.lastEventMs() }, clock, start)
        unchecked = true
    }

    private suspend fun see(labels: List<String>) {
        val before = baseline
        waitFor(minOf(tuning.seeMs, remaining())) { snap ->
            ScreenTextMatcher.exactMatches(snap.items, labels).isNotEmpty() &&
                (before == null || MuseTreeSignature.of(snap) != before)
        } ?: throw Stop(PlanRunReport.Reason.NOT_SEEN)
        confirmed()
    }

    private suspend fun stroke(action: suspend () -> Boolean) {
        val before = snapshot()?.let(MuseTreeSignature::of)
        val start = clock.nowMs()
        if (!action()) throw Stop(PlanRunReport.Reason.NO_EFFECT)
        SettleEngine.waitForQuiet({ phone.lastEventMs() }, clock, start)
        val after = snapshot()?.let(MuseTreeSignature::of)
        if (before != null && after == before) throw Stop(PlanRunReport.Reason.NO_EFFECT)
        baseline = before
        unchecked = true
    }

    private suspend fun act(verified: Boolean = false, action: suspend () -> Boolean) {
        baseline = snapshot()?.let(MuseTreeSignature::of)
        val start = clock.nowMs()
        if (!action()) throw Stop(PlanRunReport.Reason.INPUT_FAILED)
        SettleEngine.waitForQuiet({ phone.lastEventMs() }, clock, start, verified)
        unchecked = true
    }

    private suspend fun scroll(direction: Direction): Boolean {
        val forward = direction == Direction.DOWN
        if (phone.scroll(forward)) return true
        val snap = snapshot() ?: return false
        val (from, to) = MuseSwipeGeometry.direction(if (forward) "down" else "up", snap.widthDp, snap.heightDp)
            ?: return false
        return phone.swipe(from.x, from.y, to.x, to.y, MuseSwipeGeometry.durationMs(null))
    }

    private suspend fun verifyWindow(start: Long, timeout: Long, failure: PlanRunReport.Reason, matches: (String) -> Boolean) {
        val until = clock.nowMs() + timeout
        while (true) {
            waitFor((until - clock.nowMs()).coerceAtLeast(0L)) { it.packageName?.let(matches) == true }
                ?: throw Stop(failure)
            SettleEngine.waitForQuiet({ phone.lastEventMs() }, clock, start, verified = true)
            check()
            if (snapshot()?.packageName?.let(matches) == true) return
            if (clock.nowMs() >= until) throw Stop(failure)
        }
    }

    private fun confirmed() {
        baseline = null
        unchecked = false
    }

    private suspend fun waitFor(ms: Long, test: (MuseScreenSnapshot) -> Boolean): MuseScreenSnapshot? {
        val until = clock.nowMs() + minOf(ms, remaining())
        while (true) {
            check()
            snapshot()?.takeIf(test)?.let { return it }
            if (clock.nowMs() >= until) return null
            clock.sleep(tuning.pollMs)
        }
    }

    private fun remaining() = (deadlineMs - clock.nowMs()).coerceAtLeast(0L)

    private fun check() {
        if (cancelled) throw Stop(PlanRunReport.Reason.CANCELLED)
        if (clock.nowMs() >= deadlineMs) throw Stop(PlanRunReport.Reason.DEADLINE)
        allowed(phone.visiblePackages())
    }

    private suspend fun snapshot(): MuseScreenSnapshot? =
        phone.snapshot()?.also { allowed(it.visiblePackages) }

    private fun allowed(visible: Set<String>) {
        val p = policy()
        if (p.paused || p.blocksAny(visible)) throw Stop(PlanRunReport.Reason.POLICY)
    }
}
