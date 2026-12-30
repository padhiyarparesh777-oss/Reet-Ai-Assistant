package com.reet.reetu2.terminal

import android.content.Context
import android.os.SystemClock
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.monitor.GuardianSanitizer
import com.reet.reetu2.security.SecretsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class TermuxInfoResult(
    val httpApiOnline: Boolean,
    val shell: String = "",
    val cwd: String = "",
    val detail: String = "",
)

/**
 * Dual-transport Termux execution bridge:
 * 1) Authenticated Local HTTP Terminal API (`POST /v1/terminal/exec` in `backend/reet_proxy.py`),
 *    providing synchronous stdout/stderr/exit-code inside Termux or AntiGem.
 * 2) Official Termux `com.termux.RUN_COMMAND` intent API via [TermuxCommandExecutor] fallback.
 *
 * Both transports enforce [TermuxCommandPolicy] safety validation first.
 */
object TermuxTerminalClient {

    const val DEFAULT_API_BASE = "http://127.0.0.1:8787"
    const val MODE_AUTO = "auto"
    const val MODE_HTTP_API = "http_api"
    const val MODE_RUN_COMMAND = "run_command"

    private val LOOPBACK_HOSTS = setOf("localhost", "127.0.0.1")

    /**
     * Terminal API is local-only: accepts `http(s)://localhost` or `http(s)://127.0.0.1`
     * (cleartext only permitted for loopback by network security config). Anything else
     * is rejected so the bearer token can never be sent to a remote host.
     */
    fun isAllowedApiBaseUrl(raw: String): Boolean {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return false
        val uri = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(java.util.Locale.ROOT).orEmpty()
        val host = uri.host?.lowercase(java.util.Locale.ROOT).orEmpty()
        if (scheme != "http" && scheme != "https") return false
        if (host !in LOOPBACK_HOSTS) return false
        if (uri.userInfo != null || uri.query != null || uri.fragment != null) return false
        return uri.port in -1..65535
    }

    fun normalizeApiBaseUrl(raw: String): String {
        val clean = raw.trim().trimEnd('/')
        if (clean.isEmpty()) return DEFAULT_API_BASE
        val stripped = clean
            .removeSuffix("/v1/terminal/exec")
            .removeSuffix("/terminal/exec")
            .removeSuffix("/v1/terminal/info")
            .removeSuffix("/terminal/info")
            .trimEnd('/')
        if (stripped.isEmpty() || !isAllowedApiBaseUrl(stripped)) return DEFAULT_API_BASE
        return stripped
    }

    fun execUrl(baseUrl: String): String = "${normalizeApiBaseUrl(baseUrl)}/v1/terminal/exec"

    fun infoUrl(baseUrl: String): String = "${normalizeApiBaseUrl(baseUrl)}/v1/terminal/info"

    fun resolveToken(context: Context): String {
        val secrets = SecretsStore(context.applicationContext)
        return secrets.get(SecretsStore.KEY_TERMINAL_TOKEN)
            .ifBlank { secrets.get(SecretsStore.KEY_PROXY) }
            .trim()
    }

    fun parseExecResponse(
        rawJson: String,
        command: String = "",
        fallbackWorkdir: String = TermuxCommandPolicy.TERMUX_HOME,
        fallbackDurationMs: Long = 0L,
    ): TermuxExecutionResult {
        val obj = JSONObject(rawJson)
        if (obj.has("error") && obj.opt("error") is JSONObject) {
            val errObj = obj.getJSONObject("error")
            val msg = errObj.optString("message").ifBlank { "Terminal API error" }
            return TermuxExecutionResult(
                ok = false,
                command = command,
                workdir = fallbackWorkdir,
                termuxError = msg,
                durationMs = fallbackDurationMs,
            )
        }
        val ok = obj.optBoolean("ok", false)
        val exitCode = obj.optInt("exit_code", if (ok) 0 else 1)
        val stdout = obj.optString("stdout")
        val stderr = obj.optString("stderr")
        val cwd = obj.optString("cwd").ifBlank { fallbackWorkdir }
        val durationMs = obj.optLong("duration_ms", fallbackDurationMs).coerceAtLeast(0L)
        val truncated = obj.optBoolean("truncated", false)
        return TermuxExecutionResult(
            ok = ok,
            command = command,
            workdir = cwd,
            exitCode = exitCode,
            stdout = stdout,
            stderr = stderr,
            timedOut = exitCode == 124 && stderr.contains("timed out", ignoreCase = true),
            truncated = truncated,
            durationMs = durationMs,
        )
    }

