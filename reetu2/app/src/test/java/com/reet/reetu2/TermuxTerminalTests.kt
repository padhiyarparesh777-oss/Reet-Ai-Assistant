package com.reet.reetu2

import com.reet.reetu2.ai.ActionGate
import com.reet.reetu2.ai.GateDecision
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.RiskTier
import com.reet.reetu2.ai.ToolCatalog
import com.reet.reetu2.terminal.TerminalPolicyDecision
import com.reet.reetu2.terminal.TermuxCommandPolicy
import com.reet.reetu2.terminal.TermuxExecutionResult
import com.reet.reetu2.terminal.TermuxResultFormatter
import com.reet.reetu2.terminal.TermuxTerminalClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TermuxTerminalTests {

    @Test
    fun terminalToolIsCatalogedAndConfirmationGated() {
        val spec = ToolCatalog.find("run_terminal")
        assertTrue(spec != null)
        assertEquals(RiskTier.T2_CONFIRM, spec!!.riskTier)
        assertTrue(ToolCatalog.executableToolNames.contains("run_terminal"))
        assertTrue(ToolCatalog.llmAllowedTools(null).any { it.name == "run_terminal" })

        val now = 1_000_000L
        val decision = ActionGate.evaluate(
            PhoneActionCall("run_terminal", mapOf("command" to "ls -la", "workdir" to "~")),
            nowMs = now,
        )
        assertTrue(decision is GateDecision.RequireConfirmation)
        val prompt = (decision as GateDecision.RequireConfirmation).promptHinglish
        assertTrue(prompt.contains("ls -la"))
        assertTrue(prompt.contains("Termux"))
    }

    @Test
    fun safeCommandsAndWorkdirsAreNormalized() {
        val home = TermuxCommandPolicy.evaluate("  ls -la  \n")
        assertTrue(home.allowed)
        assertEquals("ls -la", home.normalizedCommand)
        assertEquals(TerminalPolicyDecision.TERMUX_HOME, home.workdirArg)
        assertEquals(30, home.timeoutSeconds)

        val nested = TermuxCommandPolicy.evaluate(
            command = "pwd",
            workdir = "~/projects/app",
            timeoutSec = "45",
        )
        assertTrue(nested.allowed)
        assertEquals("${TerminalPolicyDecision.TERMUX_HOME}/projects/app", nested.workdirArg)
        assertEquals(45, nested.timeoutSeconds)

        val absolute = TermuxCommandPolicy.evaluate(
            command = "ls",
            workdir = "/data/data/com.termux/files/home/notes",
            timeoutSec = "999",
        )
        assertTrue(absolute.allowed)
        assertEquals("${TerminalPolicyDecision.TERMUX_HOME}/notes", absolute.workdirArg)
        assertEquals(TerminalPolicyDecision.MAX_TIMEOUT_SECONDS, absolute.timeoutSeconds)

        val sdcard = TermuxCommandPolicy.evaluate("ls", workdir = "/sdcard/Download")
        assertTrue(sdcard.allowed)
        assertEquals("/sdcard/Download", sdcard.workdirArg)

        val lowTimeout = TermuxCommandPolicy.evaluate("pwd", timeoutSec = "1")
        assertTrue(lowTimeout.allowed)
        assertEquals(TerminalPolicyDecision.MIN_TIMEOUT_SECONDS, lowTimeout.timeoutSeconds)
    }

    @Test
    fun invalidCommandsAndWorkdirsAreRefused() {
        assertFalse(TermuxCommandPolicy.evaluate("   ").allowed)
        assertFalse(TermuxCommandPolicy.evaluate("echo hi", timeoutSec = "30", workdir = "../etc").allowed)
        assertFalse(TermuxCommandPolicy.evaluate("echo hi", workdir = "/etc").allowed)
        assertFalse(TermuxCommandPolicy.evaluate("echo hi\u0000rm").allowed)
        assertFalse(TermuxCommandPolicy.evaluate("a".repeat(TerminalPolicyDecision.MAX_COMMAND_LENGTH + 1)).allowed)
    }

    @Test
    fun rootAdbShizukuAndSystemTamperingAreBlocked() {
        val blocked = listOf(
            "su -c id",
            "sudo ls",
            "pkg install tsu",
            "adb shell ls",
            "shizuku --help",
            "rish -c id",
            "pm uninstall com.example",
            "pm grant com.x android.permission.CAMERA",
            "settings put global adb_enabled 0",
            "mount -o remount,rw /system",
            "echo x > /system/build.prop",
            "dd if=/dev/zero of=/dev/block/mmcblk0",
            "rm -rf /",
            "rm -rf /*",
            "reboot",
            "setenforce 0",
            "cmd package clear com.example",
        )
        blocked.forEach { command ->
            val decision = TermuxCommandPolicy.evaluate(command)
            assertFalse("Expected blocked: $command", decision.allowed)
            assertTrue("Missing reason for $command", decision.reason.isNotBlank())
            assertTrue(
                "ActionGate must refuse: $command",
                ActionGate.evaluate(PhoneActionCall("run_terminal", mapOf("command" to command))) is GateDecision.Refuse,
            )
        }
    }

    @Test
    fun legitimateTermuxCommandsRemainAllowed() {
        val allowed = listOf(
            "ls -la",
            "pwd && whoami",
            "echo hello",
            "python script.py",
            "pkg install nodejs-lts",
            "git status --short",
            "cat ~/notes.txt",
            "curl -s https://example.com",
            "termux-info",
            "grep -R \"TODO\" ~/projects",
        )
        allowed.forEach { command ->
            val decision = TermuxCommandPolicy.evaluate(command)
            assertTrue("Expected allowed: $command (${decision.reason})", decision.allowed)
            assertTrue(
                "ActionGate must require confirmation: $command",
                ActionGate.evaluate(PhoneActionCall("run_terminal", mapOf("command" to command))) is GateDecision.RequireConfirmation,
            )
        }
    }

    @Test
    fun resultFormatterIsHonestForSuccessFailureTimeoutAndSetupErrors() {
        val ok = TermuxExecutionResult(
            ok = true,
            command = "echo hi",
            exitCode = 0,
            stdout = "hi\n",
            durationMs = 120,
        )
        val okText = TermuxResultFormatter.formatForTool(ok)
        assertTrue(okText.contains("status: ok"))
        assertTrue(okText.contains("exit_code: 0"))
        assertTrue(okText.contains("hi"))

        val fail = TermuxExecutionResult(
            ok = false,
            command = "ls missing",
            exitCode = 2,
            stdout = "",
            stderr = "No such file or directory",
            durationMs = 45,
        )
        val failText = TermuxResultFormatter.formatForTool(fail)
        assertTrue(failText.contains("status: failed"))
        assertTrue(failText.contains("exit_code: 2"))
        assertTrue(failText.contains("stderr:"))
        assertTrue(failText.contains("No such file or directory"))

        val timeout = TermuxExecutionResult(
            ok = false,
            command = "sleep 100",
            timedOut = true,
            durationMs = 30_000,
        )
        val timeoutText = TermuxResultFormatter.formatForTool(timeout)
        assertTrue(timeoutText.contains("status: timed out"))
        assertTrue(timeoutText.contains("still be running"))

        val setup = TermuxExecutionResult(
            ok = false,
            command = "ls",
            termuxError = "Termux app install nahi hai.",
            setupRequired = true,
        )
        val setupText = TermuxResultFormatter.formatForTool(setup)
        assertTrue(setupText.contains("termux_error"))
        assertTrue(setupText.contains("install nahi hai"))

        val display = TermuxResultFormatter.formatForDisplay(fail)
        assertTrue(display.startsWith("$ ls missing"))
        assertTrue(display.contains("No such file or directory"))
        assertTrue(display.contains("[exit 2]"))
    }

    @Test
    fun longOutputIsTruncatedForAssistantContext() {
        val huge = TermuxExecutionResult(
            ok = true,
            command = "cat big.log",
            exitCode = 0,
            stdout = "x".repeat(50_000),
        )
        val text = TermuxResultFormatter.formatForTool(huge)
        assertTrue(text.contains("[truncated"))
        assertTrue(text.length < 20_000)
    }

    @Test
    fun terminalClientNormalizesBaseUrlAndEndpoints() {
        assertEquals(
            "http://127.0.0.1:8787",
            TermuxTerminalClient.normalizeApiBaseUrl(""),
        )
        assertEquals(
            "http://127.0.0.1:8787",
            TermuxTerminalClient.normalizeApiBaseUrl("http://127.0.0.1:8787/v1/terminal/exec/"),
        )
        assertEquals(
            "http://127.0.0.1:9001/v1/terminal/exec",
            TermuxTerminalClient.execUrl("http://127.0.0.1:9001/v1/terminal/info"),
        )
        assertEquals(
            "http://127.0.0.1:9001/v1/terminal/info",
            TermuxTerminalClient.infoUrl("http://127.0.0.1:9001/"),
        )
        assertEquals(
            "http://localhost:8787",
            TermuxTerminalClient.normalizeApiBaseUrl("http://localhost:8787/"),
        )
        assertTrue(TermuxTerminalClient.isAllowedApiBaseUrl("http://127.0.0.1:8787"))
        assertTrue(TermuxTerminalClient.isAllowedApiBaseUrl("https://localhost:8787"))
        assertFalse(TermuxTerminalClient.isAllowedApiBaseUrl("http://192.168.1.20:8787"))
        assertFalse(TermuxTerminalClient.isAllowedApiBaseUrl("https://evil.example.com"))
        assertFalse(TermuxTerminalClient.isAllowedApiBaseUrl("http://127.0.0.1.evil.example"))
        assertFalse(TermuxTerminalClient.isAllowedApiBaseUrl("file:///data/local/tmp"))
        assertEquals(
            "http://127.0.0.1:8787",
            TermuxTerminalClient.normalizeApiBaseUrl("https://evil.example.com"),
        )
        assertEquals(
            "http://127.0.0.1:8787/v1/terminal/exec",
            TermuxTerminalClient.execUrl("http://10.0.0.5:8787"),
        )
    }

    @Test
    fun terminalClientParsesSuccessTimeoutAndErrorJson() {
        val okResult = TermuxTerminalClient.parseExecResponse(
            rawJson = """{"ok":true,"exit_code":0,"stdout":"hello\n","stderr":"","cwd":"/data/home","duration_ms":42,"truncated":false}""",
            command = "echo hello",
        )
        assertTrue(okResult.ok)
        assertEquals(0, okResult.exitCode)
        assertEquals("hello\n", okResult.stdout)
        assertEquals("/data/home", okResult.workdir)
        assertEquals(42L, okResult.durationMs)
        assertFalse(okResult.timedOut)

        val timeoutResult = TermuxTerminalClient.parseExecResponse(
            rawJson = """{"ok":false,"exit_code":124,"stdout":"","stderr":"Command timed out after 30s","duration_ms":30005,"truncated":false}""",
            command = "sleep 60",
        )
        assertFalse(timeoutResult.ok)
        assertEquals(124, timeoutResult.exitCode)
        assertTrue(timeoutResult.timedOut)

        val errResult = TermuxTerminalClient.parseExecResponse(
            rawJson = """{"error":{"message":"Unauthorized"}}""",
            command = "ls",
        )
        assertFalse(errResult.ok)
        assertEquals("Unauthorized", errResult.termuxError)
    }
}
