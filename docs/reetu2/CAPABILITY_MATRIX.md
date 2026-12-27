# Reetu2.0 (`com.reet.reetu2`) Phone Control Capability Matrix & `reet-ai` Audit

> **Later implementation note (2026-12-25, v2.0.28):** This document audits the old `reet-ai/` baseline. In shipped Reetu2.0, Android device `TextToSpeech` and the manifest `TTS_SERVICE` query have been removed; voice uses Free Pro Female Voice (free Edge neural Hindi+English female voices, default professional Swara at 1.0× pitch) with optional ElevenLabs/Fish Audio and honest error reporting; the default AI model is keyless Free AI (`free::openai-fast`). The Home HUD is minimal: pure black canvas, top-left `Reet Ai` wordmark (opens Chat), top-right Settings gear, and one large real-time OpenGL ES 3.0 3D golden-orange particle core (4,200 particles, organic asymmetric shape, 360° X/Y/Z rotation, live mic RMS + TTS `Visualizer` waveform/FFT reactivity, adaptive quality, smooth idle return); errors/banners use transient `Toast`s and `ConfirmSheet` stays. The floating orb overlay renders a compact 3D-projected subset of the same geometry on native Canvas. Obsolete quick chips, permission health pill, state label, transcript line, mic button and ring renderer were removed.

> **Later implementation note (2026-12-27, v2.0.49):** Realme/ColorOS built-in apps (Music, Camera, Calendar, Contacts, Phone, Email, Files, Settings) expose no public MCP or direct third-party automation APIs, and Android 17 + EMI Device Owner blocks ADB/Shizuku/root. Reetu2.0 therefore uses sanctioned on-device paths: `NotificationListenerService` + `MediaSessionManager`/`MediaController` for active music control/now-playing, `MediaStore`/SAF for files, `CalendarContract` read/write with intent fallback, `ContactsContract` read/write (T2-confirmed `add_contact`), compose-only email/SMS/WhatsApp intents, standard camera/settings/app-launch intents, and AccessibilityService only as a play/click fallback. Jarvis Mode (`jarvisModeEnabled`, voice/typed "Jarvis mode on/off"), automatic provider/model failover with cooldown (`ProviderCooldownTracker`), delivered voice/tool specs (54 tools) and Jarvis HUD intro/room/orb are shipped in 2.0.49; see `DELIVERY_REPORT.md`. Device-specific behavior of Realme Music/camera remains **[Uncertain — verify on unit]** and reports honest errors when an app provides no media session or API.

- **Target Hardware & OS:** Realme `RMX5120` (Realme 16 Pro 5G), Android 17 / ColorOS (Realme UI), **non-rooted**.
- **Enterprise / EMI Lock Constraint:** Active EMI Device Owner (`zz.zzz.zzzz` / ActiveManager) sets `UserManager.DISALLOW_DEBUGGING_FEATURES` (`no_debugging_features`), permanently blocking Developer Options, USB/Wireless ADB, Shizuku, and root.
- **Audited Baseline (`reet-ai/`):** Package `com.reet.ai`, `minSdk = 33`, `targetSdk = 36`, `compileSdk = 36` (`reet-ai/app/build.gradle.kts:21-27`).
- **Verification Standard:** All file paths, symbols, line numbers, and Android API constants are verified directly against `reet-ai/` sources and Android documentation. Unverified runtime behavior on the physical `RMX5120` or under `zz.zzz.zzzz` policy is explicitly marked **[Uncertain — verify on unit]**.

---

## 1. Code Audit of Existing `reet-ai` Phone, Voice & Backend Stack

### 1.1 Audited Files & Structure Discrepancy Note
- **Inspected Kotlin/XML sources:** `AndroidManifest.xml`, `app/build.gradle.kts`, `res/xml/reet_accessibility_service.xml`, `res/xml/device_admin_policies.xml`, `phone/PhoneControlManager.kt`, `phone/ReetAccessibilityService.kt`, `phone/PermissionHub.kt`, `phone/ReetFloatingPetService.kt`, `phone/ReetDeviceAdminReceiver.kt`, `phone/ReetQuickTileService.kt`, `ai/PhoneActionProtocol.kt`, `ai/ChatEngine.kt`, `ai/AudioTranscriber.kt`, `ai/MemoryEngine.kt`, `voice/SpeechInput.kt`, `voice/TtsPlayer.kt`, `voice/NeuralTtsClient.kt`, `vm/ChatViewModel.kt`, `vm/SettingsViewModel.kt`, `ui/settings/SpecialFeaturesPage.kt`, `ui/voice/VoiceModeScreen.kt`, `core/Models.kt`.
- **Backend path discrepancy:** The prompt references `backend/reet_backend/*.py`, which **does not exist** in this repository. The actual backend lives at `reet-ai/backend/` (`reet_proxy.py`, `test_reet_proxy.py`, `providers.example.json`). Note also that root `android-app/` (`com.reet.assistant`) is a separate legacy project containing `ShizukuBridgePlugin.kt`, which cannot run on this phone.

### 1.2 Component-by-Component Findings (What Works vs Gaps/Bugs)

#### A. `phone/PhoneControlManager.kt` (701 lines)
- **What works:**
  - `openApp()` (`L208-236`) resolves aliases (`APP_ALIASES`), system Settings (`ACTION_SETTINGS`), Camera (`MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA`), or installed launcher packages via `PackageManager.queryIntentActivities(ACTION_MAIN/CATEGORY_LAUNCHER)` + `APP_PACKAGES` fallback (`L622-640`).
  - `toggleFlashlight()` (`L407-421`) checks `CAMERA` permission and `FLASH_INFO_AVAILABLE`, then toggles `CameraManager.setTorchMode()`.
  - `adjustVolume()` (`L355-389`) controls `STREAM_MUSIC`, `STREAM_RING`, `STREAM_ALARM`, `STREAM_NOTIFICATION` with percent or `ADJUST_RAISE`/`LOWER`/`MUTE`/`UNMUTE`.
  - `setAlarm()` (`L446-457`), `setTimer()` (`L459-468`), `createCalendarEvent()` (`L470-494`), `openDialer()` (`L496-501`), `callNumber()` (`L503-513`), `composeSms()` (`L528-536`), `findContact()` (`L548-573`), `getDeviceStatus()` (`L583-609`), and `openUrlOrSearch()` (`L611-620`) use standard public Android APIs/intents.
- **Concrete bugs & gaps:**
  1. **`set_dnd` protocol inversion (`ChatEngine.kt:326` vs `PhoneControlManager.kt:183-186`):** `ChatEngine` instructs the LLM to emit `set_dnd {"mode": "all|priority|none"}`, while `execute()` ignores `args["mode"]` and evaluates `args["enabled"]?.equals("false", ignoreCase = true) != true`. Calling `set_dnd {"mode": "all"}` to turn DND off leaves `enabled == null`, turning DND **ON** instead. `INTERRUPTION_FILTER_NONE` is also never handled.
  2. **`close_app` lies on Android 14+ (`L238-254`):** Calling `closeApp("Instagram")` invokes `ActivityManager.killBackgroundProcesses("com.instagram.android")` (`L248`). Since Android 14 (API 34), `killBackgroundProcesses()` only affects the caller's own package and silently ignores other apps (`targetSdk = 36`), yet returns `"Sent background close for Instagram..."`.
  3. **ColorOS dim brightness bug (`L396-403`):** `adjustBrightness()` maps percentage to `0..255` (`(clampedPct * 255) / 100`). Many ColorOS/Realme panels use 11-bit (`0..2047`) or 12-bit (`0..4095`) scales, causing "100% brightness" to render at ~6–12% backlight.
  4. **Settings routing bugs (`L429, L436`):** `openSettingsPanel("dnd")` opens `ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS` (the permission grant page) instead of `ACTION_ZEN_MODE_PRIORITY_SETTINGS` or `ACTION_SOUND_SETTINGS`. `openSettingsPanel("notif")` opens `ACTION_NOTIFICATION_LISTENER_SETTINGS` instead of `ACTION_APP_NOTIFICATION_SETTINGS`. `Settings.Panel.ACTION_NFC` is omitted.
  5. **Android 15+ DND behavioral shift (`L521-524`):** At `targetSdk = 36`, `NotificationManager.setInterruptionFilter()` creates/toggles an app-scoped implicit `AutomaticZenRule` merged via most-restrictive-wins ("Modes"); it cannot disable user-enabled DND.
  6. **YouTube & WhatsApp fragility (`L271-305`, `L538-546`, `L642-666`):** `fetchTopYouTubeVideoId()` scrapes YouTube desktop HTML with regex; `openWhatsAppChat()` uses `https://wa.me/$digits` without `setPackage("com.whatsapp")` or E.164 country-code normalization.
  7. **Fragile error detection (`L668-695`):** `isFailureMessage()` matches 21 hardcoded English string prefixes to infer `ok = false` instead of returning a structured result type.
  8. **Missing settings/media capabilities:** No rotation lock (`ACCELEROMETER_ROTATION`), no screen timeout (`SCREEN_OFF_TIMEOUT`), no ringer mode (`RINGER_MODE_VIBRATE`/`SILENT`), no Quick Settings tile automation, and `controlMedia()` (`L339-353`) uses blind `dispatchMediaKeyEvent()` rather than `MediaSessionManager`.

