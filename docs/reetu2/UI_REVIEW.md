# Reetu2.0 UI & Voice Lane — Independent Adversarial Code Review

- **Reviewed branch / commit:** `origin/reetu2-build` @ `09731f3` (diff `2ce6a90..09731f3`: commits `328898d`, `e4c2fe4`, `154f8c4`, `e3a3576`, `09731f3`)
- **Specs compared against:** `docs/reetu2/UI_DESIGN.md`, `docs/reetu2/PRODUCT_SPEC.md`, `docs/reetu2/CAPABILITY_MATRIX.md`
- **Target device:** Realme `RMX5120`, Android 17 / ColorOS, non-rooted, active EMI Device Owner (`no_debugging_features` permanently blocks Dev Options / ADB / Shizuku / root)
- **Verification basis:** Static source and diff audit (`reetu2/` vs `reet-ai/` baseline). CI workflow `Build Reetu2.0 APK` passed `testDebugUnitTest assembleDebug` on `09731f3`; no local Android SDK / Gradle and no physical device execution in this session.

> **Later visual revamp note (2026-12-25):** The palette and orb described in this review (`#05070A` + icy cyan, `#2563EB` references) were superseded by the **Obsidian Gold** monochrome theme + procedural golden galaxy core in commits `3277f72` / `62392b0` (see `docs/reetu2/OBSIDIAN_GOLD_THEME.md`). Behavioral findings below remain tracked against their original commit.
>
> **Later implementation note (2026-12-25, v2.0.30):** The `GLSurfaceView`/`SurfaceView` core stayed invisible behind the opaque window on the Realme device even outside `AnimatedContent`. It was replaced with `CoreTextureView` (`TextureView` + dedicated EGL14 ES3 render thread + `SurfaceTexture` window surface), which composites inside the normal view tree. `CoreGlRenderer` now verifies the first scene via `glReadPixels` before reporting a healthy frame, and `ReetuOrb` composes either the GL TextureView or the `CompactParticleCore` Canvas fallback (never both), dropping the GL view if no healthy frame arrives within 2 seconds.
>
> **Earlier implementation note (2026-12-25, v2.0.29):** HUD moved outside `AnimatedContent`/Compose graphics layers; an opaque ES3 `SurfaceView` EGL config chooser and 2-second Canvas fallback were added (still hidden on-device due to SurfaceView compositing; superseded by 2.0.30).
>
> **Later implementation note (2026-12-25, v2.0.28):** The Home HUD is now minimal: pure black canvas with a top-left `Reet Ai` wordmark (tap opens Chat), a top-right Settings gear, and one large real-time **OpenGL ES 3.0 3D golden-orange particle core** (4,200 particles, organic asymmetric living-galaxy geometry with no rings/circles/orbits, glowing links/filaments/shards, full 360° X/Y/Z rotation, live mic RMS + TTS Visualizer waveform/FFT reactivity, adaptive 60 FPS quality, smooth idle return). State labels, transcript lines, mic button, Open-chat button, cards and persistent banners are removed from the HUD; errors/banners use transient `Toast`s and pending-action `ConfirmSheet` remains. The floating overlay orb mirrors the 3D particle look on native Canvas, and obsolete `GalaxyCoreRenderer.kt` / `StateLabel.kt` / `TranscriptLine.kt` were deleted. Android device `TextToSpeech` is fully removed — voice uses Free Pro Female Voice (online female Hindi+English, default professional Swara at 1.0× pitch) or optional ElevenLabs/Fish Audio with honest error reporting.
>
> **Later voice/HUD update (2026-12-25, v2.0.26):** Android device TTS and its `<queries>` `TTS_SERVICE` entry are now removed entirely; `TtsPlayer` only uses Free Pro Female Voice (online female Hindi+English) or optional ElevenLabs/Fish Audio and reports honest synthesis errors. The Home HUD no longer renders quick-command chips, the permission health pill, or Chat/Permissions top icons — only one Settings icon at top, with contextual "Open chat" and permission banners preserved. The legacy `PermissionHealthPill` composable is removed (only `coreSummary()` remains for Settings/About/Permissions).

---

## Overall Verdict: **Do Not Merge As-Is — Mergeable After P0 Fixes**

