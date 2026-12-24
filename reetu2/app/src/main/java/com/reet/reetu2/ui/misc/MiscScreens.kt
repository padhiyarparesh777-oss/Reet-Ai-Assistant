package com.reet.reetu2.ui.misc

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.components.SimpleTopBar

// ---------------------------------------------------------------------------
// Help center
// ---------------------------------------------------------------------------

private data class Faq(val question: String, val answer: String)

private val faqs = listOf(
    Faq(
        "How do I connect a model?",
        "Free AI (No Key) is ready by default for instant chat. You can also open Settings → AI providers, " +
            "pick OpenAI, Google Gemini, Anthropic, Groq or a custom endpoint, paste the base URL, the exact " +
            "model id and your API key, then tap Test connection. Models appear in the picker at the top of the chat.",
    ),
    Faq(
        "Why does Reetu2.0 show a setup message instead of replying?",
        "Reetu2.0 never simulates answers. If you disable Free AI without configuring another provider, or " +
            "lack a search/image key for those features, the app explains what is missing instead of inventing a response.",
    ),
    Faq(
        "Where are my API keys stored?",
        "Keys are encrypted with an AES-GCM key held by the Android Keystore and excluded from backups. " +
            "They are only sent to the provider base URL you configure, or to your proxy if you enable it.",
    ),
    Faq(
        "Do my chats survive an app restart?",
        "Yes. Conversations, messages, attachments and library entries are stored in a local SQLite " +
            "database. Chats are grouped by Today, Yesterday, Previous 7 days and so on in the sidebar.",
    ),
    Faq(
        "How do attachments work?",
        "Images are sent to vision-capable models. PDF, DOCX, CSV, XLSX and text files have their text " +
            "extracted locally and added to your message. Audio files are transcribed automatically when you " +
            "configure Whisper or a transcription endpoint in Settings → Voice; otherwise an honest note is sent.",
    ),
    Faq(
        "How do I export a conversation?",
        "Open the ⋮ menu in the chat header for Share, Export as TXT or Export as PDF. Individual replies " +
            "can be copied, shared or exported from the action row below the message.",
    ),
    Faq(
        "Is there a subscription?",
        "No. Built-in Free AI works with no API key (subject to upstream rate limits), or you can connect " +
            "your own provider keys and pay that provider directly. Settings → Data controls tracks your " +
            "local requests and token usage on this device.",
    ),
    Faq(
        "Voice input does not work",
        "Grant microphone permission, make sure the device has a speech recognition service, and check " +
            "that network access is available. You can change the recognition language inside Voice mode.",
    ),
    Faq(
        "How do I use my own backend?",
        "Run the bundled proxy (see the repository's backend folder) with provider keys on the server, then " +
            "enable Settings → Web & image → Use my backend proxy and enter its base URL and optional token.",
    ),
    Faq(
        "How do Special Features, Phone Control, and Cloud Memory work?",
        "Open Settings → Special Features to toggle hands-free Phone Control, enable Accessibility Service " +
            "(screen touch, scrolling, app closing, and typing into active Gboard fields), activate Device Admin " +
            "(instant screen lock), configure Reet companion memories, and connect Firebase or the backend proxy " +
            "for permanent cloud sync.",
    ),
)

@Composable
fun HelpScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SimpleTopBar(title = "Help center", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.HelpOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Quick answers and setup",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                "Chats, settings and the library work offline. Chat, web search and image generation need " +
                    "the provider you configure.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
            )
            faqs.forEach { faq ->
                FaqRow(faq)
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "Still stuck? Include your device model, Android version and the exact error text from the app " +
                    "when you report a problem to the developer.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun FaqRow(faq: Faq) {
    var open by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clickable { open = !open },
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    faq.question,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(rotation),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(visible = open) {
                Column {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        faq.answer,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
