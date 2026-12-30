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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

/** Categories offered by the editor in addition to any categories already saved on device. */
private val standardMemoryCategories = listOf("about", "people", "preference", "routine", "general")

@Composable
fun MemoryScreen(
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val type = LocalReetuTypography.current

    val state by settingsViewModel.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    // "" means "All"; otherwise the exact normalized category key from saved facts.
    var activeCategory by rememberSaveable { mutableStateOf("") }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var editTargetId by rememberSaveable { mutableStateOf(-1L) }
    var deleteTargetId by rememberSaveable { mutableStateOf(-1L) }
    var confirmClearAll by rememberSaveable { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        settingsViewModel.load()
    }

    // Surface ViewModel messages from add/update/delete/clear in the local banner.
    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        banner = msg
        settingsViewModel.dismissMessage()
    }

    val categoryKeys = remember(state.memories) {
        state.memories
            .map { normalizeMemoryCategory(it.category) }
            .distinct()
            .sortedWith(compareBy({ categorySortRank(it) }, { categoryDisplayLabel(it) }))
    }

    LaunchedEffect(categoryKeys, activeCategory) {
        if (activeCategory.isNotBlank() && activeCategory !in categoryKeys) {
            activeCategory = ""
        }
    }

    val editorCategories = remember(categoryKeys, editTargetId) {
        (standardMemoryCategories + categoryKeys).distinct()
    }

    val filtered = remember(state.memories, query, activeCategory) {
        val cleanQuery = query.trim()
        state.memories.filter { item ->
            val normalizedCategory = normalizeMemoryCategory(item.category)
            val matchesFilter = activeCategory.isBlank() || normalizedCategory == activeCategory
            val matchesQuery = cleanQuery.isBlank() ||
                item.fact.contains(cleanQuery, ignoreCase = true) ||
                item.keywords.contains(cleanQuery, ignoreCase = true) ||
                categoryDisplayLabel(normalizedCategory).contains(cleanQuery, ignoreCase = true)
            matchesFilter && matchesQuery
        }.take(500)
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
                    QuickChip(
                        label = "All",
                        selected = activeCategory.isBlank(),
                        onClick = { activeCategory = "" },
                    )
                    categoryKeys.forEach { key ->
                        QuickChip(
                            label = categoryDisplayLabel(key),
                            selected = activeCategory == key,
                            onClick = { activeCategory = key },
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
                            onEdit = { editTargetId = item.id },
                            onDelete = { deleteTargetId = item.id },
                        )
                    }
                }

                item {
                    Spacer(Modifier.height(ReetuSpacing.sm))
                    Text(
                        text = "Stored locally on this device. Cloud memory sync is off by default and only uses a Firebase project you configure. Memories are editable and deletable anytime.",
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
            initialCategory = "general",
            categories = editorCategories,
            onDismiss = { showAddDialog = false },
            onSave = { fact, category ->
                val clean = fact.trim().take(400)
                val docId = MemoryEngine.stableDocId(clean)
                val duplicate = state.memories.any { it.docId == docId }
                if (duplicate || clean.isEmpty()) {
                    false
                } else {
                    settingsViewModel.addMemory(clean, category)
                    showAddDialog = false
                    true
                }
            },
        )
    }

    val editTarget = state.memories.firstOrNull { it.id == editTargetId }
    if (editTarget != null) {
        MemoryEditorDialog(
            title = "Edit memory",
            initialFact = editTarget.fact,
            initialCategory = normalizeMemoryCategory(editTarget.category),
            categories = editorCategories,
            onDismiss = { editTargetId = -1L },
            onSave = { fact, category ->
                val clean = fact.trim().take(400)
                val newDocId = MemoryEngine.stableDocId(clean)
                val duplicate = state.memories.any { it.docId == newDocId && it.id != editTarget.id }
                if (duplicate || clean.isEmpty()) {
                    false
                } else {
                    settingsViewModel.updateMemory(editTarget.id, clean, category)
                    editTargetId = -1L
                    true
                }
            },
        )
    }

    val deleteTarget = state.memories.firstOrNull { it.id == deleteTargetId }
    if (deleteTarget != null) {
        ConfirmSheet(
            title = "Delete memory?",
            detail = deleteTarget.fact,
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { deleteTargetId = -1L },
            onConfirm = {
                settingsViewModel.deleteMemory(deleteTarget.id)
                deleteTargetId = -1L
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
                settingsViewModel.clearAllMemories()
                confirmClearAll = false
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
    categories: List<String>,
    onDismiss: () -> Unit,
    /** Returns true when accepted (dialog closes), false when the edit is rejected as a duplicate. */
    onSave: (String, String) -> Boolean,
) {
    val type = LocalReetuTypography.current
    var fact by rememberSaveable(initialFact, initialCategory) { mutableStateOf(initialFact) }
    var category by rememberSaveable(initialFact, initialCategory) { mutableStateOf(initialCategory) }
    var duplicateError by remember(initialFact, initialCategory) { mutableStateOf(false) }

    val allCategories = remember(categories, initialCategory) {
        (categories + normalizeMemoryCategory(initialCategory)).distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ReetuColors.surface1,
        titleContentColor = ReetuColors.textPrimary,
        title = { Text(title, style = type.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fact,
                    onValueChange = {
                        fact = it
                        duplicateError = false
                    },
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
                    allCategories.forEach { key ->
                        QuickChip(
                            label = categoryDisplayLabel(key),
                            selected = normalizeMemoryCategory(category) == normalizeMemoryCategory(key),
                            onClick = {
                                category = key
                                duplicateError = false
                            },
                        )
                    }
                }
                if (duplicateError) {
                    Text(
                        text = "That fact is already saved. Edit the existing memory instead.",
                        style = type.meta,
                        color = ReetuColors.danger,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val clean = fact.trim()
                    if (clean.isNotBlank()) {
                        val accepted = onSave(clean, normalizeMemoryCategory(category))
                        if (!accepted) duplicateError = true
                    }
                },
                enabled = fact.isNotBlank(),
            ) { Text("Save", color = ReetuColors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = ReetuColors.textSecondary) }
        },
    )
}

private fun normalizeMemoryCategory(raw: String): String =
    raw.trim().lowercase().ifBlank { "general" }

private fun categoryDisplayLabel(raw: String): String = when (val key = normalizeMemoryCategory(raw)) {
    "about" -> "About you"
    "about_you" -> "About you (legacy)"
    "people" -> "People"
    "preference" -> "Preferences"
    "routine" -> "Routines"
    "reet" -> "Reet"
    "relationship" -> "Relationship"
    "general" -> "General"
    else -> key.replace('_', ' ').replace('-', ' ').replaceFirstChar { it.uppercase() }
}

private fun categorySortRank(key: String): Int = when (normalizeMemoryCategory(key)) {
    "about", "about_you" -> 0
    "people" -> 1
    "preference" -> 2
    "routine" -> 3
    "reet" -> 4
    "relationship" -> 5
    "general" -> 99
    else -> 50
}
