package com.reet.reetu2.ui.settings

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.ai.GeminiKeyPool
import com.reet.reetu2.ai.HostedFreeLlmApi
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingsGroup
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vm.ProviderUiState
import com.reet.reetu2.vm.SettingsUiState
import com.reet.reetu2.vm.SettingsViewModel

@Composable
fun ProvidersScreen(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    editingProviderId: String?,
    onEditProvider: (String?) -> Unit,
    onBack: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val settings = state.settings
    val usableModels = remember(state.providers, settings) { state.usableModels() }
    val activeModel = ModelCatalog.resolveActive(usableModels, settings.activeModelKey)

    var showPresetKeys by rememberSaveable { mutableStateOf(false) }
    // Typed secrets stay in plain remember (not saved instance state).
    var groqInput by remember { mutableStateOf("") }
    // Keystore decryption runs on Dispatchers.IO, never during composition on Main.
    val groqMasked by produceState<String?>(initialValue = null, state.loaded, state.secretsVersion) {
        value = viewModel.groqKeyMasked()
    }
    val geminiRawPool by produceState<String>(initialValue = "", state.loaded, state.secretsVersion) {
        value = viewModel.geminiRawPool()
    }
    val poolRev by GeminiKeyPool.revision.collectAsStateWithLifecycle()
    val poolSummary = remember(geminiRawPool, settings.geminiDailyTokenBudgetPerKey, state.usage, poolRev) {
        GeminiKeyPool.summarizePool(
            rawPool = geminiRawPool,
            dailyBudgetPerKey = settings.geminiDailyTokenBudgetPerKey,
            fallbackUsedTokensToday = state.usage.tokensInToday + state.usage.tokensOutToday,
        )
    }
    var budgetDraft by remember(settings.geminiDailyTokenBudgetPerKey) {
        mutableStateOf(settings.geminiDailyTokenBudgetPerKey.toString())
    }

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
            TopBar(title = "AI providers", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ReetuSpacing.sm),
            ) {
                state.message?.let { msg ->
                    InlineBanner(
                        message = msg,
                        tone = StatusTone.ACCENT,
                        onDismiss = viewModel::dismissMessage,
                    )
                }

                Text(
                    text = "Keys are encrypted in Android Keystore and never included in backups. Built-in Free AI works with no key (it sends prompts to a public third-party endpoint). FreeLLMAPI (Local) talks to http://127.0.0.1:3001/v1 with its unified key; if this build embeds a hosted FreeLLMAPI, it auto-connects over HTTPS with its build-provided key. Keep the global Backend proxy OFF for FreeLLMAPI.",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )

                val activeAgent = AgentConfigPolicy.activeAgent(settings)
                SectionHeader("Model & failover (${activeAgent.displayName})")
                SettingsGroup {
                    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md)) {
                        if (usableModels.isNotEmpty()) {
                            ReetuSelectionRow(
                                label = "Active model",
                                value = activeModel?.let { "${it.label} · ${it.providerLabel}" } ?: "Auto",
                                selectedCode = activeModel?.key,
                                options = usableModels.map { it.key to "${it.label} · ${it.providerLabel}" },
                                onSelect = { key ->
                                    viewModel.updateSettings {
                                        AgentConfigPolicy.updateActiveProfile(it) { p -> p.copy(modelKey = key) }
                                    }
                                },
                            )
                        } else {
                            Text(
                                text = "No usable provider yet. Enable Free AI or add a key below so models appear in this picker.",
                                style = type.meta,
                                color = ReetuColors.textMuted,
                                modifier = Modifier.padding(vertical = 10.dp),
                            )
                        }
                    }
                }
                Text(
                    text = "Only enabled providers that are actually usable (Free AI, or providers with a saved/preset key) are listed. If one fails before replying, Reetu automatically tries the next usable provider.",
                    style = type.meta,
                    color = ReetuColors.textMuted,
                    modifier = Modifier.padding(horizontal = ReetuSpacing.xxs),
                )

                SectionHeader("Gemini Pro Multi-Key Pool & Daily Budget")
                SettingsGroup {
                    Column(
                        modifier = Modifier.padding(ReetuSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val todayTotal = poolSummary.totalTokensToday
                        val budgetText = if (poolSummary.hasBudgetLimit) {
                            "${formatTokensCompactUi(todayTotal)} used / ${formatTokensCompactUi(poolSummary.totalDailyBudget)} (${poolSummary.remainingPercent}% left)"
                        } else {
                            "${formatTokensCompactUi(todayTotal)} used today · Unlimited limit"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (poolSummary.keyCount > 0) {
                                    "${poolSummary.keyCount} Gemini key(s) · Active #${poolSummary.activeSlot.coerceAtLeast(1)}"
                                } else {
                                    "No Gemini keys added yet"
                                },
                                style = type.body,
                                color = ReetuColors.textPrimary,
                            )
                            StatusPill(
                                text = budgetText,
                                tone = if (poolSummary.remainingPercent <= 20 && poolSummary.hasBudgetLimit) {
                                    StatusTone.WARNING
                                } else {
                                    StatusTone.SUCCESS
                                },
                            )
                        }
                        Text(
                            text = "Add 2–3 Gemini Pro API keys (one per line inside Google Gemini below). On HTTP 429, quota limit, or daily token cap, Reet rotates automatically to the next key.",
                            style = type.meta,
                            color = ReetuColors.textSecondary,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(
                                500_000L to "500K",
                                1_000_000L to "1M",
                                2_000_000L to "2M",
                                0L to "No Cap",
                            ).forEach { (cap, label) ->
                                val selected = settings.geminiDailyTokenBudgetPerKey == cap
                                Surface(
                                    onClick = { viewModel.updateGeminiDailyBudget(cap) },
                                    shape = RoundedCornerShape(ReetuRadius.sm),
                                    color = if (selected) ReetuColors.accentSoft else ReetuColors.surface2,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) ReetuColors.accent else ReetuColors.hairline,
                                    ),
                                ) {
                                    Text(
                                        text = label,
                                        style = type.label,
                                        color = if (selected) ReetuColors.accent else ReetuColors.textSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = budgetDraft,
                                onValueChange = { raw -> budgetDraft = raw.filter { it.isDigit() }.take(10) },
                                label = { Text("Daily token limit per key") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = reetuTextFieldColors(),
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    val parsed = budgetDraft.toLongOrNull() ?: 1_000_000L
                                    viewModel.updateGeminiDailyBudget(parsed)
                                    viewModel.notify("Daily limit set to ${if (parsed == 0L) "Unlimited" else "$parsed tokens/key"}.")
                                },
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ReetuColors.accent,
                                    contentColor = ReetuColors.accentInk,
                                ),
                            ) {
                                Text("Apply", style = type.label, color = ReetuColors.accentInk)
                            }
                        }
                    }
                }

                SectionHeader("Providers")
                state.providers.forEach { provider ->
                    val hasUrl = provider.config.baseUrl.isNotBlank()
                    val usable = provider.isUsable(settings)
                    val dotColor = when {
                        !provider.config.enabled -> ReetuColors.textMuted
                        usable -> ReetuColors.success
                        else -> ReetuColors.warning
                    }
                    val statusText = when {
                        !provider.config.enabled -> "Off"
                        usable -> "Ready"
                        !hasUrl -> "Needs URL"
                        provider.config.type.requiresKey -> "Needs key"
                        else -> "Not ready"
                    }
                    val statusTone = when {
                        !provider.config.enabled -> StatusTone.NEUTRAL
                        usable -> StatusTone.SUCCESS
                        else -> StatusTone.WARNING
                    }

                    Surface(
                        shape = RoundedCornerShape(ReetuRadius.md),
                        color = ReetuColors.surface1,
                        border = BorderStroke(1.dp, ReetuColors.hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(ReetuRadius.md))
                            .clickable { onEditProvider(provider.config.id) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = ReetuSpacing.md, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = provider.config.label,
                                        style = type.body,
                                        color = ReetuColors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    StatusPill(text = statusText, tone = statusTone)
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${provider.config.model.ifBlank { "No model id" }} · ${provider.config.type.label}",
                                    style = type.bodySmall,
                                    color = ReetuColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = provider.config.enabled,
                                onCheckedChange = { enabled ->
                                    viewModel.setProviderEnabled(provider.config, enabled)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ReetuColors.accentInk,
                                    checkedTrackColor = ReetuColors.accent,
                                    checkedBorderColor = ReetuColors.accent,
                                    uncheckedThumbColor = ReetuColors.textSecondary,
                                    uncheckedTrackColor = ReetuColors.surface2,
                                    uncheckedBorderColor = ReetuColors.hairline,
                                ),
                            )
                        }
                    }
                }

                TextButton(
                    onClick = viewModel::addCustomProvider,
                    modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, tint = ReetuColors.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add custom endpoint", style = type.label, color = ReetuColors.accent)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ReetuRadius.sm))
                        .clickable { showPresetKeys = !showPresetKeys }
                        .padding(vertical = ReetuSpacing.xs, horizontal = ReetuSpacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "QUICK KEY SETUP",
                        style = type.section,
                        color = ReetuColors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = if (showPresetKeys) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = ReetuColors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }

                AnimatedVisibility(visible = showPresetKeys) {
                    SettingsGroup {
                        Column(
                            modifier = Modifier.padding(ReetuSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Save Groq (chat + Whisper STT) key in one step. Default live voice (REET Female / JARVIS Male) uses your Gemini key automatically via Gemini Live AI Agents.",
                                style = type.bodySmall,
                                color = ReetuColors.textSecondary,
                            )
                            OutlinedTextField(
                                value = groqInput,
                                onValueChange = { groqInput = it },
                                label = { Text("Groq API key") },
                                placeholder = { Text(savedKeyPlaceholder(groqMasked, "gsk_...")) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = reetuTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        viewModel.savePresetKeys(groqKey = groqInput)
                                        groqInput = ""
                                    },
                                    enabled = groqInput.isNotBlank(),
                                    shape = RoundedCornerShape(ReetuRadius.sm),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ReetuColors.accent,
                                        contentColor = ReetuColors.accentInk,
                                    ),
                                ) {
                                    Text("Save key", style = type.label, color = ReetuColors.accentInk)
                                }
                                if (groqMasked?.isNotBlank() == true) StatusPill("Groq saved", tone = StatusTone.SUCCESS)
                            }
                            if (groqMasked?.isNotBlank() == true) {
                                Text(
                                    text = "To remove a saved key, open the Groq/OpenAI/Gemini/etc. provider below and tap Clear saved key. A built-in preset Groq key may still work if present.",
                                    style = type.meta,
                                    color = ReetuColors.textMuted,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(ReetuSpacing.lg))
            }
        }
    }

    val editing = state.providers.firstOrNull { it.config.id == editingProviderId }
    if (editing != null) {
        ProviderEditorDialog(
            provider = editing,
            onDismiss = { onEditProvider(null) },
            onSave = { config, key -> viewModel.saveProvider(config, key) },
            onTest = { config, key -> viewModel.testProvider(config, key) },
            onDelete = {
                viewModel.deleteProvider(editing.config)
                onEditProvider(null)
            },
            onClearKey = { viewModel.clearProviderKey(editing.config) },
        )
    }
}

