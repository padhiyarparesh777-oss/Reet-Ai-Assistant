package com.reet.reetu2.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuMotion
import com.reet.reetu2.ui.theme.ReetuSpacing
import kotlinx.coroutines.delay
import java.util.Locale

data class ParsedAssistantContent(
    val prose: String,
    val steps: List<ActionStepItem>,
)

/**
 * Tolerant parser extracting inline action steps from:
 * 1) `**Phone Actions**` markdown footers emitted by `ChatViewModel.generateReply`
 * 2) Direct phone-control replies (`✓ ...` / `⚠ ...` with `Phone Control` modelLabel)
 * 3) Any inline `[[REET_ACTION: ...]]` tags emitted mid-stream or unstripped
 */
object ActionStepParser {

    private val FOOTER_HEADER_REGEX = Regex(
        """(?mi)^\s*\*\*Phone\s+Actions\*\*\s*$""",
    )
    private val FOOTER_LINE_REGEX = Regex(
        """^\s*[-*]\s*([✓⚠✕!●])\s*(?:`([^`]+)`|([a-z0-9_]+))\s*:\s*(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val DURATION_SUFFIX_REGEX = Regex("""\s*·\s*(\d+(?:\.\d+)?\s*(?:ms|s))\s*$""")

    fun parse(
        rawContent: String,
        modelLabel: String,
        isError: Boolean,
        isStreaming: Boolean,
    ): ParsedAssistantContent {
        val steps = mutableListOf<ActionStepItem>()

        // 1. Extract any inline [[REET_ACTION: {...}]] tags first
        val (noTagsText, tagCalls) = PhoneActionProtocol.extractActionTags(rawContent)
        tagCalls.forEachIndexed { idx, call ->
            val argsSummary = call.args.entries.joinToString(", ") { "${it.key}=${it.value}" }
            steps.add(
                ActionStepItem(
                    id = "tag-$idx-${call.tool}",
                    tool = call.tool,
                    title = humanToolTitle(call.tool),
                    detail = summarizeArgs(call.tool, call.args),
                    status = if (isStreaming) ActionStepStatus.RUNNING else ActionStepStatus.SUCCESS,
                    rawDetails = argsSummary,
                ),
            )
        }

        // 2. Check for **Phone Actions** footer section
        val headerMatch = FOOTER_HEADER_REGEX.find(noTagsText)
        val proseBeforeFooter = if (headerMatch != null) {
            val footerBlock = noTagsText.substring(headerMatch.range.last + 1)
            footerBlock.lines().forEachIndexed { idx, rawLine ->
                val line = rawLine.trim()
                if (line.isBlank()) return@forEachIndexed
                val m = FOOTER_LINE_REGEX.find(line)
                if (m != null) {
                    val mark = m.groupValues[1]
                    val tool = (m.groupValues[2].ifBlank { m.groupValues[3] }).lowercase(Locale.ROOT)
                    val rawMsg = m.groupValues[4].trim()
                    val durationMatch = DURATION_SUFFIX_REGEX.find(rawMsg)
                    val duration = durationMatch?.groupValues?.get(1).orEmpty()
                    val cleanMsg = if (durationMatch != null) {
                        rawMsg.removeRange(durationMatch.range).trim()
                    } else {
                        rawMsg
                    }
                    val status = when (mark) {
                        "✓" -> ActionStepStatus.SUCCESS
                        "✕" -> ActionStepStatus.FAILED
                        "●" -> ActionStepStatus.RUNNING
                        else -> if (cleanMsg.contains("fail", ignoreCase = true) ||
                            cleanMsg.contains("error", ignoreCase = true)
                        ) {
                            ActionStepStatus.FAILED
                        } else {
                            ActionStepStatus.WARNING
                        }
                    }
                    steps.add(
                        ActionStepItem(
                            id = "footer-$idx-$tool",
                            tool = tool,
                            title = humanToolTitle(tool),
                            detail = cleanMsg,
                            status = status,
                            rawDetails = rawMsg,
                            durationLabel = duration,
                        ),
                    )
                }
            }
            noTagsText.substring(0, headerMatch.range.first).trim()
        } else {
            noTagsText
        }

        // 3. Direct phone control single-turn replies ("✓ ..." / "⚠ ...")
        val isDirectPhoneControl = modelLabel.contains("Phone Control", ignoreCase = true)
        val trimmed = proseBeforeFooter.trim()
        if (steps.isEmpty() && (isDirectPhoneControl || trimmed.startsWith("✓ ") || trimmed.startsWith("⚠ "))) {
            val ok = trimmed.startsWith("✓") && !isError
            val body = trimmed.removePrefix("✓").removePrefix("⚠").removePrefix("✕").trim()
            if (body.isNotBlank()) {
                val inferredTool = inferToolFromMessage(body)
                steps.add(
                    ActionStepItem(
                        id = "direct-0-$inferredTool",
                        tool = inferredTool,
                        title = humanToolTitle(inferredTool),
                        detail = body,
                        status = if (ok) {
                            ActionStepStatus.SUCCESS
                        } else if (body.contains("permission", ignoreCase = true) ||
                            body.contains("Accessibility", ignoreCase = true) ||
                            body.contains("Enable", ignoreCase = true)
                        ) {
                            ActionStepStatus.WARNING
                        } else {
                            ActionStepStatus.FAILED
                        },
                        rawDetails = body,
                    ),
                )
                return ParsedAssistantContent(prose = "", steps = steps)
            }
        }

        val cleanProse = PhoneActionProtocol.stripControlTagsForDisplay(proseBeforeFooter)
            .replace(Regex("""\n*_Saved to memory:[^\n]*_""", RegexOption.IGNORE_CASE), "")
            .trim()

        return ParsedAssistantContent(prose = cleanProse, steps = steps)
    }

    fun humanToolTitle(tool: String): String = when (tool.lowercase(Locale.ROOT)) {
        "open_app" -> "Open app"
        "close_app" -> "Close app"
        "list_apps" -> "List apps"
        "play_youtube" -> "Play YouTube"
        "play_spotify" -> "Play Spotify"
        "read_screen" -> "Read screen"
        "tap_text" -> "Tap element"
        "tap_node" -> "Tap node"
        "tap_region" -> "Tap screen region"
        "tap_xy" -> "Tap coordinates"
        "scroll" -> "Scroll"
        "swipe" -> "Swipe"
        "type_text" -> "Type text"
        "press_send" -> "Send"
        "global_action" -> "System navigation"
        "lock_device" -> "Lock screen"
        "toggle_flashlight" -> "Flashlight"
        "set_volume" -> "Volume"
        "set_brightness" -> "Brightness"
        "set_dnd" -> "Do Not Disturb"
        "media_control" -> "Media control"
        "open_settings" -> "Open settings"
        "set_alarm" -> "Set alarm"
        "set_timer" -> "Set timer"
        "dial_number" -> "Open dialer"
        "call_number" -> "Call"
        "open_whatsapp" -> "WhatsApp"
        "compose_sms" -> "Compose SMS"
        "find_contact" -> "Find contact"
        "device_status", "get_battery" -> "Device status"
        "read_clipboard" -> "Read clipboard"
        "open_url" -> "Open link"
        "remember_fact" -> "Save memory"
        "set_auto_rotate" -> "Auto-rotate"
        "set_screen_timeout" -> "Screen timeout"
        "set_ringer_mode" -> "Ringer mode"
        "quick_toggle" -> "Quick toggle"
        "set_reminder" -> "Reminder"
        "save_note" -> "Save note"
        else -> tool.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    private fun summarizeArgs(tool: String, args: Map<String, String>): String {
        if (args.isEmpty()) return ""
        return when (tool) {
            "open_app", "close_app" -> args["app"] ?: args["name"].orEmpty()
            "set_brightness" -> args["percent"]?.let { "$it%" }.orEmpty()
            "set_volume" -> args["percent"]?.let { "$it%" } ?: args["action"].orEmpty()
            "tap_text" -> args["text"] ?: args["label"].orEmpty()
            "type_text" -> args["text"].orEmpty()
            "open_settings" -> args["panel"].orEmpty()
            "toggle_flashlight", "set_dnd" -> if (args["enabled"] == "true") "On" else "Off"
            "play_youtube", "play_spotify" -> args["query"] ?: args["song"].orEmpty()
            else -> args.values.firstOrNull().orEmpty()
        }
    }

    private fun inferToolFromMessage(message: String): String {
        val m = message.lowercase(Locale.ROOT)
        return when {
            m.contains("brightness") -> "set_brightness"
            m.contains("volume") || m.contains("mute") -> "set_volume"
            m.contains("flashlight") || m.contains("torch") -> "toggle_flashlight"
            m.contains("do not disturb") || m.contains("dnd") -> "set_dnd"
            m.contains("battery") || m.contains("ram") || m.contains("storage") -> "device_status"
            m.contains("lock") -> "lock_device"
            m.contains("youtube") -> "play_youtube"
            m.contains("spotify") -> "play_spotify"
            m.contains("whatsapp") -> "open_whatsapp"
            m.contains("screen") && m.contains("read") -> "read_screen"
            m.contains("scroll") -> "scroll"
            m.contains("tap") || m.contains("clicked") || m.contains("touch") -> "tap_text"
            m.contains("typed") -> "type_text"
            m.contains("settings") -> "open_settings"
            m.contains("opened") -> "open_app"
            m.contains("closed") -> "close_app"
            else -> "phone_control"
        }
    }
}

@Composable
fun ActionTimeline(
    steps: List<ActionStepItem>,
    modifier: Modifier = Modifier,
    collapsedMax: Int = 4,
) {
    if (steps.isEmpty()) return
    val type = LocalReetuTypography.current
    val animations = LocalAnimationsEnabled.current
    var showAll by remember(steps.size) { mutableStateOf(false) }

    val visibleSteps = if (showAll || steps.size <= collapsedMax) steps else steps.take(collapsedMax)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ReetuSpacing.xs),
    ) {
        visibleSteps.forEachIndexed { index, step ->
            var revealed by remember(step.id) { mutableStateOf(!animations) }
            LaunchedEffect(step.id, animations) {
                if (animations && !revealed) {
                    delay((index * ReetuMotion.stepStaggerMs).toLong())
                    revealed = true
                }
            }
            AnimatedVisibility(
                visible = revealed,
                enter = if (animations) {
                    fadeIn(tween(ReetuMotion.stepRiseMs)) +
                        slideInVertically(tween(ReetuMotion.stepRiseMs)) { 8 }
                } else {
                    fadeIn(tween(0))
                },
            ) {
                if (visibleSteps.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(ReetuColors.hairline),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        ActionStepCard(step = step, modifier = Modifier.weight(1f))
                    }
                } else {
                    ActionStepCard(step = step)
                }
            }
        }

        if (steps.size > collapsedMax) {
            TextButton(
                onClick = { showAll = !showAll },
                modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
            ) {
                Text(
                    text = if (showAll) "Show fewer" else "Show all (${steps.size})",
                    style = type.label,
                    color = ReetuColors.accent,
                )
            }
        }
    }
}
