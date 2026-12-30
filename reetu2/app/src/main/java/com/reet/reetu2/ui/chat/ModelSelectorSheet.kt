package com.reet.reetu2.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.ThinkingLevel
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing

/**
 * AntiGem-style Model Selector Bottom Sheet with provider filter pills,
 * search, and Thinking / Vision / Tools / Audio capability indicators.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AntiGemModelSelectorSheet(
    models: List<ModelSpec>,
    activeKey: String,
    thinkingLevel: ThinkingLevel = ThinkingLevel.MEDIUM,
    @Suppress("UNUSED_PARAMETER") thinkingBudget: Int = 0,
    onSelect: (String) -> Unit,
    onThinkingLevel: (ThinkingLevel) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onThinkingBudget: (Int) -> Unit = {},
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val type = LocalReetuTypography.current
    var selectedProvider by remember { mutableStateOf("ALL") }
    var search by remember { mutableStateOf("") }

    val providerTabs = remember(models) {
        models.map { it.providerLabel }.distinct()
    }
    val filteredModels = remember(models, selectedProvider, search) {
        val q = search.trim().lowercase()
        models.filter { m ->
            val providerOk = selectedProvider == "ALL" || m.providerLabel == selectedProvider
            val searchOk = q.isEmpty() ||
                m.label.lowercase().contains(q) ||
                m.id.lowercase().contains(q) ||
                m.providerLabel.lowercase().contains(q)
            providerOk && searchOk
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ReetuColors.surface1,
        scrimColor = ReetuColors.scrim,
        shape = RoundedCornerShape(topStart = ReetuRadius.xl, topEnd = ReetuRadius.xl),
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = ReetuSpacing.lg, vertical = ReetuSpacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Select Model", style = type.title, color = ReetuColors.textPrimary)
                    Text(
                        "${models.size} models across ${providerTabs.size} active provider(s)",
                        style = type.meta,
                        color = ReetuColors.textSecondary,
                    )
                }
                TextButton(onClick = onOpenSettings) {
                    Text("Providers", color = ReetuColors.accent, style = type.label)
                }
            }

            if (models.size > 5) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Filter models…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(ReetuRadius.md),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ReetuColors.accent,
                        unfocusedBorderColor = ReetuColors.hairline,
                        focusedTextColor = ReetuColors.textPrimary,
                        unfocusedTextColor = ReetuColors.textPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (providerTabs.size > 1) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ProviderChip(
                        label = "All",
                        selected = selectedProvider == "ALL",
                        onClick = { selectedProvider = "ALL" },
                    )
                    providerTabs.forEach { tab ->
                        ProviderChip(
                            label = tab,
                            selected = selectedProvider == tab,
                            onClick = { selectedProvider = tab },
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Thinking:", style = type.meta, color = ReetuColors.textSecondary)
                ThinkingLevel.entries.forEach { level ->
                    ProviderChip(
                        label = level.label,
                        selected = thinkingLevel == level,
                        onClick = { onThinkingLevel(level) },
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (filteredModels.isEmpty()) {
                    Column(modifier = Modifier.padding(vertical = ReetuSpacing.md)) {
                        Text(
                            text = if (models.isEmpty()) "No active model ready." else "No matching models.",
                            style = type.body,
                            color = ReetuColors.textPrimary,
                        )
                        Text(
                            text = "Add API keys (Groq, OpenRouter, Gemini, DeepSeek) or enable local Ollama/LM Studio in Settings → AI Models.",
                            style = type.bodySmall,
                            color = ReetuColors.textSecondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                } else {
                    filteredModels.groupBy { it.providerLabel }.forEach { (provider, providerModels) ->
                        SectionHeader(provider, modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))
                        providerModels.forEach { model ->
                            val selected = model.key == activeKey
                            Surface(
                                shape = RoundedCornerShape(ReetuRadius.md),
                                color = if (selected) ReetuColors.accentSoft.copy(alpha = 0.55f) else ReetuColors.surface2,
                                border = BorderStroke(
                                    width = if (selected) 1.2.dp else 0.75.dp,
                                    color = if (selected) ReetuColors.accent else ReetuColors.hairline,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(ReetuRadius.md))
                                    .clickable { onSelect(model.key) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .sizeIn(minHeight = 56.dp)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = model.label,
                                            style = type.body.copy(
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            ),
                                            color = ReetuColors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = model.description,
                                            style = type.meta,
                                            color = ReetuColors.textSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (model.supportsThinking) StatusPill("think", tone = StatusTone.ACCENT)
                                        if (model.supportsImages) StatusPill("vision", tone = StatusTone.SUCCESS)
                                        if (model.supportsToolCalling) StatusPill("tools", tone = StatusTone.NEUTRAL)
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = "Selected",
                                                tint = ReetuColors.accent,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(ReetuSpacing.lg))
            }
        }
    }
}

@Composable
private fun ProviderChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val type = LocalReetuTypography.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ReetuRadius.pill),
        color = if (selected) ReetuColors.accentSoft else ReetuColors.surface2,
        border = BorderStroke(1.dp, if (selected) ReetuColors.accent else ReetuColors.hairline),
    ) {
        Text(
            text = label,
            style = type.meta.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) ReetuColors.accent else ReetuColors.textSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}