    suspend fun checkHttpHealth(
        context: Context,
        apiBaseUrl: String,
    ): TermuxInfoResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizeApiBaseUrl(apiBaseUrl)
        val token = resolveToken(context)
        val httpResult = runCatching {
            val conn = (URL(infoUrl(baseUrl)).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2_000
                readTimeout = 2_500
                setRequestProperty("Accept", "application/json")
                if (token.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()
            code to body
        }
        httpResult.fold(
            onSuccess = { (code, body) ->
                if (code in 200..299) {
                    val obj = runCatching { JSONObject(body) }.getOrNull()
                    TermuxInfoResult(
                        httpApiOnline = true,
                        shell = obj?.optString("shell").orEmpty(),
                        cwd = obj?.optString("cwd").orEmpty(),
                        detail = "HTTP API ONLINE ($baseUrl)",
                    )
                } else {
                    val msg = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty().ifBlank { "HTTP $code" }
                    TermuxInfoResult(
                        httpApiOnline = false,
                        detail = "HTTP API error: $msg",
                    )
                }
            },
            onFailure = { err ->
                TermuxInfoResult(
                    httpApiOnline = false,
                    detail = err.message ?: "HTTP API offline",
                )
            },
        )
    }

    suspend fun executeUnified(
        context: Context,
        settings: AppSettings,
        command: String,
        workdir: String = "",
        timeoutSec: String = "",
    ): TermuxExecutionResult {
        val startedAt = SystemClock.elapsedRealtime()
        val policy = TermuxCommandPolicy.evaluate(
            command = command,
            workdir = workdir,
            timeoutSec = timeoutSec,
        )
        if (!policy.allowed) {
            return TermuxExecutionResult(
                ok = false,
                command = command.trim(),
                workdir = workdir.ifBlank { TermuxCommandPolicy.TERMUX_HOME },
                termuxError = policy.reason,
                durationMs = SystemClock.elapsedRealtime() - startedAt,
            )
        }

        val mode = settings.termuxRunMode.trim().lowercase().ifBlank { MODE_AUTO }
        val baseUrl = normalizeApiBaseUrl(settings.termuxApiUrl)
        val token = resolveToken(context)

        if (mode == MODE_AUTO || mode == MODE_HTTP_API) {
            val httpResult = withContext(Dispatchers.IO) {
                executeOverHttp(
                    url = execUrl(baseUrl),
                    token = token,
                    command = policy.normalizedCommand,
                    workdir = workdir.trim().let { if (it.isBlank() || it == "~") "" else policy.workdirArg },
                    timeoutSeconds = policy.timeoutSeconds,
                    fallbackWorkdir = policy.workdirArg,
                    startedAt = startedAt,
                )
            }
            if (httpResult != null) {
                if (!httpResult.ok && httpResult.termuxError.isNotBlank()) {
                    GuardianLog.warning(
                        component = GuardianComponent.NETWORK,
                        message = "Termux HTTP API error: ${httpResult.termuxError}",
                        detail = "URL=${execUrl(baseUrl)}",
                    )
                }
                return httpResult
            }
            if (mode == MODE_HTTP_API) {
                return TermuxExecutionResult(
                    ok = false,
                    command = policy.normalizedCommand,
                    workdir = policy.workdirArg,
                    termuxError = "Termux HTTP API ($baseUrl) offline hai. Termux me `bash scripts/start-termux-api.sh` chalayein.",
                    durationMs = SystemClock.elapsedRealtime() - startedAt,
                    setupRequired = true,
                )
            }
        }

        return TermuxCommandExecutor.execute(
            context = context,
            command = command,
            workdir = workdir,
            timeoutSec = timeoutSec,
        )
    }

    private fun executeOverHttp(
        url: String,
        token: String,
        command: String,
        workdir: String,
        timeoutSeconds: Int,
        fallbackWorkdir: String,
        startedAt: Long,
    ): TermuxExecutionResult? {
        return runCatching {
            val payload = JSONObject()
                .put("command", command)
                .put("timeout_seconds", timeoutSeconds)
            if (workdir.isNotBlank()) payload.put("cwd", workdir)

            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 2_500
                readTimeout = (timeoutSeconds + 5) * 1000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                if (token.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()
            parseExecResponse(
                rawJson = raw,
                command = command,
                fallbackWorkdir = fallbackWorkdir,
                fallbackDurationMs = SystemClock.elapsedRealtime() - startedAt,
            )
        }.onFailure { err ->
            GuardianLog.info(
                component = GuardianComponent.NETWORK,
                message = "Termux HTTP API unavailable (${GuardianSanitizer.sanitizeText(err.message, 120)})",
            )
        }.getOrNull()
    }
}
