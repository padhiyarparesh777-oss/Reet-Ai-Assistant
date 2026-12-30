package com.reet.reetu2.terminal

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class TermuxSetupStatus(
    val installed: Boolean,
    val versionName: String = "",
    val runCommandPermissionGranted: Boolean = false,
    val runCommandServiceAvailable: Boolean = false,
) {
    val ready: Boolean get() = installed && runCommandPermissionGranted && runCommandServiceAvailable
    val label: String
        get() = when {
            ready -> "READY"
            !installed -> "TERMUX NOT INSTALLED"
            !runCommandPermissionGranted -> "PERMISSION NEEDED"
            !runCommandServiceAvailable -> "SERVICE UNAVAILABLE"
            else -> "NOT READY"
        }
}

/**
 * Executes shell commands inside the Termux app's own unprivileged sandbox using the
 * official `RUN_COMMAND` intent API (`com.termux.RUN_COMMAND`) and receives results
 * back through a scoped `PendingIntent` -> [TermuxResultReceiver] in the `result` Bundle.
 *
 * Sanctioned only: never uses root, ADB, Shizuku, accessibility gestures or hidden APIs.
 * Setup required by the user (verified honestly at runtime):
 * 1) Termux `>= 0.109` installed (F-Droid / GitHub build).
 * 2) Reetu2.0 granted `com.termux.permission.RUN_COMMAND` in Android app permissions.
 * 3) `allow-external-apps=true` in Termux `~/.termux/termux.properties`.
 */
object TermuxCommandExecutor {
    const val TERMUX_PACKAGE = "com.termux"
    const val TERMUX_SERVICE_CLASS = "com.termux.app.RunCommandService"
    const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
    const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"
    const val BASH_PATH = "/data/data/com.termux/files/usr/bin/bash"

    const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
    const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
    const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
    const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
    const val EXTRA_COMMAND_LABEL = "com.termux.RUN_COMMAND_COMMAND_LABEL"
    const val EXTRA_COMMAND_DESCRIPTION = "com.termux.RUN_COMMAND_COMMAND_DESCRIPTION"
    const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"

    private const val EXTRA_EXECUTION_ID = "com.reet.reetu2.termux.EXECUTION_ID"
    private const val EXTRA_RESULT_BUNDLE = "result"
    private const val KEY_STDOUT = "stdout"
    private const val KEY_STDERR = "stderr"
    private const val KEY_EXIT_CODE = "exitCode"
    private const val KEY_ERR = "err"
    private const val KEY_ERRMSG = "errmsg"

    private const val ACTION_RESULT = "com.reet.reetu2.termux.RESULT"
    private const val KEY_STDOUT_ORIGINAL_LENGTH = "stdout_original_length"
    private const val KEY_STDERR_ORIGINAL_LENGTH = "stderr_original_length"

    const val SETUP_PROPERTIES_COMMAND =
        "mkdir -p ~/.termux && grep -qx 'allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || " +
            "echo 'allow-external-apps=true' >> ~/.termux/termux.properties; termux-reload-settings"

    private val nextExecutionId = AtomicInteger(2000)
    private val pendingResults = ConcurrentHashMap<Int, CompletableDeferred<TermuxRawResult>>()

    private data class TermuxRawResult(
        val stdout: String,
        val stderr: String,
        val exitCode: Int?,
        val errCode: Int,
        val errMsg: String,
        val stdoutOriginalLength: Int,
        val stderrOriginalLength: Int,
    )

