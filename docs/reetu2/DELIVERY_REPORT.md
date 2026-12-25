# Reetu2.0 — Delivery Report (2026-12-25)

# Reetu2.0 — Delivery Report (2026-12-25)

## Release (latest)
- Package: `com.reet.reetu2` · App label: `Reetu2.0`
- Version: `2.0.33` (`versionCode 233`)
- Branch: `reetu2-build` · code commit `febd04f` (this report is the follow-up docs commit)
- CI run: [51818657862 — Build Reetu2.0 APK](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51818657862) — **success** (workflow run #33, job 4m 15s)
- Build result: 20 backend tests + all JVM unit tests passed (including new `ProactiveCheckinPolicyTests` and `OrbCaptionBusTests`), `:app:assembleDebug` **BUILD SUCCESSFUL**, `apksigner verify --print-certs` passed
- Build env verified: `REET_VERSION_CODE=233`, `REET_VERSION_NAME=2.0.33`
- Artifact: `Reetu2-APK` (private workflow artifact; public release upload is skipped automatically because preset API keys are baked in)
- Artifact zip: `Reetu2-APK.zip` (artifact id `17861637753`) — 29,308,277 bytes · SHA-256 `49c63d24cc497fd76ba257bd67af7d3576a52a3ae05396dd5cc4f9a2483a6009`
- APK: `app-debug.apk` — **85,048,503 bytes**
- APK SHA-256: `17f3e4dfff04e8a58289563b4caf7e4a04083fd652a5f0b92b4e42a5dcb10e74`
- Manifest check: package `com.reet.reetu2`, `versionCode=233`, `versionName=2.0.33`, `minSdk=33`, `targetSdk=36`
- Permission / service check: `FOREGROUND_SERVICE_MICROPHONE` present; `ReetFloatingPetService` `foregroundServiceType=0x40000080` (`specialUse|microphone`), not exported
- DEX check: `CoreTextureView`, `CoreGlRenderer`, `CoreShaders`, `ParticleCoreGeometry`, `CoreReactionModel`, `ReetFloatingPetService`, `OrbCaptionBus`, `OrbCaptionCard`, `ProactiveCheckinPolicy`, `ReetForegroundBus`, `sendVoiceCommand` present; old `CoreGLSurfaceView` and Android `TextToSpeech` absent
- Signature: `apksigner verify` passed in CI (same persistent release keystore as 2.0.30)
- Delivered APK copies on phone (SHA-256 `17f3e4df...dcb10e74`, 85,048,503 bytes):
  - `/storage/emulated/0/Download/Reetu2.0-2.0.33.apk`
  - `/storage/emulated/0/Reetu2.0-2.0.33.apk`

### What changed in 2.0.33
- **Background voice listening in the floating-orb foreground service:** while the app is in the background the service runs a headless `ChatViewModel` + `SpeechInput` loop (restart watchdog, error backoff, 650ms speech-end grace, mic-permission/availability checks) and dispatches finalized transcripts through `sendVoiceCommand`, using the same chat/phone-control pipeline. Listening pauses while Reetu is foreground, screen is off/locked, TTS is pending/speaking, or a request/confirmation is busy. Added `FOREGROUND_SERVICE_MICROPHONE` and `specialUse|microphone` FGS type with graceful SPECIAL_USE fallback and foreground mic-type upgrade.
- **Live captions on overlay and HUD:** process-local `OrbCaptionBus` shares live spoken text, streamed/final replies, status hints and check-ins. The HUD shows a transient Obsidian Gold `OrbCaptionCard`; when Reetu is in the background the service shows a separate non-focusable, touch-through caption overlay above other apps. Both auto-hide 10s after idle.
- **Faster overlay + auto-show on app close:** `ReetuOrbOverlayView` now uses VSYNC `Choreographer.FrameCallback`, hardware acceleration, fewer draw particles/links, and a dt clamp; `floatingPetEnabled` defaults ON (one-time migration) and `MainActivity` starts/syncs the orb service on `ON_RESUME` and immediately on `ON_STOP` as the app closes, while preserving explicit Hide (`floatingPetEnabled=false`).
- **Slower core rotation:** shared `CoreReactionModel` base speeds and clamps reduced so both the GL HUD core and Canvas overlay rotate slowly.
- **Proactive check-ins + memory:** `ProactiveCheckinPolicy` schedules the first check-in 5 minutes after service start and then at most every 45 minutes, only outside quiet hours (22:00–08:00), when Reetu is backgrounded, screen interactive/unlocked and the user is idle. Messages are time-of-day Hinglish check-ins using the saved user name or fallback `Tittu`; last check-in time persists in DataStore. A check-in shows as an overlay caption + notification; user replies flow through the normal chat pipeline and auto-save memory.
- **Settings + robustness:** Settings → root now exposes toggles for `Background voice listening` and `Proactive check-ins` with overlay/mic guidance. Added `speechPending` state and `TtsPlayer.speak(): Boolean` so blank/failed synthesis cannot wedge background listening. New JVM tests cover check-in policy and caption bus.

## Previous Builds
- **2.0.32** (`versionCode 232`), commit `272155e`, CI run [51816380225](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51816380225) — success. Slow particle-core rotation (shared GL/Canvas model speeds reduced). Artifact not delivered separately because 2.0.33 includes it.
- **2.0.31** (`versionCode 231`), commit `a8270f6`, CI run [51813817264](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51813817264) — success. GL first frame reported only after successful swap; fallback hardening. APK SHA-256 `92296673efd5725a30f82609709e099526d9b4522ae828ad14142456e664b3ea`, 84,966,555 bytes; delivered to `/storage/emulated/0/Download/Reetu2.0-2.0.31.apk` and `/storage/emulated/0/Reetu2.0-2.0.31.apk` (manifest verified 2.0.31/231).
- **2.0.30** (`versionCode 230`), commit `3a2608b`, CI run [51811792023](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51811792023) — success. SHA-256 `f2af987a4ab5161b2baf3b2439bc0963239648934feabe08847decee3d0ea544`, 84,950,171 bytes. Switched HUD core to TextureView EGL ES3 thread + frame health/fallback; old GLSurfaceView removed.
- **2.0.29** (`versionCode 229`), commit `832f8bf`, CI run [51791670059](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51791670059) — success. SHA-256 `0777d193ecf3822a999e8f6b5f0d96b502481ac602970c847ffcbae7f47d45cf`, 84,950,171 bytes. Installed on phone (`base.apk` hash matched; manifest `2.0.29`), but visual check reported the center core still blank/black (the issue 2.0.30 fixes).
- **2.0.28** (`versionCode 228`), CI run [51787891120](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51787891120) — success. SHA-256 `288d4ba0019f9049528b728139534e99c196970be527a04e983d15742bd0e2f9`, 84,933,787 bytes. Added real-time native GLES 3.0 3D golden-orange particle core, audio reactivity, and minimal black HUD. Manually installed and verified on phone before 2.0.29.
- **2.0.26** (`versionCode 226`), CI run [51781045598](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51781045598) — success. SHA-256 `63f77eee0b7cfb9de5de2053093fa87754d3502d12059bfe15498c098da07675`, 84,966,496 bytes. Removed Android Device TTS; Free Girl Voice default; minimal HUD first pass.
- **2.0.25** (`versionCode 225`), CI run [51778554940](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51778554940) — success. SHA-256 `410870a6f610055abae67d1d0e5b5d2d90e9d34b16e6da451fe72f1086f1c183`, 84,999,292 bytes. Obsidian Gold UI revamp.

## Installation Status (Honest)
- **Delivered to phone, manual install pending:** latest verified build is **2.0.33**, copied to `/storage/emulated/0/Download/Reetu2.0-2.0.33.apk` and `/storage/emulated/0/Reetu2.0-2.0.33.apk` (SHA-256 `17f3e4df...dcb10e74`). 2.0.31 is also present in Download/root. Install confirmation of 2.0.31/2.0.32/2.0.33 has not been received yet.
- **Manual install steps for 2.0.33:**
  1. Open **Files → Downloads** and tap `Reetu2.0-2.0.33.apk`.
  2. Tap **Install / Update** (same persistent signing keystore; app data stays compatible).
  3. Open Reetu2.0 → HUD core should be visible, slow-rotating and reactive; open Settings → root to confirm `Floating orb overlay`, `Background voice listening` and `Proactive check-ins` toggles are ON.
  4. Grant overlay + microphone permissions if prompted; press Home to confirm the floating orb appears on top and captions show over other apps.
- **Unattended install from Termux remains blocked** on this Realme RMX5120 (Android 17, Device Owner `zz.zzz.zzzz`):
  - `pm install -r <path>` → system cannot read FUSE `/storage/...`
  - `pm install -r -S <size>` → `SecurityException: Permission Denial: doCreateSession ... INTERACT_ACROSS_USERS_FULL`
  - `pm install --user 0 -r -S <size>` → `NullPointerException` in `AppOpsService.checkPackage`
  - `/system/bin/am start` → `SecurityException: package=com.android.shell does not belong to uid=10624`
  - `run-as com.reet.reetu2` → permission denied; Termux `logcat`/`screencap`/`SurfaceFlinger` denied, so visual verification needs the user's report/screenshot.

## Remaining On-Device Checks
- Install 2.0.33 and confirm UI/overlay/core/captions visually on the phone.
- Verify the HUD core is visible, slowly rotating, full 3D organic galaxy with audio reactivity and smooth idle return; GL fallback (if needed) appears via Canvas within ~2s instead of black.
- Verify floating orb overlay smoothness and that pressing Home shows the orb on top immediately; test drag, edge snap, tap-to-talk and long-press menu (Talk / Open Reetu / Hide).
- Verify background listening: warn user that Android 14+/ColorOS may require allowing background activity/microphone and disabling battery optimization for reliable always-on voice; if mic access is blocked, open Reetu2.0 once in foreground to upgrade the service to microphone FGS type.
- Verify live captions: spoken partial/final text in gold, streamed/final reply in white, status line; HUD card hides ~10s after idle; overlay caption is touch-through and does not duplicate when HUD is visible.
- Verify proactive check-in: overlay caption + notification around 5 min after background service starts (or after interval), respects quiet hours 22:00–08:00 and busy/foreground/screen-off guards; reply is remembered via Memory extraction.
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
