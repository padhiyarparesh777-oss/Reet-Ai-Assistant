# Reetu2.0 Brain & Phone-Control Lane — Independent Adversarial Review

- **Reviewed Range:** `git diff 2ce6a90..54e88e5` on branch `reetu2-brain` (`54e88e5`) against [PRODUCT_SPEC.md](./PRODUCT_SPEC.md), `origin/reetu2-docs-audit:docs/reetu2/CAPABILITY_MATRIX.md`, and merged `origin/reetu2-build` (`600d371`).
- **Target Device:** Non-rooted Realme `RMX5120`, Android 17 / ColorOS, EMI Device Owner active (`no_debugging_features` permanently blocks Developer Options, ADB, Shizuku, and root).
- **CI Verification (`gh`):** Run `51651287171` on `reetu2-brain` **passed** (`testDebugUnitTest`, `assembleDebug`, 20 Python proxy tests in `test_reet_proxy.py`); run `51652221575` on `reetu2-build` **passed**. No local Gradle/SDK or physical device testing was executed here.

> **Verdict: DO NOT MERGE AS-IS — Mergeable after fixing the 5 P0 blockers and core P1 safety/failover defects.**
> The architectural direction (`ToolCatalog`, `ActionGate`, `ProviderChain`, pure-Kotlin fast-path, `ReetDatabase` v4) is strong, but severe runtime defects break reminders silently, dim ColorOS screens on `set_brightness`, trigger T2 actions on casual 2–4 word follow-ups, leak user prompts/screen dumps to third-party Free AI ahead of configured paid providers, and run SQLite/Contacts/`PackageManager` I/O on the main thread.

---

## 1. Prioritized Findings Summary

| ID | Sev | Area | Location | Issue Summary |
| --- | --- | --- | --- | --- |
| **P0-1** | **P0** | Reminders | `AndroidManifest.xml:120-132`, `ReminderScheduler.kt:61` | `ReminderReceiver` is unregistered in Manifest (also on `reetu2-build`); alarms never fire |
| **P0-2** | **P0** | Brightness | `PhoneControlManager.kt:613-645` | Reads `>255` as `/4095` but always writes `0..255` with no read-back; ~6–12% dim on ColorOS |
| **P0-3** | **P0** | ActionGate | `ActionGate.kt:138-159`, `ChatViewModel.kt:508-524,722` | False `APPROVE` (`"haan ab battery batao"`, `"yes, don't"`); confirm skips expiry; UI sheet unwired |
| **P0-4** | **P0** | Failover | `ProviderChain.kt:85-140`, `ProviderRepository.kt:24-33` | Ignores `activeModelKey`, sends data to Free AI first; proxy uses `"free"` (404); preset overwrites key |
| **P0-5** | **P0** | Threading | `ChatViewModel.kt:797,850-868,891,1031` | `requestInFlight` drops early; `isStreaming` can wedge; DB/Contacts/`PackageManager` run on `Main` |
| **P1-1** | **P1** | Gate Bypass | `ActionGate.kt:49-52,98-131`, `ToolCatalog.kt:122-149` | LLM loop can tap `"Send"` via T1 `tap_text`/`tap_node`; unknown tools default to `Allow(T1)` |
| **P1-2** | **P1** | Fast-Path | `PhoneActionProtocol.kt:40-54,405-409,527-975` | No negative guard (`mat`/`don't`), `"no"->9`/`"do"->2`, Devanagari mangling, false positives |
| **P1-3** | **P1** | Tool Loop | `ChatViewModel.kt:970-974,1031,1055-1066,1181` | Connector-less multi-step aborts; `autoExecute=false` drops tags; step 2+ BAL block; no chunked TTS |
| **P1-4** | **P1** | PhoneControl | `PhoneControlManager.kt:425-456,688,909,920,1085,1134,1170,1237` | `close_app` lies on API 34+; wrong `dnd`/`notif` panels; WhatsApp `+91`/pkg; clipboard leak |
| **P1-5** | **P1** | Accessibility | `ReetAccessibilityService.kt:76,122,210-408,586-636` | Ignores `svc.windows`; ColorOS QS stuck open/misses page-2 & SSID state; invisible node clicks |
| **P1-6** | **P1** | Memory/API | `MemoryEngine.kt:80,98`, `FreeAiProvider.kt:240`, `GeminiProvider.kt:22` | `\p{L}` strips Hindi matras; romance UI remnants; Gemini key in URL; Gradio stalls on cancel |
| **P2-1** | **P2** | Hygiene | `AndroidManifest.xml:12-63,73`, `PhoneControlManager.kt:584,930`, `ActionGate.kt` | Dead perms, missing `<queries>`, silent alarm/timer defaults, dead `fallbackModelKey` UI |

