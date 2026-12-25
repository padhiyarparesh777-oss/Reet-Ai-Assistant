# Reetu2.0 — Delivery Report (2026-12-25)

## Release (latest)
- Package: `com.reet.reetu2` · App label: `Reetu2.0`
- Version: `2.0.34` (`versionCode 234`)
- Branch: `reetu2-build` · code commit `06631fd` (this report is the follow-up docs commit)
- CI run: [51824192298 — Build Reetu2.0 APK](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51824192298) — **success** (workflow run #34, job 4m 22s); Validate Dataset & Config run [51824197263](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51824197263) — success
- Build result: 20 backend tests + all JVM unit tests passed (including new `OverlayVoicePolicyTests`), `:app:assembleDebug` **BUILD SUCCESSFUL**, `apksigner verify --print-certs` passed
- Build env verified: `REET_VERSION_CODE=234`, `REET_VERSION_NAME=2.0.34`
- Artifact: `Reetu2-APK` (private workflow artifact; public release upload is skipped automatically because preset API keys are baked in)
- Artifact zip: `Reetu2-APK.zip` (artifact id `17863297994`) — 29,321,009 bytes · SHA-256 `115585b35e88448a72e6f92ca656f787d1249f7fd2514d3260ade77397da27f3`
- APK: `app-debug.apk` — **85,064,887 bytes**
- APK SHA-256: `37c96950ad80b88f631af6b1d154834d5d7cd7e6eb072098fe36c3b57a106f14`
- Manifest check: package `com.reet.reetu2`, `versionCode=234`, `versionName=2.0.34`, `minSdk=33`, `targetSdk=36`
- Permission / service check: `FOREGROUND_SERVICE_MICROPHONE` present; `ReetFloatingPetService` `foregroundServiceType=0x40000080` (`specialUse|microphone`), `exported=false`, special-use subtype property present
- DEX check: `CoreTextureView`, `CoreGlRenderer`, `ReetFloatingPetService`, `ReetuOrbOverlayView`, `BackgroundListeningPolicy`, `FloatingOrbLifecyclePolicy`, `OrbCaptionPolicy`, `SettingsMigrationPolicy`, `SpeechRequestGate`, `ChatViewModel` present; old `CoreGLSurfaceView` and Android `TextToSpeech` absent
- Signature: `apksigner verify` passed in CI (same persistent release keystore as 2.0.30)
- Delivered APK copies on phone (SHA-256 `37c96950...7a106f14`, 85,064,887 bytes):
  - `/storage/emulated/0/Download/Reetu2.0-2.0.34.apk`
  - `/storage/emulated/0/Reetu2.0-2.0.34.apk`

### What changed in 2.0.34
QA review of 2.0.33 found 10 reliability issues; all 10 are addressed in 2.0.34:
1. **Notification Stop actually stops background turns:** `ACTION_STOP_ACTIVE` now cancels headless listening, cancels pending/in-flight TTS and chat requests, resets awaiting/cooldown counters, publishes a `Ruk gaya.` caption, and only requests the Compose HUD stop when the app is foreground.
2. **No stale caption resurrection:** shared pure `OrbCaptionPolicy` drives both the HUD `OrbCaptionCard` and overlay service. Bare re-armed `LISTENING` no longer keeps an old caption alive; captions stay only while streaming/transcribing/awaiting reply/actively speaking/partial utterance, then expire 10s after their last update (fresh composition checks wall-clock age and clears the bus).
3. **Android 14–16 foreground-service contract:** all stop/no-overlay paths satisfy `startForeground` before stopping; background microphone listening is gated on the microphone FGS type actually being accepted (no retry loop on SPECIAL_USE fallback); removed the `startForegroundService` call from `MainActivity.ON_STOP` (already started safely on `ON_RESUME` / settings enable).
4. **Hide/restart race fixed:** hide coroutine checks start generation/latest startId before saving `floatingPetEnabled=false` and before `stopSelfResult`; a newer start cancels the hide job, clears `stopping` and restores the overlay view.
5. **Dual ViewModel / speech cancel safety:** the headless VM disables caption publishing and TTS playback while foreground; on foreground transition the service calls `vm.stop()`, cancels speech when `speaking || speechPending`, cancels pending synthesis via `SpeechRequestGate` in `stopSpeaking()`, tracks `speakMessage` jobs, and `ChatViewModel.stop()` stops speech too.
6. **Mic conflicts with calls/recordings:** pure `BackgroundListeningPolicy` pauses listening when `AudioManager.mode != MODE_NORMAL` or another active recording exists (excluding our own `VOICE_RECOGNITION` source while our session is active/pending) and resumes after grace.
7. **Orb tap + background-launch fallback:** background orb tap now starts an in-place one-shot listen (interrupting TTS/in-flight turn, bypassing cooldown) instead of opening the app; foreground tap opens the voice HUD. If `openMain` is silently blocked (ColorOS/BAL), a tappable fallback notification + toast appears after ~1.5s; Permissions guidance now includes ColorOS background pop-up/auto-launch steps.
8. **Overlay captions only in background:** overlay caption is suppressed whenever `ReetForegroundBus.isForeground` (any Reetu screen), locked or screen off; biometric lock clears `OrbCaptionBus`; `ensureActiveConversation` verifies the cached conversation still exists in the database and resets stale active/messages instead of writing orphan rows.
9. **Overlay orb animations respect system state:** `ReetuOrbOverlayView` combines app animations setting, system animator scale, screen off/lock, battery-saver idle (matching HUD), window/visibility; service refreshes on settings, screen, foreground and ticker events and settles a static frame on stop.
10. **Tests added:** `OverlayVoicePolicyTests` covers background-listening gating (mic FGS fallback, speechPending/turn busy, calls/recordings, cooldown/interrupting), hide/restart lifecycle, caption expiry/partial keepalive/idle wall-clock, speech request cancellation, and settings migration rules; `SettingsMigrationPolicy` extracted for pure testing.

### 2.0.33 highlights (retained)
- **Background voice listening in the floating-orb foreground service** with headless `ChatViewModel` + `SpeechInput` loop (watchdog, backoff, 650ms grace), FGS microphone type with SPECIAL_USE fallback and foreground upgrade.
- **Live captions on overlay and HUD** via `OrbCaptionBus`: live spoken text (gold), streamed/final reply (white), status/check-ins; transient 10s idle hiding; touch-through overlay caption.
- **Faster overlay + auto-show on app close:** VSYNC `Choreographer.FrameCallback`, hardware acceleration, dt clamp; `floatingPetEnabled` defaults ON (one-time migration).
- **Slower core rotation** in shared `CoreReactionModel` for GL HUD and Canvas overlay.
- **Proactive check-ins + memory:** first after 5 min, then every 45 min, quiet hours 22:00–08:00, Hinglish time-of-day messages using saved name or fallback `Tittu`; check-in shown as caption + notification; replies flow through chat and memory.
- **Settings toggles** for `Background voice listening` and `Proactive check-ins`; `speechPending` and `TtsPlayer.speak(): Boolean`.

## Previous Builds
- **2.0.33** (`versionCode 233`), code commit `febd04f`, CI run [51818657862](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51818657862) — success (4m 15s). QA review found 10 reliability blockers (fixed in 2.0.34). Artifact id `17861637753`, zip SHA-256 `49c63d24cc497fd76ba257bd67af7d3576a52a3ae05396dd5cc4f9a2483a6009`; APK SHA-256 `17f3e4dfff04e8a58289563b4caf7e4a04083fd652a5f0b92b4e42a5dcb10e74`, 85,048,503 bytes; delivered copies `/storage/emulated/0/Download/Reetu2.0-2.0.33.apk` and `/storage/emulated/0/Reetu2.0-2.0.33.apk`.
- **2.0.32** (`versionCode 232`), commit `272155e`, CI run [51816380225](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51816380225) — success. Slow particle-core rotation (shared GL/Canvas model speeds reduced). Artifact not delivered separately because 2.0.33 includes it.
- **2.0.31** (`versionCode 231`), commit `a8270f6`, CI run [51813817264](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51813817264) — success. GL first frame reported only after successful swap; fallback hardening. APK SHA-256 `92296673efd5725a30f82609709e099526d9b4522ae828ad14142456e664b3ea`, 84,966,555 bytes; delivered to `/storage/emulated/0/Download/Reetu2.0-2.0.31.apk` and `/storage/emulated/0/Reetu2.0-2.0.31.apk` (manifest verified 2.0.31/231).
- **2.0.30** (`versionCode 230`), commit `3a2608b`, CI run [51811792023](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51811792023) — success. SHA-256 `f2af987a4ab5161b2baf3b2439bc0963239648934feabe08847decee3d0ea544`, 84,950,171 bytes. Switched HUD core to TextureView EGL ES3 thread + frame health/fallback; old GLSurfaceView removed.
- **2.0.29** (`versionCode 229`), commit `832f8bf`, CI run [51791670059](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51791670059) — success. SHA-256 `0777d193ecf3822a999e8f6b5f0d96b502481ac602970c847ffcbae7f47d45cf`, 84,950,171 bytes. Installed on phone (`base.apk` hash matched; manifest `2.0.29`), but visual check reported the center core still blank/black (the issue 2.0.30 fixes).
- **2.0.28** (`versionCode 228`), CI run [51787891120](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51787891120) — success. SHA-256 `288d4ba0019f9049528b728139534e99c196970be527a04e983d15742bd0e2f9`, 84,933,787 bytes. Added real-time native GLES 3.0 3D golden-orange particle core, audio reactivity, and minimal black HUD. Manually installed and verified on phone before 2.0.29.
- **2.0.26** (`versionCode 226`), CI run [51781045598](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51781045598) — success. SHA-256 `63f77eee0b7cfb9de5de2053093fa87754d3502d12059bfe15498c098da07675`, 84,966,496 bytes. Removed Android Device TTS; Free Girl Voice default; minimal HUD first pass.
- **2.0.25** (`versionCode 225`), CI run [51778554940](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51778554940) — success. SHA-256 `410870a6f610055abae67d1d0e5b5d2d90e9d34b16e6da451fe72f1086f1c183`, 84,999,292 bytes. Obsidian Gold UI revamp.

## Installation Status (Honest)
- **Delivered to phone, manual install pending:** latest verified build is **2.0.34**, copied to `/storage/emulated/0/Download/Reetu2.0-2.0.34.apk` and `/storage/emulated/0/Reetu2.0-2.0.34.apk` (SHA-256 `37c96950...7a106f14`). The installed app base remains **2.0.30** (`versionCode 230`) until the user manually updates; install confirmation of 2.0.31/2.0.32/2.0.33/2.0.34 has not been received yet.
- **Manual install steps for 2.0.34:**
  1. Open **Files → Downloads** and tap `Reetu2.0-2.0.34.apk`.
  2. Tap **Install / Update** (same persistent signing keystore; app data stays compatible).
  3. Open Reetu2.0 → HUD core should be visible, slow-rotating and reactive; open Settings → root to confirm `Floating orb overlay`, `Background voice listening` and `Proactive check-ins` toggles are ON.
  4. Grant overlay + microphone permissions if prompted; press Home to confirm the floating orb appears on top and captions show over other apps. On ColorOS/Realme also enable Settings → Apps → Reetu2.0 → Battery → Allow background activity / Allow auto-launch + Unrestricted, and allow `Display pop-up windows while running in background`; open Reetu once while foreground so the service can upgrade to microphone FGS type.
- **Unattended install from Termux remains blocked** on this Realme RMX5120 (Android 17, Device Owner `zz.zzz.zzzz`):
  - `pm install -r <path>` → system cannot read FUSE `/storage/...`
  - `pm install -r -S <size>` → `SecurityException: Permission Denial: doCreateSession ... INTERACT_ACROSS_USERS_FULL`
  - `pm install --user 0 -r -S <size>` → `NullPointerException` in `AppOpsService.checkPackage`
  - `/system/bin/am start` → `SecurityException: package=com.android.shell does not belong to uid=10624`
  - `run-as com.reet.reetu2` → permission denied; Termux `logcat`/`screencap`/`SurfaceFlinger` denied, so visual verification needs the user's report/screenshot.

## Remaining On-Device Checks
- Install 2.0.34 and confirm UI/overlay/core/captions visually on the phone.
- Verify the HUD core is visible, slowly rotating, full 3D organic galaxy with audio reactivity and smooth idle return; GL fallback (if needed) appears via Canvas within ~2s instead of black.
- Verify floating orb overlay smoothness and that pressing Home shows the orb on top immediately; test drag, edge snap, tap-to-talk in place, long-press menu (Talk / Open Reetu / Hide), and Hide → re-enable from Settings/notification restarts correctly.
- Verify background listening: warn that Android 14+/ColorOS may require allowing background activity/microphone and disabling battery optimization; if mic access is blocked, opening Reetu2.0 once in foreground should upgrade the service to microphone FGS type. Confirm background listening pauses during calls/other recordings and resumes after.
- Verify live captions: spoken partial/final text in gold, streamed/final reply in white, status line; HUD card hides ~10s after idle; overlay caption is touch-through, hidden whenever any Reetu screen is foreground or lock screen is active, and stale captions do not persist while `LISTENING` is re-armed.
- Verify notification `Stop` stops an active background turn (caption shows `Ruk gaya.`), pending TTS never starts afterwards, and orb tap in background starts listening immediately (or shows fallback notification if the system blocks opening the app).
- Verify proactive check-in: overlay caption + notification around 5 min after background service starts (or after interval), respects quiet hours 22:00–08:00 and busy/foreground/screen-off guards; reply is remembered via Memory extraction.
- Verify overlay orb pauses animation when app animations are off, screen is off/locked, or battery saver + idle; resumes on unlock/charge/settings change.
- Verify existing phone/settings control flows (brightness, volume/DND, toggles via Accessibility, screen reading, tap by text/coordinates, open/close apps, calls/SMS/WhatsApp compose-only, reminders) still work in both foreground and background voice paths.
- Known limitation to confirm: background voice turns are saved to the shared chat DB, but an already-open Activity Chat tab may not live-refresh its message list until conversations refresh/reopen; HUD/overlay captions show the live reply.

## What Is Implemented
- **Voice-first UI (Obsidian Gold + real-time 3D particle core):** pure AMOLED `#000000` black + monochrome white/grey chrome with a real-time OpenGL ES 3.0 golden-orange nano-particle energy core (4,200 particles, organic asymmetric living-galaxy geometry, glowing interconnections/filaments/holographic shards, full 360° X/Y/Z rotation, audio amplitude/frequency reactivity, adaptive 60 FPS quality, smooth idle return) in `CoreGlRenderer` / `CoreTextureView` / `ReetuOrb`, with matching 3D-projected native Canvas `ReetuOrbOverlayView` for the floating orb and `CompactParticleCore` for small ornaments + GL fallback; monochrome adaptive launcher and status icons; floating menu near-black with gold Talk row. Minimal Home HUD shows only `Reet Ai` wordmark, Settings gear and the large centered core; errors/banners via transient Toasts; `ConfirmSheet` for T2 actions remains. Includes tap-to-talk floating orb, optional wake word (default OFF), quick-settings tile, chat with structured ActionStep cards/timeline, Chat history, Permissions Center, Settings, Memory, Providers, About. See `docs/reetu2/OBSIDIAN_GOLD_THEME.md`.
- **Voice:** Free Girl Voice (online female Hindi+English via Edge neural voices; default) + optional ElevenLabs female voices; Android Device TTS fully removed with honest synthesis-error reporting; TTS `Visualizer` waveform/FFT feeds the core. Audio attachments support Whisper transcription (separate from TTS).
- **Brain:** deterministic Hinglish/Devanagari/English fast-path (`PhoneActionProtocol`), tool-call `AgentLoopRunner`, `ActionGate` policies (T0/T1 auto, T2 confirm, T3 refuse), confirm/reject parsing, request-session guard against double-send, cancellable requests/drafts preservation on voice turns.
- **Providers:** Free AI → preset Groq → user providers → proxy chain with failover, preset-secret protection, active-model/provider prioritization, Gemini key moved to header, Anthropic turn normalization, streaming cancellation cleanup, key masking/clearing via Android Keystore.
- **Memory/Persona:** Warm Reetu default (`ReetuStyle.WARM`) + optional Crisp Jarvis; local memory only; legacy romantic/default facts purged and never re-seeded; secrets blocked from memory/notes.
- **Phone & settings control:** brightness with real resource range and read-back, volume/ringer/DND, rotation, screen timeout, flashlight, guided Wi-Fi/Bluetooth/data/airplane/hotspot/location quick toggles via Accessibility/Quick Settings + Settings panels, battery/usage settings, notes, reminders (exact/inexact fallback, boot/time-change reschedule, missed-notification honesty), contacts, calls, SMS/WhatsApp compose-only (never silent send), calendar, camera/photo, YouTube/Spotify/app launch, clipboard safe summary, Device Admin lock, torch, etc.
- **Privacy/security:** no root/ADB/Shizuku/privileged bypass, no silent SMS/WhatsApp send, truthful permission/privacy copy, narrow localhost-only cleartext network config, launcher monochrome icon, accessibility config trimmed, unused permissions removed (location/all-files retained because Permissions Center surfaces them).

## Contacts / Docs
- `docs/reetu2/PRODUCT_SPEC.md`, `UI_DESIGN.md`, `CAPABILITY_MATRIX.md`
- `docs/reetu2/UI_REVIEW.md`, `BRAIN_REVIEW.md`, `OBSIDIAN_GOLD_THEME.md`
- Workflow: `.github/workflows/build-reetu2-apk.yml`
- Branch: `origin/reetu2-build`