#### B. `phone/ReetAccessibilityService.kt` (457 lines) & `res/xml/reet_accessibility_service.xml`
- **What works:** Declares `canRetrieveWindowContent="true"`, `canPerformGestures="true"`, `flagReportViewIds`, and `flagRetrieveInteractiveWindows`. Implements `readCurrentScreen()` (50-node bounded DFS to depth 16, caches `lastIndexedCoords`), `clickByText()`, `tapNodeByIndex()`, `tapCoordinates()`, `tapRegion()`, `swipeDirection()`, `swipeGesture()`, `scrollScreen()`, `typeIntoActiveField()` (`ACTION_SET_TEXT`), `pressSendOrEnter()` (`ACTION_IME_ENTER` + `"Send"/"Search"/"Go"/"Done"/"Submit"` fallback), `dismissRecentsCard()`, and `performGlobal()` (`BACK`, `HOME`, `RECENTS`, `NOTIFICATIONS`, `QUICK_SETTINGS`, `TAKE_SCREENSHOT`, `LOCK_SCREEN`, `POWER_DIALOG`).
- **Concrete gaps:**
  - Queries only `svc.rootInActiveWindow` (`L74, L165, L210`), ignoring `svc.windows` even though `flagRetrieveInteractiveWindows` is enabled (misses overlays, system dialogs, IME windows, and split-screen panes).
  - Lacks `ACTION_LONG_CLICK`, `ACTION_PASTE`, and `GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN`.
  - `typeIntoActiveField()` uses `ACTION_SET_TEXT`, which **replaces** existing text and fails in some WebViews/custom inputs where `ACTION_PASTE` works.
  - `clickByText()` (`L166-172`) selects the first substring match without filtering out zero-bounds/hidden nodes; `dispatchGesture()` passes `null` for `GestureResultCallback` (`L120, L351`); `dismissRecentsCard()` hardcodes vertical swipe `(0.5w, 0.58h -> 0.10h)`.

#### C. `phone/PermissionHub.kt` (203 lines) & `ui/settings/SpecialFeaturesPage.kt` (1127 lines)
- **What works:** Computes live 16-flag `PermissionSnapshot` (`L18-59`) using `Settings.canDrawOverlays()`, `Settings.System.canWrite()`, `PowerManager.isIgnoringBatteryOptimizations()`, `NotificationManager.isNotificationPolicyAccessGranted`, `AppOpsManager.OPSTR_GET_USAGE_STATS`, `Environment.isExternalStorageManager()`, `ReetDeviceAdminReceiver.isAdminActive()`, and `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`.
- **Concrete bugs & gaps:**
  - Prompts/tracks **8 permissions unused anywhere in `reet-ai`** (see Section 1.4).
  - Opens `ACTION_NOTIFICATION_LISTENER_SETTINGS` (`L153`), **yet no `NotificationListenerService` exists in `reet-ai`**, so the app does not appear in Notification Access settings.
  - `openUsageAccessSettings()` (`L174-181`) attaches `Uri.parse("package:...")` without `runCatching` fallback (throws `ActivityNotFoundException` on some OEMs).
  - Missing checks/guides for `AlarmManager.canScheduleExactAlarms()`, `RoleManager.ROLE_ASSISTANT`, ColorOS **Allow restricted settings** (3-dot menu for sideloaded APKs), **Allow auto-launch**, and **Recents Padlock**.

#### D. `phone/ReetFloatingPetService.kt` (584 lines), `ReetDeviceAdminReceiver.kt` (53 lines) & `ReetQuickTileService.kt` (48 lines)
- **Floating Pet (`ReetFloatingPetService.kt`):** Runs a `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` (`L174`) overlay orb (`TYPE_APPLICATION_OVERLAY`, `FLAG_NOT_FOCUSABLE`). Bug: `onStartCommand()` calls `ensureForegroundNotification()` (`L77`) before checking `ACTION_STOP`, briefly starting foreground state right before `stopSelf()`. Also, `FLAG_NOT_FOCUSABLE` means the overlay cannot capture focus for `ClipboardManager` reads or host inline text/voice input without launching `MainActivity`.
- **Device Admin (`ReetDeviceAdminReceiver.kt`):** `lockScreen()` tries `dpm.lockNow()` before `GLOBAL_ACTION_LOCK_SCREEN` (`L41-50`). `dpm.lockNow()` can disable biometric (fingerprint/face) unlock on the next unlock; `GLOBAL_ACTION_LOCK_SCREEN` preserves biometrics.
- **Quick Tile (`ReetQuickTileService.kt`):** Properly uses `PendingIntent` + `startActivityAndCollapse(pi)` on API 34+ (`L31-42`) to open Voice Mode.

#### E. `ai/PhoneActionProtocol.kt` (357 lines), `ai/ChatEngine.kt` (396 lines) & `vm/ChatViewModel.kt` (1051 lines)
- **Protocol & prompt:** `ChatEngine.kt` relies on prompt-injected `[[REET_ACTION: {...}]]` tags instead of native tool-calling, omits `create_calendar_event` from the system prompt (`L306-333`), and specifies the wrong schema for `set_dnd` (`L326`). `PhoneActionProtocol.parseActionJson()` (`L96-128`) uses regex that only parses flat string/number/boolean `args`.
- **Direct command coverage:** `matchDirectCommand()` (`L171-356`) covers ~15 command families in EN/HI/Hinglish, but lacks direct patterns for calls, SMS, WhatsApp, alarms, timers, rotation, timeout, NFC, Wi-Fi/BT panels, and notifications.
- **Multi-step agent exit bug (`ChatViewModel.kt:714-720`):** After executing tools, `ChatViewModel` only loops to the next LLM observation step if a tool was in `{"read_screen", "list_apps", "wait"}` OR `PhoneActionProtocol.looksMultiStepPrompt()` matches hardcoded connectors (`" and "`, `" aur "`, `" then "`, etc.). A prompt like `"WhatsApp pe Rahul ko hi bhejo"` has no connector word, so the loop exits immediately after opening WhatsApp without tapping Send.

#### F. `voice/{SpeechInput.kt, TtsPlayer.kt, NeuralTtsClient.kt}` & `ai/AudioTranscriber.kt`
- **`SpeechInput.kt` (106 lines):** Main-thread `SpeechRecognizer` wrapper for single-shot voice capture (`onPartial`, `onFinal`). Missing `<queries>` for `RecognitionService` in `AndroidManifest.xml`, missing `SpeechRecognizer.createOnDeviceSpeechRecognizer()` fallback (API 31+), and no continuous/wake-word loop.
- **`TtsPlayer.kt` (209 lines) & `NeuralTtsClient.kt` (242 lines):**
  - **Privacy & uptime risk:** `TtsProviderType.EDGE_FREE` (the default in `Models.kt:236`) sends every spoken assistant reply unauthenticated to a public third-party Hugging Face Space (`https://innoai-edge-tts-text-to-speech.hf.space/gradio_api/call/tts_interface`, `NeuralTtsClient.kt:76`). If offline or rate-limited, `TtsPlayer` falls back to Android `TextToSpeech` (`TtsPlayer.kt:98`).
  - **Android 11+ TTS visibility gap:** Missing `<intent><action android:name="android.intent.action.TTS_SERVICE" /></intent>` in `<queries>` can prevent local `TextToSpeech` engine discovery.