---

## 2. Detailed Findings & Concrete Fixes

### P0 — Critical / Blocking

1. **P0-1: `ReminderReceiver` missing from `AndroidManifest.xml` (on both `reetu2-brain` and `reetu2-build`)**
   - **Where:** `reetu2/app/src/main/AndroidManifest.xml:120-132`, `data/ReminderScheduler.kt:60-72`, `data/ReminderReceiver.kt:38-42`, `phone/PhoneControlManager.kt:1026-1039`.
   - **Why it matters:** `ReminderScheduler.pendingIntentFor()` sends an explicit broadcast to `ReminderReceiver::class.java`, but `<receiver android:name=".data.ReminderReceiver" ... />` is missing from `AndroidManifest.xml` (verified on both `54e88e5` and merged `600d371`), so every scheduled reminder is silently dropped by Android. There is also no `BOOT_COMPLETED` receiver to re-arm unfired SQLite reminders after reboot, and `setReminder()` reports `ok = true` even when `POST_NOTIFICATIONS` is denied (`ReminderReceiver` exits silently at line 41).
   - **Fix:** Register `<receiver android:name=".data.ReminderReceiver" android:exported="false" />` and a `BOOT_COMPLETED`/`MY_PACKAGE_REPLACED` receiver to reschedule `reminders WHERE fired = 0`; return `ok = false, guided = true, missingPermission = "POST_NOTIFICATIONS"` when notification permission is missing.

2. **P0-2: `set_brightness` writes `0..255` on ColorOS 11-bit/12-bit backlight panels**
   - **Where:** `phone/PhoneControlManager.kt:613-645`.
   - **Why it matters:** Line 615 checks `rawCurrent > 255` only on *read* (assuming `4095`), then line 633 unconditionally writes `(targetPct * 255) / 100` and reports `"Brightness 100% kar di."` without reading back `SCREEN_BRIGHTNESS`. On Realme/ColorOS `RMX5120` panels using `0..2047` or `0..4095`, 100% dims the screen to ~6–12%.
   - **Fix:** Query framework integer `config_screenBrightnessSettingMaximum` / `config_screenBrightnessSettingMinimum` from `"android"` resources (with observed-range fallback for `255`/`2047`/`4095`), scale writes to `[min..max]`, and verify via `Settings.System.getInt` read-back.

3. **P0-3: T2 confirmation false-`APPROVE`, skipped expiry check, and unwired Confirm UI**
   - **Where:** `ai/ActionGate.kt:39,138-159`, `vm/ChatViewModel.kt:508-524,606,722,983`.
   - **Why it matters:**
     - `ActionGate.classifyConfirmation()` (`149-157`) returns `APPROVE` for any `<= 4`-word sentence containing `"haan"`, `"han"`, `"yes"`, `"ok"`, or `"okay"`. Inputs like `"haan ab battery batao"` or `"ok brightness 40% karo"` trigger a pending T2 call or Send! Worse, line 141 replaces `'` with `" "`, splitting `"yes, don't"` into `["yes", "don", "t"]` so `"dont"`/`"don't"` in `REJECT_SET` misses and returns `APPROVE`.
     - `ChatViewModel` passes `DEFAULT_CHAT_TIMEOUT_MS` (45s) even for voice turns (`speakOverride = true`, ignoring `DEFAULT_VOICE_TIMEOUT_MS = 8_000L`), `confirmPendingAction()` never checks `ActionGate.isExpired(pending)`, attachment turns (`606`) leave `pending` dangling, and `origin/reetu2-build` `ChatScreen`/`VoiceHudScreen` never wire `ConfirmSheet` to `pendingConfirmation`.
   - **Fix:** Strip apostrophes (`'` -> `""`) before splitting; accept `APPROVE`/`REJECT` only when *all* tokens are confirmation/filler words; enforce `isExpired()` in `confirmPendingAction()`; use `DEFAULT_VOICE_TIMEOUT_MS` for voice turns; wire `ConfirmSheet` in `ChatScreen` and `VoiceHudScreen`.

