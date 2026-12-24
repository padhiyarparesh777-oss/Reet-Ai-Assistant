package com.reet.reetu2.ui.memory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.ReetApp
import com.reet.reetu2.ai.MemoryEngine
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.ui.components.ConfirmSheet
import com.reet.reetu2.ui.components.EmptyState
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.QuickChip
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.util.TimeUtils
import com.reet.reetu2.vm.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MemoryFilter(val label: String) {
    ALL("All"),
    ABOUT_YOU("About you"),
    PREFERENCES("Preferences"),
    ROUTINES("Routines"),
    GENERAL("General"),
}

private val memoryCategories = listOf(
    "about_you" to "About you",
    "preference" to "Preferences",
    "routine" to "Routines",
    "general" to "General",
)

@Composable
fun MemoryScreen(
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as ReetApp
    val scope = rememberCoroutineScope()
    val type = LocalReetuTypography.current

    val state by settingsViewModel.state.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(MemoryFilter.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<MemoryItem?>(null) }
    var deleteTarget by remember { mutableStateOf<MemoryItem?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        settingsViewModel.load()
    }

    val filtered = remember(state.memories, query, activeFilter) {
        val cleanQuery = query.trim()
        state.memories.take(500).filter { item ->
            val matchesFilter = when (activeFilter) {
                MemoryFilter.ALL -> true
                MemoryFilter.ABOUT_YOU -> item.category == "about_you"
                MemoryFilter.PREFERENCES -> item.category == "preference"
                MemoryFilter.ROUTINES -> item.category == "routine"
                MemoryFilter.GENERAL -> item.category !in setOf("about_you", "preference", "routine")
            }
            val matchesQuery = cleanQuery.isBlank() ||
                item.fact.contains(cleanQuery, ignoreCase = true) ||
                item.keywords.contains(cleanQuery, ignoreCase = true)
            matchesFilter && matchesQuery
        }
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
                .widthIn(max = ReetuSpacing.maxContentWidth)
                .navigationBarsPadding(),
        ) {
            TopBar(
                title = "Memory",
                onBack = onBack,
                actions = {
                    TextButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = ReetuColors.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Add fact", style = type.label, color = ReetuColors.accent)
                    }
                    if (state.memories.isNotEmpty()) {
                        Box {
                            IconButton(
                                onClick = { overflowOpen = true },
                                modifier = Modifier.sizeIn(
                                    minWidth = ReetuSpacing.minTouchTarget,
                                    minHeight = ReetuSpacing.minTouchTarget,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = "Memory options",
                                    tint = ReetuColors.textPrimary,
                                )
                            }
                            DropdownMenu(
                                expanded = overflowOpen,
                                onDismissRequest = { overflowOpen = false },
                                containerColor = ReetuColors.surface2,
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Clear all memories", color = ReetuColors.danger) },
                                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = ReetuColors.danger) },
                                    onClick = {
                                        overflowOpen = false
                                        confirmClearAll = true
                                    },
                                )
                            }
                        }
                    }
                },
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(ReetuSpacing.sm),
            ) {
                banner?.let { msg ->
                    InlineBanner(
                        message = msg,
                        tone = StatusTone.ACCENT,
                        onDismiss = { banner = null },
                        autoDismissMs = 3500L,
                    )
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search memory…", style = type.bodySmall, color = ReetuColors.textMuted) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = ReetuColors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    singleLine = true,
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = ReetuColors.surface1,
                        unfocusedContainerColor = ReetuColors.surface1,
                        focusedBorderColor = ReetuColors.accent,
                        unfocusedBorderColor = ReetuColors.hairline,
                        cursorColor = ReetuColors.accent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MemoryFilter.entries.forEach { filter ->
                        QuickChip(
                            label = filter.label,
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    horizontal = ReetuSpacing.screenMarginList,
                    vertical = ReetuSpacing.xs,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (filtered.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Outlined.Psychology,
                            title = if (state.memories.isEmpty()) {
                                "No saved memories yet"
                            } else {
                                "No matching memories"
                            },
                            message = if (state.memories.isEmpty()) {
                                "Say 'yaad rakho…' or add a fact here."
                            } else {
                                "Try another filter or search keyword."
                            },
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        MemoryCard(
                            item = item,
                            onEdit = { editTarget = item },
                            onDelete = { deleteTarget = item },
                        )
                    }
                }

                item {
                    Spacer(Modifier.height(ReetuSpacing.sm))
                    Text(
                        text = "Stored on this device only. Memory is editable and deletable anytime.",
                        style = type.bodySmall,
                        color = ReetuColors.textMuted,
                        modifier = Modifier.padding(horizontal = ReetuSpacing.xxs, vertical = ReetuSpacing.xs),
                    )
                    Spacer(Modifier.height(ReetuSpacing.lg))
                }
            }
        }
    }

    if (showAddDialog) {
        MemoryEditorDialog(
            title = "Add memory",
            initialFact = "",
            initialCategory = "about_you",
            onDismiss = { showAddDialog = false },
            onSave = { fact, category ->
                val clean = fact.trim()
                val docId = MemoryEngine.stableDocId(clean)
                if (state.memories.any { it.docId == docId }) {
                    banner = "Already remembered."
                } else {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            app.memoryRepository.saveFact(fact = clean, category = category, source = "manual")
                        }
                        settingsViewModel.load()
                        banner = "Memory saved on this device."
                    }
                }
                showAddDialog = false
            },
        )
    }

    editTarget?.let { item ->
        MemoryEditorDialog(
            title = "Edit memory",
            initialFact = item.fact,
            initialCategory = normalizeCategoryKey(item.category),
            onDismiss = { editTarget = null },
            onSave = { fact, category ->
                val clean = fact.trim()
                scope.launch {
                    withContext(Dispatchers.IO) {
                        app.memoryRepository.delete(item.id)
                        app.memoryRepository.saveFact(fact = clean, category = category, source = "manual")
                    }
                    settingsViewModel.load()
                    banner = "Memory updated."
                }
                editTarget = null
            },
        )
    }

    deleteTarget?.let { item ->
        ConfirmSheet(
            title = "Delete memory?",
            detail = item.fact,
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                settingsViewModel.deleteMemory(item.id)
            },
        )
    }

    if (confirmClearAll) {
        ConfirmSheet(
            title = "Clear all memories?",
            detail = "All ${state.memories.size} saved facts on this device will be deleted permanently.",
            confirmLabel = "Clear all",
            destructive = true,
            onDismiss = { confirmClearAll = false },
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) { app.memoryRepository.clearAll() }
                    settingsViewModel.load()
                    banner = "All memories cleared."
                }
            },
        )
    }
}

