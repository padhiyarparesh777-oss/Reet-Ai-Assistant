package com.reet.assistant.plugins

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class TerminalLogEntry(
    val id: Long,
    val workspace: String,
    val actor: String,
    val command: String,
    val output: String,
    val exitCode: Int,
    val timestampMs: Long = System.currentTimeMillis(),
) {
    fun formattedTime(): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(timestampMs))
}

data class WorkspaceFileInfo(
    val relativePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
)

data class AppPreviewSpec(
    val workspace: String,
    val entryFile: String,
    val title: String,
)

data class ParsedAppPreviewMessage(
    val textWithoutTags: String,
    val preview: AppPreviewSpec? = null,
)

object AppPreviewTagParser {
    private val TAG_REGEX = Regex("""\[\[APP_PREVIEW:([^|\]]*)\|([^|\]]*)\|([^\]]*)\]\]""")

    fun formatTag(workspace: String, entryFile: String = "index.html", title: String = "Built Web App"): String {
        val w = sanitizeWorkspaceName(workspace)
        val e = entryFile.replace("|", "").replace("]", "").trim().ifBlank { "index.html" }
        val t = title.replace("|", " ").replace("]", "").trim().ifBlank { "Built Web App" }
        return "[[APP_PREVIEW:$w|$e|$t]]"
    }

    fun sanitizeWorkspaceName(raw: String): String =
        raw.trim()
            .replace(Regex("""[^a-zA-Z0-9._-]"""), "-")
            .trim('-', '.')
            .ifBlank { "default" }
            .take(40)

    fun parse(content: String): ParsedAppPreviewMessage {
        val match = TAG_REGEX.find(content) ?: return ParsedAppPreviewMessage(content, null)
        val workspace = sanitizeWorkspaceName(match.groupValues[1])
        val entryFile = match.groupValues[2].trim().ifBlank { "index.html" }
        val title = match.groupValues[3].trim().ifBlank { "Built Web App" }
        val cleaned = content.removeRange(match.range)
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        return ParsedAppPreviewMessage(
            textWithoutTags = cleaned,
            preview = AppPreviewSpec(workspace, entryFile, title),
        )
    }
}

object WorkspacePathHelper {
    fun resolveSafePath(workspaceDir: File, relativePath: String): File {
        val cleanRel = relativePath.trim().trimStart('/')
        if (cleanRel.isEmpty() || cleanRel == ".") return workspaceDir
        val canonicalRoot = workspaceDir.canonicalFile
        val target = File(canonicalRoot, cleanRel).canonicalFile
        val rootPrefix = canonicalRoot.path.trimEnd(File.separatorChar) + File.separatorChar
        if (target.path != canonicalRoot.path && !target.path.startsWith(rootPrefix)) {
            throw SecurityException("Path '$relativePath' escapes workspace '${workspaceDir.name}'.")
        }
        return target
    }
}

object TerminalBus {
    private val seq = AtomicLong(1L)
    private val _logs = MutableStateFlow<List<TerminalLogEntry>>(emptyList())
    val logs: StateFlow<List<TerminalLogEntry>> = _logs.asStateFlow()

    private val _activeWorkspace = MutableStateFlow("default")
    val activeWorkspace: StateFlow<String> = _activeWorkspace.asStateFlow()

    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    private val _previewRequest = MutableStateFlow<AppPreviewSpec?>(null)
    val previewRequest: StateFlow<AppPreviewSpec?> = _previewRequest.asStateFlow()

    internal fun setActiveWorkspace(name: String) {
        _activeWorkspace.value = AppPreviewTagParser.sanitizeWorkspaceName(name)
        _revision.value++
    }

    internal fun notifyWorkspaceChanged() {
        _revision.value++
    }

    internal fun requestPreview(spec: AppPreviewSpec?) {
        _previewRequest.value = spec
    }

