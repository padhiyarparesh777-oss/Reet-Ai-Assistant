package com.reet.reetu2.ui.projects

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.core.Conversation
import com.reet.reetu2.core.Project
import com.reet.reetu2.core.ProjectFile
import com.reet.reetu2.ui.components.BannerBar
import com.reet.reetu2.ui.components.ConfirmDialog
import com.reet.reetu2.ui.components.EmptyState
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SimpleTopBar
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.util.TimeUtils
import com.reet.reetu2.vm.ProjectSummary
import com.reet.reetu2.vm.ProjectsViewModel

@Composable
fun ProjectsScreen(
    viewModel: ProjectsViewModel,
    onBack: () -> Unit,
    onNewProjectChat: (Long) -> Unit,
    onOpenChat: (Long) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Project?>(null) }
    var deleteProjectTarget by remember { mutableStateOf<Project?>(null) }
    var deleteFileTarget by remember { mutableStateOf<ProjectFile?>(null) }

    val selected = state.selectedProject
    BackHandler(enabled = selected != null) { viewModel.closeProject() }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        val projectId = selected?.id ?: return@rememberLauncherForActivityResult
        if (uri != null) viewModel.addProjectFile(projectId, uri)
    }

    if (creating) {
        ProjectEditorDialog(
            title = "New project",
            initialName = "",
            initialInstructions = "",
            confirmLabel = "Create",
            onDismiss = { creating = false },
            onConfirm = { name, instructions ->
                viewModel.createProject(name, instructions)
                creating = false
            },
        )
    }

    editing?.let { project ->
        ProjectEditorDialog(
            title = "Edit project",
            initialName = project.name,
            initialInstructions = project.instructions,
            confirmLabel = "Save",
            onDismiss = { editing = null },
            onConfirm = { name, instructions ->
                viewModel.updateProject(project.id, name, instructions)
                editing = null
            },
        )
    }

    deleteProjectTarget?.let { project ->
        ConfirmDialog(
            title = "Delete project?",
            message = "\"${project.name}\" and its project files will be removed. Existing chats remain in your history.",
            onDismiss = { deleteProjectTarget = null },
            onConfirm = { viewModel.deleteProject(project) },
        )
    }

    deleteFileTarget?.let { file ->
        ConfirmDialog(
            title = "Remove project file?",
            message = "\"${file.name}\" will be removed from this project's context.",
            confirmLabel = "Remove",
            onDismiss = { deleteFileTarget = null },
            onConfirm = { viewModel.deleteProjectFile(file) },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (selected == null) {
            SimpleTopBar(
                title = "Projects",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { creating = true }) {
                        Icon(Icons.Outlined.Add, contentDescription = "Create project")
                    }
                },
            )

            state.message?.let { msg ->
                BannerBar(
                    message = msg,
                    onDismiss = viewModel::dismissMessage,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                )
            }

            if (state.projects.isEmpty() && state.loaded) {
                EmptyState(
                    title = "No projects yet",
                    message = "Group related chats, custom instructions, and reference documents into focused workspaces.",
                    icon = Icons.Outlined.Folder,
                    action = {
                        Button(onClick = { creating = true }, shape = RoundedCornerShape(14.dp)) {
                            Text("Create your first project")
                        }
                    },
                    modifier = Modifier.padding(top = 36.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.projects, key = { it.project.id }) { summary ->
                        ProjectCard(
                            summary = summary,
                            onClick = { viewModel.openProject(summary.project.id) },
                            onEdit = { editing = summary.project },
                            onDelete = { deleteProjectTarget = summary.project },
                        )
                    }
                }
            }
        } else {
            SimpleTopBar(
                title = selected.name,
                onBack = { viewModel.closeProject() },
                actions = {
                    IconButton(onClick = { editing = selected }) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit project")
                    }
                    IconButton(onClick = { deleteProjectTarget = selected }) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = "Delete project",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                },
            )

            state.message?.let { msg ->
                BannerBar(
                    message = msg,
                    onDismiss = viewModel::dismissMessage,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onNewProjectChat(selected.id) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.AddComment, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New chat")
                        }
                        OutlinedButton(
                            onClick = {
                                filePicker.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "text/*",
                                        "application/json",
                                        "application/msword",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    ),
                                )
                            },
                            enabled = !state.busy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.UploadFile, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.busy) "Adding…" else "Add file")
                        }
                    }
                }

                item {
                    SectionHeader("Project instructions")
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editing = selected },
                    ) {
                        Text(
                            text = selected.instructions.ifBlank {
                                "Tap to add standing instructions applied to every chat in this project."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selected.instructions.isBlank()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }

                item {
                    SectionHeader("Project files (${state.files.size})")
                }
                if (state.files.isEmpty()) {
                    item {
                        Text(
                            "No reference files yet. Add PDF, DOCX, XLSX, CSV, or text files to share across chats in this project.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    items(state.files, key = { it.id }) { file ->
                        ProjectFileRow(
                            file = file,
                            onDelete = { deleteFileTarget = file },
                        )
                    }
                }

                item {
                    SectionHeader("Chats (${state.conversations.size})")
                }
                if (state.conversations.isEmpty()) {
                    item {
                        Text(
                            "No chats in this project yet. Tap New chat above to start one.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    items(state.conversations, key = { it.id }) { conversation ->
                        ProjectConversationRow(
                            conversation = conversation,
                            onClick = { onOpenChat(conversation.id) },
                        )
                    }
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun ProjectCard(
    summary: ProjectSummary,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val project = summary.project
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    project.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (project.instructions.isNotBlank()) {
                    Text(
                        project.instructions,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusPill("${summary.chatCount} chat${if (summary.chatCount == 1) "" else "s"}")
                    StatusPill("${summary.fileCount} file${if (summary.fileCount == 1) "" else "s"}")
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Outlined.Edit, contentDescription = "Edit project", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Delete project",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ProjectFileRow(
    file: ProjectFile,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append(TimeUtils.humanSize(file.sizeBytes))
                        if (file.extractedText.isNotBlank()) append(" · text indexed")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Remove file",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun ProjectConversationRow(
    conversation: Conversation,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.ChatBubbleOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    conversation.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    TimeUtils.dateTime(conversation.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ProjectEditorDialog(
    title: String,
    initialName: String,
    initialInstructions: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var instructions by remember { mutableStateOf(initialInstructions) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    label = { Text("Project name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Project instructions (optional)") },
                    placeholder = { Text("Shared context, tone, constraints…") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.isBlank()) {
                        error = "Project name cannot be empty."
                    } else {
                        onConfirm(name, instructions)
                    }
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