@Composable
private fun MemoryCard(
    item: MemoryItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val categoryLabel = categoryDisplayLabel(item.category)
    val sourceLabel = when (item.source.lowercase()) {
        "ai", "auto" -> "said in chat"
        "manual" -> "added by you"
        "import" -> "imported"
        else -> "saved locally"
    }
    val cleanFact = remember(item.fact) {
        item.fact
            .replace(Regex("""\[\[?\s*REET[\s_]*MEMORY\b[^\]]*\]\]?""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    Surface(
        shape = RoundedCornerShape(ReetuRadius.md),
        color = ReetuColors.surface1,
        border = BorderStroke(1.dp, ReetuColors.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ReetuRadius.md))
            .clickable(onClick = onEdit),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = ReetuSpacing.md, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = cleanFact,
                    style = type.body,
                    color = ReetuColors.textPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "$categoryLabel · $sourceLabel · ${TimeUtils.shortDate(item.updatedAt)}",
                    style = type.meta,
                    color = ReetuColors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Edit memory",
                    tint = ReetuColors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "Delete memory",
                    tint = ReetuColors.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun MemoryEditorDialog(
    title: String,
    initialFact: String,
    initialCategory: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    val type = LocalReetuTypography.current
    var fact by remember { mutableStateOf(initialFact) }
    var category by remember { mutableStateOf(initialCategory) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ReetuColors.surface1,
        titleContentColor = ReetuColors.textPrimary,
        title = { Text(title, style = type.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fact,
                    onValueChange = { fact = it },
                    label = { Text("Fact to remember") },
                    placeholder = { Text("e.g. Office starts at 10 AM") },
                    minLines = 2,
                    maxLines = 4,
                    textStyle = type.body.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = ReetuColors.surface2,
                        unfocusedContainerColor = ReetuColors.surface2,
                        focusedBorderColor = ReetuColors.accent,
                        unfocusedBorderColor = ReetuColors.hairline,
                        focusedTextColor = ReetuColors.textPrimary,
                        unfocusedTextColor = ReetuColors.textPrimary,
                        focusedLabelColor = ReetuColors.accent,
                        unfocusedLabelColor = ReetuColors.textSecondary,
                        cursorColor = ReetuColors.accent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    memoryCategories.forEach { (key, label) ->
                        QuickChip(
                            label = label,
                            selected = category == key,
                            onClick = { category = key },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (fact.isNotBlank()) onSave(fact.trim(), category)
                },
                enabled = fact.isNotBlank(),
            ) { Text("Save", color = ReetuColors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = ReetuColors.textSecondary) }
        },
    )
}

private fun normalizeCategoryKey(raw: String): String = when (raw.lowercase()) {
    "about_you", "preference", "routine", "general" -> raw.lowercase()
    else -> "general"
}

private fun categoryDisplayLabel(raw: String): String = when (raw.lowercase()) {
    "about_you" -> "About you"
    "preference" -> "Preferences"
    "routine" -> "Routines"
    else -> "General"
}