- **`AudioTranscriber.kt` (177 lines):** Clean Whisper `/audio/transcriptions` client (OpenAI `whisper-1` / Groq `whisper-large-v3-turbo`), but currently only wired to file attachments (`ChatViewModel.addAttachments`), not live voice input.

#### G. `reet-ai/backend/reet_proxy.py` (847 lines) & `test_reet_proxy.py` (523 lines)
- **What exists:** Dependency-free Python stdlib `ThreadingHTTPServer` providing OpenAI SSE passthrough, Gemini/Anthropic SSE translation (`/v1/chat/completions`), persistent JSON memory sync (`/v1/memories`), per-token/IP rate limiting, and comprehensive unit/integration tests (`test_reet_proxy.py`).
- **Gaps:** No phone-control, push, or webhook endpoints. `join_text_parts()` (`L254-263`) drops non-text `image_url` parts silently when translating to Gemini/Anthropic. Default bind is `127.0.0.1:8787` (`L811-812`). Also note `reet-ai/README.md` Section 7 erroneously states cloud sync is unwired, though `CloudMemorySync.kt` implements RTDB, Firestore REST, and `/v1/memories`.

### 1.3 `AndroidManifest.xml` Permission Audit

| Declared Permission (`reet-ai/app/src/main/AndroidManifest.xml`) | Actually Used? | Reetu2.0 Action |
| --- | --- | --- |
| `RECORD_AUDIO`, `CAMERA`, `READ_CONTACTS`, `CALL_PHONE`, `POST_NOTIFICATIONS` | **Yes** | Keep (`CALL_PHONE` optional if preferring `ACTION_DIAL`). |
| `SYSTEM_ALERT_WINDOW`, `WRITE_SETTINGS`, `ACCESS_NOTIFICATION_POLICY` | **Yes** | Keep for overlay, brightness/rotation/timeout, DND rules. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `WAKE_LOCK`, `USE_BIOMETRIC` | **Yes** | Keep for overlay pet & biometric app lock. |
| `com.android.alarm.permission.SET_ALARM`, `READ_MEDIA_IMAGES`, `READ_MEDIA_AUDIO`, `INTERNET`, `ACCESS_NETWORK_STATE` | **Yes** | Keep. |
| `KILL_BACKGROUND_PROCESSES` (`L12`) | **Dead on API 34+** | **Remove** (only kills caller's own package since Android 14). |
| `MANAGE_EXTERNAL_STORAGE` (`L30`) | **Unused** | **Remove** (`MediaSaver` uses scoped `MediaStore`). |
| `BLUETOOTH_CONNECT` (`L20`), `ACCESS_FINE_LOCATION` (`L23`), `ACCESS_COARSE_LOCATION` (`L24`), `ACCESS_WIFI_STATE` (`L25`), `CHANGE_WIFI_STATE` (`L26`) | **Unused** | **Remove** unused Wi-Fi/Location permissions; keep `BLUETOOTH_CONNECT` only if calling `ACTION_REQUEST_ENABLE` or reading BT metadata. |
| `SCHEDULE_EXACT_ALARM` (`L27`), `PACKAGE_USAGE_STATS` (`L33`) | **Unused** | **Wire** in P1/P2 (`AlarmManager` / `UsageStatsManager`) or remove until needed. |

### 1.4 Keep vs Replace/Fix Summary for Reetu2.0 (`com.reet.reetu2`)

| Component | Decision | Target Change in `com.reet.reetu2` |
| --- | --- | --- |
| `PhoneActionProtocol` fast-path | **Keep & Expand** | Keep bilingual regex fast-path; expand to calls, SMS, WhatsApp, alarms, rotation, timeout, panels. Replace `parseActionJson` with native tool calling / strict `org.json`. |
| `PhoneControlManager` | **Replace / Split** | Split into domain executors (Settings, Comms, Media, Apps, Accessibility); fix `set_dnd`, brightness scaling, `close_app` truthfulness, WhatsApp E.164 normalization, structured `ToolResult`. |
| `ReetAccessibilityService` | **Keep & Harden** | Add `windows` multi-window scan, `ACTION_LONG_CLICK`, `ACTION_PASTE`, visibility/clickable checks, `GestureResultCallback`, and ColorOS Quick Settings tile clicker. |
| `PermissionHub` & `SpecialFeaturesPage` | **Keep & Prune** | Remove dead permissions; add `NotificationListenerService`, `canScheduleExactAlarms()`, `RoleManager`, and ColorOS Restricted-Settings + Autostart onboarding. |
| `ReetDeviceAdminReceiver` | **Demote Optional** | Use `GLOBAL_ACTION_LOCK_SCREEN` first to preserve fingerprint unlock; keep Device Admin as optional fallback. |
| `ReetFloatingPetService` & `ReetQuickTileService` | **Keep & Upgrade** | Fix `ACTION_STOP` FGS start; tap orb to open focusable inline voice bar (Android 15 visible-overlay BAL + foreground clipboard access). |
| `SpeechInput` / `TtsPlayer` / `NeuralTtsClient` | **Replace Default** | Add `<queries>`, `createOnDeviceSpeechRecognizer` + `AudioRecord` Whisper fallback; remove public HF Gradio Space as default TTS. |
| `reet_proxy.py` | **Keep** | Keep as optional stateless LLM/Memory proxy; fix multimodal part forwarding if needed. |

### 1.5 Existing Tool-Surface Drift (`ChatEngine` Prompt vs `PhoneActionProtocol` vs `PhoneControlManager`)

| Tool Name | `PhoneControlManager.execute()` Args | `ChatEngine.kt` Prompt (`L307-332`) | `PhoneActionProtocol.matchDirectCommand()` | Status / Drift Issue |
| --- | --- | --- | --- | --- |
| `open_app`, `list_apps` | `app`/`name`, `filter` | Listed (`L307, L309`) | `open_app` only | Works; missing `<queries>` for target apps if not `MAIN/LAUNCHER`. |
| `close_app` | `app`/`name` | Listed (`L308`) | Yes (`L330-338`) | **Broken for named apps on API 34+** (`killBackgroundProcesses` is self-only). |
| `play_youtube`, `play_spotify` | `query`/`song` | Listed (`L310-311`) | Yes (`L188-215`) | YouTube HTML regex scraping (`L642-666`) is brittle. |
| `read_screen`, `tap_text`, `tap_node`, `tap_xy`, `tap_region` | `text`, `index`, `x`/`y`, `region` | Listed (`L312-316`) | `read_screen`, `tap_xy`, `tap_text`, `"touch screen"` | `tap_text` matches invisible/first node; no `long_press` tool. |
| `scroll`, `swipe` | `direction`, `x1,y1,x2,y2` | Listed (`L317-318`) | `scroll` only (`swipe up/down` maps to `scroll`) | Works (`rootInActiveWindow` only). |
| `type_text`, `press_send` | `text`, `submit` | Listed (`L319-320`) | Yes (`L267-282`) | Overwrites text (`ACTION_SET_TEXT`); lacks `ACTION_PASTE` fallback. |
| `global_action`, `lock_device` | `action` / none | Listed (`L321-322`, omits `power_dialog`) | Yes (`L218-229`) | Prefer `GLOBAL_ACTION_LOCK_SCREEN` over `dpm.lockNow()`. |
| `toggle_flashlight` | `enabled` | Listed (`L323`) | Yes (`L285-290`) | Works with `CAMERA` perm; needs QS tile fallback if camera busy. |
| `set_volume` | `stream`, `action`, `percent` | Listed (`L324`, omits `notification` stream) | Yes (`L296-309`, media only) | Missing `STREAM_VOICE_CALL` and `ringerMode` (`SILENT`/`VIBRATE`). |
| `set_brightness` | `percent` | Listed (`L325`) | Yes (`L291-295`) | **Dim bug on ColorOS** (hardcoded `0..255` instead of `2047`/`4095`). |
| `set_dnd` | `enabled` (`true\|false`) | **Mismatch:** `{"mode": "all\|priority\|none"}` (`L326`) | Yes (`L310-315`, `enabled`) | **Inversion bug:** LLM `{"mode":"all"}` turns DND **ON**; breaks at `targetSdk >= 35`. |
| `media_control` | `command` | Listed (`L327`) | Yes (`L316-327`) | Uses blind `dispatchMediaKeyEvent` instead of `MediaSessionManager`. |
| `open_settings` | `panel` | Listed (`L328`) | Partial (`L340-346`, omits `dnd`, `notifications`, `apps`) | `"dnd"` & `"notif"` open permission screens instead of settings pages; no `ACTION_NFC`. |
| `set_alarm`, `set_timer` | `hour`/`minute`/`seconds`, `message` | Listed (`L329-330`) | None | Works in foreground; `EXTRA_SKIP_UI` blocked from background (BAL). |
| `create_calendar_event` | `title`, `hour`, `minute`, `days_from_today`, `description` | **Omitted from prompt** | None | Implemented in `PhoneControlManager.kt:173`, unreachable by LLM unless guessed. |
| `dial_number`, `call_number`, `compose_sms`, `open_whatsapp`, `find_contact` | `phone`, `message`, `name` | Listed (`L331-332`) | None | Needs contact-to-action pipeline + E.164 normalization for WhatsApp. |
| `read_clipboard`, `device_status`, `open_url` | none / `url`/`query` | Listed (`L332`) | `read_clipboard`, `device_status` | `read_clipboard` fails silently when backgrounded/unfocused (Android 10+). |
| `wait`, `done` | `ms` / `summary` | Omitted | None | Internal loop primitives (`PhoneControlManager.kt:102-107`). |

---

## 2. Capability Matrix for Non-Rooted Android 17 / ColorOS (`RMX5120`, EMI DO Locked)

> **Sideloaded APK Prerequisite:** On Android 13–17, non-Play APKs are blocked by **Restricted Settings** when enabling `AccessibilityService` or `NotificationListenerService`. User flow: tap the greyed toggle → dismiss security dialog → open **Settings → Apps → App Management → Reetu2.0 → ⋮ (top-right) → Allow restricted settings** → verify PIN/biometric → return and enable.

### 2.1 Verified Command Category Matrix

| Capability | Exact Android API / Intent / Accessibility Action | Required Permission / Special Access + AOSP/ColorOS Grant Path + Deep-Link Intent | Works on This Phone? | Fallback / Notes |
| --- | --- | --- | --- | --- |
| **Brightness** | `Settings.System.putInt(cr, SCREEN_BRIGHTNESS_MODE, SCREEN_BRIGHTNESS_MODE_MANUAL)` + `putInt(cr, SCREEN_BRIGHTNESS, val)` | `WRITE_SETTINGS` (`Settings.System.canWrite()`); AOSP/ColorOS: *Modify system settings*; Intent: `Settings.ACTION_MANAGE_WRITE_SETTINGS` + `package:` URI | **Yes (ColorOS scale caveat)** | **No `Settings.Panel` exists for brightness.** ColorOS often uses `0..2047` or `0..4095` instead of `0..255` — calibrate max before scaling **[Uncertain — verify on RMX5120]**. Fallback: `Settings.ACTION_DISPLAY_SETTINGS` or QS slider gesture. (`WindowManager.LayoutParams.screenBrightness` affects own window only.) |
| **Volume & Ringer** | `AudioManager.setStreamVolume()` / `adjustStreamVolume()` (`STREAM_MUSIC`, `RING`, `ALARM`, `NOTIFICATION`); `audioManager.ringerMode` (`NORMAL`/`VIBRATE`/`SILENT`); `Settings.Panel.ACTION_VOLUME` | None for media/alarm; setting `RINGER_MODE_SILENT` may require `ACCESS_NOTIFICATION_POLICY` (`isNotificationPolicyAccessGranted`) | **Yes** | `Settings.Panel.ACTION_VOLUME` launches floating multi-stream slider overlay without leaving current app. |
| **Do Not Disturb (DND / Modes)** | `NotificationManager.setInterruptionFilter()` (Android 15+ maps to implicit `AutomaticZenRule`); explicit `addAutomaticZenRule()` / `setAutomaticZenRuleState()` | `ACCESS_NOTIFICATION_POLICY`; AOSP/ColorOS: *Do Not Disturb access*; Intent: `Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS` | **Partial (Android 15+ limit)** | At `targetSdk >= 35`, apps **cannot** turn off user/system DND globally — `setInterruptionFilter(ALL)` only disables the app's own rule (most-restrictive-wins). Fallback: `Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS` / `ACTION_SOUND_SETTINGS` or QS DND tile click. |
| **Rotation Lock** | `Settings.System.putInt(cr, ACCELEROMETER_ROTATION, 0|1)`; optional `USER_ROTATION` (`Surface.ROTATION_*`) | `WRITE_SETTINGS` (`Settings.System.canWrite()`); Intent: `Settings.ACTION_MANAGE_WRITE_SETTINGS` + `package:` URI | **Auto-rotate: Yes; `USER_ROTATION`: Partial** | `ACCELEROMETER_ROTATION` works via `WRITE_SETTINGS`. `USER_ROTATION` can be blocked/ignored by OEMs without `WRITE_SECURE_SETTINGS` **[Uncertain on ColorOS 17]**. Fallback: QS *Auto-rotate* tile tap or `ACTION_DISPLAY_SETTINGS`. |
| **Screen Timeout** | `Settings.System.putInt(cr, SCREEN_OFF_TIMEOUT, millis)` | `WRITE_SETTINGS` (`Settings.System.canWrite()`); Intent: `Settings.ACTION_MANAGE_WRITE_SETTINGS` + `package:` URI | **Yes** | ColorOS may snap arbitrary values to supported display buckets (15s, 30s, 1m, 2m, 5m, 10m, 30m) **[Uncertain on RMX5120]**. Fallback: `Settings.ACTION_DISPLAY_SETTINGS`. |
| **Flashlight** | `CameraManager.setTorchMode(cameraId, enabled)` (`FLASH_INFO_AVAILABLE`) | `CAMERA` runtime permission | **Yes** | Fails (`CameraAccessException`) if camera sensor is active elsewhere. Fallback: QS *Torch* tile via `GLOBAL_ACTION_QUICK_SETTINGS`. |
| **Wi-Fi Toggle** | **Blocked API:** `WifiManager.setWifiEnabled()` returns `false` (API 29+). **Allowed:** `Settings.Panel.ACTION_WIFI`, `Settings.Panel.ACTION_INTERNET_CONNECTIVITY`, `Settings.ACTION_WIFI_SETTINGS` | None for Panel/Settings; `AccessibilityService` (`GLOBAL_ACTION_QUICK_SETTINGS` + tap `"Wi-Fi"`) | **Panel/QS Tap: Yes; Direct API: No** | Verified `Settings.Panel.ACTION_WIFI`. EMI DO `DISALLOW_CONFIG_WIFI` would block changes if active **[Uncertain — check ActiveManager policy]**. |
| **Bluetooth Toggle** | **Blocked API:** `BluetoothAdapter.enable()`/`disable()` return `false` (`targetSdk >= 33`). **Allowed:** `BluetoothAdapter.ACTION_REQUEST_ENABLE` (enable dialog), `Settings.ACTION_BLUETOOTH_SETTINGS` | `BLUETOOTH_CONNECT` for `ACTION_REQUEST_ENABLE`; `AccessibilityService` for QS `"Bluetooth"` tile | **Dialog/QS Tap: Yes; Direct API: No** | **`Settings.Panel.ACTION_BLUETOOTH` does NOT exist.** Use `ACTION_REQUEST_ENABLE` to enable, QS tile click or `ACTION_BLUETOOTH_SETTINGS` to disable. |
| **Mobile Data Toggle** | **Blocked API:** `TelephonyManager.setDataEnabled()` requires system `MODIFY_PHONE_STATE`. **Allowed:** `Settings.Panel.ACTION_INTERNET_CONNECTIVITY`, `Settings.ACTION_DATA_USAGE_SETTINGS`, `Settings.ACTION_NETWORK_OPERATOR_SETTINGS` | System-only for API; `AccessibilityService` for QS `"Mobile data"` tile | **Panel/QS Tap: Yes; Direct API: No** | `ACTION_INTERNET_CONNECTIVITY` combines Wi-Fi, Mobile Data, and Airplane controls in one floating sheet. |
| **Hotspot / Tethering** | **Blocked API:** `startTethering()` / soft-AP APIs require `TETHER_PRIVILEGED`. **Allowed:** `Settings.ACTION_WIRELESS_SETTINGS` + QS tile tap | System-only for API; `AccessibilityService` for QS `"Personal hotspot"` tile | **QS Tap/Settings: Partial; Direct API: No** | ColorOS often places Hotspot on QS page 2 (requires horizontal swipe in QS). EMI DO may restrict via `DISALLOW_CONFIG_TETHERING` **[Uncertain]**. |
| **Airplane Mode** | **Blocked API:** `Settings.Global.AIRPLANE_MODE_ON` requires `WRITE_SECURE_SETTINGS` + system broadcast. **Allowed:** `Settings.ACTION_AIRPLANE_MODE_SETTINGS`, `Settings.Panel.ACTION_INTERNET_CONNECTIVITY` | System-only for API; `AccessibilityService` for QS tile | **Panel/QS Tap: Yes; Direct API: No** | Turning Airplane Mode ON disables network for cloud LLM/TTS/STT until toggled off. |
| **Location (GPS) Toggle** | **Blocked API:** `Settings.Secure.LOCATION_MODE` requires `WRITE_SECURE_SETTINGS`. **Allowed:** `Settings.ACTION_LOCATION_SOURCE_SETTINGS` | System-only for API (`ACCESS_FINE_LOCATION` only reads location); `AccessibilityService` for QS `"Location"` tile | **Settings/QS Tap: Yes; Direct API: No** | Runtime location permission cannot flip the master Location switch. |
| **NFC Toggle** | **Blocked API:** `NfcAdapter.enable()`/`disable()` require system perm / `WRITE_SECURE_SETTINGS`. **Allowed:** `Settings.Panel.ACTION_NFC`, `Settings.ACTION_NFC_SETTINGS` | None for Panel/Settings; `AccessibilityService` for QS tile | **Panel/QS Tap: Yes; Direct API: No** | Verified `Settings.Panel.ACTION_NFC` (`android.settings.panel.action.NFC`). Check `NfcAdapter.getDefaultAdapter(ctx) != null`. |
| **Open Apps & Visibility** | `PackageManager.queryIntentActivities(MAIN/LAUNCHER)` + `getLaunchIntentForPackage(pkg)` | `<queries>` `ACTION_MAIN` + `CATEGORY_LAUNCHER` in Manifest (API 30+) | **Yes (BAL rules apply)** | From background on Android 14–16, `startActivity` requires a visible `TYPE_APPLICATION_OVERLAY` window or `AccessibilityService` context. |
| **Close / Force-Stop Apps** | **Blocked API:** `ActivityManager.killBackgroundProcesses(pkg)` kills **own app only** (API 34+). **Allowed:** `GLOBAL_ACTION_RECENTS` + swipe card, or `ACTION_APPLICATION_DETAILS_SETTINGS` + tap *Force stop* | `AccessibilityService` (`canPerformGestures`, `canRetrieveWindowContent`) | **UI-automated: Partial; Direct API: No** | ColorOS Recents-locked apps (padlock) ignore swipe-dismissal; *App Info → Force stop* via Accessibility is slower but deterministic. |
| **A11y: Tap (Text / Node / XY)** | `AccessibilityNodeInfo.ACTION_CLICK` (API 14) on clickable ancestor; `dispatchGesture()` `StrokeDescription` (API 24) + `GestureResultCallback` | `BIND_ACCESSIBILITY_SERVICE`; ColorOS: *Allow restricted settings* (if sideloaded) → *Accessibility → Downloaded apps*; Intent: `ACTION_ACCESSIBILITY_SETTINGS` | **Yes** | Views with `accessibilityDataSensitive="yes"` (API 34+, banking/OTP) hide nodes from non-`isAccessibilityTool` services. Check both `windows` and `rootInActiveWindow`. |
| **A11y: Long Press** | `AccessibilityNodeInfo.ACTION_LONG_CLICK` (API 16) or `dispatchGesture()` stroke `>= 600ms` | Same `AccessibilityService` access | **Yes** | Missing in `reet-ai`; needed for context menus, message reactions, and app shortcuts. |
| **A11y: Scroll** | `ACTION_SCROLL_FORWARD` / `ACTION_SCROLL_BACKWARD` (API 16) + `dispatchGesture()` swipe fallback | Same `AccessibilityService` access | **Yes** | Try node action first; fall back to `dispatchGesture` swipe on WebViews/canvases. |
| **A11y: Set Text / Paste** | `ACTION_SET_TEXT` (`ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE`, API 21) or `ACTION_PASTE` (API 18) with `ClipboardManager.setPrimaryClip()` | Same `AccessibilityService` access | **Yes** | `ACTION_SET_TEXT` overwrites field text. Use clipboard + `ACTION_PASTE` for appending or custom editors that reject `ACTION_SET_TEXT`. |
| **A11y: Enter / Send** | `AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER` (API 30) + clickable button match (`Send`/`Search`/`Go`/`Done`) | Same `AccessibilityService` access | **Yes** | Chat apps like WhatsApp require clicking the Send icon (`contentDescription="Send"`). |
| **A11y: Global & Shade Actions** | `performGlobalAction()`: `BACK`, `HOME`, `RECENTS`, `NOTIFICATIONS`, `QUICK_SETTINGS`, `TAKE_SCREENSHOT` (API 28), `LOCK_SCREEN` (API 28), `POWER_DIALOG`, `TOGGLE_SPLIT_SCREEN` (API 24) | Same `AccessibilityService` access | **Yes** | `GLOBAL_ACTION_NOTIFICATIONS` pulls down the shade; `GLOBAL_ACTION_QUICK_SETTINGS` opens ColorOS Control Center. |
| **Read & Reply Notifications** | `NotificationListenerService`: `onNotificationPosted()`, `getActiveNotifications()`, `cancelNotification()`, `snoozeNotification()`, `RemoteInput.addResultsToIntent()` + `actionIntent.send()` | `BIND_NOTIFICATION_LISTENER_SERVICE`; ColorOS: *Allow restricted settings* (if sideloaded) → *Notification access*; Intent: `ACTION_NOTIFICATION_LISTENER_SETTINGS` | **Yes (Android 15 OTP redaction)** | **Android 15+ redacts OTPs** unless app holds `CompanionDeviceManager` association or system role. `RemoteInput` enables hands-free replies without opening messaging apps. |
| **Calls & Contacts** | `ContactsContract.CommonDataKinds.Phone` query; `Intent(ACTION_DIAL, "tel:...")`; `Intent(ACTION_CALL, "tel:...")` | `READ_CONTACTS` (runtime); `CALL_PHONE` (runtime) only for `ACTION_CALL` | **Yes** | Play Store restricts `CALL_PHONE` to default dialer/exempt apps; sideloaded personal APK works. ColorOS dual-SIM dialog may prompt on `ACTION_CALL`. |
| **SMS** | `Intent(ACTION_SENDTO, "smsto:...")` + `sms_body`; or `SmsManager.sendTextMessage()` | None for `ACTION_SENDTO`; `SEND_SMS` runtime perm for silent send | **Composer: Yes; Silent send: Runtime-gated** | Play Store blocks `SEND_SMS` unless default SMS handler; Android 17 delays 3rd-party SMS OTP access by 3 hours. Prefer `ACTION_SENDTO` + Accessibility *Send* or `RemoteInput`. |
| **WhatsApp Deep Links** | `Intent(ACTION_VIEW, "https://wa.me/$e164?text=...")` or `"whatsapp://send?phone=$e164&text=..."` + `setPackage("com.whatsapp")` | `<queries><package android:name="com.whatsapp"/></queries>`; `AccessibilityService` to auto-tap *Send* | **Yes** | Normalize local 10-digit numbers to E.164 (e.g., `+91`). |
| **Alarms, Timers & Calendar** | `AlarmClock.ACTION_SET_ALARM`, `ACTION_SET_TIMER`, `ACTION_SHOW_ALARMS`; `Intent(ACTION_INSERT, CalendarContract.Events.CONTENT_URI)` | `com.android.alarm.permission.SET_ALARM` (normal install perm) | **Yes (foreground only for `EXTRA_SKIP_UI`)** | BAL blocks `EXTRA_SKIP_UI=true` when launched from background without visible overlay/activity. **[Verify ColorOS Clock support for `EXTRA_SKIP_UI`.]** |
| **Media Control** | `MediaSessionManager.getActiveSessions(nlsComponent)` → `MediaController.TransportControls` (`play`/`pause`/`skipToNext`); fallback `AudioManager.dispatchMediaKeyEvent()`; `spotify:search:` / YouTube `watch?v=` | Active `NotificationListenerService` for `MediaSessionManager`; none for media keys | **Yes** | `MediaSessionManager` reports active player/track metadata and targets the exact session reliably. |
| **Web Search** | `Intent(ACTION_VIEW, "https://www.google.com/search?q=...")` or `Intent(ACTION_WEB_SEARCH)` + `SearchManager.QUERY` or in-app Tavily/Brave API | `<queries>` `VIEW https`; `INTERNET` | **Yes** | Explicit `ACTION_VIEW` URL avoids OEM search-app chooser ambiguity. |
| **Clipboard Limits** | `ClipboardManager.getPrimaryClip()` / `setPrimaryClip()` | None in Manifest; Android 10+ requires **window input focus** or **default IME** | **Foreground only; Background: Blocked** | **`AccessibilityService` does NOT bypass background clipboard read block.** Read while Reetu2.0 activity or focusable overlay holds focus. |
| **Screen Lock (Device Admin vs A11y)** | `GLOBAL_ACTION_LOCK_SCREEN` (API 28) **vs** `DevicePolicyManager.lockNow()` | `AccessibilityService` **vs** `DeviceAdminReceiver` (`<force-lock />`, Intent: `ACTION_ADD_DEVICE_ADMIN`) | **Yes (prefer A11y)** | `dpm.lockNow()` can disable biometric (fingerprint/face) unlock on next wake; `GLOBAL_ACTION_LOCK_SCREEN` preserves biometric unlock. |
| **Battery & Device Status** | `ACTION_BATTERY_CHANGED`, `BatteryManager`, `ActivityManager.getMemoryInfo()`, `StatFs`, `PowerManager.isPowerSaveMode`, `ConnectivityManager` | None (`ACCESS_NETWORK_STATE` for network state) | **Yes** | Reliable in foreground or active service. |
| **Usage Stats** | `UsageStatsManager.queryUsageStats()` / `queryEvents()` + `AppOpsManager.unsafeCheckOpNoThrow(OPSTR_GET_USAGE_STATS)` | `PACKAGE_USAGE_STATS`; AOSP/ColorOS: *Usage access*; Intent: `Settings.ACTION_USAGE_ACCESS_SETTINGS` (fallback without `package:` URI) | **Yes** | Largely redundant when `AccessibilityService` is active (`rootInActiveWindow?.packageName` detects foreground app directly). |
| **Floating Overlay** | `WindowManager.addView(..., TYPE_APPLICATION_OVERLAY)` + `Settings.canDrawOverlays()` | `SYSTEM_ALERT_WINDOW`; AOSP/ColorOS: *Display over other apps*; Intent: `Settings.ACTION_MANAGE_OVERLAY_PERMISSION` + `package:` URI | **Yes** | **Android 15+ BAL rule:** Holding `SYSTEM_ALERT_WINDOW` grants BAL/FGS exemption **only while an overlay window is visibly shown**. |
| **Exact Alarms** | `AlarmManager.setExactAndAllowWhileIdle()` + `canScheduleExactAlarms()` (Android 17 adds `OnAlarmListener` overload) | `SCHEDULE_EXACT_ALARM` (denied by default API 34+); Intent: `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM` + `package:` URI | **Yes (after user grant)** | Always guard with `canScheduleExactAlarms()` to avoid `SecurityException`; fall back to `setAndAllowWhileIdle()`. |
| **Boot Service** | `BOOT_COMPLETED` receiver → `WorkManager` / `ReetFloatingPetService` (`specialUse`) | `RECEIVE_BOOT_COMPLETED`; ColorOS **Allow auto-launch** + **Allow background activity** + `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | **Restricted (Android 15+ & ColorOS)** | **Android 15+ bans `BOOT_COMPLETED` from starting `microphone`, `camera`, `mediaPlayback`, `dataSync`, or `phoneCall` FGS.** ColorOS suppresses boot receivers unless *Allow auto-launch* is enabled. |
| **Secure/Global Settings (Shizuku / ADB / Root)** | `Settings.Secure.put*`, `Settings.Global.put*`, `WRITE_SECURE_SETTINGS`, `pm grant`, `appops set`, silent Data/Airplane/GPS/DNS/Force-stop | `WRITE_SECURE_SETTINGS`, Shizuku (`rish`), ADB, or `su` | **NO — Permanently Blocked** | **Blocked by `zz.zzz.zzzz` / ActiveManager (`no_debugging_features`).** Never rely on ADB, Shizuku, or root. |

### 2.2 Verified `android.provider.Settings` & `Settings.Panel` Constants Reference

| Group | Verified SDK Constants | Verification & Notes |
| --- | --- | --- |
| **`Settings.Panel` (API 29+)** | `ACTION_INTERNET_CONNECTIVITY`, `ACTION_WIFI`, `ACTION_VOLUME`, `ACTION_NFC` | **Only these 4 constants exist in `Settings.Panel`.** `ACTION_BLUETOOTH` does **not** exist. `ACTION_NFC` is missing from `reet-ai`. |
| **`Settings` Subpages** | `ACTION_BLUETOOTH_SETTINGS`, `ACTION_WIFI_SETTINGS`, `ACTION_WIRELESS_SETTINGS`, `ACTION_AIRPLANE_MODE_SETTINGS`, `ACTION_LOCATION_SOURCE_SETTINGS`, `ACTION_NFC_SETTINGS`, `ACTION_DATA_USAGE_SETTINGS`, `ACTION_NETWORK_OPERATOR_SETTINGS`, `ACTION_DISPLAY_SETTINGS`, `ACTION_SOUND_SETTINGS`, `ACTION_ZEN_MODE_PRIORITY_SETTINGS` (API 26+), `ACTION_BATTERY_SAVER_SETTINGS`, `ACTION_APPLICATION_DETAILS_SETTINGS`, `ACTION_APP_NOTIFICATION_SETTINGS` (`EXTRA_APP_PACKAGE`) | Always wrap `startActivity()` in `runCatching` with fallback to `Settings.ACTION_SETTINGS` in case an OEM removes or renames an activity handler. |
| **`Settings` Permission Intents** | `ACTION_ACCESSIBILITY_SETTINGS`, `ACTION_NOTIFICATION_LISTENER_SETTINGS`, `ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`, `ACTION_MANAGE_OVERLAY_PERMISSION`, `ACTION_MANAGE_WRITE_SETTINGS`, `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`, `ACTION_USAGE_ACCESS_SETTINGS`, `ACTION_REQUEST_SCHEDULE_EXACT_ALARM` (API 31+) | Test `ACTION_USAGE_ACCESS_SETTINGS` with a fallback without `Uri.parse("package:$pkg")` for OEM compatibility. |

### 2.3 Target Reetu2.0 Execution Flow (Without Shizuku, ADB, or Root)

```text
Voice / Quick Tile / Floating Pet (visible TYPE_APPLICATION_OVERLAY)
  ├──► STT: SpeechRecognizer (on-device if available) ──fallback──► AudioRecord -> Whisper
  ├──► Fast-Path (PhoneActionProtocol): unambiguous commands execute locally (<50ms)
  └──► Agentic Path (LLM Native Tool Calling): structured JSON tools + Screen/Notification context
         ├── Direct OS APIs: AudioManager, CameraManager, Settings.System (WRITE_SETTINGS),
         │                   NotificationListenerService (RemoteInput + MediaSessionManager),
         │                   AlarmManager (exact), ContactsContract, Battery/UsageStats
         ├── System Panels / Intents: Settings.Panel (WIFI, INTERNET_CONNECTIVITY, VOLUME, NFC),
         │                            ACTION_*_SETTINGS, ACTION_DIAL/CALL, ACTION_SENDTO, wa.me
         └── UI Automation Fallback (ReetAccessibilityService):
               • Multi-window scan (`windows` + `rootInActiveWindow`)
               • ColorOS Quick Settings tile toggle (`GLOBAL_ACTION_QUICK_SETTINGS`)
               • WhatsApp/SMS Send tap, Recents/App-Info Force Stop, `GLOBAL_ACTION_LOCK_SCREEN`
```

### 2.4 Summary Classification: Silent API vs Panel/Accessibility vs Impossible

| Control Tier | Capabilities in Tier | User Experience on `RMX5120` |
| --- | --- | --- |
| **Tier 1: Silent / Direct OS API** | Volume, Ringer Mode (DND perm for Silent), Flashlight (`CAMERA`), Brightness (`WRITE_SETTINGS`, calibrated scale), Auto-Rotate (`ACCELEROMETER_ROTATION`), Screen Timeout (`SCREEN_OFF_TIMEOUT`), Direct Call (`CALL_PHONE`), Contacts Query, Battery/Device Status, Usage Stats, Exact Alarms (`SCHEDULE_EXACT_ALARM`), Notification Read/Dismiss/Snooze/`RemoteInput` Reply, Media Transport (`MediaSessionManager`), Screen Lock (`GLOBAL_ACTION_LOCK_SCREEN`). | Instant voice execution with no settings UI interruption (once permissions are granted). |
| **Tier 2: System Panel / Composer Intent** | Wi-Fi / Mobile Data / Airplane (`ACTION_INTERNET_CONNECTIVITY`, `ACTION_WIFI`), NFC (`ACTION_NFC`), Volume (`ACTION_VOLUME`), Bluetooth ON (`ACTION_REQUEST_ENABLE`), Bluetooth OFF / Location / Hotspot / Display / DND Settings (`ACTION_*_SETTINGS`), SMS (`ACTION_SENDTO`), WhatsApp (`wa.me`), Alarms/Timers (`AlarmClock`), Calendar (`ACTION_INSERT`), Open App, Web Search. | Opens native floating sheet or target app/settings page for 1-tap confirmation; safe and deterministic. |
| **Tier 3: Accessibility UI Automation** | Toggling Wi-Fi / Bluetooth / Mobile Data / Hotspot / Airplane / Location / DND / Auto-Rotate via ColorOS Quick Settings tiles, tapping WhatsApp/SMS *Send*, dismissing/force-stopping apps via Recents/App Info, tapping/long-pressing/scrolling/typing in third-party apps, `TAKE_SCREENSHOT`, `TOGGLE_SPLIT_SCREEN`. | Hands-free execution, but sensitive to ColorOS Control Center updates, localized tile names, and locked Recents cards. |
| **Tier 4: Impossible Without System / Shizuku / Root** | Silent Wi-Fi/BT/Data/Hotspot/Airplane/GPS/NFC API toggles, `killBackgroundProcesses` on other apps, overriding user-enabled DND at `targetSdk >= 35`, reading 2FA/OTP notifications (Android 15+), reading clipboard in background, always-on screen-off mic hotword at boot, writing `Settings.Secure`/`Settings.Global`. | **Hard OS / EMI block (`no_debugging_features`).** Must never be promised as silent APIs in Reetu2.0. |

---

## 3. Implementation Roadmap, Risky Claims & ColorOS/Android 17 Pitfalls

### 3.1 P0 / P1 / P2 Implementation Order for Reetu2.0 (`com.reet.reetu2`)

#### P0 — Core Correctness, Hygiene & Voice Reliability (Build First)
1. **Manifest & Visibility Fixes:** Add `<queries>` for `android.speech.RecognitionService`, `android.intent.action.TTS_SERVICE`, `com.whatsapp`, `tel:`, `smsto:`, `spotify:`. Drop dead permissions (`MANAGE_EXTERNAL_STORAGE`, `CHANGE_WIFI_STATE`, `KILL_BACKGROUND_PROCESSES`) and remove global `usesCleartextTraffic="true"` (use localhost-only `network_security_config` if needed).
2. **Fix Existing Control Bugs:** Fix `set_dnd` schema (`mode` vs `enabled`) + expose Android 15+ `AutomaticZenRule` honestly; calibrate ColorOS `SCREEN_BRIGHTNESS` max (`255`/`2047`/`4095`); stop lying in `close_app`; add `create_calendar_event` to LLM prompt; prefer `GLOBAL_ACTION_LOCK_SCREEN` over `dpm.lockNow()`.
3. **Harden `ReetAccessibilityService`:** Scan `windows` alongside `rootInActiveWindow`, add `ACTION_LONG_CLICK` + `ACTION_PASTE`, enforce visible+clickable checks in `clickByText`, await `GestureResultCallback`, and implement a ColorOS Quick Settings tile-clicker (`Wi-Fi`, `Bluetooth`, `Mobile data`, `Hotspot`, `Location`, `Auto-rotate`, `DND`).
4. **Private & Resilient Voice Pipeline:** Replace third-party HF Space `EDGE_FREE` default with local `TextToSpeech` / ElevenLabs / owned proxy; add `SpeechRecognizer.createOnDeviceSpeechRecognizer()` fallback and in-app `AudioRecord` -> Groq/OpenAI Whisper capture when `SpeechRecognizer` is unavailable.
5. **ColorOS Guided Setup Wizard:** Visual walkthrough for **Allow restricted settings** (3-dot menu), Accessibility, `WRITE_SETTINGS`, Overlay, **Allow auto-launch**, **Allow background activity**, **Unrestricted battery**, and **Recents Padlock**.

#### P1 — Jarvis-Grade Context & Multi-Step Execution
1. **Implement `NotificationListenerService`:** Read/summarize unread notifications, send WhatsApp/SMS replies via `RemoteInput`, dismiss/snooze notifications, and upgrade media control to `MediaSessionManager.getActiveSessions()`.
2. **Native Tool Calling & True Agent Loop:** Replace `[[REET_ACTION: ...]]` regex + `looksMultiStepPrompt()` with native provider JSON function calling (`tools`/`tool_calls`) and explicit `observe` / `done` loop termination.
3. **Contact-to-Action & Expanded Settings:** Chain `find_contact` + E.164 normalization (`+91`) into `call_number` / `open_whatsapp` + Accessibility *Send*; add direct voice actions for `SCREEN_OFF_TIMEOUT`, `ACCELEROMETER_ROTATION`, `Settings.Panel.ACTION_NFC`, and missing `Settings.ACTION_*` pages.
4. **Interactive Overlay Voice Bar:** Tap `ReetFloatingPetService` orb -> open focusable overlay voice bar (satisfies Android 15 visible-overlay BAL rule and grants foreground window focus for `ClipboardManager` reads).

#### P2 — Proactive Assistant & System Integration
1. **Exact Alarm Reminders:** `AlarmManager.setExactAndAllowWhileIdle()` guarded by `canScheduleExactAlarms()`.
2. **`RoleManager.ROLE_ASSISTANT` / `VoiceInteractionService`:** Optional default assistant registration for power-button/corner-swipe invocation.
3. **Split-Screen & Multi-App Macros:** `GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN` + saved voice routines.

### 3.2 "Risky Claims" List (Looks Possible, Fails Without System/Privileged/Shizuku Access)
1. **"Change ALL settings silently by voice":** False. Wi-Fi, Bluetooth, Mobile Data, Hotspot, Airplane Mode, Location master switch, NFC, and Battery Saver have **no public toggle APIs** for 3rd-party apps on Android 13–17 — only Panels, Settings intents, or Accessibility QS tile taps work.
2. **"Kill any background app with `KILL_BACKGROUND_PROCESSES`":** False on Android 14+; silently affects caller's own package only.
3. **"Turn off user-enabled DND globally via `setInterruptionFilter(ALL)`":** False at `targetSdk >= 35`; Android 15–17 Modes isolates apps to their own `AutomaticZenRule`.
4. **"Always-on screen-off wake word (`Hey Reetu`) starting at boot":** Blocked. Android 15+ bans `BOOT_COMPLETED` -> `microphone` FGS, and background mic capture requires a visible activity or privileged `SoundTrigger` DSP access.
5. **"Read clipboard silently anytime via `AccessibilityService`":** False. Android 10+ limits `ClipboardManager.getPrimaryClip()` to focused windows or the active IME.
6. **"Read incoming 2FA/OTP codes from notifications":** Redacted on Android 15+ for unassociated third-party `NotificationListenerService` apps.
7. **"Launch `Settings.Panel.ACTION_BLUETOOTH`":** Constant does not exist in Android SDK.
8. **"Use Shizuku / ADB / `WRITE_SECURE_SETTINGS` fallback":** Permanently impossible under EMI Device Owner `no_debugging_features`.

### 3.3 ColorOS / Realme (`RMX5120`) + Android 17 + EMI Device Owner Pitfalls
- **EMI Device Owner (`zz.zzz.zzzz` / ActiveManager):** Confirmed `UserManager.DISALLOW_DEBUGGING_FEATURES` (`no_debugging_features`) blocks Developer Options, ADB, Shizuku, and root. **Unknown Additional Policy Risks [Uncertain — verify on RMX5120]:** An enterprise/EMI Device Owner *can* optionally enforce `DISALLOW_INSTALL_UNKNOWN_SOURCES` (blocking sideloaded APK installs/updates), `DISALLOW_CONFIG_WIFI` / `DISALLOW_CONFIG_TETHERING`, `setPermittedAccessibilityServices`, or `setPermissionPolicy`. Verify APK sideloading and Accessibility toggling on the actual unit first.
- **ColorOS Background & Accessibility Service Killing:** Even when `isIgnoringBatteryOptimizations() == true`, ColorOS (`com.oplus.battery`, `com.coloros.safecenter`) aggressively kills services and unbinds Accessibility Services unless the user enables **Allow auto-launch**, **Allow background activity**, disables **Sleep standby optimization**, and **locks Reetu2.0 in Recents**. Hardcoded deep-links into `com.oplus.battery` / `com.coloros.safecenter` often throw `SecurityException: not exported from uid 1000` — always fall back to `Settings.ACTION_APPLICATION_DETAILS_SETTINGS`.
- **Android 13–17 Sideload "Restricted Settings" Trap:** Sideloaded APKs see greyed-out Accessibility and Notification Listener switches until the user manually enables **App Info → ⋮ → Allow restricted settings**.
- **ColorOS Quick Settings & Brightness Fragmentation:** ColorOS Control Center tile names and pages vary by firmware/locale (avoid hardcoded `com.android.systemui` IDs; swipe QS pages if a tile is not on page 1). Screen brightness scales above `255` (`2047`/`4095`) must be calibrated to avoid near-dark output.
- **`SpeechRecognizer` / `TextToSpeech` Failures on ColorOS:** Battery-restricting the Google app (`com.google.android.googlequicksearchbox`) or omitting `<queries>` for `RecognitionService`/`TTS_SERVICE` causes `SpeechRecognizer.isRecognitionAvailable()` to return `false`. Pair `<queries>` with `isOnDeviceRecognitionAvailable()` and an in-app Whisper mic fallback.
- **Android 17 (`API 37`) Runtime & Future Target-Bump Impacts:** On Android 17, non-default SMS handlers face a 3-hour OTP read delay and tighter background audio/execution limits. If Reetu2.0 later bumps `targetSdk = 37`, LAN proxy calls (e.g., `reet_proxy.py`) will also require the new `ACCESS_LOCAL_NETWORK` runtime permission, and large-screen orientation/resizability opt-outs are removed.

### 3.4 ColorOS / Realme `RMX5120` Onboarding Checklist (Required for Reliable Automation)
1. **Verify Sideload Capability:** Install `com.reet.reetu2` APK and confirm `zz.zzz.zzzz` / ActiveManager has not set `DISALLOW_INSTALL_UNKNOWN_SOURCES` **[verify on unit]**.
2. **Unlock Restricted Settings:** Open **Settings → Apps → App Management → Reetu2.0 → ⋮ (top-right) → Allow restricted settings** → verify PIN/biometric.
3. **Enable Core Special Access:**
   - **Accessibility:** **Settings → Additional settings / Accessibility → Downloaded apps → Reetu2.0 → ON**.
   - **Notification Access:** **Settings → Notifications & status bar / Special app access → Notification access → Reetu2.0 → ON**.
   - **Display Over Other Apps, Modify System Settings, DND Access, Exact Alarms:** Grant via `PermissionHub` deep links.
4. **Prevent ColorOS Process Killing:**
   - **App Info → Battery usage:** Enable **Allow background activity** and **Allow auto-launch**; set battery to **Unrestricted / Don't optimize**.
   - **Battery → Power saving / Sleep standby optimization:** Exclude Reetu2.0 if present.
   - **Recents Screen:** Swipe up to Recents → tap **⋮** on Reetu2.0 card → **Lock** (padlock icon).
5. **Verify Speech & Brightness Calibration:** Confirm Google App is not battery-frozen (or configure Groq Whisper fallback), and verify `SCREEN_BRIGHTNESS` max value (`255` vs `2047` vs `4095`) on `RMX5120`.

### 3.5 Day-1 On-Device Smoke-Test Matrix (Verify Uncertainties on `RMX5120` Before P1)

| Test ID | Verification Probe on Physical `RMX5120` | Pass / Expected Decision Gate |
| --- | --- | --- |
| **T1 (EMI Policy)** | Sideload APK install + update over existing signature; check if `zz.zzz.zzzz` / ActiveManager blocks unknown sources or Wi-Fi/Hotspot/Accessibility toggles. | Confirms sideload distribution works and reveals any hidden `DevicePolicyManager` user restrictions beyond `no_debugging_features`. |
| **T2 (Restricted Settings)** | Trigger Accessibility & Notification Listener toggles → verify App Info **⋮ → Allow restricted settings** unlocks both toggles cleanly. | Validates P0/P1 special-access onboarding flow on ColorOS Android 17. |
| **T3 (Brightness Scale)** | Set system brightness slider manually to 100% and read `Settings.System.getInt(cr, SCREEN_BRIGHTNESS)` via an in-app debug toast; test `putInt` at 50% of observed max. | Determines exact panel ceiling (`255`, `2047`, or `4095`) on `RMX5120` so `set_brightness` never dims the screen. |
| **T4 (Rotation & Timeout)** | With `WRITE_SETTINGS`, write `ACCELEROMETER_ROTATION` (`0`/`1`), `USER_ROTATION` (`0`/`1`), and `SCREEN_OFF_TIMEOUT` (`30000`, `60000`). | Confirms whether `USER_ROTATION` writes succeed or throw/no-op on ColorOS 17 (gating QS tile fallback priority). |
| **T5 (DND Modes)** | Test `NotificationManager.setInterruptionFilter(PRIORITY)` vs `ALL` when user manually enabled DND in Control Center. | Confirms Android 15–17 `AutomaticZenRule` constraint and informs honest voice feedback ("Reetu can't disable manual DND"). |
| **T6 (QS Tile Labels)** | Trigger `GLOBAL_ACTION_QUICK_SETTINGS` and dump `windows` + `rootInActiveWindow` node tree (`text`, `contentDescription`, bounds). | Captures exact ColorOS 17 Control Center tile strings and page-1 vs page-2 coordinates for Wi-Fi, Bluetooth, Data, Hotspot, Location, DND. |
| **T7 (Speech & Clock)** | Call `SpeechRecognizer.isRecognitionAvailable()` + `isOnDeviceRecognitionAvailable()`; test `AlarmClock.ACTION_SET_ALARM` with `EXTRA_SKIP_UI = true` from foreground vs pet overlay. | Confirms whether Google STT works reliably or Whisper fallback is primary, and whether ColorOS Clock honors `EXTRA_SKIP_UI`. |
| **T8 (ColorOS Persistence)** | Enable Autostart + Background activity + Recents Padlock; lock screen for 30+ minutes and test Accessibility + Floating Pet survival. | Verifies whether `ReetAccessibilityService` stays bound overnight without ColorOS killing it. |