4. **P0-4: `ProviderChain` overrides `activeModelKey`, leaking user data to third-party Free AI first**
   - **Where:** `ai/ProviderChain.kt:50-142`, `data/ProviderRepository.kt:24-33`.
   - **Why it matters:** `AppSettings.providerOrder` defaults to `emptyList()` (with no UI editor anywhere), so `buildCandidates()` (`91-96`) always orders `FREE -> GROQ -> user providers`, ignoring the user's selected `activeModelKey` (`groq::openai/gpt-oss-20b` or Gemini/OpenAI). Every chat message, memory snippet, and `readCurrentScreen()` dump goes to public Pollinations/HuggingFace Spaces first! Meanwhile, proxy fallback (`114-140`) picks `directCandidates.firstOrNull()` (`free`/`openai-fast` — 404 on `reet_proxy.py`) and executes *after* direct external providers. Additionally, `applyPresetSecret()` (`24-33`) overwrites user-saved Groq keys and resets the Groq model if `PRESET_GROQ_KEY` changes.
   - **Fix:** Put the provider matching `settings.activeModelKey` first when `providerOrder` is empty, then `Groq -> User -> Free`. When `proxy.enabled` is true, place proxy candidates first using `activeModelKey`'s provider. Never overwrite a non-empty user Groq key with a preset key.

5. **P0-5: `ChatViewModel` concurrency race, wedged `isStreaming`, and main-thread I/O**
   - **Where:** `vm/ChatViewModel.kt:797,850-868,891,1031`, `phone/PhoneControlManager.kt:159-366`.
   - **Why it matters:** `generateReply()` (`868`) launches an unawaited `streamingJob` and returns at once, so `launchRequest`'s `finally { requestInFlight = false }` (`857`) clears immediately; `isStreaming` isn't set true until after SQLite `addMessage()` (`870-874`), opening a double-send race. `generateReply()` also lacks a `try/finally` to clear `isStreaming = false` on unexpected exceptions. Meanwhile, `PermissionHub.snapshot()` (`891`) and `PhoneControlManager.execute()` (`797,1031`) run `PackageManager.queryIntentActivities` + `loadLabel`, `ContactsContract` queries, `StatFs`, and `ReetDatabase` writes synchronously on `Dispatchers.Main` (ANR/jank risk).
   - **Fix:** Manage `isStreaming` + `requestInFlight` inside a `try/finally` wrapping `streamingJob` (or `streamingJob?.join()` inside `launchRequest`); run `PermissionHub.snapshot()` and non-UI `PhoneControlManager` work on `Dispatchers.IO`.

---

### P1 — High Severity (Safety, Reliability, Android 17 / ColorOS)

- **P1-1: LLM tool-loop T2 bypass & secret/URL gaps (`ActionGate.kt:49-52,98-133`, `ToolCatalog.kt:122-149`)**
  - *Why it matters:* After `open_whatsapp`/`compose_sms`, an LLM can bypass `press_send` (`T2`) by calling `tap_text {"text":"Send"}`, `tap_node`, or `tap_xy` (`T1_AUTO_SAFE`). Also `ActionGate` allows unknown tools as `T1` (`131`), requires `pin\s*(?:is|hai|=|:)` in `SECRET_IN_VALUE_REGEX` (weaker than `MemoryEngine`), skips `save_note`, and only blocks `javascript:`/`file://` in `open_url` (`106`).
  - *Fix:* Escalate `tap_text` targeting `send|submit|pay|transfer|delete|uninstall|force stop|confirm` to `T2_CONFIRM`; refuse unknown tool names; apply `MemoryEngine.isSensitiveSecret()` to both `remember_fact` and `save_note`; allowlist `http://`/`https://` or plain search queries in `open_url`.

