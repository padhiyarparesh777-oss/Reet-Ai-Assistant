package com.reet.ai.ui.misc

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Schema
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.ai.ui.components.SectionHeader
import com.reet.ai.ui.components.SettingsCard
import com.reet.ai.ui.components.SimpleTopBar
import com.reet.ai.ui.components.StatusPill
import com.reet.ai.vm.SettingsViewModel

@Composable
fun UpgradeScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenProviders: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var billingInfo by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.load() }

    if (billingInfo) {
        AlertDialog(
            onDismissRequest = { billingInfo = false },
            title = { Text("Billing integration") },
            text = {
                Text(
                    "This build has no payment provider connected, so no subscription can be purchased " +
                        "and no plan status is faked.\n\nTo enable paid plans, add a BillingClient " +
                        "(Google Play Billing) or your own payment backend, verify purchases server-side, " +
                        "and store the entitlement in your user account. The app already tracks local request " +
                        "and token usage in Settings → Data controls, which a server-side quota check can use.\n\n" +
                        "Until then, Reet AI uses your own provider keys and bills nothing itself.",
                )
            },
            confirmButton = { TextButton(onClick = { billingInfo = false }) { Text("Got it") } },
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SimpleTopBar(title = "Plans & usage", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Icon(
                        Icons.Outlined.WorkspacePremium,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        "Bring your own keys",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        "Reet AI has no bundled model and no hidden quotas. You connect OpenAI, Gemini, " +
                            "Anthropic or your own endpoint and pay that provider directly.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    OutlinedButton(
                        onClick = onOpenProviders,
                        modifier = Modifier.padding(top = 10.dp),
                    ) { Text("Manage providers") }
                }
            }

            SectionHeader("Your usage on this device")
            SettingsCard {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    UsageMetric("Today", state.usage.requestsToday.toString(), "requests", Modifier.weight(1f))
                    UsageMetric("Today", formatTokens(state.usage.tokensInToday + state.usage.tokensOutToday), "tokens", Modifier.weight(1f))
                    UsageMetric("All time", state.usage.requestsTotal.toString(), "requests", Modifier.weight(1f))
                }
                Text(
                    "Measured from provider usage fields or estimated when a provider omits them. " +
                        "Nothing is uploaded; these counters live in the local database.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }

            SectionHeader("Plans")
            PlanCard(
                name = "Free (current mode)",
                price = "₹0 · BYO keys",
                active = true,
                features = listOf(
                    "All chat, voice, image and library features",
                    "Unlimited local chats and attachments",
                    "Your provider's own rate limits apply",
                    "Local usage tracking",
                ),
            )
            Spacer(Modifier.height(10.dp))
            PlanCard(
                name = "Pro",
                price = "Not available in this build",
                active = false,
                features = listOf(
                    "Managed models without your own keys",
                    "Higher daily limits",
                    "Cloud sync across devices",
                    "Priority support",
                ),
            )
            Spacer(Modifier.height(10.dp))
            PlanCard(
                name = "Premium",
                price = "Not available in this build",
                active = false,
                features = listOf(
                    "Everything in Pro",
                    "Team workspaces and sharing",
                    "Admin controls and audit log",
                    "Early access features",
                ),
            )

            SectionHeader("Subscription architecture")
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { billingInfo = true }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Schema,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("How billing plugs in", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Play Billing or a custom backend, server-side entitlement checks, no fake status.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null)
                }
            }
            Text(
                "Plans shown above are the intended product structure. They are not for sale in this build " +
                    "and no current plan badge is displayed anywhere in the app.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun UsageMetric(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatTokens(value: Long): String = when {
    value >= 1_000_000 -> String.format("%.1fM", value / 1_000_000.0)
    value >= 1_000 -> String.format("%.1fK", value / 1_000.0)
    else -> value.toString()
}

@Composable
private fun PlanCard(
    name: String,
    price: String,
    active: Boolean,
    features: List<String>,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            width = if (active) 2.dp else 1.dp,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (active) {
                    StatusPill(
                        "Current",
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Text(
                price,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            features.forEach { feature ->
                Row(modifier = Modifier.padding(top = 7.dp), verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(feature, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Help center
// ---------------------------------------------------------------------------

private data class Faq(val question: String, val answer: String)

private val faqs = listOf(
    Faq(
        "How do I connect a model?",
        "Open Settings → AI providers, pick OpenAI, Google Gemini, Anthropic or a custom endpoint, " +
            "paste the base URL, the exact model id and your API key, then tap Test connection. " +
            "The model appears in the picker at the top of the chat.",
    ),
    Faq(
        "Why does Reet AI show a setup message instead of replying?",
        "Reet AI has no built-in model and never simulates answers. Without a connected provider, " +
            "or without a search/image key for those features, the app explains what is missing instead " +
            "of inventing a response.",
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
        "Images are sent to vision-capable models. PDF, DOCX, CSV, XLSX and TXT files have their text " +
            "extracted locally and added to your message. Audio files are attached and kept in the library; " +
            "file transcription is not enabled in this build, so the app says that instead of inventing a transcript.",
    ),
    Faq(
        "How do I export a conversation?",
        "Open the ⋮ menu in the chat header for Share, Export as TXT or Export as PDF. Individual replies " +
            "can be copied, shared or exported from the action row below the message.",
    ),
    Faq(
        "Is there a subscription?",
        "Not in this build. You use your own provider keys and pay that provider. The Plans screen explains " +
            "where a Play Billing or backend integration would plug in; no fake plan status is shown.",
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