The design system (`Tokens.kt`, `Theme.kt`), 5-state `ReetuOrb` / `ReetuOrbOverlayView`, `PermissionsScreen` + `SideloadOnboardingCard`, `MemoryScreen`, `ChatHistorySheet`, and `ActionStepCard` layout deliver the calm AMOLED Jarvis aesthetic and address key `reet-ai` baseline gaps (`<queries>`, ColorOS Restricted Settings onboarding, `ReetuMark`, cat/alias-cycle visual removal). However, **6 P0 defects** break core voice/overlay flows, leak the legacy girlfriend persona/memories on first launch, and expose an unprotected cold-start window behind Biometric Lock.

---

## Prioritized Findings Table

| ID | Sev | Exact Location | Summary of Defect | Why It Matters on Realme Android 17 / ColorOS | Suggested Fix |
| --- | --- | --- | --- | --- | --- |
| **F1** | **P0** | `MainActivity.kt:91-108,165-169`; `VoiceHudScreen.kt:138,283-288` | `voiceTriggerSeq` increments in `onCreate` on rotation; `handledAutoListenSeq` resets on HUD disposal. | Rotating or pressing Back from Chat/Settings to HUD **unsolicitedly opens the mic**. | Clear `EXTRA_OPEN_VOICE` after consume (`savedInstanceState == null`); hoist consumed seq out of HUD `remember`. |
| **F2** | **P0** | `MainActivity.kt:129,147,171-173,186,218,272` | `settings` defaults `biometricLock = false` until async DataStore emit; `locked` uses `remember`; no PIN fallback. | Cold start **flashes unprotected HUD/Chat/Memory**; rotating while unlocked **re-locks**; lockout traps user. | Render `#05070A` gate until first DataStore emission; persist unlock across rotation; add `DEVICE_CREDENTIAL`. |
| **F3** | **P0** | `SpeechInput.kt:67-70`; `VoiceHudScreen.kt:162-170,249-252,343-349`; `ChatScreen.kt:110-127` | `onEndOfSpeech()` sets `listening = false` before `onResults()`; `ON_STOP` never cancels STT. | Orb drops back to **`IDLE ("TAP TO TALK")`** during transcription; second tap kills STT. | Hold a `transcribing` / `THINKING` state until `onResults()`/`onError()`; call `speech.stop()` on `ON_STOP`. |
| **F4** | **P0** | `ReetFloatingPetService.kt:72-93,176-187,218-219,326-327,427,440-446`; `VoiceHudScreen.kt:276-302` | Unguarded background `startActivity()`; `startForeground()` before `ACTION_STOP`; stale screen metrics; `stopSeq` only observed in HUD whose `onDispose` resets bus to `IDLE`. | ColorOS BAL blocks/crashes orb tap; notification `Stop` fails in Chat; Chat resets overlay to `IDLE`; rotation breaks drag bounds. | Guard `openMain()` with `runCatching`; check `ACTION_STOP` before `startForeground()`; move `OrbState`/stop bus to `ChatViewModel`; query `currentWindowMetrics`. |
| **F5** | **P0** | `ReetApp.kt:81-89`; `SettingsViewModel.kt:64`; `ChatViewModel.kt:93,498`; `PersonaAgentScreen.kt:108-138`; `MemoryScreen.kt:117` | `ensureReetMemoriesSeeded()` seeds girlfriend/Vadodara/DOB/`"Reetly"` facts into `MemoryScreen`; `"Warm Reetu (Default)"` enables girlfriend prompt in `ChatEngine.kt:260-267`. | Directly violates `PRODUCT_SPEC.md` §1 ("No romance", no alias cycle) on first install. | Remove `ensureReetMemoriesSeeded()` (migrate away `source == "preset"` romance rows); bind UI to `PersonaMode`. |
| **F6** | **P0** | `TopBar.kt:38,76-86`; `ChatScreen.kt:188`; `ChatViewModel.kt:473-497,566-589` | `TopBar` ignores `onTitleClick` (no `.clickable`); `sendVoiceCommand()` overwrites Chat `draft` and consumes `pendingAttachments`; fast-path bypasses `streamingJob`. | Tapping Chat header does nothing; HUD voice nukes Chat drafts / fails on staged Chat images; Cancel cannot abort fast-path. | Wire `.clickable` in `TopBar`; isolate voice command payload from Chat `draft`/`pendingAttachments`; track fast-path `Job`. |
| **F7** | **P1** | `VoiceHudScreen.kt:130,224,240-245`; `PermissionsScreen.kt:124-128,279,339,480-488`; `GrantAllSheet.kt:70-87,144`; `PermissionHub.kt:135-181,199-202` | `micDeniedNeedsSettings` isn't persisted; `GrantAllSheet` Step 1 bundles 7 runtime perms and no-ops on permanent denial; `"Notification listener"` links to missing service; unguarded Settings/Admin intents (`openUsageAccessSettings` uses `package:` URI). | Permanent denial stalls `GrantAllSheet` and wastes taps; Notification listener is a dead end; OEM/EMI-blocked Settings/Admin intents can crash. | Persist `askedMicOnce`; split core vs optional runtime perms + App Info fallback; hide Notification listener; wrap all intents in `runCatching`. |
| **F8** | **P1** | `PermissionHealthPill.kt:34-49`; `VoiceHudScreen.kt:374`; `TtsPlayer.kt:65-86,105,230-233`; `SpeechInput.kt:41` | `coreSummary()` requires `Device Admin` (8/8) to hide HUD pill. `TtsPlayer` sets `speaking = true` during 45s HTTP fetch, ignores `utteranceId` on stop, and lacks `onInit` timeout. `SpeechInput` omits `createOnDeviceSpeechRecognizer`. | Pill never clears without Device Admin (`dpm.lockNow()` disables fingerprint unlock); orb shows `SPEAKING` in silence or sticks/drops mid-reply. | Remove `Device Admin` from core count; delay `speaking = true` until playback starts; filter callbacks by `utteranceId`; add init timeout + on-device STT fallback. |
| **F9** | **P1** | `ActionTimeline.kt:56-59,90-129,231-252,272-279`; `ChatViewModel.kt:673,841-847` | `FOOTER_LINE_REGEX` drops lines 2+ of multi-line outputs (`read_screen`/`find_contact`); English prefix inference misses Hinglish; `ChatViewModel` strips `REET_ACTION` before streaming UI sees it; stagger animation replays on scroll. | Multi-line tool results truncate silently; Hinglish direct commands degrade to `phone_control`; long chats flicker; `ConfirmSheet` is unwired. | Consume structured `ActionStep` state from brain lane; meanwhile parse continuation lines and memoize revealed step IDs. |
| **F10** | **P1** | `MainActivity.kt:146`; `SettingsScreen.kt:143-153,318,521-523`; `ProvidersScreen.kt:83-89,94-95,132-157,493-517`; `VoiceSettingsScreen.kt:79-80,156-225`; `SettingsViewModel.kt:88-94,528-534`; `AboutScreen.kt:70,227,258-259` | Settings page/dialog state isn't `rememberSaveable`; built-in provider keys cannot be deleted; pickers show unkeyed providers; Keystore decryption runs on Main during composition; sliders/fields fire concurrent DataStore writes; `Data -> Clear all` skips memories; `AboutScreen` perms are stale on resume. | Rotation loses subpage/dialog edits; cannot clear saved/preset Groq key; unkeyed model choice silently falls back; slider drag risks DataStore race; Data clear leaves memories; About privacy copy omits default external Free AI / Edge TTS. | Use `rememberSaveable`; add `"Clear saved key"`; filter pickers by `isUsable`; read Keystore on `Dispatchers.IO`; debounce/serialize saves; unify reset scope + `ON_RESUME` refresh in About. |
| **F11** | **P1** | `VoiceHudScreen.kt:406-625`; `SettingRow.kt:97-105,123-155`; `SettingsScreen.kt:952-975`; `ProvidersScreen.kt:207-219`; `Composer.kt:311,391-482,499,533`; `MessageRow.kt:410,596`; `PermissionRow.kt:76,156`; `MemoryScreen.kt:290,421`; `ActionStepCard.kt:211` | `VoiceHudScreen` has no `verticalScroll` (clips `MicButton` at `360dp`/`1.3×`); unconstrained trailing labels crush left titles; `textMuted` (`~3.3–3.7:1`) used on hints/meta; touch targets `< 48dp`; `SettingToggleRow` duplicates TalkBack focus. | On 360dp Realme at 1.3× font scale, HUD bottom controls clip and Settings rows wrap narrowly; sideload hints fail contrast; TalkBack double-focuses toggles. | Scroll HUD middle region while pinning `TopBar`/`MicButton`; cap trailing `value` width; promote readable hints to `textSecondary`; enforce `48dp` targets + `Modifier.toggleable`. |
| **F12** | **P2** | `AndroidManifest.xml:12,20-34,70-76,102`; `ic_launcher_foreground.xml:8-10`; `ic_launcher.xml:5`; `ReetQuickTileService.kt:47-58` | Unused permissions (`KILL_BACKGROUND_PROCESSES`, `MANAGE_EXTERNAL_STORAGE`, `ACCESS_*_LOCATION`, `BLUETOOTH_CONNECT`, `*_WIFI_STATE`) + global `usesCleartextTraffic="true"`; `<queries>` `ACTION_VIEW` for `tel`/`smsto`; opaque `#0B1016` disc breaks `<monochrome>` icon; Quick Tile lacks `unlockAndRun`. | Unneeded permissions/cleartext surface; Android 13–17 themed launcher icon renders as a solid blob; Quick Tile on lockscreen launches behind keyguard. | Prune unused permissions; use localhost-only `networkSecurityConfig`; match `ACTION_DIAL`/`ACTION_CALL`/`ACTION_SENDTO`; separate monochrome drawable; call `unlockAndRun {}`. |