- **P1-2: Fast-path negative imperatives, number collisions, and Devanagari corruption (`PhoneActionProtocol.kt`)**
  - *Why it matters:*
    1. No negative-imperative guard (`mat`, `nahi`, `don't`, `do not`, `never`): `"7 baje ka alarm mat lagao"` (`827`), `"don't set 10 minute timer"` (`832`), `"type mat karo"` (`611`), `"call mat karo Rahul"` (`962`), and `"open mat karo WhatsApp"` (`862`) execute positively.
    2. `NUMBER_WORDS` maps `"no" to 9` (`54`) and `"do" to 2` (`47`): `"volume no"`, `"brightness no"`, and `"set timer no minutes"` set `9%`/`9m`, while `"brightness do"` sets `2%`.
    3. `QUESTION_WORD_REGEX` (`40`) misses `should/can/could/did/kitna/batao`; voice inputs without `?` (`"should I set an alarm at 7"`, `"my alarm at 7 didn't ring"`, `"open source software batao"`, `"start typing a poem"`, `"type of phone"`, `"click here to see meaning"`, `"call me Ishmael"`, `"torch chalao"`, `"koi gaana chalao"`) misfire.
    4. `DEVANAGARI_REPLACEMENTS` (`405-409`) replaces substrings without boundaries (`"लो"`->`lo`, `"से"`->`se`, `"पे"`->`pe`, `"दो"`->`do`), corrupting words like `"दोस्त"`, `"पेमेंट"`, `"मेसेज"`, `"केवल"`. `matchCallOrDial` (`958`) ignores `norm` (misses `"राहुल को कॉल करो"`), `dial_number` rejects names, outer quotes stay inside `type_text`/`save_note`/`remember_fact` (`577-615`), `open_settings` misses `dnd|notifications|apps` (`814`), and `matchQuickToggle` (`878`) fails `"turn wifi on"` / `"wifi on kar do"`.
  - *Fix:* Guard negative imperatives before matching (outside quoted/`type`/`note`/`remember` payloads and `"do not disturb"`); restrict `"no"`->`9` to explicit Hindi time/count contexts; apply boundary-aware Devanagari token replacement; strip matching outer quotes; tighten `openRegex`/`typeMatch`/`tapTextMatch`.

- **P1-3: Multi-step loop aborts, `autoExecuteActions=false` drop, BAL block, and TTS (`ChatViewModel.kt:970-974,1031,1055-1066,1181`)**
  - *Why it matters:*
    1. `needsFollowUp` (`1062`) gates on `looksMultiStepPrompt()` connectors (`"aur"`, `"then"`, etc.), aborting connector-less chains (`"WhatsApp pe Rahul ko hi bhejo"`) and `open_settings`-first chains (`needsObservation = false`); `done` tool is never handled.
    2. With `autoExecuteActions = false`, `ChatEngine` still prompts tools, then `ChatViewModel` (`970-974`) silently drops `actionCalls` while displaying the LLM's `"Done!"` text instead of prompting confirmation.
    3. Step 2+ activity launches (`open_app`, `open_settings`, `open_url`) call `startActivity` on `Application` context (`1031`) while another app is foreground — blocked by Android 14–17 BAL.
    4. Sentence-chunked streaming TTS (spec §5.3) is missing, and `speakOverride && !speakInlineVoiceReplies` (`1181`) mutes Voice HUD replies.
  - *Fix:* Loop whenever `outcome.needsObservation` is true and `done` wasn't called; queue `PendingConfirmation` when `autoExecuteActions = false`; launch step 2+ activities via `ReetAccessibilityService` when active; stream first sentence to TTS in voice mode and allow `speakOverride` to speak on Voice HUD.

