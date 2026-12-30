# Reetu2.0 — Termux Terminal (Sanctioned RUN_COMMAND API)

Reetu2.0 can run shell commands inside the **Termux app's own unprivileged sandbox** through Termux's official `com.termux.RUN_COMMAND` intent API. It never uses root, `su`, ADB, Shizuku, Rish, accessibility gestures, or hidden/privileged Android APIs.

## User setup (one-time)

1. Install **Termux v0.109+** from F-Droid or GitHub (the Play Store build is outdated and unsupported).
2. In Termux open the shell and run:

   ```bash
   mkdir -p ~/.termux && grep -qx 'allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps=true' >> ~/.termux/termux.properties; termux-reload-settings
   ```

3. Grant Reetu2.0 the Termux permission: **Android Settings → Apps → Reetu2 → Permissions → Additional permissions → "Run commands in Termux environment"**.
4. Verify in **Reetu2 Settings → System Guardian → Developer Tools → Termux Terminal**. The setup card shows all three checks honestly (Termux installed, Reetu2 permission granted, RunCommandService available).

If any requirement is missing, Reetu2.0 stops with a clear setup instruction — it never pretends a command ran.

## Using it

### Assistant (REET AI / JARVIS AI)

The `run_terminal` tool is exposed to the LLM tool loop and Gemini Live:

```json
{"tool": "run_terminal", "args": {"command": "ls -la", "workdir": "~", "timeout_sec": "30"}}
```

- Risk tier: **T2_CONFIRM** — every assistant command asks for explicit confirmation first ("`ls -la` Termux me chalau?").
- Confirmation executes only after `haan` / `yes` (existing ActionGate flow).
- Works in chat and voice (Gemini Live) through the same action gate + tool gate + agent-mode policy.
- Not available in **Research Agent** mode.

### Manual terminal screen

**Settings → System Guardian → Developer Tools → Termux Terminal** has a manual command box, working-directory field, 30-second timeout, run button, and selectable output panel (`stdout`, `stderr`, exit code). Manual commands still pass the same safety policy.

## Optional local HTTP Terminal API

Reetu2.0 runs a dual-transport client (`terminal/TermuxTerminalClient.kt`):

1. **Local HTTP Terminal API** (preferred in `auto` mode): `POST /v1/terminal/exec` and `GET /v1/terminal/info` served by `reetu2/backend/reet_proxy.py --terminal-only` on `127.0.0.1:8787`. This returns synchronous stdout/stderr/exit code, which is more reliable than waiting on Termux broadcasts.
2. **Termux `RUN_COMMAND`** (fallback): used automatically when the HTTP API is offline/not configured, or always in `run_command` mode. In `http_api` mode an offline API is reported honestly with setup instructions.

Start it inside Termux (or AntiGem):

```bash
REET_CLIENT_TOKEN="$(python3 -c 'import secrets; print(secrets.token_hex(16))')" bash scripts/start-termux-api.sh
```

- If no token is passed, the script generates a random 32-hex-character token per run and prints it once. The server refuses to start terminal routes without a non-empty bearer token.
- The Android client only accepts `http://localhost`, `http://127.0.0.1` (or `https://` on those loopback hosts); any other URL is rejected so the bearer token never leaves the device.
- Both client and server enforce the same safety policy (root/ADB/Shizuku/system tampering refused) and a server-side workdir allowlist (`~`, Termux home, Termux tmp, `/sdcard`, `/storage/emulated/0`), with real-path resolution to block traversal/symlink escapes.
- The token is stored encrypted via `SecretsStore` (`KEY_TERMINAL_TOKEN`) and typed into **Settings → System Guardian → Developer Tools → Termux Terminal**.

## Implementation

| File | Purpose |
| --- | --- |
| `terminal/TermuxCommandPolicy.kt` | Pure-Kotlin command/workdir/timeout validation and blocked-command policy. |
| `terminal/TermuxCommandExecutor.kt` | Official `RUN_COMMAND` intent, scoped `PendingIntent`, result wait/timeout, setup status, honest error mapping. |
| `terminal/TermuxResultFormatter.kt` | Formats exit code/stdout/stderr/timeout/setup error for the assistant tool and manual screen. |
| `terminal/TermuxResultReceiver.kt` (in executor file) | Manifest-registered `exported=false` receiver for Termux result bundles. |
| `ui/settings/TermuxTerminalScreen.kt` | Developer Tools screen with setup checks and terminal UI. |
| `ai/ToolCatalog.kt`, `ai/ActionGate.kt`, `phone/PhoneControlManager.kt` | `run_terminal` tool declaration, safety gate, confirmation prompt, execution bridge. |
| `AndroidManifest.xml` | `com.termux.permission.RUN_COMMAND`, `<queries>` package `com.termux`, non-exported result receiver. |

### Termux API contract used

- Service: `com.termux/.app.RunCommandService`
- Action: `com.termux.RUN_COMMAND`
- Extras: `RUN_COMMAND_PATH=$PREFIX/bin/bash`, `RUN_COMMAND_ARGUMENTS=["-lc", command]`, `RUN_COMMAND_WORKDIR`, `RUN_COMMAND_BACKGROUND=true` (captures separate stdout/stderr/exit code), `RUN_COMMAND_SESSION_ACTION=0`, `RUN_COMMAND_COMMAND_LABEL`, `RUN_COMMAND_COMMAND_DESCRIPTION`, `RUN_COMMAND_PENDING_INTENT` (mutable + one-shot on Android 12+ so Termux can return the fill-in result).
- Result: `Bundle` extra `result` with `stdout`, `stderr`, `exitCode`, `err`, `errmsg`, `stdout_original_length`, `stderr_original_length`.
- Starting the service uses `ContextCompat.startForegroundService` because Termux's `RunCommandService` calls `startForeground()` in `onCreate`.

## Safety policy

- All workdirs resolve inside Termux home (`~`, `~/subdir`, `/data/data/com.termux/files/home/...`), Termux prefix temp, `/sdcard`, or `/storage/emulated/0`; `..` traversal is rejected.
- Command max length 4,000 chars; NUL/control chars rejected; timeout clamped 5–120 s (default 30 s).
- Blocked before reaching Termux:
  - root/su escalators: `su`, `sudo`, `tsu`, `magisk`, `supersu`, `ksu`
  - ADB/Shizuku/Rish: `adb`, `shizuku`, `rish`
  - privileged package/activity/settings/appops/device-policy shell controls
  - system partition remount, system/vendor/product/data-system/ADB/block-device writes
  - `reboot`/`shutdown`/`poweroff`, `fastboot`, `mkfs`, `fdisk`, `parted`, `setenforce`
  - `rm -rf /`, `rm -rf /*`, raw block-device `dd`
- Every assistant `run_terminal` call also passes `ActionGate` (T2 confirmation) and the active agent's tool/permission profile.
- Output returned to the model is capped at 12,000 chars; UI transcript capped at 24,000 chars. Termux itself truncates oversized stdout/stderr around 100 KB combined and reports original lengths.
- Timeouts are reported honestly: the command may still be running in Termux because `RUN_COMMAND` has no remote kill API.

## Tests

`TermuxTerminalTests` covers:
- tool catalog entry, T2 confirmation prompt, AgentPolicy visibility
- workdir normalization, timeout clamping, invalid inputs
- blocked root/ADB/Shizuku/system/security commands via both policy and `ActionGate`
- legitimate commands (`ls`, `python`, `pkg install`, `git status`, `curl`, `termux-info`) remaining allowed but confirmation-gated
- result formatting for success, non-zero exit, timeout, setup error, truncation