---

## Detailed P0 / P1 Failure Traces

### 1. Voice & Overlay State Machine Races (`F1`, `F3`, `F4`, `F6`, `F8`)
- **Quick Tile → Back → Unsolicited Mic (`F1`):**
  1. Launch via Quick Tile or Floating Orb (`EXTRA_OPEN_VOICE = true`). `MainActivity.voiceTriggerSeq` becomes `1`.
  2. `VoiceHudScreen` consumes `1` (`handledAutoListenSeq = 1`, stored in `remember` at `VoiceHudScreen.kt:138`).
  3. Navigating `HUD → Chat/Settings` destroys `VoiceHudScreen`'s `remember` state; pressing Back recreates `VoiceHudScreen` with `handledAutoListenSeq = 0 < 1`, firing `beginListeningOrRequestMic()` (`L283-288`) without user intent.
  4. Rotating `MainActivity` also re-runs `onCreate()` (`MainActivity.kt:96-98`) because `EXTRA_OPEN_VOICE` is never cleared from `intent`.
- **Premature `IDLE` Drop (`F3`):**
  - `SpeechInput.onEndOfSpeech()` (`L67-70`) fires `onListeningChanged(false)` 0.3–2s before `onResults()` returns.
  - Because `isStreaming`, `localActing`, and `speaking` are all `false`, `reduceOrbState()` (`OrbState.kt:19-36`) snaps the HUD and overlay orb to `OrbState.IDLE ("TAP TO TALK")` while STT is still transcribing; tapping the orb again cancels recognition.