- **P1-4: `PhoneControlManager` Android 14–17 truthfulness & ColorOS fixes (`PhoneControlManager.kt`)**
  - *Why it matters:*
    - `closeApp` (`425-440`) uses self-only `killBackgroundProcesses(pkg)` on API 34+, doesn't check if `APP_PACKAGES` fallback is installed, and claims `ok = true`; `isCurrent` (`450-456`) doesn't verify Recents dismissal (fails on ColorOS padlock-locked apps).
    - `setScreenTimeout` (`688-694`) ignores ColorOS bucket snapping (no read-back).
    - `setDoNotDisturb` (`1085-1101`) checks `mode` before `enabledArg`, lacks settle delay, and doesn't explain Android 15+ app-scoped `AutomaticZenRule` limits when user DND is active.
    - `openSettingsPanel` (`909,920`) maps `"dnd"` to `ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS` and `"notif"` to `ACTION_NOTIFICATION_LISTENER_SETTINGS` (no listener exists; use `ACTION_ZEN_MODE_PRIORITY_SETTINGS`/`ACTION_APP_NOTIFICATION_SETTINGS`), omits `Settings.Panel.ACTION_NFC`, and claims success on `ACTION_SETTINGS` fallback.
    - `openWhatsAppChat` (`1134-1138`) strips `+` and omits default `+91` / `setPackage("com.whatsapp")`.
    - `resolvePhoneTarget` (`1170-1208`) dials `"2"` on `"Rahul 2"`, and multi-match disambiguation fails *after* T2 call confirmation instead of before.
    - `readClipboard` (`1237-1244`) misreports `"Clipboard khali hai"` in background (Android 10+ block) and speaks/uploads focused clipboard text (potential OTP) via TTS (`ChatViewModel.kt:1168`) & LLM (`1072`).
    - `playYouTubeDirect` (`1458-1482`) relies on brittle YouTube HTML regex + fixed `1700ms` delay.
  - *Fix:* Report `closeApp` honestly or automate App Info Force Stop; add read-back checks for timeout/DND; fix settings panel routing + add `ACTION_NFC`; normalize Indian numbers to `91XXXXXXXXXX` + `setPackage("com.whatsapp")`; resolve contacts before T2 confirm; never auto-speak/upload `read_clipboard` contents.

- **P1-5: `ReetAccessibilityService` multi-window, ColorOS QS, and gesture gaps (`ReetAccessibilityService.kt`, `reet_accessibility_service.xml`)**
  - *Why it matters:* Ignores `svc.windows` (`76,285,346`) despite `flagRetrieveInteractiveWindows`, missing ColorOS system dialogs/overlays/split panes. `toggleQuickSettingsTile` (`260-408`) never swipes QS page 2 (Hotspot/Location), misses ColorOS non-checkable/SSID-labeled tiles, and leaves the shade stuck open on unverified failure (`354`; `PhoneControlManager.kt:873` also skips `fallbackPanel`). `clickByText` (`586-603`) ignores `isVisibleToUser`/bounds; `findScrollableNode` (`616-625`) grabs horizontal carousels; `dispatchGesture(..., null, null)` (`122,328,520`) ignores gesture failures; `tapNodeByIndex` (`91-96`) uses stale `lastIndexedCoords`; `ACTION_LONG_CLICK`/`ACTION_PASTE` fallback is absent (`typeIntoActiveField` overwrites text, and `findEditableNode` skips `!isPassword && isVisibleToUser`); XML line 3 listens to `typeWindowContentChanged` with an empty `onAccessibilityEvent`.
  - *Fix:* Scan `svc.windows` + `rootInActiveWindow`; swipe QS page 2, close shade + open `fallbackPanel` on unverified toggle; enforce `isVisibleToUser` + non-empty bounds; await `GestureResultCallback`; add `ACTION_PASTE`/`ACTION_LONG_CLICK`; drop `typeWindowContentChanged`.

