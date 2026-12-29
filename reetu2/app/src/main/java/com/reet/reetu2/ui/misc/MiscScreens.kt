package com.reet.reetu2.ui.misc

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing

private data class Faq(val question: String, val answer: String)

private val faqs = listOf(
    Faq(
        "How do I connect an AI model?",
        "Free AI (No Key) works out of the box, or open Settings → AI Models & Memory → AI providers & models to configure Groq, OpenAI, Google Gemini, Anthropic, or a custom OpenAI-compatible endpoint.",
    ),
    Faq(
        "How does Voice HUD work?",
        "Tap the orb or mic button on the Home HUD to speak in Hinglish, Hindi, or English. Direct device commands (brightness, torch, open app, battery) run fast; complex questions go to your AI model.",
    ),
    Faq(
        "Why do some phone controls need extra permissions?",
        "Android restricts screen reading, tapping, brightness, DND, and overlays to user-granted permissions. Open Permissions Center anytime to view live status and grant only what you need.",
    ),
    Faq(
        "Where are my API keys and memories stored?",
        "API keys are encrypted with AES-GCM in Android Keystore. Chats, memories, notes, reminders, and settings stay in local storage on this device with allowBackup=false. Cloud memory sync is off by default; if you turn it on, memories sync only to the Firebase project you configure.",
    ),
    Faq(
        "What data leaves my device?",
        "Chats, memories, notes, reminders, and settings stay in local app storage. Your prompts (plus relevant memories or attachments) are sent to the AI provider you are using. With the default Free AI (no key), prompts go to a third-party public endpoint (currently text.pollinations.ai); adding your own Gemini, Groq, OpenAI, Anthropic, or custom key sends requests to that provider or your configured proxy instead. Voice conversations use Gemini Live AI Agents (or an optional custom VoxCPM2 server you configure); no standalone Gemini TTS or offline Android TTS fallback is used. There are no Reetu accounts, ads, or analytics by default.",
    ),
    Faq(
        "How do I use the floating orb or Quick Settings tile?",
        "Enable Floating orb overlay in Settings (requires Display over other apps). You can also add the 'Reetu' tile in your Android Quick Settings shade to launch Voice HUD from any app.",
    ),
    Faq(
        "How do attachments work?",
        "In Chat, tap + to attach photos (for vision models), PDFs/DOCX/CSV/TXT (text extracted locally), or audio files (transcribed when Whisper is configured in Settings → Voice & Gemini Live → Voice, Gemini Live & Speech).",
    ),
)

@Composable
fun HelpScreen(onBack: () -> Unit) {
    val type = LocalReetuTypography.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReetuColors.bg),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ReetuSpacing.maxContentWidth),
        ) {
            TopBar(title = "Help", onBack = onBack)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Device voice commands, controls, history, memory, notes, and reminders work on this device. AI replies go to your selected provider — default Free AI (no key) uses a public third-party endpoint. Live voice uses Gemini Live AI Agents (or optional self-hosted VoxCPM2 server); no standalone Gemini TTS or offline Android TTS fallback is used.",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                faqs.forEach { faq ->
                    FaqRow(faq)
                }
                Spacer(Modifier.height(ReetuSpacing.lg))
            }
        }
    }
}

@Composable
private fun FaqRow(faq: Faq) {
    val type = LocalReetuTypography.current
    var open by rememberSaveable { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Surface(
        shape = RoundedCornerShape(ReetuRadius.md),
        color = ReetuColors.surface1,
        border = BorderStroke(1.dp, ReetuColors.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ReetuRadius.md))
            .clickable { open = !open },
    ) {
        Column(modifier = Modifier.padding(ReetuSpacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = faq.question,
                    style = type.body,
                    color = ReetuColors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = if (open) "Collapse" else "Expand",
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(rotation),
                    tint = ReetuColors.textSecondary,
                )
            }
            AnimatedVisibility(visible = open) {
                Column {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        thickness = 1.dp,
                        color = ReetuColors.hairline,
                    )
                    Text(
                        text = faq.answer,
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                }
            }
        }
    }
}