- **Floating Orb BAL, Lifecycle & Cross-Screen Stop (`F4`):**
  - `ReetFloatingPetService.onStartCommand()` (`L72`) calls `ensureForegroundNotification()` *before* checking `ACTION_STOP` (`L74`) or `!Settings.canDrawOverlays(this)` (`L90`), promoting to foreground right before `stopSelf()`.
  - `hideIntent` and `stopActiveIntent` (`L176-187`) use `PendingIntent.getService()` rather than `getForegroundService()` / broadcast; if ColorOS kills the service and the notification lingers, tapping either action fails on Android 8+.
  - `openMain()` (`L445`) invokes `startActivity(intent)` unguarded; ColorOS background pop-up restrictions or BAL denials will crash the service.
  - `attachOrbOverlay()` (`L218-219`) caches `screenWidth`/`screenHeight` once, breaking drag clamping (`L326-327`) and edge snapping (`L427`) after rotation.
  - `ReetuOrbStateBus.stopSeq` is observed only inside `VoiceHudScreen` (`L291-302`), so notification `Stop` is a no-op on `ChatScreen`, and `VoiceHudScreen.onDispose` (`L278`) overwrites active Chat `SPEAKING`/`THINKING` orb states with `IDLE`.
- **Chat Draft Clobbering & Uncancellable Fast-Path (`F6`):**
  - `ChatViewModel.sendVoiceCommand()` (`L473-478`) overwrites `draft` and enters `sendInternal()`, which inherits any `pendingAttachments` staged in `ChatScreen`.
  - `handleDirectPhoneCommand()` (`L566-589`) does not set `isStreaming` or assign `streamingJob`, so `VoiceHudScreen`'s 1200ms `localActing` timer (`L312`) cannot abort an in-flight `play_youtube` or `close_app` step via `chatViewModel.stop()` (`L393`).
