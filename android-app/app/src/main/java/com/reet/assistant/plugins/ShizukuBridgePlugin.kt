package com.reet.assistant.plugins

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.annotation.Keep
import com.reet.assistant.IReetShellService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import kotlin.system.exitProcess

enum class ShizukuStatus(val label: String) {
    NOT_RUNNING("Not Running"),
    NEEDS_PERMISSION("Needs Approval"),
    READY("Ready"),
}

@Keep
class ReetShellUserService : IReetShellService.Stub() {
    override fun destroy() {
        exitProcess(0)
    }

    override fun execCommand(command: String): String {
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
            val exitCode = process.waitFor()
            if (output.isBlank()) "exit=$exitCode" else "exit=$exitCode\n$output"
        } catch (e: Exception) {
            "error=${e.message ?: "Command failed"}"
        }
    }
}

object ShizukuBridgePlugin {
    private val SAFE_SYSTEM_ACTIONS = setOf(
        "wifi_on", "wifi_off", "data_on", "data_off", "bluetooth_on", "bluetooth_off",
        "dark_mode_on", "dark_mode_off", "tap_xy", "swipe_screen", "keyevent",
    )
    private const val REQUEST_CODE_SHIZUKU = 9012

    fun getStatus(): ShizukuStatus {
        return try {
            if (!Shizuku.pingBinder()) {
                ShizukuStatus.NOT_RUNNING
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                ShizukuStatus.READY
            } else {
                ShizukuStatus.NEEDS_PERMISSION
            }
        } catch (_: Throwable) {
            ShizukuStatus.NOT_RUNNING
        }
    }

    fun getPrivilegeLabel(): String {
        if (getStatus() != ShizukuStatus.READY) return "Inactive"
        return try {
            if (Shizuku.getUid() == 0) "Root (UID 0)" else "ADB Shell (UID ${Shizuku.getUid()})"
        } catch (_: Throwable) {
            "Active"
        }
    }

    fun requestPermission(): String {
        return try {
            if (!Shizuku.pingBinder()) {
                "Shizuku service is not running. Start the Shizuku app via Wireless Debugging first."
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                "Shizuku permission already granted (${getPrivilegeLabel()})."
            } else {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
                "Requested Shizuku authorization popup."
            }
        } catch (e: Throwable) {
            "Unable to request Shizuku permission: ${e.message ?: "Error"}"
        }
    }

    fun buildAllowlistedShellCommand(action: String, arg: String = ""): String? {
        val cleanAction = action.trim().lowercase()
        val cleanArg = arg.trim()
        return when (cleanAction) {
            "wifi_on" -> "svc wifi enable"
            "wifi_off" -> "svc wifi disable"
            "data_on" -> "svc data enable"
            "data_off" -> "svc data disable"
            "bluetooth_on" -> "cmd bluetooth_manager enable"
            "bluetooth_off" -> "cmd bluetooth_manager disable"
            "dark_mode_on" -> "cmd uimode night yes"
            "dark_mode_off" -> "cmd uimode night no"
            "force_stop" -> {
                val safePkg = cleanArg.takeIf { Regex("""^[a-zA-Z0-9_]+(\.[a-zA-Z0-9_]+)+$""").matches(it) }
                    ?: return null
                "am force-stop $safePkg"
            }
            "tap_xy" -> {
                val parts = cleanArg.split(",", " ").mapNotNull { it.trim().toIntOrNull() }
                if (parts.size < 2) return null
                "input tap ${parts[0].coerceIn(0, 5000)} ${parts[1].coerceIn(0, 5000)}"
            }
            "swipe_screen" -> {
                when (cleanArg.lowercase()) {
                    "down" -> "input swipe 500 1500 500 500 320"
                    "up" -> "input swipe 500 500 500 1500 320"
                    "left" -> "input swipe 900 900 150 900 280"
                    "right" -> "input swipe 150 900 900 900 280"
                    else -> null
                }
            }
            "input_text" -> {
                if (cleanArg.isEmpty()) return null
                val safeEscaped = cleanArg
                    .replace("\\", "\\\\")
                    .replace("'", "")
                    .replace("\"", "")
                    .replace(" ", "%s")
                    .take(180)
                "input text $safeEscaped"
            }
            "keyevent" -> {
                val code = cleanArg.toIntOrNull() ?: return null
                if (code !in 1..300) return null
                "input keyevent $code"
            }
            else -> null
        }
    }

    suspend fun runSystemAction(
        context: Context,
        action: String,
        arg: String = "",
    ): String {
        val shellCmd = buildAllowlistedShellCommand(action, arg)
            ?: return "Invalid or unsafe Shizuku action '$action' ($arg)."
        return executeViaShizuku(context, action, shellCmd)
    }

    suspend fun runSafeSystemAction(
        context: Context,
        action: String,
        arg: String = "",
    ): String {
        val cleanAction = action.trim().lowercase()
        if (cleanAction !in SAFE_SYSTEM_ACTIONS) {
            return "Shizuku action '$cleanAction' is not allowed here. Use the dedicated force-stop tool for stopping an app."
        }
        return runSystemAction(context, cleanAction, arg)
    }

    suspend fun runArbitraryShellCommand(
        context: Context,
        command: String,
    ): String {
        val clean = command.trim()
        if (clean.isEmpty()) return "Empty shell command."
        return executeViaShizuku(context, "shell", clean)
    }

    private suspend fun executeViaShizuku(
        context: Context,
        actionLabel: String,
        shellCmd: String,
    ): String = withContext(Dispatchers.IO) {
        val status = getStatus()
        if (status == ShizukuStatus.NOT_RUNNING) {
            return@withContext "Shizuku service is not active on this phone. Start Shizuku (or use built-in workspace shell)."
        }
        if (status == ShizukuStatus.NEEDS_PERMISSION) {
            requestPermission()
            return@withContext "Please tap 'Allow' on the Shizuku permission popup and try again."
        }

        val resultDeferred = CompletableDeferred<String>()
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ReetShellUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shell_worker")
            .debuggable(false)
            .version(1)

        var serviceConn: ServiceConnection? = null
        serviceConn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val svc = IReetShellService.Stub.asInterface(binder)
                val out = try {
                    svc?.execCommand(shellCmd) ?: "Service binder null"
                } catch (e: Exception) {
                    "Exec error: ${e.message ?: "Failed"}"
                } finally {
                    try {
                        Shizuku.unbindUserService(args, this, true)
                    } catch (_: Throwable) {
                    }
                }
                resultDeferred.complete(out)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!resultDeferred.isCompleted) {
                    resultDeferred.complete("Shizuku worker disconnected.")
                }
            }
        }

        try {
            Shizuku.bindUserService(args, serviceConn)
        } catch (e: Throwable) {
            return@withContext "Failed to bind Shizuku worker: ${e.message ?: "Error"}"
        }

        val rawResult = withTimeoutOrNull(12_000L) {
            resultDeferred.await()
        } ?: run {
            try {
                Shizuku.unbindUserService(args, serviceConn, true)
            } catch (_: Throwable) {
            }
            return@withContext "Shizuku command timed out."
        }

        if (rawResult.startsWith("exit=0")) {
            val detail = rawResult.removePrefix("exit=0").trim()
            if (detail.isBlank()) "Shizuku ran '$actionLabel' successfully." else detail
        } else {
            "Shizuku ($actionLabel): $rawResult"
        }
    }
}
