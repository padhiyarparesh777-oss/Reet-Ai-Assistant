package com.reet.assistant.ui

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.reet.assistant.plugins.AppPreviewSpec
import com.reet.assistant.plugins.WorkspacePathHelper
import com.reet.assistant.plugins.WorkspaceTerminalPlugin
import java.io.File

@Composable
internal fun TerminalWorkspaceTab(
    state: ReetUiState,
    onRunCommand: (String) -> Unit,
    onClearTerminal: () -> Unit,
    onSelectWorkspace: (String) -> Unit,
    onReadFile: (String) -> String,
    onSaveFile: (String, String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onPreviewApp: () -> Unit,
    onPushWorkspaceToGitHub: (String) -> Unit,
    onAskAiPrompt: (String) -> Unit,
) {
    var commandInput by remember { mutableStateOf("") }
    var showNewWorkspaceDialog by remember { mutableStateOf(false) }
    var showPushGitHubDialog by remember { mutableStateOf(false) }
    var inspectedFile by remember { mutableStateOf<Pair<String, String>?>(null) }
    val consoleScroll = rememberLazyListState()

    LaunchedEffect(state.terminalLogs.size) {
        if (state.terminalLogs.isNotEmpty()) {
            consoleScroll.animateScrollToItem(state.terminalLogs.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Workspace & Action Bar
        LiquidGlassSurface(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = Color(0xFF10A37F),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Workspace • ${state.activeWorkspaceName}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    WaterDropButton(
                        onClick = onPreviewApp,
                        accent = true,
                        accentColor = Color(0xFF10A37F),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Text("Run App", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    WaterDropButton(
                        onClick = { showPushGitHubDialog = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.CloudUpload, null, modifier = Modifier.size(14.dp))
                            Text("GitHub", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Workspaces selector row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (ws in state.workspaceList) {
                        val active = ws == state.activeWorkspaceName
                        WaterDropButton(
                            onClick = { onSelectWorkspace(ws) },
                            accent = active,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = ws,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    WaterDropButton(
                        onClick = { showNewWorkspaceDialog = true },
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("New App", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // Workspace Files Strip
        if (state.workspaceFiles.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = "Files (${state.workspaceFiles.size})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (fileInfo in state.workspaceFiles.take(20)) {
                        LiquidGlassSurface(
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.clickable {
                                if (!fileInfo.isDirectory) {
                                    inspectedFile = fileInfo.relativePath to onReadFile(fileInfo.relativePath)
                                }
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = if (fileInfo.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = if (fileInfo.relativePath.endsWith(".html")) Color(0xFF10A37F) else Color(0xFF38BDF8),
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = fileInfo.relativePath,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Live Terminal Console
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF070A0F))
                .padding(10.dp),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "SHELL • /workspaces/${state.activeWorkspaceName}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF10B981),
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Ask Squad to Build App",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF38BDF8),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF38BDF8).copy(alpha = 0.14f))
                                .clickable {
                                    onAskAiPrompt("Apas main discuss karke '${state.activeWorkspaceName}' workspace mein mere liye ek premium web app banao aur preview run karo")
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                        if (state.terminalLogs.isNotEmpty()) {
                            Text(
                                text = "Clear",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF9CA3AF),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onClearTerminal() }
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    state = consoleScroll,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.terminalLogs.isEmpty()) {
                        item {
                            Text(
                                text = "Reet Terminal Ready.\nType 'help', 'files', 'ls -la', 'preview', or 'shizuku id'.\nReet, Friday & Jarvis ke commands aur files bhi yahin live dikhenge.",
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = Color(0xFF9CA3AF),
                                    lineHeight = 18.sp,
                                ),
                            )
                        }
                    }
                    items(state.terminalLogs, key = { it.id }) { log ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "[${log.formattedTime()} • ${log.actor}] \$ ${log.command}",
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF38BDF8),
                                ),
                            )
                            if (log.output.isNotBlank()) {
                                Text(
                                    text = log.output,
                                    style = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = if (log.exitCode == 0) Color(0xFFE5E7EB) else Color(0xFFFCA5A5),
                                        lineHeight = 16.sp,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick command bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for ((label, cmd) in listOf(
                "ls -la" to "ls -la",
                "files" to "files",
                "pwd" to "pwd",
                "preview" to "preview",
                "shizuku id" to "shizuku id",
                "help" to "help",
            )) {
                WaterDropButton(
                    onClick = { onRunCommand(cmd) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(label, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                }
            }
        }

        // Shell Command Input
        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF10B981),
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (commandInput.isEmpty()) {
                        Text(
                            text = "Run command (ls, cat index.html, shizuku ...)",
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = commandInput,
                        onValueChange = { commandInput = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onBackground,
                        ),
                        cursorBrush = SolidColor(Color(0xFF10B981)),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                WaterDropButton(
                    onClick = {
                        val c = commandInput.trim()
                        if (c.isNotEmpty()) {
                            commandInput = ""
                            onRunCommand(c)
                        }
                    },
                    enabled = commandInput.isNotBlank(),
                    accent = commandInput.isNotBlank(),
                    accentColor = Color(0xFF10A37F),
                    contentPadding = PaddingValues(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Send,
                        contentDescription = "Run",
                        tint = if (commandInput.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }

    if (showNewWorkspaceDialog) {
        var nameInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewWorkspaceDialog = false },
            title = { Text("Create / Switch App Workspace") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Project name (e.g. todo-app)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (nameInput.isNotBlank()) {
                            onSelectWorkspace(nameInput)
                            showNewWorkspaceDialog = false
                        }
                    },
                ) {
                    Text("Open Workspace")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewWorkspaceDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showPushGitHubDialog) {
        var repoInput by remember(state.githubDefaultRepo) { mutableStateOf(state.githubDefaultRepo) }
        AlertDialog(
            onDismissRequest = { showPushGitHubDialog = false },
            title = { Text("Push Workspace to GitHub") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (state.githubToken.isBlank()) {
                            "Note: Pehle Settings -> MCP & GitHub Tools mein (ya Chat mein) GitHub token (ghp_...) add karein."
                        } else {
                            "Workspace '${state.activeWorkspaceName}' ki sabhi files GitHub par commit ho jayengi."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it },
                        label = { Text("Repository (owner/repo)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onPushWorkspaceToGitHub(repoInput)
                        showPushGitHubDialog = false
                    },
                ) {
                    Text("Push Files")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPushGitHubDialog = false }) { Text("Cancel") }
            },
        )
    }

    inspectedFile?.let { (relPath, rawPreview) ->
        val rawBody = remember(rawPreview) {
            rawPreview.lines().drop(1).joinToString("\n") { line ->
                val colon = line.indexOf(": ")
                if (colon > 0 && line.substring(0, colon).all { it.isDigit() }) line.substring(colon + 2) else line
            }
        }
        var editedText by remember(relPath) { mutableStateOf(rawBody) }
        AlertDialog(
            onDismissRequest = { inspectedFile = null },
            title = { Text(relPath, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editedText,
                        onValueChange = { editedText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 340.dp),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveFile(relPath, editedText)
                        inspectedFile = null
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            onDeleteFile(relPath)
                            inspectedFile = null
                        },
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { inspectedFile = null }) { Text("Close") }
                }
            },
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun InAppWebAppPreviewDialog(
    spec: AppPreviewSpec,
    onClose: () -> Unit,
    onAskSquadEdit: (String) -> Unit,
) {
    val context = LocalContext.current
    val targetFile = remember(spec) {
        val wsDir = WorkspaceTerminalPlugin.getWorkspaceDir(context, spec.workspace)
        runCatching { WorkspacePathHelper.resolveSafePath(wsDir, spec.entryFile) }
            .getOrElse { File(wsDir, "index.html") }
    }
    var reloadKey by remember { mutableStateOf(0) }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BackHandler(onBack = onClose)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF06070A)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF10131A))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Code, null, tint = Color(0xFF10A37F), modifier = Modifier.size(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = spec.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${spec.workspace}/${spec.entryFile}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF9CA3AF),
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { reloadKey++ }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reload", tint = Color(0xFF38BDF8))
                }
                TextButton(
                    onClick = {
                        onAskSquadEdit("Workspace '${spec.workspace}' ka '${spec.entryFile}' app aur better aur interactive bana do")
                        onClose()
                    },
                ) {
                    Text("Edit AI", color = Color(0xFF10A37F), fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            if (!targetFile.exists()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("App file not found: ${targetFile.name}", color = Color.White)
                }
            } else {
                val allowedRootUri = remember(spec.workspace) {
                    WorkspaceTerminalPlugin.getWorkspaceDir(context, spec.workspace).canonicalFile.toURI().toString()
                }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            settings.allowContentAccess = false
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val uri = request?.url?.toString().orEmpty()
                                    // Keep local app links inside WebView while blocking unexpected external redirects cleanly
                                    return !(uri.startsWith(allowedRootUri) || uri.startsWith("data:") || uri.startsWith("about:"))
                                }
                            }
                            loadUrl(targetFile.toURI().toString())
                        }
                    },
                    update = { webView ->
                        if (reloadKey > 0) {
                            val reloadToken = reloadKey
                            if (webView.tag != reloadToken) {
                                webView.tag = reloadToken
                                webView.loadUrl(targetFile.toURI().toString())
                            }
                        }
                    },
                )
            }
        }
    }
}