- **TTS State Desync (`F8`):**
  - `TtsPlayer.speak()` (`L105`) sets `speaking = true` before `NeuralTtsClient.synthesizeToMp3File()` HTTP requests (up to 45s of connect/read timeouts), animating `OrbState.SPEAKING` in silence.
  - `UtteranceProgressListener` (`L65-86`) does not compare `utteranceId`, so flushing utterance #1 with utterance #2 lets #1's async `onStop()` set `speaking = false` while #2 is actively playing.
  - `pendingDeviceSpeak` (`L230-233`) sets `speaking = true` before `onInit()` completes with no timeout guard if no local TTS engine responds.

### 2. Cold-Start Biometric Bypass & Navigation State Loss (`F2`, `F10`)
- `MainActivity.kt:129,147,171-173` collects `settingsRepository.settings` with `initialValue = AppSettings()` (`biometricLock = false`) and `locked = remember { mutableStateOf(false) }`.
- On cold launch with Biometric Lock enabled, `Screen.HUD` (or restored `Screen.CHAT` / `Screen.MEMORY` from `backStackRaw`) renders and runs effects before DataStore emits `biometricLock = true`.
- Rotating the device while unlocked resets `locked = false`, and `LaunchedEffect(settings.biometricLock)` (`L171-173`) immediately re-locks the user mid-session.
- `MainActivity.kt:146` (`settingsStart`) and `SettingsScreen.kt:143-153` (`page`, `editingProviderId`) use `remember` instead of `rememberSaveable`, discarding active subpages and unsaved provider dialogs on rotation.

### 3. Permissions Center & ColorOS / EMI Edge Cases (`F7`, `F8`, `F12`)
- **Permanent Denial Traps (`F7`):**
  - `VoiceHudScreen.kt:130` (`micDeniedNeedsSettings`) is non-persisted `remember` state; after permanent denial or denial in an earlier session, returning to HUD still requires one dead tap per session.
  - `PermissionsScreen.kt:124-128` + `GrantAllSheet.kt:80-87` bundle 7 runtime permissions (5 optional: Camera, Contacts, Calls, Location, Bluetooth) in Step 1 with zero rationale/permanent-denial handling and no banner when `multiPermLauncher` denies.
- **Dead-End Row & Crash-Prone Intents (`F7`):**
  - `PermissionsScreen.kt:480-488` renders `"Notification listener"` (`granted = false`) opening `ACTION_NOTIFICATION_LISTENER_SETTINGS`, even though `AndroidManifest.xml` declares no `NotificationListenerService`.
  - `PermissionHub.kt:174-181,199-202` runs `context.startActivity()` without `runCatching` fallback; `openUsageAccessSettings()` passes `Uri.parse("package:...")` directly (documented `ActivityNotFoundException` on OEMs), and `adminLauncher.launch(...)` (`PermissionsScreen.kt:339`, `GrantAllSheet.kt:144`) is unguarded if EMI Device Owner blocks Device Admin.
- **ColorOS Battery Copy (`PermissionsScreen.kt:624-628`):**
  - `SideloadOnboardingCard` Step 3 mentions *Allow auto-launch* and *Allow background activity* while linking only `"Battery settings"` (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), which lacks those ColorOS toggles (`GrantAllSheet` and the battery row properly expose `"Open App Info"`).

### 4. Legacy Leakage, Settings, Data Reset, 360dp & Accessibility (`F5`, `F9`, `F10`, `F11`)
- **Romance / Reetly Leakage (`F5`):**
  - UI assets (`ReetuOrb`, `ReetuMark`, `ReetuOrbOverlayView`, `colors.xml`, `ic_launcher_foreground.xml`) remove `#2563EB`, cat ears, and `Reet · Reetu · Reetly` strings.
  - However, `ReetApp.ensureReetMemoriesSeeded()` (`L81-89`) still populates `MemoryEngine.DEFAULT_REET_FACTS` (girlfriend, Vadodara, DOB, `"Reetly"`) on first launch, surfacing them in `MemoryScreen`, and `PersonaAgentScreen` (`L108-122`) presents `reetPersonaEnabled = true` as `"Warm Reetu (Default)"` while `ChatEngine.kt:260-267` still maps it to the girlfriend prompt.
