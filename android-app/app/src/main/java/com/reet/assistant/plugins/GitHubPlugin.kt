package com.reet.assistant.plugins

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object GitHubPlugin {
    private const val API_BASE = "https://api.github.com"

    private val REPO_SLUG_REGEX = Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""")

    fun normalizeRepoSlug(rawInput: String, fallbackDefault: String = ""): String {
        val candidate = rawInput.trim().ifBlank { fallbackDefault.trim() }
        if (candidate.isEmpty()) return ""

        // Reject query and fragment parameters — these are not part of a repo slug
        if (candidate.contains('?') || candidate.contains('#')) return ""

        var cleaned = candidate
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .trim()
            .trim('/')

        if (cleaned.endsWith(".git", ignoreCase = true)) {
            cleaned = cleaned.dropLast(4).trimEnd('/')
        }

        val parts = cleaned.split('/').filter { it.isNotBlank() }
        if (parts.size != 2) return ""
        val owner = parts[0]
        val repo = parts[1]
        val slug = "$owner/$repo"
        if (!REPO_SLUG_REGEX.matches(slug)) return ""
        if (owner.equals("repos", ignoreCase = true) || owner.equals("orgs", ignoreCase = true)) return ""
        return slug
    }

    suspend fun getAuthenticatedUser(token: String): String = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) return@withContext "GitHub token not configured. Add ghp_.../github_pat_... in Settings or paste in Chat."
        val (code, body) = executeRequest("GET", "$API_BASE/user", cleanToken, null)
        if (code !in 200..299) {
            return@withContext "GitHub auth failed ($code): ${extractMessage(body)}"
        }
        val obj = JSONObject(body)
        val login = obj.optString("login", "unknown")
        val name = obj.optString("name", "")
        val pubRepos = obj.optInt("public_repos", 0)
        "Connected to GitHub as @$login${if (name.isNotBlank()) " ($name)" else ""} • $pubRepos public repos"
    }

    suspend fun listRepos(token: String, limit: Int = 12): String = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) return@withContext "GitHub token missing. Save a token (Settings -> MCP & GitHub Tools) to list your repos."
        val safeLimit = limit.coerceIn(1, 30)
        val (code, body) = executeRequest("GET", "$API_BASE/user/repos?sort=updated&per_page=$safeLimit", cleanToken, null)
        if (code !in 200..299) return@withContext "GitHub list repos failed ($code): ${extractMessage(body)}"
        val arr = JSONArray(body)
        if (arr.length() == 0) return@withContext "No GitHub repositories found."
        buildString {
            appendLine("GitHub Repositories (${arr.length()}):")
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val fullName = r.optString("full_name")
                val priv = if (r.optBoolean("private")) "private" else "public"
                val branch = r.optString("default_branch", "main")
                appendLine("• $fullName [$priv • $branch]")
            }
        }.trim()
    }

    suspend fun createRepo(
        token: String,
        name: String,
        description: String = "Created from Reet AI Android",
        isPrivate: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) return@withContext "GitHub token required to create a repository."
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return@withContext "Repository name is required."
        val payload = JSONObject().apply {
            put("name", cleanName)
            put("description", description.trim())
            put("private", isPrivate)
            put("auto_init", true)
        }
        val (code, body) = executeRequest("POST", "$API_BASE/user/repos", cleanToken, payload.toString())
        if (code !in 200..299) return@withContext "GitHub create repo failed ($code): ${extractMessage(body)}"
        val obj = JSONObject(body)
        "Created repo ${obj.optString("full_name")}: ${obj.optString("html_url")}"
    }

    suspend fun readRepoPath(
        token: String,
        ownerRepoRaw: String,
        defaultRepo: String = "",
        path: String = "",
        branch: String = "",
    ): String = withContext(Dispatchers.IO) {
        val repo = normalizeRepoSlug(ownerRepoRaw, defaultRepo)
        if (repo.isEmpty() || '/' !in repo) return@withContext "Specify repo as owner/repo (or set Default Repo in Settings)."
        val cleanPath = path.trim().trimStart('/')
        val encodedPath = cleanPath.split('/').filter { it.isNotEmpty() }
            .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val refQuery = if (branch.isNotBlank()) "?ref=${URLEncoder.encode(branch.trim(), "UTF-8")}" else ""
        val url = "$API_BASE/repos/$repo/contents${if (encodedPath.isNotEmpty()) "/$encodedPath" else ""}$refQuery"
        val (code, body) = executeRequest("GET", url, token.trim(), null)
        if (code !in 200..299) return@withContext "GitHub read failed ($code): ${extractMessage(body)}"

        val trimmed = body.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            return@withContext buildString {
                appendLine("$repo/${cleanPath.ifBlank { "" }} (${arr.length()} items):")
                for (i in 0 until arr.length().coerceAtMost(40)) {
                    val item = arr.optJSONObject(i) ?: continue
                    val type = item.optString("type")
                    val p = item.optString("path")
                    appendLine(if (type == "dir") "[DIR] $p/" else "$p (${item.optLong("size")}B)")
                }
            }.trim()
        }

        val obj = JSONObject(trimmed)
        val b64 = obj.optString("content", "").replace("\n", "")
        if (b64.isEmpty()) return@withContext "Empty or binary file at $repo/$cleanPath."
        val decoded = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
        "$repo/$cleanPath:\n${decoded.take(5_000)}"
    }

    suspend fun pushFile(
        token: String,
        ownerRepoRaw: String,
        defaultRepo: String = "",
        path: String,
        content: String,
        commitMessage: String = "Update via Reet AI",
        branch: String = "main",
    ): String = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) return@withContext "GitHub token required to push files."
        val repo = normalizeRepoSlug(ownerRepoRaw, defaultRepo)
        if (repo.isEmpty() || '/' !in repo) return@withContext "Specify repo as owner/repo (or set Default Repo in Settings)."
        val cleanPath = path.trim().trimStart('/')
        if (cleanPath.isEmpty()) return@withContext "Target file path is required."
        val cleanBranch = branch.trim().ifBlank { "main" }
        val encodedPath = cleanPath.split('/').filter { it.isNotEmpty() }
            .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val url = "$API_BASE/repos/$repo/contents/$encodedPath"

        // Lookup existing file SHA if updating
        val (getCode, getBody) = executeRequest("GET", "$url?ref=${URLEncoder.encode(cleanBranch, "UTF-8")}", cleanToken, null)
        val existingSha = if (getCode in 200..299 && getBody.trim().startsWith("{")) {
            JSONObject(getBody).optString("sha", "").ifBlank { null }
        } else {
            null
        }

        val encodedContent = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val payload = JSONObject().apply {
            put("message", commitMessage.trim().ifBlank { "Update $cleanPath via Reet AI" })
            put("content", encodedContent)
            put("branch", cleanBranch)
            if (existingSha != null) put("sha", existingSha)
        }
        val (putCode, putBody) = executeRequest("PUT", url, cleanToken, payload.toString())
        if (putCode !in 200..299) {
            return@withContext "GitHub push failed ($putCode): ${extractMessage(putBody)}"
        }
        val commitSha = JSONObject(putBody).optJSONObject("commit")?.optString("sha")?.take(7).orEmpty()
        "Pushed $cleanPath to $repo@$cleanBranch (commit $commitSha)."
    }

    suspend fun pushWorkspaceDirectory(
        context: Context,
        token: String,
        workspaceName: String,
        ownerRepoRaw: String,
        defaultRepo: String = "",
        commitMessage: String = "Push workspace app via Reet AI",
        branch: String = "main",
    ): String {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) return "GitHub token missing. Add it in Settings -> MCP & GitHub Tools."
        val repo = normalizeRepoSlug(ownerRepoRaw, defaultRepo)
        if (repo.isEmpty() || '/' !in repo) return "Specify target repo as owner/repo (or set Default Repo in Settings)."

        val wsDir = WorkspaceTerminalPlugin.getWorkspaceDir(context, workspaceName)
        val rootPrefix = wsDir.canonicalPath.trimEnd(File.separatorChar) + File.separatorChar
        val files = wsDir.walkTopDown()
            .maxDepth(4)
            .filter { it.isFile && it.length() <= 512_000L && !it.name.startsWith(".") }
            .take(20)
            .toList()
        if (files.isEmpty()) return "Workspace '${wsDir.name}' has no files to push."

        val pushed = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (file in files) {
            val rel = file.canonicalPath.removePrefix(rootPrefix)
            val content = file.readText(Charsets.UTF_8)
            val res = pushFile(
                token = cleanToken,
                ownerRepoRaw = repo,
                defaultRepo = defaultRepo,
                path = rel,
                content = content,
                commitMessage = "$commitMessage ($rel)",
                branch = branch,
            )
            if (res.startsWith("Pushed ")) {
                pushed.add(rel)
            } else {
                failed.add("$rel -> $res")
            }
        }
        return buildString {
            append("GitHub Workspace Push to $repo: ${pushed.size} pushed")
            if (failed.isNotEmpty()) append(", ${failed.size} failed (${failed.take(2).joinToString("; ")})")
            if (pushed.isNotEmpty()) append("\nFiles: ${pushed.joinToString(", ")}")
        }
    }

    suspend fun listIssues(
        token: String,
        ownerRepoRaw: String,
        defaultRepo: String = "",
    ): String = withContext(Dispatchers.IO) {
        val repo = normalizeRepoSlug(ownerRepoRaw, defaultRepo)
        if (repo.isEmpty() || '/' !in repo) return@withContext "Specify repo as owner/repo."
        val (code, body) = executeRequest("GET", "$API_BASE/repos/$repo/issues?state=open&per_page=10", token.trim(), null)
        if (code !in 200..299) return@withContext "GitHub issues failed ($code): ${extractMessage(body)}"
        val arr = JSONArray(body)
        if (arr.length() == 0) return@withContext "No open issues in $repo."
        buildString {
            appendLine("Open Issues in $repo:")
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                appendLine("#${item.optInt("number")}: ${item.optString("title")}")
            }
        }.trim()
    }

    suspend fun createIssue(
        token: String,
        ownerRepoRaw: String,
        defaultRepo: String = "",
        title: String,
        bodyText: String = "",
    ): String = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) return@withContext "GitHub token required to create an issue."
        val repo = normalizeRepoSlug(ownerRepoRaw, defaultRepo)
        if (repo.isEmpty() || '/' !in repo) return@withContext "Specify repo as owner/repo."
        val payload = JSONObject().apply {
            put("title", title.trim().ifBlank { "Issue from Reet AI" })
            put("body", bodyText.trim())
        }
        val (code, body) = executeRequest("POST", "$API_BASE/repos/$repo/issues", cleanToken, payload.toString())
        if (code !in 200..299) return@withContext "Create issue failed ($code): ${extractMessage(body)}"
        val obj = JSONObject(body)
        "Created issue #${obj.optInt("number")}: ${obj.optString("html_url")}"
    }

    suspend fun listWorkflowRuns(
        token: String,
        ownerRepoRaw: String,
        defaultRepo: String = "",
    ): String = withContext(Dispatchers.IO) {
        val repo = normalizeRepoSlug(ownerRepoRaw, defaultRepo)
        if (repo.isEmpty() || '/' !in repo) return@withContext "Specify repo as owner/repo."
        val (code, body) = executeRequest("GET", "$API_BASE/repos/$repo/actions/runs?per_page=6", token.trim(), null)
        if (code !in 200..299) return@withContext "Workflow check failed ($code): ${extractMessage(body)}"
        val runs = JSONObject(body).optJSONArray("workflow_runs") ?: JSONArray()
        if (runs.length() == 0) return@withContext "No recent workflow runs in $repo."
        buildString {
            appendLine("GitHub Actions in $repo:")
            for (i in 0 until runs.length()) {
                val r = runs.optJSONObject(i) ?: continue
                val name = r.optString("name")
                val status = r.optString("status")
                val conclusion = r.optString("conclusion", "running")
                appendLine("• $name -> $status ($conclusion)")
            }
        }.trim()
    }

    private fun executeRequest(
        method: String,
        urlString: String,
        token: String,
        jsonBody: String?,
    ): Pair<Int, String> {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "Reet-AI-Android/1.3")
            if (token.isNotEmpty()) {
                setRequestProperty("Authorization", "Bearer $token")
            }
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (jsonBody != null) {
                conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to body
        } catch (e: Exception) {
            0 to (e.message ?: "Network error")
        } finally {
            conn.disconnect()
        }
    }

    private fun extractMessage(rawBody: String): String {
        return try {
            JSONObject(rawBody).optString("message").ifBlank { rawBody.take(180) }
        } catch (_: Exception) {
            rawBody.take(180).ifBlank { "Request failed" }
        }
    }
}