    internal fun appendLog(
        workspace: String,
        actor: String,
        command: String,
        output: String,
        exitCode: Int = 0,
    ) {
        val entry = TerminalLogEntry(
            id = seq.getAndIncrement(),
            workspace = workspace,
            actor = actor,
            command = command,
            output = output.trimEnd(),
            exitCode = exitCode,
        )
        _logs.value = (_logs.value + entry).takeLast(120)
        _revision.value++
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }
}

object WorkspaceTerminalPlugin {
    private const val MAX_OUTPUT_CHARS = 6_000
    private const val SHELL_TIMEOUT_SECONDS = 15L

    fun getWorkspacesRoot(context: Context): File {
        val root = File(context.filesDir, "workspaces")
        if (!root.exists()) root.mkdirs()
        return root
    }

    fun getWorkspaceDir(context: Context, workspaceName: String = TerminalBus.activeWorkspace.value): File {
        val safeName = AppPreviewTagParser.sanitizeWorkspaceName(workspaceName)
        val dir = File(getWorkspacesRoot(context), safeName)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun seedStarterWorkspaceIfEmpty(context: Context) {
        val defaultDir = getWorkspaceDir(context, "default")
        val indexFile = File(defaultDir, "index.html")
        if (defaultDir.listFiles().isNullOrEmpty() && !indexFile.exists()) {
            indexFile.writeText(
                """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width,initial-scale=1" />
                  <title>Reet Workspace App</title>
                  <style>
                    body { margin:0; font-family:system-ui,sans-serif; background:#090b10; color:#f3f4f6; display:grid; place-items:center; min-height:100vh; }
                    .card { background:#111622; border:1px solid #263147; border-radius:20px; padding:24px; max-width:340px; text-align:center; box-shadow:0 18px 40px rgba(0,0,0,.5); }
                    h1 { margin:0 0 8px; font-size:20px; color:#38bdf8; }
                    p { margin:0 0 16px; color:#9ca3af; font-size:14px; line-height:1.45; }
                    button { background:#10a37f; color:#fff; border:0; border-radius:999px; padding:10px 18px; font-weight:700; cursor:pointer; }
                  </style>
                </head>
                <body>
                  <div class="card">
                    <h1>Reet Studio Ready</h1>
                    <p>Reet, Friday ya Jarvis ko bolkar yahan koi bhi app, game, calculator ya dashboard banwa sakte ho.</p>
                    <button onclick="document.getElementById('msg').textContent='Workspace active at ' + new Date().toLocaleTimeString()">Tap to Test</button>
                    <p id="msg" style="margin-top:14px;color:#10b981;"></p>
                  </div>
                </body>
                </html>
                """.trimIndent()
            )
            TerminalBus.notifyWorkspaceChanged()
        }
    }

    fun listWorkspaces(context: Context): List<String> {
        val root = getWorkspacesRoot(context)
        val dirs = root.listFiles()?.filter { it.isDirectory }?.map { it.name }?.sorted().orEmpty()
        return if (dirs.isEmpty()) listOf("default") else dirs
    }

    fun selectOrCreateWorkspace(context: Context, name: String): String {
        val clean = AppPreviewTagParser.sanitizeWorkspaceName(name)
        val dir = getWorkspaceDir(context, clean)
        TerminalBus.setActiveWorkspace(clean)
        return "Active workspace: ${dir.name} (${listFiles(context, clean).size} items)"
    }

    fun listFiles(
        context: Context,
        workspaceName: String = TerminalBus.activeWorkspace.value,
        subDir: String = "",
    ): List<WorkspaceFileInfo> {
        val wsDir = getWorkspaceDir(context, workspaceName)
        val targetDir = WorkspacePathHelper.resolveSafePath(wsDir, subDir)
        if (!targetDir.exists() || !targetDir.isDirectory) return emptyList()

        val rootPath = wsDir.canonicalPath.trimEnd(File.separatorChar) + File.separatorChar
        val out = mutableListOf<WorkspaceFileInfo>()
        targetDir.walkTopDown()
            .maxDepth(4)
            .filter { it.canonicalFile != wsDir.canonicalFile }
            .take(120)
            .forEach { f ->
                val rel = f.canonicalPath.removePrefix(rootPath)
                if (rel.isNotBlank() && !rel.startsWith(".")) {
                    out.add(
                        WorkspaceFileInfo(
                            relativePath = rel,
                            isDirectory = f.isDirectory,
                            sizeBytes = if (f.isFile) f.length() else 0L,
                        )
                    )
                }
            }
        return out.sortedWith(compareBy<WorkspaceFileInfo> { !it.isDirectory }.thenBy { it.relativePath })
    }

    fun readFile(
        context: Context,
        relativePath: String,
        workspaceName: String = TerminalBus.activeWorkspace.value,
        startLine: Int = 1,
        endLine: Int = 200,
    ): String {
        val wsDir = getWorkspaceDir(context, workspaceName)
        val file = WorkspacePathHelper.resolveSafePath(wsDir, relativePath)
        if (!file.exists() || !file.isFile) {
            return "File not found: $relativePath (in workspace '${wsDir.name}')"
        }
        val lines = file.readLines(Charsets.UTF_8)
        if (lines.isEmpty()) return "(Empty file: $relativePath)"
        val safeStart = startLine.coerceIn(1, lines.size)
        val safeEnd = endLine.coerceIn(safeStart, (safeStart + 240).coerceAtMost(lines.size))
        return buildString {
            appendLine("File: ${wsDir.name}/$relativePath (lines $safeStart-$safeEnd of ${lines.size})")
            for (idx in (safeStart - 1) until safeEnd) {
                appendLine("${idx + 1}: ${lines[idx]}")
            }
        }.take(MAX_OUTPUT_CHARS)
    }

    fun writeFile(
        context: Context,
        relativePath: String,
        content: String,
        workspaceName: String = TerminalBus.activeWorkspace.value,
        actor: String = "Agent",
    ): String {
        val wsDir = getWorkspaceDir(context, workspaceName)
        val file = WorkspacePathHelper.resolveSafePath(wsDir, relativePath)
        file.parentFile?.mkdirs()
        file.writeText(content, Charsets.UTF_8)
        TerminalBus.appendLog(
            workspace = wsDir.name,
            actor = actor,
            command = "write $relativePath (${content.length} chars)",
            output = "Saved ${wsDir.name}/$relativePath",
            exitCode = 0,
        )
        return "Saved ${wsDir.name}/$relativePath (${content.toByteArray(Charsets.UTF_8).size} bytes)."
    }

    fun editFile(
        context: Context,
        relativePath: String,
        target: String,
        replacement: String,
        workspaceName: String = TerminalBus.activeWorkspace.value,
        actor: String = "Agent",
    ): String {
        val wsDir = getWorkspaceDir(context, workspaceName)
        val file = WorkspacePathHelper.resolveSafePath(wsDir, relativePath)
        if (!file.exists() || !file.isFile) {
            return "File not found: $relativePath"
        }
        val original = file.readText(Charsets.UTF_8)
        if (target.isEmpty() || target !in original) {
            return "Target snippet not found inside $relativePath. Read the file first."
        }
        val updated = original.replaceFirst(target, replacement)
        file.writeText(updated, Charsets.UTF_8)
        TerminalBus.appendLog(
            workspace = wsDir.name,
            actor = actor,
            command = "edit $relativePath",
            output = "Updated $relativePath",
            exitCode = 0,
        )
        return "Updated ${wsDir.name}/$relativePath cleanly."
    }

    fun deleteFile(
        context: Context,
        relativePath: String,
        workspaceName: String = TerminalBus.activeWorkspace.value,
        actor: String = "Agent",
    ): String {
        val wsDir = getWorkspaceDir(context, workspaceName)
        val file = WorkspacePathHelper.resolveSafePath(wsDir, relativePath)
        if (file.canonicalFile == wsDir.canonicalFile) {
            return "Cannot delete workspace root itself."
        }
        if (!file.exists()) return "Not found: $relativePath"
        val deleted = if (file.isDirectory) file.deleteRecursively() else file.delete()
        if (deleted) {
            TerminalBus.appendLog(wsDir.name, actor, "rm $relativePath", "Deleted $relativePath", 0)
            return "Deleted $relativePath."
        }
        return "Unable to delete $relativePath."
    }

    fun grepFiles(
        context: Context,
        query: String,
        workspaceName: String = TerminalBus.activeWorkspace.value,
    ): String {
        val clean = query.trim()
        if (clean.isEmpty()) return "Provide a search pattern."
        val wsDir = getWorkspaceDir(context, workspaceName)
        val matches = mutableListOf<String>()
        val rootPrefix = wsDir.canonicalPath.trimEnd(File.separatorChar) + File.separatorChar
        wsDir.walkTopDown().maxDepth(4).filter { it.isFile && it.length() < 512_000L }.forEach { f ->
            if (matches.size >= 40) return@forEach
            val rel = f.canonicalPath.removePrefix(rootPrefix)
            f.readLines(Charsets.UTF_8).forEachIndexed { idx, line ->
                if (matches.size < 40 && line.contains(clean, ignoreCase = true)) {
                    matches.add("$rel:${idx + 1}: ${line.trim().take(120)}")
                }
            }
        }
        return if (matches.isEmpty()) {
            "No matches for '$clean' in workspace '${wsDir.name}'."
        } else {
            matches.joinToString("\n")
        }
    }

    fun previewApp(
        context: Context,
        workspaceName: String = TerminalBus.activeWorkspace.value,
        entryFile: String = "index.html",
        title: String = "",
    ): String {
        val wsDir = getWorkspaceDir(context, workspaceName)
        val cleanEntry = entryFile.trim().ifBlank { "index.html" }
        val target = WorkspacePathHelper.resolveSafePath(wsDir, cleanEntry)
        if (!target.exists() || !target.isFile) {
            val fallbackHtml = wsDir.walkTopDown().maxDepth(3).firstOrNull {
                it.isFile && (it.name.equals("index.html", ignoreCase = true) || it.extension.equals("html", ignoreCase = true))
            }
            if (fallbackHtml == null) {
                return "No HTML entry file found in workspace '${wsDir.name}'. Create '$cleanEntry' first using ws_write_file."
            }
            val rel = fallbackHtml.canonicalPath.removePrefix(wsDir.canonicalPath.trimEnd(File.separatorChar) + File.separatorChar)
            val appTitle = title.ifBlank { "${wsDir.name} App" }
            val spec = AppPreviewSpec(wsDir.name, rel, appTitle)
            TerminalBus.requestPreview(spec)
            return "${AppPreviewTagParser.formatTag(spec.workspace, spec.entryFile, spec.title)}\nApp ready for live preview: ${spec.workspace}/${spec.entryFile}"
        }
        val appTitle = title.ifBlank { "${wsDir.name} App" }
        val spec = AppPreviewSpec(wsDir.name, cleanEntry, appTitle)
        TerminalBus.requestPreview(spec)
        return "${AppPreviewTagParser.formatTag(spec.workspace, spec.entryFile, spec.title)}\nApp ready for live preview: ${spec.workspace}/${spec.entryFile}"
    }

    suspend fun runTerminalCommand(
        context: Context,
        command: String,
        workspaceName: String = TerminalBus.activeWorkspace.value,
        actor: String = "User",
    ): String = withContext(Dispatchers.IO) {
        val cleanCmd = command.trim()
        if (cleanCmd.isEmpty()) return@withContext "Empty command."
        val wsDir = getWorkspaceDir(context, workspaceName)

        if (cleanCmd.equals("clear", ignoreCase = true)) {
            TerminalBus.clearLogs()
            return@withContext "Terminal cleared."
        }
        if (cleanCmd.equals("help", ignoreCase = true)) {
            val helpOut = """
                Reet Built-In Terminal (Workspace: ${wsDir.name})
                • Standard Android shell: ls, pwd, cat <file>, mkdir <dir>, grep, find, curl, sh script.sh
                • Workspace shortcuts: files | preview [index.html] | workspace <name>
                • Privileged ADB/Root shell (when Shizuku running): shizuku <cmd>
                • External Termux runner (if Termux RUN_COMMAND enabled): termux <cmd>
            """.trimIndent()
            TerminalBus.appendLog(wsDir.name, actor, cleanCmd, helpOut, 0)
            return@withContext helpOut
        }
        if (cleanCmd.equals("files", ignoreCase = true)) {
            val items = listFiles(context, wsDir.name)
            val out = if (items.isEmpty()) "(Workspace is empty)" else items.joinToString("\n") {
                if (it.isDirectory) "[DIR] ${it.relativePath}/" else "${it.relativePath} (${it.sizeBytes}B)"
            }
            TerminalBus.appendLog(wsDir.name, actor, cleanCmd, out, 0)
            return@withContext out
        }
        if (cleanCmd.startsWith("workspace ", ignoreCase = true)) {
            val targetName = cleanCmd.substringAfter(' ').trim()
            val out = selectOrCreateWorkspace(context, targetName)
            TerminalBus.appendLog(wsDir.name, actor, cleanCmd, out, 0)
            return@withContext out
        }
        if (cleanCmd.equals("preview", ignoreCase = true) || cleanCmd.startsWith("preview ", ignoreCase = true)) {
            val entry = cleanCmd.substringAfter("preview", "").trim().ifBlank { "index.html" }
            val out = previewApp(context, wsDir.name, entry)
            TerminalBus.appendLog(wsDir.name, actor, cleanCmd, out, 0)
            return@withContext out
        }
        if (cleanCmd.startsWith("shizuku ", ignoreCase = true)) {
            val shCmd = cleanCmd.substringAfter(' ').trim()
            val out = ShizukuBridgePlugin.runArbitraryShellCommand(context, shCmd)
            val code = if (out.startsWith("Shizuku (shell): error") || out.contains("not active")) 1 else 0
            TerminalBus.appendLog(wsDir.name, actor, cleanCmd, out, code)
            return@withContext out
        }
        if (cleanCmd.startsWith("termux ", ignoreCase = true)) {
            val tCmd = cleanCmd.substringAfter(' ').trim()
            val out = launchTermuxRunCommand(context, tCmd)
            TerminalBus.appendLog(wsDir.name, actor, cleanCmd, out, 0)
            return@withContext out
        }

        try {
            val pb = ProcessBuilder("/system/bin/sh", "-c", cleanCmd)
                .directory(wsDir)
                .redirectErrorStream(true)
            pb.environment()["HOME"] = wsDir.absolutePath
            pb.environment()["WORKSPACE"] = wsDir.absolutePath
            val process = pb.start()
            val finished = process.waitFor(SHELL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            val rawOut = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val exitCode = if (!finished) {
                process.destroyForcibly()
                124
            } else {
                process.exitValue()
            }
            val displayOut = buildString {
                if (rawOut.isNotBlank()) append(rawOut.trimEnd().take(MAX_OUTPUT_CHARS))
                if (!finished) {
                    if (isNotEmpty()) append('\n')
                    append("[Timed out after ${SHELL_TIMEOUT_SECONDS}s]")
                } else if (isEmpty()) {
                    append("(exit=$exitCode)")
                }
            }
            TerminalBus.appendLog(wsDir.name, actor, cleanCmd, displayOut, exitCode)
            "exit=$exitCode (workspace: ${wsDir.name})\n$displayOut"
        } catch (e: Exception) {
            val msg = "Terminal error: ${e.message ?: "Unable to execute shell command"}"
            TerminalBus.appendLog(wsDir.name, actor, cleanCmd, msg, 1)
            msg
        }
    }

    private fun launchTermuxRunCommand(context: Context, command: String): String {
        return try {
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/sh")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-c", command))
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
            }
            context.startService(intent)
            "Dispatched command to Termux: '$command'."
        } catch (e: Exception) {
            "Termux bridge unavailable (${e.message ?: "Termux / allow-external-apps not enabled"}). Reet's built-in shell has no filesystem sandbox; use it only with commands you trust, or use 'shizuku <cmd>' when Shizuku is available."
        }
    }
}