- **Action Cards & Confirmation Gaps (`F9`):**
  - `ActionStepParser` (`ActionTimeline.kt:56-59,90-129`) splits `**Phone Actions**` footers line-by-line, silently dropping lines 2+ of multi-line tool outputs (`read_screen`, `find_contact`).
  - `inferToolFromMessage()` (`L231-252`) only matches English words (`"brightness"`, `"opened"`, etc.), falling back to `"phone_control"` on Hinglish messages or missing `create_calendar_event` / `set_alarm`.
  - `ActionTimeline` (`L272-279`) uses `remember(step.id)` for stagger reveal, re-animating cards whenever `LazyColumn` recycles or streaming ends.
- **Providers, Main-Thread IO, Memory & Data Clear (`F10`):**
  - Built-in providers (`Groq`, `OpenAI`, `Gemini`, `Anthropic`) have no way to delete a saved/preset API key (`ProvidersScreen.kt:493-517` only deletes `CUSTOM` providers and treats blank `apiKey` as "keep existing" when `hasKey == true`).
  - `ProvidersScreen.kt:83-85` and `SettingsScreen.kt:318` show models for all `enabled` providers even without keys, diverging from `ChatEngine.availableModels`.
  - Keystore reads (`*KeyMasked()`) execute synchronously on Main during composition; sliders/text inputs fire concurrent unserialized DataStore saves.
  - `SettingsViewModel.clearAllData()` leaves `memories` intact (unlike `AboutScreen.kt:258-259`), `AboutScreen.kt:70` never refreshes permissions `ON_RESUME`, and `AboutScreen.kt:227` claims messages only go to endpoints "you configure" even though default Free AI / `EDGE_FREE` hit public endpoints before user setup.
  - `MemoryScreen.kt:120-124,330-340` filters by `"about_you"`/`"routine"` while `MemoryEngine.inferCategory` outputs `"reet"`/`"relationship"`/`"general"`, and editing a fact to match another entry deletes the source row and silently overwrites the colliding `docId`.
  - `ReetUnitTests.kt` has zero unit tests for `reduceOrbState`, `ActionStepParser`, or `PermissionSnapshot.coreSummary`.
- **360dp / 1.3× Font Scale / Accessibility (`F11`):**
  - `VoiceHudScreen` (`L406-625`) relies on `weight()` spacers with no `verticalScroll`, clipping `MicButton` at `360dp` / `1.3×` font scale when banners + wrapped chips + pill render together (`ReetuOrb` also keeps `infiniteTransition` running in `IDLE` even when Android Battery Saver is on, unlike `ReetuOrbOverlayView`).
  - `SettingRow.kt:97-105`, `ReetuSelectionRow` (`SettingsScreen.kt:952-975`), and `ProvidersScreen.kt:207-219` omit width limits/weights on trailing values, crushing titles on `360dp` screens (e.g., `"Free Neural (Hindi + English Female)"`).
  - `Composer` (`34dp` chips, `18dp` remove `X`, `44dp` `+`/Mic), `MessageActionIcon` (`40dp`), and `PermissionHealthPill` (`36dp`) are under `48dp`; `textMuted` (`3.3–3.7:1`) is used on critical hints/metadata (`PermissionRow.kt:156`, `MemoryScreen.kt:290,421`, `ActionStepCard.kt:211`, `MessageRow.kt:410`); `SettingToggleRow` (`SettingRow.kt:123-155`) creates duplicate TalkBack stops.

---

## Brain-Lane Open Needs & Current Mismatches