@Composable
fun ProviderEditorDialog(
    provider: ProviderUiState,
    onDismiss: () -> Unit,
    onSave: (ProviderConfig, String?) -> Unit,
    onTest: (ProviderConfig, String) -> Unit,
    onDelete: () -> Unit,
    onClearKey: (() -> Unit)? = null,
) {
    val type = LocalReetuTypography.current
    var label by rememberSaveable(provider.config.id) { mutableStateOf(provider.config.label) }
    var baseUrl by rememberSaveable(provider.config.id) { mutableStateOf(provider.config.baseUrl) }
    var model by rememberSaveable(provider.config.id) { mutableStateOf(provider.config.model) }
    // Pending API key input is a secret: keep it in plain remember, not saved instance state.
    var apiKey by remember(provider.config.id) { mutableStateOf("") }
    var revealGeminiKeys by remember(provider.config.id) { mutableStateOf(false) }
    val isGeminiMultiKey = provider.config.type == ProviderType.GEMINI
    val hostedFreeLlmApi = remember { HostedFreeLlmApi.current() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ReetuColors.surface1,
        titleContentColor = ReetuColors.textPrimary,
        title = { Text(provider.config.label, style = type.title) },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label") },
                    singleLine = true,
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    placeholder = {
                        Text(
                            when (provider.config.type) {
                                ProviderType.GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
                                ProviderType.ANTHROPIC -> "https://api.anthropic.com/v1"
                                ProviderType.GROQ -> "https://api.groq.com/openai/v1"
                                ProviderType.OPENROUTER -> ModelCatalog.OPENROUTER_BASE_URL
                                ProviderType.FREE -> "https://text.pollinations.ai/openai"
                                ProviderType.FREELLMAPI -> "https://your-freellmapi.onrender.com/v1 (or local http://127.0.0.1:3001/v1)"
                                else -> "https://api.openai.com/v1"
                            },
                        )
                    },
                    singleLine = true,
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model id") },
                    placeholder = {
                        Text(
                            when (provider.config.type) {
                                ProviderType.GROQ -> "e.g. openai/gpt-oss-20b"
                                ProviderType.OPENROUTER -> "e.g. ${ModelCatalog.DEFAULT_OPENROUTER_MODEL_ID}"
                                ProviderType.FREE -> "e.g. openai-fast"
                                ProviderType.FREELLMAPI -> "auto (or auto:fast, auto:smart, auto:cheap, auto:reliable, auto:balanced)"
                                ProviderType.GEMINI -> "e.g. gemini-3.5-flash-lite"
                                ProviderType.ANTHROPIC -> "e.g. claude-sonnet-4-5"
                                else -> "e.g. gpt-4o-mini"
                            },
                        )
                    },
                    singleLine = true,
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = {
                        Text(
                            when {
                                isGeminiMultiKey && provider.hasKey -> "Replace Gemini key pool (1 key per line)"
                                isGeminiMultiKey -> "Gemini API keys (1 per line for auto-rotation)"
                                provider.hasKey -> "Replace API key (optional)"
                                !provider.config.type.requiresKey -> "API key (optional)"
                                else -> "API key"
                            },
                        )
                    },
                    placeholder = {
                        Text(
                            when {
                                isGeminiMultiKey -> "AIzaSyAccount1...\nAIzaSyAccount2...\nAIzaSyAccount3..."
                                provider.hasKey -> "Key saved in Keystore"
                                provider.config.type == ProviderType.FREE -> "Not required"
                                provider.config.type == ProviderType.FREELLMAPI -> "Paste unified key from FreeLLMAPI dashboard"
                                provider.config.type == ProviderType.OPENROUTER -> "Paste your OpenRouter API key (sk-or-v1...)"
                                else -> "Paste API key"
                            },
                        )
                    },
                    singleLine = !isGeminiMultiKey,
                    minLines = if (isGeminiMultiKey) 2 else 1,
                    maxLines = if (isGeminiMultiKey) 5 else 1,
                    visualTransformation = if (!isGeminiMultiKey || !revealGeminiKeys) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isGeminiMultiKey) KeyboardType.Text else KeyboardType.Password,
                    ),
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (isGeminiMultiKey) {
                    val draftCount = GeminiKeyPool.parseKeys(apiKey).size
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (draftCount > 0) {
                                "$draftCount key(s) entered · Auto-rotates on 429 / daily cap"
                            } else {
                                "Paste 2–3 Gemini Pro keys (one per line) to auto-switch on limit."
                            },
                            style = type.meta,
                            color = ReetuColors.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { revealGeminiKeys = !revealGeminiKeys }) {
                            Text(if (revealGeminiKeys) "Hide" else "Show", color = ReetuColors.accent)
                        }
                    }
                }
                if (provider.config.type == ProviderType.OPENROUTER) {
                    Text(
                        text = "OpenRouter streams replies from ${ModelCatalog.OPENROUTER_BASE_URL} and requests include_usage so the final usage chunk reports input/output plus reasoning tokens (used in Test connection). Default ${ModelCatalog.DEFAULT_OPENROUTER_MODEL_ID} is free; free models share rate limits and may return 429/503 — the failover chain switches automatically. After saving the key, choose OpenRouter under Active model above.",
                        style = type.meta,
                        color = ReetuColors.textSecondary,
                    )
                }
                if (provider.config.type == ProviderType.FREELLMAPI) {
                    Text(
                        text = if (hostedFreeLlmApi != null) {
                            "This build includes hosted FreeLLMAPI (${hostedFreeLlmApi.baseUrl}) and auto-connects with its build-provided key on launch. Editing this URL points FreeLLMAPI at a local server (http://127.0.0.1:3001/v1, see docs/reetu2/FREELLMAPI.md) or another HTTPS host — paste that server's Unified API Key. Keep the global Backend proxy OFF for FreeLLMAPI."
                        } else {
                            "Start FreeLLMAPI locally (see docs/reetu2/FREELLMAPI.md), open http://127.0.0.1:3001 to finish first-run setup, and paste its Unified API Key here — or point the Base URL at a hosted HTTPS server like https://your-service.onrender.com/v1 with that server's key. Keep the global Backend proxy OFF for FreeLLMAPI."
                        },
                        style = type.meta,
                        color = ReetuColors.textSecondary,
                    )
                }
                if (provider.hasKey) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "A key is saved in Android Keystore. Leave the field blank to keep it, or paste a new key to replace it.",
                            style = type.meta,
                            color = ReetuColors.textSecondary,
                        )
                        if (onClearKey != null) {
                            TextButton(
                                onClick = {
                                    apiKey = ""
                                    onClearKey()
                                },
                                modifier = Modifier.align(Alignment.Start),
                            ) {
                                Text("Clear saved key", color = ReetuColors.danger)
                            }
                        }
                        if (provider.config.type == ProviderType.GROQ) {
                            Text(
                                text = "A built-in preset Groq key may still work after clearing your saved key.",
                                style = type.meta,
                                color = ReetuColors.textSecondary,
                            )
                        }
                        if (provider.config.type == ProviderType.OPENROUTER) {
                            Text(
                                text = "A built-in preset OpenRouter key may still work after clearing your saved key.",
                                style = type.meta,
                                color = ReetuColors.textSecondary,
                            )
                        }
                    }
                }
                if (provider.testResult != null) {
                    Text(
                        text = provider.testResult,
                        style = type.bodySmall,
                        color = if (provider.testOk) ReetuColors.success else ReetuColors.danger,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            onTest(
                                provider.config.copy(label = label, baseUrl = baseUrl, model = model),
                                apiKey,
                            )
                        },
                        enabled = !provider.testing,
                    ) {
                        Text(
                            text = if (provider.testing) "Testing…" else "Test connection",
                            color = ReetuColors.accent,
                        )
                    }
                    if (provider.config.type == ProviderType.CUSTOM) {
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onDelete) {
                            Text("Remove", color = ReetuColors.danger)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val config = provider.config.copy(
                        label = label.trim(),
                        baseUrl = baseUrl.trim(),
                        model = model.trim(),
                    )
                    val key = when {
                        apiKey.isNotBlank() -> apiKey.trim()
                        provider.hasKey -> null
                        else -> ""
                    }
                    onSave(config, key)
                    onDismiss()
                },
            ) { Text("Save", color = ReetuColors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = ReetuColors.textSecondary)
            }
        },
    )
}

private fun formatTokensCompactUi(tokens: Long): String = when {
    tokens >= 1_000_000L -> String.format(java.util.Locale.US, "%.2fM", tokens / 1_000_000.0)
    tokens >= 1_000L -> String.format(java.util.Locale.US, "%.1fK", tokens / 1_000.0)
    else -> tokens.toString()
}