    fun checkStatus(context: Context): TermuxSetupStatus {
        val app = context.applicationContext
        val pm = app.packageManager
        val info = runCatching { pm.getPackageInfo(TERMUX_PACKAGE, 0) }.getOrNull()
        val installed = info != null
        val version = info?.versionName.orEmpty()
        val permission = ContextCompat.checkSelfPermission(app, PERMISSION_RUN_COMMAND) ==
            PackageManager.PERMISSION_GRANTED
        val serviceAvailable = if (installed) {
            runCatching {
                val intent = Intent().setClassName(TERMUX_PACKAGE, TERMUX_SERVICE_CLASS)
                pm.resolveService(intent, 0) != null
            }.getOrDefault(false)
        } else {
            false
        }
        return TermuxSetupStatus(
            installed = installed,
            versionName = version,
            runCommandPermissionGranted = permission,
            runCommandServiceAvailable = serviceAvailable,
        )
    }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context.applicationContext, PERMISSION_RUN_COMMAND) ==
            PackageManager.PERMISSION_GRANTED

    suspend fun execute(
        context: Context,
        command: String,
        workdir: String = "",
        timeoutSec: String = "",
    ): TermuxExecutionResult = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val startedAt = SystemClock.elapsedRealtime()
        val policy = TermuxCommandPolicy.evaluate(
            command = command,
            workdir = workdir,
            timeoutSec = timeoutSec,
        )
        if (!policy.allowed) {
            return@withContext TermuxExecutionResult(
                ok = false,
                command = command.trim(),
                workdir = workdir.ifBlank { TermuxCommandPolicy.TERMUX_HOME },
                termuxError = policy.reason,
                durationMs = SystemClock.elapsedRealtime() - startedAt,
            )
        }

        val status = checkStatus(app)
        if (!status.installed) {
            return@withContext TermuxExecutionResult(
                ok = false,
                command = policy.normalizedCommand,
                workdir = policy.workdirArg,
                termuxError = "Termux app (com.termux) install nahi hai. F-Droid ya GitHub se Termux install karo, " +
                    "phir Settings > System Guardian > Developer Tools > Termux Terminal me setup complete karo.",
                durationMs = SystemClock.elapsedRealtime() - startedAt,
                setupRequired = true,
            )
        }
        if (!status.runCommandPermissionGranted) {
            return@withContext TermuxExecutionResult(
                ok = false,
                command = policy.normalizedCommand,
                workdir = policy.workdirArg,
                termuxError = "Termux RUN_COMMAND permission Reetu2 ko nahi mili. Android Settings > Apps > Reetu2 > " +
                    "Permissions > Additional permissions me 'Run commands in Termux environment' allow karo, " +
                    "phir dobara try karo.",
                durationMs = SystemClock.elapsedRealtime() - startedAt,
                setupRequired = true,
            )
        }
        if (!status.runCommandServiceAvailable) {
            return@withContext TermuxExecutionResult(
                ok = false,
                command = policy.normalizedCommand,
                workdir = policy.workdirArg,
                termuxError = "Termux RunCommandService nahi mila. Termux app ko F-Droid/GitHub se update karo (v0.109+ chahiye).",
                durationMs = SystemClock.elapsedRealtime() - startedAt,
                setupRequired = true,
            )
        }

        val executionId = nextExecutionId.incrementAndGet()
        val deferred = CompletableDeferred<TermuxRawResult>()
        pendingResults[executionId] = deferred

        val resultIntent = Intent(app, TermuxResultReceiver::class.java)
            .setAction(ACTION_RESULT)
            .putExtra(EXTRA_EXECUTION_ID, executionId)
        var flags = PendingIntent.FLAG_ONE_SHOT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags = flags or PendingIntent.FLAG_MUTABLE
        }
        val pendingIntent = PendingIntent.getBroadcast(app, executionId, resultIntent, flags)

        val startIntent = Intent().apply {
            setClassName(TERMUX_PACKAGE, TERMUX_SERVICE_CLASS)
            action = ACTION_RUN_COMMAND
            putExtra(EXTRA_COMMAND_PATH, BASH_PATH)
            putExtra(EXTRA_ARGUMENTS, arrayOf("-lc", policy.normalizedCommand))
            putExtra(EXTRA_WORKDIR, policy.workdirArg)
            putExtra(EXTRA_BACKGROUND, true)
            putExtra(EXTRA_SESSION_ACTION, "0")
            putExtra(EXTRA_COMMAND_LABEL, "Reetu2 terminal command")
            putExtra(EXTRA_COMMAND_DESCRIPTION, "Executed from Reetu2.0 with confirmation in Termux sandbox")
            putExtra(EXTRA_PENDING_INTENT, pendingIntent)
        }

        val startedOk = runCatching {
            ContextCompat.startForegroundService(app, startIntent)
        }.isSuccess
        if (!startedOk) {
            pendingResults.remove(executionId)
            return@withContext TermuxExecutionResult(
                ok = false,
                command = policy.normalizedCommand,
                workdir = policy.workdirArg,
                termuxError = "Termux service start nahi ho payi (Android background restriction ya Termux force-stopped). " +
                    "Reetu2 ko foreground me rakho, Termux ko ek baar kholo, phir dobara try karo.",
                durationMs = SystemClock.elapsedRealtime() - startedAt,
            )
        }

        val raw = try {
            withTimeoutOrNull(policy.timeoutSeconds * 1_000L) { deferred.await() }
        } finally {
            pendingResults.remove(executionId)
        }
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        if (raw == null) {
            return@withContext TermuxExecutionResult(
                ok = false,
                command = policy.normalizedCommand,
                workdir = policy.workdirArg,
                timedOut = true,
                durationMs = elapsed,
                stderr = "",
            )
        }

        val errMessage = mapTermuxError(raw.errMsg)
        val exitCode = raw.exitCode
        val ok = errMessage.isBlank() && exitCode == 0
        val truncated = raw.stdoutOriginalLength > raw.stdout.length ||
            raw.stderrOriginalLength > raw.stderr.length
        TermuxExecutionResult(
            ok = ok,
            command = policy.normalizedCommand,
            workdir = policy.workdirArg,
            exitCode = exitCode,
            stdout = raw.stdout,
            stderr = raw.stderr,
            termuxError = errMessage,
            truncated = truncated,
            durationMs = elapsed,
        )
    }

    internal fun onCommandResult(context: Context, intent: Intent?) {
        if (intent == null) return
        val executionId = intent.getIntExtra(EXTRA_EXECUTION_ID, -1)
        val waiter = pendingResults.remove(executionId) ?: return
        val bundle: Bundle? = intent.getBundleExtra(EXTRA_RESULT_BUNDLE)
        if (bundle == null) {
            waiter.complete(
                TermuxRawResult(
                    stdout = "",
                    stderr = "",
                    exitCode = null,
                    errCode = Activity.RESULT_CANCELED,
                    errMsg = "Termux result bundle missing (Termux may be too old; v0.109+ chahiye).",
                    stdoutOriginalLength = 0,
                    stderrOriginalLength = 0,
                ),
            )
            return
        }
        val stdout = bundle.getString(KEY_STDOUT).orEmpty()
        val stderr = bundle.getString(KEY_STDERR).orEmpty()
        val exitCode = if (bundle.containsKey(KEY_EXIT_CODE)) bundle.getInt(KEY_EXIT_CODE) else null
        val errCode = bundle.getInt(KEY_ERR, Activity.RESULT_OK)
        val errMsg = bundle.getString(KEY_ERRMSG).orEmpty()
        val outLen = bundle.getString(KEY_STDOUT_ORIGINAL_LENGTH)?.toIntOrNull() ?: stdout.length
        val errLen = bundle.getString(KEY_STDERR_ORIGINAL_LENGTH)?.toIntOrNull() ?: stderr.length
        waiter.complete(
            TermuxRawResult(
                stdout = stdout,
                stderr = stderr,
                exitCode = exitCode,
                errCode = errCode,
                errMsg = errMsg,
                stdoutOriginalLength = outLen,
                stderrOriginalLength = errLen,
            ),
        )
    }

    internal fun cancelAll(reason: String) {
        val entries = pendingResults.entries.toList()
        pendingResults.clear()
        entries.forEach { (_, waiter) ->
            waiter.complete(
                TermuxRawResult(
                    stdout = "",
                    stderr = "",
                    exitCode = null,
                    errCode = Activity.RESULT_CANCELED,
                    errMsg = reason,
                    stdoutOriginalLength = 0,
                    stderrOriginalLength = 0,
                ),
            )
        }
    }

    private fun mapTermuxError(raw: String): String {
        val text = raw.trim()
        if (text.isBlank()) return ""
        val lower = text.lowercase()
        return when {
            lower.contains("allow-external-apps") || lower.contains("allow_external_apps") ||
                lower.contains("allow external apps") ->
                "Termux me allow-external-apps ON nahi hai. Termux me ye command chalao:\n$SETUP_PROPERTIES_COMMAND\n" +
                    "Phir dobara try karo. (Raw: $text)"
            else -> text
        }
    }

    fun openTermux(context: Context): Boolean {
        val app = context.applicationContext
        val launch = app.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE)
            ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(TERMUX_PACKAGE)
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { app.startActivity(launch); true }.getOrDefault(false)
    }

    fun openAppDetails(context: Context, packageName: String): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.applicationContext.startActivity(intent); true }.getOrDefault(false)
    }

    fun openTermuxInstallPage(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.applicationContext.startActivity(intent); true }.getOrDefault(false)
    }
}

/** Manifest-registered (`exported=false`) broadcast receiver for Termux execution results. */
class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        TermuxCommandExecutor.onCommandResult(context, intent)
    }
}