1. **Structured `ActionStep` events (`ChatUiState` / SQLite):** UI (`ActionStepCard` / `ActionTimeline`) expects discrete `RUNNING`/`SUCCESS`/`WARNING`/`FAILED` updates, `durationMs`, and full multi-line payloads. Currently `ChatViewModel` emits `**Phone Actions**` markdown footers (lines 2+ of `read_screen`/`find_contact` drop in `FOOTER_LINE_REGEX`) and strips `[[REET_ACTION]]` tags (`L673`) before streaming UI can render `RUNNING` steps.
2. **`activeToolLabel` & cancellable fast-path (`ChatUiState`):** `VoiceHudScreen` fakes `ACTING` via `matchDirectCommand()` + a `1200ms` timer (`L312`), while `reduceOrbState()` checks `streamingPreview.contains("REET_ACTION")` (always false because tags are stripped). Multi-step LLM loops stay in `THINKING` on the orb; direct commands ignore `chatViewModel.stop()`.
3. **`pendingConfirmation` (`ActionGate`):** `ConfirmSheet` (with 8s countdown ring) is ready in `ui/components/ConfirmSheet.kt`, but `ChatViewModel` / `PhoneControlManager` have no confirmation state or `ActionGate` yet (`call_number` runs immediately).
4. **`personaMode` vs `reetPersonaEnabled`:** `PersonaAgentScreen` exposes `"Warm Reetu (Default)"` / `"Crisp Jarvis"`, while `AppSettings` and `ChatEngine` still run the legacy girlfriend prompt on `reetPersonaEnabled = true`.
5. **Ordered `ProviderChain` failover:** `UI_DESIGN.md` specifies reorderable failover (`Free → Groq → …`), while `ProvidersScreen` still exposes single `fallbackModelKey`.
6. **Offline STT / Wake Word / Notification Listener:** `VoiceSettingsScreen` correctly disables Wake Word (`Beta`) in P0; `PermissionsScreen` prematurely links `"Notification listener"` without a manifest service; `SpeechInput` still lacks `createOnDeviceSpeechRecognizer` / Whisper live mic fallback.

---

## What Looks Solid

- **Design system & tokens (`Tokens.kt`, `Theme.kt`):** Clean `#05070A` AMOLED canvas, single `#6EE7F2` icy-cyan accent, semantic status colors, `fontScale` (`0.85×–1.30×`), and `LocalAnimationsEnabled` (`animations` toggle + `ANIMATOR_DURATION_SCALE`); legacy Labs screens inherit `ReetuColorScheme`.
- **Visual de-romancing & branding (`ReetuOrb.kt`, `ReetuOrbOverlayView.kt`, `ReetuMark.kt`, `ic_stat_reet.xml`):** Zero `#2563EB` blue, zero cat visuals, zero `Reet · Reetu · Reetly` cycle, and zero emoji menus in UI or overlay draw paths.
- **ColorOS sideload onboarding (`PermissionsScreen.kt`, `GrantAllSheet.kt`):** Explicitly covers Android 13+ *Allow restricted settings* (`App Info → ⋮`) plus ColorOS *Allow auto-launch*, *Allow background activity*, *Battery → Unrestricted*, and *Recents Padlock*.
- **Manifest `<queries>` & Quick Tile (`AndroidManifest.xml`, `ReetQuickTileService.kt`):** Declares `RecognitionService`, `TTS_SERVICE`, `com.whatsapp`, `com.whatsapp.w4b`, `com.spotify.music`, `vnd.youtube`, and uses `FLAG_IMMUTABLE` `PendingIntent` on API 34+.
- **Edge TTS disclosure & cleanup (`VoiceSettingsScreen.kt:137`, `TtsPlayer.kt`):** Discloses third-party Hugging Face Space usage and cancels/releases `MediaPlayer` + temp MP3s cleanly.

---

## Unverifiable Without Physical `RMX5120` (Android 17 / ColorOS + EMI DO)

- Whether ColorOS 17 background pop-up restrictions honor or block `ReetFloatingPetService.openMain()`'s `SYSTEM_ALERT_WINDOW` BAL exemption over third-party apps.
- Live behavior of `SpeechRecognizer.isRecognitionAvailable()` and local `TextToSpeech` `hi-IN`/`en-IN` female voices under ColorOS battery management.
- Whether EMI Device Owner (`zz.zzz.zzzz`) imposes extra `DevicePolicyManager` restrictions on `ACTION_ADD_DEVICE_ADMIN` or Accessibility toggles in Settings.
- Physical ergonomics of the `56dp` floating orb (`72dp` window) alongside ColorOS edge-swipe back gestures and punch-hole camera cutout insets.