- **P1-6: Memory/Persona remnants & Provider protocol bugs (`MemoryEngine.kt`, `ReetDatabase.kt`, `FreeAiProvider.kt`, `GeminiProvider.kt`, `AnthropicProvider.kt`)**
  - *Why it matters:*
    - `MemoryEngine.extractKeywords` (`98`) uses `[^\p{L}\p{N}/\s]`, stripping Devanagari vowel marks (`\p{M}`) and breaking Hindi memory lookup. `isLegacyRomanceFact` (`80`) only keyword-checks `source == "preset"`. On `reetu2-brain`, `ReetFloatingPetService.kt`, `SpecialFeaturesPage.kt`, `SettingsViewModel.kt:250,271,420`, and `Models.kt:294` keep cat-pet / `"Reetly"` / `"Restore Reet Profile"` / `"reet"` remnants (`reetu2-build` replaced those UI screens, but `SettingsViewModel` & `Models.kt` retain dead code and `importMemoriesJson` doesn't filter secrets/legacy facts).
    - `ReetDatabase.clearAllData()` (`823-834`) skips `memories` while deleting `notes`/`reminders` unmentioned in `SettingsViewModel.clearAllData()` (`532`); SQLite DB is unencrypted (`SecretsStore` encrypts keys via Keystore, `allowBackup=false`).
    - `GeminiProvider.kt:22` passes API key in URL `?key=` instead of `x-goog-api-key` header; `AnthropicProvider.kt:28-51` fails consecutive same-role turns or empty text blocks (`HTTP 400`); `FreeAiProvider.kt:240-299` lacks `invokeOnCompletion { sseConn.disconnect() }` (hangs up to 25s on cancel).
  - *Fix:* Include `\p{M}` in `extractKeywords`; filter secrets/romance in `importMemoriesJson` & `addMemory`; remove `resetDefaultReetMemories`/`reetPersonaEnabled`; move Gemini key to header; normalize Anthropic turns; attach cancellation hook in `FreeAiProvider`.

---

### P2 — Medium / Hygiene

- `AndroidManifest.xml:12,23-26,30,50-63,73`: remove unused `KILL_BACKGROUND_PROCESSES`, `MANAGE_EXTERNAL_STORAGE`, `CHANGE_WIFI_STATE`, unused `LOCATION`, and global `usesCleartextTraffic="true"` (use localhost-only config); add `<queries>` for `RecognitionService`, `TTS_SERVICE`, `spotify:`, `tel:`, `smsto:`.
- `PhoneControlManager.kt:584,930-995`: `adjustVolume` default `action="status"` says `"kar diya"`; `setAlarm`/`setTimer`/`createCalendarEvent` silently default missing time args to `7:00`/`60s`/`10:00` instead of returning `ok=false`.
- `PermissionHub.kt:40-58`: `exactAlarmGranted` is missing from `allStates`/`grantedCount`.
- `PhoneActionProtocol.kt:350-355,386-391`: `extractTopLevelStringField` can match keys inside `args`; `unescapeJson` runs `\"` before `\\` and misses `\uXXXX`/`\/`.
- `SettingsScreen.kt:507` / `SpecialFeaturesPage.kt:665`: `fallbackModelKey` UI selector is dead (`ProviderChain` ignores it).
- `ReetUnitTests.kt:301-325,364-366`: retains `"jaan"` test strings.

---

## 3. Solid Areas Observed

- **`ToolCatalog` single source of truth (`ToolCatalog.kt`):** Cleanly drives `ChatEngine` prompt generation, `ActionGate`, dynamic permission filtering (`llmAllowedTools`), and parity assertions against `PhoneControlManager.SUPPORTED_TOOLS`; `T3_REFUSE` tools have `exposeToLlm = false`.
- **Password masking & typing guard (`ReetAccessibilityService.kt:216,374,537,591`):** Actively masks/blocks `node.isPassword` in `readCurrentScreen`, `findMatchingNode`, `findQuickTileNode`, and `typeIntoActiveField`.
- **Zero-char failover & Free AI mutex (`ProviderChain.kt:25,183-214`, `AiProvider.kt:110-113`):** Never switches mid-stream after partial output; serializes concurrent Free AI requests; `HttpSse` disconnects sockets on cancellation.
- **Database & secrets posture (`ReetDatabase.kt:209-286`, `SecretsStore.kt`):** Non-destructive SQLite v4 migration preserves existing data; API keys use Android Keystore AES-GCM; `cloudSyncEnabled` defaults to `false`; `allowBackup="false"`.
- **Pure-Kotlin fast-path & streaming tag sanitizer (`PhoneActionProtocol.kt`):** Fast-path operates offline when providers fail, and `stripControlTagsForDisplay` strips both complete and trailing partial tags.

---

## 4. Tests & Missing High-Value JVM Coverage

- **Verified CI suite:** 4 Android JVM test files (**25** `@Test` methods total: `ReetUnitTests` 12, `ProviderChainAndMemoryTests` 7, `PhoneActionProtocolTests` 3 covering ~74 positives / 20 negatives, `ToolCatalogAndActionGateTests` 3), plus **20** Python proxy tests (`test_reet_proxy.py`), and **0** `androidTest` suites. `ReetUnitTests` assertions were updated honestly for persona cleanup (not weakened).
- **Zero automated coverage** for `ChatViewModel`, `PhoneControlManager`, `ReetDatabase`, `ReetAccessibilityService`, `ReminderScheduler`, `ReminderReceiver`, `PermissionHub`, `FreeAiProvider`, `OpenAiCompatibleProvider`, `GeminiProvider`, and `AnthropicProvider`.
- **High-value missing JVM tests:**
  1. `ActionGate`: `"haan ab battery batao"`, `"yes, don't"`, `"ok brightness 40% karo"`, `tap_text("Send")` T2 guard, `save_note` secret block, unknown tool refusal, `isExpired` in `confirmPendingAction`.
  2. `PhoneActionProtocol`: negative-imperative rejections (`"alarm mat lagao"`, `"type mat karo"`, `"call mat karo Rahul"`), `"no"`/`"do"` false number parsing, Devanagari boundary words (`"दोस्त"`, `"पेमेंट"`, `"राहुल को कॉल करो"`), quote stripping, `"torch chalao"`, `"turn wifi on"`.
  3. `MemoryEngine`: Devanagari keyword extraction preserving `\p{M}` matras; mixed statement + question splitting.
  4. `ProviderChain`: `activeModelKey` precedence over `FREE`, proxy target selection, `applyPresetSecret` preserving existing user Groq keys.
  5. `ChatViewModel` (with fake `AiProvider`/executor): connector-less multi-step loop, `autoExecuteActions = false` confirm flow, `stop()` mid-loop preserving steps, exception resetting `isStreaming`.
  6. `PhoneControlManager` / `ReetDatabase` (Robolectric/instrumentation): `ReminderReceiver` manifest registration + trigger, ColorOS `2047`/`4095` brightness scaling, `ReetDatabase` v3->v4 upgrade.

---

## 5. Unverifiable Without Physical `RMX5120` Hardware

1. **EMI Device Owner (`zz.zzz.zzzz` / ActiveManager) policy scope:** Whether unknown-source installs/updates, Accessibility toggles, Wi-Fi/Hotspot changes, or Restricted Settings unlock face additional restrictions beyond `no_debugging_features`.
2. **ColorOS 17 `SCREEN_BRIGHTNESS` max & timeout buckets:** Exact panel ceiling (`255` vs `2047` vs `4095`), `SCREEN_OFF_TIMEOUT` snapping, and `ACCELEROMETER_ROTATION` write persistence.
3. **ColorOS Control Center & Recents behavior:** Exact QS tile labels/`stateDescription`, page-1 vs page-2 placement, Wi-Fi/BT capsule tap behavior, and Recents dismissal vs padlock-locked cards.
4. **Google `SpeechRecognizer` & ColorOS Clock behavior:** Whether `isRecognitionAvailable()` works reliably under ColorOS battery rules and whether Clock honors `AlarmClock.ACTION_SET_*` extras.
5. **Overnight ColorOS background survival:** Whether `ReetAccessibilityService`, `AlarmManager` reminders, and overlay services stay alive without Autostart + Recents Padlock.
